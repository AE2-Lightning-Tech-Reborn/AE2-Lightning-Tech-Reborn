package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.LightningSimulationChamberBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.machine.lightningchamber.LightningSimulationChamberInventory;
import com.moakiee.ae2lt.machine.lightningchamber.recipe.LightningSimulationRecipeService;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeOutputPage;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Lightning Simulation Chamber GUI on LDLib's native menu; layout from {@code /screens/lightning_simulation_room.json}. */
public final class LightningSimulationUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_simulation_room.png");
    private static final ResourceLocation OUTPUT_BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_simulation_output_config.png");

    private LightningSimulationUi() {
    }

    public static ModularUI create(LightningSimulationChamberBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 178)
                .style("/screens/lightning_simulation_room.json")
                .outlinedSlotHover()
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var derived = new Derived(host);
        var stored = ui.syncLong(() -> host.getEnergyStorage().getStoredEnergyLong());
        var consumed = ui.syncLong(host::getConsumedEnergy);
        var total = ui.syncLong(() -> host.getLockedRecipe().map(recipe -> recipe.totalEnergy()).orElse(0L));
        var working = ui.syncBoolean(host::isWorking);
        var highVoltage = ui.syncLong(host::getAvailableHighVoltage);
        var extremeHighVoltage = ui.syncLong(host::getAvailableExtremeHighVoltage);
        var tier = ui.syncInt(() -> derived.get().tierOrdinal);
        var cost = ui.syncInt(() -> derived.get().cost);
        var matrix = ui.syncBoolean(() -> derived.get().matrixInstalled);
        var substitution = ui.syncBoolean(() -> derived.get().substitution);
        var equivalent = ui.syncLong(() -> derived.get().equivalentHighVoltageCost);

        // Same creation order as the AE2 menu: inputs, catalyst, output, upgrades, then the player's slots.
        var inventory = host.getInventory();
        for (int i = 0; i < 3; i++) {
            ui.machineStackSlot("MACHINE_INPUT", i, inventory, LightningSimulationChamberInventory.SLOT_INPUT_0 + i, null);
        }
        ui.machineStackSlot("AE2LT_LIGHTNING_SIMULATION_CATALYST", inventory,
                LightningSimulationChamberInventory.SLOT_CATALYST, Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX)
                .slotStyle(style -> style.acceptQuickMove(false));
        ui.machineStackSlot("MACHINE_OUTPUT", inventory, LightningSimulationChamberInventory.SLOT_OUTPUT, null);
        var upgrades = host.getUpgrades();
        ui.upgrades(InternalInventoryHandler.of(upgrades), upgrades.size(),
                () -> LightningMachineUi.upgradeTooltip(host));
        ui.toolbox(false);
        ui.playerInventory();

        LightningMachineUi.outputControls(ui, player, "ae2lt.gui.lightning_simulation",
                host::transferInputsToOutput, host::isAutoExportEnabled, host::setAutoExportEnabled,
                new NativeOutputPage.Config(host, host::getAllowedOutputs, host::updateOutputSides,
                        "/screens/lightning_simulation_output_config.json", OUTPUT_BACKGROUND,
                        "ae2lt.gui.lightning_simulation.output_side.clear", "ae2lt.gui.lightning_simulation.output_side",
                        Component.translatable("block.ae2lt.lightning_simulation_room")));

        ui.gauge("processArea", images -> MachineGauges.stagedConvergingProgress(images.apply("processOverlay"),
                () -> LightningMachineUi.progress(consumed.get(), total.get()), 20));
        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"), stored::get,
                () -> (long) LightningSimulationChamberBlockEntity.ENERGY_CAPACITY,
                "ae2lt.gui.lightning_simulation.energy.tooltip"));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                LightningStatusLines.status(working.get()),
                LightningStatusLines.progress(LightningMachineUi.progress(consumed.get(), total.get())),
                LightningStatusLines.energy(stored.get(), LightningSimulationChamberBlockEntity.ENERGY_CAPACITY),
                LightningStatusLines.highVoltage(highVoltage.get()),
                LightningStatusLines.extremeHighVoltage(extremeHighVoltage.get()),
                Component.translatable("ae2lt.gui.lightning_simulation.matrix.label",
                        Component.translatable(matrix.get()
                                ? "ae2lt.gui.lightning_simulation.matrix.installed"
                                : "ae2lt.gui.lightning_simulation.matrix.missing")),
                demandMessage(tier.get(), cost.get()),
                substitutionMessage(tier.get(), cost.get(), matrix.get(), substitution.get(), equivalent.get()))));

        return ui.build();
    }

    private static Component demandMessage(int tierOrdinal, int cost) {
        if (tierOrdinal < 0 || cost <= 0) {
            return Component.translatable("ae2lt.gui.lightning_simulation.demand.none");
        }
        return Component.translatable("ae2lt.gui.lightning_simulation.demand", cost,
                Component.translatable(LightningKey.Tier.fromOrdinal(tierOrdinal)
                        == LightningKey.Tier.EXTREME_HIGH_VOLTAGE
                        ? "ae2lt.gui.lightning_simulation.tier.extreme_high_voltage"
                        : "ae2lt.gui.lightning_simulation.tier.high_voltage"));
    }

    private static Component substitutionMessage(int tierOrdinal, int cost, boolean matrixInstalled,
            boolean active, long equivalentCost) {
        if (tierOrdinal < 0 || cost <= 0) {
            return Component.translatable("ae2lt.gui.lightning_simulation.substitution.none");
        }
        if (active) {
            return Component.translatable("ae2lt.gui.lightning_simulation.substitution.active", equivalentCost);
        }
        if (matrixInstalled && LightningKey.Tier.fromOrdinal(tierOrdinal) == LightningKey.Tier.EXTREME_HIGH_VOLTAGE) {
            return Component.translatable("ae2lt.gui.lightning_simulation.substitution.available", equivalentCost);
        }
        return Component.translatable("ae2lt.gui.lightning_simulation.substitution.inactive");
    }

    /**
     * The recipe-dependent values the AE2 menu computed in broadcastChanges, recomputed at most once per game
     * tick however many synchronised values read them.
     */
    private static final class Derived {
        private final LightningSimulationChamberBlockEntity host;
        private long computedAt = Long.MIN_VALUE;
        int tierOrdinal = -1;
        int cost;
        boolean matrixInstalled;
        boolean substitution;
        long equivalentHighVoltageCost;

        Derived(LightningSimulationChamberBlockEntity host) {
            this.host = host;
        }

        Derived get() {
            long now = host.getLevel() == null ? 0L : host.getLevel().getGameTime();
            if (now != computedAt) {
                computedAt = now;
                compute();
            }
            return this;
        }

        private void compute() {
            matrixInstalled = host.hasLightningCollapseMatrix();
            var lockedRecipe = host.getLockedRecipe().orElse(null);
            var processable = lockedRecipe == null
                    ? host.findProcessableRecipe().map(candidate -> candidate.recipe().value()).orElse(null)
                    : null;
            if (lockedRecipe != null) {
                tierOrdinal = lockedRecipe.lightningTier().ordinal();
                cost = lockedRecipe.lightningCost();
            } else if (processable != null) {
                tierOrdinal = processable.lightningTier().ordinal();
                cost = processable.lightningCost();
            } else {
                tierOrdinal = -1;
                cost = 0;
            }
            if (tierOrdinal >= 0 && cost > 0) {
                var tier = LightningKey.Tier.fromOrdinal(tierOrdinal);
                var plan = LightningSimulationRecipeService.resolveLightningConsumption(host.getInventory(), tier,
                        cost, host.getAvailableHighVoltage(), host.getAvailableExtremeHighVoltage());
                substitution = plan
                        .map(LightningSimulationRecipeService.LightningConsumptionPlan::matrixSubstitution)
                        .orElse(false);
                equivalentHighVoltageCost = LightningSimulationRecipeService.getEquivalentHighVoltageCost(tier, cost);
            } else {
                substitution = false;
                equivalentHighVoltageCost = 0L;
            }
        }
    }
}
