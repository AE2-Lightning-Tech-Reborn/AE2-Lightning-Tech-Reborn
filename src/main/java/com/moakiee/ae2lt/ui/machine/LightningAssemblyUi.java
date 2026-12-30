package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.LightningAssemblyChamberBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.machine.lightningassembly.LightningAssemblyChamberInventory;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeOutputPage;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Lightning Assembly Chamber GUI on LDLib's native menu; layout from {@code /screens/lightning_assembly_chamber.json}. */
public final class LightningAssemblyUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_assembly_chamber.png");
    private static final ResourceLocation OUTPUT_BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_assembly_output_config.png");

    private LightningAssemblyUi() {
    }

    public static ModularUI create(LightningAssemblyChamberBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 198)
                .style("/screens/lightning_assembly_chamber.json")
                .outlinedSlotHover()
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var stored = ui.syncLong(() -> host.getEnergyStorage().getStoredEnergyLong());
        var consumed = ui.syncLong(host::getConsumedEnergy);
        var total = ui.syncLong(() -> host.getLockedRecipe().map(recipe -> recipe.totalEnergy()).orElse(0L));
        var working = ui.syncBoolean(host::isWorking);
        var highVoltage = ui.syncLong(host::getAvailableHighVoltage);
        var extremeHighVoltage = ui.syncLong(host::getAvailableExtremeHighVoltage);

        // Same creation order as the AE2 menu: inputs, catalyst, output, upgrades, then the player's slots.
        var inventory = host.getInventory();
        for (int i = 0; i < 9; i++) {
            ui.machineStackSlot("AE2LT_LIGHTNING_ASSEMBLY_INPUT_" + i, inventory,
                    LightningAssemblyChamberInventory.SLOT_INPUT_0 + i, null);
        }
        ui.machineStackSlot("AE2LT_LIGHTNING_ASSEMBLY_CATALYST", inventory,
                LightningAssemblyChamberInventory.SLOT_CATALYST, Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX)
                .slotStyle(style -> style.acceptQuickMove(false));
        ui.machineStackSlot("MACHINE_OUTPUT", inventory, LightningAssemblyChamberInventory.SLOT_OUTPUT, null);
        var upgrades = host.getUpgrades();
        ui.upgrades(InternalInventoryHandler.of(upgrades), upgrades.size(),
                () -> LightningMachineUi.upgradeTooltip(host));
        ui.toolbox(false);
        ui.playerInventory();

        LightningMachineUi.outputControls(ui, player, "ae2lt.gui.lightning_assembly",
                host::transferInputsToOutput, host::isAutoExportEnabled, host::setAutoExportEnabled,
                new NativeOutputPage.Config(host, host::getAllowedOutputs, host::updateOutputSides,
                        "/screens/lightning_assembly_output_config.json", OUTPUT_BACKGROUND,
                        "ae2lt.gui.lightning_assembly.output_side.clear", "ae2lt.gui.lightning_simulation.output_side",
                        Component.translatable("block.ae2lt.lightning_assembly_chamber")));

        ui.gauge("processArea", images -> MachineGauges.horizontalProgress(images.apply("processOverlay"),
                () -> LightningMachineUi.progress(consumed.get(), total.get()), true));
        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"), stored::get,
                () -> (long) LightningAssemblyChamberBlockEntity.ENERGY_CAPACITY,
                "ae2lt.gui.lightning_assembly.energy.tooltip"));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                LightningStatusLines.status(working.get()),
                LightningStatusLines.progress(LightningMachineUi.progress(consumed.get(), total.get())),
                LightningStatusLines.energy(stored.get(), LightningAssemblyChamberBlockEntity.ENERGY_CAPACITY),
                LightningStatusLines.highVoltage(highVoltage.get()),
                LightningStatusLines.extremeHighVoltage(extremeHighVoltage.get()))));

        return ui.build();
    }
}
