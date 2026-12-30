package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.block.MatrixMultiblockDirectionalBlock;
import com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.logic.compute.ComputeTier;
import com.moakiee.ae2lt.logic.craft.MatrixCoreMode;
import com.moakiee.ae2lt.logic.craft.MatrixCraftingMath;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanIssue;
import com.moakiee.ae2lt.logic.craft.migration.PatternMigrationSnapshot;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.ui.machine.MultiblockControllerUi.Metric;
import com.moakiee.ae2lt.ui.machine.MultiblockControllerUi.View;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;

/** Native LDLib controller UI for the Matter Warping Matrix. */
public final class MatrixControllerUi {
    private MatrixControllerUi() {
    }

    public static ModularUI create(MatrixControllerBlockEntity host, Player player) {
        var status = new Tag[1];
        var ui = MultiblockControllerUi.create(player, host.getBlockState().getBlock().getName(),
                "matrix_controller", 4, () -> view(status[0]));
        var syncedStatus = ui.syncTag(() -> writeStatus(host));
        ui.onFrame(() -> status[0] = syncedStatus.get());

        MultiblockControllerUi.sideButton(ui, "autoBuild", -18, 0, () -> "quick_build",
                host::autoBuild, () -> List.of(
                        Component.translatable("ae2lt.multiblock.gui.auto_build"),
                        Component.translatable("ae2lt.multiblock.gui.auto_build_hint")
                                .withStyle(ChatFormatting.GRAY)));
        MultiblockControllerUi.previewButton(ui, "structurePreview", -18, 22, host.getBlockPos(),
                Direction.EAST, MatrixMultiblockDirectionalBlock.FACING,
                MultiblockStructureRecipes::matrix, host::autoBuild);
        MultiblockControllerUi.sideButton(ui, "structureScan", -18, 44, () -> "structure_scan",
                host::diagnose, () -> List.of(
                        Component.translatable("ae2lt.multiblock.gui.scan"),
                        Component.translatable("ae2lt.multiblock.gui.scan_hint")
                                .withStyle(ChatFormatting.GRAY)));
        MultiblockControllerUi.sideButton(ui, "upgradePatternStorage", -18, 66, () -> "pattern_storage_upgrade",
                host::upgradePatternStorage, () -> List.of(Component.translatable("ae2lt.matrix.gui.upgrade")));
        var snapshot = MatrixMigrationUi.install(ui, () -> host, -18, 88, 16, 206, 154);

        var modular = ui.build();
        if (ui.isClient()) {
            MatrixMigrationUi.registerClientSnapshot(modular, snapshot);
        }
        return modular;
    }

    /** Current client-side migration snapshot of an open controller UI, or {@link PatternMigrationSnapshot#IDLE}. */
    public static PatternMigrationSnapshot clientMigrationSnapshot(ModularUI ui) {
        return MatrixMigrationUi.clientSnapshot(ui);
    }

    private static CompoundTag writeStatus(MatrixControllerBlockEntity host) {
        var profile = host.getCraftingProfile();
        var limiter = host.getLimiterSnapshot();
        var tag = new CompoundTag();
        tag.putBoolean("formed", host.isFormed());
        tag.putInt("mode", profile.mode().ordinal());
        tag.putInt("issue", host.getPrimaryIssueOrdinal());
        tag.putInt("storages", host.getPatternStorageCount());
        tag.putInt("slots", host.getPatternSlotCount());
        tag.putDouble("heat", limiter.normalizedHeat());
        tag.putDouble("efficiency", limiter.efficiencyFactor());
        tag.putLong("ops", limiter.operationsPerTick());
        return tag;
    }

