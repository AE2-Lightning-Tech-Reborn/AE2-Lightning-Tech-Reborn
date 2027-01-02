package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.simple.SimpleChannel;

import com.moakiee.ae2lt.registry.ModItems;

public final class PhasePackets {
    private PhasePackets() {}

    public static final UUID START = new UUID(0, 0);
    public static final int OPEN = -1, WHEEL = -2, RESET = -3, CLOSE = -4, SHORTCUT = -5;
    public static Consumer<View> display = view -> {};
    public static Consumer<StationView> stationViewDisplay = packet -> {};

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
        private void write(FriendlyByteBuf buf) {
            buf.writeUtf(label);
            buf.writeInt(action);
            buf.writeEnum(input);
            buf.writeInt(position).writeBoolean(active).writeBoolean(menu);
        }

        private static Button read(FriendlyByteBuf buf) {
            return new Button(buf.readUtf(), buf.readInt(), buf.readEnum(Input.class), buf.readInt(),
                    buf.readBoolean(), buf.readBoolean());
        }
    }

    /**
     * @param section language key suffix under {@code ae2lt.phase.section.}; rows are grouped under it
     * @param state   -1 unavailable, 0 neutral, 1 active
     * @param check   -1 no checkbox, 0 unchecked, 1 checked
     * @param click   the row's own action, or null
     * @param toggle  action of the checkbox when it differs from {@code click}, else -1
     * @param move    reorder action taking a signed distance in {@code position}, or -1
     * @param optionKey module setting key, or {@code gemId@rarity} for mythic gem icons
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

        private void write(FriendlyByteBuf buf) {
            buf.writeEnum(page);
            buf.writeUtf(section);
            buf.writeVarInt(Item.getId(icon));
            buf.writeComponent(title);
            buf.writeComponent(hint);
            buf.writeInt(state).writeInt(check).writeInt(toggle).writeInt(move);
            buf.writeBoolean(click != null);
            if (click != null) click.write(buf);
            buf.writeCollection(buttons, (out, button) -> button.write(out));
            buf.writeUtf(moduleId);
            buf.writeUtf(optionKey);
            buf.writeBoolean(value != null);
            if (value != null) buf.writeComponent(value);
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

        private static Row read(FriendlyByteBuf buf) {
            var page = buf.readEnum(Page.class);
            var section = buf.readUtf();
            var icon = Item.byId(buf.readVarInt());
            var title = buf.readComponent();
            var hint = buf.readComponent();
            int state = buf.readInt(), check = buf.readInt(), toggle = buf.readInt(), move = buf.readInt();
            var click = buf.readBoolean() ? Button.read(buf) : null;
            var buttons = buf.readList(Button::read);
            var moduleId = buf.readUtf();
            var optionKey = buf.readUtf();
            var value = buf.readBoolean() ? buf.readComponent() : null;
            var counts = page == Page.ORDERS && buf.readBoolean() ? new OrderData.Counts(buf.readVarInt(),
                    buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt()) : null;
            return new Row(page, section, icon, title, hint, state, check, click, toggle, move, buttons,
                    moduleId, optionKey, value, counts);
        }
    }

    /** One equipment position in the strip above every page. */
    public record Slot(Item icon, Component name, int state, boolean current, int select) {
        private void write(FriendlyByteBuf buf) {
            buf.writeVarInt(Item.getId(icon));
            buf.writeComponent(name);
            buf.writeInt(state).writeBoolean(current).writeInt(select);
        }

        private static Slot read(FriendlyByteBuf buf) {
            return new Slot(Item.byId(buf.readVarInt()), buf.readComponent(),
                    buf.readInt(), buf.readBoolean(), buf.readInt());
        }
    }

    public record GroupChoice(Item icon, Component label, Component hint, boolean checked, boolean blocked) {
        private void write(FriendlyByteBuf buf) {
            buf.writeVarInt(Item.getId(icon));
            buf.writeComponent(label);
            buf.writeComponent(hint);
            buf.writeBoolean(checked).writeBoolean(blocked);
        }

        private static GroupChoice read(FriendlyByteBuf buf) {
            return new GroupChoice(Item.byId(buf.readVarInt()), buf.readComponent(),
                    buf.readComponent(), buf.readBoolean(), buf.readBoolean());
        }
    }

    public record GroupPanel(int action, boolean membership, Component title, String name, List<GroupChoice> choices) {
        private void write(FriendlyByteBuf buf) {
            buf.writeVarInt(action).writeBoolean(membership);
            buf.writeComponent(title);
            buf.writeUtf(name, 32);
            buf.writeCollection(choices, (out, choice) -> choice.write(out));
        }

        private static GroupPanel read(FriendlyByteBuf buf) {
            return new GroupPanel(buf.readVarInt(), buf.readBoolean(), buf.readComponent(),
                    buf.readUtf(32), buf.readList(GroupChoice::read));
        }
    }

    /**
     * @param status result of the last action; {@code failed} tells whether it was refused
     * @param prompt non-empty when the last action waits for the player to confirm it
     */
    public record View(UUID session, boolean wheel, boolean station, Component bank, Component phase,
                       Component status, boolean failed, Component prompt, List<Slot> gear, List<Row> rows,
                       List<Row> forms, int custom, double a, int b, double minimumA, String clipboard,
                       @Nullable GroupPanel groupPanel) {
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

        void write(FriendlyByteBuf buf) {
            buf.writeUUID(session);
            buf.writeBoolean(wheel).writeBoolean(station);
            buf.writeComponent(bank);
            buf.writeComponent(phase);
            buf.writeComponent(status);
            buf.writeComponent(prompt);
            buf.writeBoolean(failed);
            buf.writeCollection(gear, (out, slot) -> slot.write(out));
            buf.writeCollection(rows, (out, row) -> row.write(out));
            buf.writeCollection(forms, (out, row) -> row.write(out));
            buf.writeInt(custom).writeDouble(a).writeInt(b).writeDouble(minimumA);
            buf.writeUtf(clipboard);
            buf.writeBoolean(groupPanel != null);
            if (groupPanel != null) groupPanel.write(buf);
        }

        static View read(FriendlyByteBuf buf) {
            var session = buf.readUUID();
            boolean wheel = buf.readBoolean(), station = buf.readBoolean();
            var bank = buf.readComponent();
            var phase = buf.readComponent();
            var status = buf.readComponent();
            var prompt = buf.readComponent();
            boolean failed = buf.readBoolean();
            return new View(session, wheel, station, bank, phase, status, failed, prompt,
                    buf.readList(Slot::read), buf.readList(Row::read),
                    buf.readList(Row::read), buf.readInt(), buf.readDouble(), buf.readInt(),
                    buf.readDouble(), buf.readUtf(), buf.readBoolean() ? GroupPanel.read(buf) : null);
        }

        static void handle(View packet, Supplier<NetworkEvent.Context> ctxSupplier) {
            var ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> display.accept(packet)));
            ctx.setPacketHandled(true);
        }
    }

    public record Request(UUID session, int action, boolean shift, String input, int position) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(session);
            buf.writeInt(action).writeBoolean(shift);
            buf.writeUtf(input);
            buf.writeInt(position);
        }

        static Request read(FriendlyByteBuf buf) {
            return new Request(buf.readUUID(), buf.readInt(), buf.readBoolean(), buf.readUtf(), buf.readInt());
        }

        static void handle(Request packet, Supplier<NetworkEvent.Context> ctxSupplier) {
            var ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> {
                ServerPlayer player = ctx.getSender();
                if (player != null) PhaseSession.handle(player, packet);
            });
            ctx.setPacketHandled(true);
        }
    }

    public record StationView(int container, View view) {
        void write(FriendlyByteBuf buf) {
            buf.writeVarInt(container);
            view.write(buf);
        }

        static StationView read(FriendlyByteBuf buf) {
            return new StationView(buf.readVarInt(), View.read(buf));
        }

        static void handle(StationView packet, Supplier<NetworkEvent.Context> ctxSupplier) {
            var ctx = ctxSupplier.get();
            ctx.enqueueWork(() -> DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> stationViewDisplay.accept(packet)));
            ctx.setPacketHandled(true);
        }
    }

    public static int register(SimpleChannel channel, int nextId) {
        channel.registerMessage(nextId++, StationView.class,
                StationView::write, StationView::read, StationView::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        channel.registerMessage(nextId++, Request.class,
                Request::write, Request::read, Request::handle,
                Optional.of(NetworkDirection.PLAY_TO_SERVER));
        channel.registerMessage(nextId++, View.class,
                View::write, View::read, View::handle,
                Optional.of(NetworkDirection.PLAY_TO_CLIENT));
        return nextId;
    }
}
