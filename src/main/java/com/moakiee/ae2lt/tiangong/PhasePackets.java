package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.moakiee.ae2lt.network.NetworkInit;

public final class PhasePackets {
    private PhasePackets() {}

    public static final UUID START = new UUID(0, 0);
    public static final int OPEN = -1, WHEEL = -2, RESET = -3, CLOSE = -4, SHORTCUT = -5;
    public static Consumer<View> display = view -> {};

    public enum Page {
        EQUIPMENT, STORAGE, MINING, MODULES, ENCHANT, PRESETS, GROUPS, WHEEL, ORDERS
    }

    public record Row(Page page, Item icon, Component title, Component hint, int state,
                      int click, int alternate, int pin, int group) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(page);
            buf.writeVarInt(Item.getId(icon));
            ComponentSerialization.STREAM_CODEC.encode(buf, title);
            ComponentSerialization.STREAM_CODEC.encode(buf, hint);
            buf.writeInt(state).writeInt(click).writeInt(alternate).writeInt(pin).writeInt(group);
        }

        private static Row read(RegistryFriendlyByteBuf buf) {
            return new Row(buf.readEnum(Page.class), Item.byId(buf.readVarInt()),
                    ComponentSerialization.STREAM_CODEC.decode(buf), ComponentSerialization.STREAM_CODEC.decode(buf),
                    buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt());
        }
    }

    public record View(UUID session, boolean wheel, boolean station, Component title, List<Row> rows,
                       int custom, int a, int b, String clipboard) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(NetworkInit.id("phase_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.ofMember(View::write, View::read);

        @Override public Type<View> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeUUID(session);
            buf.writeBoolean(wheel).writeBoolean(station);
            ComponentSerialization.STREAM_CODEC.encode(buf, title);
            buf.writeCollection(rows, (out, row) -> row.write(buf));
            buf.writeInt(custom).writeInt(a).writeInt(b);
            buf.writeUtf(clipboard);
        }

        private static View read(RegistryFriendlyByteBuf buf) {
            return new View(buf.readUUID(), buf.readBoolean(), buf.readBoolean(),
                    ComponentSerialization.STREAM_CODEC.decode(buf), buf.readList(in -> Row.read(buf)),
                    buf.readInt(), buf.readInt(), buf.readInt(), buf.readUtf());
        }
    }

    public record Request(UUID session, int action, boolean shift, String input, int position) implements CustomPacketPayload {
        static final Type<Request> TYPE = new Type<>(NetworkInit.id("phase_request"));
        static final StreamCodec<RegistryFriendlyByteBuf, Request> CODEC = StreamCodec.ofMember(Request::write, Request::read);

        @Override public Type<Request> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeUUID(session);
            buf.writeInt(action).writeBoolean(shift);
            buf.writeUtf(input);
            buf.writeInt(position);
        }

        private static Request read(RegistryFriendlyByteBuf buf) {
            return new Request(buf.readUUID(), buf.readInt(), buf.readBoolean(), buf.readUtf(), buf.readInt());
        }
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToServer(Request.TYPE, Request.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) PhaseSession.handle(player, packet);
        }));
        registrar.playToClient(View.TYPE, View.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> display.accept(packet)));
    }
}
