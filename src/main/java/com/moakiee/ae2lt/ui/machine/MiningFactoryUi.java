package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.MiningFactoryBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.machine.miningfactory.MiningFactoryInventory;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeOutputPage;
import java.util.List;
import java.util.Locale;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Mining Factory GUI on LDLib's native menu; layout comes from {@code /screens/mining_factory.json}. */
public final class MiningFactoryUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/mining_factory.png");
    private static final ResourceLocation OUTPUT_BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_simulation_output_config.png");

    private MiningFactoryUi() {
    }

    public static ModularUI create(MiningFactoryBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 183)
                .style("/screens/mining_factory.json")
                .outlinedSlotHover()
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var energy = ui.syncInt(() -> host.getEnergyStorage().getEnergyStored());
        var status = ui.syncInt(() -> host.getStatus().ordinal());
        var parallel = ui.syncInt(host::getInstalledParallelCapacity);
        var progressTicks = ui.syncInt(host::getProgressTicks);
        var lightning = ui.syncLong(host::getAvailableLightning);

        // Same creation order as the AE2 menu: block input, tool, outputs, matrix, then the player's slots.
        var inventory = host.getInventory();
        var input = ui.machineStackSlot("MACHINE_INPUT", inventory, MiningFactoryInventory.INPUT,
                Ae2ltSlotBackgrounds.MINING_BLOCK);
        ui.tooltip(input, () -> input.getValue().isEmpty()
                ? List.of(Component.translatable("gui.ae2lt.mining_factory.status.idle")) : List.of());
        var tool = ui.machineStackSlot("CONFIG", inventory, MiningFactoryInventory.TOOL, Ae2ltSlotBackgrounds.MINING_TOOL);
        tool.slotStyle(style -> style.quickMovePriority(1));
        ui.tooltip(tool, () -> tool.getValue().isEmpty()
                ? List.of(Component.translatable("gui.ae2lt.mining_factory.status.tool")) : List.of());
        for (int i = 0; i < MiningFactoryInventory.OUTPUT_COUNT; i++) {
            ui.machineStackSlot("MACHINE_OUTPUT", i, inventory, MiningFactoryInventory.OUTPUT + i, null);
        }
        ui.machineStackSlot("AE2LT_OVERLOAD_FACTORY_MATRIX", inventory, MiningFactoryInventory.MATRIX,
                Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX).slotStyle(style -> style.quickMovePriority(2));
        ui.playerInventory();

        LightningMachineUi.outputControls(ui, player, "ae2lt.gui.overload_factory",
                host::transferInputsToOutput, host::isAutoExportEnabled, host::setAutoExportEnabled,
                new NativeOutputPage.Config(host, host::getAllowedOutputs, host::updateOutputSides,
                        "/screens/overload_processing_output_config.json", OUTPUT_BACKGROUND,
                        "ae2lt.gui.overload_factory.output_side.clear", "ae2lt.gui.overload_factory.output_side",
                        Component.translatable("block.ae2lt.mining_factory")));

        ui.gauge("miningArea", images -> MachineGauges.verticalProgress(images.apply("miningOverlay"),
                () -> progress(progressTicks.get())));
        ui.gauge("processArea", images -> MachineGauges.horizontalProgress(images.apply("processOverlay"),
                () -> progress(progressTicks.get()), true));
        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"),
                () -> (long) energy.get(), () -> (long) MiningFactoryBlockEntity.ENERGY_CAPACITY,
                "ae2lt.gui.overload_factory.energy.tooltip"));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                Component.translatable("ae2lt.gui.status.label", statusText(status.get())),
                LightningStatusLines.progress(progress(progressTicks.get())),
                Component.translatable("gui.ae2lt.mining_factory.parallel", parallel.get()),
                Component.translatable("gui.ae2lt.mining_factory.lightning", lightning.get()),
                LightningStatusLines.energy(energy.get(), MiningFactoryBlockEntity.ENERGY_CAPACITY))));

        return ui.build();
    }

    private static double progress(int ticks) {
        return (double) ticks / MiningFactoryBlockEntity.PROCESSING_TICKS;
    }

    private static Component statusText(int statusOrdinal) {
        var values = MiningFactoryBlockEntity.Status.values();
        String status = values[Math.clamp(statusOrdinal, 0, values.length - 1)].name().toLowerCase(Locale.ROOT);
        return Component.translatable("gui.ae2lt.mining_factory.status." + status);
    }
}
