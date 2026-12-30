package com.moakiee.ae2lt.client.gui;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import java.util.function.Supplier;
import java.util.function.IntSupplier;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.core.network.serverbound.SwitchGuisPacket;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.frequency.ClientFrequencyCache;
import com.moakiee.ae2lt.client.frequency.ClientFrequencyCache.CachedFrequency;
import com.moakiee.ae2lt.client.frequency.ManagementViewCache;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;
import com.moakiee.ae2lt.grid.FrequencyAccessLevel;
import com.moakiee.ae2lt.grid.FrequencyPins;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequency;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.FrequencyPage;
import com.moakiee.ae2lt.network.ChangeMemberPacket;
import com.moakiee.ae2lt.network.CreateFrequencyPacket;
import com.moakiee.ae2lt.network.DeleteFrequencyPacket;
import com.moakiee.ae2lt.network.EditFrequencyPacket;
import com.moakiee.ae2lt.network.SelectFrequencyPacket;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/**
 * Compact frequency subpages sharing AE2 navigation with device and power management.
 * Server-pushed state updates retained page elements and virtual-list data.
 * Only a changed form identity or permission changes its input structure.
 */
public class FrequencyScreen extends AbstractContainerScreen<FrequencyMenu> {

    private static final ResourceLocation TEXTURE_HOME = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/wireless_overloaded_home.png");
    private static final LdlibStyleSprite ATLAS_HOME = new LdlibStyleSprite(TEXTURE_HOME, 256, 256);
    private static final ResourceLocation TEXTURE_SELECTION = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/wireless_overloaded_selection.png");
    private static final LdlibStyleSprite ATLAS_SELECTION = new LdlibStyleSprite(TEXTURE_SELECTION, 256, 256);
    private static final ResourceLocation TEXTURE_PIN = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/buttons/frequency_pin.png");
    private static final LdlibStyleSprite ATLAS_PIN = new LdlibStyleSprite(TEXTURE_PIN, 32, 16);
    private static final ResourceLocation TEXTURE_LIST = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/wireless_overloaded_list.png");
    private static final LdlibStyleSprite ATLAS_LIST = new LdlibStyleSprite(TEXTURE_LIST, 256, 256);
    private static final ResourceLocation TEXTURE_FORM = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/wireless_overloaded_form.png");
    private static final LdlibStyleSprite ATLAS_FORM = new LdlibStyleSprite(TEXTURE_FORM, 256, 256);

    private static final int GUI_WIDTH = FrequencyNavigation.WIDTH;
    private static final int GUI_HEIGHT = FrequencyNavigation.HEIGHT;
    private static final int[] HOME_TEXTURE_COLUMNS = {0, 10, 185, 195};
    private static final int[] HOME_TEXTURE_ROWS = {0, 18, 155, 157};
    private static final int[] HOME_BACKGROUND_COLUMNS = {0, 10, GUI_WIDTH - 10, GUI_WIDTH};
    private static final int[] HOME_BACKGROUND_ROWS = {0, 18, GUI_HEIGHT - 2, GUI_HEIGHT};
    private static final int ITEMS_PER_PAGE_LIST = 5;
    private static final int LIST_ROW_HEIGHT = 24;
    private static final int LIST_ROW_BUTTON_HEIGHT = 24;
    private static final int LIST_ROW_FIRST_Y = 50;
    private static final int LIST_ROW_X = 8;
    private static final int LIST_ROW_WIDTH = GUI_WIDTH - 34;
    private static final int SCROLLBAR_X = 224;
    private static final int SCROLLBAR_Y = LIST_ROW_FIRST_Y;
    private static final int SCROLLBAR_WIDTH = 7;

    private static final int COL_GREEN = 0xFF1C6B34;
    private static final int COL_RED = 0xFF8F2B23;

    /**
     * AETextField's native {@code guis/text_field.png} frame is a fixed 12
     * px tall 3-slice. Creating the field at this exact height keeps the
     * AE2 frame flush with the recessed shelf we draw behind it.
     */
    private static final int INPUT_HEIGHT = 12;

    private static final int INPUT_MAX_WIDTH = GUI_WIDTH - 24;
    private static final int FOOTER_Y = GUI_HEIGHT - 24;
    private static final int FOOTER_BUTTON_WIDTH = (GUI_WIDTH - 24) / 3;

    private ScreenStyle ae2Style = AE2GuiPalette.common();
    private Button channelAutoButton, energyAutoButton;

    private FrequencyPage currentTab = FrequencyPage.TAB_HOME;
    /**
     * Top row index currently scrolled to within the Selection / Member tab lists.
     */
    private int selectionScroll = 0;
    private List<CachedFrequency> selectionRows = List.of();
    private FrequencyPins lastPins = FrequencyPins.EMPTY;
    private int memberScroll = 0;
    private int connectionScroll = 0;

    private final List<Runnable> commonUpdates = new ArrayList<>();
    private List<Runnable> visualUpdates = commonUpdates;
    private List<Runnable> dataUpdates = List.of();
    private final java.util.Map<FrequencyPage, PageView> pages = new java.util.EnumMap<>(FrequencyPage.class);
    private PageView visiblePage;
    private FrequencyPage visibleTab;
    private FrequencyAccessLevel formAccess;
    private boolean formHasFrequency;

    private static final class PageView {
        final UIElement root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        final List<Runnable> visuals = new ArrayList<>();
        final List<Runnable> data = new ArrayList<>();
        Runnable scrollSync = () -> {};
        FieldFocus focus;
    }

    private record FieldFocus(String id, int cursor, int start, int end) {}
    private final java.util.Map<FrequencyPage, UIElement> navigationButtons = new java.util.EnumMap<>(FrequencyPage.class);

    private FrequencyTextField nameField;
    private FrequencyTextField selectionSearchField;
    private FrequencyPage formPage;
    private int formFrequency;
    private FrequencyTextField passwordField;
    private FrequencySecurityLevel editSecurity = FrequencySecurityLevel.PRIVATE;
    private int editColor = 0x1E90FF;

    private int lastCacheRevision = -1;
    private int lastFreqId = Integer.MIN_VALUE;

    // popup state for Members tab
    private UUID popupMemberUUID;
    private int popupFrequency;
    private String popupMemberName = "";
    private FrequencyAccessLevel popupMemberAccess = FrequencyAccessLevel.USER;
    private boolean popupIsStranger = false;

    private Component inlineError = null;
    private long inlineErrorExpiresAt = 0L;
    private static final long INLINE_ERROR_DURATION_MS = 4000L;

    public void showInlineError(Component message) {
        this.inlineError = message;
        this.inlineErrorExpiresAt = System.currentTimeMillis() + INLINE_ERROR_DURATION_MS;
    }

    private boolean deleteConfirmOpen = false;

    private static final int[] PRESET_COLORS = {
            0x6B17E8, 0x4400EC, 0x0033FF, 0x00ABFF, 0x00FFD9, 0x00FF00, 0x77FF00,
            0xFFFF00, 0xFF8800, 0xFF0000, 0xFF006A, 0xEC00EC, 0x7F7F7F, 0xFFFFFF
    };

    private FrequencyMenu freqMenu() { return getMenu(); }

    private int token() { return getMenu().containerId; }

    public FrequencyScreen(FrequencyMenu menu, Inventory playerInv, Component title) {
        super(menu, playerInv, title);
        this.imageWidth = GUI_WIDTH;
        this.imageHeight = GUI_HEIGHT;
        this.currentTab = menu.initialPage();
    }

    @Override
    protected void init() {
        FieldFocus focus = captureFocus();
        releaseInputs();
        super.init();
        ae2Style = AE2GuiPalette.common();
        pages.clear();
        visiblePage = null;
        visibleTab = null;
        commonUpdates.clear();
        visualUpdates = commonUpdates;
        navigationButtons.clear();
        channelAutoButton = energyAutoButton = null;
        uiRoot = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        uiRoot.layout(layout -> layout.width(GUI_WIDTH).height(GUI_HEIGHT));
        inputRoot = uiRoot;
        buildBackground();
        text(() -> Component.translatable(currentTab.getTranslationKey()), 8, 6, GUI_WIDTH - 16);
        buildTopTabs();
        modalRoot = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        modalRoot.style(style -> style.zIndex(100));
        uiRoot.addChild(LdlibScreens.at(modalRoot, 0, 0, GUI_WIDTH, GUI_HEIGHT));
        modalState = null;
        buildErrorNotice();
        lastCacheRevision = ClientFrequencyCache.revision();
        lastFreqId = freqMenu().getCurrentFrequencyId();
        refreshPage();
        inputUi = LdlibScreens.embed(this, uiRoot, this::addRenderableWidget);
        visiblePage.scrollSync.run();
        if (passwordPromptFreqId > 0) focusField(passwordPromptField);
        else restoreFocus(focus);
    }

    @Override
    public void containerTick() {
        super.containerTick();
        if (channelAutoButton != null) updateAutoButtons();
        navigationButtons.forEach((page, button) -> {
            button.setActive(page == FrequencyPage.TAB_SETTING ? currentFrequency() != null
                    : !page.isManagement() || managementAvailable());
        });
        int revision = ClientFrequencyCache.revision(), frequency = freqMenu().getCurrentFrequencyId();
        boolean pinsChanged = freqMenu().pins != lastPins;
        lastPins = freqMenu().pins;
        if (revision != lastCacheRevision || frequency != lastFreqId
                || (pinsChanged && currentTab == FrequencyPage.TAB_SELECTION)) {
            lastCacheRevision = revision;
            lastFreqId = frequency;
            refreshPage();
        }
    }

    private UIElement uiRoot, inputRoot, modalRoot;
    private UIElement homeBackground, pageBackground;
    private ModularUI inputUi;

    private void releaseInputs() {
        if (inputUi != null) {
            inputUi.onRemoved();
            inputUi = null;
        }
    }

    private FieldFocus captureFocus() {
        if (inputUi != null && inputUi.getFocusedElement() instanceof FrequencyTextField field) {
            return new FieldFocus(field.getId(), field.getCursorPos(), field.getSelectionStart(), field.getSelectionEnd());
        }
        return null;
    }

    private void focusField(FrequencyTextField field) {
        if (inputUi == null || field == null) return;
        setFocused(inputUi.getWidget());
        field.focus();
    }

    private void restoreFocus(FieldFocus focus) {
        if (focus == null || inputUi == null) return;
        UIElement root = passwordPromptFreqId > 0 ? modalRoot : visiblePage.root;
        root.selfAndAllChildren().filter(element -> element instanceof FrequencyTextField && focus.id().equals(element.getId()))
                .findFirst().ifPresent(element -> {
                    var field = (FrequencyTextField) element;
                    focusField(field);
                    int length = field.getRawText().length();
                    field.setCursor(Math.min(length, focus.cursor()));
                    field.setSelection(Math.min(length, focus.start()), Math.min(length, focus.end()));
                });
    }

