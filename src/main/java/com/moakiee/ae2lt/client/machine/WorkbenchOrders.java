package com.moakiee.ae2lt.client.machine;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Consumer;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.tiangong.OrderData;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;

final class WorkbenchOrders {
    private static final int WIDTH = 242, HEIGHT = 104, LEFT = 68, RIGHT = 70, RESULTS = WIDTH - RIGHT;
    private static final int INK = 0xff272d32, MUTED = 0xff50595d, ALERT = 0xff8c381e, ACTIVE = 0xff145335;
    private static final int PAPER = 0xffdedede, HOVER = 0xffadcde4, EDGE = 0xff888888;
    private final List<Hit> hits = new ArrayList<>();
    private int left, top, mouseX, mouseY, scopeOffset, resultOffset, scopeMax, resultMax;
    private boolean runningOpen, readyOpen, onlySelected;
    private EditBox search;
    private Font font;

    private record Hit(int left, int top, int width, int height, Component tip, Runnable action) {
        boolean contains(double mouseX, double mouseY) {
            return mouseX >= left && mouseY >= top && mouseX < left + width && mouseY < top + height;
        }
    }

    private static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase.todo." + key, args);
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

    void render(GuiGraphics graphics, int left, int top, int mouseX, int mouseY, View view, Consumer<Button> send) {
        this.left = left;
        this.top = top;
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        font = Minecraft.getInstance().font;
        hits.clear();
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
        graphics.fill(left, top, left + WIDTH, top + HEIGHT, 0xffc6c6c6);
        graphics.fill(left, top + 14, left + LEFT, top + 84, PAPER);
        graphics.fill(left + RIGHT, top + 14, left + WIDTH, top + 84, PAPER);
        text(graphics, tr("scope"), left + 3, top + 3, LEFT - 5, INK);
        int pinned = !scope.isEmpty() && OrderData.CUSTOM.equals(scope.getFirst().section()) ? 1 : 0;
        scopeMax = Math.max(0, scope.size() - 5);
        scopeOffset = Math.min(scopeOffset, scopeMax);
        for (int index = 0; index < Math.min(scope.size(), 5); index++) {
            var row = scope.get(index < pinned ? index : index + scopeOffset);
            int rowTop = top + 14 + index * 14;
            var tip = row.title().copy().append("\n").append(row.hint());
            if (hit(left, rowTop, LEFT - 2, 14, tip, () -> send.accept(row.click())))
                graphics.fill(left, rowTop, left + LEFT - 2, rowTop + 14, HOVER);
            check(graphics, left + 2, rowTop + 2, row.check());
            text(graphics, row.title(), left + 14, rowTop + 3, LEFT - 18, INK);
        }
        bar(graphics, left + LEFT - 2, top + 14 + pinned * 14, 70 - pinned * 14, scopeOffset, scopeMax, 5 - pinned);
        if (execute == null) {
            search = null;
            onlySelected = false;
            resultMax = resultOffset = 0;
            empty(graphics, tr(scope.isEmpty() ? "save" : "pick"));
            return;
        }
        header(graphics, view, results.size(), execute, send);
        String query = search == null ? "" : search.getValue().strip().toLowerCase(Locale.ROOT);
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
        resultMax = Math.max(0, visible.size() - capacity);
        resultOffset = Math.min(resultOffset, resultMax);
        if (visible.isEmpty()) {
            empty(graphics, tr(onlySelected ? "choose" : !query.isEmpty() ? "empty" : running > 0 ? "waiting" : "complete"));
        }
        int height = folds ? 18 : 17;
        for (int index = resultOffset; index < Math.min(visible.size(), resultOffset + capacity); index++) {
            result(graphics, visible.get(index), top + 15 + (index - resultOffset) * height, height, send);
        }
        bar(graphics, left + WIDTH - 2, top + 15, height * capacity, resultOffset, resultMax, capacity);
        if (folds) {
            int half = running > 0 && ready > 0 ? RESULTS / 2 : RESULTS;
            if (running > 0) {
                int first = visible.size() - (readyOpen ? ready : 0);
                button(graphics, left + RIGHT, top + 70, half, 14, fold("progress", running, runningOpen), runningOpen, null, () -> {
                    runningOpen = !runningOpen;
                    resultOffset = runningOpen ? first : 0;
                });
            }
            if (ready > 0) button(graphics, left + WIDTH - half, top + 70, half, 14, fold("ready", ready, readyOpen), readyOpen, null, () -> {
                readyOpen = !readyOpen;
                resultOffset = readyOpen ? visible.size() : 0;
            });
        }
        footer(graphics, execute, results, hidden, send);
    }

