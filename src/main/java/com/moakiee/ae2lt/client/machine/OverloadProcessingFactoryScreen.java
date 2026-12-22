package com.moakiee.ae2lt.client.machine;

import com.moakiee.ae2lt.client.frequency.FrequencyBindingClient;

import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.api.config.ActionItems;
import appeng.client.gui.AEBaseScreen;
import appeng.util.Icon;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.ActionButton;
import appeng.client.gui.widgets.ToggleButton;
import appeng.client.gui.widgets.ToolboxPanel;
import appeng.client.gui.widgets.UpgradesPanel;
import appeng.menu.SlotSemantics;

import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.client.gui.LightningStatusIconWidget;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.widgets.MachineEnergyBar;
import com.moakiee.ae2lt.client.widgets.MachineFluidTankWidget;
import com.moakiee.ae2lt.client.widgets.MachineProgressBar;
import com.moakiee.ae2lt.menu.OverloadProcessingFactoryMenu;

public class OverloadProcessingFactoryScreen extends AEBaseScreen<OverloadProcessingFactoryMenu> {
    private final ToggleButton autoExportButton;
    private final ActionButton configureOutputButton;
    private final MachineFluidTankWidget inputFluidWidget;
    private final MachineFluidTankWidget outputFluidWidget;

    public OverloadProcessingFactoryScreen(
            OverloadProcessingFactoryMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);
        this.imageWidth = 176;
        this.imageHeight = 178;

        widgets.add("upgrades", new UpgradesPanel(
                menu.getSlots(SlotSemantics.UPGRADE),
                menu::getCompatibleUpgradeLines));

        // 网络工具适配：玩家手持 NetworkTool 打开 GUI 时显示 toolbox 面板
        if (menu.getToolbox().isPresent()) {
            this.widgets.add("toolbox", new ToolboxPanel(style, menu.getToolbox().getName()));
        }
        addToLeftToolbar(FrequencyBindingClient.createToolbarButton(menu));
        widgets.add("processArea", new MachineProgressBar(menu::getProgress, style.getImage("processOverlay")));
        widgets.add("energyBar", new MachineEnergyBar(
                menu::getStoredEnergy,
                menu::getEnergyCapacity,
                style.getImage("energyBar"),
                "ae2lt.gui.overload_factory.energy.tooltip"));
        this.inputFluidWidget = new MachineFluidTankWidget(
                16,
                54,
                menu::getInputFluid,
                menu::getInputTankCapacity,
                "ae2lt.gui.overload_factory.fluid.tooltip",
                true,
                () -> menu.clientExtractFluid(0),
                () -> menu.clientInsertFluid(0),
                () -> menu.clientClearFluidTank(0),
                null);
        widgets.add("inputFluidBar", this.inputFluidWidget);
        this.outputFluidWidget = new MachineFluidTankWidget(
                16,
                54,
                menu::getOutputFluid,
                menu::getOutputTankCapacity,
                "ae2lt.gui.overload_factory.fluid.tooltip",
                true,
                () -> menu.clientExtractFluid(1),
                () -> menu.clientInsertFluid(1),
                () -> menu.clientClearFluidTank(1),
                null);
        widgets.add("outputFluidBar", this.outputFluidWidget);

        this.autoExportButton = new ToggleButton(
                Icon.AUTO_EXPORT_ON,
                Icon.AUTO_EXPORT_OFF,
                state -> menu.clientToggleAutoExport());
        this.autoExportButton.setTooltipOn(List.of(
                Component.translatable("ae2lt.gui.overload_factory.auto_export.title"),
                Component.translatable("ae2lt.gui.overload_factory.auto_export.on")));
        this.autoExportButton.setTooltipOff(List.of(
                Component.translatable("ae2lt.gui.overload_factory.auto_export.title"),
                Component.translatable("ae2lt.gui.overload_factory.auto_export.off")));
        addToLeftToolbar(new InputTransferButton(menu));
        addToLeftToolbar(this.autoExportButton);

        this.configureOutputButton = new ActionButton(
                ActionItems.COG,
                () -> switchToScreen(createOutputConfigScreen()));
        this.configureOutputButton.setMessage(
                Component.translatable("ae2lt.gui.overload_factory.configure_output"));
        addToLeftToolbar(this.configureOutputButton);

        widgets.add("lightningStatus", new LightningStatusIconWidget(() -> List.of(
                LightningStatusLines.title(),
                LightningStatusLines.status(menu.isWorking()),
                LightningStatusLines.progress(menu.getProgress()),
                LightningStatusLines.energy(menu.getStoredEnergy(), menu.getEnergyCapacity()),
                LightningStatusLines.highVoltage(menu.getHighVoltageAvailable()),
                LightningStatusLines.extremeHighVoltage(menu.getExtremeHighVoltageAvailable()))));
    }

    public MachineOutputConfigScreen<OverloadProcessingFactoryMenu, OverloadProcessingFactoryScreen> createOutputConfigScreen() {
        return new MachineOutputConfigScreen<>(this, Component.translatable("block.ae2lt.overload_processing_factory"));
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();

        this.autoExportButton.setState(menu.isAutoExportEnabled());
        this.configureOutputButton.setVisibility(menu.isAutoExportEnabled());
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean handled) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (inputFluidWidget != null && inputFluidWidget.isMouseOver(mouseX, mouseY)
                && inputFluidWidget.handleClick(button)) {
            return true;
        }
        if (outputFluidWidget != null && outputFluidWidget.isMouseOver(mouseX, mouseY)
                && outputFluidWidget.handleClick(button)) {
            return true;
        }
        return super.mouseClicked(event, handled);
    }

    @Override
    public void extractSlot(GuiGraphicsExtractor guiGraphics, Slot slot, int mouseX, int mouseY) {
        super.extractSlot(guiGraphics, slot, mouseX, mouseY);
        LargeStackCountRenderer.renderSlotCount(guiGraphics, font, slot);
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        LargeStackCountRenderer.appendCountTooltip(lines, hoveredSlot);
        return lines;
    }
}