    private Button addButton(int x, int y, int width, int height, Component label,
            java.util.function.Consumer<Button> action) {
        return addButton(x, y, width, height, () -> label, action);
    }

    private Button addButton(int x, int y, int width, int height,
            java.util.function.Supplier<Component> label, java.util.function.Consumer<Button> action) {
        var button = new Button();
        LdlibForm.styleButton(button, label, () -> action.accept(button));
        inputRoot.addChild(LdlibScreens.at(button, x - leftPos, y - topPos, width, height));
        return button;
    }

    @Override
    public void removed() {
        releaseInputs();
        super.removed();
    }

    private FrequencyTextField makeField(String id, int x, int y, int width, int maxLength, boolean writable) {
        var field = new FrequencyTextField(maxLength, writable);
        field.setId(id);
        LdlibForm.styleField(field, INPUT_HEIGHT, () -> writable);
        field.textFieldStyle(style -> style.textColor(ae2Style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB()));
        inputRoot.addChild(LdlibScreens.at(field, x - leftPos, y - topPos, width, INPUT_HEIGHT));
        return field;
    }

    private static final String PASSWORD_SENTINEL = "\u2022\u2022\u2022\u2022\u2022\u2022\u2022\u2022";

    private boolean settingsPasswordPristine = false;

    private int passwordPromptFreqId = 0;
    private String passwordPromptFreqName = "";
    private boolean passwordPromptLocksScreen = false;
    private FrequencyTextField passwordPromptField;
    private int passwordDraftFrequency;
    private String passwordDraft = "";
    private final List<Runnable> modalUpdates = new ArrayList<>();
    private ModalState modalState;

    private record ModalState(UUID member, int password, boolean delete) {
        boolean open() { return member != null || password > 0 || delete; }
    }

    private String selectionSearchQuery = "";

    /** Only the frequency protocol's limits, read-only selection and pristine password differ from LDLib. */
    private final class FrequencyTextField extends TextField {
        private final int maxLength;
        private final boolean writable;
        private boolean clearOnRightClick;

        private FrequencyTextField(int maxLength, boolean writable) {
            this.maxLength = maxLength;
            this.writable = writable;
        }

        @Override
        public boolean isEditable() {
            return writable && super.isEditable();
        }

        @Override
        protected void onValidateCommand(UIEvent event) {
            if (!writable && ("select-all".equals(event.command) || "copy".equals(event.command))) {
                event.stopPropagation();
            } else super.onValidateCommand(event);
        }

        @Override
        protected void onExecuteCommand(UIEvent event) {
            // LDLib gates select-all on isEditable; a read-only name must still be selectable.
            if (!writable && "select-all".equals(event.command)) {
                setCursor(getRawText().length());
                setSelection(0, getRawText().length());
                event.stopPropagation();
            } else super.onExecuteCommand(event);
        }

        @Override
        protected void onMouseDown(UIEvent event) {
            if (clearOnRightClick && event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && isEditable()) {
                setText("");
                event.stopPropagation();
            } else super.onMouseDown(event);
        }

        private void beginPasswordEdit() {
            if (this == passwordField && settingsPasswordPristine) {
                settingsPasswordPristine = false;
                setText("");
            }
        }

        @Override
        protected void onKeyDown(UIEvent event) {
            if (isEditable() && (event.keyCode == GLFW.GLFW_KEY_BACKSPACE || event.keyCode == GLFW.GLFW_KEY_DELETE)) {
                beginPasswordEdit();
            }
            super.onKeyDown(event);
        }

        @Override
        public void insertText(String text) {
            if (!isEditable()) return;
            beginPasswordEdit();
            String filtered = net.minecraft.util.StringUtil.filterText(text);
            int available = Math.max(0, maxLength - getRawText().length()
                    + Math.abs(getSelectionEnd() - getSelectionStart()));
            int end = Math.min(available, filtered.length());
            if (end > 0 && end < filtered.length() && Character.isHighSurrogate(filtered.charAt(end - 1))) end--;
            super.insertText(filtered.substring(0, end));
        }
    }

    private void refreshPage() {
        FieldFocus focus = captureFocus();
        boolean wasModal = modalState != null && modalState.open();
        if (popupMemberUUID != null && popupFrequency != freqMenu().getCurrentFrequencyId()) closePopup();
        if (popupMemberUUID != null && !popupIsStranger) {
            var target = ClientFrequencyCache.getMembers(freqMenu().getCurrentFrequencyId()).stream()
                    .filter(member -> member.uuid().equals(popupMemberUUID)).findFirst();
            if (target.isEmpty()) closePopup();
            else {
                popupMemberName = target.get().name();
                popupMemberAccess = target.get().access();
            }
        }
        if (passwordPromptFreqId > 0) {
            var frequency = ClientFrequencyCache.getFrequency(passwordPromptFreqId);
            if (frequency == null || !needsPasswordUnlock(frequency)) {
                passwordPromptFreqId = 0;
                passwordPromptLocksScreen = false;
            } else passwordPromptFreqName = frequency.name();
        }
        if (passwordPromptFreqId == 0) checkAutoPasswordPrompt();
        if (formPage == null) {
            for (var tab : List.of(FrequencyPage.TAB_CREATE, FrequencyPage.TAB_SETTING)) {
                var old = pages.remove(tab);
                if (old != null) old.root.removeSelf();
            }
        }
        if (currentTab == FrequencyPage.TAB_SETTING && pages.containsKey(currentTab)
                && (formFrequency != freqMenu().getCurrentFrequencyId() || formAccess != selfAccess()
                        || formHasFrequency != (currentFrequency() != null))) {
            pages.remove(currentTab).root.removeSelf();
        }
        var page = pages.get(currentTab);
        if (page == null) {
            page = new PageView();
            uiRoot.addChild(LdlibScreens.at(page.root, 0, 0, GUI_WIDTH, GUI_HEIGHT));
            inputRoot = page.root;
            visualUpdates = page.visuals;
            dataUpdates = page.data;
            pages.put(currentTab, page);
            switch (currentTab) {
                case TAB_HOME -> initHomeTab(leftPos, topPos);
                case TAB_SELECTION -> initSelectionTab(leftPos, topPos);
                case TAB_MEMBER -> initMembersTab(leftPos, topPos);
                case TAB_CREATE, TAB_SETTING -> initFrequencyForm(leftPos, topPos, currentTab == FrequencyPage.TAB_CREATE);
                case TAB_CONNECTION -> initLocalConnections(leftPos, topPos);
                case TAB_DEVICES, TAB_ENERGY -> {}
            }
            inputRoot = uiRoot;
            visualUpdates = commonUpdates;
            dataUpdates = List.of();
        }
        boolean changed = visiblePage != page;
        if (changed && visiblePage != null && focus != null) visiblePage.focus = focus;
        if (changed && visibleTab == currentTab && !wasModal) page.focus = focus;
        if (changed && inputUi != null) inputUi.clearFocus();
        visiblePage = page;
        visibleTab = currentTab;
        if (changed && currentTab == FrequencyPage.TAB_SELECTION) selectionSearchField.setText(selectionSearchQuery, false);
        page.data.forEach(Runnable::run);
        refreshModal();
        pages.forEach((tab, view) -> view.root.setVisible(tab == currentTab && !hasModal()));
        navigationButtons.forEach((tab, button) -> {
            if (tab == currentTab.navigationPage()) button.addClass("frequency-navigation-selected");
            else button.removeClass("frequency-navigation-selected");
        });
        updateBackground();
        page.scrollSync.run();
        if (!hasModal()) restoreFocus(changed || wasModal ? page.focus : focus);
    }

    private void buildDeleteConfirmWidgets(int x0, int y0) {
        addButton(
                x0 + GUI_WIDTH / 2 - 84, y0 + 108, 80, 18,
                Component.translatable("ae2lt.gui.button.cancel"),
                btn -> { deleteConfirmOpen = false; scheduleRefresh(); });

        addButton(
                x0 + GUI_WIDTH / 2 + 4, y0 + 108, 80, 18,
                Component.translatable("ae2lt.gui.button.confirm"),
                btn -> {
                    int freqId = freqMenu().getCurrentFrequencyId();
                    if (freqId > 0) {
                        PacketDistributor.sendToServer(new DeleteFrequencyPacket(token(), freqId));
                    }
                    deleteConfirmOpen = false;
                    switchTab(FrequencyPage.TAB_SELECTION);
                });
    }

    private boolean needsPasswordUnlock(ClientFrequencyCache.CachedFrequency freq) {
        if (freq.security() != FrequencySecurityLevel.ENCRYPTED) return false;
        var mc = Minecraft.getInstance();
        if (mc.player == null) return false;
        UUID me = mc.player.getUUID();
        for (var m : ClientFrequencyCache.getMembers(freq.id())) {
            if (m.uuid().equals(me)) return false;
        }
        return true;
    }

    private void checkAutoPasswordPrompt() {
        int currentId = freqMenu().getCurrentFrequencyId();
        if (currentId <= 0) return;
        var freq = ClientFrequencyCache.getFrequency(currentId);
        if (freq == null) return;
        if (needsPasswordUnlock(freq)) {
            passwordPromptFreqId = currentId;
            passwordPromptFreqName = freq.name();
            passwordPromptLocksScreen = true;
        }
    }

    private void buildPasswordPromptWidgets(int x0, int y0) {
        passwordPromptField = makeField("password-prompt", x0 + 24, y0 + 80, GUI_WIDTH - 48,
                WirelessFrequency.MAX_PASSWORD_LENGTH, true);
        passwordPromptField.textFieldStyle(style -> style.placeholder(Component.translatable("ae2lt.gui.frequency.password")));
        if (passwordDraftFrequency != passwordPromptFreqId) {
            passwordDraftFrequency = passwordPromptFreqId;
            passwordDraft = "";
        }
        passwordPromptField.setText(passwordDraft, false);
        passwordPromptField.setTextResponder(value -> passwordDraft = value);

        addButton(
                x0 + GUI_WIDTH / 2 - 84, y0 + 108, 80, 18,
                Component.translatable("ae2lt.gui.button.cancel"),
                btn -> cancelPasswordPrompt());

        addButton(
                x0 + GUI_WIDTH / 2 + 4, y0 + 108, 80, 18,
                Component.translatable("ae2lt.gui.button.submit"),
                btn -> submitPasswordPrompt());
    }

    private void submitPasswordPrompt() {
        String pw = passwordPromptField == null ? "" : passwordPromptField.getValue();
        int freqId = passwordPromptFreqId;
        if (freqId <= 0) return;
        PacketDistributor.sendToServer(new SelectFrequencyPacket(
                token(), freqMenu().getBlockPos(), freqId, pw));
    }

