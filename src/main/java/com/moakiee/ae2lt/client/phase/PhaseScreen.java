package com.moakiee.ae2lt.client.phase;

import java.util.List;
import java.util.Locale;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;

final class PhaseScreen extends Screen {
    private static final List<Page> STATION = List.of(Page.EQUIPMENT, Page.STORAGE, Page.ORDERS, Page.FORGE);
    private static final List<Page> SETTINGS = List.of(Page.MODULES, Page.ENCHANT, Page.FORMS, Page.MINING,
            Page.PRESETS, Page.GROUPS, Page.WHEEL, Page.SHARE);
    private final ScreenStyle style = StyleManager.loadStyleDoc("/screens/common/common.json");
    private final PhaseList list = new PhaseList(this);
    private final PhasePresets presets = new PhasePresets(this);
    private final Scrollbar dialogScroll = new Scrollbar(Scrollbar.SMALL);
    private View view;
    private List<Page> pages;
    private Page page;
    private PhaseUi ui;
    private PhaseMining mining;
    private AETextField search, entry;
    private int left, top, panelWidth, panelHeight, navWidth, contentLeft, contentWidth;
    private boolean pending;
    private int pendingTicks;
    private Item nextGear;
    private boolean returning;
    private Button asking;
    private PhaseShortcutDialog shortcut;
    private Row menu;
    private int menuLeft, menuTop;
    private Component reading, note;
    private int statusTicks;

