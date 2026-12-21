package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;

import java.util.List;
import java.util.Locale;

import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.Slot;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.PhaseProfile;

final class PhasePresets {
    private final PhaseScreen screen;
    private final Scrollbar names = new Scrollbar(Scrollbar.SMALL);
    private final Scrollbar details = new Scrollbar(Scrollbar.SMALL);
    private List<Row> saved = List.of();
    private Row custom;
    private Row save;
    private Row selected;
    private Row lastClick;
    private long lastTime;
    private boolean reveal;
    private String saving;
    private Draft draft;

    PhasePresets(PhaseScreen screen) {
        this.screen = screen;
    }

    private static List<Row> rows(View view, String section) {
        return view.rows().stream().filter(row -> row.page() == Page.PRESETS && row.section().equals(section)).toList();
    }

    void update(View view, boolean bankChanged) {
        var previous = selected;
        boolean wasCustom = selected == custom;
        custom = rows(view, "custom").stream().findFirst().orElse(null);
        save = rows(view, "save").stream().findFirst().orElse(null);
        saved = rows(view, "saved");
        selected = null;
        lastClick = null;
        draft = null;
        if (saving != null && !view.failed()) {
            selected = saved.stream().filter(row -> row.title().getString().equals(saving)).findFirst().orElse(null);
            reveal = true;
        }
        saving = null;
        if (selected == null && previous != null && !bankChanged) {
            selected = wasCustom ? custom : saved.stream().filter(row -> row.title().equals(previous.title()))
                    .findFirst().orElse(null);
        }
        if (selected == null) {
            selected = saved.stream().filter(row -> row.state() > 0).findFirst().orElse(custom);
            reveal = true;
        }
        if (reveal) details.setCurrentScroll(0);
    }

    void reset() {
        lastClick = null;
        names.setCurrentScroll(0);
        details.setCurrentScroll(0);
    }

    void draw(PhaseUi ui, GuiGraphics graphics, int left, int top, int width, int height, String filter) {
        int column = Mth.clamp(width * 38 / 100, 84, 124);
        int bottom = top + height;
        if (custom != null) {
            ui.panel(graphics, left, top, column, PhaseUi.ROW);
            choice(ui, graphics, custom, left, top, column);
        }
        int listTop = top + PhaseUi.ROW + 5;
        int available = bottom - PhaseUi.BUTTON - 5 - listTop;
        var shown = saved.stream().filter(row -> row.title().getString().toLowerCase(Locale.ROOT).contains(filter)).toList();
        int visible = Math.max(1, available / PhaseUi.ROW);
        int listWidth = column - (shown.size() > visible ? 10 : 0);
        ui.panel(graphics, left, listTop, listWidth, available);
        if (reveal && selected != null) {
            int index = shown.indexOf(selected);
            names.setRange(0, Math.max(0, shown.size() - visible), 1);
            if (index < names.getCurrentScroll() || index >= names.getCurrentScroll() + visible) {
                names.setCurrentScroll(Math.max(0, index - visible + 1));
            }
            reveal = false;
        }
        int first = ui.scroll(graphics, names, left, listTop, column, available, shown.size() - visible);
        for (int index = 0; index < visible && first + index < shown.size(); index++) {
            int line = listTop + index * PhaseUi.ROW;
            choice(ui, graphics, shown.get(first + index), left, line, listWidth);
        }
        if (shown.isEmpty()) {
            var empty = tr(saved.isEmpty() ? "no_presets" : "nothing");
            var lines = ui.font.split(empty, listWidth - 8);
            for (int index = 0; index < lines.size() && index < available / 11; index++) {
                graphics.drawCenteredString(ui.font, lines.get(index), left + listWidth / 2,
                        listTop + (available - lines.size() * 11) / 2 + index * 11, PhaseUi.MUTED);
            }
        }
        boolean enabled = save != null && save.state() >= 0 && save.action() >= 0;
        var add = tr("ui.new_preset", saved.size(), PhaseProfile.LIMIT);
        ui.button(graphics, "newPreset", left, bottom - PhaseUi.BUTTON, column, add, false,
                enabled ? () -> screen.newPreset(save) : null, enabled ? save.hint() : tr("ui.limit", PhaseProfile.LIMIT));
        if (selected != null) preview(ui, graphics, left + column + 7, top, width - column - 7, height);
    }

