package com.moakiee.ae2lt.ui.machine;

import appeng.api.config.RedstoneMode;
import appeng.core.definitions.AEItems;
import appeng.core.localization.ButtonToolTips;
import appeng.core.localization.GuiText;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.client.gui.LightningStatusLines;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.MachineGauges;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilInventory;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilMode;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilStatus;
import com.moakiee.ae2lt.menu.Ae2ltSlotBackgrounds;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** The Tesla Coil GUI on LDLib's native menu; layout comes from {@code /screens/tesla_coil.json}. */
public final class TeslaCoilUi {
    private static final ResourceLocation BACKGROUND = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/tesla_coil.png");

    private TeslaCoilUi() {
    }

    public static ModularUI create(TeslaCoilBlockEntity host, Player player) {
        var ui = new MachineUiBuilder(player, 176, 178)
                .style("/screens/tesla_coil.json")
                .outlinedSlotHover()
                .background(BACKGROUND, 0, 0);
        ui.guide(host);

        var stored = ui.syncLong(() -> host.getEnergyStorage().getStoredEnergyLong());
        var consumed = ui.syncLong(host::getConsumedEnergy);
        var total = ui.syncLong(() -> host.hasLockedMode() ? host.getCurrentTotalEnergy() : 0L);
        var mode = ui.syncInt(() -> host.getSelectedMode().ordinal());
        var status = ui.syncInt(() -> host.getStatus().ordinal());
        var highVoltage = ui.syncLong(host::getAvailableHighVoltage);
        var extremeHighVoltage = ui.syncLong(host::getAvailableExtremeHighVoltage);
        var matrixInstalled = ui.syncBoolean(host::isMatrixInstalled);
        var redstoneMode = ui.syncInt(() -> host.getRedstoneControl().getMode().ordinal());
        var redstoneCard = ui.syncBoolean(() -> host.getRedstoneControl().hasCard());

        // Same creation order as the AE2 menu: dust, matrix, upgrades, then the player's slots.
        var inventory = host.getInventory();
        ui.machineStackSlot("AE2LT_TESLA_COIL_DUST", inventory, TeslaCoilInventory.SLOT_DUST, null);
        ui.machineStackSlot("AE2LT_TESLA_COIL_MATRIX", inventory, TeslaCoilInventory.SLOT_MATRIX,
                Ae2ltSlotBackgrounds.LIGHTNING_COLLAPSE_MATRIX);
        var upgrades = host.getUpgrades();
        ui.upgrades(com.moakiee.ae2lt.ui.InternalInventoryHandler.withSlotLimit(
                com.moakiee.ae2lt.ui.InternalInventoryHandler.of(upgrades), 1), upgrades.size(), () -> List.of(
                GuiText.CompatibleUpgrades.text(), AEItems.REDSTONE_CARD.stack().getHoverName()));
        ui.playerInventory();

        // Left column: redstone, frequency, mode.
        ui.toolbarButton(
                () -> LdlibAe2Icons.texture(LdlibMachineButtons.redstoneIcon(redstoneMode(redstoneMode))),
                () -> false,
                backwards -> {
                    if (host.getRedstoneControl().hasCard()) {
                        host.getRedstoneControl().cycleMode(backwards);
                    }
                },
                () -> List.of(ButtonToolTips.RedstoneMode.text(),
                        LdlibMachineButtons.redstoneDescription(redstoneMode(redstoneMode)).text()),
                redstoneCard::get);
        NativeMachineButtons.frequency(ui, player, host);
        ui.toolbarButton(
                () -> modeGlyph(mode.get()), () -> extreme(mode.get()),
                backwards -> host.cycleMode(),
                () -> {
                    boolean extreme = extreme(mode.get());
                    var current = Component.translatable("ae2lt.gui.tesla_coil.mode."
                            + (extreme ? "extreme_high_voltage" : "high_voltage"));
                    var next = Component.translatable("ae2lt.gui.tesla_coil.mode."
                            + (extreme ? "high_voltage" : "extreme_high_voltage"));
                    return List.of(
                            Component.translatable("ae2lt.gui.tesla_coil.mode.button", current),
                            Component.translatable("ae2lt.gui.tesla_coil.mode.click_to_switch", next));
                }, () -> true);

        ui.gauge("energyBar", images -> MachineGauges.energyBar(images.apply("energyBar"),
                stored::get, () -> TeslaCoilBlockEntity.ENERGY_CAPACITY,
                "ae2lt.gui.tesla_coil.energy.tooltip"));
        ui.gauge("lightningStatus", images -> MachineGauges.statusIcon(() -> List.of(
                LightningStatusLines.title(),
                Component.translatable("ae2lt.gui.tesla_coil.status.label",
                        Component.translatable(TeslaCoilStatus.fromOrdinal(status.get()).translationKey())),
                LightningStatusLines.progress(progress(consumed.get(), total.get())),
                LightningStatusLines.energy(stored.get(), TeslaCoilBlockEntity.ENERGY_CAPACITY),
                LightningStatusLines.highVoltage(highVoltage.get()),
                LightningStatusLines.extremeHighVoltage(extremeHighVoltage.get()),
                Component.translatable("ae2lt.gui.tesla_coil.matrix.label",
                        Component.translatable(matrixInstalled.get()
                                ? "ae2lt.gui.tesla_coil.matrix.installed"
                                : "ae2lt.gui.tesla_coil.matrix.missing")))));

        return ui.build();
    }

    private static RedstoneMode redstoneMode(com.moakiee.ae2lt.ui.SyncedValue<Integer> value) {
        var modes = RedstoneMode.values();
        return modes[Math.max(0, Math.min(value.get(), modes.length - 1))];
    }

    private static boolean extreme(int modeOrdinal) {
        return TeslaCoilMode.fromOrdinal(modeOrdinal) == TeslaCoilMode.EXTREME_HIGH_VOLTAGE;
    }

    private static IGuiTexture modeGlyph(int modeOrdinal) {
        return LdlibToolbarButton.glyph(extreme(modeOrdinal) ? "lightning_high_voltage" : "lightning");
    }

    private static double progress(long consumed, long total) {
        return total <= 0L ? 0.0D : Math.min(1.0D, (double) consumed / (double) total);
    }
}
