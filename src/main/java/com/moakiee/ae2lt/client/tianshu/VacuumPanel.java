package com.moakiee.ae2lt.client.tianshu;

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
        button(98, 8, 82, 16,
                () -> text(VacuumCollector.showing(state.getAsLong()) ? "hideArea" : "showArea"),
                () -> send.accept(VacuumCollector.SHOW))
                .accent(() -> VacuumCollector.showing(state.getAsLong()) ? GuiSprite.COMMON_ACCENT_SKY : null)
                .tip(() -> List.of(
                        tipTitle(text(VacuumCollector.showing(state.getAsLong()) ? "hideArea" : "showArea")),
                        tipInfo(text("extent", area.sizeX(), area.sizeY(), area.sizeZ()))));
        button(182, 8, 75, 16, () -> text("resetArea"), () -> send.accept(VacuumCollector.RESET))
                .tip(() -> List.of(
                        tipTitle(text("resetArea")),
                        tipMuted(text("extent", VacuumArea.DEFAULT.sizeX(), VacuumArea.DEFAULT.sizeY(), VacuumArea.DEFAULT.sizeZ()))));

        button(8, 30, 88, 16,
                () -> text("items", text(flag(VacuumCollector.ITEMS) ? "on" : "off")),
                () -> send.accept(VacuumCollector.ITEMS))
                .accent(() -> flag(VacuumCollector.ITEMS) ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY)
                .tip(() -> List.of(
                        tipTitle(text("items", text(flag(VacuumCollector.ITEMS) ? "on" : "off"))),
                        tipInfo(text(provider ? "provider" : "interface"))));
        button(99, 30, 88, 16,
                () -> text("xp", text(flag(VacuumCollector.EXPERIENCE) ? "on" : "off")),
                () -> send.accept(VacuumCollector.EXPERIENCE))
                .accent(() -> flag(VacuumCollector.EXPERIENCE) ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_GRAY)
                .tip(() -> List.of(
                        tipTitle(text("xp", text(flag(VacuumCollector.EXPERIENCE) ? "on" : "off"))),
                        flag(VacuumCollector.ALLOWED) ? tipGood(text("pass")) : tipWarn(text("deny"))));
        button(190, 30, 88, 16,
                () -> text("redstone" + VacuumCollector.redstone(state.getAsLong())),
                () -> send.accept(VacuumCollector.REDSTONE))
                .accent(() -> VacuumCollector.redstone(state.getAsLong()) == 0 ? null : GuiSprite.COMMON_ACCENT_AMBER);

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
    public void render(GuiGraphics g, int mx, int my, float t) {
        long current = state.getAsLong();
        if (current >= 0 && lastState != current) {
            area = VacuumCollector.area(current);
            lastState = current;
        }
        for (int i = 0; i < 6; i++) {
            minus[i].active = area.value(i) > VacuumArea.min(i);
            plus[i].active = area.value(i) < VacuumArea.max(i);
        }
        super.render(g, mx, my, t);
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
        panel(g, 8, 50, 136, 78);
        panel(g, 148, 50, 130, 78);
        line(g, 14, 54, 120, text("sizeAxis"), LIGHT, true);
        line(g, 154, 54, 120, text("offsetAxis"), LIGHT, true);

        for (int i = 0; i < 6; i++) {
            int col = column(i), top = row(i);
            if (i < 3) {
                line(g, 15, top + 4, 12, Component.literal("XYZ".substring(i, i + 1)), AQUA_LIGHT, true);
            }
            int boxW = i < 3 ? 62 : 64;
            well(g, col + 24, top, boxW, 16);
            int amount = area.value(i);
            String label = (i >= 3 && amount > 0 ? "+" : "") + amount;
            int valColor = i >= 3 && amount != 0 ? AQUA_LIGHT : LIGHT;
            centered(g, col + 24, top + 4, boxW, Component.literal(label), valColor, true);
        }

        well(g, 8, 134, 270, 64);
        var extent = text("extent", area.sizeX(), area.sizeY(), area.sizeZ());
        var help = text("areaHelp");
        line(g, 16, 141, 110, extent, LIGHT, true);
        int helpW = font.width(help.getString());
        line(g, Math.max(128, 272 - helpW), 141, 146, help, MUTED_ON_DARK, false);
        divider(g, 14, 155, 258);

        line(g, 16, 161, 254, text(provider ? "provider" : "interface"), AQUA_LIGHT, true);
        boolean installed = flag(VacuumCollector.INSTALLED);
        boolean allowed = flag(VacuumCollector.ALLOWED);
        (installed ? GuiSprite.COMMON_ACCENT_GREEN : GuiSprite.COMMON_ACCENT_RED).draw(g, x + 16, y + 177, 3, 10);
        var status = text(installed ? "installed" : "absent").copy();
        line(g, 23, 178, 96, status, installed ? GOOD_LIGHT : BAD_LIGHT, true);
        int sepX = 25 + Math.min(96, font.width(status.getString()));
        line(g, sepX, 178, 10, Component.literal("·"), MUTED_ON_DARK, true);
        line(g, sepX + 9, 178, 270 - (sepX + 9), text(allowed ? "pass" : "deny"),
                allowed ? GOOD_LIGHT : WARN_LIGHT, true);
    }
}
