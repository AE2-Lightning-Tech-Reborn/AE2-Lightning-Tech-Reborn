package com.moakiee.ae2lt.client.provider;

import com.moakiee.ae2lt.client.frequency.FrequencyBindingClient;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.client.widgets.PageButton;
import com.moakiee.ae2lt.client.widgets.PageInput;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import appeng.api.config.ActionItems;
import appeng.api.upgrades.Upgrades;
import appeng.client.gui.implementations.PatternProviderScreen;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.ActionButton;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;
import appeng.client.gui.widgets.UpgradesPanel;
import com.moakiee.ae2lt.client.tianshu.VacuumPanel;

import com.moakiee.ae2lt.api.client.PatternProviderToolbarButtonHider;
import com.moakiee.ae2lt.api.patternprovider.PatternSlotPages;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.client.gui.GuiTextLayout;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.PatternProviderScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;

public class OverloadedPatternProviderScreen<M extends OverloadedPatternProviderMenu> extends PatternProviderScreen<M> {

    private static final List<Component> RETURN_TIP_OFF =
            List.of(Component.translatable("ae2lt.gui.return_mode.off"));
    private static final List<Component> RETURN_TIP_AUTO =
            List.of(Component.translatable("ae2lt.gui.return_mode.auto"));
    private static final List<Component> RETURN_TIP_EJECT =
            List.of(Component.translatable("ae2lt.gui.return_mode.eject"));
    private static final List<Component> ADAPTIVE_BATCH_TIP_ON =
            List.of(Component.translatable("ae2lt.gui.adaptive_batch.on"));
    private static final List<Component> ADAPTIVE_BATCH_TIP_OFF =
            List.of(Component.translatable("ae2lt.gui.adaptive_batch.off"));

    private final TextureToggleButton modeButton;
    private final TextureToggleButton autoReturnButton;
    private final ProviderBlockingModeButton blockingModeButton;
    private final TextureToggleButton adaptiveBatchButton;
    private final TextureToggleButton vacuumButton;
    private final ActionButton advancedSettingsButton;
    private final PageButton pageButton;

    public OverloadedPatternProviderScreen(M menu, Inventory playerInventory,
                                           Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);

        removeHiddenToolbarButtons();
        removeVanillaBlockingModeButton();

        this.blockingModeButton = new ProviderBlockingModeButton(
                btn -> menu.clientCycleBlockingMode());
        addToLeftToolbar(this.blockingModeButton);

        addToLeftToolbar(FrequencyBindingClient.createToolbarButton(menu));

        this.pageButton = new PageButton(
                this::isHandlingRightClick, menu::clientPrevPage, menu::clientNextPage);
        addToLeftToolbar(this.pageButton);

        this.autoReturnButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.AUTO_RETURN,
                btn -> menu.clientToggleAutoReturn());
        addToLeftToolbar(this.autoReturnButton);

        this.modeButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.MODE,
                btn -> menu.clientToggleMode());
        this.modeButton.setTooltipOn(List.of(Component.translatable("ae2lt.gui.provider_mode.wireless")));
        this.modeButton.setTooltipOff(List.of(Component.translatable("ae2lt.gui.provider_mode.normal")));
        addToLeftToolbar(this.modeButton);

        this.adaptiveBatchButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.ADAPTIVE_BATCH,
                state -> menu.clientToggleAdaptiveBatch());
        this.adaptiveBatchButton.setTooltipOn(ADAPTIVE_BATCH_TIP_ON);
        this.adaptiveBatchButton.setTooltipOff(ADAPTIVE_BATCH_TIP_OFF);
        addToLeftToolbar(this.adaptiveBatchButton);

        var upgrades = menu.getProviderUpgrades();
        if (upgrades != null) {
            widgets.add("upgrades", new UpgradesPanel(menu.getSlots(SlotSemantics.UPGRADE), () -> {
                var lines = new ArrayList<Component>();
                lines.add(GuiText.CompatibleUpgrades.text());
                lines.addAll(Upgrades.getTooltipLinesForMachine(upgrades.getUpgradableItem()));
                return lines;
            }));
            vacuumButton = VacuumPanel.toolbarButton(menu, () -> menu.vacuumState, menu::vacuum,
                    () -> menu.isFilteredImport() ? "provider" : "unfiltered");
            addToLeftToolbar(vacuumButton);
        } else {
            vacuumButton = null;
        }

        this.advancedSettingsButton = new ActionButton(
                ActionItems.COG,
                () -> switchToScreen(new OverloadedPatternProviderAdvancedScreen<>(this)));
        this.advancedSettingsButton.setMessage(
                Component.translatable("ae2lt.gui.provider_advanced.open"));
        addToLeftToolbar(this.advancedSettingsButton);
    }

    @Override
    protected void init() {
        super.init();

        PatternSlotPages.alignSlots(menu.getSlots(SlotSemantics.ENCODED_PATTERN));
    }

    @Override
    public void drawFG(GuiGraphicsExtractor guiGraphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(guiGraphics, offsetX, offsetY, mouseX, mouseY);
        int tp = this.menu.getTotalPages();
        if (tp > 1) {
            String pageText = (this.menu.getCurrentPage() + 1) + "/" + tp;
            int textWidth = this.font.width(pageText);
            guiGraphics.text(this.font, pageText,
                    GuiTextLayout.centeredX(this.imageWidth, textWidth),
                    33,
                    style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(),
                    false);
        }
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();

        this.menu.showPage(this.menu.getCurrentPage());

        setTextContent("dialog_title", Component.translatable(this.menu.getTitleTranslationKey()));
        this.blockingModeButton.setState(this.menu.getBlockingModeOrdinal());
        this.blockingModeButton.setVisibility(this.menu.isBlockingModeVisible());

        this.modeButton.setState(this.menu.isWirelessMode());
        this.modeButton.setVisibility(this.menu.isModeSwitchVisible());

        this.autoReturnButton.setTooltipAt(ReturnMode.OFF.ordinal(), RETURN_TIP_OFF);
        this.autoReturnButton.setTooltipAt(ReturnMode.AUTO.ordinal(), RETURN_TIP_AUTO);
        this.autoReturnButton.setTooltipAt(ReturnMode.EJECT.ordinal(), RETURN_TIP_EJECT);
        this.autoReturnButton.setStateIndex(this.menu.getReturnModeOrdinal());

        this.adaptiveBatchButton.setState(this.menu.isAdaptiveBatchEnabled());
        if (vacuumButton != null) vacuumButton.setVisibility(VacuumPanel.installed(menu.vacuumState));
        this.advancedSettingsButton.setVisibility(true);

        this.pageButton.setPage(this.menu.getCurrentPage(), this.menu.getTotalPages());
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (this.menu.getTotalPages() > 1
                && PageInput.handleScroll(
                        scrollY, this.menu::clientPrevPage, this.menu::clientNextPage)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void removeVanillaBlockingModeButton() {
        var toolbar = ((AEBaseScreenAccessor) this).ae2lt$getVerticalToolbar();
        var buttons = ((VerticalButtonBarAccessor) toolbar).ae2lt$getButtons();
        buttons.remove(((PatternProviderScreenAccessor) this).ae2lt$getBlockingModeButton());
    }

    private void removeHiddenToolbarButtons() {
        var toolbar = ((AEBaseScreenAccessor) this).ae2lt$getVerticalToolbar();
        var buttons = ((VerticalButtonBarAccessor) toolbar).ae2lt$getButtons();
        PatternProviderToolbarButtonHider.removeHiddenToolbarButtons(buttons);
    }

}
