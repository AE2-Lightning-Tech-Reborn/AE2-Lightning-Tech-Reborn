package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Input;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.ToolSettings;

/**
 * The phase screen of the overload equipment: an equipment strip, pages of sectioned rows whose
 * actions are all visible buttons, and dialogs for text input and confirmation.
 */
final class PhaseScreen extends Screen {
    private static final int CYAN = 0xff80d9ef, TEXT = 0xffd5e7f2, DIM = 0xff8fa9bd;
    private static final int GOOD = 0xff83e6be, BAD = 0xfffc8389;
    private static final int LINE = 22, HEADER = 13;

    /** A clickable area of the current frame. Later ones lie on top. */
    private record Hit(String id, int x, int y, int w, int h, boolean clipped, Runnable run, Component tip) {}

    private final List<Hit> hits = new ArrayList<>();
    private View view;
    private Page page = Page.EQUIPMENT;
    private EditBox search, entry;
    private int left, top, w, h, listTop, listBottom;
    private int scroll, overflow;
    private boolean pending;
    private Row menu;
    private int menuX, menuY;
    private Button asking;
    private Component note = Component.empty();

    PhaseScreen(View view) {
        super(tr(view.station() ? "station" : "hub"));
        this.view = view;
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    void update(View next) {
        view = next;
        if (!next.clipboard().isEmpty()) minecraft.keyboardHandler.setClipboard(next.clipboard());
        pending = false;
        menu = null;
        asking = null;
        note = Component.empty();
    }

    @Override
    protected void init() {
        w = Math.min(width - 12, 480);
        h = Math.min(height - 12, 330);
        left = (width - w) / 2;
        top = (height - h) / 2;
        listTop = top + 50;
        listBottom = top + h - 22;
        String filter = search == null ? "" : search.getValue();
        int x = left + 84 + 6 * 24 + 4;
        search = addWidget(new EditBox(font, x, top + 27, left + w - 10 - x, 16, tr("search")));
        search.setHint(tr("search"));
        search.setValue(filter);
        search.setResponder(v -> scroll = 0);
        entry = addWidget(new EditBox(font, width / 2 - 100, height / 2 - 4, 200, 16, tr("name")));
        entry.setMaxLength(32);
        entry.visible = asking != null;
    }

    private boolean modal() {
        return asking != null || menu != null || !view.prompt().getString().isEmpty();
    }

    private void send(int action, String input, int position) {
        if (action == -1 || pending) return;
        pending = true;
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), action, hasShiftDown(), input, position));
    }

    private void press(Button button) {
        if (button == null || pending) return;
        menu = null;
        switch (button.input()) {
            case NONE -> send(button.action(), "", button.position());
            case PASTE -> {
                String text = minecraft.keyboardHandler.getClipboard().strip();
                if (text.startsWith("AE2LT/") && text.length() <= 30000) send(button.action(), text, button.position());
                else note = tr("paste_invalid");
            }
            default -> {
                asking = button;
                entry.visible = true;
                entry.setValue(button.input() == Input.TIME ? view.a() + "," + view.b() : "");
                entry.moveCursorToEnd(false);
                entry.setHighlightPos(0);
                setFocused(entry);
            }
        }
    }

    private void submit() {
        var button = asking;
        String text = entry.getValue().strip();
        if (button == null || text.isEmpty()) return;
        closeEntry();
        send(button.action(), text, button.position());
    }

    private void closeEntry() {
        asking = null;
        entry.visible = false;
        setFocused(null);
    }

    /** Runs the topmost area whose id starts with this, as a click on it would. Used by the client probe. */
    boolean hit(String id) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            if (hits.get(i).id().startsWith(id)) {
                hits.get(i).run().run();
                return true;
            }
        }
        return false;
    }

    private Hit under(double mx, double my) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            var hit = hits.get(i);
            if (mx >= hit.x() && mx < hit.x() + hit.w() && my >= hit.y() && my < hit.y() + hit.h()
                    && (!hit.clipped() || my >= listTop && my < listBottom)) return hit;
        }
        return null;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (asking != null && entry.mouseClicked(mx, my, button)) return true;
        if (!modal() && search.mouseClicked(mx, my, button)) {
            setFocused(search);
            return true;
        }
        var hit = under(mx, my);
        if (!modal()) setFocused(null);
        if (hit != null && button == 0) {
            minecraft.getSoundManager().play(net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(
                    net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1));
            hit.run().run();
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!modal()) scroll = Math.clamp(scroll + (dy > 0 ? -LINE : LINE), 0, overflow);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        if (asking != null) {
            if (enter) submit();
            else if (key == GLFW.GLFW_KEY_ESCAPE) closeEntry();
            else entry.keyPressed(key, scan, modifiers);
            return true;
        }
        if (menu != null) {
            if (key == GLFW.GLFW_KEY_ESCAPE) menu = null;
            return true;
        }
        if (!view.prompt().getString().isEmpty()) {
            if (enter) send(PhasePackets.CONFIRM, "", 0);
            else if (key == GLFW.GLFW_KEY_ESCAPE) send(PhasePackets.CANCEL, "", 0);
            return true;
        }
        if (search.isFocused() && key != GLFW.GLFW_KEY_ESCAPE) return search.keyPressed(key, scan, modifiers);
        return super.keyPressed(key, scan, modifiers);
    }

    private List<Row> entries() {
        String filter = search.getValue().toLowerCase(Locale.ROOT);
        var list = new ArrayList<Row>();
        var sections = new ArrayList<String>();
        for (var row : view.rows()) {
            if (row.page() != page || !filter.isEmpty()
                    && !row.title().getString().toLowerCase(Locale.ROOT).contains(filter)) continue;
            list.add(row);
            if (!sections.contains(row.section())) sections.add(row.section());
        }
        // Rows of one section may arrive apart; show each section once, in order of first appearance.
        list.sort(Comparator.comparingInt(row -> sections.indexOf(row.section())));
        return list;
    }

    private void area(String id, int x, int y, int width, int height, boolean clipped, Runnable run, Component tip) {
        hits.add(new Hit(id, x, y, width, height, clipped, run, tip));
    }

    private boolean inside(int mx, int my, int x, int y, int width, int height) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    /** Draws a labelled button and returns its width. */
    private int button(GuiGraphics g, String id, int x, int y, Component label, int color, boolean active,
                       boolean clipped, int mx, int my, Runnable run) {
        int width = font.width(label) + 8;
        boolean hover = inside(mx, my, x, y, width, 14) && (!clipped || my >= listTop && my < listBottom);
        g.fill(x, y, x + width, y + 14, hover ? 0xff3f7396 : active ? 0xff2f6f7f : 0xff24405a);
        g.drawString(font, label, x + 4, y + 3, color, false);
        area(id, x, y, width, 14, clipped, run, null);
        return width;
    }

    private Component label(Button button) {
        return tr("b." + button.label(), button.position());
    }

    private Component footer() {
        if (!note.getString().isEmpty()) return note;
        if (!view.status().getString().isEmpty()) return view.status();
        if (page != Page.MINING) return tr("footer_" + page.name().toLowerCase(Locale.ROOT));
        return examples(view.a(), view.b());
    }

    private static Component examples(int a, int b) {
        return tr("examples", ToolSettings.ticks(a, b, 1.5), ToolSettings.ticks(a, b, 3), ToolSettings.ticks(a, b, 50));
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        hits.clear();
        boolean modal = modal();
        // The page below a dialog neither highlights nor reacts.
        int mx = modal ? -1 : mouseX, my = modal ? -1 : mouseY;
        g.fill(left, top, left + w, top + h, 0xff0e1a2b);
        g.fill(left, top, left + w, top + 2, CYAN);
        g.fill(left + 80, top + 22, left + w - 5, top + h - 5, 0xff14263a);
        g.drawString(font, title, left + 8, top + 8, CYAN);
        var phase = tr("phase_now", view.phase());
        int phaseWidth = Math.min(font.width(phase), w / 3);
        g.drawString(font, font.substrByWidth(phase, phaseWidth).getString(), left + w - 8 - phaseWidth, top + 8, GOOD);
        g.drawString(font, font.substrByWidth(view.bank(), w - 100 - phaseWidth).getString(), left + 85, top + 8, TEXT);
        area("bank", left + 85, top + 4, w - 100 - phaseWidth, 14, false, () -> {}, view.bank());

        int step = Math.min(24, (h - 54) / Page.values().length);
        for (var tab : Page.values()) {
            int y = top + 26 + step * tab.ordinal();
            boolean hover = inside(mx, my, left + 5, y, 73, step - 2);
            if (tab == page || hover) g.fill(left + 5, y, left + 78, y + step - 2, tab == page ? 0xff23435e : 0xff1a3148);
            if (tab == page) g.fill(left + 5, y, left + 7, y + step - 2, CYAN);
            g.drawString(font, tr(tab.name().toLowerCase(Locale.ROOT)), left + 11, y + (step - 10) / 2, tab == page ? CYAN : TEXT);
            area("tab:" + tab.name(), left + 5, y, 73, step - 2, false, () -> {
                page = tab;
                scroll = 0;
                search.setValue("");
            }, null);
        }
        // Back to the assembly screen of the workstation, or to the device hub.
        var back = tr(view.station() ? "to_assembly" : "to_hub");
        boolean backHover = inside(mx, my, left + 5, top + h - 23, 73, 16);
        g.fill(left + 5, top + h - 23, left + 78, top + h - 7, backHover ? 0xff3f7396 : 0xff24405a);
        g.drawCenteredString(font, back, left + 41, top + h - 19, TEXT);
        area("back", left + 5, top + h - 23, 73, 16, false, () -> send(PhasePackets.ASSEMBLY, "", 0), null);

        for (int i = 0; i < view.gear().size(); i++) {
            var slot = view.gear().get(i);
            int x = left + 84 + 24 * i, y = top + 25;
            int color = slot.state() < 0 ? 0xff5a6d7e : slot.state() > 0 ? GOOD : TEXT;
            g.fill(x, y, x + 22, y + 20, slot.current() ? CYAN : color);
            g.fill(x + 1, y + 1, x + 21, y + 19, slot.current() ? 0xff24546b : inside(mx, my, x, y, 22, 20) ? 0xff2c4e68 : 0xff192f47);
            g.renderItem(slot.icon().getDefaultInstance(), x + 3, y + 2);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            g.fill(x + 14, y + 1, x + 21, y + 8, 0xff0e1a2b);
            g.fill(x + 15, y + 2, x + 20, y + 7, slot.scoped() ? GOOD : 0xff33485c);
            g.pose().popPose();
            var tip = slot.name().copy().append("\n").append(tr("slot_tip"));
            area("gear:" + i, x, y, 22, 20, false, () -> send(slot.select(), "", 0), tip);
            area("scope:" + i, x + 13, y, 9, 9, false, () -> send(slot.scope(), "", 0),
                    tr(slot.scoped() ? "scope_on" : "scope_off"));
        }
        search.render(g, mouseX, mouseY, partial);

        var list = entries();
        int x0 = left + 84, x1 = left + w - 11;
        g.enableScissor(x0, listTop, left + w - 5, listBottom);
        int y = listTop - scroll;
        String section = null;
        for (var row : list) {
            if (!row.section().equals(section)) {
                section = row.section();
                g.drawString(font, tr("section." + section), x0 + 2, y + 3, DIM, false);
                g.fill(x0 + font.width(tr("section." + section)) + 7, y + 7, x1, y + 8, 0xff24405a);
                y += HEADER;
            }
            if (y + LINE > listTop && y < listBottom) row(g, row, x0, x1, y, mx, my);
            y += LINE;
        }
        g.disableScissor();
        int content = y + scroll - listTop, visible = listBottom - listTop;
        overflow = Math.max(0, content - visible);
        scroll = Math.min(scroll, overflow);
        if (overflow > 0) {
            int bar = Math.max(12, visible * visible / content);
            int at = listTop + (visible - bar) * scroll / overflow;
            g.fill(left + w - 9, at, left + w - 7, at + bar, CYAN);
        }
        if (list.isEmpty()) g.drawCenteredString(font, tr("nothing"), (x0 + x1) / 2, listTop + 20, DIM);

        var footer = footer();
        boolean failed = !note.getString().isEmpty() || view.failed() && !view.status().getString().isEmpty();
        boolean result = !view.status().getString().isEmpty();
        g.drawString(font, font.substrByWidth(footer, w - 97).getString(), left + 86, top + h - 17,
                failed ? BAD : result ? GOOD : DIM);
        area("footer", left + 84, top + h - 21, w - 95, 14, false, () -> {}, footer);

        if (modal) {
            hits.clear();
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            g.fill(left, top, left + w, top + h, 0xb0081320);
            if (asking != null) ask(g, mouseX, mouseY, partial);
            else if (menu != null) menu(g, mouseX, mouseY);
            else confirm(g, mouseX, mouseY);
            g.pose().popPose();
        }
        var hit = under(mouseX, mouseY);
        if (hit != null && hit.tip() != null && !hit.tip().getString().isBlank())
            g.renderTooltip(font, font.split(hit.tip(), Math.min(width - 40, 250)), mouseX, mouseY);
    }

    private void row(GuiGraphics g, Row row, int x0, int x1, int y, int mx, int my) {
        boolean hover = inside(mx, my, x0, y, x1 - x0, LINE - 1) && my >= listTop && my < listBottom;
        int color = row.state() < 0 ? BAD : row.state() > 0 ? GOOD : TEXT;
        boolean clickable = row.click() != null;
        g.fill(x0, y, x1, y + LINE - 1, hover && clickable ? 0xff2c4e68 : 0xff192f47);
        g.fill(x0, y + 2, x0 + 2, y + LINE - 3, color);
        var tip = row.title().copy();
        if (!row.hint().getString().isBlank()) tip.append("\n").append(row.hint());
        area("row:" + row.title().getString(), x0, y, x1 - x0, LINE - 1, true, () -> press(row.click()), tip);
        int x = x0 + 6;
        if (row.check() >= 0) {
            g.fill(x, y + 5, x + 11, y + 16, clickable || row.toggle() >= 0 ? CYAN : 0xff5a6d7e);
            g.fill(x + 1, y + 6, x + 10, y + 15, 0xff0e1a2b);
            if (row.check() > 0) g.fill(x + 3, y + 8, x + 8, y + 13, GOOD);
            if (row.toggle() >= 0) area("check:" + row.title().getString(), x - 2, y, 15, LINE - 1, true,
                    () -> send(row.toggle(), "", 0), null);
            x += 15;
        }
        g.renderItem(row.icon().getDefaultInstance(), x, y + 2);
        x += 20;
        int right = x1 - 3;
        if (row.buttons().stream().anyMatch(Button::menu)) {
            right -= font.width("⋯") + 8;
            int at = right;
            button(g, "menu:" + row.title().getString(), at, y + 4, Component.literal("⋯"), TEXT, false, true, mx, my, () -> {
                menu = row;
                menuX = at;
                menuY = y + 18;
            });
            right -= 2;
        }
        if (row.move() >= 0) {
            for (int delta : new int[] {1, -1}) {
                var arrow = Component.literal(delta < 0 ? "▲" : "▼");
                right -= font.width(arrow) + 8;
                button(g, (delta < 0 ? "up:" : "down:") + row.title().getString(), right, y + 4, arrow, CYAN, false,
                        true, mx, my, () -> send(row.move(), "", delta));
                right -= 2;
            }
        }
        for (int i = row.buttons().size() - 1; i >= 0; i--) {
            var action = row.buttons().get(i);
            if (action.menu()) continue;
            var text = label(action);
            right -= font.width(text) + 8;
            button(g, "b:" + action.label() + ":" + row.title().getString(), right, y + 4, text, action.active() ? GOOD : CYAN, action.active(), true,
                    mx, my, () -> press(action));
            right -= 2;
        }
        g.drawString(font, font.substrByWidth(row.title(), Math.max(0, right - x - 4)).getString(), x, y + 7, color, false);
    }

    private int dialog(GuiGraphics g, List<net.minecraft.util.FormattedCharSequence> lines, int extra) {
        int height = 22 + lines.size() * 10 + extra + 24;
        int y = (this.height - height) / 2, x = width / 2 - 120;
        g.fill(x - 1, y - 1, x + 241, y + height + 1, CYAN);
        g.fill(x, y, x + 240, y + height, 0xff14263a);
        for (int i = 0; i < lines.size(); i++) g.drawString(font, lines.get(i), x + 10, y + 10 + 10 * i, TEXT, false);
        return y + height - 22;
    }

    private void choices(GuiGraphics g, int y, int mx, int my, Runnable accept, Runnable cancel) {
        var ok = tr("b.confirm");
        var no = tr("b.cancel");
        button(g, "confirm", width / 2 - font.width(ok) - 14, y, ok, GOOD, true, false, mx, my, accept);
        button(g, "cancel", width / 2 + 6, y, no, TEXT, false, false, mx, my, cancel);
    }

    private void confirm(GuiGraphics g, int mx, int my) {
        int y = dialog(g, font.split(view.prompt(), 220), 0);
        choices(g, y, mx, my, () -> send(PhasePackets.CONFIRM, "", 0), () -> send(PhasePackets.CANCEL, "", 0));
    }

    private void ask(GuiGraphics g, int mx, int my, float partial) {
        var button = asking;
        var text = tr("ask." + button.input().name().toLowerCase(Locale.ROOT)).copy();
        if (button.input() == Input.TIME) {
            int a = view.a(), b = view.b();
            String[] parts = entry.getValue().trim().split("[,， ]+");
            if (parts.length == 2 && parts[0].matches("[0-9]{1,3}") && parts[1].matches("[0-9]{1,4}")) {
                a = Integer.parseInt(parts[0]);
                b = Integer.parseInt(parts[1]);
            }
            text.append("\n").append(examples(a, b));
        }
        var lines = font.split(text, 220);
        int y = dialog(g, lines, 24);
        entry.setX(width / 2 - 100);
        entry.setY(y - 26);
        entry.render(g, mx, my, partial);
        choices(g, y, mx, my, this::submit, this::closeEntry);
    }

    private void menu(GuiGraphics g, int mx, int my) {
        var items = menu.buttons().stream().filter(Button::menu).toList();
        int width = 60;
        for (var item : items) width = Math.max(width, font.width(label(item)) + 12);
        int x = Math.min(menuX, left + w - width - 4), y = Math.min(menuY, top + h - 16 * items.size() - 4);
        area("dismiss", 0, 0, this.width, height, false, () -> menu = null, null);
        g.fill(x - 1, y - 1, x + width + 1, y + 16 * items.size() + 1, CYAN);
        for (int i = 0; i < items.size(); i++) {
            var item = items.get(i);
            int at = y + 16 * i;
            g.fill(x, at, x + width, at + 16, inside(mx, my, x, at, width, 16) ? 0xff346487 : 0xff1c354e);
            g.drawString(font, label(item), x + 6, at + 4, item.label().equals("delete") ? BAD : TEXT, false);
            area("m:" + item.label() + (item.position() == 0 ? "" : item.position()), x, at, width, 16, false,
                    () -> press(item), null);
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), PhasePackets.CLOSE, false, "", 0));
        super.onClose();
    }
}
