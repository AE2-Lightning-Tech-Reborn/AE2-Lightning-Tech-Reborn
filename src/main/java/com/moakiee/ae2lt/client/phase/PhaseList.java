package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;
import static com.moakiee.ae2lt.client.phase.PhaseUi.ROW;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import appeng.client.gui.Icon;
import appeng.client.gui.widgets.Scrollbar;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

final class PhaseList {
    private static final List<String> FORM_TABS = List.of("form", "mine", "use");
    private static final List<String> FILTERS = List.of("all", "on", "available", "paused", "conflict");
    private static final List<String> SORTS = List.of("default", "name", "state");
    private static final int SOCKET_ROW_HEIGHT = 25;
    private final PhaseScreen screen;
    private final PhaseModuleGroups modules = new PhaseModuleGroups();
    private record Location(Item gear, Page page, String section) {}
    private final Map<Location, Scrollbar> positions = new HashMap<>();
    private final Map<String, Integer> enchantOrder = new HashMap<>();
    private Scrollbar bar;
    private Location location;
    private List<Row> sockets = List.of();
    private int selectedSocket = -1;
    private String filterMode = FILTERS.get(0);
    private String sortMode = SORTS.get(0);
    private EffectCache effects;
    private String group = "form";
    private Row selection;
    private long lastClick;

    PhaseList(PhaseScreen screen) {
        this.screen = screen;
    }

    void reset() {
        if (bar != null) bar.setCurrentScroll(0);
        selection = null;
        effects = null;
    }

    void leave() {
        enchantOrder.clear();
        effects = null;
        filterMode = FILTERS.get(0);
        sortMode = SORTS.get(0);
        selection = null;
        location = null;
        selectedSocket = -1;
    }

    void clearPositions() {
        positions.clear();
        leave();
    }