    private void choice(PhaseUi ui, GuiGraphics graphics, Row row, int left, int top, int width) {
        String name = row.title().getString();
        boolean menu = row.buttons().stream().anyMatch(Button::menu);
        int room = width - (menu ? 21 : 0);
        boolean light = ui.row(graphics, left, top, width, PhaseUi.ROW, row == selected, row.state());
        graphics.renderItem(row.icon().getDefaultInstance(), left + 4, top + 2);
        int textColor = row.state() < 0
                ? (light ? PhaseUi.WARNING_LIGHT : PhaseUi.WARNING)
                : (light ? PhaseUi.INK : PhaseUi.TEXT);
        ui.text(graphics, row.title(), left + 22, top + 6, room - 24, textColor);
        ui.area("row:" + name, left, top, room, PhaseUi.ROW, () -> {
            long now = Util.getMillis();
            if (row == lastClick && now - lastTime < 300) {
                lastClick = null;
                screen.press(row.click());
            } else {
                if (selected != row) details.setCurrentScroll(0);
                selected = lastClick = row;
                lastTime = now;
            }
        }, ui.font.width(row.title()) > room - 24 ? row.title() : null);
        if (menu) {
            int anchor = left + width - 20;
            ui.button(graphics, "menu:" + name, anchor, top + 2, 18, Component.literal("…"), false, () -> {
                if (selected != row) details.setCurrentScroll(0);
                selected = row;
                lastClick = null;
                screen.menu(row, anchor, top + PhaseUi.ROW);
            }, tr("ui.more"));
        }
    }

    private void preview(PhaseUi ui, GuiGraphics graphics, int left, int top, int width, int height) {
        var row = selected;
        ui.panel(graphics, left, top, width, PhaseUi.ROW);
        ui.headerBar(graphics, left, top, width, PhaseUi.ROW);
        graphics.renderItem(row.icon().getDefaultInstance(), left + 4, top + 2);
        var badge = tr(row.state() < 0 ? "ui.incomplete" : row.state() > 0 ? "section.current" : "ui.details");
        int badgeWidth = Math.min(width / 2, ui.font.width(badge) + 6);
        ui.text(graphics, badge, left + width - badgeWidth - 2, top + 6, badgeWidth - 3,
                row.state() < 0 ? PhaseUi.WARNING : row.state() > 0 ? PhaseUi.ACTIVE : PhaseUi.ACCENT);
        ui.text(graphics, row.title(), left + 23, top + 6, width - badgeWidth - 28, PhaseUi.TEXT);
        ui.area("preview", left, top, width, PhaseUi.ROW, null, row.title());
        var actions = row.buttons().stream().filter(button -> !button.menu()).toList();
        int bottom = top + height - PhaseUi.BUTTON;
        int actionTop = actions.isEmpty() ? bottom : bottom - PhaseUi.BUTTON - 3;
        int listTop = top + PhaseUi.ROW + 5;
        ui.paragraph(graphics, details, row.hint(), left, listTop, width, actionTop - 5 - listTop);
        int position = left;
        int remaining = width;
        for (int index = 0; index < actions.size(); index++) {
            var button = actions.get(index);
            int space = remaining - (actions.size() - index - 1) * 3;
            int size = index == actions.size() - 1 ? space : Math.min(ui.font.width(screen.label(button)) + 10,
                    space - (actions.size() - index - 1) * 35);
            screen.action(graphics, row, button, position, actionTop, size);
            position += size + 3;
            remaining -= size + 3;
        }
        ui.button(graphics, "applyPreset", left, bottom, width, tr("ui.apply"), false,
                row.click() == null ? null : () -> screen.press(row.click()), null);
    }

    void begin(View view) {
        draft = new Draft(view, save.check() == 1);
    }

