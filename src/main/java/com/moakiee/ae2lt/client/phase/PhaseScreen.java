package com.moakiee.ae2lt.client.phase;

import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.PhasePackets;

final class PhaseScreen extends Screen {
    private static final int CYAN = 0xff80d9ef;
    private static final int TEXT = 0xffd5e7f2;
    private static final int LINE = 22;
    private static final String[] ACTIONS = {"rename", "copy", "icon", "up", "overwrite", "delete"};
    private View view;
    private Page page = Page.EQUIPMENT;
    private EditBox input;
    private EditBox search;
    private int left, top, w, h, offset, visible;
    private int dragging = -1;
    private Row manage;
    private boolean pending;
    private String pasted = "";

    PhaseScreen(View view) {
        super(view.title());
        this.view = view;
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    void update(View next) {
        view = next;
        if (!next.clipboard().isEmpty()) minecraft.keyboardHandler.setClipboard(next.clipboard());
        pending = false;
        manage = null;
        dragging = -1;
    }

    @Override
    protected void init() {
        w = Math.min(width - 12, 476);
        h = Math.min(height - 12, 326);
        left = (width - w) / 2;
        top = (height - h) / 2;
        visible = (h - 82) / LINE;
        input = addWidget(new EditBox(font, left + 85, top + 28, (w - 106) / 2, 17, tr("name")));
        input.setMaxLength(32);
        search = addWidget(new EditBox(font, input.getX() + input.getWidth() + 8, top + 28,
                (w - 106) / 2, 17, tr("search")));
        search.setHint(tr("search"));
        search.setResponder(v -> offset = 0);
        hint();
    }

    private void hint() {
        input.setHint(tr(page == Page.MINING ? "ab" : "name"));
    }

    private List<Row> entries() {
        String filter = search.getValue().toLowerCase(Locale.ROOT);
        return view.rows().stream().filter(row -> row.page() == page
                && (filter.isEmpty() || row.title().getString().toLowerCase(Locale.ROOT).contains(filter))).toList();
    }

    private void send(int action, int position) {
        if (action < 0 || pending) return;
        pending = true;
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), action, hasShiftDown(), input.getValue(), position));
    }

    private int line(double mx, double my) {
        if (mx < left + 81 || mx > left + w - 7 || my < top + 51) return -1;
        int i = (int) (my - top - 51) / LINE;
        return i < visible ? i : -1;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (page == Page.ORDERS && isPaste(key)) {
            String text = minecraft.keyboardHandler.getClipboard().strip();
            if (text.startsWith("AE2LT/") && text.length() <= 30000) {
                pasted = text;
                input.setValue("AE2LT/…");
                return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (manage != null) {
            int index = (int) (my - height / 2.0 + 66) / LINE;
            if (Math.abs(mx - width / 2.0) < 66 && my >= height / 2.0 - 66 && index < ACTIONS.length)
                send(manage.alternate(), index + 1);
            manage = null;
            return true;
        }
        if (mx >= left + 5 && mx < left + 78 && my >= top + 26) {
            int i = (int) (my - top - 26) / ((h - 32) / Page.values().length);
            if (i < Page.values().length) {
                page = Page.values()[i];
                offset = 0;
                search.setValue("");
                hint();
            }
            return true;
        }
        int i = line(mx, my);
        var list = entries();
        if (i < 0 || offset + i >= list.size()) return super.mouseClicked(mx, my, button);
        var row = list.get(offset + i);
        int distance = left + w - (int) mx;
        if (distance <= 28 && row.pin() >= 0) send(row.pin(), 0);
        else if (distance <= 49 && row.group() >= 0) send(row.group(), 0);
        else if (button == 1 && page == Page.PRESETS && row.alternate() >= 0) manage = row;
        else if (button == 1) send(row.alternate(), 0);
        else if ((page == Page.MINING || page == Page.WHEEL) && row.alternate() >= 0) dragging = i;
        else if (page == Page.ORDERS && row.icon() == net.minecraft.world.item.Items.PAPER && !pasted.isEmpty()
                && !pending && input.getValue().equals("AE2LT/…")) {
            pending = true;
            PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), row.click(), false, pasted, 0));
            pasted = "";
            input.setValue("");
        } else send(row.click(), 0);
        return true;
    }

    @Override
    public boolean mouseReleased(double x, double y, int button) {
        if (dragging < 0) return super.mouseReleased(x, y, button);
        var list = entries();
        int from = dragging;
        dragging = -1;
        int to = line(x, y);
        if (to >= 0 && offset + from < list.size()) {
            var row = list.get(offset + from);
            send(to == from ? row.click() : row.alternate(), to - from);
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (manage == null && dragging < 0)
            offset = Math.clamp(offset + (dy > 0 ? -1 : 1), 0, Math.max(0, entries().size() - visible));
        return true;
    }

    private Component footer() {
        if (page != Page.MINING) return tr("footer_" + page.name().toLowerCase(Locale.ROOT));
        int a = view.a(), b = view.b();
        String[] parts = input.getValue().trim().split("[,， ]+");
        if (parts.length == 2 && parts[0].matches("[0-9]{1,3}") && parts[1].matches("[0-9]{1,4}")) {
            a = Integer.parseInt(parts[0]);
            b = Integer.parseInt(parts[1]);
        }
        return tr("examples", Math.max(1, (int) Math.ceil(1.5 * a + b)), Math.max(1, 3 * a + b), Math.max(1, 50 * a + b));
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        super.render(g, mx, my, partial);
        g.fill(left, top, left + w, top + h, 0xff0e1a2b);
        g.fill(left, top, left + w, top + 2, CYAN);
        g.fill(left + 80, top + 24, left + w - 5, top + h - 5, 0xff14263a);
        g.drawString(font, tr(view.station() ? "station" : "hub"), left + 8, top + 9, CYAN);
        g.drawString(font, font.substrByWidth(view.title(), w - 96).getString(), left + 85, top + 9, TEXT);
        for (var tab : Page.values()) {
            int step = (h - 32) / Page.values().length;
            int y = top + 26 + step * tab.ordinal();
            if (tab == page) {
                g.fill(left + 5, y, left + 78, y + step - 2, 0xff23435e);
                g.fill(left + 5, y, left + 7, y + step - 2, CYAN);
            }
            g.drawString(font, tr(tab.name().toLowerCase(Locale.ROOT)), left + 11, y + (step - 9) / 2, tab == page ? CYAN : TEXT);
        }
        input.render(g, mx, my, partial);
        search.render(g, mx, my, partial);
        var list = entries();
        offset = Math.min(offset, Math.max(0, list.size() - visible));
        int hovered = line(mx, my);
        for (int i = 0; i < visible && offset + i < list.size(); i++) {
            int y = top + 51 + LINE * i, x = left + 84;
            var row = list.get(offset + i);
            boolean hover = i == hovered;
            int color = row.state() < 0 ? 0xfffc8389 : row.state() > 0 ? 0xff83e6be : TEXT;
            g.fill(x, y, left + w - 9, y + LINE - 1, hover ? 0xff2c4e68 : 0xff192f47);
            g.fill(x, y + 2, x + 2, y + LINE - 3, color);
            g.renderItem(row.icon().getDefaultInstance(), x + 6, y + 2);
            int controls = row.group() >= 0 ? 49 : row.pin() >= 0 ? 28 : 10;
            g.drawString(font, font.substrByWidth(row.title(), w - 114 - controls).getString(), x + 26, y + 6, color);
            if (row.pin() >= 0) g.drawString(font, page == Page.WHEEL ? "−" : "☆", left + w - 23, y + 6, CYAN);
            if (row.group() >= 0) g.drawString(font, "+", left + w - 42, y + 6, CYAN);
        }
        if (list.size() > visible) {
            int y = top + 51 + LINE * visible * offset / list.size();
            g.fill(left + w - 8, y, left + w - 6, y + LINE * visible * visible / list.size(), CYAN);
        }
        g.drawString(font, font.substrByWidth(footer(), w - 97).getString(), left + 86, top + h - 18, 0xff9fbdd3);
        if (manage != null) {
            g.fill(left, top, left + w, top + h, 0xa0081320);
            for (int i = 0; i < ACTIONS.length; i++) {
                int y = height / 2 - 66 + LINE * i;
                g.fill(width / 2 - 66, y, width / 2 + 66, y + LINE - 1, my >= y && my < y + LINE ? 0xff346487 : 0xff1c354e);
                g.drawCenteredString(font, tr(ACTIONS[i]), width / 2, y + 6, i == 5 ? 0xfffc8389 : TEXT);
            }
        } else if (hovered >= 0 && offset + hovered < list.size() && dragging < 0) {
            var row = list.get(offset + hovered);
            var tip = row.title().copy();
            if (!row.hint().getString().isBlank()) tip.append("\n").append(row.hint());
            g.renderTooltip(font, font.split(tip, Math.min(width - 40, 240)), mx, my);
        } else if (my < top + 22 && my > top) g.renderTooltip(font, font.split(view.title(), w - 20), mx, my);
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), PhasePackets.CLOSE, false, "", 0));
        super.onClose();
    }
}