    private void cancelPasswordPrompt() {
        boolean closeAll = passwordPromptLocksScreen;
        passwordPromptFreqId = 0;
        passwordPromptLocksScreen = false;
        passwordDraft = "";
        passwordDraftFrequency = 0;
        if (closeAll) {
            Minecraft.getInstance().execute(this::onClose);
        } else {
            scheduleRefresh();
        }
    }

    private void buildTopTabs() {
        boolean showManagement = freqMenu().supportsManagement();
        var selected = currentTab.isManagement() && !showManagement ? FrequencyPage.TAB_HOME : currentTab;
        int left = 8;
        for (var page : FrequencyPage.NAVIGATION) {
            if (page.isManagement() && !showManagement) continue;
            var button = navigationTab(() -> { closePopup(); switchTab(page); }, Component.translatable(page.navigationTranslationKey()))
                    .setId(page.widgetId());
            String name = FrequencyNavigation.tabTexture(page);
            var customIcon = name == null ? null
                    : com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton.glyph(name);
            var itemIcon = page == FrequencyPage.TAB_ENERGY
                    ? new com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture(new net.minecraft.world.item.ItemStack(appeng.core.definitions.AEBlocks.ENERGY_CELL.block())) : null;
            var tabNormal = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND);
            var tabFocus = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND_FOCUS);
            var cogIcon = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(Icon.COG);
            if (page == selected.navigationPage()) button.addClass("frequency-navigation-selected");
            button.style(style -> style.background((g, mx, my, x, y, w, h, ticks) -> {
                var background = button.hasClass("frequency-navigation-selected") || button.isActive() && (button.isHover() || button.isFocused())
                        ? tabFocus : tabNormal;
                background.draw(g, mx, my, (int) x, (int) y, 20, 20, ticks);
                if (customIcon != null) customIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
                else if (page == FrequencyPage.TAB_SETTING) cogIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
                else if (itemIcon != null) itemIcon.draw(g, mx, my, (int) x + 2, (int) y + 2, 16, 16, ticks);
            }));
            button.setActive(page == FrequencyPage.TAB_SETTING
                    ? ClientFrequencyCache.getFrequency(freqMenu().getCurrentFrequencyId()) != null
                    : !page.isManagement() || managementAvailable());
            navigationButtons.put(page, button);
            inputRoot.addChild(LdlibScreens.at(button, left, FrequencyNavigation.TAB_TOP, 20, 20));
            left += 24;
        }
        if (freqMenu().hasParentMenu()) {
            var back = navigationTab(() -> PacketDistributor.sendToServer(SwitchGuisPacket.returnToParentMenu()),
                    Component.translatable(freqMenu().isCardMode() ? "ae2lt.gui.button.return_to_terminal" : "ae2lt.gui.button.back"))
                    .setId("return_to_parent");
            var tabNormal = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND);
            var tabFocus = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(Icon.TAB_BUTTON_BACKGROUND_FOCUS);
            var backIcon = com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons.texture(Icon.BACK);
            back.style(style -> style.background((g, mx, my, x, y, w, h, ticks) -> {
                (back.isHover() || back.isFocused() ? tabFocus : tabNormal)
                        .draw(g, mx, my, (int) x, (int) y, 20, 20, ticks);
                backIcon.draw(g, mx, my, (int) x + 2, (int) y + 1, 16, 16, ticks);
            }));
            inputRoot.addChild(LdlibScreens.at(back, -18, FrequencyNavigation.TAB_TOP, 20, 20));
        }
    }

    private UIElement navigationTab(Runnable action, Component tooltip) {
        var button = new UIElement();
        button.setFocusable(true);
        java.util.function.Consumer<UIEvent> activate = event -> {
            event.stopPropagation();
            UISoundUtils.playButtonClickSound();
            action.run();
        };
        button.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == GLFW.GLFW_MOUSE_BUTTON_LEFT || event.button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) activate.accept(event);
        });
        button.addEventListener(UIEvents.KEY_DOWN, event -> {
            if (button.isActive() && (event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER
                    || event.keyCode == GLFW.GLFW_KEY_SPACE)) activate.accept(event);
        });
        LdlibScreens.tooltip(button, () -> List.of(tooltip));
        return button;
    }

    private boolean managementAvailable() {
        return freqMenu().getCurrentFrequencyId() > 0 && (!freqMenu().isCardMode() || freqMenu().isLinkActive());
    }

    private void switchTab(FrequencyPage tab) {
        if (tab.isManagement() && !(tab == FrequencyPage.TAB_CONNECTION && freqMenu().usesLocalConnectionList())) {
            if (freqMenu().supportsManagement())
                freqMenu().clientOpenManagement((tab == FrequencyPage.TAB_DEVICES
                        ? ManagementViewCache.latest(freqMenu().getBlockPos(), freqMenu().getCurrentFrequencyId())
                        : ManagementViewCache.get(freqMenu().getBlockPos(), freqMenu().getCurrentFrequencyId(), tab.managementMode())).query());
            return;
        }
        boolean withinFrequency = (currentTab.navigationPage() == FrequencyPage.TAB_SELECTION || currentTab == FrequencyPage.TAB_SETTING)
                && (tab.navigationPage() == FrequencyPage.TAB_SELECTION || tab == FrequencyPage.TAB_SETTING);
        if (tab != currentTab) {
            formPage = null;
            if (visiblePage != null) visiblePage.focus = captureFocus();
        }
        currentTab = tab;
        if (!withinFrequency) {
            selectionScroll = 0;
            selectionSearchQuery = "";
        }
        memberScroll = 0;
        connectionScroll = 0;
        deleteConfirmOpen = false;
        scheduleRefresh();
    }

    private void scheduleRefresh() {
        // Vanilla assigns child focus after mouseClicked returns; do not replace that child inside its event.
        Minecraft.getInstance().tell(this::refreshPage);
    }

    // Tab: Home

    private void initHomeTab(int x0, int y0) {
        buildHomeContent();
        boolean card = freqMenu().isCardMode();
        if (card) {
            channelAutoButton = addAutoButton(x0 + 91, y0 + 148, false);
            energyAutoButton = addAutoButton(x0 + 203, y0 + 148, true);
            updateAutoButtons();
        }
        if (freqMenu().usesLocalConnectionList()) {
            var links = addButton(x0 + (GUI_WIDTH - 104) / 2, y0 + FOOTER_Y, 104, 16,
                    Component.translatable("ae2lt.management.connections"), btn -> switchTab(FrequencyPage.TAB_CONNECTION));
            bindVisual(() -> links.setActive(freqMenu().getCurrentFrequencyId() > 0));
        }
    }

    private Button addAutoButton(int x, int y, boolean energy) {
        var button = new Button().noText();
        var atlas = new LdlibStyleSprite(ResourceLocation.parse("ae2:textures/guis/checkbox.png"), 64, 64);
        java.util.function.BooleanSupplier checked = () -> energy
                ? OverloadedFrequencyCardItem.isAutoConnectEnergyAvailable() && freqMenu().isAutoConnectEnergy()
                : freqMenu().isAutoConnect();
        var normal = LdlibScreens.either(checked, atlas.slice(0, 40, 22, 12), atlas.slice(0, 28, 22, 12));
        var hover = LdlibScreens.either(checked, atlas.slice(22, 40, 22, 12), atlas.slice(22, 28, 22, 12));
        var face = LdlibScreens.either(() -> button.isActive() && (button.isHover() || button.isFocused()), hover, normal);
        button.buttonStyle(style -> style.baseTexture(face).hoverTexture(face).pressedTexture(face));
        var disabled = block(button, 0, 0, 22, 12, 0x66000000);
        bindVisual(() -> disabled.setVisible(!button.isActive()));
        button.setOnClick(event -> {
            if (energy) freqMenu().clientToggleAutoConnectEnergy();
            else freqMenu().clientToggleAutoConnect();
        });
        LdlibScreens.tooltip(button, () -> {
            boolean available = !energy || OverloadedFrequencyCardItem.isAutoConnectEnergyAvailable();
            boolean enabled = available && (energy ? freqMenu().isAutoConnectEnergy() : freqMenu().isAutoConnect());
            var label = Component.translatable(!available ? "ae2lt.gui.button.auto_connect_energy_unavailable"
                    : "ae2lt.gui.button.auto_connect_" + (energy ? "energy_" : "") + (enabled ? "on" : "off"));
            return List.of(label.append("\n").append(Component.translatable(!available
                    ? "ae2lt.frequency_card.auto_energy_requires_appflux"
                    : energy ? "ae2lt.gui.home.auto_energy_hint" : "ae2lt.gui.home.auto_channel_hint")));
        });
        inputRoot.addChild(LdlibScreens.at(button, x - leftPos, y - topPos, 22, 12));
        return button;
    }

    private void updateAutoButtons() {
        energyAutoButton.setActive(OverloadedFrequencyCardItem.isAutoConnectEnergyAvailable());
    }

    /** Receivers and remote device submenus retain their read-only connection view. */
    private void initLocalConnections(int x0, int y0) {
        buildListSummary(() -> Component.translatable("ae2lt.gui.frequency.current").append(": ")
                        .append(currentFrequency() == null ? Component.translatable("ae2lt.gui.frequency.none") : Component.literal(currentFrequency().name())),
                () -> ClientFrequencyCache.getConnections(freqMenu().getCurrentFrequencyId()).size(), 31);
        var empty = centered(() -> Component.translatable("ae2lt.gui.connection.none"), LIST_ROW_X,
                LIST_ROW_FIRST_Y + 56, LIST_ROW_WIDTH);
        bindVisual(() -> empty.setVisible(ClientFrequencyCache.getConnections(freqMenu().getCurrentFrequencyId()).isEmpty()));
        addList(() -> ClientFrequencyCache.getConnections(freqMenu().getCurrentFrequencyId()), () -> connectionScroll,
                offset -> connectionScroll = offset, row -> {
            var element = new UIElement().setAllowHitTest(false);
            element.layout(layout -> layout.width(LIST_ROW_WIDTH).height(LIST_ROW_HEIGHT));
            element.style(style -> style.background(ATLAS_LIST.slice(0, 208, LIST_ROW_WIDTH, LIST_ROW_BUTTON_HEIGHT)));
            var state = Component.translatable("ae2lt.management.state." + (row.loaded() ? "loaded" : "unloaded"));
            int stateWidth = font.width(state);
            rowText(element, Component.translatable(row.deviceName()), 5, 3, LIST_ROW_WIDTH - 18 - stateWidth, textColor());
            rowText(element, state, LIST_ROW_WIDTH - 5 - stateWidth, 3, stateWidth, row.loaded() ? COL_GREEN : COL_RED);
            rowText(element, Component.literal(row.dimension() + " · " + row.pos().getX() + " " + row.pos().getY() + " " + row.pos().getZ()),
                    5, 13, LIST_ROW_WIDTH - 10, textColor());
            return element;
        });
        addButton(x0 + (GUI_WIDTH - 104) / 2, y0 + FOOTER_Y, 104, 16,
                Component.translatable("ae2lt.gui.button.back"), btn -> switchTab(FrequencyPage.TAB_HOME));
    }

    // Tab: Selection

    private void initSelectionTab(int x0, int y0) {
        int searchX = x0 + 8;
        var searchField = selectionSearchField = makeField("search", searchX, y0 + 22, GUI_WIDTH - 16, 32, true);
        searchField.clearOnRightClick = true;
        searchField.setText(selectionSearchQuery, false);
        searchField.setTextResponder(value -> {
            if (!value.equals(selectionSearchQuery)) {
                selectionSearchQuery = value;
                selectionScroll = 0;
                refreshListData();
            }
        });
        searchField.textFieldStyle(style -> style.placeholder(Component.translatable("ae2lt.gui.frequency.search")));

        buildSelectionSummary();
        addList(this::filteredFrequencies, () -> selectionScroll, offset -> selectionScroll = offset, this::selectionRow);
        var disconnect = addButton(x0 + 8, y0 + FOOTER_Y, 106, 16,
                Component.translatable("ae2lt.gui.button.disconnect"),
                btn -> PacketDistributor.sendToServer(new SelectFrequencyPacket(token(), freqMenu().getBlockPos(), -1, "")));
        bindVisual(() -> disconnect.setActive(freqMenu().getCurrentFrequencyId() > 0));
        addButton(x0 + GUI_WIDTH - 114, y0 + FOOTER_Y, 106, 16,
                Component.translatable("ae2lt.gui.tab.create"), btn -> switchTab(FrequencyPage.TAB_CREATE));
    }

    private List<CachedFrequency> filteredFrequencies() {
        var all = ClientFrequencyCache.getAllFrequenciesSorted(freqMenu().pins.ids());
        String q = selectionSearchQuery.trim().toLowerCase(java.util.Locale.ROOT);
        if (q.isEmpty()) return all;
        return all.stream()
                .filter(f -> f.name().toLowerCase(java.util.Locale.ROOT).contains(q))
                .toList();
    }

    private static int clampScroll(int v, int total, int visible) {
        return Math.max(0, Math.min(v, Math.max(0, total - visible)));
    }

    private UIElement selectionRow(ClientFrequencyCache.CachedFrequency f) {
        String label = switch (f.security()) {
            case ENCRYPTED -> f.name() + " ["
                    + Component.translatable("ae2lt.gui.security.encrypted").getString() + "]";
            case PRIVATE -> f.name() + " ["
                    + Component.translatable("ae2lt.gui.security.private").getString() + "]";
            default -> f.name();
        };
        Component display = Component.literal(label)
                .setStyle(Style.EMPTY.withColor(TextColor.fromRgb(f.color() & 0xFFFFFF)));
        return pinnableRow(display, () -> f.id() == freqMenu().getCurrentFrequencyId(), f, b -> {
            if (needsPasswordUnlock(f)) {
                passwordPromptFreqId = f.id();
                passwordPromptFreqName = f.name();
                passwordPromptLocksScreen = false;
                scheduleRefresh();
            } else {
                PacketDistributor.sendToServer(
                        new SelectFrequencyPacket(token(), freqMenu().getBlockPos(), f.id(), ""));
            }
        });
    }

    // Tab: Members

    private void initMembersTab(int x0, int y0) {
        var summary = buildListSummary(() -> Component.translatable("ae2lt.gui.member.your_access",
                        Component.translatable("ae2lt.gui.access." + selfAccess().name().toLowerCase())),
                () -> ClientFrequencyCache.getMembers(freqMenu().getCurrentFrequencyId()).size(), 31);
        bindVisual(() -> summary.setVisible(freqMenu().getCurrentFrequencyId() > 0));
        var empty = centered(() -> Component.translatable(freqMenu().getCurrentFrequencyId() <= 0
                ? "ae2lt.gui.error.no_frequency" : "ae2lt.gui.member.none"), LIST_ROW_X, LIST_ROW_FIRST_Y + 56, LIST_ROW_WIDTH);
        bindVisual(() -> empty.setVisible(freqMenu().getCurrentFrequencyId() <= 0
                || ClientFrequencyCache.getMembers(freqMenu().getCurrentFrequencyId()).isEmpty()));
        addList(this::collectMemberRows, () -> memberScroll, offset -> memberScroll = offset, this::memberRow);
    }

    private record MemberRow(boolean isMember, UUID uuid, String name, FrequencyAccessLevel access) {}

    private java.util.List<MemberRow> collectMemberRows() {
        int currentId = freqMenu().getCurrentFrequencyId();
        if (currentId <= 0) return java.util.List.of();
        var members = ClientFrequencyCache.getMembers(currentId);
        java.util.List<MemberRow> rows = new java.util.ArrayList<>();
        java.util.Set<UUID> memberIds = new java.util.HashSet<>();
        for (var m : members) {
            rows.add(new MemberRow(true, m.uuid(), m.name(), m.access()));
            memberIds.add(m.uuid());
        }
        var connection = Minecraft.getInstance().getConnection();
        if (connection != null) {
            java.util.List<StrangerRow> strangers = new java.util.ArrayList<>();
            for (var info : connection.getOnlinePlayers()) {
                UUID id = info.getProfile().getId();
                if (id != null && !memberIds.contains(id)) {
                    strangers.add(new StrangerRow(id, info.getProfile().getName()));
                }
            }
            strangers.sort(java.util.Comparator.comparing(s -> s.name.toLowerCase()));
            for (var s : strangers) {
                rows.add(new MemberRow(false, s.uuid(), s.name(), FrequencyAccessLevel.BLOCKED));
            }
        }
        return rows;
    }

    private UIElement memberRow(MemberRow entry) {
        if (entry.isMember()) {
            StringBuilder text = new StringBuilder(entry.name());
            if (isSelf(entry.uuid())) {
                text.append(' ').append(Component.translatable("ae2lt.gui.member.you").getString());
            }
            text.append(" [").append(accessLabel(entry.access())).append(']');
            Component display = Component.literal(text.toString()).withStyle(entry.access().getFormatting());
            var button = rowButton(display, b -> openMemberPopup(entry.uuid(), entry.name(), entry.access()));
            if (isSelf(entry.uuid())) button.setActive(false);
            return button;
        }
        String shortCode = Component.translatable("ae2lt.gui.member.stranger_short").getString();
        Component display = Component.literal(entry.name() + " [" + shortCode + "]").withStyle(ChatFormatting.DARK_GRAY);
        return rowButton(display, b -> openStrangerPopup(entry.uuid(), entry.name()));
    }

    private record StrangerRow(UUID uuid, String name) {}

    // Member edit popup

    private void openMemberPopup(UUID uuid, String name, FrequencyAccessLevel access) {
        popupMemberUUID = uuid;
        popupFrequency = freqMenu().getCurrentFrequencyId();
        popupMemberName = name;
        popupMemberAccess = access;
        popupIsStranger = false;
        scheduleRefresh();
    }

    private void openStrangerPopup(UUID uuid, String name) {
        popupMemberUUID = uuid;
        popupFrequency = freqMenu().getCurrentFrequencyId();
        popupMemberName = name;
        popupMemberAccess = FrequencyAccessLevel.USER;
        popupIsStranger = true;
        scheduleRefresh();
    }

    private void closePopup() {
        popupMemberUUID = null;
        popupIsStranger = false;
    }

    private void buildMemberPopupWidgets() {
        int x0 = leftPos;
        int y0 = topPos;

        int px = x0 + 24;
        int py = y0 + 52;
        int pw = GUI_WIDTH - 48;

        var btnUser = addButton(px, py, pw, 18,
                Component.translatable("ae2lt.gui.member.set_user"),
                btn -> sendMember(WirelessFrequency.MEMBERSHIP_SET_USER));
        bindVisual(() -> btnUser.setActive(canSetMemberLevel(FrequencyAccessLevel.USER)));

        var btnAdmin = addButton(px, py + 20, pw, 18,
                Component.translatable("ae2lt.gui.member.set_admin"),
                btn -> sendMember(WirelessFrequency.MEMBERSHIP_SET_ADMIN));
        bindVisual(() -> btnAdmin.setActive(canSetMemberLevel(FrequencyAccessLevel.ADMIN)));

        var btnRemove = addButton(px, py + 40, pw, 18,
                Component.translatable("ae2lt.gui.member.remove"),
                btn -> sendMember(WirelessFrequency.MEMBERSHIP_CANCEL));
        bindVisual(() -> btnRemove.setActive(!popupIsStranger && !ownerActingOnSelf() && selfAccess().canActOnLevel(popupMemberAccess)));

        var btnSetOwner = addButton(px, py + 60, pw, 18,
                Component.translatable("ae2lt.gui.member.set_owner"),
                btn -> sendMember(WirelessFrequency.MEMBERSHIP_TRANSFER_OWNERSHIP));
        bindVisual(() -> btnSetOwner.setActive((popupIsStranger || popupMemberAccess != FrequencyAccessLevel.OWNER)
                && selfAccess().canActOnLevel(FrequencyAccessLevel.OWNER)));

        addButton(x0 + (GUI_WIDTH - 96) / 2, py + 94, 96, 18,
                Component.translatable("ae2lt.gui.button.cancel"),
                btn -> { closePopup(); scheduleRefresh(); });
    }

    private void sendMember(byte type) {
        int currentId = freqMenu().getCurrentFrequencyId();
        if (currentId <= 0 || popupMemberUUID == null) return;
        PacketDistributor.sendToServer(new ChangeMemberPacket(token(), currentId, popupMemberUUID, type));
        closePopup();
        scheduleRefresh();
    }

    /** Creation and editing use one layout; server-side access checks remain authoritative. */
    private void initFrequencyForm(int x0, int y0, boolean creating) {
        var freq = ClientFrequencyCache.getFrequency(freqMenu().getCurrentFrequencyId());
        boolean resume = formPage == currentTab && (creating || freq != null && formFrequency == freq.id());
        String savedName = resume && nameField != null ? nameField.getValue() : creating || freq == null ? "" : freq.name();
        String savedPassword = resume && passwordField != null ? passwordField.getValue() : "";
        if (!resume) {
            editSecurity = creating || freq == null ? FrequencySecurityLevel.PRIVATE : freq.security();
            editColor = creating || freq == null ? 0x1E90FF : freq.color();
            settingsPasswordPristine = !creating && editSecurity == FrequencySecurityLevel.ENCRYPTED;
            if (settingsPasswordPristine) savedPassword = PASSWORD_SENTINEL;
        }
        formPage = currentTab; formFrequency = freqMenu().getCurrentFrequencyId();
        formAccess = selfAccess();
        formHasFrequency = freq != null;
        int footerBtnW = creating ? 106 : FOOTER_BUTTON_WIDTH;
        addButton(x0 + 8, y0 + FOOTER_Y, footerBtnW, 16,
                Component.translatable("ae2lt.gui.button.back"), btn -> switchTab(FrequencyPage.TAB_SELECTION));
        if (!creating && freq == null) {
            centered(() -> Component.translatable("ae2lt.gui.error.no_frequency"), 0, 60, GUI_WIDTH);
            return;
        }
        boolean canEdit = creating || hasManagerAccess();
        boolean canSecure = creating || hasOwnerAccess();

        nameField = makeField("name", x0 + 12, y0 + 34, INPUT_MAX_WIDTH, WirelessFrequency.MAX_NAME_LENGTH, canEdit);
        nameField.clearOnRightClick = true;
        nameField.textFieldStyle(style -> style.placeholder(Component.translatable("ae2lt.gui.frequency.name")));
        nameField.setText(savedName, false);
        passwordField = makeField("password", x0 + 12, y0 + 88, INPUT_MAX_WIDTH, WirelessFrequency.MAX_PASSWORD_LENGTH, canSecure);
        passwordField.textFieldStyle(style -> style.placeholder(Component.translatable("ae2lt.gui.frequency.password")));
        passwordField.setText(savedPassword, false);
        bindVisual(() -> passwordField.setVisible(editSecurity == FrequencySecurityLevel.ENCRYPTED));
        buildFormContent();
        var security = addButton(x0 + GUI_WIDTH - 104, y0 + 52, 92, 18, () -> getSecurityLabel(editSecurity), btn -> {
            editSecurity = FrequencySecurityLevel.VALUES[(editSecurity.ordinal() + 1) % FrequencySecurityLevel.VALUES.length];
            passwordField.setVisible(editSecurity == FrequencySecurityLevel.ENCRYPTED);
            passwordField.setText(""); settingsPasswordPristine = false;
        });
        security.setActive(canSecure);
        for (int i = 0; i < PRESET_COLORS.length; i++) {
            final int color = PRESET_COLORS[i];
            var swatch = swatchButton(
                    x0 + GUI_WIDTH - 122 + (i % 7) * 16,
                    y0 + 108 + (i / 7) * 16,
                    14, 14, color);
            swatch.setActive(canEdit);
        }
        var submit = addButton(x0 + GUI_WIDTH - 8 - footerBtnW, y0 + FOOTER_Y, footerBtnW, 16,
                Component.translatable(creating ? "ae2lt.gui.button.create" : "ae2lt.gui.button.apply"), btn -> {
            if (nameField.getValue().isBlank()) return;
            String password = settingsPasswordPristine ? "" : passwordField.getValue();
            if (creating) {
                PacketDistributor.sendToServer(new CreateFrequencyPacket(token(), nameField.getValue(), editColor, editSecurity, password));
                switchTab(FrequencyPage.TAB_SELECTION);
            } else PacketDistributor.sendToServer(new EditFrequencyPacket(token(), freq.id(), nameField.getValue(), editColor, editSecurity, password));
        });
        submit.setActive(canEdit && !savedName.isBlank());
        nameField.setTextResponder(value -> submit.setActive(canEdit && !value.isBlank()));
        if (!creating) {
            if (hasOwnerAccess()) addButton(x0 + 12 + FOOTER_BUTTON_WIDTH, y0 + FOOTER_Y, FOOTER_BUTTON_WIDTH, 16,
                    Component.translatable("ae2lt.gui.button.delete"),
                    btn -> { deleteConfirmOpen = true; scheduleRefresh(); });
            else addButton(x0 + 12 + FOOTER_BUTTON_WIDTH, y0 + FOOTER_Y, FOOTER_BUTTON_WIDTH, 16,
                    Component.translatable("ae2lt.gui.button.leave"), btn -> {
                var player = Minecraft.getInstance().player;
                if (player == null) return;
                PacketDistributor.sendToServer(new SelectFrequencyPacket(token(), freqMenu().getBlockPos(), -1, ""));
                PacketDistributor.sendToServer(new ChangeMemberPacket(token(), freq.id(), player.getUUID(), WirelessFrequency.MEMBERSHIP_CANCEL));
                switchTab(FrequencyPage.TAB_SELECTION);
            });
        }
    }

    // Native retained backgrounds and modal layers.

    private void buildBackground() {
        backgroundAtlas = null;
        homeBackground = new UIElement().setAllowHitTest(false);
        uiRoot.addChild(LdlibScreens.at(homeBackground, 0, 0, GUI_WIDTH, GUI_HEIGHT));
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                int x = HOME_BACKGROUND_COLUMNS[column], y = HOME_BACKGROUND_ROWS[row];
                var tile = new UIElement().setAllowHitTest(false);
                var texture = ATLAS_HOME.slice(HOME_TEXTURE_COLUMNS[column], HOME_TEXTURE_ROWS[row],
                        HOME_TEXTURE_COLUMNS[column + 1] - HOME_TEXTURE_COLUMNS[column],
                        row == 1 ? 1 : HOME_TEXTURE_ROWS[row + 1] - HOME_TEXTURE_ROWS[row]);
                tile.style(style -> style.background(texture));
                homeBackground.addChild(LdlibScreens.at(tile, x, y,
                        HOME_BACKGROUND_COLUMNS[column + 1] - x, HOME_BACKGROUND_ROWS[row + 1] - y));
            }
        }
        pageBackground = new UIElement().setAllowHitTest(false);
        uiRoot.addChild(LdlibScreens.at(pageBackground, 0, 0, GUI_WIDTH, GUI_HEIGHT));
    }

    private LdlibStyleSprite backgroundAtlas;

    private void updateBackground() {
        var atlas = switch (currentTab) {
            case TAB_SELECTION -> ATLAS_SELECTION;
            case TAB_MEMBER, TAB_CONNECTION -> ATLAS_LIST;
            case TAB_CREATE, TAB_SETTING -> ATLAS_FORM;
            default -> passwordPromptFreqId > 0 ? ATLAS_FORM : ATLAS_HOME;
        };
        homeBackground.setVisible(atlas == ATLAS_HOME);
        pageBackground.setVisible(atlas != ATLAS_HOME);
        if (atlas != backgroundAtlas) {
            backgroundAtlas = atlas;
            pageBackground.style(style -> style.background(atlas.slice(0, 0, GUI_WIDTH, GUI_HEIGHT)));
        }
    }

    private boolean hasModal() {
        return passwordPromptFreqId > 0 || deleteConfirmOpen || popupMemberUUID != null;
    }

    private void refreshModal() {
        var next = new ModalState(popupMemberUUID, passwordPromptFreqId, deleteConfirmOpen);
        if (next.equals(modalState)) return;
        if (next.open() && visiblePage != null && captureFocus() != null && (modalState == null || !modalState.open())) {
            visiblePage.focus = captureFocus();
        }
        if (inputUi != null) inputUi.clearFocus();
        if (modalState != null && modalState.password() > 0 && modalState.password() != next.password()) {
            passwordDraft = "";
            passwordDraftFrequency = 0;
        }
        modalState = next;
        modalRoot.clearAllChildren();
        modalUpdates.clear();
        modalRoot.setVisible(next.open());
        if (!next.open()) return;
        inputRoot = modalRoot;
        visualUpdates = modalUpdates;
        var shade = block(modalRoot, 2, 18, GUI_WIDTH - 4, GUI_HEIGHT - 21, 0x5810121A);
        shade.setAllowHitTest(true);
        shade.addEventListener(UIEvents.MOUSE_DOWN, UIEvent::stopPropagation);
        shade.addEventListener(UIEvents.MOUSE_WHEEL, UIEvent::stopPropagation);
        int panelY = popupMemberUUID != null ? 26 : 42;
        int panelHeight = popupMemberUUID != null ? 148 : 96;
        var panel = new UIElement();
        var panelTexture = new LdlibStyleSprite(ResourceLocation.parse("ae2:textures/guis/background.png"), 256, 256)
                .full().setBorder(4);
        panel.style(style -> style.background(panelTexture));
        panel.addEventListener(UIEvents.MOUSE_DOWN, UIEvent::stopPropagation);
        modalRoot.addChild(LdlibScreens.at(panel, 8, panelY, GUI_WIDTH - 16, panelHeight));
        well(panel, 8, 8, GUI_WIDTH - 32, 18);
        if (passwordPromptFreqId > 0) {
            centered(() -> Component.translatable("ae2lt.gui.password_prompt.title", passwordPromptFreqName), 20, 55, GUI_WIDTH - 40);
            buildPasswordPromptWidgets(leftPos, topPos);
        } else if (deleteConfirmOpen) {
            text(modalRoot, () -> Component.translatable("ae2lt.gui.delete_confirm.title"),
                    16, 55, GUI_WIDTH - 32, () -> COL_RED, Horizontal.CENTER);
            centered(() -> Component.translatable("ae2lt.gui.delete_confirm.hint"), 16, 80, GUI_WIDTH - 32);
            buildDeleteConfirmWidgets(leftPos, topPos);
        } else {
            Supplier<Component> caption = () -> Component.literal(popupMemberName + " [" + (popupIsStranger
                    ? Component.translatable("ae2lt.gui.member.stranger_short").getString() : accessLabel(popupMemberAccess)) + "]");
            var label = centered(caption, 26, 39, GUI_WIDTH - 52);
            var badge = new UIElement().setAllowHitTest(false);
            modalRoot.addChild(LdlibScreens.at(badge, 0, 40, 6, 6));
            block(badge, 0, 0, 6, 6, 0xFF202430);
            indicator(badge, 1, 1, 4, 4, () -> popupIsStranger || popupMemberAccess.getFormatting().getColor() == null
                    ? 0xFF555555 : 0xFF000000 | popupMemberAccess.getFormatting().getColor());
            bindVisual(() -> badge.layout(layout -> layout.left((GUI_WIDTH - 10 - font.width(label.getText())) / 2)));
            label.textStyle(style -> style.textAlignHorizontal(Horizontal.LEFT));
            bindVisual(() -> label.layout(layout -> layout.left((GUI_WIDTH - 10 - font.width(label.getText())) / 2 + 10)
                    .width(font.width(label.getText()))));
            buildMemberPopupWidgets();
        }
        inputRoot = uiRoot;
        visualUpdates = commonUpdates;
        if (passwordPromptFreqId > 0) focusField(passwordPromptField);
    }

    private boolean ownerActingOnSelf() {
        return !popupIsStranger && popupMemberAccess == FrequencyAccessLevel.OWNER && isSelf(popupMemberUUID);
    }

    private boolean canSetMemberLevel(FrequencyAccessLevel level) {
        var target = popupIsStranger ? FrequencyAccessLevel.BLOCKED : popupMemberAccess;
        return !ownerActingOnSelf() && target != level && selfAccess().canActOnLevel(FrequencyAccessLevel.higher(target, level));
    }

    private void buildErrorNotice() {
        var notice = block(uiRoot, 4, GUI_HEIGHT - 40, GUI_WIDTH - 8, 12, 0xD0202028);
        notice.style(style -> style.zIndex(200));
        var edge = block(notice, 0, 0, GUI_WIDTH - 8, 1, 0xFFD04848);
        IntSupplier width = () -> Math.min(GUI_WIDTH - 8, 8 + font.width(FittingText.fit(
                inlineError == null ? "" : inlineError.getString(), GUI_WIDTH - 16, font::width)));
        bindVisual(() -> {
            if (inlineError != null && System.currentTimeMillis() >= inlineErrorExpiresAt) inlineError = null;
            notice.setVisible(inlineError != null);
            int w = width.getAsInt();
            notice.layout(layout -> layout.left((GUI_WIDTH - w) / 2).width(w));
            edge.layout(layout -> layout.width(w));
        });
        text(notice, () -> inlineError == null ? Component.empty() : inlineError,
                4, 2, () -> width.getAsInt() - 8, () -> 0xFFFFB4B4, Horizontal.CENTER);
    }

    // All frequency artwork and labels belong to the embedded LDLib tree.
    @Override protected void renderBg(GuiGraphics graphics, float ticks, int mouseX, int mouseY) {}
    @Override protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

    private int textColor() {
        return ae2Style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
    }

    private ClientFrequencyCache.CachedFrequency currentFrequency() {
        return ClientFrequencyCache.getFrequency(freqMenu().getCurrentFrequencyId());
    }

    /** A retained label owns both its fitted content and its native hover tooltip. */
    private Label text(UIElement parent, Supplier<Component> value, int x, int y, int width,
            IntSupplier color, Horizontal align) {
        return text(parent, value, x, y, () -> width, color, align);
    }

    private Label text(UIElement parent, Supplier<Component> value, int x, int y, IntSupplier width,
            IntSupplier color, Horizontal align) {
        var label = LdlibScreens.label(Component.empty(), color.getAsInt());
        label.textStyle(style -> style.textAlignHorizontal(align));
        parent.addChild(LdlibScreens.at(label, x, y, width.getAsInt(), 9));
        Component[] previous = {null};
        Component[] full = {Component.empty()};
        boolean[] truncated = {false};
        int[] previousColor = {Integer.MIN_VALUE};
        int[] previousWidth = {-1};
        bindVisual(() -> {
            Component next = value.get();
            int available = Math.max(0, width.getAsInt());
            if (!next.equals(previous[0]) || available != previousWidth[0]) {
                previousWidth[0] = available;
                label.layout(layout -> layout.width(available));
                previous[0] = next.copy();
                full[0] = next;
                String fitted = FittingText.fit(next.getString(), available, font::width);
                truncated[0] = !next.getString().equals(fitted);
                label.setAllowHitTest(truncated[0]);
                label.setText(truncated[0] ? Component.literal(fitted).setStyle(next.getStyle()) : next);
            }
            int argb = color.getAsInt();
            if (argb != previousColor[0]) {
                previousColor[0] = argb;
                label.textStyle(style -> style.textColor(argb));
            }
        });
        LdlibScreens.tooltip(label, () -> truncated[0] ? List.of(full[0]) : List.of());
        return label;
    }

    private Label text(Supplier<Component> value, int x, int y, int width) {
        return text(inputRoot, value, x, y, width, this::textColor, Horizontal.LEFT);
    }

    private void bindVisual(Runnable update) {
        visualUpdates.add(update);
        update.run();
    }

    private UIElement block(UIElement parent, int x, int y, int width, int height, int color) {
        var element = new UIElement().setAllowHitTest(false);
        element.style(style -> style.background(new ColorRectTexture(color)));
        parent.addChild(LdlibScreens.at(element, x, y, width, height));
        return element;
    }

    private UIElement indicator(UIElement parent, int x, int y, int width, int height, IntSupplier color) {
        var texture = new ColorRectTexture(color.getAsInt());
        var element = new UIElement().setAllowHitTest(false).style(style -> style.background(texture));
        parent.addChild(LdlibScreens.at(element, x, y, width, height));
        bindVisual(() -> texture.setColor(color.getAsInt()));
        return element;
    }

    private void well(UIElement parent, int x, int y, int width, int height) {
        block(parent, x, y, width, height, 0xFFF2F2F2);
        block(parent, x + 1, y + 1, width - 2, height - 2, 0xFF9A9FB4);
        block(parent, x + 1, y + 1, width - 2, 2, 0xFF696D88);
    }

    private void homeRow(String key, Supplier<Component> value, int y, IntSupplier color,
            Supplier<Integer> badgeColor, boolean divider, int step) {
        Component caption = Component.translatable(key);
        IntSupplier width = () -> Math.max(30, GUI_WIDTH - 28 - font.width(caption)
                - (badgeColor != null && badgeColor.get() != null ? 10 : 0));
        text(() -> caption, 13, y, font.width(caption));
        var label = text(inputRoot, value, GUI_WIDTH - 13 - width.getAsInt(), y, width, color, Horizontal.RIGHT);
        bindVisual(() -> label.layout(layout -> layout.left(GUI_WIDTH - 13 - width.getAsInt())));
        if (badgeColor != null) {
            var badge = new UIElement().setAllowHitTest(false);
            inputRoot.addChild(LdlibScreens.at(badge, 0, y + 1, 6, 6));
            block(badge, 0, 0, 6, 6, 0xFF202430);
            indicator(badge, 1, 1, 4, 4, () -> badgeColor.get() == null ? 0 : badgeColor.get());
            bindVisual(() -> {
                badge.setVisible(badgeColor.get() != null);
                badge.layout(layout -> layout.left(GUI_WIDTH - 22 - font.width(label.getText())));
            });
        }
        if (divider) block(inputRoot, 12, y + (step == 16 ? 12 : 11), GUI_WIDTH - 24, 1, 0xFF878FA5);
    }

    private void buildHomeContent() {
        boolean card = freqMenu().isCardMode();
        if (card) {
            well(inputRoot, 6, 23, GUI_WIDTH - 12, 46);
            well(inputRoot, 6, 85, GUI_WIDTH - 12, 32);
            well(inputRoot, 6, 139, GUI_WIDTH - 12, 30);
            block(inputRoot, GUI_WIDTH / 2, 142, 1, 24, 0xFF878FA5);
        } else {
            well(inputRoot, 6, 23, GUI_WIDTH - 12, freqMenu().isController() ? 86 : 70);
            well(inputRoot, 6, 131, GUI_WIDTH - 12, 36);
        }
        int step = card ? 14 : 16, y = card ? 28 : 29;
        homeRow("ae2lt.gui.frequency.current", () -> currentFrequency() == null
                ? Component.translatable("ae2lt.gui.frequency.none") : Component.literal(currentFrequency().name()),
                y, this::textColor, () -> currentFrequency() == null ? null : 0xFF000000 | currentFrequency().color(), true, step);
        homeRow("ae2lt.gui.home.device_type", () -> Component.translatable(freqMenu().getDeviceName()),
                y + step, this::textColor, null, true, step);
        homeRow("ae2lt.gui.home.status", () -> Component.translatable(freqMenu().isLinkActive()
                ? "ae2lt.gui.home.connected" : "ae2lt.gui.home.disconnected"), y + 2 * step,
                () -> freqMenu().isLinkActive() ? COL_GREEN : COL_RED,
                () -> 0xFF000000 | (freqMenu().isLinkActive() ? COL_GREEN : COL_RED), !card, step);
        if (card) {
            buildFrequencyDetails(74, 85, 14);
            text(() -> Component.translatable("ae2lt.gui.home.auto_section"), 9, 126, imageWidth - 18);
            indicator(inputRoot, 13, 152, 4, 4, () -> freqMenu().isAutoConnect() ? 0xFF000000 | COL_GREEN : 0xFF5A6075);
            text(inputRoot, () -> Component.translatable("ae2lt.gui.home.auto_channel_" + (freqMenu().isAutoConnect() ? "on" : "off")),
                    20, 150, 68, () -> freqMenu().isAutoConnect() ? COL_GREEN : textColor(), Horizontal.LEFT);
            indicator(inputRoot, 125, 152, 4, 4, () -> freqMenu().isAutoConnectEnergy() ? 0xFF000000 | COL_GREEN : 0xFF5A6075);
            text(inputRoot, () -> Component.translatable("ae2lt.gui.home.auto_energy_"
                    + (!OverloadedFrequencyCardItem.isAutoConnectEnergyAvailable() ? "unavailable" : freqMenu().isAutoConnectEnergy() ? "on" : "off")),
                    132, 150, 68, () -> freqMenu().isAutoConnectEnergy() ? COL_GREEN : textColor(), Horizontal.LEFT);
        } else {
            homeRow("ae2lt.gui.home.grid_channels", () -> {
                int used = freqMenu().getUsedChannels(), max = freqMenu().getMaxChannels();
                return max < 0 ? Component.translatable("ae2lt.gui.home.grid_channels.infinite", used)
                        : Component.translatable("ae2lt.gui.home.grid_channels.value", used, max, Math.max(0, max - used));
            }, y + step * 3, this::textColor, null, freqMenu().isController(), step);
            if (freqMenu().isController()) homeRow("ae2lt.gui.home.cross_dimension", () -> Component.translatable(freqMenu().isAdvanced()
                    ? "ae2lt.gui.home.cross_dimension.yes" : "ae2lt.gui.home.cross_dimension.no"), y + step * 4,
                    () -> freqMenu().isAdvanced() ? COL_GREEN : textColor(), null, false, step);
            buildFrequencyDetails(118, 131, 16);
        }
    }

    private void buildFrequencyDetails(int headerY, int wellTop, int step) {
        text(() -> Component.translatable("ae2lt.gui.home.frequency_details"), 9, headerY, GUI_WIDTH - 18);
        int y = wellTop + (step == 16 ? 6 : 5);
        homeRow("ae2lt.gui.frequency.security", () -> currentFrequency() == null
                ? Component.translatable("ae2lt.gui.frequency.none") : getSecurityLabel(currentFrequency().security()),
                y, this::textColor, null, true, step);
        homeRow("ae2lt.gui.home.access", () -> currentFrequency() == null ? Component.translatable("ae2lt.gui.frequency.none")
                : !selfAccess().canUse() ? Component.translatable("ae2lt.gui.home.no_access") : Component.literal(accessLabel(selfAccess())),
                y + step, () -> currentFrequency() != null && !selfAccess().canUse() ? COL_RED : textColor(),
                () -> currentFrequency() != null && selfAccess().canUse() && selfAccess().getFormatting().getColor() != null
                        ? 0xFF000000 | selfAccess().getFormatting().getColor() : null, false, step);
    }

    private Label centered(Supplier<Component> value, int x, int y, int width) {
        return text(inputRoot, value, x, y, width, this::textColor, Horizontal.CENTER);
    }

    private UIElement buildListSummary(Supplier<Component> left, IntSupplier total, int y) {
        var summary = new UIElement().setAllowHitTest(false);
        inputRoot.addChild(LdlibScreens.at(summary, 0, y, GUI_WIDTH, 9));
        Supplier<Component> right = () -> Component.translatable("ae2lt.gui.frequency.total").append(": " + total.getAsInt());
        text(summary, left, 12, 0, () -> Math.max(20, LIST_ROW_X + LIST_ROW_WIDTH - 29 - font.width(right.get())),
                this::textColor, Horizontal.LEFT);
        text(summary, right, LIST_ROW_X + 5, 0, LIST_ROW_WIDTH - 10, this::textColor, Horizontal.RIGHT).setAllowHitTest(false);
        return summary;
    }

    private void buildSelectionSummary() {
        Supplier<Component> total = () -> Component.translatable("ae2lt.gui.frequency.total")
                .append(": " + ClientFrequencyCache.getAllFrequencies().size());
        var prefix = Component.translatable("ae2lt.gui.frequency.current").append(": ");
        int swatchX = 10 + font.width(prefix);
        text(() -> prefix, 10, 37, font.width(prefix));
        var badge = new UIElement().setAllowHitTest(false);
        inputRoot.addChild(LdlibScreens.at(badge, swatchX, 38, 6, 6));
        block(badge, 0, 0, 6, 6, 0xFF202430);
        indicator(badge, 1, 1, 4, 4, () -> currentFrequency() == null ? 0 : 0xFF000000 | currentFrequency().color());
        bindVisual(() -> badge.setVisible(currentFrequency() != null));
        var name = text(inputRoot, () -> currentFrequency() == null ? Component.translatable("ae2lt.gui.frequency.none")
                        .withStyle(ChatFormatting.DARK_GRAY) : Component.literal(currentFrequency().name()),
                swatchX + 9, 37, () -> Math.max(20, GUI_WIDTH - 10 - font.width(total.get()) - swatchX - 16), this::textColor, Horizontal.LEFT);
        bindVisual(() -> name.layout(layout -> layout.left(swatchX + (currentFrequency() == null ? 0 : 9))));
        text(inputRoot, total, 10, 37, GUI_WIDTH - 20, this::textColor, Horizontal.RIGHT).setAllowHitTest(false);
        var empty = centered(() -> Component.translatable("ae2lt.gui.frequency.none"), LIST_ROW_X, LIST_ROW_FIRST_Y + 56, LIST_ROW_WIDTH);
        bindVisual(() -> empty.setVisible(filteredFrequencies().isEmpty()));
    }

    private void buildFormContent() {
        text(() -> Component.translatable("ae2lt.gui.frequency.name").append(":"), 12, 22, INPUT_MAX_WIDTH);
        text(() -> Component.translatable("ae2lt.gui.frequency.security").append(":"), 12, 57, 108);
        text(() -> Component.translatable("ae2lt.gui.frequency.password").append(":"), 12, 75, INPUT_MAX_WIDTH);
        var passwordMode = new UIElement().setAllowHitTest(false);
        passwordMode.style(style -> style.background(new LdlibStyleSprite(ResourceLocation.parse("ae2:textures/guis/text_field.png"), 128, 128)
                .slice(0, 12, 128, 12).setBorder(1, 0, 1, 0)));
        inputRoot.addChild(LdlibScreens.at(passwordMode, 12, 88, INPUT_MAX_WIDTH, INPUT_HEIGHT));
        text(passwordMode, () -> getSecurityLabel(editSecurity), 2, 2, INPUT_MAX_WIDTH - 8, () -> 0xFFA0A4B8, Horizontal.LEFT);
        bindVisual(() -> passwordMode.setVisible(editSecurity != FrequencySecurityLevel.ENCRYPTED));
        text(() -> Component.translatable("ae2lt.gui.frequency.color").append(":"), 13, 111, 100);
        var preview = block(inputRoot, 12, 143, INPUT_MAX_WIDTH, 22, 0xFF878FA5);
        block(preview, 0, 0, INPUT_MAX_WIDTH, 1, 0xFF565B70);
        block(preview, 0, 0, 1, 22, 0xFF565B70);
        block(preview, 0, 21, INPUT_MAX_WIDTH, 1, 0xFFDADEEB);
        block(preview, INPUT_MAX_WIDTH - 1, 0, 1, 22, 0xFFDADEEB);
        block(preview, 6, 7, 8, 8, 0xFF202430);
        indicator(preview, 7, 8, 6, 6, () -> editColor | 0xFF000000);
        text(preview, () -> Component.literal((nameField.getValue().isBlank()
                ? Component.translatable("ae2lt.gui.frequency.name").getString() : nameField.getValue())
                + " [" + getSecurityLabel(editSecurity).getString() + "]"), 18, 7, INPUT_MAX_WIDTH - 26, this::textColor, Horizontal.LEFT);
    }

    private void rowText(UIElement row, Component value, int x, int y, int width, int color) {
        String fitted = FittingText.fit(value.getString(), width, font::width);
        var label = LdlibScreens.label(Component.literal(fitted).setStyle(value.getStyle()), color);
        row.addChild(LdlibScreens.at(label, x, y, width, 9));
        if (!value.getString().equals(fitted)) LdlibScreens.tooltip(label, () -> List.of(value));
        else label.setAllowHitTest(false);
    }

    private void refreshListData() {
        if (visiblePage != null) visiblePage.data.forEach(Runnable::run);
    }

    private static Component getSecurityLabel(FrequencySecurityLevel level) {
        return switch (level) {
            case PUBLIC -> Component.translatable("ae2lt.gui.security.public");
            case ENCRYPTED -> Component.translatable("ae2lt.gui.security.encrypted");
            case PRIVATE -> Component.translatable("ae2lt.gui.security.private");
        };
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        commonUpdates.forEach(Runnable::run);
        if (hasModal()) modalUpdates.forEach(Runnable::run);
        else if (visiblePage != null) visiblePage.visuals.forEach(Runnable::run);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (passwordPromptFreqId > 0) {
            if (keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_KP_ENTER) {
                submitPasswordPrompt();
                return true;
            }
            if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
                cancelPasswordPrompt();
                return true;
            }
        } else if (deleteConfirmOpen && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            deleteConfirmOpen = false;
            scheduleRefresh();
            return true;
        } else if (popupMemberUUID != null && keyCode == GLFW.GLFW_KEY_ESCAPE) {
            closePopup();
            scheduleRefresh();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    // Helpers

    private boolean isSelf(UUID uuid) {
        var mc = Minecraft.getInstance();
        return mc.player != null && mc.player.getUUID().equals(uuid);
    }

    private FrequencyAccessLevel selfAccess() {
        if (freqMenu().isFrequencySuperadminModeEnabled()) {
            return FrequencyAccessLevel.OWNER;
        }
        var members = ClientFrequencyCache.getMembers(freqMenu().getCurrentFrequencyId());
        var mc = Minecraft.getInstance();
        if (mc.player == null) return FrequencyAccessLevel.BLOCKED;
        UUID me = mc.player.getUUID();
        for (var m : members) {
            if (m.uuid().equals(me)) return m.access();
        }
        var freq = ClientFrequencyCache.getFrequency(freqMenu().getCurrentFrequencyId());
        if (freq != null && freq.security() == FrequencySecurityLevel.PUBLIC) {
            return FrequencyAccessLevel.USER;
        }
        return FrequencyAccessLevel.BLOCKED;
    }

    private boolean hasManagerAccess() {
        return selfAccess().isManager();
    }

    private boolean hasOwnerAccess() {
        return selfAccess().isOwner();
    }

    private static String accessLabel(FrequencyAccessLevel a) {
        return Component.translatable("ae2lt.gui.access." + a.name().toLowerCase()).getString();
    }

    private Button swatchButton(int x, int y, int width, int height, int color) {
        var button = new Button().noText();
        var edge = new ColorRectTexture(0xFF363B4E);
        button.buttonStyle(style -> style.baseTexture(edge).hoverTexture(edge).pressedTexture(edge));
        block(button, 1, 1, width - 2, height - 2, 0xFF202430);
        block(button, 2, 2, width - 4, height - 4, color | 0xFF000000);
        bindVisual(() -> edge.setColor(color == editColor ? 0xFFFFFFFF
                : button.isActive() && (button.isHover() || button.isFocused()) ? 0xFFDAFFFF : 0xFF363B4E));
        button.setOnClick(event -> editColor = color);
        inputRoot.addChild(LdlibScreens.at(button, x - leftPos, y - topPos, width, height));
        return button;
    }

    private interface BindingRow {
        Runnable refreshBinding();
    }

    private static final class FrequencyRow extends Button implements BindingRow {
        Runnable refreshBinding;

        @Override
        public Runnable refreshBinding() {
            return refreshBinding;
        }
    }

    private static final class PinnableFrequencyRow extends UIElement implements BindingRow {
        Runnable refreshBinding;

        @Override
        public Runnable refreshBinding() {
            return refreshBinding;
        }
    }

    private Button rowButton(Component message, java.util.function.Consumer<Button> action) {
        return rowButton(message, () -> false, action);
    }

    private Button rowButton(Component message, java.util.function.BooleanSupplier bound, java.util.function.Consumer<Button> action) {
        int width = LIST_ROW_WIDTH, height = LIST_ROW_BUTTON_HEIGHT;
        var button = new FrequencyRow();
        button.noText();
        var boundLabel = Component.translatable("ae2lt.gui.frequency.bound");
        var plain = LdlibScreens.either(() -> button.isActive() && (button.isHover() || button.isFocused()),
                ATLAS_SELECTION.slice(0, 232, width, height), ATLAS_SELECTION.slice(0, 208, width, height));
        var selected = LdlibScreens.either(() -> button.isActive() && (button.isHover() || button.isFocused()),
                new ColorRectTexture(0xFF88C0F4), new ColorRectTexture(0xFF78B0E4));
        var face = LdlibScreens.either(bound, selected, plain);
        button.buttonStyle(style -> style.baseTexture(face).hoverTexture(face).pressedTexture(face));
        var topEdge = block(button, 0, 0, width, 1, 0xFFDAFFFF);
        var bottomEdge = block(button, 0, height - 1, width, 1, 0xFF5282B8);
        var leftEdge = block(button, 0, 0, 2, height, 0xFF1864AB);
        button.setOnClick(event -> action.accept(button));
        TextColor styleColor = message.getStyle().getColor();
        int textX = styleColor == null ? 6 : 16;
        if (styleColor != null) {
            block(button, 6, (height - 6) / 2, 6, 6, 0xFF202430);
            block(button, 7, (height - 6) / 2 + 1, 4, 4, 0xFF000000 | styleColor.getValue());
        }
        var label = LdlibScreens.label(Component.empty(), textColor());
        label.setAllowHitTest(false);
        button.addChild(LdlibScreens.at(label, textX, (height - 8) / 2, width - 22, 9));
        int badgeWidth = font.width(boundLabel) + 6;
        var badge = block(button, width - badgeWidth - 4, (height - 12) / 2, badgeWidth, 12, 0x44183858);
        rowText(badge, boundLabel, 3, 2, badgeWidth - 6, 0xFF102840);
        badge.getChildren().forEach(child -> child.setAllowHitTest(false));
        boolean[] previous = {!bound.getAsBoolean()};
        boolean[] truncated = {false};
        Runnable update = () -> {
            boolean activeBinding = bound.getAsBoolean();
            if (previous[0] == activeBinding) return;
            previous[0] = activeBinding;
            int labelWidth = width - 22 - (activeBinding ? font.width(boundLabel) + 14 : 0);
            String fitted = FittingText.fit(message.getString(), labelWidth, font::width);
            truncated[0] = !message.getString().equals(fitted);
            label.setText(Component.literal(fitted));
            label.layout(layout -> layout.width(labelWidth));
            label.textStyle(style -> style.textColor(activeBinding ? 0xFF102840 : textColor()));
            topEdge.setVisible(activeBinding);
            bottomEdge.setVisible(activeBinding);
            leftEdge.setVisible(activeBinding);
            badge.setVisible(activeBinding);
        };
        update.run();
        button.refreshBinding = update;
        LdlibScreens.tooltip(button, () -> bound.getAsBoolean()
                ? List.of(Component.empty().append(message).append(" — ").append(boundLabel))
                : truncated[0] ? List.of(message) : List.of());
        button.layout(layout -> layout.width(width).height(height));
        return button;
    }

    private UIElement pinnableRow(Component message, java.util.function.BooleanSupplier bound,
            CachedFrequency frequency, java.util.function.Consumer<Button> action) {
        int fullWidth = LIST_ROW_WIDTH, height = LIST_ROW_BUTTON_HEIGHT;
        int clickWidth = fullWidth - height;
        var container = new PinnableFrequencyRow();
        container.layout(layout -> layout.width(fullWidth).height(height));
        var button = new Button().noText();
        var boundLabel = Component.translatable("ae2lt.gui.frequency.bound");
        var plain = LdlibScreens.either(() -> button.isActive() && (button.isHover() || button.isFocused()),
                ATLAS_SELECTION.slice(0, 232, fullWidth, height), ATLAS_SELECTION.slice(0, 208, fullWidth, height));
        var selected = LdlibScreens.either(() -> button.isActive() && (button.isHover() || button.isFocused()),
                new ColorRectTexture(0xFF88C0F4), new ColorRectTexture(0xFF78B0E4));
        var face = LdlibScreens.either(bound, selected, plain);
        // Paint the full card behind both buttons, but keep their click targets disjoint.
        container.style(style -> style.background(face));
        var topEdge = block(container, 0, 0, fullWidth, 1, 0xFFDAFFFF);
        var bottomEdge = block(container, 0, height - 1, fullWidth, 1, 0xFF5282B8);
        var leftEdge = block(container, 0, 0, 2, height, 0xFF1864AB);
        button.buttonStyle(style -> style.baseTexture(IGuiTexture.EMPTY)
                .hoverTexture(IGuiTexture.EMPTY).pressedTexture(IGuiTexture.EMPTY));
        button.setOnClick(event -> action.accept(button));
        TextColor styleColor = message.getStyle().getColor();
        int textX = styleColor == null ? 6 : 16;
        if (styleColor != null) {
            block(button, 6, (height - 6) / 2, 6, 6, 0xFF202430);
            block(button, 7, (height - 6) / 2 + 1, 4, 4, 0xFF000000 | styleColor.getValue());
        }
        var label = LdlibScreens.label(Component.empty(), textColor());
        label.setAllowHitTest(false);
        button.addChild(LdlibScreens.at(label, textX, (height - 8) / 2, clickWidth - 22, 9));
        int badgeWidth = font.width(boundLabel) + 6;
        var badge = block(button, clickWidth - badgeWidth - 4, (height - 12) / 2, badgeWidth, 12, 0x44183858);
        rowText(badge, boundLabel, 3, 2, badgeWidth - 6, 0xFF102840);
        badge.getChildren().forEach(child -> child.setAllowHitTest(false));
        boolean[] previous = {!bound.getAsBoolean()};
        boolean[] truncated = {false};
        Runnable update = () -> {
            boolean activeBinding = bound.getAsBoolean();
            if (previous[0] == activeBinding) return;
            previous[0] = activeBinding;
            int labelWidth = clickWidth - 22 - (activeBinding ? font.width(boundLabel) + 14 : 0);
            String fitted = FittingText.fit(message.getString(), labelWidth, font::width);
            truncated[0] = !message.getString().equals(fitted);
            label.setText(Component.literal(fitted));
            label.layout(layout -> layout.width(labelWidth));
            label.textStyle(style -> style.textColor(activeBinding ? 0xFF102840 : textColor()));
            topEdge.setVisible(activeBinding);
            bottomEdge.setVisible(activeBinding);
            leftEdge.setVisible(activeBinding);
            badge.setVisible(activeBinding);
        };
        update.run();
        container.refreshBinding = update;
        LdlibScreens.tooltip(button, () -> bound.getAsBoolean()
                ? List.of(Component.empty().append(message).append(" — ").append(boundLabel))
                : truncated[0] ? List.of(message) : List.of());
        container.addChild(LdlibScreens.at(button, 0, 0, clickWidth, height));

        var pin = new Button().noText();
        var pinOn = ATLAS_PIN.slice(16, 0, 16, 16);
        var pinOff = ATLAS_PIN.slice(0, 0, 16, 16);
        IGuiTexture pinFace = (g, mx, my, x, y, w, h, ticks) -> {
            int inset = (height - 16) / 2;
            int ix = (int) x + inset, iy = (int) y + inset;
            if (pin.isHover() || pin.isFocused()) {
                GuiSprite.COMMON_OUTLINE.drawTinted(g, ix - 1, iy - 1, 18, 18,
                        ae2Style.getColor(PaletteColor.SELECTION_COLOR).toARGB());
            }
            (freqMenu().pins.ids().contains(frequency.id()) ? pinOn : pinOff)
                    .draw(g, mx, my, ix, iy, 16, 16, ticks);
        };
        pin.buttonStyle(style -> style.baseTexture(pinFace).hoverTexture(pinFace).pressedTexture(pinFace));
        pin.setOnClick(event -> freqMenu().togglePin(frequency.id()));
        LdlibScreens.tooltip(pin, () -> List.of(Component.translatable(
                freqMenu().pins.ids().contains(frequency.id()) ? "ae2lt.gui.frequency.unpin" : "ae2lt.gui.frequency.pin",
                frequency.name())));
        container.addChild(LdlibScreens.at(pin, clickWidth, 0, height, height));
        return container;
    }

    private <T> void addList(Supplier<List<T>> source, IntSupplier savedScroll, java.util.function.IntConsumer onScroll,
            java.util.function.Function<T, UIElement> rowProvider) {
        class State {
            List<T> items = List.of();
            int row;
            int maximum() { return Math.max(0, items.size() - ITEMS_PER_PAGE_LIST); }
        }
        var state = new State();
        int height = ITEMS_PER_PAGE_LIST * LIST_ROW_HEIGHT;
        var view = pages.get(currentTab);
        var rows = LdlibScreens.<T>virtualRows(LIST_ROW_HEIGHT, item -> {
            var element = rowProvider.apply(item);
            if (element instanceof BindingRow row) {
                var refresh = row.refreshBinding();
                view.visuals.add(refresh);
                element.addEventListener(UIEvents.REMOVED, event -> {
                    if (event.target == element) view.visuals.remove(refresh);
                });
            }
            return element;
        });
        var face = LdlibScreens.either(() -> state.maximum() > 0, VanillaSpriteTexture.of(Scrollbar.SMALL.enabledSprite()),
                VanillaSpriteTexture.of(Scrollbar.SMALL.disabledSprite()));
        var scrollbar = LdlibScreens.thumbScroller(face, face, Scrollbar.SMALL.handleHeight(), height);
        scrollbar.style(style -> style.background((g, mx, my, x, y, w, h, ticks) ->
                SmallScrollbarTrack.draw(g, new Rect2i((int) x, (int) y, SCROLLBAR_WIDTH, (int) h), 0, 0)));
        Runnable sync = () -> {
            int maximum = state.maximum();
            LdlibScreens.syncRowThumb(scrollbar, state.row, maximum);
            LdlibScreens.positionThumbPixels(scrollbar, maximum == 0 ? 0
                    : state.row * (height - Scrollbar.SMALL.handleHeight()) / maximum, Scrollbar.SMALL.handleHeight());
            LdlibScreens.scrollVirtualRows(rows, state.row, maximum);
        };
        java.util.function.IntConsumer scrollTo = next -> {
            state.row = clampScroll(next, state.items.size(), ITEMS_PER_PAGE_LIST);
            onScroll.accept(state.row);
            sync.run();
        };
        scrollbar.setOnValueChanged(value -> scrollTo.accept(Math.round(value * state.maximum())));
        var region = new UIElement().setOverflowVisible(true);
        region.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (state.maximum() > 0 && event.deltaY != 0) {
                scrollTo.accept((int) (state.row - Math.clamp(event.deltaY, -1.0, 1.0)));
                event.stopPropagation();
            }
        }, true);
        region.addChild(LdlibScreens.at(rows, 0, 0, LIST_ROW_WIDTH, height));
        region.addChild(LdlibScreens.at(scrollbar, SCROLLBAR_X - LIST_ROW_X,
                SCROLLBAR_Y - LIST_ROW_FIRST_Y, SCROLLBAR_WIDTH, height));
        inputRoot.addChild(LdlibScreens.at(region, LIST_ROW_X, LIST_ROW_FIRST_Y, GUI_WIDTH - LIST_ROW_X, height));
        view.scrollSync = sync;
        dataUpdates.add(() -> {
            List<T> next = List.copyOf(source.get());
            if (!next.equals(state.items)) {
                state.items = next;
                rows.setItems(next);
            }
            scrollTo.accept(savedScroll.getAsInt());
        });
    }

    // AbstractContainerScreen handles slot dragging directly; retain the existing LDLib input bridge.
    @Override public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return (inputUi != null && inputUi.getWidget().mouseDragged(x, y, button, dx, dy))
                || super.mouseDragged(x, y, button, dx, dy);
    }
}
