package com.moakiee.ae2lt.client.machine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import com.mojang.blaze3d.platform.InputConstants;

import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.util.Icon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.phase.PhaseUi;
import com.moakiee.ae2lt.tiangong.OrderData;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;

final class WorkbenchOrders {
    private static final int WIDTH = 242;
    private static final int LEFT = 72;
    private static final int RIGHT = 79;
    private static final int RESULTS = WIDTH - RIGHT;
    private static final int BODY_TOP = 18;
    private static final int BODY_HEIGHT = 68;
    private static final int ROW_HEIGHT = 17;
    private static final int SCOPE_ROWS = BODY_HEIGHT / ROW_HEIGHT;
    private static final int FOOTER_TOP = 88;
    private static final int REFRESH_WIDTH = 48;

    private final Scrollbar scopeBar = new Scrollbar(Scrollbar.SMALL);
    private final Scrollbar resultBar = new Scrollbar(Scrollbar.SMALL);
    private AETextField search;
    private boolean searching, runningOpen, readyOpen, onlySelected;

    private static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase.todo." + key, args);
    }

    void init(ScreenStyle style, Font font) {
        String previous = search == null ? "" : search.getValue();
        search = new AETextField(style, font, 0, 0, 92, 12);
        search.setBordered(false);
        search.setPlaceholder(tr("search"));
        search.setMaxLength(64);
        search.setResponder(value -> {
            onlySelected = false;
            resultBar.setCurrentScroll(0);
        });
        if (!previous.isEmpty()) search.setValue(previous);
        search.setFocused(searching);
    }

    int count(View view) {
        if (view == null) return 0;
        boolean selected = false;
        int total = 0;
        for (var row : view.rows()) {
            if (row.page() != Page.ORDERS) continue;
            if ((OrderData.PICK.equals(row.section()) || OrderData.CUSTOM.equals(row.section())) && row.check() == 1)
                selected = true;
            if (OrderData.needsAction(row.section())) total++;
        }
        return selected ? total : 0;
    }

    void render(PhaseUi ui, GuiGraphicsExtractor graphics, int left, int top, View view, Consumer<Button> send) {
        var scope = new ArrayList<Row>();
        var results = new ArrayList<Row>();
        Row execute = null;
        if (view != null) for (var row : view.rows()) {
            if (row.page() != Page.ORDERS) continue;
            switch (row.section()) {
                case OrderData.PICK, OrderData.CUSTOM -> scope.add(row);
                case OrderData.EXECUTE -> execute = row;
                case OrderData.STOCK, OrderData.CRAFT, OrderData.BLOCKED, OrderData.PROGRESS, OrderData.READY -> results.add(row);
            }
        }
        ui.text(graphics, tr("scope"), left + 1, top + 4, LEFT - 2, ui.dark);
        renderScope(ui, graphics, left, top + BODY_TOP, scope, send);
        if (execute == null) {
            stopSearch();
            onlySelected = false;
            resultBar.setCurrentScroll(0);
            ui.panel(graphics, left + RIGHT, top + BODY_TOP, RESULTS, BODY_HEIGHT);
            empty(ui, graphics, left + RIGHT, top + BODY_TOP, RESULTS, BODY_HEIGHT, tr(scope.isEmpty() ? "save" : "pick"));
            return;
        }
        header(ui, graphics, left + RIGHT, top, view, results.size(), execute, send);
        String query = searching && search != null ? search.getValue().strip().toLowerCase(Locale.ROOT) : "";
        var visible = new ArrayList<Row>();
        int hidden = 0, running = 0, ready = 0;
        for (var row : results) {
            if (onlySelected) {
                if (row.check() == 1) visible.add(row);
                continue;
            }
            if (!query.isEmpty() && !row.title().getString().toLowerCase(Locale.ROOT).contains(query)) {
                if (row.check() == 1) hidden++;
                continue;
            }
            if (OrderData.PROGRESS.equals(row.section())) {
                running++;
                if (!runningOpen && query.isEmpty()) continue;
            } else if (OrderData.READY.equals(row.section())) {
                ready++;
                if (!readyOpen && query.isEmpty()) continue;
            }
            visible.add(row);
        }
        boolean folds = query.isEmpty() && (running > 0 || ready > 0);
        int capacity = folds ? 3 : 4;
        int listHeight = capacity * ROW_HEIGHT;
        int excess = Math.max(0, visible.size() - capacity);
        int listWidth = excess > 0 ? RESULTS - 9 : RESULTS;
        int right = left + RIGHT;
        int listTop = top + BODY_TOP;
        ui.panel(graphics, right, listTop, listWidth, listHeight);
        int first = ui.scroll(graphics, resultBar, right, listTop, RESULTS, listHeight, excess);
        if (visible.isEmpty()) {
            empty(ui, graphics, right, listTop, listWidth, listHeight,
                    tr(onlySelected ? "choose" : !query.isEmpty() ? "empty" : running > 0 ? "waiting" : "complete"));
        }
        for (int index = first; index < Math.min(visible.size(), first + capacity); index++) {
            result(ui, graphics, visible.get(index), right, listTop + (index - first) * ROW_HEIGHT, listWidth, index, send);
        }
        if (folds) {
            int foldTop = top + BODY_TOP + listHeight + 1;
            int half = running > 0 && ready > 0 ? (RESULTS - 3) / 2 : RESULTS;
            if (running > 0) {
                int target = visible.size() - (readyOpen ? ready : 0);
                ui.button(graphics, "orders:fold_progress", right, foldTop, half,
                        fold("progress", running, runningOpen), runningOpen, () -> {
                            runningOpen = !runningOpen;
                            resultBar.setCurrentScroll(runningOpen ? target : 0);
                        }, null);
            }
            if (ready > 0) {
                int x = running > 0 ? right + RESULTS - half : right;
                ui.button(graphics, "orders:fold_ready", x, foldTop, half,
                        fold("ready", ready, readyOpen), readyOpen, () -> {
                            readyOpen = !readyOpen;
                            resultBar.setCurrentScroll(readyOpen ? visible.size() : 0);
                        }, null);
            }
        }
        footer(ui, graphics, left, top + FOOTER_TOP, execute, results, hidden, send);
    }

    private void renderScope(PhaseUi ui, GuiGraphicsExtractor graphics, int left, int top, List<Row> scope, Consumer<Button> send) {
        int pinned = !scope.isEmpty() && OrderData.CUSTOM.equals(scope.getFirst().section()) ? 1 : 0;
        int excess = Math.max(0, scope.size() - SCOPE_ROWS);
        int listWidth = excess > 0 ? LEFT - 9 : LEFT;
        ui.panel(graphics, left, top, listWidth, BODY_HEIGHT);
        int offset = ui.scroll(graphics, scopeBar, left, top + pinned * ROW_HEIGHT,
                LEFT, BODY_HEIGHT - pinned * ROW_HEIGHT, excess);
        int shown = Math.min(scope.size(), SCOPE_ROWS);
        for (int index = 0; index < shown; index++) {
            var row = scope.get(index < pinned ? index : index + offset);
            int rowTop = top + index * ROW_HEIGHT;
            boolean checked = row.check() == 1;
            boolean light = ui.row(graphics, left, rowTop, listWidth, ROW_HEIGHT, checked, checked ? 1 : 0);
            if (checked) GuiSprite.FREQUENCY_TOOLTIP_CHECK.draw(graphics, left + listWidth - 10, rowTop + 5, 7, 6);
            int textWidth = listWidth - (checked ? 16 : 8);
            ui.text(graphics, row.title(), left + 5, rowTop + 5, textWidth, light ? PhaseUi.INK : PhaseUi.TEXT);
            var tip = row.title().copy().append("\n").append(row.hint());
            ui.area("orders:scope:" + index, left, rowTop, listWidth, ROW_HEIGHT,
                    row.click() == null ? null : () -> send.accept(row.click()), tip);
        }
        if (pinned == 1 && scope.size() > 1) ui.divider(graphics, left, top + ROW_HEIGHT - 1, listWidth);
    }

    private static Component fold(String key, int count, boolean open) {
        return Component.literal(open ? "− " : "+ ").append(tr(key, count));
    }

    private void header(PhaseUi ui, GuiGraphicsExtractor graphics, int start, int top, View view, int size,
                        Row execute, Consumer<Button> send) {
        int refreshX = start + RESULTS - REFRESH_WIDTH;
        boolean showSearchToggle = size > 3 || searching;
        int titleEnd = showSearchToggle ? refreshX - 20 : refreshX - 2;
        int titleWidth = Math.max(20, titleEnd - start);
        if (!searching || search == null) {
            var title = view.failed() ? view.status() : tr("tasks", count(view));
            ui.text(graphics, title, start, top + 4, titleWidth, view.failed() ? ui.error : ui.dark);
            ui.area("orders:status", start, top, titleWidth, PhaseUi.BUTTON, null, title);
        } else {
            ui.field(graphics, search, start, top + 2, titleWidth);
        }
        if (showSearchToggle) {
            ui.iconButton(graphics, "orders:search", refreshX - 18, top, 16,
                    searching ? Icon.S_CLEAR : Icon.SEARCH_DEFAULT, this::toggleSearch, tr("search"));
        }
        ui.button(graphics, "orders:refresh", refreshX, top, REFRESH_WIDTH, tr("refresh"), false,
                execute.buttons().isEmpty() ? null : () -> send.accept(execute.buttons().getFirst()), null);
    }

    private void footer(PhaseUi ui, GuiGraphicsExtractor graphics, int left, int top, Row execute, List<Row> results,
                        int hidden, Consumer<Button> send) {
        int types = 0, total = 0;
        for (var row : results) {
            if (row.check() != 1 || row.counts() == null) continue;
            types++;
            total += row.counts().amount();
        }
        var selected = tr("selected", types, total);
        ui.text(graphics, selected, left + 1, top + 4, LEFT - 2, ui.dark);
        ui.area("orders:selected", left, top, LEFT, PhaseUi.BUTTON, null, selected);
        int right = left + RIGHT;
        int half = (RESULTS - 3) / 2;
        ui.button(graphics, "orders:execute", right, top, half, execute.title(), false,
                execute.click() == null ? null : () -> send.accept(execute.click()), tr("submit_hint"));
        var filter = onlySelected ? tr("show_all") : hidden > 0 ? tr("hidden", hidden) : tr("only");
        ui.button(graphics, "orders:filter", right + RESULTS - half, top, half, filter, onlySelected, () -> {
            onlySelected = !onlySelected;
            resultBar.setCurrentScroll(0);
        }, tr("filter_hint"));
    }

    private void result(PhaseUi ui, GuiGraphicsExtractor graphics, Row row, int start, int rowTop, int width,
                        int index, Consumer<Button> send) {
        boolean checked = row.check() == 1;
        int accent = row.state() < 0 ? -1 : checked ? 1 : 0;
        boolean light = ui.row(graphics, start, rowTop, width, ROW_HEIGHT, checked, accent);
        graphics.item(row.icon().getDefaultInstance(), start + 3, rowTop);
        int textLeft = start + 21;
        int textWidth = width - (row.check() >= 0 ? 48 : 25);
        int titleColor = light ? PhaseUi.INK : PhaseUi.TEXT;
        if (row.value() == null) {
            ui.text(graphics, row.title(), textLeft, rowTop + 5, textWidth, titleColor);
        } else {
            scaledText(ui.font, graphics, row.title(), textLeft, rowTop + 1, textWidth, 0.85f, titleColor);
            int subColor = row.state() < 0 ? (light ? PhaseUi.WARNING_LIGHT : PhaseUi.WARNING)
                    : row.check() >= 0 ? (light ? PhaseUi.ACTIVE_LIGHT : PhaseUi.ACTIVE)
                    : (light ? PhaseUi.MUTED_LIGHT : PhaseUi.MUTED);
            scaledText(ui.font, graphics, row.value(), textLeft, rowTop + 9, textWidth, 0.8f, subColor);
        }
        if (row.check() >= 0) ui.checkbox(graphics, start + width - 24, rowTop + 3, checked);
        var tip = row.title().copy();
        if (row.value() != null) tip.append("\n").append(row.value());
        tip.append("\n").append(row.hint());
        ui.area("orders:result:" + index, start, rowTop, width, ROW_HEIGHT,
                row.click() == null ? null : () -> send.accept(row.click()), tip);
    }

    private static void empty(PhaseUi ui, GuiGraphicsExtractor graphics, int left, int top, int width, int height, Component label) {
        var lines = ui.font.split(label, width - 12);
        int rowTop = top + (height - lines.size() * 10) / 2;
        for (var line : lines) {
            graphics.text(ui.font, line, left + (width - ui.font.width(line)) / 2, rowTop, PhaseUi.MUTED, false);
            rowTop += 10;
        }
    }

    private static void scaledText(Font font, GuiGraphicsExtractor graphics, Component label, int start, int rowTop,
                                   int width, float maxScale, int color) {
        String value = label.getString();
        float scale = Math.clamp((float) width / Math.max(1, font.width(value)), 0.75f, maxScale);
        if (font.width(value) * scale > width) {
            value = font.plainSubstrByWidth(value, (int) (width / scale) - font.width("…")) + "…";
        }
        graphics.pose().pushMatrix();
        graphics.pose().translate(start, rowTop);
        graphics.pose().scale(scale, scale);
        graphics.text(font, value, 0, 0, color, false);
        graphics.pose().popMatrix();
    }

    private void toggleSearch() {
        if (searching) {
            back();
            return;
        }
        searching = true;
        onlySelected = false;
        if (search != null) {
            search.setValue("");
            search.setFocused(true);
        }
    }

    private void stopSearch() {
        searching = false;
        if (search != null) {
            search.setValue("");
            search.setFocused(false);
        }
    }

    boolean mouseClicked(MouseButtonEvent event, boolean isDoubleClick) {
        if (!searching || search == null) return false;
        if (search.isMouseOver(event.x(), event.y())) {
            search.setFocused(true);
            search.mouseClicked(event, isDoubleClick);
            return true;
        }
        search.setFocused(false);
        return false;
    }

    boolean keyPressed(KeyEvent event) {
        if (!searching || search == null || !search.isFocused()) return false;
        if (event.key() == InputConstants.KEY_ESCAPE) return back();
        search.keyPressed(event);
        return true;
    }

    boolean charTyped(CharacterEvent event) {
        return searching && search != null && search.isFocused() && search.charTyped(event);
    }

    boolean back() {
        if (!searching && !onlySelected) return false;
        stopSearch();
        onlySelected = false;
        resultBar.setCurrentScroll(0);
        return true;
    }
}
