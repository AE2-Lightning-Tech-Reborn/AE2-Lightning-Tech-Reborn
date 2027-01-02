package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.moakiee.ae2lt.network.NetworkInit;
import com.moakiee.ae2lt.registry.ModItems;

public final class PhasePackets {
    private PhasePackets() {}

    public static final UUID START = new UUID(0, 0);
    public static final int OPEN = -1, WHEEL = -2, RESET = -3, CLOSE = -4, SHORTCUT = -5;
    public static Consumer<View> display = view -> {};

    public static final int CANCEL = -6, CONFIRM = -7;

    /**
     * A workstation shows the pages that move items: {@code EQUIPMENT} to {@code ORDERS}. The phase
     * settings of the equipment show the rest. The client lists the pages that have rows.
     */
    public enum Page {
        EQUIPMENT, FORGE, ORDERS, MODULES, ENCHANT, FORMS, MINING, PRESETS, GROUPS, WHEEL, SHARE, STATUS, MYTHIC
    }

    /** What the client asks the player for before it sends a button's action. */
    public enum Input {
        NONE, NAME, NUMBER, TIME, PASTE
    }

    /**
     * @param label    language key suffix under {@code ae2lt.phase.b.}; empty for a row's own click
     * @param position sent back unchanged, for handlers shared by several buttons
     * @param active   drawn highlighted, e.g. an entry already on the wheel
     * @param menu     always listed in the row's overflow menu
     */
    public record Button(String label, int action, Input input, int position, boolean active, boolean menu) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeUtf(label);
            buf.writeInt(action);
            buf.writeEnum(input);
            buf.writeInt(position).writeBoolean(active).writeBoolean(menu);
        }

        private static Button read(RegistryFriendlyByteBuf buf) {
            return new Button(buf.readUtf(), buf.readInt(), buf.readEnum(Input.class), buf.readInt(),
                    buf.readBoolean(), buf.readBoolean());
        }
    }

    /**
     * @param section language key suffix under {@code ae2lt.phase.section.}; rows are grouped under it
     * @param state   -1 unavailable, 0 neutral, 1 active, 2 replaces another effect
     * @param check   -1 no checkbox, 0 unchecked, 1 checked
     * @param click   the row's own action, or null
     * @param toggle  action of the checkbox when it differs from {@code click}, else -1
     * @param move    reorder action taking a signed distance in {@code position}, or -1
     * @param optionKey module setting key, or {@code gemId@purity} for mythic gem icons
     */
    public record Row(Page page, String section, Item icon, Component title, Component hint, int state, int check,
                      @Nullable Button click, int toggle, int move, List<Button> buttons,
                      String moduleId, String optionKey, @Nullable Component value, @Nullable OrderData.Counts counts) {
        public Row(Page page, String section, Item icon, Component title, Component hint, int state, int check,
                   @Nullable Button click, int toggle, int move, List<Button> buttons,
                   String moduleId, String optionKey, @Nullable Component value) {
            this(page, section, icon, title, hint, state, check, click, toggle, move, buttons, moduleId, optionKey, value, null);
        }

        public Row(Page page, String section, Item icon, Component title, Component hint, int state, int check,
                   @Nullable Button click, int toggle, int move, List<Button> buttons) {
            this(page, section, icon, title, hint, state, check, click, toggle, move, buttons, "", "", null);
        }

        public int action() {
            return click == null ? -1 : click.action();
        }

        public ItemStack iconStack() {
            if (page == Page.MYTHIC && !optionKey.isEmpty() && ModItems.MODULE_MYTHIC_ENHANCEMENT != null) {
                var gem = MythicIntegration.gemStack(optionKey);
                if (!gem.isEmpty()) return gem;
            }
            return icon.getDefaultInstance();
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(page);
            buf.writeUtf(section);
            buf.writeVarInt(Item.getId(icon));
            ComponentSerialization.STREAM_CODEC.encode(buf, title);
            ComponentSerialization.STREAM_CODEC.encode(buf, hint);
            buf.writeInt(state).writeInt(check).writeInt(toggle).writeInt(move);
            buf.writeBoolean(click != null);
            if (click != null) click.write(buf);
            writeList(buf, buttons, Button::write);
            buf.writeUtf(moduleId);
            buf.writeUtf(optionKey);
            buf.writeBoolean(value != null);
            if (value != null) ComponentSerialization.STREAM_CODEC.encode(buf, value);
            if (page == Page.ORDERS) {
                buf.writeBoolean(counts != null);
                if (counts != null) {
                    buf.writeVarInt(counts.required());
                    buf.writeVarInt(counts.installed());
                    buf.writeVarInt(counts.bag());
                    buf.writeVarInt(counts.network());
                    buf.writeVarInt(counts.calculating());
                    buf.writeVarInt(counts.submitted());
                }
            }
        }

        private static Row read(RegistryFriendlyByteBuf buf) {
            var page = buf.readEnum(Page.class);
            var section = buf.readUtf();
            var icon = Item.byId(buf.readVarInt());
            var title = ComponentSerialization.STREAM_CODEC.decode(buf);
            var hint = ComponentSerialization.STREAM_CODEC.decode(buf);
            int state = buf.readInt(), check = buf.readInt(), toggle = buf.readInt(), move = buf.readInt();
            var click = buf.readBoolean() ? Button.read(buf) : null;
            var buttons = readList(buf, Button::read);
            var moduleId = buf.readUtf();
            var optionKey = buf.readUtf();
            var value = buf.readBoolean() ? ComponentSerialization.STREAM_CODEC.decode(buf) : null;
            var counts = page == Page.ORDERS && buf.readBoolean() ? new OrderData.Counts(buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()) : null;
            return new Row(page, section, icon, title, hint, state, check, click, toggle, move, buttons,
                    moduleId, optionKey, value, counts);
        }
    }

    /** One equipment position in the strip above every page. */
    public record Slot(Item icon, Component name, int state, boolean current, int select) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(Item.getId(icon));
            ComponentSerialization.STREAM_CODEC.encode(buf, name);
            buf.writeInt(state).writeBoolean(current).writeInt(select);
        }

        private static Slot read(RegistryFriendlyByteBuf buf) {
            return new Slot(Item.byId(buf.readVarInt()), ComponentSerialization.STREAM_CODEC.decode(buf),
                    buf.readInt(), buf.readBoolean(), buf.readInt());
        }
    }

    public record GroupChoice(Item icon, Component label, Component hint, boolean checked, boolean blocked) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(Item.getId(icon));
            ComponentSerialization.STREAM_CODEC.encode(buf, label);
            ComponentSerialization.STREAM_CODEC.encode(buf, hint);
            buf.writeBoolean(checked).writeBoolean(blocked);
        }

        private static GroupChoice read(RegistryFriendlyByteBuf buf) {
            return new GroupChoice(Item.byId(buf.readVarInt()), ComponentSerialization.STREAM_CODEC.decode(buf),
                    ComponentSerialization.STREAM_CODEC.decode(buf), buf.readBoolean(), buf.readBoolean());
        }
    }

    public record GroupPanel(int action, boolean membership, Component title, String name, List<GroupChoice> choices) {
        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(action).writeBoolean(membership);
            ComponentSerialization.STREAM_CODEC.encode(buf, title);
            buf.writeUtf(name, 32);
            writeList(buf, choices, GroupChoice::write);
        }

        private static GroupPanel read(RegistryFriendlyByteBuf buf) {
            return new GroupPanel(buf.readVarInt(), buf.readBoolean(), ComponentSerialization.STREAM_CODEC.decode(buf),
                    buf.readUtf(32), readList(buf, GroupChoice::read));
        }
    }

    /**
     * @param status result of the last action; {@code failed} tells whether it was refused
     * @param prompt non-empty when the last action waits for the player to confirm it
     */
    public record View(UUID session, boolean wheel, boolean station, Component bank, Component phase,
                       Component status, boolean failed, Component prompt, List<Slot> gear, List<Row> rows,
                       List<Row> forms, int custom, double a, int b, double minimumA, String clipboard,
                       @Nullable GroupPanel groupPanel) implements CustomPacketPayload {
        static final Type<View> TYPE = new Type<>(NetworkInit.id("phase_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, View> CODEC = StreamCodec.ofMember(View::write, View::read);

        public View(UUID session, boolean wheel, boolean station, Component bank, Component phase,
                    Component status, boolean failed, Component prompt, List<Slot> gear, List<Row> rows,
                    List<Row> forms, int custom, double a, int b, double minimumA, String clipboard) {
            this(session, wheel, station, bank, phase, status, failed, prompt, gear, rows, forms,
                    custom, a, b, minimumA, clipboard, null);
        }

        public View(UUID session, boolean wheel, boolean station, Component bank, Component phase,
                    Component status, boolean failed, Component prompt, List<Slot> gear, List<Row> rows,
                    List<Row> forms, int custom, double a, int b, String clipboard) {
            this(session, wheel, station, bank, phase, status, failed, prompt, gear, rows, forms,
                    custom, a, b, ToolSettings.BASE_A, clipboard);
        }

        /** Tells the client to close its phase screen. */
        static View closed(Component status) {
            return new View(START, false, false, Component.empty(), Component.empty(), status, true,
                    Component.empty(), List.of(), List.of(), List.of(), -1, 0, 0, "");
        }

        @Override public Type<View> type() { return TYPE; }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeUUID(session);
            buf.writeBoolean(wheel).writeBoolean(station);
            for (var text : List.of(bank, phase, status, prompt)) ComponentSerialization.STREAM_CODEC.encode(buf, text);
            buf.writeBoolean(failed);
            writeList(buf, gear, Slot::write);
            writeList(buf, rows, Row::write);
            writeList(buf, forms, Row::write);
            buf.writeInt(custom).writeDouble(a).writeInt(b).writeDouble(minimumA);
            buf.writeUtf(clipboard);
            buf.writeBoolean(groupPanel != null);
            if (groupPanel != null) groupPanel.write(buf);
        }

        private static View read(RegistryFriendlyByteBuf buf) {
            var session = buf.readUUID();
            boolean wheel = buf.readBoolean(), station = buf.readBoolean();
            var bank = ComponentSerialization.STREAM_CODEC.decode(buf);
            var phase = ComponentSerialization.STREAM_CODEC.decode(buf);
            var status = ComponentSerialization.STREAM_CODEC.decode(buf);
            var prompt = ComponentSerialization.STREAM_CODEC.decode(buf);
            boolean failed = buf.readBoolean();
            return new View(session, wheel, station, bank, phase, status, failed, prompt,
                    readList(buf, Slot::read), readList(buf, Row::read),
                    readList(buf, Row::read), buf.readInt(), buf.readDouble(), buf.readInt(),
                    buf.readDouble(), buf.readUtf(), buf.readBoolean() ? GroupPanel.read(buf) : null);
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

    record StationView(int container, View view) implements CustomPacketPayload {
        static final Type<StationView> TYPE = new Type<>(NetworkInit.id("phase_station_view"));
        static final StreamCodec<RegistryFriendlyByteBuf, StationView> CODEC = StreamCodec.composite(
                net.minecraft.network.codec.ByteBufCodecs.VAR_INT, StationView::container,
                View.CODEC, StationView::view, StationView::new);

        @Override public Type<StationView> type() { return TYPE; }
    }

    private static <T> void writeList(RegistryFriendlyByteBuf buf, List<T> items,
                                      java.util.function.BiConsumer<T, RegistryFriendlyByteBuf> writer) {
        buf.writeVarInt(items.size());
        for (var item : items) writer.accept(item, buf);
    }

    private static <T> List<T> readList(RegistryFriendlyByteBuf buf,
                                        java.util.function.Function<RegistryFriendlyByteBuf, T> reader) {
        int size = buf.readVarInt();
        var list = new java.util.ArrayList<T>(size);
        for (int i = 0; i < size; i++) list.add(reader.apply(buf));
        return list;
    }

    public static void register(PayloadRegistrar registrar) {
        registrar.playToClient(StationView.TYPE, StationView.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player().containerMenu instanceof com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu menu
                    && menu.containerId == packet.container()) menu.stationView = packet.view();
        }));
        registrar.playToServer(Request.TYPE, Request.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() instanceof ServerPlayer player) PhaseSession.handle(player, packet);
        }));
        registrar.playToClient(View.TYPE, View.CODEC, (packet, ctx) -> ctx.enqueueWork(() -> display.accept(packet)));
    }
}
