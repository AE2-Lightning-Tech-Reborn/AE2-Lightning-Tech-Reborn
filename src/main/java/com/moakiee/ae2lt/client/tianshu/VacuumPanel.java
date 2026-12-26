package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.widgets.AECheckbox;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.logic.VacuumCollector;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.List;
import java.util.function.IntConsumer;
import java.util.function.LongSupplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

public final class VacuumPanel extends TerminalPanel {
    private final LongSupplier state;
    private final IntConsumer send;
    private final boolean provider;
    private final PanelButton[] minus = new PanelButton[6], plus = new PanelButton[6];
    private AECheckbox itemsBox, xpBox;
    private long lastState = -1;
    private VacuumArea area = VacuumArea.DEFAULT;

    public VacuumPanel(AbstractContainerMenu owner, LongSupplier state, IntConsumer send, boolean provider) {
        super(owner, "vacuum", 286, 206);
        this.state = state;
        this.send = send;
        this.provider = provider;
        headerIcon(new ItemStack(ModItems.VACUUM_CARD.get()));
    }

    private boolean flag(int mask) { return (state.getAsLong() & mask) != 0; }
    private static int column(int i) { return i < 3 ? 28 : 154; }
    private static int row(int i) { return 65 + 21 * (i % 3); }

    private void adjust(int i, int sign) {
        send.accept(VacuumCollector.step(i, sign * (hasShiftDown() ? 5 : 1)));
    }

    private List<Component> axisTip(int i) {
        String axis = "XYZ".substring(i % 3, i % 3 + 1);
        return List.of(
                tipTitle(Component.literal(axis + " · ").append(text(i < 3 ? "sizeAxis" : "offsetAxis"))),
                tipInfo(text("axisHelp", axis, VacuumArea.min(i), VacuumArea.max(i))),
                tipHint(text("areaHelp")));
    }

    @Override
    protected void init() {
        super.init();
        button(99, 7, 82, 16,
                () -> text(VacuumCollector.showing(state.getAsLong()) ? "hideArea" : "showArea"),
                () -> send.accept(VacuumCollector.SHOW))
                .accent(() -> VacuumCollector.showing(state.getAsLong()) ? GuiSprite.COMMON_ACCENT_SKY : null)
                .tip(() -> List.of(
                        tipTitle(text(VacuumCollector.showing(state.getAsLong()) ? "hideArea" : "showArea")),
                        tipInfo(text("extent", area.sizeX(), area.sizeY(), area.sizeZ()))));
        button(183, 7, 75, 16, () -> text("resetArea"), () -> send.accept(VacuumCollector.RESET))
                .tip(() -> List.of(
                        tipTitle(text("resetArea")),
                        tipMuted(text("extent", VacuumArea.DEFAULT.sizeX(), VacuumArea.DEFAULT.sizeY(), VacuumArea.DEFAULT.sizeZ()))));

        itemsBox = checkbox(12, 33, 80, text("items"), flag(VacuumCollector.ITEMS),
                () -> send.accept(VacuumCollector.ITEMS));
        widgetTip(itemsBox, () -> List.of(
                tipTitle(text("items")),
                tipInfo(text(provider ? "provider" : "interface"))));
        xpBox = checkbox(100, 33, 80, text("xp"), flag(VacuumCollector.EXPERIENCE),
                () -> send.accept(VacuumCollector.EXPERIENCE));
        widgetTip(xpBox, () -> List.of(
                tipTitle(text("xp")),
                flag(VacuumCollector.ALLOWED) ? tipGood(text("pass")) : tipWarn(text("deny"))));
        button(189, 31, 88, 16,
                () -> text("redstone" + VacuumCollector.redstone(state.getAsLong())),
                () -> send.accept(VacuumCollector.REDSTONE))
                .accent(() -> VacuumCollector.redstone(state.getAsLong()) == 0 ? null : GuiSprite.COMMON_ACCENT_AMBER);

        if (itemsBox != null) itemsBox.setSelected(flag(VacuumCollector.ITEMS));
        if (xpBox != null) xpBox.setSelected(flag(VacuumCollector.EXPERIENCE));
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
            if (itemsBox != null) itemsBox.setSelected(flag(VacuumCollector.ITEMS));
        if (xpBox != null) xpBox.setSelected(flag(VacuumCollector.EXPERIENCE));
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
    public void render(GuiGraphics g, int mx, int my, float t) {
        long current = state.getAsLong();
        if (current >= 0 && lastState != current) {
            area = VacuumCollector.area(current);
            lastState = current;
        }
        if (itemsBox != null) itemsBox.setSelected(flag(VacuumCollector.ITEMS));
        if (xpBox != null) xpBox.setSelected(flag(VacuumCollector.EXPERIENCE));
        for (int i = 0; i < 6; i++) {
            minus[i].active = area.value(i) > VacuumArea.min(i);
            plus[i].active = area.value(i) < VacuumArea.max(i);
        }
        super.render(g, mx, my, t);
        if (itemsBox != null) itemsBox.setSelected(flag(VacuumCollector.ITEMS));
        if (xpBox != null) xpBox.setSelected(flag(VacuumCollector.EXPERIENCE));
        for (int i = 0; i < 6; i++) {
            int col = column(i) + 24;
            int top = row(i);
            int boxW = i < 3 ? 62 : 64;
            if (mx >= x + col && mx < x + col + boxW && my >= y + top && my < y + top + 16) {
                g.renderComponentTooltip(font, axisTip(i), mx, my);
                break;
            }
        }
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        super.renderBackground(g, mx, my, t);
        line(g, 14, 53, 120, text("sizeAxis"), ink, false);
        line(g, 154, 53, 120, text("offsetAxis"), ink, false);
        GuiSprite.COMMON_SEPARATOR_V.draw(g, x + 145, y + 53, 2, 72);

        if (itemsBox != null) itemsBox.setSelected(flag(VacuumCollector.ITEMS));
        if (xpBox != null) xpBox.setSelected(flag(VacuumCollector.EXPERIENCE));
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

        inset(g, 9, 134, 268, 63);
        var extent = text("extent", area.sizeX(), area.sizeY(), area.sizeZ());
        var help = text("areaHelp");
        line(g, 16, 141, 110, extent, ink, false);
        int helpW = font.width(help.getString());
        line(g, Math.max(128, 271 - helpW), 141, 146, help, INK_MUTED, false);
        divider(g, 15, 154, 256);

        line(g, 16, 161, 254, text(provider ? "provider" : "interface"), INK_ACCENT, false);
        boolean installed = flag(VacuumCollector.INSTALLED);
        boolean allowed = flag(VacuumCollector.ALLOWED);
        (installed ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_RED).draw(g, x + 16, y + 177, 3, 10);
        var status = text(installed ? "installed" : "absent").copy();
        line(g, 23, 178, 96, status, installed ? INK_GOOD : INK_BAD, false);
        int sepX = 25 + Math.min(96, font.width(status.getString()));
        line(g, sepX, 178, 10, Component.literal("·"), INK_MUTED, false);
        line(g, sepX + 9, 178, 268 - (sepX + 9), text(allowed ? "pass" : "deny"),
                allowed ? INK_GOOD : INK_WARN, false);
    }
}
