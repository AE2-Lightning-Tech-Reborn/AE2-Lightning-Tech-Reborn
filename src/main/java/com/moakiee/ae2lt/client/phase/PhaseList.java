package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;
import static com.moakiee.ae2lt.client.phase.PhaseUi.ROW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.Scrollbar;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

final class PhaseList {
    private static final List<String> FORM_TABS = List.of("form", "mine", "use");
    private final PhaseScreen screen;
    private final Scrollbar bar = new Scrollbar(Scrollbar.SMALL);
    private String group = "form";
    private Row selection;
    private long lastClick;

    PhaseList(PhaseScreen screen) {
        this.screen = screen;
    }

    void reset() {
        bar.setCurrentScroll(0);
        selection = null;
    }

    private void categories(PhaseUi ui, GuiGraphics graphics, int left, int top, int width) {
        for (int index = 0; index < FORM_TABS.size(); index++) {
            String section = FORM_TABS.get(index);
            int start = left + index * (width + 3) / FORM_TABS.size();
            int end = left + (index + 1) * (width + 3) / FORM_TABS.size() - 3;
            ui.tabButton(graphics, "forms:" + section, start, top, end - start, tr("section." + section),
                    section.equals(group), () -> {
                        group = section;
                        screen.clearSearch();
                        reset();
                    }, null);
        }
    }

    private record Line(String section, Row row) {}

    private List<Line> lines(List<Row> rows, Page page, String filter) {
        var sections = new LinkedHashMap<String, List<Row>>();
        for (var row : rows) {
            if (row.page() != page || page == Page.FORMS && !group.equals(row.section())) continue;
            if (!filter.isEmpty() && !row.title().getString().toLowerCase(Locale.ROOT).contains(filter)) continue;
            sections.computeIfAbsent(row.section(), key -> new ArrayList<>()).add(row);
        }
        var result = new ArrayList<Line>();
        sections.forEach((section, items) -> {
            if (page != Page.FORMS) result.add(new Line(section, null));
            for (var item : items) result.add(new Line(section, item));
        });
        return result;
    }

    void draw(PhaseUi ui, GuiGraphics graphics, List<Row> rows, Page page, String filter,
              int left, int top, int width, int height) {
        if (page == Page.FORMS) {
            categories(ui, graphics, left, top, width);
            top += 21;
            height -= 21;
        }
        var lines = lines(rows, page, filter);
        int visible = Math.max(1, height / ROW);
        int columns = page == Page.FORMS && group.equals("form") && width >= 250 ? 2 : 1;
        int count = (lines.size() + columns - 1) / columns;
        int listWidth = width - (count > visible ? 10 : 0);
        ui.panel(graphics, left, top, listWidth, height);
        int first = ui.scroll(graphics, bar, left, top, width, height, count - visible);
        if (lines.isEmpty()) {
            var message = tr(page == Page.MODULES && filter.isEmpty() ? "no_settings" : "nothing");
            ui.centered(graphics, message, left + 5, top + height / 2 - 4, width - 10, PhaseUi.TEXT);
        }
        int cell = columns == 2 ? (listWidth - 1) / 2 : listWidth;
        if (columns == 2) ui.vDivider(graphics, left + cell, top, height);
        for (int index = 0; index < visible * columns && first * columns + index < lines.size(); index++) {
            var line = lines.get(first * columns + index);
            int at = top + index / columns * ROW;
            if (line.row() == null) {
                ui.headerBar(graphics, left, at, listWidth, ROW);
                GuiSprite.COMMON_ACCENT_SKY.draw(graphics, left + 4, at + 5, 2, 10);
                ui.text(graphics, tr("section." + line.section()), left + 10, at + 6, listWidth - 14, PhaseUi.TEXT);
            } else {
                int col = index % columns;
                int start = columns == 2 && col == 1 ? left + cell + 1 : left;
                int space = columns == 2 && col == 1 ? listWidth - cell - 1 : cell;
                drawRow(ui, graphics, line.row(), start, at, space);
            }
        }
    }

    private void click(Row row) {
        if (row.click() != null) {
            screen.press(row.click());
        } else if (row.toggle() >= 0) {
            screen.send(row.toggle(), "", 0);
        } else {
            long now = Util.getMillis();
            if (row == selection && now - lastClick < 300) {
                row.buttons().stream().filter(action -> action.label().equals("manage")).findFirst()
                        .ifPresent(screen::press);
            }
            selection = row;
            lastClick = now;
        }
    }

    private void drawRow(PhaseUi ui, GuiGraphics graphics, Row row, int left, int top, int width) {
        String name = row.title().getString();
        var tip = row.title().copy();
        if (!row.hint().getString().isBlank()) tip.append("\n").append(row.hint());
        boolean marked = row.state() > 0 && row.page() != Page.STORAGE;
        boolean light = ui.row(graphics, left, top, width, ROW, row == selection || marked, row.state());
        ui.area("row:" + name, left, top, width, ROW, () -> click(row), tip);
        graphics.renderItem(row.icon().getDefaultInstance(), left + 4, top + 2);
        int right = left + width - 3;
        int textLeft = left + 23;
        if (row.buttons().stream().anyMatch(Button::menu)) {
            int anchor = right - 18;
            ui.button(graphics, "menu:" + name, anchor, top + 2, 18, Component.literal("…"), false,
                    () -> screen.menu(row, anchor, top + ROW), tr("ui.more"));
            right = anchor - 3;
        }
        if (row.move() >= 0) {
            for (int direction : new int[] {1, -1}) {
                ui.iconButton(graphics, (direction < 0 ? "up:" : "down:") + name, right - 16, top + 2, 16,
                        direction < 0 ? Icon.ARROW_UP : Icon.ARROW_DOWN,
                        () -> screen.send(row.move(), "", direction), tr(direction < 0 ? "b.up" : "b.down"));
                right -= 19;
            }
        }
        var actions = row.buttons().stream().filter(action -> !action.menu()).toList();
        int available = right - textLeft - 40 - (row.check() >= 0 ? 26 : 0);
        int needed = 0;
        for (var action : actions) needed += ui.font.width(screen.label(action)) + 13;
        for (int i = actions.size() - 1; i >= 0; i--) {
            var action = actions.get(i);
            int desired = ui.font.width(screen.label(action)) + 13;
            int size = needed <= available ? desired : Math.max(21, available * desired / needed);
            screen.action(graphics, row, action, right - size + 3, top + 2, size - 3);
            right -= size;
        }
        if (row.check() >= 0) {
            ui.checkbox(graphics, right - 22, top + 4, row.check() == 1);
            ui.area("check:" + name, right - 22, top + 2, 22, PhaseUi.BUTTON,
                    row.toggle() < 0 ? () -> click(row) : () -> screen.send(row.toggle(), "", 0), null);
            right -= 26;
        }
        ui.text(graphics, row.title(), textLeft, top + 6, right - textLeft - 2,
                row.state() < 0 ? (light ? PhaseUi.MUTED_LIGHT : PhaseUi.MUTED)
                        : (light ? PhaseUi.INK : PhaseUi.TEXT));
    }
}
