package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.arc.engine.ArcProgram;
import com.moakiee.ae2lt.arc.engine.ArcProgramCodec;
import com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders;
import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

/** Send the effective server catalog in bounded batches before the recipe viewer refresh. */
@EventBusSubscriber(modid = "ae2lt")
public record ArcCatalogPacket(int offset, int total, byte[] data) implements CustomPacketPayload {
    private static final int PART_BYTES = 256 * 1024;
    private static final int MAX_BYTES = 64 * 1024 * 1024;
    private static final int MAX_RECIPES = 65536;
    private static final int MAX_ORDERS = 1024;
    private static final int MAX_WARNING = 262144;
    public static final Type<ArcCatalogPacket> TYPE = new Type<>(Identifier.parse("ae2lt:arc_catalog_v2"));
    public static final StreamCodec<FriendlyByteBuf, ArcCatalogPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.offset);
                buf.writeVarInt(packet.total);
                buf.writeByteArray(packet.data);
            }, buf -> new ArcCatalogPacket(buf.readVarInt(), buf.readVarInt(), buf.readByteArray(PART_BYTES)));

    public ArcCatalogPacket {
        if (total < 1 || total > MAX_BYTES || offset < 0 || offset >= total || offset % PART_BYTES != 0
                || data.length != Math.min(PART_BYTES, total - offset)) {
            throw new IllegalArgumentException("Invalid arc catalog fragment");
        }
    }

    public boolean first() { return offset == 0; }
    public boolean last() { return offset + data.length == total; }
    @Override public Type<ArcCatalogPacket> type() { return TYPE; }

    @SubscribeEvent
    public static void send(OnDatapackSyncEvent event) {
        var manager = event.getPlayerList().getServer().getRecipeManager();
        split(ArcRecipeIndex.get(manager).all(), packet -> {
            if (event.getPlayer() != null) PacketDistributor.sendToPlayer(event.getPlayer(), packet);
            else PacketDistributor.sendToAllPlayers(packet);
        });
    }

    static void split(List<ArcProcessingRecipe> recipes, Consumer<ArcCatalogPacket> send) {
        var buf = new FriendlyByteBuf(Unpooled.buffer(8192, MAX_BYTES));
        try {
            buf.writeVarInt(size(recipes.size(), 0, MAX_RECIPES));
            for (var recipe : recipes) writeRecipe(buf, recipe);
            int total = buf.readableBytes();
            while (buf.isReadable()) {
                int offset = buf.readerIndex();
                var bytes = new byte[Math.min(PART_BYTES, buf.readableBytes())];
                buf.readBytes(bytes);
                send.accept(new ArcCatalogPacket(offset, total, bytes));
            }
        } finally {
            buf.release();
        }
    }

    public static final class Transfer {
        private final List<byte[]> parts = new ArrayList<>();
        private int total;

        public void append(ArcCatalogPacket packet) {
            if (parts.size() * PART_BYTES != packet.offset || !parts.isEmpty() && total != packet.total) {
                throw new IllegalArgumentException("Out of order arc catalog fragment");
            }
            total = packet.total;
            parts.add(packet.data);
        }

        public List<ArcProcessingRecipe> decode() {
            var buf = new FriendlyByteBuf(Unpooled.wrappedBuffer(parts.size(), parts.toArray(byte[][]::new)));
            try {
                if (buf.readableBytes() != total) throw new IllegalArgumentException("Incomplete arc catalog");
                int count = size(buf.readVarInt(), 0, MAX_RECIPES);
                var recipes = new ArrayList<ArcProcessingRecipe>(count);
                var ids = new HashSet<Identifier>();
                for (int index = 0; index < count; index++) {
                    var id = buf.readIdentifier();
                    if (id.getPath().isEmpty() || !ids.add(id)) throw new IllegalArgumentException("Invalid arc id " + id);
                    var program = ArcProgramCodec.read(buf);
                    recipes.add(new ArcProcessingRecipe(id, program, readFactory(buf, program)));
                }
                if (buf.isReadable()) throw new IllegalArgumentException("Trailing arc catalog data");
                return recipes;
            } finally {
                buf.release();
            }
        }
    }

    private static int size(int value, int min, int max) {
        if (value < min || value > max) throw new IllegalArgumentException("Invalid arc catalog count " + value);
        return value;
    }

    private static boolean hasGeneratedOrders(ArcProgram program, String warning) {
        if (program.noFactory() || !program.factory().isEmpty()) {
            if (!warning.isEmpty()) throw new IllegalArgumentException("Unexpected arc warning");
            return false;
        }
        return warning.isEmpty() && !program.scripted();
    }

    private static void writeRecipe(FriendlyByteBuf buf, ArcProcessingRecipe recipe) {
        var program = recipe.program();
        var factory = recipe.factory();
        buf.writeIdentifier(recipe.id());
        ArcProgramCodec.write(buf, program);
        buf.writeUtf(factory.warning(), MAX_WARNING);
        if (!hasGeneratedOrders(program, factory.warning())) {
            if (!factory.orders().equals(program.factory())) throw new IllegalArgumentException("Unexpected arc orders");
        } else {
            buf.writeVarInt(size(factory.orders().size(), 1, MAX_ORDERS));
            for (var order : factory.orders()) {
                writeAmounts(buf, order.inputs(), 32);
                writeAmounts(buf, order.outputs(), 8);
                buf.writeNullable(cost(order.energy()), FriendlyByteBuf::writeVarLong);
                buf.writeNullable(cost(order.highVoltage()), FriendlyByteBuf::writeVarLong);
                buf.writeNullable(cost(order.extremeHighVoltage()), FriendlyByteBuf::writeVarLong);
            }
        }
    }

    private static ArcFactoryOrders.Resolved readFactory(FriendlyByteBuf buf, ArcProgram program) {
        String warning = buf.readUtf(MAX_WARNING);
        if (!hasGeneratedOrders(program, warning)) {
            return new ArcFactoryOrders.Resolved(program.factory(), warning);
        }
        int count = size(buf.readVarInt(), 1, MAX_ORDERS);
        var orders = new ArrayList<ArcProgram.Order>(count);
        for (int index = 0; index < count; index++) {
            orders.add(new ArcProgram.Order(readAmounts(buf, 32), readAmounts(buf, 8),
                    cost(buf.readNullable(FriendlyByteBuf::readVarLong)), cost(buf.readNullable(FriendlyByteBuf::readVarLong)),
                    cost(buf.readNullable(FriendlyByteBuf::readVarLong))));
        }
        return new ArcFactoryOrders.Resolved(List.copyOf(orders), "");
    }

    private static Long cost(Long value) {
        if (value != null && value < 0) throw new IllegalArgumentException("Negative arc order cost");
        return value;
    }

    private static void writeAmounts(FriendlyByteBuf buf, List<ArcProgram.Amount> amounts, int max) {
        buf.writeVarInt(size(amounts.size(), 1, max));
        long total = 0;
        for (var amount : amounts) {
            total = addAmount(total, amount);
            var item = BuiltInRegistries.ITEM.getOptional(amount.item()).orElseThrow();
            buf.writeVarInt(BuiltInRegistries.ITEM.getId(item));
            buf.writeVarLong(amount.count());
        }
    }

    private static List<ArcProgram.Amount> readAmounts(FriendlyByteBuf buf, int max) {
        int count = size(buf.readVarInt(), 1, max);
        var amounts = new ArrayList<ArcProgram.Amount>(count);
        long total = 0;
        for (int index = 0; index < count; index++) {
            var item = BuiltInRegistries.ITEM.byId(buf.readVarInt());
            var amount = new ArcProgram.Amount(BuiltInRegistries.ITEM.getKey(item), buf.readVarLong());
            total = addAmount(total, amount);
            amounts.add(amount);
        }
        return amounts;
    }

    private static long addAmount(long total, ArcProgram.Amount amount) {
        if (ArcProgram.AIR.equals(amount.item()) || amount.count() <= 0) throw new IllegalArgumentException("Invalid arc amount");
        return Math.addExact(total, amount.count());
    }

    public static void handle(ArcCatalogPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> {
            ArcRecipeIndex.receive(packet);
            if (packet.last() && net.neoforged.fml.ModList.get().isLoaded("jei")) {
                com.moakiee.ae2lt.integration.jei.JEIPlugin.onArcRecipesChanged();
            }
        });
    }
}
