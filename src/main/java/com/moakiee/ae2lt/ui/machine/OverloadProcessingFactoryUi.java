package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.OverloadProcessingFactoryBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.machine.overloadfactory.OverloadProcessingFactoryInventory;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeFluidTank;
import com.moakiee.ae2lt.ui.NativeOutputPage;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Overload Processing Factory GUI on LDLib's native menu; layout from {@code /screens/overload_processing_factory.json}. */
public final class OverloadProcessingFactoryUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/overload_processing_factory.png");
    private static final ResourceLocation OUTPUT_BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_simulation_output_config.png");

    private OverloadProcessingFactoryUi() {
    }

    public static ModularUI create(OverloadProcessingFactoryBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 178)
                .outlinedSlotHover()
                .style("/screens/overload_processing_factory.json")
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var stored = ui.syncLong(() -> host.getEnergyStorage().getStoredEnergyLong());
        var consumed = ui.syncLong(host::getConsumedEnergy);
        var total = ui.syncLong(() -> host.getLockedRecipe().map(recipe -> recipe.totalEnergy()).orElse(0L));
        var working = ui.syncBoolean(host::isWorking);
        var highVoltage = ui.syncLong(host::getAvailableHighVoltage);
        var extremeHighVoltage = ui.syncLong(host::getAvailableExtremeHighVoltage);
        var inputFluid = NativeFluidTank.synced(ui, host::getInputFluid);
        var outputFluid = NativeFluidTank.synced(ui, host::getOutputFluid);

        // Same creation order as the AE2 menu: inputs, outputs, matrix, upgrades, then the player's slots.
        var inventory = host.getInventory();
        for (int i = 0; i < OverloadProcessingFactoryInventory.INPUT_SLOT_COUNT; i++) {
            ui.machineStackSlot("AE2LT_OVERLOAD_FACTORY_INPUT_" + i, inventory,
                    OverloadProcessingFactoryInventory.SLOT_INPUT_0 + i, null);
        }
        for (int i = 0; i < OverloadProcessingFactoryInventory.OUTPUT_SLOT_COUNT; i++) {
            ui.machineStackSlot("AE2LT_OVERLOAD_FACTORY_OUTPUT_" + i, inventory,
                    OverloadProcessingFactoryInventory.SLOT_OUTPUT_0 + i, null);
        }
        ui.machineStackSlot("AE2LT_OVERLOAD_FACTORY_MATRIX", inventory, OverloadProcessingFactoryInventory.SLOT_MATRIX,
                Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX)
                .slotStyle(style -> style.quickMovePriority(2));
        var upgrades = host.getUpgrades();
        ui.upgrades(InternalInventoryHandler.of(upgrades), upgrades.size(),
                () -> LightningMachineUi.upgradeTooltip(host));
        ui.toolbox(false);
        ui.playerInventory();

        LightningMachineUi.outputControls(ui, player, "ae2lt.gui.overload_factory",
                host::transferInputsToOutput, host::isAutoExportEnabled, host::setAutoExportEnabled,
                new NativeOutputPage.Config(host, host::getAllowedOutputs, host::updateOutputSides,
                        "/screens/overload_processing_output_config.json", OUTPUT_BACKGROUND,
                        "ae2lt.gui.overload_factory.output_side.clear", "ae2lt.gui.overload_factory.output_side",
                        Component.translatable("block.ae2lt.overload_processing_factory")));

        var inputTank = NativeFluidTank.place(ui, "inputFluidBar", 16, 54, () -> host.clearFluidTank(0),
                () -> host.tryExtractFluidToCarried(player, 0), () -> host.tryInsertFluidFromCarried(player, 0));
        var outputTank = NativeFluidTank.place(ui, "outputFluidBar", 16, 54, () -> host.clearFluidTank(1),
                () -> host.tryExtractFluidToCarried(player, 1), () -> host.tryInsertFluidFromCarried(player, 1));
        NativeFluidTank.decorate(ui, inputTank, 16, 54, inputFluid,
                () -> OverloadProcessingFactoryBlockEntity.INPUT_TANK_CAPACITY,
                "ae2lt.gui.overload_factory.fluid.tooltip");
        NativeFluidTank.decorate(ui, outputTank, 16, 54, outputFluid,
                () -> OverloadProcessingFactoryBlockEntity.OUTPUT_TANK_CAPACITY,
                "ae2lt.gui.overload_factory.fluid.tooltip");

        ui.gauge("processArea", images -> MachineGauges.horizontalProgress(images.apply("processOverlay"),
                () -> LightningMachineUi.progress(consumed.get(), total.get()), true));
        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"), stored::get,
                AE2LTCommonConfig::overloadFactoryEnergyCapacity, "ae2lt.gui.overload_factory.energy.tooltip"));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                LightningStatusLines.status(working.get()),
                LightningStatusLines.progress(LightningMachineUi.progress(consumed.get(), total.get())),
                LightningStatusLines.energy(stored.get(), AE2LTCommonConfig.overloadFactoryEnergyCapacity()),
                LightningStatusLines.highVoltage(highVoltage.get()),
                LightningStatusLines.extremeHighVoltage(extremeHighVoltage.get()))));

        return ui.build();
    }
}