    PhaseScreen(View view) {
        super(tr(view.station() ? "station" : "hub"));
        this.view = view;
        pages = pages(view);
        page = initialPage();
        presets.update(view, true);
        statusTicks = 100;
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    boolean station() {
        return view.station();
    }

    private static List<Page> pages(View view) {
        return (view.station() ? STATION : SETTINGS).stream()
                .filter(tab -> tab == Page.MODULES || view.rows().stream().anyMatch(row ->
                        row.page() == (tab == Page.STORAGE ? Page.EQUIPMENT : tab))).toList();
    }

    boolean hit(String id) {
        return !pending && ui != null && ui.hit(id);
    }

    @Override
    protected void init() {
        panelWidth = Math.min(width - 8, 404);
        panelHeight = Math.min(height - 8, 268);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        navWidth = Math.clamp(panelWidth / 4 - 6, 72, 94);
        contentLeft = left + navWidth + 15;
        contentWidth = panelWidth - navWidth - 23;
        ui = new PhaseUi(font, style);
        if (search == null) {
            search = field();
            search.setPlaceholder(tr("search"));
            search.setResponder(value -> {
                list.reset();
                presets.reset();
            });
            entry = field();
            entry.setMaxLength(32);
            mining = new PhaseMining(this);
            mining.update(view);
        }
    }

    @Override
    protected void repositionElements() {
        var focused = getFocused();
        super.repositionElements();
        if (focused != null) setFocused(focused);
    }

    @Override
    protected void setInitialFocus() {
        if (asking != null) setFocused(entry);
    }

    AETextField field() {
        var field = new AETextField(style, font, 0, 0, 80, 12);
        field.setBordered(false);
        return field;
    }

    private static Item currentGear(View view) {
        for (var slot : view.gear()) if (slot.current()) return slot.icon();
        return Items.AIR;
    }

    private Gear configurableGear() {
        for (var slot : view.gear()) {
            if (slot.current() && slot.state() >= 0) return Gear.of(slot.icon().getDefaultInstance());
        }
        return null;
    }

    private Page initialPage() {
        var gear = configurableGear();
        if (gear != null) {
            var saved = AE2LTClientConfig.equipmentPage(gear);
            if (pages.contains(saved)) return saved;
            if (gear == Gear.TOOL && pages.contains(Page.FORMS)) return Page.FORMS;
        }
        return pages.isEmpty() ? Page.EQUIPMENT : pages.getFirst();
    }

    void update(View next) {
        boolean changedBank = !view.bank().equals(next.bank());
        boolean changedGear = currentGear(view) != currentGear(next);
        view = next;
        pending = false;
        pendingTicks = 0;
        note = null;
        statusTicks = 100;
        if (shortcut != null && !next.failed() && !changedBank) shortcut.accepted();
        shortcut = null;
        asking = null;
        menu = null;
        reading = null;
        if (getFocused() == entry || modal()) setFocused(null);
        if (!view.clipboard().isEmpty()) minecraft.keyboardHandler.setClipboard(view.clipboard());
        pages = pages(view);
        if (changedGear || !pages.contains(page)) {
            setFocused(null);
            page = initialPage();
        }
        if (changedGear || changedBank) clearSearch();
        if (mining != null) mining.update(view);
        presets.update(view, changedBank);
        dialogScroll.setCurrentScroll(0);
        if (ui != null) ui.begin(-1, -1, 0);
        if (!modal() && !view.failed()) {
            if (returning) send(PhasePackets.ASSEMBLY, "", 0);
            else if (nextGear != null) selectGear(nextGear);
        }
        nextGear = null;
        returning = false;
    }

    private void selectGear(Item gear) {
        if (pending) {
            nextGear = gear;
            return;
        }
        for (var slot : view.gear()) {
            if (slot.icon() == gear && !slot.current()) {
                send(slot.select(), "", 0);
                return;
            }
        }
    }

    private void back() {
        if (pending) returning = true;
        else send(PhasePackets.ASSEMBLY, "", 0);
    }

    void clearSearch() {
        list.reset();
        presets.reset();
        if (search != null) search.setValue("");
    }

    private void navigate(Page tab) {
        if (tab == Page.STORAGE) {
            send(PhasePackets.STORAGE, "", 0);
            return;
        }
        if (page == Page.MINING && mining != null && mining.editing()) mining.commit();
        setFocused(null);
        page = tab;
        var gear = configurableGear();
        if (gear != null) AE2LTClientConfig.rememberEquipmentPage(gear, tab);
        note = null;
        clearSearch();
    }

    private boolean modal() {
        return shortcut != null || asking != null || menu != null || reading != null || !view.prompt().getString().isEmpty();
    }

    void send(int action, String input, int position) {
        if (action == -1 || pending) return;
        pending = true;
        pendingTicks = 0;
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), action, hasShiftDown(), input, position));
    }

    void menu(Row row, int anchor, int bottom) {
        setFocused(null);
        menu = row;
        menuLeft = anchor;
        menuTop = bottom;
        dialogScroll.setCurrentScroll(0);
    }

    private boolean bound(Button button) {
        return button.label().equals("pin") && button.active() && !PhaseKeys.shortcut(button.position() - 1).isUnbound();
    }

    Component label(Button button) {
        if (bound(button)) return PhaseKeys.shortcut(button.position() - 1).getTranslatedKeyMessage();
        return tr("b." + button.label(), button.position());
    }

    void action(GuiGraphics graphics, Row row, Button button, int left, int top, int width) {
        boolean marked = button.label().equals("pin") ? bound(button) : button.active();
        ui.button(graphics, "b:" + button.label() + ":" + row.title().getString(), left, top, width, label(button),
                marked, () -> press(row, button), null);
    }

    void press(Button button) {
        press(menu, button);
    }

    private void press(Row row, Button button) {
        if (button == null || pending) return;
        menu = null;
        if (button.label().equals("pin")) {
            shortcut = new PhaseShortcutDialog(view.rows(), row, button);
            setFocused(null);
            return;
        }
        switch (button.input()) {
            case NONE -> send(button.action(), "", button.position());
            case PASTE -> {
                String text = minecraft.keyboardHandler.getClipboard().strip();
                if (text.startsWith("AE2LT/") && text.length() <= 30000) send(button.action(), text, button.position());
                else note = tr("paste_invalid");
            }
            default -> {
                asking = button;
                String initial = "";
                if (button.input() == PhasePackets.Input.NAME && button.label().equals("rename") && row != null) {
                    String raw = row.title().getString();
                    String[] parts = raw.split(" · ");
                    initial = row.section().equals("incoming") && row.icon() == Items.REDSTONE_TORCH && parts.length > 1
                            ? parts[1] : parts[0];
                }
                entry.setValue(initial);
                setFocused(entry);
                if (!initial.isEmpty()) entry.selectAll();
            }
        }
    }

    void newPreset(Row save) {
        if (pending) return;
        presets.begin(view);
        press(save.click());
    }

    private void submit() {
        String value = entry.getValue().strip();
        if (asking == null || value.isBlank() || !presets.valid() || pending) return;
        int position = presets.creating() ? presets.options(value) : asking.position();
        if (presets.creating()) clearSearch();
        send(asking.action(), value, position);
        closeEntry();
    }

    private void closeEntry() {
        asking = null;
        presets.cancel();
        setFocused(null);
    }

    private boolean equippedPage() {
        return !station() && (page == Page.MODULES || page == Page.ENCHANT || page == Page.FORMS || page == Page.MINING);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (pending) return true;
        if (shortcut != null && button >= 2) {
            shortcut.capture(InputConstants.Type.MOUSE.getOrCreate(button));
            return true;
        }
        if (asking != null && entry.isMouseOver(mouseX, mouseY)) {
            setFocused(entry);
            entry.mouseClicked(mouseX, mouseY, button);
            return true;
        }
        var hit = ui.under(mouseX, mouseY);
        if (!modal()) {
            if (page == Page.MINING) {
                if (mining.focus(mouseX, mouseY, button)) return true;
                if (mining.editing() && (hit == null || !hit.id().startsWith("slider:"))) mining.commit();
            } else if (search.isMouseOver(mouseX, mouseY)) {
                setFocused(search);
                search.mouseClicked(mouseX, mouseY, button);
                return true;
            }
            setFocused(null);
        }
        if (ui.startDrag(mouseX, mouseY, button)) return true;
        if (hit == null) return true;
        if (button == 1 && hit.tip() != null && !modal()) {
            reading = hit.tip();
            dialogScroll.setCurrentScroll(0);
        } else if (button == 0 && hit.run() != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1));
            hit.run().run();
        }
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (!mining.drag(mouseX, false)) ui.drag(mouseX, mouseY, button, false);
        return true;
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!mining.drag(mouseX, true)) ui.drag(mouseX, mouseY, button, true);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        ui.wheel(mouseX, mouseY, vertical);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        boolean escape = key == GLFW.GLFW_KEY_ESCAPE;
        if (pending) {
            if (escape) {
                if (mining.editing()) mining.cancel();
                else onClose();
            } else if (mining.editing() && key != GLFW.GLFW_KEY_TAB) {
                if (enter) mining.deferCommit();
                else getFocused().keyPressed(key, scan, modifiers);
            }
            return true;
        }
        if (shortcut != null) {
            if (escape) shortcut = null;
            else if (enter) shortcut.submit(this);
            else shortcut.keyPressed(key, scan);
        } else if (asking != null) {
            if (enter) submit();
            else if (escape) closeEntry();
            else entry.keyPressed(key, scan, modifiers);
        } else if (menu != null || reading != null) {
            if (escape || enter && reading != null) {
                menu = null;
                reading = null;
            }
        } else if (modal()) {
            if (enter) send(PhasePackets.CONFIRM, "", 0);
            else if (escape) send(PhasePackets.CANCEL, "", 0);
        } else if (page == Page.MINING && key == GLFW.GLFW_KEY_TAB) {
            mining.nextField();
        } else if (mining.editing()) {
            if (enter) mining.commit();
            else if (escape) mining.cancel();
            else getFocused().keyPressed(key, scan, modifiers);
        } else if (search.isFocused()) {
            if (escape || enter) setFocused(null);
            else search.keyPressed(key, scan, modifiers);
        } else if (escape) onClose();
        else if (page != Page.MINING && key == GLFW.GLFW_KEY_F && hasControlDown()) {
            setFocused(search);
            search.selectAll();
        } else if (com.moakiee.ae2lt.client.hub.DeviceHubKeyMappings.OPEN_CONFIG.matches(key, scan)
                || minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
        } else return super.keyPressed(key, scan, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return getFocused() != null && (!pending || mining.editing()) && getFocused().charTyped(character, modifiers);
    }

    private static Component tabLabel(Page tab) {
        return tr(tab.name().toLowerCase(Locale.ROOT));
    }

    private static Item icon(Page tab) {
        return switch (tab) {
            case EQUIPMENT -> Items.IRON_CHESTPLATE;
            case STORAGE -> Items.CHEST;
            case FORGE -> Items.SMITHING_TABLE;
            case ORDERS -> Items.CRAFTING_TABLE;
            case MODULES -> Items.COMPARATOR;
            case ENCHANT -> Items.ENCHANTED_BOOK;
            case FORMS -> Items.NETHERITE_PICKAXE;
            case MINING -> Items.CLOCK;
            case PRESETS -> Items.WRITABLE_BOOK;
            case GROUPS -> Items.REDSTONE_TORCH;
            case WHEEL -> Items.COMPASS;
            case SHARE -> Items.PAPER;
        };
    }

    private void navigation(GuiGraphics graphics, int bodyTop, int bodyHeight) {
        int start = left + 8;
        int step = Math.min(22, bodyHeight / Math.max(1, pages.size()));
        ui.panel(graphics, start, bodyTop, navWidth, bodyHeight);
        for (int index = 0; index < pages.size(); index++) {
            var tab = pages.get(index);
            int line = bodyTop + index * step;
            boolean light = ui.row(graphics, start, line, navWidth, step, tab == page, 0);
            graphics.renderItem(icon(tab).getDefaultInstance(), start + 5, line + (step - 16) / 2);
            var label = tabLabel(tab);
            ui.text(graphics, label, start + 24, line + (step - 8) / 2, navWidth - 27,
                    light ? PhaseUi.INK : PhaseUi.TEXT);
            ui.area("tab:" + tab.name(), start, line, navWidth, step, () -> navigate(tab),
                    font.width(label) > navWidth - 27 ? label : null);
        }
        boolean hub = view.gear().stream().anyMatch(slot -> slot.icon() != com.moakiee.ae2lt.registry.ModItems.TIANGONG.get());
        ui.button(graphics, "back", start, top + panelHeight - 23, navWidth,
                tr(station() ? "to_assembly" : hub ? "to_hub" : "ui.close"), false,
                station() || hub ? this::back : this::onClose, null);
    }

    private void toolbar(GuiGraphics graphics, int line) {
        int start = contentLeft;
        if (equippedPage()) {
            for (int index = 0; index < view.gear().size(); index++) {
                var slot = view.gear().get(index);
                ui.slot(graphics, "gear:" + index, start, line + 1, slot.icon(), slot.current(), slot.state() > 0,
                        () -> selectGear(slot.icon()), slot.name());
                start += 21;
            }
        }
        int end = contentLeft + contentWidth;
        if (page != Page.MINING) {
            int searchWidth = Math.min(126, Math.min(contentWidth / 2, end - start - 3));
            end -= searchWidth;
            ui.field(graphics, search, end, line + 4, searchWidth);
        }
        if (equippedPage()) {
            var active = view.gear().stream().filter(slot -> slot.current()).findFirst().orElse(null);
            if (active != null && font.width(active.icon().getDescription()) <= end - start - 5) {
                ui.text(graphics, active.icon().getDescription(), start + 1, line + 6, end - start - 5, ui.dark);
            } else if (active == null) {
                ui.text(graphics, tabLabel(page), start, line + 6, end - start - 4, ui.dark);
            }
        } else {
            graphics.renderItem(icon(page).getDefaultInstance(), start, line + 2);
            ui.text(graphics, tabLabel(page), start + 20, line + 6, end - start - 24, ui.dark);
        }
    }

    private void header(GuiGraphics graphics) {
        var corner = station() ? view.bank() : tr("phase_now", view.phase());
        var heading = station() && pages.size() == 1 && page == Page.FORGE ? tabLabel(page) : title;
        int headingWidth = Math.min(panelWidth / 2 - 15, font.width(heading));
        ui.text(graphics, heading, left + 9, top + 8, headingWidth, ui.dark);
        String right = ui.fit(corner, panelWidth - headingWidth - 30);
        int offset = left + panelWidth - font.width(right) - 9;
        graphics.drawString(font, right, offset, top + 8, ui.dark, false);
        ui.area("bank", offset, top + 5, font.width(right), 14, null,
                station() ? view.bank() : corner.copy().append("\n").append(view.bank()));
        ui.rule(graphics, left + 8, top + 20, panelWidth - 16);
    }

    @Override
    public void tick() {
        super.tick();
        if (pending && ++pendingTicks >= 60) {
            pending = false;
            shortcut = null;
            pendingTicks = 0;
            note = tr("stale");
        }
        if (statusTicks > 0 && !modal()) statusTicks--;
    }

    private void footer(GuiGraphics graphics) {
        boolean result = (view.failed() || statusTicks > 0) && !view.status().getString().isBlank();
        boolean failed = note != null || result && view.failed();
        var status = note != null ? note : result ? view.status() : page == Page.MINING ? tr("ui.formula")
                : tr("footer_" + page.name().toLowerCase(Locale.ROOT));
        int line = top + panelHeight - 23;
        int color = failed ? ui.error : result ? 0xff245f3e : ui.dark;
        var bar = failed ? GuiSprite.COMMON_ACCENT_RED : result ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_BLUE;
        bar.draw(graphics, contentLeft, line + 3, 2, 10);
        ui.text(graphics, status, contentLeft + 6, line + 4, contentWidth - 7, color);
        ui.area("footer", contentLeft, line, contentWidth, 16, null,
                font.width(status) > contentWidth - 7 || status.getString().contains("\n") ? status : null);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        super.render(graphics, mouseX, mouseY, partial);
        boolean modal = modal();
        ui.begin(modal ? -1 : mouseX, modal ? -1 : mouseY, partial);
        ui.frame(graphics, left, top, panelWidth, panelHeight);
        header(graphics);
        int bodyTop = top + 26;
        int bodyHeight = panelHeight - 55;
        navigation(graphics, bodyTop, bodyHeight);
        toolbar(graphics, bodyTop);
        int listTop = bodyTop + 25;
        int height = bodyHeight - 25;
        String filter = search.getValue().strip().toLowerCase(Locale.ROOT);
        if (page == Page.PRESETS) presets.draw(ui, graphics, contentLeft, listTop, contentWidth, height, filter);
        else if (page == Page.MINING) mining.draw(ui, graphics, contentLeft, listTop, contentWidth, height);
        else list.draw(ui, graphics, view.rows(), page, filter, contentLeft, listTop, contentWidth, height);
        footer(graphics);
        if (modal) {
            ui.begin(mouseX, mouseY, partial);
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 400);
            GuiSprite.COMMON_DIMMER.overlay(graphics, left + 2, top + 2, panelWidth - 4, panelHeight - 4);
            if (shortcut != null) shortcut.draw(ui, graphics, width / 2, this.height / 2, Math.min(298, panelWidth - 12),
                    () -> shortcut.submit(this), () -> shortcut = null);
            else if (asking != null) input(graphics);
            else if (menu != null) overflow(graphics);
            else message(graphics);
            if (!pending) ui.tooltip(graphics);
            graphics.pose().popPose();
        } else if (!pending) ui.tooltip(graphics);
    }

    private void choices(GuiGraphics graphics, int line, Component accept, Runnable confirm, Runnable cancel) {
        int middle = width / 2;
        ui.button(graphics, "confirm", middle - 72, line, 68, accept, false, confirm, null);
        ui.button(graphics, "cancel", middle + 4, line, 68, tr("b.cancel"), false, cancel, null);
    }

    private void input(GuiGraphics graphics) {
        int dialogWidth = Math.min(presets.creating() ? 226 : 216, panelWidth - 12);
        int start = (width - dialogWidth) / 2;
        int dialogHeight = presets.creating() ? 176 : 72;
        int line = (height - dialogHeight) / 2;
        if (presets.creating()) {
            presets.dialog(ui, graphics, entry, start, line, dialogWidth);
        } else {
            ui.frame(graphics, start, line, dialogWidth, dialogHeight);
            var title = tr("ask." + asking.input().name().toLowerCase(Locale.ROOT));
            ui.text(graphics, title, start + 10, line + 8, dialogWidth - 20, ui.dark);
            ui.rule(graphics, start + 8, line + 19, dialogWidth - 16);
            int fieldWidth = Math.min(126, dialogWidth - 20);
            ui.field(graphics, entry, start + (dialogWidth - fieldWidth) / 2, line + 27, fieldWidth);
        }
        choices(graphics, line + dialogHeight - 24, tr(presets.creating() ? "ui.save" : "b.confirm"),
                entry.getValue().isBlank() || !presets.valid() ? null : this::submit, this::closeEntry);
    }

    private void message(GuiGraphics graphics) {
        int dialogWidth = Math.min(282, panelWidth - 12);
        int start = (width - dialogWidth) / 2;
        var message = reading != null ? reading : view.prompt();
        int lines = font.split(message, dialogWidth - 30).size();
        int dialogHeight = Math.clamp(lines * 11 + 66, 86, panelHeight - 12);
        int line = (height - dialogHeight) / 2;
        ui.frame(graphics, start, line, dialogWidth, dialogHeight);
        ui.text(graphics, tr(reading != null ? "ui.details" : "ui.confirm_title"),
                start + 10, line + 8, dialogWidth - 20, ui.dark);
        ui.rule(graphics, start + 8, line + 19, dialogWidth - 16);
        ui.paragraph(graphics, dialogScroll, message, start + 9, line + 26, dialogWidth - 18, dialogHeight - 56);
        if (reading != null) {
            ui.button(graphics, "cancel", width / 2 - 39, line + dialogHeight - 24, 78, tr("ui.close"), false,
                    () -> reading = null, null);
        } else {
            choices(graphics, line + dialogHeight - 24, tr("b.confirm"),
                    () -> send(PhasePackets.CONFIRM, "", 0), () -> send(PhasePackets.CANCEL, "", 0));
        }
    }

    private void overflow(GuiGraphics graphics) {
        var actions = menu.buttons().stream().filter(Button::menu).toList();
        int itemHeight = 18;
        int visible = Math.min(actions.size(), Math.max(1, (panelHeight - 36) / itemHeight));
        int menuWidth = 92;
        for (var button : actions) menuWidth = Math.max(menuWidth, font.width(label(button)) + 26);
        menuWidth = Math.min(menuWidth, panelWidth - 36);
        int totalWidth = menuWidth + (actions.size() > visible ? 10 : 0);
        int menuHeight = visible * itemHeight;
        int start = Math.clamp(menuLeft, left + 12, left + panelWidth - totalWidth - 12);
        int line = Math.clamp(menuTop, top + 24, top + panelHeight - menuHeight - 12);
        ui.area("dismiss", 0, 0, width, height, () -> menu = null, null);
        ui.frame(graphics, start - 6, line - 6, totalWidth + 12, menuHeight + 12);
        ui.panel(graphics, start, line, totalWidth, menuHeight);
        int first = ui.scroll(graphics, dialogScroll, start, line, totalWidth, menuHeight, actions.size() - visible);
        for (int index = 0; index < visible; index++) {
            var button = actions.get(first + index);
            int at = line + index * itemHeight;
            boolean danger = button.label().equals("delete");
            boolean hover = ui.over(start, at, menuWidth, itemHeight);
            (hover ? GuiSprite.COMMON_ROW_HOVER : GuiSprite.COMMON_ROW_NORMAL)
                    .draw(graphics, start, at, menuWidth, itemHeight);
            if (index > 0 && danger) ui.divider(graphics, start, at, menuWidth);
            if (danger) {
                GuiSprite.COMMON_ACCENT_RED.draw(graphics, start, at, 2, itemHeight);
            } else if (button.active()) {
                (hover ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GREEN)
                        .draw(graphics, start, at, 2, itemHeight);
            }
            if (button.active()) {
                graphics.drawString(font, "✓", start + menuWidth - 12, at + (itemHeight - 8) / 2,
                        hover ? PhaseUi.ACTIVE_LIGHT : PhaseUi.ACTIVE, false);
            }
            int textColor = danger
                    ? (hover ? PhaseUi.WARNING_LIGHT : PhaseUi.WARNING)
                    : (hover ? PhaseUi.INK : PhaseUi.TEXT);
            ui.text(graphics, label(button), start + 8, at + (itemHeight - 8) / 2, menuWidth - 22, textColor);
            ui.area("m:" + button.label() + (button.position() == 0 ? "" : button.position()), start, at,
                    menuWidth, itemHeight, () -> press(button), null);
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (mining != null) mining.cancel();
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), PhasePackets.CLOSE, false, "", 0));
        super.onClose();
    }
}