    private static View view(Tag raw) {
        var tag = raw instanceof CompoundTag c ? c : new CompoundTag();
        var modes = MatrixCoreMode.values();
        int modeOrdinal = tag.getInt("mode");
        var mode = modeOrdinal >= 0 && modeOrdinal < modes.length ? modes[modeOrdinal] : MatrixCoreMode.NONE;
        var tier = switch (mode) {
            case STABLE -> ComputeTier.BASELINE;
            case QUANTUM -> ComputeTier.QUANTUM;
            case OVERLOAD -> ComputeTier.OVERLOAD;
            case MULTIDIMENSIONAL -> ComputeTier.MULTIDIMENSIONAL;
            default -> null;
        };
        var core = switch (mode) {
            case STABLE -> ModBlocks.MATTER_WARPING_MATRIX_STABLE_MAIN_CORE.get();
            case QUANTUM -> ModBlocks.MATTER_WARPING_MATRIX_QUANTUM_MAIN_CORE.get();
            case OVERLOAD -> ModBlocks.MATTER_WARPING_MATRIX_OVERLOAD_MAIN_CORE.get();
            case MULTIDIMENSIONAL -> ModBlocks.MATTER_WARPING_MATRIX_MULTIDIMENSIONAL_MAIN_CORE.get();
            default -> null;
        };
        boolean formed = tag.getBoolean("formed");
        double heat = tag.getDouble("heat");
        boolean overload = mode == MatrixCoreMode.OVERLOAD;
        boolean multidimensional = mode == MatrixCoreMode.MULTIDIMENSIONAL;
        int heatColor = multidimensional ? MultiblockControllerUi.BLUE : overload
                ? (heat < 0.42 ? MultiblockControllerUi.BLUE : heat > 0.58 ? MultiblockControllerUi.RED
                        : MultiblockControllerUi.GREEN)
                : (heat < 0.35 ? MultiblockControllerUi.GREEN : heat < 0.70 ? MultiblockControllerUi.AMBER
                        : MultiblockControllerUi.RED);
        boolean warning = !multidimensional && (heatColor == MultiblockControllerUi.RED
                || heatColor == MultiblockControllerUi.AMBER || overload && heatColor == MultiblockControllerUi.BLUE);
        var modeName = Component.translatable("ae2lt.matrix.mode." + mode.name().toLowerCase(Locale.ROOT));
        if (!formed || tier == null) {
            return new View(tier, core, modeName, formed, warning, issueText(tag.getInt("issue")),
                    List.of(), null, null, 195);
        }
        String heatState = switch (heatColor) {
            case MultiblockControllerUi.BLUE -> "heat_cold";
            case MultiblockControllerUi.RED -> "heat_hot";
            case MultiblockControllerUi.AMBER -> "heat_warm";
            default -> overload ? "heat_sweet" : "heat_good";
        };
        String heatValue = multidimensional ? Component.translatable("ae2lt.matrix.gui.heat_ignored").getString()
                : MultiblockControllerUi.percent(heat) + " · "
                        + Component.translatable("ae2lt.matrix.gui." + heatState).getString();
        double efficiency = tag.getDouble("efficiency");
        long cap = switch (tier) {
            case BASELINE -> MatrixCraftingMath.STABLE_OPERATION_CAP;
            case QUANTUM -> MatrixCraftingMath.QUANTUM_OPERATION_CAP;
            default -> tier.copyCap();
        };
        long ops = tag.getLong("ops");
        String throughput = multidimensional ? "∞ op/t"
                : MultiblockControllerUi.formatCount(ops) + " / " + MultiblockControllerUi.formatCount(cap) + " op/t";
        var metrics = List.of(
                new Metric("ae2lt.matrix.gui.label_heat", heatValue, multidimensional ? 0 : heat, heatColor),
                new Metric("ae2lt.matrix.gui.label_efficiency", MultiblockControllerUi.percent(efficiency),
                        efficiency, MultiblockControllerUi.GREEN),
                new Metric("ae2lt.matrix.gui.label_throughput", throughput,
                        multidimensional ? Double.POSITIVE_INFINITY : (double) ops / cap,
                        MultiblockControllerUi.BLUE));
        String patterns = Component.translatable("ae2lt.matrix.gui.label_patterns").getString() + ": "
                + Component.translatable("ae2lt.matrix.gui.value_patterns",
                        MultiblockControllerUi.formatCount(tag.getInt("storages")),
                        MultiblockControllerUi.formatCount(tag.getInt("slots"))).getString();
        return new View(tier, core, modeName, true, warning, null, metrics,
                overload ? new double[] {0.42, 0.58} : null, patterns, 195);
    }

    private static Component issueText(int ordinal) {
        var values = MatrixMultiblockScanIssue.values();
        String name = ordinal >= 0 && ordinal < values.length
                ? values[ordinal].name().toLowerCase(Locale.ROOT) : "unknown";
        return Component.translatable("ae2lt.matrix.issue." + name);
    }
}
