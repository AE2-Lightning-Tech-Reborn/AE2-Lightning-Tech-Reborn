package com.moakiee.ae2lt.client.provider;

import java.util.List;

import appeng.api.config.LockCraftingMode;
import appeng.client.gui.Icon;
import appeng.client.gui.implementations.PatternProviderLockReason;
import appeng.client.gui.implementations.PatternProviderScreen;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;
import appeng.client.gui.widgets.UpgradesPanel;
import com.lowdragmc.lowdraglib2.gui.texture.ItemStackTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.moakiee.ae2lt.api.client.PageInput;
import com.moakiee.ae2lt.client.tianshu.VacuumPanel;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.api.client.PatternProviderToolbarButtonHider;
import com.moakiee.ae2lt.api.patternprovider.PatternSlotPages;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.gui.RemoteDeviceMenuNavigation;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarHost;
import com.moakiee.ae2lt.client.ldlib.LeftToolbar;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.PatternProviderScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;
import com.moakiee.ae2lt.mixin.client.WidgetContainerAccessor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class OverloadedPatternProviderScreen<M extends OverloadedPatternProviderMenu>
        extends PatternProviderScreen<M>
        implements LdlibToolbarHost, RemoteDeviceMenuNavigation.RootNavigation {
    private final LeftToolbar controls = new LeftToolbar();
    // Keep AE2's reason/stack tooltip calculation, but retire its standalone drawing and hit area.
    private final PatternProviderLockReason lockReason;
    private ModularUI ui;
    private Label providerTitle;
    private Label pageIndicator;
    private UIElement lockStatus;
    private Label lockText;
    private int toolbarAnchorX;
    private int toolbarAnchorY;

    public OverloadedPatternProviderScreen(M menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        var vacuumSlot = menu.getVacuumSlot();
        if (vacuumSlot != null) {
            var label = Component.translatable("item.ae2lt.vacuum_card");
            vacuumSlot.setEmptyTooltip(() -> List.of(label));
            widgets.add("upgrades", new UpgradesPanel(List.of(vacuumSlot),
                    () -> List.of(appeng.core.localization.GuiText.CompatibleUpgrades.text(), label)));
        }
        var toolbar = ((AEBaseScreenAccessor) this).ae2lt$getVerticalToolbar();
        var buttons = ((VerticalButtonBarAccessor) toolbar).ae2lt$getButtons();
        PatternProviderToolbarButtonHider.removeHiddenToolbarButtons(buttons);
        buttons.remove(((PatternProviderScreenAccessor) this).ae2lt$getBlockingModeButton());
        lockReason = (PatternProviderLockReason) ((WidgetContainerAccessor) widgets)
                .ae2lt$getCompositeWidgets().remove("lockReason");
        style.getText().keySet().forEach(id -> setTextHidden(id, true));
    }

    @Override
    protected void init() {
        releaseUi();
        super.init();
        PatternSlotPages.alignSlots(menu.getSlots(SlotSemantics.ENCODED_PATTERN));

        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(layout -> layout.width(imageWidth).height(imageHeight));
        root.style(s -> s.background(LdlibStyleSprite.from(style.getBackground()).full()));
        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        for (var entry : style.getText().entrySet()) {
            var text = entry.getValue();
            var position = text.getPosition().resolve(bounds);
            var label = LdlibScreens.addLabel(root, text.getText(), style.getColor(text.getColor()).toARGB(),
                    position.getX(), position.getY(), imageWidth - position.getX());
            label.textStyle(s -> s.textWrap(TextWrap.NONE));
            if (entry.getKey().equals("dialog_title")) providerTitle = label;
        }
        pageIndicator = LdlibScreens.pageIndicator(root, imageWidth, 33,
                style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        var lockPosition = style.getWidget("lockReason").resolve(bounds);
        lockStatus = new UIElement().setId("lockReason");
        var icon = new UIElement().setAllowHitTest(false).style(s -> s.background(LdlibScreens.either(
                () -> menu.getCraftingLockedReason() == LockCraftingMode.NONE,
                LdlibAe2Icons.texture(Icon.UNLOCKED), LdlibAe2Icons.texture(Icon.LOCKED))));
        lockStatus.addChild(LdlibScreens.at(icon, 0, 0, 16, 16));
        lockText = LdlibScreens.addLabel(lockStatus, Component.empty(), 0xFFFFFFFF, 15, 5, 111);
        lockText.textStyle(s -> s.textWrap(TextWrap.NONE));
        LdlibScreens.tooltip(lockStatus, () -> {
            var tooltip = lockReason.getTooltip(0, 0);
            return tooltip == null ? List.of() : tooltip.getContent();
        });
        root.addChild(LdlibScreens.at(lockStatus, lockPosition.getX(), lockPosition.getY(), 126, 16));

        controls.clear();
        if (menu.getVacuumSlot() != null) {
            var vacuumIcon = new ItemStackTexture(ModItems.VACUUM_CARD.get().getDefaultInstance());
            var vacuumLabel = List.<Component>of(Component.translatable("item.ae2lt.vacuum_card"));
            controls.add(LdlibToolbarButton.sideButton(() -> vacuumIcon, () -> false, backwards -> {
                if (menu.vacuumState >= 0) {
                    getMinecraft().pushGuiLayer(new VacuumPanel(menu, () -> menu.vacuumState, menu::vacuum, true));
                }
            }, () -> vacuumLabel), () -> true);
        }
        controls.add(LdlibMachineButtons.states(List.of(
                LdlibAe2Icons.texture(Icon.BLOCKING_MODE_NO), LdlibAe2Icons.texture(Icon.BLOCKING_MODE_YES),
                LdlibToolbarButton.glyph("same_pattern_blocking_on")),
                menu::getBlockingModeOrdinal, menu::clientCycleBlockingMode,
                List.of(tip("blocking_mode.off"), tip("blocking_mode.normal"), tip("blocking_mode.same_pattern"))),
                menu::isBlockingModeVisible);
        controls.add(LdlibMachineButtons.frequency(false), () -> true);
        controls.add(LdlibMachineButtons.page(menu::getCurrentPage, menu::getTotalPages,
                menu::clientPrevPage, menu::clientNextPage, this::isHandlingRightClick).setId("providerPage"),
                () -> menu.getTotalPages() > 1);
        controls.add(LdlibMachineButtons.states(List.of(LdlibToolbarButton.glyph("auto_input_off"),
                LdlibToolbarButton.glyph("auto_input_on"), LdlibToolbarButton.glyph("auto_input_ejection")),
                menu::getReturnModeOrdinal, menu::clientToggleAutoReturn,
                List.of(tip("return_mode.off"), tip("return_mode.auto"), tip("return_mode.eject"))), () -> true);
        controls.add(LdlibMachineButtons.toggle(LdlibToolbarButton.glyph("wired_mode"),
                LdlibToolbarButton.glyph("wireless_mode"), menu::isWirelessMode,
                menu::clientToggleMode, tip("provider_mode.normal"), tip("provider_mode.wireless")).setId("providerMode"),
                menu::isModeSwitchVisible);
        controls.add(LdlibMachineButtons.toggle(LdlibToolbarButton.glyph("adaptive_batch_off"),
                LdlibToolbarButton.glyph("adaptive_batch_on"), menu::isAdaptiveBatchEnabled,
                menu::clientToggleAdaptiveBatch, tip("adaptive_batch.off"), tip("adaptive_batch.on")), () -> true);
        controls.add(LdlibMachineButtons.configure(Component.translatable("ae2lt.gui.provider_advanced.open"),
                this::openAdvanced).setId("providerAdvanced"), () -> true);
        // AE2 draws the shared external-toolbar panel after drawBG at z=1.
        var toolbarRoot = LdlibScreens.at(new UIElement().setAllowHitTest(false).setOverflowVisible(true),
                0, 0, imageWidth, imageHeight).style(s -> s.zIndex(2));
        root.addChild(toolbarRoot);
        controls.installInto(toolbarRoot, false);
        toolbarAnchorX = Integer.MIN_VALUE;
        RemoteDeviceMenuNavigation.mount(this, root);
        ui = LdlibScreens.embed(this, root, this::addWidget);
    }

    @Override
    public List<Rect2i> getExclusionZones() {
        return RemoteDeviceMenuNavigation.includeRootReturn(this, super.getExclusionZones());
    }

    private void openAdvanced() {
        var next = new OverloadedPatternProviderAdvancedScreen<>(this);
        // AE2's client-only screen switch deliberately bypasses removed().
        releaseUi();
        switchToScreen(next);
    }

    private static List<Component> tip(String key) {
        return List.of(Component.translatable("ae2lt.gui." + key));
    }

    /** Extends the native toolbar panel and exclusion zone after AE2 lays out its own buttons. */
    public Rect2i layoutToolbarExtension(Rect2i nativeBounds) {
        boolean hasNativeButtons = nativeBounds.getWidth() > 0;
        var anchor = style.getWidget("verticalToolbar").resolve(new Rect2i(0, 0, imageWidth, imageHeight));
        int x = hasNativeButtons ? nativeBounds.getX() + nativeBounds.getWidth() : anchor.getX();
        int y = hasNativeButtons ? nativeBounds.getY() + nativeBounds.getHeight() - 2 : anchor.getY();
        if (x != toolbarAnchorX || y != toolbarAnchorY) {
            controls.setAnchor(x, y);
            toolbarAnchorX = x;
            toolbarAnchorY = y;
        }
        controls.update();
        var extension = controls.bounds();
        if (!hasNativeButtons) {
            return new Rect2i(extension.x(), extension.y(), extension.width(), extension.height());
        }
        int left = Math.min(nativeBounds.getX(), extension.x());
        return new Rect2i(left, nativeBounds.getY(), x - left, y + extension.height() - nativeBounds.getY());
    }

    private void releaseUi() {
        if (ui != null) {
            ui.onRemoved();
            ui = null;
        }
    }

    @Override
    public void removed() {
        try {
            releaseUi();
        } finally {
            super.removed();
        }
    }

    @Override
    public void drawBG(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float ticks) {
        ui.getWidget().render(graphics, mouseX, mouseY, ticks);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        menu.showPage(menu.getCurrentPage());
        providerTitle.setText(Component.translatable(menu.getTitleTranslationKey()));
        lockStatus.setVisible(menu.getLockCraftingMode() != LockCraftingMode.NONE);
        boolean unlocked = menu.getCraftingLockedReason() == LockCraftingMode.NONE;
        lockText.setText((unlocked ? GuiText.CraftingLockIsUnlocked : GuiText.CraftingLockIsLocked).text()
                .withColor(unlocked ? 0x7DA9D2 : 0xC1424B));
        int total = menu.getTotalPages();
        pageIndicator.setVisible(total > 1);
        if (total > 1) pageIndicator.setText(Component.literal((menu.getCurrentPage() + 1) + "/" + total));
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        ui.refreshHoveredElementAtScreen((float) x, (float) y);
        return super.mouseClicked(x, y, button);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        // Whole-screen paging is an AE2 menu action, including outside the main panel.
        return menu.getTotalPages() > 1
                && PageInput.handleScroll(scrollY, menu::clientPrevPage, menu::clientNextPage)
                || super.mouseScrolled(x, y, scrollX, scrollY);
    }
}
