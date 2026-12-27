package com.moakiee.ae2lt.arc.network;

import com.moakiee.ae2lt.arc.engine.ArcProgramCodec;
import com.moakiee.ae2lt.arc.recipe.ArcCatalog;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.handling.IPayloadContext;

import java.util.ArrayList;
import java.util.List;

/** Send the effective server catalog in bounded batches before the recipe viewer refresh. */
@EventBusSubscriber(modid = "ae2lt")
public record ArcCatalogPacket(boolean first, boolean last, List<ArcCatalog.Entry> entries) implements CustomPacketPayload {
    public static final Type<ArcCatalogPacket> TYPE = new Type<>(ResourceLocation.parse("ae2lt:arc_catalog"));
    public static final StreamCodec<FriendlyByteBuf, ArcCatalogPacket> STREAM_CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeBoolean(packet.first);
                buf.writeBoolean(packet.last);
                buf.writeCollection(packet.entries, (b, e) -> {
                    b.writeResourceLocation(e.id());
                    ArcProgramCodec.write(b, e.program());
                });
            }, buf -> {
                boolean first = buf.readBoolean(), last = buf.readBoolean();
                int size = buf.readVarInt();
                if (size < 0 || size > 256) throw new IllegalArgumentException("Invalid arc batch size");
                List<ArcCatalog.Entry> entries = new ArrayList<>(size);
                for (int i = 0; i < size; i++) entries.add(new ArcCatalog.Entry(buf.readResourceLocation(), ArcProgramCodec.read(buf)));
                return new ArcCatalogPacket(first, last, List.copyOf(entries));
            });

    @Override public Type<ArcCatalogPacket> type() { return TYPE; }

    @SubscribeEvent
    public static void send(OnDatapackSyncEvent event) {
        var manager = event.getPlayerList().getServer().getRecipeManager();
        var recipes = ArcRecipeIndex.get(manager).all();
        var entries = new ArrayList<ArcCatalog.Entry>();
        int length = 0;
        boolean first = true;
        for (var recipe : recipes) {
            var size = recipe.program().source().length() + recipe.id().toString().length();
            if (!entries.isEmpty() && (entries.size() == 256 || length + size > 262144)) {
                send(event, new ArcCatalogPacket(first, false, List.copyOf(entries)));
                entries.clear();
                first = false;
                length = 0;
            }
            entries.add(new ArcCatalog.Entry(recipe.id(), recipe.program()));
            length += size;
        }
        send(event, new ArcCatalogPacket(first, true, List.copyOf(entries)));
    }

    private static void send(OnDatapackSyncEvent event, ArcCatalogPacket packet) {
        if (event.getPlayer() != null) PacketDistributor.sendToPlayer(event.getPlayer(), packet);
        else PacketDistributor.sendToAllPlayers(packet);
    }

    public static void handle(ArcCatalogPacket packet, IPayloadContext context) {
        context.enqueueWork(() -> ArcRecipeIndex.receive(packet.first, packet.last, packet.entries));
    }
}
