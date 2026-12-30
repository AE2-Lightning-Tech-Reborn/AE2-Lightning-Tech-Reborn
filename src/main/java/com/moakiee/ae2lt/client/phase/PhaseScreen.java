package com.moakiee.ae2lt.client.phase;

import java.util.List;
import java.util.Locale;

import org.lwjgl.glfw.GLFW;

import com.mojang.blaze3d.platform.InputConstants;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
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
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.MagnetFilters;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;
import com.moakiee.ae2lt.tiangong.PhasePackets.View;

final class PhaseScreen extends Screen {
    private static final List<Page> SETTINGS = List.of(Page.FORMS, Page.MINING, Page.MODULES, Page.ENCHANT,
            Page.MYTHIC, Page.PRESETS, Page.GROUPS, Page.WHEEL, Page.SHARE);
    private final ScreenStyle style = StyleManager.loadStyleDoc("/screens/common/common.json");
    private final PhaseList list = new PhaseList(this);
    private final PhasePresets presets = new PhasePresets(this);
    private final Scrollbar dialogScroll = new Scrollbar(Scrollbar.SMALL);
    private View view;
    private List<Page> pages;
    private Page page;
    private PhaseUi ui;
    private PhaseMining mining;
    private ModularUI phaseUi;
    private UIElement bodyFields;
    private UIElement modalFields;
    private TextField search, entry;
    private TextField focusedField;
    private int left, top, panelWidth, panelHeight, navWidth, contentLeft, contentWidth;
    private boolean pending;
    private int pendingTicks;
    private Item nextGear;
    private Button asking;
    private PhaseShortcutDialog shortcut;
    private MagnetFilterDialog magnet;
    private PhaseGroupDialog groups;
    private Row menu;
    private int menuLeft, menuTop;
    private Component reading, note;
    private int statusTicks;

    PhaseScreen(View view) {
        super(tr("hub"));
        this.view = view;
        pages = pages(view);
        page = initialPage();
        presets.update(view, true);
        statusTicks = 100;
    }

    static Component tr(String key, Object... args) {
        return Component.translatable("ae2lt.phase." + key, args);
    }

    private static List<Page> pages(View view) {
        return SETTINGS.stream()
                .filter(tab -> view.rows().stream().anyMatch(row -> row.page() == tab)).toList();
    }

    boolean hit(String id) {
        return !pending && ui != null && ui.hit(id);
    }

