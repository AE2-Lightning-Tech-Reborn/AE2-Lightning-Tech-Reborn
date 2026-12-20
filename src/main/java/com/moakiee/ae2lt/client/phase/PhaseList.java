package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;
import static com.moakiee.ae2lt.client.phase.PhaseUi.ROW;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

import appeng.client.gui.widgets.Scrollbar;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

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
            ui.button(graphics, "forms:" + section, start, top, end - start, tr("section." + section),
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
        int count = Math.ceilDiv(lines.size(), columns);
        int listWidth = width - (count > visible ? 10 : 0);
        ui.panel(graphics, left, top, listWidth, height);
        int first = ui.scroll(graphics, bar, left, top, width, height, count - visible);
        if (lines.isEmpty()) {
            var message = tr(page == Page.MODULES && filter.isEmpty() ? "no_settings" : "nothing");
            ui.centered(graphics, message, left + 5, top + height / 2 - 4, width - 10, PhaseUi.TEXT);
        }
        int cell = listWidth / columns;
        if (columns == 2) graphics.fill(left + cell - 1, top, left + cell, top + height, PhaseUi.HEADER);
        for (int index = 0; index < visible * columns && first * columns + index < lines.size(); index++) {
            var line = lines.get(first * columns + index);
            int at = top + index / columns * ROW;
            if (line.row() == null) {
                graphics.fill(left, at, left + listWidth, at + ROW, PhaseUi.HEADER);
                graphics.fill(left + 4, at + 5, left + 6, at + 14, PhaseUi.ACCENT);
                ui.text(graphics, tr("section." + line.section()), left + 10, at + 5, listWidth - 14, PhaseUi.TEXT);
            } else {
                int start = left + index % columns * cell;
                int space = cell - (columns - 1);
                if (index / columns % 2 == 1) graphics.fill(start, at, start + space, at + ROW, PhaseUi.STRIPE);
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
        ui.row(graphics, left, top, width, ROW, row == selection || marked, row.state());
        ui.area("row:" + name, left, top, width, ROW, () -> click(row), tip);
        graphics.renderItem(row.icon().getDefaultInstance(), left + 4, top + 1);
        int right = left + width - 3;
        int textLeft = left + 23;
        if (row.buttons().stream().anyMatch(Button::menu)) {
            int anchor = right - 18;
            ui.button(graphics, "menu:" + name, anchor, top + 1, 18, Component.literal("…"), false,
                    () -> screen.menu(row, anchor, top + ROW), tr("ui.more"));
            right = anchor - 2;
        }
        if (row.move() >= 0) {
            for (int direction : new int[] {1, -1}) {
                var arrow = Component.literal(direction < 0 ? "▲" : "▼");
                ui.button(graphics, (direction < 0 ? "up:" : "down:") + name, right - 16, top + 1, 16, arrow,
                        false, () -> screen.send(row.move(), "", direction), tr(direction < 0 ? "b.up" : "b.down"));
                right -= 18;
            }
        }
        var actions = row.buttons().stream().filter(action -> !action.menu()).toList();
        int available = right - textLeft - 40 - (row.check() >= 0 ? 24 : 0);
        int needed = 0;
        for (var action : actions) needed += ui.font.width(screen.label(action)) + 11;
        for (var action : actions.reversed()) {
            int desired = ui.font.width(screen.label(action)) + 11;
            int size = needed <= available ? desired : Math.max(18, available * desired / needed);
            screen.action(graphics, row, action, right - size + 2, top + 1, size - 2);
            right -= size;
        }
        if (row.check() >= 0) {
            ui.checkbox(graphics, right - 22, top + 3, row.check() == 1);
            ui.area("check:" + name, right - 22, top + 1, 22, PhaseUi.BUTTON,
                    row.toggle() < 0 ? () -> click(row) : () -> screen.send(row.toggle(), "", 0), null);
            right -= 24;
        }
        ui.text(graphics, row.title(), textLeft, top + 5, right - textLeft - 2,
                row.state() < 0 ? PhaseUi.MUTED : PhaseUi.TEXT);
    }
}