    private void enter(Item gear, Page page) {
        var next = new Location(gear, page, page == Page.FORMS ? group : "");
        if (next.equals(location)) return;
        selection = null;
        selectedSocket = -1;
        enchantOrder.clear();
        effects = null;
        location = next;
        bar = positions.computeIfAbsent(next, ignored -> new Scrollbar(Scrollbar.SMALL));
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
                    }, section.equals("form") ? null : tr("priority_hint"));
        }
    }

    record Line(String section, Row row, PhaseModuleGroups.Group module) {}
    private record EffectCache(List<Row> source, Page page, String query, String language, List<Line> lines) {}

    private boolean visible(Row row) {
        if (row.page() != Page.ENCHANT && row.page() != Page.MYTHIC) return true;
        return switch (filterMode) {
            case "on" -> row.check() == 1 && row.state() >= 0 && !row.section().equals("gems");
            case "available" -> row.state() >= 0 && row.state() != 2 && (row.click() != null || !row.buttons().isEmpty());
            case "paused" -> row.state() < 0;
            case "conflict" -> row.state() == 2;
            default -> true;
        };
    }

    private static boolean matches(Row row, String filter) {
        return filter.isEmpty() || row.title().getString().toLowerCase(Locale.ROOT).contains(filter)
                || row.optionKey().toLowerCase(Locale.ROOT).contains(filter)
                || row.hint().getString().toLowerCase(Locale.ROOT).contains(filter);
    }

    private static String step(List<String> modes, String current, int direction) {
        return modes.get(Math.floorMod(modes.indexOf(current) + direction, modes.size()));
    }

    boolean cycle(String id, int direction) {
        if (id.startsWith("filter:")) filterMode = step(FILTERS, filterMode, direction);
        else if (id.startsWith("sort:")) sortMode = step(SORTS, sortMode, direction);
        else return false;
        reset();
        return true;
    }

    private void cycleButton(PhaseUi ui, GuiGraphics graphics, int left, int top, int width,
                             String kind, List<String> modes, String current) {
        String id = kind + ":" + current;
        var label = tr(kind + ".current", tr(kind + "." + current));
        var tip = tr("cycle_hint", tr(kind + "." + step(modes, current, 1)), tr(kind + "." + step(modes, current, -1)));
        ui.button(graphics, id, left, top, width, label, !current.equals(modes.get(0)), () -> cycle(id, 1), tip);
    }

    boolean removeGem(String hit) {
        for (int index = 0; index < sockets.size(); index++) {
            if (!hit.equals("socket:" + index)) continue;
            var remove = sockets.get(index).buttons().stream().filter(button -> button.label().equals("remove")).findFirst();
            remove.ifPresent(screen::press);
            return true;
        }
        return false;
    }

    private int sockets(PhaseUi ui, GuiGraphics graphics, int left, int firstTop, int width) {
        int columns = Math.min(4, sockets.size());
        int active = -1;
        for (int index = 0; index < sockets.size(); index++) {
            var socket = sockets.get(index);
            boolean selected = socket.state() > 0;
            boolean filled = !socket.buttons().isEmpty();
            if (selected) active = index;
            int column = index % columns;
            int top = firstTop + index / columns * SOCKET_ROW_HEIGHT;
            int start = left + column * (width + 3) / columns;
            int end = left + (column + 1) * (width + 3) / columns - 3;
            boolean light = ui.row(graphics, start, top, end - start, 22, selected, filled ? 1 : 0);
            int color = light ? PhaseUi.INK : filled ? PhaseUi.ACTIVE : PhaseUi.MUTED;
            graphics.drawString(ui.font, Integer.toString(index + 1), start + 4, top + 7, color, false);
            if (filled) graphics.renderItem(socket.iconStack(), start + 12, top + 3);
            int textLeft = start + (filled ? 30 : 13);
            int available = end - textLeft - 3;
            String title = socket.title().getString();
            if (ui.font.width(title) <= available) {
                ui.text(graphics, socket.title(), textLeft, top + 7, available, color);
            } else if (available >= 10) {
                String prefix = ui.font.plainSubstrByWidth(title, available);
                int split = prefix.lastIndexOf(' ') + 1;
                if (split == 0) split = ui.font.plainSubstrByWidth(title, ui.font.width(title) / 2).length();
                if (split == 0 || split > prefix.length() || ui.font.width(title.substring(split)) > available) split = prefix.length();
                ui.text(graphics, Component.literal(title.substring(0, split).strip()), textLeft, top + 2, available, color);
                ui.text(graphics, Component.literal(title.substring(split).strip()), textLeft, top + 12, available, color);
            }
            ui.area("socket:" + index, start, top, end - start, 22, () -> screen.press(socket.click()),
                    socket.title().copy().append("\n").append(socket.hint()));
        }
        if (active != selectedSocket && active >= 0) {
            reset();
            filterMode = FILTERS.get(0);
        }
        selectedSocket = active;
        return ((sockets.size() + columns - 1) / columns) * SOCKET_ROW_HEIGHT;
    }

    private static int stateOrder(Row row) {
        if (row.state() < 0) return 3;
        if (row.check() == 1) return 0;
        return row.state() == 2 ? 2 : 1;
    }

    private static String sortName(Row row) {
        return (row.value() == null ? row.title() : row.value()).getString();
    }

    private static String gemType(Row row) {
        String key = row.optionKey();
        int purity = key.lastIndexOf('@');
        return purity < 0 ? key : key.substring(0, purity);
    }

    List<Line> lines(List<Row> rows, Page page, String filter, String language) {
        boolean sortable = page == Page.ENCHANT || page == Page.MYTHIC;
        if (effects != null && effects.source() == rows && effects.page() == page
                && effects.query().equals(filter) && effects.language().equals(language)) return effects.lines();
        Comparator<Row> order = switch (sortMode) {
            case "name" -> Comparator.comparing(PhaseList::sortName, Collator.getInstance(Locale.forLanguageTag(language.replace('_', '-'))));
            case "state" -> Comparator.comparingInt(PhaseList::stateOrder);
            default -> null;
        };
        var gemHeads = new HashMap<String, Row>();
        var sections = new LinkedHashMap<String, List<Row>>();
        for (var row : rows) {
            if (row.page() != page || page == Page.FORMS && !group.equals(row.section())) continue;
            if (page == Page.MYTHIC && (row.section().equals("sockets") || row.section().equals("myth"))) continue;
            if (page == Page.MYTHIC && row.section().equals("gems")) {
                if (row.check() >= 0) {
                    if (filterMode.equals("all")) sections.computeIfAbsent("gems", key -> new ArrayList<>());
                    continue;
                }
                if (order != null) gemHeads.putIfAbsent(gemType(row), row);
            }
            if (page == Page.ENCHANT) enchantOrder.putIfAbsent(row.optionKey(), enchantOrder.size());
            if (!visible(row) || row.moduleId().isEmpty() && !matches(row, filter)) continue;
            sections.computeIfAbsent(row.section(), key -> new ArrayList<>()).add(row);
        }
        var result = new ArrayList<Line>();
        sections.forEach((section, items) -> {
            if (page == Page.ENCHANT) items.sort(Comparator.comparingInt(row -> enchantOrder.get(row.optionKey())));
            if (sortable && order != null && items.size() > 1) {
                if (section.equals("gems")) items.sort(Comparator.comparing(row -> gemHeads.get(gemType(row)), order));
                else if (section.equals("affix") && items.get(0).check() < 0) items.subList(1, items.size()).sort(order);
                else items.sort(order);
            }
            if (items.stream().anyMatch(row -> !row.moduleId().isEmpty())) {
                for (var module : modules.filter(items, filter)) {
                    result.add(new Line(section, module.header(), module));
                    for (var child : module.visible()) result.add(new Line(section, child, module));
                }
            } else {
                if (page != Page.FORMS && page != Page.GROUPS && !section.equals("affix")) result.add(new Line(section, null, null));
                for (var item : items) result.add(new Line(section, item, null));
            }
        });
        if (sortable) effects = new EffectCache(rows, page, filter, language, result);
        return result;
    }

    void draw(PhaseUi ui, GuiGraphics graphics, List<Row> rows, Page page, Item gear, String filter,
              int left, int top, int width, int height) {
        enter(gear, page);
        sockets = page == Page.MYTHIC ? rows.stream().filter(row -> row.section().equals("sockets")).toList() : List.of();
        if (!sockets.isEmpty()) {
            int socketHeight = sockets(ui, graphics, left, top, width);
            top += socketHeight;
            height -= socketHeight;
        }
        if ((page == Page.ENCHANT || page == Page.MYTHIC) && height >= 62) {
            int split = (width - 3) / 2;
            cycleButton(ui, graphics, left, top, split, "filter", FILTERS, filterMode);
            cycleButton(ui, graphics, left + split + 3, top, width - split - 3, "sort", SORTS, sortMode);
            top += 19;
            height -= 19;
        }
        if (page == Page.FORMS) {
            categories(ui, graphics, left, top, width);
            top += 21;
            height -= 21;
        }
        var lines = lines(rows, page, filter, Minecraft.getInstance().options.languageCode);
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
                if (line.section().equals("gems")) {
                    var summary = rows.stream().filter(row -> row.section().equals("myth")).findFirst().orElse(null);
                    var compatible = rows.stream().filter(row -> row.section().equals("gems") && row.check() >= 0).findFirst().orElse(null);
                    ui.text(graphics, summary == null ? tr("section.gems") : summary.title(), left + 10, at + 6, listWidth - 83, PhaseUi.TEXT);
                    if (summary != null) ui.area("myth:summary", left, at, listWidth - 69, ROW, null, summary.hint());
                    if (compatible != null) ui.button(graphics, "myth:compatible", left + listWidth - 68, at + 2, 65,
                            tr("filter.compatible"), compatible.check() > 0, () -> screen.press(compatible.click()),
                            compatible.title());
                } else ui.text(graphics, tr("section." + line.section()), left + 10, at + 6, listWidth - 14, PhaseUi.TEXT);
                if (line.section().equals("gun")) ui.area("gun", left, at, listWidth, ROW, null, tr("gun_hint"));
            } else if (line.module() != null) {
                drawModule(ui, graphics, line.module(), line.row(), filter.isEmpty(), left, at, listWidth);
            } else {
                int col = index % columns;
                int start = columns == 2 && col == 1 ? left + cell + 1 : left;
                int space = columns == 2 && col == 1 ? listWidth - cell - 1 : cell;
                drawRow(ui, graphics, line.row(), start, at, space);
            }
        }
    }

    private void drawModule(PhaseUi ui, GuiGraphics graphics, PhaseModuleGroups.Group module, Row row,
                            boolean unfiltered, int left, int top, int width) {
        boolean header = row == module.header();
        boolean pending = !header && module.header().check() == 0;
        boolean fold = header && module.count() > 0;
        String id = header ? row.moduleId() : row.moduleId() + "/" + row.optionKey();
        boolean light = ui.row(graphics, left, top, width, ROW, false, header ? row.state() : 0);
        int color = light ? PhaseUi.INK : PhaseUi.TEXT;
        int muted = light ? PhaseUi.MUTED_LIGHT : PhaseUi.MUTED;
        int start = left + 33;
        int right = left + width - 4;
        if (header) {
            if (fold) graphics.drawString(ui.font, module.expanded() ? "▾" : "▸", left + 5, top + 6, color, false);
            graphics.renderItem(row.icon().getDefaultInstance(), left + 14, top + 2);
        } else {
            boolean last = row == module.visible().get(module.visible().size() - 1);
            ui.vDivider(graphics, left + 21, top, last ? ROW / 2 : ROW);
            ui.divider(graphics, left + 21, top + ROW / 2, 8);
        }
        if (row.check() >= 0) {
            ui.checkbox(graphics, right - 22, top + 4, row.check() == 1);
            ui.area("check:" + id, right - 24, top + 2, 26, PhaseUi.BUTTON, () -> screen.press(row.click()), rowTip(row, false));
            right -= 27;
        } else if (row.value() != null) {
            int valueWidth = Mth.clamp(width / 2 - 28, 36, 72);
            ui.button(graphics, "next:" + id, right - 16, top + 2, 16, Component.literal("›"), false,
                    () -> screen.send(row.action(), "", 1), null);
            right -= 17 + valueWidth;
            ui.button(graphics, "value:" + id, right, top + 2, valueWidth, row.value(), false,
                    () -> screen.press(row.click()), null);
            right -= 17;
            ui.button(graphics, "prev:" + id, right, top + 2, 16, Component.literal("‹"), false,
                    () -> screen.send(row.action(), "", -1), null);
            right -= 4;
        }
        var buttons = row.buttons();
        for (int i = buttons.size() - 1; i >= 0; i--) {
            var action = buttons.get(i);
            int size = Mth.clamp(ui.font.width(screen.label(action)) + 9, 26, Math.max(26, (width - 144) / 2));
            right -= size;
            screen.action(graphics, row, action, right, top + 2, size);
            right -= 3;
        }
        int labelRight = right;
        var caption = pending ? tr("module_pending") : fold ? tr("module_count", module.count()) : null;
        if (caption != null && !pending && ui.font.width(row.title()) + ui.font.width(caption) + 5 <= right - start) {
            int size = ui.font.width(caption);
            ui.text(graphics, caption, right - size, top + 6, size, muted);
            right -= size + 5;
            caption = null;
        }
        ui.area("module:" + id, left, top, labelRight - left, ROW,
                fold && unfiltered ? () -> modules.toggle(id) : null, rowTip(row, ui.font.width(row.title()) > right - start));
        ui.text(graphics, row.title(), start, top + (caption == null ? 6 : 1), right - start, color);
        if (caption != null) ui.text(graphics, caption, start, top + 11, right - start, muted);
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

    static Component rowTip(Row row, boolean clipped) {
        boolean hasHint = !row.hint().getString().isBlank();
        if (!clipped) return hasHint ? row.hint() : null;
        if (!hasHint) return row.title();
        return Component.empty().append(row.title().copy().withStyle(style -> style.withColor(PhaseUi.ACCENT & 0xffffff)))
                .append("\n").append(row.hint());
    }

    private void drawRow(PhaseUi ui, GuiGraphics graphics, Row row, int left, int top, int width) {
        String name = row.title().getString();
        boolean marked = row.state() == 1;
        boolean light = ui.row(graphics, left, top, width, ROW, row == selection || marked, row.state());
        if (row.state() == 2) GuiSprite.COMMON_ACCENT_RED.draw(graphics, left, top, 2, ROW);
        boolean actionable = row.click() != null || row.toggle() >= 0
                || row.buttons().stream().anyMatch(action -> action.label().equals("manage"));
        boolean gun = row.page() == Page.MODULES && row.section().equals("gun");
        graphics.renderItem(row.iconStack(), left + 4, top + 2);
        int right = left + width - 3;
        int textLeft = left + 23;
        if (row.page() == Page.MODULES && row.value() != null) {
            int size = Math.min(width / 2, ui.font.width(row.value()) + 14);
            ui.button(graphics, "value:" + name, right - size, top + 2, size, row.value(), false,
                    () -> click(row), ui.font.width(row.value()) > size - 6 ? row.value() : row.hint());
            right -= size + 3;
        }
        if (row.buttons().stream().anyMatch(Button::menu)) {
            int anchor = right - 18;
            ui.button(graphics, "menu:" + name, anchor, top + 2, 18, Component.literal("…"), false,
                    () -> screen.menu(row, anchor, top + ROW), tr(row.section().equals("gems") ? "gem_hint" : "ui.more"));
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
        int textWidth = right - textLeft - 2 - (row.check() >= 0 ? 26 : 0);
        var tip = rowTip(row, ui.font.width(row.title()) > textWidth || name.contains("\n"));
        if (row.check() >= 0) {
            ui.checkbox(graphics, right - 22, top + 4, row.check() == 1);
            ui.area("check:" + name, right - 22, top + 2, 22, PhaseUi.BUTTON,
                    row.toggle() >= 0 ? () -> screen.send(row.toggle(), "", 0) : actionable ? () -> click(row) : null, tip);
            right -= 26;
        }
        ui.area("row:" + name, left, top, right - left, ROW, actionable && !gun ? () -> click(row) : null, tip);
        ui.text(graphics, row.title(), textLeft, top + 6, textWidth,
                row.state() < 0 ? (light ? PhaseUi.MUTED_LIGHT : PhaseUi.MUTED)
                        : (light ? PhaseUi.INK : PhaseUi.TEXT));
    }
}
