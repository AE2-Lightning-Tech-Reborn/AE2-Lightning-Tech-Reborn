package com.moakiee.ae2lt.client.machine;

import com.moakiee.ae2lt.client.frequency.FrequencyBindingClient;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.client.gui.style.ScreenStyle;

import com.moakiee.ae2lt.client.gui.LargeStackCountRenderer;
import com.moakiee.ae2lt.client.gui.LightningStatusIconWidget;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.widgets.MachineEnergyBar;
import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilMode;
import com.moakiee.ae2lt.menu.TeslaCoilMenu;

public class TeslaCoilScreen extends RedstoneMachineScreen<TeslaCoilMenu> {
    private final MachineEnergyBar energyBar;
    private final TextureToggleButton modeButton;

    public TeslaCoilScreen(TeslaCoilMenu menu, Inventory playerInventory, Component title, ScreenStyle style) {
        super(menu, playerInventory, title, style);

        addToLeftToolbar(FrequencyBindingClient.createToolbarButton(menu));

        this.energyBar = new MachineEnergyBar(
                menu::getStoredEnergy,
                menu::getEnergyCapacity,
                style.getImage("energyBar"),
                "ae2lt.gui.tesla_coil.energy.tooltip");
        widgets.add("energyBar", energyBar);

        widgets.add("lightningStatus", new LightningStatusIconWidget(() -> {
            var lines = new ArrayList<Component>();
            lines.add(LightningStatusLines.title());
            lines.add(menu.getStatusMessage());
            lines.add(LightningStatusLines.progress(menu.getProgress()));
            lines.add(LightningStatusLines.energy(menu.getStoredEnergy(), menu.getEnergyCapacity()));
            if (menu.getHighVoltageAvailable() >= 0) {
                lines.add(LightningStatusLines.highVoltage(menu.getHighVoltageAvailable()));
            }
            lines.add(LightningStatusLines.extremeHighVoltage(menu.getExtremeHighVoltageAvailable()));
            lines.add(menu.getBatchMessage());
            lines.add(menu.getMatrixMessage());
            return lines;
        }));

        this.modeButton = new TextureToggleButton(
                TextureToggleButton.ButtonType.TESLA_COIL_MODE, btn -> menu.clientCycleMode());
        this.modeButton.setTooltipOff(List.of(
                Component.translatable("ae2lt.gui.tesla_coil.mode.button",
                        Component.translatable("ae2lt.gui.tesla_coil.mode.high_voltage")),
                Component.translatable("ae2lt.gui.tesla_coil.mode.click_to_switch",
                        Component.translatable("ae2lt.gui.tesla_coil.mode.extreme_high_voltage"))));
        this.modeButton.setTooltipOn(List.of(
                Component.translatable("ae2lt.gui.tesla_coil.mode.button",
                        Component.translatable("ae2lt.gui.tesla_coil.mode.extreme_high_voltage")),
                Component.translatable("ae2lt.gui.tesla_coil.mode.click_to_switch",
                        Component.translatable("ae2lt.gui.tesla_coil.mode.high_voltage"))));
        addToLeftToolbar(this.modeButton);
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();

        modeButton.setState(menu.getMode() == TeslaCoilMode.EXTREME_HIGH_VOLTAGE);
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
