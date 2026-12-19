package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.joml.Vector2i;
import org.lwjgl.glfw.GLFW;

import appeng.client.Point;
import appeng.client.gui.style.BackgroundGenerator;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AppEng;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.EquipmentSlot;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Input;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;
import com.moakiee.ae2lt.tiangong.ToolSettings;

/**
 * The phase screen in AE2's look. Opened at a workstation it lists what moves items; opened from
 * the equipment it lists the phase settings. Either way: an equipment strip, pages of sectioned
 * rows whose actions are visible buttons, and dialogs for text input and confirmation.
 */
final class PhaseScreen extends Screen {
    private static final ResourceLocation CHECKBOX = AppEng.makeId("textures/guis/checkbox.png");
    private static final ResourceLocation BUTTON = AppEng.makeId("button");
    private static final ResourceLocation BUTTON_LIT = AppEng.makeId("button_highlighted");
    // The recessed panel of the device hub texture.
    private static final int INSET = 0xff9a9fb4, INSET_RIM = 0xfff2f2f2, INSET_SHADE = 0xff696d88, DIVIDER = 0xff878da4;
    private static final int ON_INSET = 0xffffffff, GOOD = 0xff1c6b34, LINKED = 0xff3fae5a, HOVER_TEXT = 0xff517497;
    private static final int UNAVAILABLE = 0xffd9dbe4;
    private static final int ROW = 17, TAB = 14, SIDE = 70;

    /** A clickable area of the current frame. Later ones lie on top. */
    private record Hit(String id, int x, int y, int w, int h, Runnable run, Component tip) {}

    private final ScreenStyle style = StyleManager.loadStyleDoc("/screens/common/common.json");
    private final Scrollbar bar = new Scrollbar(Scrollbar.SMALL);
    private final List<Hit> hits = new ArrayList<>();
    private View view;
    private Page page;
    private AETextField search, entry;
    private int left, top, w, h, listLeft, listRight, listTop, lines;
    private boolean pending, dragging;
    private Row menu;
    private int menuX, menuY;
    private Button asking;
    private Component note = Component.empty();