    void cancel() {
        draft = null;
    }

    boolean creating() {
        return draft != null;
    }

    boolean valid() {
        return draft == null || draft.mask != 0 && !draft.icons.isEmpty();
    }

    int options(String name) {
        saving = name;
        return (draft.icon + 1) | (draft.includeForm ? 256 : 0) | draft.mask;
    }

    private static final class Draft {
        final List<Row> scope;
        final List<Slot> icons;
        int mask;
        int icon;
        boolean includeForm;

        Draft(View view, boolean includeForm) {
            scope = rows(view, "scope");
            icons = view.gear();
            this.includeForm = includeForm;
            for (int index = 0; index < icons.size(); index++) {
                if (icons.get(index).current()) icon = index;
            }
            for (int index = 0; index < scope.size(); index++) {
                if (scope.get(index).check() == 1) mask |= 1 << (index + 10);
            }
        }

        Component formChoice() {
            for (int index = 0; index < scope.size(); index++) {
                var row = scope.get(index);
                if ((mask & (1 << (index + 10))) != 0 && row.icon() == Gear.TOOL.item()) return row.value();
            }
            return null;
        }
    }

    int dialogHeight() {
        return draft.formChoice() == null ? 152 : 176;
    }

    void dialog(PhaseUi ui, GuiGraphics graphics, AETextField entry, int left, int top, int width) {
        ui.frame(graphics, left, top, width, dialogHeight());
        ui.text(graphics, tr("ui.create"), left + 9, top + 8, width - 18, ui.dark);
        ui.rule(graphics, left + 8, top + 20, width - 16);
        int fields = left + 74;
        ui.text(graphics, tr("name"), left + 10, top + 29, 61, ui.dark);
        ui.field(graphics, entry, fields, top + 27, Math.min(126, width - 84));
        ui.text(graphics, tr("ui.icon"), left + 10, top + 52, 61, ui.dark);
        var scope = tr("section.scope");
        ui.text(graphics, scope, left + 10, top + 79, 61, ui.dark);
        ui.area("scopeLabel", left + 9, top + 74, 62, 18, null, scope.copy().append("\n").append(tr("scope_hint")));
        for (int index = 0; index < draft.icons.size(); index++) {
            int option = index;
            var slot = draft.icons.get(index);
            ui.slot(graphics, "icon:" + index, fields + index * 22, top + 47, slot.icon(), draft.icon == index,
                    false, () -> draft.icon = option, slot.name());
        }
        for (int index = 0; index < draft.scope.size(); index++) {
            int bit = 1 << (index + 10);
            var row = draft.scope.get(index);
            boolean checked = (draft.mask & bit) != 0;
            ui.slot(graphics, "scope:" + index, fields + index * 22, top + 74, row.icon(), checked, checked,
                    () -> draft.mask ^= bit, row.title());
        }
        var switchTo = draft.formChoice();
        if (switchTo != null) {
            var keep = tr("b.toggle_form_on");
            var label = tr("save_form");
            int start = left + Math.max(44, ui.font.width(label) + 16);
            int space = left + width - start - 10;
            int keepWidth = Math.min(space / 2, ui.font.width(keep) + 14);
            ui.text(graphics, label, left + 10, top + 105, start - left - 12, ui.dark);
            ui.tabButton(graphics, "switchForm", start, top + 101, space - keepWidth - 3, switchTo,
                    draft.includeForm, () -> draft.includeForm = true, null);
            ui.tabButton(graphics, "keepForm", start + space - keepWidth, top + 101, keepWidth, keep,
                    !draft.includeForm, () -> draft.includeForm = false, tr("keep_form_hint"));
        }
        var hint = valid() ? tr("ui.save_source") : tr("ui.no_scope");
        var lines = ui.font.split(hint, width - 20);
        for (int index = 0; index < Math.min(2, lines.size()); index++) {
            graphics.drawString(ui.font, lines.get(index), left + 10, top + dialogHeight() - 52 + index * 11,
                    valid() ? ui.dark : ui.error, false);
        }
    }
}
