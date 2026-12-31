package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.widgets.AECheckbox;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.logic.VacuumCollector;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public final class VacuumPanel extends TerminalPanel {
    private final LongSupplier state;
    private final IntConsumer send;
    private final Supplier<String> filter;
    private final PanelButton[] minus = new PanelButton[6], plus = new PanelButton[6];
    private AECheckbox itemsBox, xpBox;
    private long lastState = -1;
    private VacuumArea area = VacuumArea.DEFAULT;

    public static TextureToggleButton toolbarButton(AbstractContainerMenu owner, LongSupplier state,
                                                     IntConsumer send, Supplier<String> filter) {
        var button = new TextureToggleButton(TextureToggleButton.ButtonType.VACUUM, ignored -> {
            if (installed(state.getAsLong())) {
                Minecraft.getInstance().gui.pushScreenLayer(new VacuumPanel(owner, state, send, filter));
            }
        });
        button.setVisibility(false);
        button.setMessage(text("vacuumSettings"));
        button.setTooltipAt(0, List.of(button.getMessage()));
        return button;
    }

    public static boolean installed(long state) {
        return state >= 0 && (state & VacuumCollector.INSTALLED) != 0;
    }

    private VacuumPanel(AbstractContainerMenu owner, LongSupplier state, IntConsumer send, Supplier<String> filter) {
        super(owner, "vacuum", 286, 188);
        this.state = state;
        this.send = send;
        this.filter = filter;
        headerIcon(new ItemStack(ModItems.VACUUM_CARD.get()));
    }

    @Override
    public void tick() {
        if (!installed(state.getAsLong())) onClose();
        else super.tick();
    }

    private boolean flag(int mask) { return (state.getAsLong() & mask) != 0; }
    private static int column(int i) { return i < 3 ? 28 : 154; }
    private static int row(int i) { return 65 + 21 * (i % 3); }

    private void adjust(int i, int sign) {
        send.accept(VacuumCollector.step(i, sign * (net.minecraft.client.Minecraft.getInstance().hasShiftDown() ? 5 : 1)));
    }

    private List<Component> axisTip(int i) {
        String axis = "XYZ".substring(i % 3, i % 3 + 1);
        return List.of(
                tipTitle(Component.literal(axis + " · ").append(text(i < 3 ? "sizeAxis" : "offsetAxis"))),
                tipInfo(text("axisHelp", VacuumArea.min(i), VacuumArea.max(i))));
    }

    @Override
    protected void init() {
        super.init();
        button(99, 7, 82, 16,
                () -> text(VacuumCollector.showing(state.getAsLong()) ? "hideArea" : "showArea"),
                () -> send.accept(VacuumCollector.SHOW))
                .accent(() -> VacuumCollector.showing(state.getAsLong()) ? GuiSprite.COMMON_ACCENT_SKY : null)
                .tip(() -> List.of(tipInfo(text("extent", area.sizeX(), area.sizeY(), area.sizeZ()))));
        button(183, 7, 75, 16, () -> text("resetArea"), () -> send.accept(VacuumCollector.RESET))
                .tip(() -> List.of(tipInfo(text("resetBounds", VacuumArea.DEFAULT.sizeX(),
                        VacuumArea.DEFAULT.sizeY(), VacuumArea.DEFAULT.sizeZ()))));

        itemsBox = checkbox(9, 33, 84, text("items"), flag(VacuumCollector.ITEMS),
                () -> send.accept(VacuumCollector.ITEMS));
        widgetTip(itemsBox, () -> List.of(tipInfo(text("collectItems"))));
        xpBox = checkbox(99, 33, 84, text("xp"), flag(VacuumCollector.EXPERIENCE),
                () -> send.accept(VacuumCollector.EXPERIENCE));
        widgetTip(xpBox, () -> List.of(tipInfo(text("collectXp"))));
        button(189, 31, 88, 16,
                () -> text("redstone" + VacuumCollector.redstone(state.getAsLong())),
                () -> send.accept(VacuumCollector.REDSTONE))
                .accent(() -> VacuumCollector.redstone(state.getAsLong()) == 0 ? null : GuiSprite.COMMON_ACCENT_AMBER)
                .tip(() -> List.of(tipInfo(text("redstoneNext",
                        text("redstone" + ((VacuumCollector.redstone(state.getAsLong()) + 1) % 3))))));

        for (int i = 0; i < 6; i++) {
            int n = i;
            int col = column(i);
            int top = row(i);
            int plusX = i < 3 ? col + 88 : col + 90;
            minus[i] = button(col, top, 22, 16, () -> Component.literal("−"), () -> adjust(n, -1))
                    .tip(() -> axisTip(n));
            plus[i] = button(plusX, top, 22, 16, () -> Component.literal("+"), () -> adjust(n, 1))
                    .tip(() -> axisTip(n));
        }
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double dx, double dy) {
        if (dy != 0) {
            for (int i = 0; i < 6; i++) {
                int w = i < 3 ? 110 : 112;
                if (mx >= x + column(i) && mx < x + column(i) + w && my >= y + row(i) && my < y + row(i) + 16) {
                    adjust(i, dy > 0 ? 1 : -1);
                    return true;
                }
            }
        }
        return super.mouseScrolled(mx, my, dx, dy);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float t) {
        long current = state.getAsLong();
        if (current >= 0 && lastState != current) {
            area = VacuumCollector.area(current);
            lastState = current;
        }
        itemsBox.setSelected(flag(VacuumCollector.ITEMS));
        xpBox.setSelected(flag(VacuumCollector.EXPERIENCE));
        for (int i = 0; i < 6; i++) {
            minus[i].active = area.value(i) > VacuumArea.min(i);
            plus[i].active = area.value(i) < VacuumArea.max(i);
        }
        super.extractRenderState(g, mx, my, t);
        for (int i = 0; i < 6; i++) {
            int col = column(i) + 24;
            int top = row(i);
            int boxW = i < 3 ? 62 : 64;
            if (mx >= x + col && mx < x + col + boxW && my >= y + top && my < y + top + 16) {
                g.setComponentTooltipForNextFrame(font, axisTip(i), mx, my);
                break;
            }
        }
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float t) {
        super.extractBackground(g, mx, my, t);
        line(g, 9, 53, 120, text("sizeAxis"), ink, false);
        line(g, 154, 53, 120, text("offsetAxis"), ink, false);
        GuiSprite.COMMON_SEPARATOR_V.draw(g, x + 145, y + 53, 2, 72);

        for (int i = 0; i < 6; i++) {
            int col = column(i), top = row(i);
            if (i < 3) {
                line(g, 15, top + 4, 12, Component.literal("XYZ".substring(i, i + 1)), INK_ACCENT, false);
            }
            int boxW = i < 3 ? 62 : 64;
            inset(g, col + 24, top, boxW, 16);
            int amount = area.value(i);
            String label = (i >= 3 && amount > 0 ? "+" : "") + amount;
            int valColor = i >= 3 && amount != 0 ? INK_ACCENT : ink;
            centered(g, col + 24, top + 4, boxW, Component.literal(label), valColor, false);
        }

        inset(g, 9, 134, 268, 45);
        var extent = text("extent", area.sizeX(), area.sizeY(), area.sizeZ());
        var help = text("areaHelp");
        line(g, 16, 141, 110, extent, ink, false);
        int helpW = font.width(help.getString());
        line(g, Math.max(128, 271 - helpW), 141, 146, help, INK_MUTED, false);
        divider(g, 15, 154, 256);

        line(g, 16, 162, 158, text(filter.get()), INK_ACCENT, false);
        if (flag(VacuumCollector.EXPERIENCE) && !flag(VacuumCollector.ALLOWED)) {
            var denied = text("deny");
            line(g, 271 - font.width(denied), 162, 94, denied, INK_WARN, false);
        }
    }
}
