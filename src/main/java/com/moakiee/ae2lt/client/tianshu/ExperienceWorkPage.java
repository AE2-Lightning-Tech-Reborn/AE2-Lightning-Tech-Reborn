package com.moakiee.ae2lt.client.tianshu;

import static com.moakiee.ae2lt.client.tianshu.TerminalPanel.*;

import appeng.client.Point;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.ITooltip;
import com.moakiee.ae2lt.client.frequency.FrequencyCardBulkInput;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkPage;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.registry.LiquidExperience;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;

/** Controls share the terminal's native widget container, work area and menu lifetime. */
final class ExperienceWorkPage {
    private static final String[] TRANSFERS = {"in1","in10","allIn","out1","out10","allOut","to","top"};
    private final TianshuCraftingTermMenu menu;
    private final Font font;
    private final int ink;
    private final Control[] buttons = new Control[TRANSFERS.length];
    private final AETextField target;
    private final boolean compact;
    private final int width;
    private CompoundTag state = new CompoundTag();
    private String previous = "";
    private boolean loaded;
    private int x, y;

    ExperienceWorkPage(TianshuCraftingTermMenu menu, Font font, ScreenStyle style,
                       BiConsumer<String, AbstractWidget> register) {
        this.menu = menu;
        this.font = font;
        this.ink = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        compact = menu.hasCompactWorkArea();
        width = compact ? 93 : 156;
        for (int i = 0; i < buttons.length; i++) {
            buttons[i] = new Control(i);
            register.accept("xpAction" + i, buttons[i]);
        }
        target = new AETextField(style, font, 0, 0, 34, 12) {
            @Override public boolean isMouseOver(double x, double y) {
                return active && visible && super.isMouseOver(x, y);
            }
        };
        target.setBordered(false);
        target.setMaxLength(5);
        com.moakiee.ae2lt.client.gui.DraftTextInput.bind(target, value -> value.chars().allMatch(c -> c >= '0' && c <= '9'), ignored -> {});
        target.setTooltipMessage(List.of(
                tipTitle(text("target")),
                tipMuted(Component.literal("0 .. " + ExperienceBalance.MAX_LEVEL))));
        register.accept("xpTarget", target);
    }

    private int level() {
        return target.getValue().isEmpty() ? -1 : Integer.parseInt(target.getValue());
    }

    private static int modifiers(String action) {
        if (ExperienceBalance.levelDelta(action, 0) == 0) return 0;
        return ExperienceBalance.modifiers(net.minecraft.client.Minecraft.getInstance().hasShiftDown(), FrequencyCardBulkInput.controlDown());
    }

    static Component label(String action, int keys, boolean compact) {
        int delta = ExperienceBalance.levelDelta(action, keys);
        String suffix = compact ? "Short" : "";
        if (delta == 0) return text(action + suffix);
        return text((delta < 0 ? "storeLevels" : "takeLevels") + suffix, Math.abs(delta));
    }

    private void click(int i) {
        if (menu.workPage != TianshuWorkPage.EXPERIENCE || state.isEmpty()) return;
        String action = TRANSFERS[i];
        menu.supply(new PersonalSupply.Edit(action, -1, 0, level(), 0, modifiers(action), -1, state.getIntOr("revision", 0)));
    }

