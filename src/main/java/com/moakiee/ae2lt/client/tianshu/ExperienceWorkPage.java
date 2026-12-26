package com.moakiee.ae2lt.client.tianshu;

import static com.moakiee.ae2lt.client.tianshu.TerminalPanel.text;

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
import java.util.List;
import java.util.function.BiConsumer;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;

/** Controls share the terminal's native widget container, work area and menu lifetime. */
final class ExperienceWorkPage {
    private static final String[] TRANSFERS = {"in1","in10","allIn","out1","out10","allOut","to","top"};
    private final TianshuCraftingTermMenu menu;
    private final Font font;
    private final int color;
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
        color = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        compact = menu.hasCompactWorkArea();
        width = compact ? 93 : 156;
        for (int i = 0; i < buttons.length; i++) {
            buttons[i] = new Control(i);
            register.accept("xpAction" + i, buttons[i]);
        }
        target = new AETextField(style, font, 0, 0, 34, 11) {
            @Override public boolean isMouseOver(double x, double y) {
                return active && visible && super.isMouseOver(x, y);
            }
        };
        target.setBordered(false);
        target.setMaxLength(5);
        target.setFilter(value -> value.chars().allMatch(c -> c >= '0' && c <= '9'));
        target.setTooltipMessage(List.of(text("target")));
        register.accept("xpTarget", target);
    }

    private int level() {
        return target.getValue().isEmpty() ? -1 : Integer.parseInt(target.getValue());
    }

    private static int modifiers(String action) {
        if (ExperienceBalance.levelDelta(action, 0) == 0) return 0;
        return ExperienceBalance.modifiers(Screen.hasShiftDown(), FrequencyCardBulkInput.controlDown());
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
        menu.supply(new PersonalSupply.Edit(action, -1, 0, level(), 0, modifiers(action), -1, state.getInt("revision")));
    }

    private void read() {
        if (previous.equals(menu.supplyState)) return;
        previous = menu.supplyState;
        state = new CompoundTag();
        if (previous.isEmpty()) return;
        try { state = TagParser.parseTag(previous); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        if (!loaded) {
            target.setValue(Integer.toString(state.contains("target") ? state.getInt("target") : 30));
            loaded = true;
        }
    }

    void update(int left, int bottom) {
        boolean open = menu.workPage == TianshuWorkPage.EXPERIENCE;
        x = left + (compact ? 92 : 10);
        y = bottom - (compact ? 166 : 162);
        if (open) read();
        else { loaded = false; previous = ""; }
        int fieldWidth = compact ? 38 : 46;
        target.visible = open;
        target.active = open && !state.isEmpty();
        if (!target.active && target.isFocused()) target.setFocused(false);
        if (!open) {
            for (var b : buttons) b.active = b.visible = false;
            return;
        }
        target.setPosition(x+2, y+50);
        target.setWidth(fieldWidth-10);
        for (int i = 0; i < buttons.length; i++) {
            var b = buttons[i];
            b.visible = true;
            b.active = !state.isEmpty();
            if (i < 6) {
                // Leave room for three digits on the enhanced wireless terminal.
                int col = i % 3;
                int from = col * width / 3 + (compact && col == 2 ? 3 : 0);
                int until = (col + 1) * width / 3 + (compact && col == 1 ? 3 : 0);
                place(b, from, 17 + i / 3 * 15, until - from - 1);
            } else {
                int w = (width-fieldWidth)/2;
                place(b, fieldWidth+(i-6)*w, 47, w-1);
                b.active &= level() >= 0 && level() <= ExperienceBalance.MAX_LEVEL;
            }
        }
    }

    private void place(Control b, int dx, int dy, int w) {
        b.setPosition(x+dx, y+dy);
        b.setWidth(w);
    }

    AETextField focused() {
        return target.active && target.visible && target.isFocused() ? target : null;
    }

    private Component points() {
        var p = menu.getPlayer();
        int level = p.experienceLevel;
        long total = ExperienceBalance.points(level,p.experienceProgress);
        if (level < 0 || level > ExperienceBalance.MAX_LEVEL) return Component.literal(level + " Lv · " + total + " XP");
        return text("points",level,total-ExperienceBalance.start(level),ExperienceBalance.capacity(level),total);
    }

    private Component result() {
        long last = state.getLong("last");
        if (state.getLong("short") > 0 || state.getLong("mb") > 0)
            return text("shortfall",last,state.getLong("short"),state.getLong("mb"));
        return last == 0 ? null : text("last",last,last*LiquidExperience.MB);
    }

    void draw(GuiGraphics g) {
        var p = menu.getPlayer();
        var summary = points().getString();
        if (font.width(summary) > width)
            summary = p.experienceLevel + " Lv  " + ExperienceBalance.points(p.experienceLevel,p.experienceProgress) + " XP";
        String liquid = "ME  " + state.getLong("network") + " mB";
        if (state.isEmpty()) liquid = text("offline").getString();
        else if (!compact && font.width(text("liquid",state.getLong("network"))) <= width)
            liquid = text("liquid",state.getLong("network")).getString();
        g.drawString(font,font.plainSubstrByWidth(summary,width),x,y,color,false);
        g.drawString(font,font.plainSubstrByWidth(liquid,width),x,y+9,color,false);
    }

    private final class Control extends PanelButton implements ITooltip {
        private final int index;
        Control(int index) {
            super(0, 0, 16, 14, () -> label(TRANSFERS[index], modifiers(TRANSFERS[index]), compact),
                    () -> click(index));
            this.index = index;
        }
        @Override public Rect2i getTooltipArea() { return new Rect2i(getX(),getY(),getWidth(),getHeight()); }
        @Override public boolean isTooltipAreaVisible() { return visible; }
        @Override public List<Component> getTooltipMessage() {
            String action = TRANSFERS[index];
            int keys = modifiers(action);
            var title = label(action, keys, false);
            if (state.isEmpty()) return List.of(title,text("offline"));
            if (("to".equals(action) || "top".equals(action)) && (level() < 0 || level() > ExperienceBalance.MAX_LEVEL))
                return List.of(title,text("thresholds"));
            var p = menu.getPlayer();
            long delta = ExperienceBalance.target(p.experienceLevel, p.experienceProgress, action, level(), keys)
                    - ExperienceBalance.points(p.experienceLevel,p.experienceProgress);
            long min = -Math.max(0, state.getLong("deposit")) / LiquidExperience.MB;
            long max = Math.max(0, state.getLong("network")) / LiquidExperience.MB;
            long amount = Math.clamp(delta, min, max);
            var quote = text("quote",amount,amount*LiquidExperience.MB);
            var lines = new java.util.ArrayList<Component>(6);
            lines.add(title);
            lines.add(quote);
            if (compact) {
                lines.add(points());
                lines.add(text("liquid",state.getLong("network")));
            }
            var last = result();
            if (last != null) lines.add(last);
            if (ExperienceBalance.levelDelta(action, keys) != 0) lines.add(text("levelModifiers"));
            return lines;
        }
    }
}
