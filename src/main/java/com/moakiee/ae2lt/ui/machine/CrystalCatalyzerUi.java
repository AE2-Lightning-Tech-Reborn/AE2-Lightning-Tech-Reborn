package com.moakiee.ae2lt.ui.machine;

import appeng.api.config.RedstoneMode;
import appeng.core.definitions.AEItems;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.GuiText;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.machine.crystalcatalyzer.CrystalCatalyzerInventory;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.Mode;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.InternalInventoryHandler;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeFluidTank;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import com.moakiee.ae2lt.ui.NativeOutputPage;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Crystal Catalyzer GUI on LDLib's native menu; layout comes from {@code /screens/crystal_catalyzer.json}. */
public final class CrystalCatalyzerUi {
    private static final ResourceLocation ATLAS = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/crystal_catalyzer.png");
    private static final ResourceLocation OUTPUT_BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/lightning_simulation_output_config.png");

    private CrystalCatalyzerUi() {
    }

    public static ModularUI create(CrystalCatalyzerBlockEntity host, Player player) {
        boolean energyFree = host.getCatalyzerSettings().energyFree();
        var ui = new MachineUiBuilder(player, 176, 190)
                .outlinedSlotHover()
                .style("/screens/crystal_catalyzer.json")
                .background(ATLAS, 0, 0)
                .textOverride("dialog_title", () -> host.getBlockState().getBlock().getName());
        ui.guide(host);

        var stored = ui.syncLong(() -> host.getEnergyStorage().getStoredEnergyLong());
        var consumed = ui.syncLong(host::getConsumedEnergy);
        var total = ui.syncLong(() -> host.getLockedRecipe().map(recipe -> recipe.totalEnergy()).orElse(0L));
        var working = ui.syncBoolean(host::isWorking);
        var mode = ui.syncInt(() -> host.getMode().ordinal());
        var highVoltage = ui.syncLong(host::getAvailableHighVoltage);
        var extremeHighVoltage = ui.syncLong(host::getAvailableExtremeHighVoltage);
        var processingTicks = ui.syncInt(host::getProcessingTicksSpent);
        var minimumTicks = ui.syncInt(host::getMinimumProcessTicks);
        var redstoneMode = ui.syncInt(() -> host.getRedstoneControl().getMode().ordinal());
        var redstoneCard = ui.syncBoolean(() -> host.getRedstoneControl().hasCard());
        var redstonePaused = ui.syncBoolean(() -> !host.getRedstoneControl().isEnabled());
        var fluid = NativeFluidTank.synced(ui, host::getFluid);

        // Energy-free variants draw covers over the energy bar and the matrix slot.
        if (energyFree) {
            ui.decoration(ATLAS, 150, 28, 10, 22, 138, 28);
            ui.decoration(ATLAS, 150, 28, 24, 33, 80, 40);
        }

        // Same creation order as the AE2 menu: catalyst, matrix, output, upgrades, then the player's slots.
        var inventory = host.getInventory();
        ui.machineStackSlot("AE2LT_CRYSTAL_CATALYZER_CATALYST", inventory, CrystalCatalyzerInventory.SLOT_CATALYST, null);
        if (!energyFree) {
            ui.machineStackSlot("AE2LT_CRYSTAL_CATALYZER_MATRIX", inventory, CrystalCatalyzerInventory.SLOT_MATRIX,
                    Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX).slotStyle(style -> style.quickMovePriority(1));
        }
        ui.machineStackSlot("MACHINE_OUTPUT", inventory, CrystalCatalyzerInventory.SLOT_OUTPUT, null);
        var upgrades = host.getUpgrades();
        ui.upgrades(InternalInventoryHandler.withSlotLimit(InternalInventoryHandler.of(upgrades), 1), upgrades.size(), () -> List.of(
                GuiText.CompatibleUpgrades.text(), AEItems.REDSTONE_CARD.stack().getHoverName()));
        ui.playerInventory();

        // Left column: redstone, frequency, auto export, output cog, mode.
        ui.toolbarButton(
                () -> LdlibAe2Icons.texture(LdlibMachineButtons.redstoneIcon(redstone(redstoneMode.get()))),
                () -> false,
                backwards -> {
                    if (host.getRedstoneControl().hasCard()) {
                        host.getRedstoneControl().cycleMode(backwards);
                    }
                },
                () -> List.of(ButtonToolTips.RedstoneMode.text(),
                        LdlibMachineButtons.redstoneDescription(redstone(redstoneMode.get())).text()),
                redstoneCard::get);
        NativeMachineButtons.frequency(ui, player, host, () -> !energyFree);
        var autoExport = NativeMachineButtons.autoExport(ui, "ae2lt.gui.crystal_catalyzer.auto_export",
                host::isAutoExportEnabled, () -> host.setAutoExportEnabled(!host.isAutoExportEnabled()));
        NativeMachineButtons.configureOutput(ui,
                Component.translatable("ae2lt.gui.crystal_catalyzer.configure_output"), autoExport::get);
        IGuiTexture[] glyphs = new IGuiTexture[2];
        ui.toolbarButton(
                () -> {
                    if (glyphs[0] == null) {
                        glyphs[0] = LdlibToolbarButton.glyph("catalyzer_crystal_mode");
                        glyphs[1] = LdlibToolbarButton.glyph("catalyzer_dust_mode");
                    }
                    return glyphs[dust(mode.get()) ? 1 : 0];
                }, () -> false, backwards -> host.cycleMode(),
                () -> List.of(
                        Component.translatable("ae2lt.gui.crystal_catalyzer.mode.title"),
                        Component.translatable(dust(mode.get())
                                ? "ae2lt.gui.crystal_catalyzer.mode.dust"
                                : "ae2lt.gui.crystal_catalyzer.mode.crystal"),
                        Component.translatable(dust(mode.get())
                                ? "ae2lt.gui.crystal_catalyzer.mode.tooltip.dust"
                                : "ae2lt.gui.crystal_catalyzer.mode.tooltip.crystal")),
                () -> !energyFree);

        ui.outputPage(new NativeOutputPage.Config(host, host::getAllowedOutputs, host::updateOutputSides,
                "/screens/crystal_catalyzer_output_config.json", OUTPUT_BACKGROUND,
                "ae2lt.gui.crystal_catalyzer.output_side.clear", "ae2lt.gui.lightning_simulation.output_side",
                Component.translatable("block.ae2lt.crystal_catalyzer")), 93, 92);

        // The fluid tank: one element on both sides with the server click handler, decorated on the client.
        var tank = NativeFluidTank.place(ui, "fluidBar", 16, 53, host::clearFluidTank,
                () -> host.tryExtractFluidToCarried(player), () -> host.tryInsertFluidFromCarried(player));
        NativeFluidTank.decorateWithCrystalTicks(ui, tank, 16, 53, fluid,
                () -> CrystalCatalyzerBlockEntity.FLUID_TANK_CAPACITY_MB,
                "ae2lt.gui.crystal_catalyzer.fluid.tooltip");

        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"), stored::get,
                () -> (long) CrystalCatalyzerBlockEntity.ENERGY_CAPACITY,
                "ae2lt.gui.crystal_catalyzer.energy.tooltip", () -> !energyFree));
        ui.gauge("processArea", images -> MachineGauges.horizontalProgress(images.apply("processOverlay"),
                () -> progress(energyFree, processingTicks.get(), minimumTicks.get(), consumed.get(), total.get()), false));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> energyFree
                ? List.of(
                        LightningStatusLines.title(),
                        LightningStatusLines.status(working.get()),
                        LightningStatusLines.progress(progress(true, processingTicks.get(), minimumTicks.get(), consumed.get(), total.get())))
                : List.of(
                        LightningStatusLines.title(),
                        redstonePaused.get()
                                ? Component.translatable("ae2lt.gui.status.label",
                                        Component.translatable("ae2lt.gui.status.redstone_paused"))
                                : LightningStatusLines.status(working.get()),
                        LightningStatusLines.progress(progress(false, processingTicks.get(), minimumTicks.get(), consumed.get(), total.get())),
                        LightningStatusLines.energy(stored.get(), CrystalCatalyzerBlockEntity.ENERGY_CAPACITY),
                        LightningStatusLines.highVoltage(highVoltage.get()),
                        LightningStatusLines.extremeHighVoltage(extremeHighVoltage.get()))));

        return ui.build();
    }

    private static boolean dust(int modeOrdinal) {
        var values = Mode.values();
        return modeOrdinal >= 0 && modeOrdinal < values.length && values[modeOrdinal] == Mode.DUST;
    }

    private static RedstoneMode redstone(int ordinal) {
        var modes = RedstoneMode.values();
        return modes[Math.max(0, Math.min(ordinal, modes.length - 1))];
    }

    private static double progress(boolean energyFree, int ticks, int minTicks, long consumed, long total) {
        double timeProgress = Math.min(1.0D, (double) ticks / Math.max(1, minTicks));
        if (energyFree) {
            return timeProgress;
        }
        return total <= 0L ? 0.0D : Math.min(timeProgress, (double) consumed / (double) total);
    }
}