    private static Component fold(String key, int count, boolean open) {
        return Component.literal(open ? "− " : "+ ").append(tr(key, count));
    }

    private void header(GuiGraphics graphics, View view, int size, Row execute, Consumer<Button> send) {
        int start = left + RIGHT;
        if (search == null) {
            var title = view.failed() ? view.status() : tr("tasks", count(view));
            text(graphics, title, start + 2, top + 3, 99, view.failed() ? ALERT : INK);
            hit(start, top, 100, 14, title, null);
        } else {
            graphics.fill(start, top + 1, start + 102, top + 13, 0xff353535);
            search.setPosition(start + 2, top + 3);
            search.render(graphics, mouseX, mouseY, 0);
        }
        if (size > 3 || search != null) {
            int icon = start + 103;
            button(graphics, icon, top, 16, 14, Component.literal(search == null ? "" : "×"), false,
                    tr("search"), this::toggleSearch);
            if (search == null) {
                graphics.renderOutline(icon + 4, top + 3, 6, 6, INK);
                for (int step = 0; step < 3; step++)
                    graphics.fill(icon + 9 + step, top + 8 + step, icon + 11 + step, top + 10 + step, INK);
            }
        }
        button(graphics, start + 120, top, 52, 14, tr("refresh"), false, null,
                execute.buttons().isEmpty() ? null : () -> send.accept(execute.buttons().getFirst()));
    }

    private void footer(GuiGraphics graphics, Row execute, List<Row> results, int hidden, Consumer<Button> send) {
        int types = 0, total = 0;
        for (var row : results) {
            if (row.check() != 1 || row.counts() == null) continue;
            types++;
            total += row.counts().amount();
        }
        var selected = tr("selected", types, total);
        text(graphics, selected, left + 1, top + 91, LEFT - 2, INK);
        hit(left, top + 85, LEFT, 19, selected, null);
        button(graphics, left + RIGHT, top + 86, 78, 17, execute.title(), false, tr("submit_hint"),
                execute.click() == null ? null : () -> send.accept(execute.click()));
        var filter = onlySelected ? tr("show_all") : hidden > 0 ? tr("hidden", hidden) : tr("only");
        button(graphics, left + 150, top + 86, 92, 17, filter, onlySelected, tr("filter_hint"), () -> {
            onlySelected = !onlySelected;
            resultOffset = 0;
        });
    }

    private void result(GuiGraphics graphics, Row row, int rowTop, int height, Consumer<Button> send) {
        int start = left + RIGHT;
        var tip = row.title().copy();
        if (row.value() != null) tip.append("\n").append(row.value());
        tip.append("\n").append(row.hint());
        if (hit(start, rowTop, RESULTS - 2, height, tip, row.click() == null ? null : () -> send.accept(row.click())))
            graphics.fill(start, rowTop, left + WIDTH - 2, rowTop + height, HOVER);
        graphics.renderItem(row.icon().getDefaultInstance(), start + 1, rowTop);
        int width = RESULTS - (row.check() >= 0 ? 35 : 22);
        text(graphics, row.title(), start + 19, rowTop, width, INK);
        if (row.value() != null) text(graphics, row.value(), start + 19, rowTop + 8, width,
                row.state() < 0 ? ALERT : row.check() >= 0 ? ACTIVE : MUTED);
        if (row.check() >= 0) check(graphics, left + WIDTH - 14, rowTop + 3, row.check());
    }

    private void empty(GuiGraphics graphics, Component label) {
        var lines = font.split(label, RESULTS - 14);
        int rowTop = top + 41 - lines.size() * 5;
        for (var line : lines) {
            graphics.drawString(font, line, left + RIGHT + (RESULTS - font.width(line)) / 2, rowTop, MUTED, false);
            rowTop += 10;
        }
    }