    @Override
    protected void init() {
        releasePhaseUi();
        panelWidth = Math.min(width - 8, 404);
        panelHeight = Math.min(height - 8, 268);
        left = (width - panelWidth) / 2;
        top = (height - panelHeight) / 2;
        navWidth = Math.clamp(panelWidth / 4 - 6, 72, 94);
        contentLeft = left + navWidth + 15;
        contentWidth = panelWidth - navWidth - 23;
        ui = new PhaseUi(font, style);
        ui.setOrigin(0, 0);

        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(l -> l.width(width).height(height));
        var bodyCanvas = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mouseX, mouseY, x, y, w, h, partial) -> drawBody(graphics, (int) mouseX, (int) mouseY, partial)));
        root.addChild(LdlibScreens.at(bodyCanvas, 0, 0, width, height));
        bodyFields = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.addChild(LdlibScreens.at(bodyFields, 0, 0, width, height));
        var modalCanvas = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mouseX, mouseY, x, y, w, h, partial) -> drawModal(graphics, (int) mouseX, (int) mouseY, partial)));
        root.addChild(LdlibScreens.at(modalCanvas, 0, 0, width, height));
        modalFields = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.addChild(LdlibScreens.at(modalFields, 0, 0, width, height));
        var tipLayer = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mouseX, mouseY, x, y, w, h, partial) -> {
                    if (!pending && ui != null) ui.tooltip(graphics, !modal());
                }));
        root.addChild(LdlibScreens.at(tipLayer, 0, 0, width, height));

        if (search == null) {
            search = bodyField();
            setPlaceholder(search, tr("search"));
            search.setTextResponder(value -> {
                list.reset();
                if (page == Page.PRESETS) presets.reset();
            });
            entry = modalField();
            entry.setTextValidator(value -> value.length() <= 32);
            mining = new PhaseMining(this);
            mining.update(view);
        } else {
            bodyFields.addChild(search);
            mining.attachTo(bodyFields);
            modalFields.addChild(entry);
            if (groups != null) groups.attachTo(modalFields);
        }
        phaseUi = LdlibScreens.embed(this, root, this::addRenderableWidget);
        if (focusedField != null) focusField(focusedField);
    }

    private void releasePhaseUi() {
        if (phaseUi != null && !phaseUi.isRemoved()) {
            removeWidget(phaseUi.getWidget());
            phaseUi.onRemoved();
        }
        phaseUi = null;
    }

    @Override
    protected void repositionElements() {
        var focused = focusedField;
        super.repositionElements();
        if (focused != null) focusField(focused);
    }

    @Override
    protected void setInitialFocus() {
        if (asking != null) focusField(entry);
    }

    TextField bodyField() {
        return createField(bodyFields);
    }

    TextField modalField() {
        return createField(modalFields);
    }

    private TextField createField(UIElement parent) {
        var field = new TextField().setAnyString();
        LdlibForm.styleField(field, 12, () -> true);
        field.textFieldStyle(s -> s.textColor(style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB()));
        field.setVisible(false);
        if (parent != null) parent.addChild(LdlibScreens.at(field, 0, 0, 80, 12));
        return field;
    }

    void focusField(TextField field) {
        if (focusedField != null && focusedField != field) {
            focusedField.blur();
        }
        focusedField = field;
        if (field != null && phaseUi != null) {
            setFocused(phaseUi.getWidget());
            field.focus();
        } else {
            setFocused(null);
        }
    }

    TextField focusedField() {
        return focusedField != null && focusedField.isFocused() ? focusedField : null;
    }

    static void selectAll(TextField field) {
        int len = field.getRawText().length();
        field.setCursor(len);
        field.setSelection(0, len);
    }

    void setPlaceholder(TextField field, Component placeholder) {
        field.textFieldStyle(s -> s.placeholder(placeholder.copy().withColor(
                style.getColor(PaletteColor.TEXTFIELD_PLACEHOLDER).toARGB() & 0xFFFFFF)));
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
        return pages.isEmpty() ? Page.MODULES : pages.getFirst();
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
        if (magnet != null && (changedGear || changedBank || next.failed() || !magnet.refresh(next))) magnet = null;
        asking = null;
        menu = null;
        reading = null;
        if (focusedField == entry || modal()) focusField(null);
        if (next.groupPanel() != null && groups != null && next.failed()) groups.retry(next.groupPanel(), next.status());
        else {
            if (groups != null) groups.detach();
            groups = next.groupPanel() == null ? null : new PhaseGroupDialog(this, next.groupPanel());
        }
        if (!view.clipboard().isEmpty()) minecraft.keyboardHandler.setClipboard(view.clipboard());
        pages = pages(view);
        if (changedGear) focusField(null);
        if (!pages.contains(page)) {
            focusField(null);
            clearSearch();
            list.leave();
            page = initialPage();
        } else if (changedGear && configurableGear() != null && equipmentTab(page)) {
            AE2LTClientConfig.rememberEquipmentPage(configurableGear(), page);
        }
        if (changedBank) {
            clearSearch();
            list.clearPositions();
            presets.reset();
        }
        if (mining != null) mining.update(view);
        presets.update(view, changedBank);
        dialogScroll.setCurrentScroll(0);
        if (ui != null) ui.begin(-1, -1, 0);
        if (!modal() && !view.failed() && nextGear != null) selectGear(nextGear);
        nextGear = null;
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

    void clearSearch() {
        if (search != null && !search.getRawText().isEmpty()) search.setText("", true);
    }

    private void navigate(Page tab) {
        if (tab == page) return;
        if (page == Page.MINING && mining != null && mining.editing()) mining.commit();
        focusField(null);
        clearSearch();
        list.leave();
        page = tab;
        var gear = configurableGear();
        if (gear != null) AE2LTClientConfig.rememberEquipmentPage(gear, tab);
        note = null;
    }

    private boolean modal() {
        return magnet != null || groups != null || shortcut != null || asking != null || menu != null || reading != null || !view.prompt().getString().isEmpty();
    }

    void send(int action, String input, int position) {
        if (action == -1 || pending) return;
        pending = true;
        pendingTicks = 0;
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), action, hasShiftDown(), input, position));
    }

    void menu(Row row, int anchor, int bottom) {
        focusField(null);
        menu = row;
        menuLeft = anchor;
        menuTop = bottom;
        dialogScroll.setCurrentScroll(0);
    }

    private boolean bound(Button button) {
        return button.label().equals("pin") && button.active() && !PhaseKeys.shortcut(button.position() - 1).isUnbound();
    }

    Component label(Button button) {
        if (button.label().equals("group") && button.position() > 0) return tr("group.count", button.position());
        if (bound(button)) return PhaseKeys.shortcut(button.position() - 1).getTranslatedKeyMessage();
        if (button.label().equals("toggle_form_off") && menu != null && menu.value() != null) return menu.value();
        return tr("b." + button.label(), button.position());
    }

    void action(GuiGraphics graphics, Row row, Button button, int left, int top, int width) {
        boolean marked = button.label().equals("pin") ? bound(button) : button.active();
        var tip = row.section().equals("sockets") && button.label().equals("remove") ? tr("gem_remove") : null;
        ui.button(graphics, "b:" + button.label() + ":" + row.title().getString(), left, top, width, label(button),
                marked, () -> press(row, button), tip);
    }

    void press(Button button) {
        press(menu, button);
    }

    private void press(Row row, Button button) {
        if (button == null || pending) return;
        menu = null;
        if (button.label().equals(MagnetFilters.BUTTON)) {
            magnet = new MagnetFilterDialog(this, currentGear(view), button.action());
            focusField(null);
            ui.begin(-1, -1, 0);
            return;
        }
        if (button.label().equals("pin")) {
            shortcut = new PhaseShortcutDialog(view.rows(), row, button);
            focusField(null);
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
                entry.setText(initial, false);
                focusField(entry);
                if (!initial.isEmpty()) selectAll(entry);
            }
        }
    }

    void newPreset(Row save) {
        if (pending) return;
        presets.begin(view);
        press(save.click());
    }

    private void submit() {
        String value = entry.getRawText().strip();
        if (asking == null || value.isBlank() || !presets.valid() || pending) return;
        int position = presets.creating() ? presets.options(value) : asking.position();
        if (presets.creating()) clearSearch();
        send(asking.action(), value, position);
        closeEntry();
    }

    private void closeEntry() {
        asking = null;
        presets.cancel();
        focusField(null);
    }

    private static boolean equipmentTab(Page tab) {
        return tab == Page.MODULES || tab == Page.ENCHANT || tab == Page.MYTHIC || tab == Page.FORMS || tab == Page.MINING;
    }

    boolean clickField(TextField field, double mouseX, double mouseY, int button) {
        if (field == null || !field.isVisible() || !field.isMouseOverElement((float) mouseX, (float) mouseY)) return false;
        focusField(field);
        if (button == 1) field.setText("", true);
        else if (phaseUi != null) {
            phaseUi.refreshHoveredElementAtScreen((float) mouseX, (float) mouseY);
            phaseUi.getWidget().mouseClicked(mouseX, mouseY, button);
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (pending) return true;
        if (groups != null && groups.focus(mouseX, mouseY, button)) return true;
        if (shortcut != null && button >= 2) {
            shortcut.capture(InputConstants.Type.MOUSE.getOrCreate(button));
            return true;
        }
        if (asking != null && clickField(entry, mouseX, mouseY, button)) {
            return true;
        }
        var hit = ui.under(mouseX, mouseY);
        if (!modal()) {
            if (page == Page.MINING) {
                if (mining.focus(mouseX, mouseY, button)) return true;
                if (mining.editing() && (hit == null || !hit.id().startsWith("slider:"))) mining.commit();
            } else if (clickField(search, mouseX, mouseY, button)) {
                return true;
            }
            focusField(null);
        }
        if (ui.startDrag(mouseX, mouseY, button)) return true;
        if (hit == null) return true;
        if (magnet != null && button == 1) {
            magnet.clear(hit.id());
            return true;
        }
        if (button == 1 && !modal() && page == Page.MYTHIC && list.removeGem(hit.id())) return true;
        if (button == 1 && !modal() && list.cycle(hit.id(), -1)) return true;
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

    void dispatchKeyToField(int key, int scan, int modifiers) {
        if (phaseUi != null && focusedField() != null) {
            phaseUi.getWidget().keyPressed(key, scan, modifiers);
        }
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        boolean enter = key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER;
        boolean escape = key == GLFW.GLFW_KEY_ESCAPE;
        if (magnet != null) {
            if (escape || minecraft.options.keyInventory.matches(key, scan)) magnet = null;
            return true;
        }
        if (pending) {
            if (escape) {
                if (mining.editing()) mining.cancel();
                else onClose();
            } else if (mining.editing() && key != GLFW.GLFW_KEY_TAB) {
                if (enter) mining.deferCommit();
                else dispatchKeyToField(key, scan, modifiers);
            }
            return true;
        }
        if (groups != null) {
            if (escape) closeGroups();
            else if (enter) groups.submit();
            else groups.keyPressed(key, scan, modifiers);
        } else if (shortcut != null) {
            if (escape) shortcut = null;
            else if (enter) shortcut.submit(this);
            else shortcut.keyPressed(key, scan);
        } else if (asking != null) {
            if (enter) submit();
            else if (escape) closeEntry();
            else dispatchKeyToField(key, scan, modifiers);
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
            else dispatchKeyToField(key, scan, modifiers);
        } else if (search.isFocused()) {
            if (escape || enter) focusField(null);
            else dispatchKeyToField(key, scan, modifiers);
        } else if (escape) onClose();
        else if (page != Page.MINING && key == GLFW.GLFW_KEY_F && hasControlDown()) {
            focusField(search);
            selectAll(search);
        } else if (com.moakiee.ae2lt.client.hub.DeviceHubKeyMappings.OPEN_CONFIG.matches(key, scan)
                || minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
        } else return super.keyPressed(key, scan, modifiers);
        return true;
    }

    @Override
    public boolean charTyped(char character, int modifiers) {
        return focusedField() != null && (!pending || mining.editing()) && phaseUi != null
                && phaseUi.getWidget().charTyped(character, modifiers);
    }

    private static Component tabLabel(Page tab) {
        return tr(tab.name().toLowerCase(Locale.ROOT));
    }

    private static Item icon(Page tab) {
        return switch (tab) {
            case EQUIPMENT -> Items.IRON_CHESTPLATE;
            case FORGE -> Items.SMITHING_TABLE;
            case ORDERS -> Items.CRAFTING_TABLE;
            case MODULES, STATUS -> Items.COMPARATOR;
            case ENCHANT -> Items.ENCHANTED_BOOK;
            case MYTHIC -> ModItems.MYTHIC_MODULE == null ? Items.AMETHYST_SHARD : ModItems.MYTHIC_MODULE.get();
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
        int heading = 14;
        int step = Math.min(22, (bodyHeight - 2 * heading) / Math.max(1, pages.size()));
        ui.panel(graphics, start, bodyTop, navWidth, bodyHeight);
        int line = bodyTop;
        for (var tab : pages) {
            if (tab == pages.getFirst() || tab == Page.PRESETS) {
                var group = tr(equipmentTab(tab) ? "nav_gear" : "nav_profiles");
                ui.headerBar(graphics, start, line, navWidth, heading);
                ui.text(graphics, group, start + 5, line + 3, navWidth - 9, PhaseUi.ACCENT);
                line += heading;
            }
            boolean light = ui.row(graphics, start, line, navWidth, step, tab == page, 0);
            graphics.renderItem(icon(tab).getDefaultInstance(), start + 5, line + (step - 16) / 2);
            var label = tabLabel(tab);
            ui.text(graphics, label, start + 24, line + (step - 8) / 2, navWidth - 27,
                    light ? PhaseUi.INK : PhaseUi.TEXT);
            ui.area("tab:" + tab.name(), start, line, navWidth, step, () -> navigate(tab),
                    font.width(label) > navWidth - 27 ? label : null);
            line += step;
        }
        ui.button(graphics, "close", start, top + panelHeight - 23, navWidth,
                tr("ui.close"), false, this::onClose, null);
    }

    private int toolbar(GuiGraphics graphics, int line) {
        int start = contentLeft;
        boolean equipment = equipmentTab(page);
        if (equipment) {
            for (int index = 0; index < view.gear().size(); index++) {
                var slot = view.gear().get(index);
                ui.slot(graphics, "gear:" + index, start, line + 1, slot.icon(), slot.current(), slot.state() > 0,
                        () -> selectGear(slot.icon()), slot.name());
                start += 21;
            }
        }
        int end = contentLeft + contentWidth;
        if (page != Page.MINING) {
            int searchWidth = Math.min(equipment ? 90 : 126, Math.min(contentWidth / 2, end - start - 3));
            end -= searchWidth;
            ui.field(search, end, line + 4, searchWidth);
        }
        var status = equipment ? view.rows().stream().filter(row -> row.page() == Page.STATUS).findFirst().orElse(null) : null;
        if (status != null) {
            if (status.value() != null && end - start > 22)
                ui.text(graphics, status.value(), start + 1, line + 6, end - start - 5, ui.dark);
            var label = tr("status_details");
            int size = Math.min(contentWidth / 3, font.width(label) + 14);
            int sourceWidth = contentWidth - size - 5;
            ui.text(graphics, status.title(), contentLeft, line + 26, sourceWidth, ui.dark);
            ui.area("source", contentLeft, line + 22, sourceWidth, 16, null, ui.overflowTip(status.title(), sourceWidth));
            ui.button(graphics, "status", contentLeft + contentWidth - size, line + 22, size, label, false, () -> {
                reading = status.hint();
                dialogScroll.setCurrentScroll(0);
            }, null);
            return 42;
        }
        graphics.renderItem(icon(page).getDefaultInstance(), start, line + 2);
        ui.text(graphics, tabLabel(page), start + 20, line + 6, end - start - 24, ui.dark);
        return 25;
    }

    private void header(GuiGraphics graphics) {
        var corner = tr("phase_now", view.phase());
        var heading = title;
        int headingWidth = Math.min(panelWidth / 2 - 15, font.width(heading));
        ui.text(graphics, heading, left + 9, top + 8, headingWidth, ui.dark);
        String right = ui.fit(corner, panelWidth - headingWidth - 30);
        int offset = left + panelWidth - font.width(right) - 9;
        graphics.drawString(font, right, offset, top + 8, ui.dark, false);
        ui.area("bank", offset, top + 5, font.width(right), 14, null, ui.overflowTip(corner, panelWidth - headingWidth - 30));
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
                ui.overflowTip(status, contentWidth - 7));
    }

    private void hideAllFields() {
        if (search != null) search.setVisible(false);
        if (entry != null) entry.setVisible(false);
        if (mining != null) mining.hideFields();
        if (groups != null) groups.hideFields();
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        hideAllFields();
        super.render(graphics, mouseX, mouseY, partial);
    }

    private void drawBody(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        boolean modal = modal();
        ui.begin(modal ? -1 : mouseX, modal ? -1 : mouseY, partial);
        ui.frame(graphics, left, top, panelWidth, panelHeight);
        header(graphics);
        int bodyTop = top + 26;
        int bodyHeight = panelHeight - 55;
        navigation(graphics, bodyTop, bodyHeight);
        int toolbarHeight = toolbar(graphics, bodyTop);
        int listTop = bodyTop + toolbarHeight;
        int height = bodyHeight - toolbarHeight;
        String filter = search.getRawText().strip().toLowerCase(Locale.ROOT);
        if (page == Page.PRESETS) presets.draw(ui, graphics, contentLeft, listTop, contentWidth, height, filter);
        else if (page == Page.MINING) mining.draw(ui, graphics, contentLeft, listTop, contentWidth, height);
        else list.draw(ui, graphics, view.rows(), page, equipmentTab(page) ? currentGear(view) : Items.AIR,
                filter, contentLeft, listTop, contentWidth, height);
        footer(graphics);
    }

    private void drawModal(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if (!modal()) return;
        ui.begin(mouseX, mouseY, partial);
        GuiSprite.COMMON_DIMMER.overlay(graphics, left + 2, top + 2, panelWidth - 4, panelHeight - 4);
        if (magnet != null) magnet.draw(ui, graphics, width / 2, this.height / 2, () -> magnet = null);
        else if (groups != null) groups.draw(ui, graphics, width / 2, this.height / 2,
                Math.min(308, panelWidth - 12), Math.min(228, panelHeight - 12));
        else if (shortcut != null) shortcut.draw(ui, graphics, width / 2, this.height / 2, Math.min(298, panelWidth - 12),
                () -> shortcut.submit(this), () -> shortcut = null);
        else if (asking != null) input(graphics);
        else if (menu != null) overflow(graphics);
        else message(graphics);
    }

    void closeGroups() {
        if (groups != null) groups.detach();
        groups = null;
        focusField(null);
        ui.begin(-1, -1, 0);
    }

    void choices(GuiGraphics graphics, int line, Component accept, Runnable confirm, Runnable cancel) {
        int middle = width / 2;
        ui.button(graphics, "confirm", middle - 72, line, 68, accept, false, confirm, null);
        ui.button(graphics, "cancel", middle + 4, line, 68, tr("b.cancel"), false, cancel, null);
    }

    private void input(GuiGraphics graphics) {
        int dialogWidth = Math.min(presets.creating() ? 282 : 216, panelWidth - 12);
        int start = (width - dialogWidth) / 2;
        int dialogHeight = presets.creating() ? presets.dialogHeight() : 72;
        int line = (height - dialogHeight) / 2;
        if (presets.creating()) {
            presets.dialog(ui, graphics, entry, start, line, dialogWidth);
        } else {
            ui.frame(graphics, start, line, dialogWidth, dialogHeight);
            var title = tr("ask." + asking.input().name().toLowerCase(Locale.ROOT));
            ui.text(graphics, title, start + 10, line + 8, dialogWidth - 20, ui.dark);
            ui.rule(graphics, start + 8, line + 19, dialogWidth - 16);
            int fieldWidth = Math.min(126, dialogWidth - 20);
            ui.field(entry, start + (dialogWidth - fieldWidth) / 2, line + 27, fieldWidth);
        }
        choices(graphics, line + dialogHeight - 24, tr(presets.creating() ? "ui.save" : "b.confirm"),
                entry.getRawText().isBlank() || !presets.valid() ? null : this::submit, this::closeEntry);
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
            var tip = button.label().equals("malice_on") ? tr("malice_effect")
                    : ui.overflowTip(label(button), menuWidth - 22);
            ui.area("m:" + button.label() + (button.position() == 0 ? "" : button.position()), start, at,
                    menuWidth, itemHeight, () -> press(button), tip);
        }
    }

    @Override public boolean isPauseScreen() { return false; }

    @Override
    public void onClose() {
        if (mining != null) mining.cancel();
        PacketDistributor.sendToServer(new PhasePackets.Request(view.session(), PhasePackets.CLOSE, false, "", 0));
        super.onClose();
    }

    @Override
    public void removed() {
        releasePhaseUi();
        super.removed();
    }
}