    private void read() {
        if (previous.equals(menu.supplyState)) return;
        previous = menu.supplyState;
        state = new CompoundTag();
        if (previous.isEmpty()) return;
        try {
            var response = TagParser.parseCompoundFully(previous);
            if (response.getIntOr("index", 0) != -1 || !response.getBooleanOr("online", false)) return;
            state = response;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        if (!loaded) {
            target.setValue(Integer.toString(state.contains("target") ? state.getIntOr("target", 0) : 30));
            loaded = true;
        }
    }

    void update(int left, int bottom) {
        boolean open = menu.workPage == TianshuWorkPage.EXPERIENCE;
        x = left + (compact ? 92 : 10);
        y = bottom - 163;
        if (open) read();
        else if (loaded || !previous.isEmpty()) { loaded = false; previous = ""; state = new CompoundTag(); }
        int[] colX = compact ? new int[]{0, 30, 64} : new int[]{0, 53, 106};
        int[] colW = compact ? new int[]{29, 33, 29} : new int[]{50, 50, 50};
        target.visible = open;
        target.active = open && !state.isEmpty();
        if (!target.active && target.isFocused()) target.setFocused(false);
        if (!open) {
            for (var b : buttons) b.active = b.visible = false;
            return;
        }
        target.move(new Point(x + colX[0], y + 51));
        if (target.getTooltipArea().getWidth() != colW[0]) {
            target.resize(colW[0], 12);
        }
        for (int i = 0; i < buttons.length; i++) {
            var b = buttons[i];
            b.visible = true;
            b.active = !state.isEmpty();
            if (i < 6) {
                int col = i % 3;
                place(b, colX[col], 23 + (i / 3) * 14, colW[col]);
            } else {
                int col = i - 5;
                place(b, colX[col], 51, colW[col]);
                b.active &= level() >= 0 && level() <= ExperienceBalance.MAX_LEVEL;
            }
        }
    }

    private void place(Control b, int dx, int dy, int w) {
        b.setPosition(x + dx, y + dy);
        b.setWidth(w);
        b.setHeight(12);
    }

    AETextField focused() {
        return target.active && target.visible && target.isFocused() ? target : null;
    }

    private Component points() {
        var p = menu.getPlayer();
        int level = p.experienceLevel;
        long total = ExperienceBalance.points(level, p.experienceProgress);
        if (level < 0 || level > ExperienceBalance.MAX_LEVEL) return Component.literal(level + " Lv · " + total + " XP");
        return text("points", level, total - ExperienceBalance.start(level), ExperienceBalance.capacity(level), total);
    }

    private Component result() {
        long last = state.getLongOr("last", 0L);
        if (state.getLongOr("short", 0L) > 0 || state.getLongOr("mb", 0L) > 0)
            return tipWarn(text("shortfall", last, state.getLongOr("short", 0L), state.getLongOr("mb", 0L)));
        return last == 0 ? null : tipMuted(text("last", last, last * LiquidExperience.MB));
    }

    void draw(GuiGraphicsExtractor g) {
        var p = menu.getPlayer();
        int inner = width - 2;
        var summary = points().getString();
        if (font.width(summary) > inner)
            summary = p.experienceLevel + " Lv · " + ExperienceBalance.points(p.experienceLevel, p.experienceProgress) + " XP";
        String liquid;
        int liquidColor;
        if (state.isEmpty()) {
            liquid = text("offline").getString();
            liquidColor = INK_BAD;
        } else {
            var full = text("liquid", state.getLongOr("network", 0L)).getString();
            liquid = !compact && font.width(full) <= inner ? full : "ME " + state.getLongOr("network", 0L) + " mB";
            liquidColor = INK_ACCENT;
        }
        g.text(font, font.plainSubstrByWidth(summary, inner), x + 1, y + 2, ink, false);
        g.text(font, font.plainSubstrByWidth(liquid, inner), x + 1, y + 12, liquidColor, false);
    }

    private final class Control extends PanelButton implements ITooltip {
        private final int index;
        Control(int index) {
            super(0, 0, 16, 12, () -> label(TRANSFERS[index], modifiers(TRANSFERS[index]), compact),
                    () -> click(index));
            this.index = index;
        }
        @Override public Rect2i getTooltipArea() { return new Rect2i(getX(), getY(), getWidth(), getHeight()); }
        @Override public boolean isTooltipAreaVisible() { return visible; }
        @Override public List<Component> getTooltipMessage() {
            String action = TRANSFERS[index];
            int keys = modifiers(action);
            var title = tipTitle(label(action, keys, false));
            if (state.isEmpty()) return List.of(title, tipError(text("offline")));
            if (("to".equals(action) || "top".equals(action)) && (level() < 0 || level() > ExperienceBalance.MAX_LEVEL))
                return List.of(title, tipError(text("thresholds")));
            var p = menu.getPlayer();
            long delta = ExperienceBalance.target(p.experienceLevel, p.experienceProgress, action, level(), keys)
                    - ExperienceBalance.points(p.experienceLevel, p.experienceProgress);
            long min = -Math.max(0, state.getLongOr("deposit", 0L)) / LiquidExperience.MB;
            long max = Math.max(0, state.getLongOr("network", 0L)) / LiquidExperience.MB;
            long amount = Math.clamp(delta, min, max);
            var quote = amount > 0 ? tipGood(text("quote", amount, amount * LiquidExperience.MB))
                    : amount < 0 ? tipInfo(text("quote", amount, amount * LiquidExperience.MB))
                    : tipMuted(text("quote", amount, amount * LiquidExperience.MB));
            var lines = new ArrayList<Component>(5);
            lines.add(title);
            lines.add(quote);
            if (compact) {
                lines.add(tipWarn(points()));
                lines.add(tipInfo(text("liquid", state.getLongOr("network", 0L))));
            }
            var last = result();
            if (last != null) lines.add(last);
            return lines;
        }
    }
}