    private void text(GuiGraphics graphics, Component label, int start, int rowTop, int width, int color) {
        String value = label.getString();
        float scale = Math.clamp((float) width / Math.max(1, font.width(value)), 0.75f, 1f);
        if (font.width(value) * scale > width) value = font.plainSubstrByWidth(value, (int) (width / scale) - font.width("…")) + "…";
        graphics.pose().pushPose();
        graphics.pose().translate(start, rowTop, 0);
        graphics.pose().scale(scale, scale, 1);
        graphics.drawString(font, value, 0, 0, color, false);
        graphics.pose().popPose();
    }

    private static void check(GuiGraphics graphics, int start, int rowTop, int checked) {
        graphics.fill(start, rowTop, start + 10, rowTop + 10, 0xfffafafa);
        graphics.renderOutline(start, rowTop, 10, 10, MUTED);
        if (checked == 1) {
            graphics.fill(start + 2, rowTop + 4, start + 4, rowTop + 6, ACTIVE);
            for (int step = 0; step < 4; step++)
                graphics.fill(start + 3 + step, rowTop + 6 - step, start + 5 + step, rowTop + 8 - step, ACTIVE);
        }
    }

    private static void bar(GuiGraphics graphics, int start, int rowTop, int height, int offset, int max, int shown) {
        if (max <= 0) return;
        int size = Math.max(6, height * shown / (shown + max));
        int position = rowTop + offset * (height - size) / max;
        graphics.fill(start, position, start + 2, position + size, MUTED);
    }

    private boolean hit(int start, int rowTop, int width, int height, Component tip, Runnable action) {
        var target = new Hit(start, rowTop, width, height, tip, action);
        hits.add(target);
        return target.contains(mouseX, mouseY);
    }

    private void button(GuiGraphics graphics, int start, int rowTop, int width, int height, Component label,
                        boolean active, Component tip, Runnable action) {
        boolean hover = hit(start, rowTop, width, height, tip == null ? label : tip, action);
        graphics.fill(start, rowTop, start + width, rowTop + height,
                action == null ? 0xffbcbcbc : hover ? 0xfff5f5f5 : active ? 0xffb6d5bc : PAPER);
        graphics.renderOutline(start, rowTop, width, height, active ? ACTIVE : EDGE);
        int margin = Math.max(3, (width - font.width(label)) / 2);
        text(graphics, label, start + margin, rowTop + (height - 8) / 2, width - 2 * margin, action == null ? MUTED : INK);
    }

    boolean click(double mouseX, double mouseY, int button) {
        if (mouseX < left || mouseY < top || mouseX >= left + WIDTH || mouseY >= top + HEIGHT) return false;
        if (search != null && search.mouseClicked(mouseX, mouseY, button)) return true;
        if (button == 0) for (var hit : hits) {
            if (hit.action != null && hit.contains(mouseX, mouseY)) {
                hit.action.run();
                break;
            }
        }
        return true;
    }

    boolean scroll(double mouseX, double mouseY, double delta) {
        if (mouseX < left || mouseX >= left + WIDTH || mouseY < top + 14 || mouseY >= top + 84 || delta == 0) return false;
        int step = delta > 0 ? -1 : 1;
        if (mouseX < left + RIGHT) scopeOffset = Math.clamp(scopeOffset + step, 0, scopeMax);
        else resultOffset = Math.clamp(resultOffset + step, 0, resultMax);
        return true;
    }

    private void toggleSearch() {
        if (search != null) {
            back();
            return;
        }
        onlySelected = false;
        search = new EditBox(font, 98, 10, tr("search"));
        search.setBordered(false);
        search.setCanLoseFocus(false);
        search.setHint(tr("search"));
        search.setMaxLength(64);
        search.setResponder(value -> {
            onlySelected = false;
            resultOffset = 0;
        });
        search.setFocused(true);
    }

    boolean keyPressed(int key, int scan, int modifiers) {
        if (search == null) return false;
        if (key == GLFW.GLFW_KEY_ESCAPE) return back();
        search.keyPressed(key, scan, modifiers);
        return true;
    }

    boolean charTyped(char character, int modifiers) {
        return search != null && search.charTyped(character, modifiers);
    }

    boolean back() {
        if (search == null && !onlySelected) return false;
        search = null;
        onlySelected = false;
        resultOffset = 0;
        return true;
    }

    void tooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        for (var hit : hits) {
            if (hit.tip != null && hit.contains(mouseX, mouseY)) {
                graphics.renderTooltip(font, font.split(hit.tip, Math.min(234, graphics.guiWidth() - 20)), mouseX, mouseY);
                return;
            }
        }
    }
}
