package com.moakiee.ae2lt.ui.machine;

import appeng.api.upgrades.IUpgradeableObject;
import appeng.api.upgrades.Upgrades;
import appeng.core.localization.GuiText;
import com.moakiee.ae2lt.machine.common.ManualInputTransfer;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import com.moakiee.ae2lt.ui.NativeMachineButtons;
import com.moakiee.ae2lt.ui.NativeOutputPage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** Small helpers shared by the native lightning machine UIs. */
final class LightningMachineUi {
    private LightningMachineUi() {
    }

    /** Keeps the output toolbar order and the cog's synced auto-export visibility together. */
    static void outputControls(MachineUiBuilder ui, Player player, String translationPrefix,
            Supplier<ManualInputTransfer.Result> transfer, BooleanSupplier enabled, Consumer<Boolean> setEnabled,
            NativeOutputPage.Config output) {
        NativeMachineButtons.frequency(ui, player, output.host());
        NativeMachineButtons.inputTransfer(ui, transfer);
        var autoExport = NativeMachineButtons.autoExport(ui, translationPrefix + ".auto_export",
                enabled, () -> setEnabled.accept(!enabled.getAsBoolean()));
        NativeMachineButtons.configureOutput(ui, Component.translatable(translationPrefix + ".configure_output"),
                autoExport::get);
        ui.outputPage(output, 93, 92);
    }

    /** Consumed over total energy as a fraction of one, zero while no recipe is locked. */
    static double progress(long consumed, long total) {
        return total <= 0L ? 0.0D : Math.min(1.0D, (double) consumed / (double) total);
    }

    /** The upgrade panel tooltip: the heading plus every upgrade the machine accepts. */
    static List<Component> upgradeTooltip(IUpgradeableObject machine) {
        var lines = new ArrayList<Component>();
        lines.add(GuiText.CompatibleUpgrades.text());
        lines.addAll(Upgrades.getTooltipLinesForMachine(machine.getUpgrades().getUpgradableItem()));
        return lines;
    }
}
