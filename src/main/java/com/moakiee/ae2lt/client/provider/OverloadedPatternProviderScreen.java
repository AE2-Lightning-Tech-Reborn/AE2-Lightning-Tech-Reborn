package com.moakiee.ae2lt.client.provider;

import java.util.List;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import appeng.api.config.ActionItems;
import appeng.client.Point;
import appeng.client.gui.implementations.PatternProviderScreen;
import appeng.client.gui.style.BackgroundGenerator;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.ActionButton;
import appeng.client.gui.widgets.UpgradesPanel;
import appeng.client.gui.widgets.VerticalButtonBar;
import appeng.core.localization.GuiText;
import appeng.menu.SlotSemantics;

import com.moakiee.ae2lt.api.client.PatternProviderToolbarButtonHider;
import com.moakiee.ae2lt.api.patternprovider.PatternSlotPages;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.client.frequency.FrequencyBindingClient;
import com.moakiee.ae2lt.client.gui.GuiTextLayout;
import com.moakiee.ae2lt.client.tianshu.VacuumPanel;
import com.moakiee.ae2lt.client.widgets.ItemIconButton;
import com.moakiee.ae2lt.client.widgets.PageButton;
import com.moakiee.ae2lt.client.widgets.PageInput;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.PatternProviderScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;
import com.moakiee.ae2lt.registry.ModItems;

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

    private final ActionButton overviewButton;
    private boolean settingsOpen;
    private final ItemIconButton vacuumButton;
    private final TextureToggleButton frequencyButton;
    private final TextureToggleButton modeButton;
    private final TextureToggleButton autoReturnButton;
    private final ProviderBlockingModeButton blockingModeButton;
    private final TextureToggleButton adaptiveBatchButton;
    private final ActionButton advancedSettingsButton;
    private final PageButton pageButton;

    public OverloadedPatternProviderScreen(M menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        blockingModeButton = new ProviderBlockingModeButton(btn -> menu.clientCycleBlockingMode());
        overviewButton = new ActionButton(ActionItems.TERMINAL_SETTINGS, () -> settingsOpen = !settingsOpen);
        overviewButton.setMessage(Component.translatable("ae2lt.gui.provider_settings.overview"));
        configureMainToolbar();

        pageButton = new PageButton(this::isHandlingRightClick, menu::clientPrevPage, menu::clientNextPage);
        addToLeftToolbar(pageButton);

        var settings = new SettingsSidebar();
        widgets.add("providerSettings", settings);
        var vacuumSlot = menu.getVacuumSlot();
        if (vacuumSlot != null) {
            var label = Component.translatable("item.ae2lt.vacuum_card");
            vacuumSlot.setEmptyTooltip(() -> List.of(label));
            widgets.add("upgrades", new UpgradesPanel(
                    List.of(vacuumSlot), () -> List.of(GuiText.CompatibleUpgrades.text(), label)
            ));
            vacuumButton = new ItemIconButton(ModItems.VACUUM_CARD.get(), label, button -> {
                if (menu.vacuumState >= 0) {
                    getMinecraft().pushGuiLayer(new VacuumPanel(menu, () -> menu.vacuumState, menu::vacuum, true));
                }
            });
            settings.add(vacuumButton);
        } else {
            vacuumButton = null;
        }

        frequencyButton = FrequencyBindingClient.createToolbarButton(menu);
        settings.add(frequencyButton);

        autoReturnButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.AUTO_RETURN, btn -> menu.clientToggleAutoReturn()
        );
        autoReturnButton.setTooltipAt(ReturnMode.OFF.ordinal(), RETURN_TIP_OFF);
        autoReturnButton.setTooltipAt(ReturnMode.AUTO.ordinal(), RETURN_TIP_AUTO);
        autoReturnButton.setTooltipAt(ReturnMode.EJECT.ordinal(), RETURN_TIP_EJECT);
        settings.add(autoReturnButton);

        modeButton = new TextureToggleButton(TextureToggleButton.ButtonType.MODE, btn -> menu.clientToggleMode());
        modeButton.setTooltipOn(List.of(Component.translatable("ae2lt.gui.provider_mode.wireless")));
        modeButton.setTooltipOff(List.of(Component.translatable("ae2lt.gui.provider_mode.normal")));
        settings.add(modeButton);

        adaptiveBatchButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.ADAPTIVE_BATCH, state -> menu.clientToggleAdaptiveBatch()
        );
        adaptiveBatchButton.setTooltipOn(ADAPTIVE_BATCH_TIP_ON);
        adaptiveBatchButton.setTooltipOff(ADAPTIVE_BATCH_TIP_OFF);
        settings.add(adaptiveBatchButton);

        advancedSettingsButton = new ActionButton(
                ActionItems.COG, () -> switchToScreen(new OverloadedPatternProviderAdvancedScreen<>(this))
        );
        advancedSettingsButton.setMessage(Component.translatable("ae2lt.gui.provider_advanced.open"));
        settings.add(advancedSettingsButton);
    }

    @Override
    protected void init() {
        super.init();

        PatternSlotPages.alignSlots(menu.getSlots(SlotSemantics.ENCODED_PATTERN));
    }

    @Override
    public void drawFG(GuiGraphics guiGraphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(guiGraphics, offsetX, offsetY, mouseX, mouseY);
        int tp = this.menu.getTotalPages();
        if (tp > 1) {
            String pageText = (this.menu.getCurrentPage() + 1) + "/" + tp;
            int textWidth = this.font.width(pageText);
            guiGraphics.drawString(this.font, pageText,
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
        this.autoReturnButton.setStateIndex(this.menu.getReturnModeOrdinal());
        this.adaptiveBatchButton.setState(this.menu.isAdaptiveBatchEnabled());
        this.pageButton.setPage(this.menu.getCurrentPage(), this.menu.getTotalPages());

        if (vacuumButton != null) {
            vacuumButton.setVisibility(settingsOpen && menu.getVacuumSlot().hasItem());
        }
        frequencyButton.setVisibility(settingsOpen);
        autoReturnButton.setVisibility(settingsOpen);
        modeButton.setVisibility(settingsOpen && menu.isModeSwitchVisible());
        adaptiveBatchButton.setVisibility(settingsOpen);
        advancedSettingsButton.setVisibility(settingsOpen);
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

    private void configureMainToolbar() {
        var toolbar = ((AEBaseScreenAccessor) this).ae2lt$getVerticalToolbar();
        var buttons = ((VerticalButtonBarAccessor) toolbar).ae2lt$getButtons();
        PatternProviderToolbarButtonHider.removeHiddenToolbarButtons(buttons);
        var vanillaBlocking = ((PatternProviderScreenAccessor) this).ae2lt$getBlockingModeButton();
        int index = buttons.indexOf(vanillaBlocking);
        if (index >= 0) {
            buttons.set(index, blockingModeButton);
            buttons.add(index + 1, overviewButton);
        } else {
            addToLeftToolbar(blockingModeButton);
            addToLeftToolbar(overviewButton);
        }
    }

    private final class SettingsSidebar extends VerticalButtonBar {
        private Point offset;

        @Override
        public void setPosition(Point position) {
            offset = position;
        }

        @Override
        public void updateBeforeRender() {
            // AE2 lays out the main toolbar first, including any hidden or injected buttons.
            super.setPosition(offset.move(overviewButton.getX() - leftPos, overviewButton.getY() - topPos));
            super.updateBeforeRender();
        }

        @Override
        public Rect2i getBounds() {
            var buttons = super.getBounds();
            if (buttons.getWidth() == 0) {
                return buttons;
            }
            // Include the detached frame in both AE2's hit test and recipe viewer exclusions.
            return new Rect2i(buttons.getX() - 2, buttons.getY() - 1, buttons.getWidth() + 4, buttons.getHeight() + 4);
        }

        @Override
        public void drawBackgroundLayer(GuiGraphics graphics, Rect2i screen, Point mouse) {
            var panel = getBounds();
            if (panel.getWidth() > 0) {
                BackgroundGenerator.draw(
                        panel.getWidth(), panel.getHeight(), graphics,
                        screen.getX() + panel.getX(), screen.getY() + panel.getY()
                );
            }
        }
    }
}