    PhaseScreen(View view) {
        super(tr(view.station() ? "station" : "hub"));
        this.view = view;
        page = pages().isEmpty() ? Page.EQUIPMENT : pages().getFirst();
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    /** Whether this is the workstation's screen, as opposed to the equipment's phase settings. */
    boolean station() {
        return view.station();
    }

    void update(View next) {
        view = next;
        if (!next.clipboard().isEmpty()) minecraft.keyboardHandler.setClipboard(next.clipboard());
        pending = false;
        menu = null;
        asking = null;
        note = Component.empty();
        if (!pages().contains(page) && !pages().isEmpty()) page = pages().getFirst();
    }

    /** The pages this view has rows for, in the order of {@link Page}. */
    private List<Page> pages() {
        var list = new ArrayList<Page>();
        for (var value : Page.values()) {
            if (view.rows().stream().anyMatch(row -> row.page() == value)) list.add(value);
        }
        return list;
    }

    private int color(PaletteColor color) {
        return style.getColor(color).toARGB();
    }

    @Override
    protected void init() {
        w = Math.min(width - 8, 340);
        h = Math.min(height - 8, 232);
        left = (width - w) / 2;
        top = (height - h) / 2;
        listLeft = left + 8 + SIDE + 6;
        listRight = left + w - 18;
        listTop = top + 44;
        lines = Math.max(1, (top + h - 24 - listTop) / ROW);
        String filter = search == null ? "" : search.getValue();
        int x = listLeft + 6 * 20 + 4;
        search = addWidget(new AETextField(style, font, x, top + 23, Math.min(126, left + w - 8 - x), 12));
        search.setBordered(false);
        search.setPlaceholder(tr("search"));
        search.setValue(filter);
        search.setResponder(v -> bar.setCurrentScroll(0));
        entry = addWidget(new AETextField(style, font, width / 2 - 63, height / 2, 126, 12));
        entry.setBordered(false);
        entry.setMaxLength(32);
        entry.visible = asking != null;
        bar.setPosition(new Point(left + w - 15, listTop));
        bar.setHeight(lines * ROW);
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
            if (mx >= hit.x() && mx < hit.x() + hit.w() && my >= hit.y() && my < hit.y() + hit.h()) return hit;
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
        if (!modal() && bar.getBounds().contains((int) mx, (int) my)
                && bar.onMouseDown(new Point((int) mx, (int) my), button)) {
            dragging = true;
            return true;
        }
        var hit = under(mx, my);
        if (!modal()) setFocused(null);
        if (hit != null && button == 0) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            hit.run().run();
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (dragging) bar.onMouseDrag(new Point((int) mx, (int) my), button);
        return true;
    }

    @Override
    public boolean mouseReleased(double mx, double my, int button) {
        if (dragging) bar.onMouseUp(new Point((int) mx, (int) my), button);
        dragging = false;
        return true;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double dx, double dy) {
        if (!modal()) bar.setCurrentScroll(bar.getCurrentScroll() + (dy > 0 ? -1 : 1));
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

    /** The lines of the current page: a section name, then its rows. Each takes one line of the list. */
    private List<Object> entries() {
        String filter = search.getValue().toLowerCase(Locale.ROOT);
        var sections = new ArrayList<String>();
        var shown = new ArrayList<Row>();
        for (var row : view.rows()) {
            if (row.page() != page || !filter.isEmpty()
                    && !row.title().getString().toLowerCase(Locale.ROOT).contains(filter)) continue;
            shown.add(row);
            if (!sections.contains(row.section())) sections.add(row.section());
        }
        // Rows of one section may arrive apart; show each section once, in order of first appearance.
        var list = new ArrayList<Object>();
        for (var section : sections) {
            list.add(section);
            for (var row : shown) if (row.section().equals(section)) list.add(row);
        }
        return list;
    }

    private void area(String id, int x, int y, int width, int height, Runnable run, Component tip) {
        hits.add(new Hit(id, x, y, width, height, run, tip));
    }

    private static boolean inside(int mx, int my, int x, int y, int width, int height) {
        return mx >= x && mx < x + width && my >= y && my < y + height;
    }

    private static void inset(GuiGraphics g, int x, int y, int width, int height) {
        g.fill(x - 1, y - 1, x + width + 1, y + height + 1, INSET_RIM);
        g.fill(x, y, x + width, y + height, INSET);
        g.fill(x, y, x + width, y + 1, INSET_SHADE);
    }

    private String fit(Component text, int width) {
        String full = text.getString();
        if (width <= 0) return "";
        if (font.width(full) <= width) return full;
        return font.plainSubstrByWidth(full, Math.max(0, width - font.width("..."))) + "...";
    }

    /** Draws an AE2 button {@code width} wide, or as wide as its label when that is 0. Returns the width. */
    private int button(GuiGraphics g, String id, int x, int y, int width, Component label, boolean lit, int text,
                       int mx, int my, Runnable run) {
        if (width == 0) width = font.width(label) + 10;
        boolean hover = inside(mx, my, x, y, width, 14);
        g.blitSprite(hover || lit ? BUTTON_LIT : BUTTON, x, y, width, 14);
        String shown = fit(label, width - 6);
        g.drawString(font, shown, x + (width - font.width(shown)) / 2, y + 3, hover ? HOVER_TEXT : text, false);
        area(id, x, y, width, 14, run, null);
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

    /** The device hub only opens for armor and the railgun. */
    private boolean hub() {
        var player = minecraft.player;
        for (var slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            if (player.getItemBySlot(slot).getItem() instanceof BaseCelestweaveArmorItem) return true;
        }
        return player.getMainHandItem().getItem() instanceof ElectromagneticRailgunItem
                || player.getOffhandItem().getItem() instanceof ElectromagneticRailgunItem;
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        super.render(g, mouseX, mouseY, partial);
        hits.clear();
        boolean modal = modal();
        // The page below a dialog neither highlights nor reacts.
        int mx = modal ? -1 : mouseX, my = modal ? -1 : mouseY;
        int dark = color(PaletteColor.DEFAULT_TEXT_COLOR);
        BackgroundGenerator.draw(w, h, g, left, top);
        g.drawString(font, title, left + 8, top + 7, dark, false);
        var corner = view.station() ? view.bank() : tr("phase_now", view.phase());
        String shown = fit(corner, w - 24 - font.width(title));
        g.drawString(font, shown, left + w - 8 - font.width(shown), top + 7, dark, false);
        area("bank", left + w - 8 - font.width(shown), top + 4, font.width(shown), 12, () -> {}, view.bank());

        sidebar(g, mx, my, dark);
        strip(g, mx, my, dark);
        search.render(g, mouseX, mouseY, partial);

        var list = entries();
        inset(g, listLeft, listTop, listRight - listLeft, lines * ROW);
        bar.setRange(0, Math.max(0, list.size() - lines), 1);
        int first = bar.getCurrentScroll();
        for (int i = 0; i < lines && first + i < list.size(); i++) {
            int y = listTop + i * ROW;
            if (list.get(first + i) instanceof Row row) row(g, row, y, mx, my);
            else {
                g.fill(listLeft, y + (i == 0 ? 1 : 0), listRight, y + ROW, DIVIDER);
                g.drawString(font, tr("section." + list.get(first + i)), listLeft + 4, y + 5, ON_INSET, false);
            }
        }
        if (list.isEmpty()) {
            var none = tr("nothing");
            g.drawString(font, none, (listLeft + listRight - font.width(none)) / 2, listTop + 20, ON_INSET, false);
        }
        SmallScrollbarTrack.draw(g, bar, 0, 0);
        bar.drawForegroundLayer(g, bar.getBounds(), new Point(mouseX, mouseY));

        var footer = footer();
        boolean failed = !note.getString().isEmpty() || view.failed() && !view.status().getString().isEmpty();
        boolean result = !view.status().getString().isEmpty();
        g.drawString(font, fit(footer, left + w - 8 - listLeft), listLeft, top + h - 17,
                failed ? color(PaletteColor.ERROR) : result ? GOOD : dark, false);
        area("footer", listLeft, top + h - 20, left + w - 8 - listLeft, 14, () -> {}, footer);

        if (modal) {
            hits.clear();
            g.pose().pushPose();
            g.pose().translate(0, 0, 400);
            GuiSprite.FREQUENCY_DIMMER.overlay(g, left + 2, top + 2, w - 4, h - 4);
            if (asking != null) ask(g, mouseX, mouseY, partial, dark);
            else if (menu != null) menu(g, mouseX, mouseY, dark);
            else confirm(g, mouseX, mouseY, dark);
            g.pose().popPose();
        }
        var hit = under(mouseX, mouseY);
        if (hit != null && hit.tip() != null && !hit.tip().getString().isBlank())
            g.renderTooltip(font, font.split(hit.tip(), Math.min(width - 40, 200)), below(hit), mouseX, mouseY);
    }

    /** Puts a tooltip under the area it describes, or above it near the bottom, so it never covers that area. */
    private static ClientTooltipPositioner below(Hit hit) {
        return (screenWidth, screenHeight, mouseX, mouseY, tipWidth, tipHeight) -> {
            int x = Math.clamp(mouseX + 8, 4, Math.max(4, screenWidth - tipWidth - 4));
            int y = hit.y() + hit.h() + 4;
            if (y + tipHeight > screenHeight - 4) y = Math.max(4, hit.y() - tipHeight - 4);
            return new Vector2i(x, y);
        };
    }

    /** The pages, and the ways out of this screen. */
    private void sidebar(GuiGraphics g, int mx, int my, int dark) {
        var tabs = pages();
        int x = left + 8, y = top + 22;
        inset(g, x, y, SIDE, tabs.size() * TAB + 1);
        for (int i = 0; i < tabs.size(); i++) {
            var tab = tabs.get(i);
            int at = y + 1 + i * TAB;
            if (tab == page) GuiSprite.HUB_ROW_SELECTED.overlay(g, x, at, SIDE, TAB);
            else if (inside(mx, my, x, at, SIDE, TAB)) GuiSprite.HUB_ROW_HOVER.overlay(g, x, at, SIDE, TAB);
            if (tab == page) g.fill(x, at, x + 2, at + TAB, color(PaletteColor.SELECTION_COLOR));
            g.drawString(font, fit(tr(tab.name().toLowerCase(Locale.ROOT)), SIDE - 8), x + 5, at + 3, ON_INSET, false);
            area("tab:" + tab.name(), x, at, SIDE, TAB, () -> {
                page = tab;
                bar.setCurrentScroll(0);
                search.setValue("");
            }, null);
        }
        int at = top + h - 8 - 14;
        if (view.station()) {
            // Settings are made from the equipment; the workstation only handles items.
            button(g, "back", x, at, SIDE, tr("to_assembly"), false, dark, mx, my, () -> send(PhasePackets.ASSEMBLY, "", 0));
            button(g, "config", x, at - 16, SIDE, tr("to_config"), false, dark, mx, my, () -> send(PhasePackets.CONFIG, "", 0));
        } else if (hub()) {
            button(g, "back", x, at, SIDE, tr("to_hub"), false, dark, mx, my, () -> send(PhasePackets.ASSEMBLY, "", 0));
        }
    }

    /** The equipment the rows below apply to. */
    private void strip(GuiGraphics g, int mx, int my, int dark) {
        for (int i = 0; i < view.gear().size(); i++) {
            var slot = view.gear().get(i);
            int x = listLeft + 20 * i, y = top + 20;
            if (slot.current()) g.fill(x - 1, y - 1, x + 19, y + 19, dark);
            GuiSprite.MULTIBLOCK_SLOT.draw(g, x, y, 18, 18);
            if (slot.current() || inside(mx, my, x, y, 18, 18))
                g.fill(x + 1, y + 1, x + 17, y + 17, color(PaletteColor.SELECTION_COLOR));
            g.renderItem(slot.icon().getDefaultInstance(), x + 1, y + 1);
            g.pose().pushPose();
            g.pose().translate(0, 0, 200);
            // Equipment that is not carried is greyed out; equipment attached to a bank gets a pip.
            if (slot.state() < 0) g.fill(x + 1, y + 1, x + 17, y + 17, 0xa0c6c8d4);
            if (slot.state() > 0) {
                g.fill(x + 12, y + 12, x + 17, y + 17, dark);
                g.fill(x + 13, y + 13, x + 16, y + 16, LINKED);
            }
            g.pose().popPose();
            area("gear:" + i, x, y, 18, 18, () -> send(slot.select(), "", 0), slot.name());
        }
    }

    private void row(GuiGraphics g, Row row, int y, int mx, int my) {
        int x0 = listLeft, x1 = listRight;
        boolean clickable = row.click() != null;
        if (row.state() > 0) GuiSprite.HUB_ROW_SELECTED.overlay(g, x0, y, x1 - x0, ROW - 1);
        else if (clickable && inside(mx, my, x0, y, x1 - x0, ROW - 1)) GuiSprite.HUB_ROW_HOVER.overlay(g, x0, y, x1 - x0, ROW - 1);
        if (row.state() != 0) g.fill(x0, y, x0 + 2, y + ROW - 1, row.state() > 0 ? LINKED : color(PaletteColor.ERROR));
        g.fill(x0, y + ROW - 1, x1, y + ROW, DIVIDER);
        var tip = row.title().copy();
        if (!row.hint().getString().isBlank()) tip.append("\n").append(row.hint());
        area("row:" + row.title().getString(), x0, y, x1 - x0, ROW - 1, () -> press(row.click()), tip);
        g.renderItem(row.icon().getDefaultInstance(), x0 + 4, y);
        int x = x0 + 23, right = x1 - 3;
        int dark = color(PaletteColor.DEFAULT_TEXT_COLOR);
        if (row.buttons().stream().anyMatch(Button::menu)) {
            right -= font.width("⋯") + 10;
            int at = right;
            button(g, "menu:" + row.title().getString(), at, y + 1, 0, Component.literal("⋯"), false, dark, mx, my, () -> {
                menu = row;
                menuX = at;
                menuY = y + ROW;
            });
            right -= 2;
        }
        if (row.move() >= 0) {
            for (int delta : new int[] {1, -1}) {
                var arrow = Component.literal(delta < 0 ? "▲" : "▼");
                right -= font.width(arrow) + 10;
                button(g, (delta < 0 ? "up:" : "down:") + row.title().getString(), right, y + 1, 0, arrow, false, dark,
                        mx, my, () -> send(row.move(), "", delta));
                right -= 2;
            }
        }
        for (int i = row.buttons().size() - 1; i >= 0; i--) {
            var action = row.buttons().get(i);
            if (action.menu()) continue;
            var text = label(action);
            right -= font.width(text) + 10;
            button(g, "b:" + action.label() + ":" + row.title().getString(), right, y + 1, 0, text, action.active(), dark,
                    mx, my, () -> press(action));
            right -= 2;
        }
        if (row.check() >= 0) {
            // AE2's switch, as on the device hub.
            right -= 22;
            g.blit(CHECKBOX, right, y + 2, 0, row.check() > 0 ? 40 : 28, 22, 12, 64, 64);
            if (row.toggle() >= 0) area("check:" + row.title().getString(), right, y + 1, 22, 14,
                    () -> send(row.toggle(), "", 0), null);
            right -= 2;
        }
        g.drawString(font, fit(row.title(), right - x - 2), x, y + 4,
                row.state() < 0 ? UNAVAILABLE : ON_INSET, false);
    }

    private int dialog(GuiGraphics g, List<FormattedCharSequence> text, int extra, int dark) {
        int height = 18 + text.size() * 10 + extra + 24;
        int y = (this.height - height) / 2, x = width / 2 - 110;
        BackgroundGenerator.draw(220, height, g, x, y);
        for (int i = 0; i < text.size(); i++) g.drawString(font, text.get(i), x + 10, y + 9 + 10 * i, dark, false);
        return y + height - 22;
    }

    private void choices(GuiGraphics g, int y, int mx, int my, int dark, Runnable accept, Runnable cancel) {
        button(g, "confirm", width / 2 - 54, y, 50, tr("b.confirm"), false, dark, mx, my, accept);
        button(g, "cancel", width / 2 + 4, y, 50, tr("b.cancel"), false, dark, mx, my, cancel);
    }

    private void confirm(GuiGraphics g, int mx, int my, int dark) {
        int y = dialog(g, font.split(view.prompt(), 200), 0, dark);
        choices(g, y, mx, my, dark, () -> send(PhasePackets.CONFIRM, "", 0), () -> send(PhasePackets.CANCEL, "", 0));
    }

    private void ask(GuiGraphics g, int mx, int my, float partial, int dark) {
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
        int y = dialog(g, font.split(text, 200), 20, dark);
        entry.setX(width / 2 - 63);
        entry.setY(y - 20);
        entry.render(g, mx, my, partial);
        choices(g, y, mx, my, dark, this::submit, this::closeEntry);
    }

    private void menu(GuiGraphics g, int mx, int my, int dark) {
        var items = menu.buttons().stream().filter(Button::menu).toList();
        int width = 60;
        for (var item : items) width = Math.max(width, font.width(label(item)) + 12);
        int height = 13 * items.size();
        int x = Math.min(menuX, left + w - width - 8), y = Math.min(menuY, top + h - height - 8);
        area("dismiss", 0, 0, this.width, this.height, () -> menu = null, null);
        BackgroundGenerator.draw(width + 8, height + 8, g, x - 4, y - 4);
        for (int i = 0; i < items.size(); i++) {
            var item = items.get(i);
            int at = y + 13 * i;
            if (inside(mx, my, x, at, width, 13)) g.fill(x, at, x + width, at + 13, color(PaletteColor.SELECTION_COLOR));
            g.drawString(font, label(item), x + 4, at + 3,
                    item.label().equals("delete") ? color(PaletteColor.ERROR) : dark, false);
            area("m:" + item.label() + (item.position() == 0 ? "" : item.position()), x, at, width, 13,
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
