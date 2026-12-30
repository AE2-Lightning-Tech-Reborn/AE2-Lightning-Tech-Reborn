package com.moakiee.ae2lt.client.tianshu;

import static com.moakiee.ae2lt.client.tianshu.TerminalPanel.*;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.client.frequency.FrequencyCardBulkInput;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.logic.tianshu.terminal.ExperienceBalance;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkPage;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.registry.LiquidExperience;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import net.minecraft.network.chat.Component;

/** LDLib work-area controls for the terminal's experience page. */
final class ExperienceWorkPage {
    private static final String[] TRANSFERS = {"in1","in10","allIn","out1","out10","allOut","to","top"};
    private final TianshuCraftingTermMenu menu;
    private final Font font;
    private final int ink;
    private final boolean compact;
    private final int width;
    private final Button[] buttons = new Button[TRANSFERS.length];
    private UIElement container;
    private TextField target;
    private CompoundTag state = new CompoundTag();
    private String previous = "";
    private boolean loaded;

    ExperienceWorkPage(TianshuCraftingTermMenu menu, Font font, ScreenStyle style) {
        this.menu = menu;
        this.font = font;
        this.ink = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        compact = menu.hasCompactWorkArea();
        width = compact ? 93 : 156;
    }

    void mount(UIElement root, ScreenStyle style) {
        String preserved = target == null ? null : target.getRawText();
        container = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        var summary = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mouseX, mouseY, x, y, w, h, partial) -> drawSummary(graphics, (int) x, (int) y)));
        container.addChild(LdlibScreens.at(summary, 0, 0, width, 22));

        int[] colX = compact ? new int[]{0, 30, 64} : new int[]{0, 53, 106};
        int[] colW = compact ? new int[]{29, 33, 29} : new int[]{50, 50, 50};

        for (int i = 0; i < TRANSFERS.length; i++) {
            int index = i;
            var button = new Button();
            button.setId("xpAction" + i);
            LdlibForm.styleButton(button,
                    () -> label(TRANSFERS[index], modifiers(TRANSFERS[index]), compact),
                    () -> click(index));
            LdlibScreens.tooltip(button, () -> buttonTooltip(index));
            int dx;
            int dy;
            int w;
            if (i < 6) {
                int col = i % 3;
                dx = colX[col];
                dy = 23 + (i / 3) * 14;
                w = colW[col];
            } else {
                int col = i - 5;
                dx = colX[col];
                dy = 51;
                w = colW[col];
            }
            container.addChild(LdlibScreens.at(button, dx, dy, w, 12));
            buttons[i] = button;
        }

        target = new TextField().setAnyString();
        target.setId("xpTarget");
        target.setTextValidator(value -> value.length() <= 5
                && value.chars().allMatch(c -> c >= '0' && c <= '9'));
        LdlibForm.styleField(target, 12, () -> target.isActive());
        target.textFieldStyle(s -> s.textColor(style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB()));
        LdlibScreens.tooltip(target, () -> List.of(
                tipTitle(text("target")),
                tipMuted(Component.literal("0 .. " + ExperienceBalance.MAX_LEVEL))));
        if (preserved != null) {
            target.setText(preserved, false);
        }
        container.addChild(LdlibScreens.at(target, colX[0], 51, colW[0], 12));
        container.setVisible(false);
        root.addChild(LdlibScreens.at(container, compact ? 92 : 10, 0, width, 64));
    }

    private int level() {
        return target == null || target.getRawText().isEmpty() ? -1 : Integer.parseInt(target.getRawText());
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
        try {
            var response = TagParser.parseTag(previous);
            if (response.getInt("index") != -1 || !response.getBoolean("online")) return;
            state = response;
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException ignored) { return; }
        if (!loaded && target != null) {
            target.setText(Integer.toString(state.contains("target") ? state.getInt("target") : 30), false);
            loaded = true;
        }
    }

    void update(int imageHeight) {
        boolean open = menu.workPage == TianshuWorkPage.EXPERIENCE;
        if (open) read();
        else if (loaded || !previous.isEmpty()) { loaded = false; previous = ""; state = new CompoundTag(); }
        if (container == null || target == null) return;
        container.layout(l -> l.left(compact ? 92 : 10).top(imageHeight - 163));
        container.setVisible(open);
        boolean online = open && !state.isEmpty();
        target.setVisible(open);
        target.setActive(online);
        if (!online && target.isFocused()) target.blur();
        for (int i = 0; i < buttons.length; i++) {
            var b = buttons[i];
            if (b == null) continue;
            b.setVisible(open);
            boolean active = online;
            if (i >= 6) {
                active &= level() >= 0 && level() <= ExperienceBalance.MAX_LEVEL;
            }
            b.setActive(active);
        }
    }

    boolean isTargetFocused() {
        return target != null && target.isActive() && target.isVisible() && target.isFocused();
    }

    List<Component> buttonTooltip(int index) {
        String action = TRANSFERS[index];
        int keys = modifiers(action);
        var title = tipTitle(label(action, keys, false));
        if (state.isEmpty()) return List.of(title, tipError(text("offline")));
        if (("to".equals(action) || "top".equals(action)) && (level() < 0 || level() > ExperienceBalance.MAX_LEVEL))
            return List.of(title, tipError(text("thresholds")));
        var p = menu.getPlayer();
        long delta = ExperienceBalance.target(p.experienceLevel, p.experienceProgress, action, level(), keys)
                - ExperienceBalance.points(p.experienceLevel, p.experienceProgress);
        long min = -Math.max(0, state.getLong("deposit")) / LiquidExperience.MB;
        long max = Math.max(0, state.getLong("network")) / LiquidExperience.MB;
        long amount = Math.clamp(delta, min, max);
        var quote = amount > 0 ? tipGood(text("quote", amount, amount * LiquidExperience.MB))
                : amount < 0 ? tipInfo(text("quote", amount, amount * LiquidExperience.MB))
                : tipMuted(text("quote", amount, amount * LiquidExperience.MB));
        var lines = new ArrayList<Component>(5);
        lines.add(title);
        lines.add(quote);
        if (compact) {
            lines.add(tipWarn(points()));
            lines.add(tipInfo(text("liquid", state.getLong("network"))));
        }
        var last = result();
        if (last != null) lines.add(last);
        return lines;
    }

    private Component points() {
        var p = menu.getPlayer();
        int level = p.experienceLevel;
        long total = ExperienceBalance.points(level, p.experienceProgress);
        if (level < 0 || level > ExperienceBalance.MAX_LEVEL) return Component.literal(level + " Lv · " + total + " XP");
        return text("points", level, total - ExperienceBalance.start(level), ExperienceBalance.capacity(level), total);
    }

    private Component result() {
        long last = state.getLong("last");
        if (state.getLong("short") > 0 || state.getLong("mb") > 0)
            return tipWarn(text("shortfall", last, state.getLong("short"), state.getLong("mb")));
        return last == 0 ? null : tipMuted(text("last", last, last * LiquidExperience.MB));
    }

    private void drawSummary(GuiGraphics g, int x, int y) {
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
            var full = text("liquid", state.getLong("network")).getString();
            liquid = !compact && font.width(full) <= inner ? full : "ME " + state.getLong("network") + " mB";
            liquidColor = INK_ACCENT;
        }
        LdlibText.drawString(g, font, font.plainSubstrByWidth(summary, inner), x + 1, y + 2, ink, false);
        LdlibText.drawString(g, font, font.plainSubstrByWidth(liquid, inner), x + 1, y + 12, liquidColor, false);
    }
}
