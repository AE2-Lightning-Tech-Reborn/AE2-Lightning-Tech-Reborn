package com.moakiee.ae2lt.ui.machine;

import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipes;
import com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreCalculator;
import com.moakiee.ae2lt.logic.tianshu.CpuMainCoreTier;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanIssue;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.ui.NativeInterfaceClient;
import com.moakiee.ae2lt.ui.NativeInterfaceSettings;
import com.moakiee.ae2lt.ui.machine.MultiblockControllerUi.Metric;
import com.moakiee.ae2lt.ui.machine.MultiblockControllerUi.View;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.CraftingAlgorithmProviderMenu;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Native LDLib controller UI for the Tianshu Supercomputer, including its in-page priority editor. */
public final class TianshuSupercomputerControllerUi {
    private static final EnumMap<CpuMainCoreTier, Long> STORAGE_LIMITS = new EnumMap<>(CpuMainCoreTier.class);

    private TianshuSupercomputerControllerUi() {
    }

    public static ModularUI create(TianshuSupercomputerControllerBlockEntity host, Player player) {
        var status = new Tag[1];
        var ui = MultiblockControllerUi.create(player, host.getBlockState().getBlock().getName(),
                "tianshu_supercomputer_controller", 22, () -> view(status[0]));
        var syncedStatus = ui.syncTag(() -> writeStatus(host));
        ui.onFrame(() -> status[0] = syncedStatus.get());
        var settings = new NativeInterfaceSettings(ui, host::getPriority, host::setPriority,
                host.getMainMenuIcon().getHoverName());

        MultiblockControllerUi.sideButton(ui, "autoBuild", -18, 0, () -> "quick_build",
                host::autoBuild, () -> List.of(
                        Component.translatable("ae2lt.multiblock.gui.auto_build"),
                        Component.translatable("ae2lt.multiblock.gui.auto_build_hint")
                                .withStyle(ChatFormatting.GRAY)));
        MultiblockControllerUi.sideButton(ui, "algorithmSelection", -18, 22, () -> "algorithm_settings",
                serverPlayer -> openAlgorithmSelection(host, serverPlayer),
                () -> List.of(Component.translatable("ae2lt.tianshu.gui.algorithm_selection")));
        MultiblockControllerUi.previewButton(ui, "structurePreview", -18, 44, host.getBlockPos(),
                Direction.WEST, TianshuSupercomputerControllerBlock.FACING,
                MultiblockStructureRecipes::tianshu, host::autoBuild);
        MultiblockControllerUi.sideButton(ui, "structureScan", -18, 66, () -> "structure_scan",
                host::diagnose, () -> List.of(
                        Component.translatable("ae2lt.multiblock.gui.scan"),
                        Component.translatable("ae2lt.multiblock.gui.scan_hint")
                                .withStyle(ChatFormatting.GRAY)));

        UIElement priority = ui.isClient()
                ? NativeInterfaceClient.priorityTab(Component.translatable("ae2lt.tianshu.gui.cpu_priority"))
                : new UIElement();
        priority.setId("cpuPriority");
        settings.priorityButton(priority);
        ui.place(priority, MultiblockControllerUi.GUI_WIDTH, 0, 20, 20);

        return settings.build();
    }

    private static void openAlgorithmSelection(TianshuSupercomputerControllerBlockEntity controller,
            ServerPlayer player) {
        var portPos = controller.getPortPos();
        if (portPos != null
                && player.level().getBlockEntity(portPos) instanceof TianshuSupercomputerPortBlockEntity port
                && port.getController() == controller) {
            MenuOpener.open(CraftingAlgorithmProviderMenu.TYPE, player, MenuLocators.forBlockEntity(port));
        } else {
            player.displayClientMessage(Component.translatable("ae2lt.gui.error.rejected")
                    .withStyle(ChatFormatting.RED), true);
        }
    }

    private static CompoundTag writeStatus(TianshuSupercomputerControllerBlockEntity host) {
        var profile = host.getCoreProfile();
        var tag = new CompoundTag();
        tag.putBoolean("formed", host.isFormed());
        tag.putInt("tier", profile.mainCore() == null ? -1 : profile.mainCore().ordinal());
        tag.putInt("patternStorages", host.getFunctionProfile().closedLoopPatternStorageCount());
        tag.putInt("seedStorages", host.getFunctionProfile().closedLoopSeedStorageCount());
        tag.putLong("storage", profile.storageBytes());
        tag.putInt("dispatches", profile.parallelism());
        tag.putLong("copies", profile.maxCopiesPerTick());
        tag.putBoolean("capped", profile.parallelCapped());
        tag.putInt("issue", host.getPrimaryIssueOrdinal());
        return tag;
    }

    private static View view(Tag raw) {
        var tag = raw instanceof CompoundTag c ? c : new CompoundTag();
        int tierIndex = tag.contains("tier") ? tag.getInt("tier") : -1;
        var tiers = CpuMainCoreTier.values();
        var tier = tierIndex >= 0 && tierIndex < tiers.length ? tiers[tierIndex] : null;
        var core = switch (tier) {
            case null -> null;
            case BASELINE -> ModBlocks.BASELINE_SUPERCOMPUTING_UNIT.get();
            case QUANTUM -> ModBlocks.QUANTUM_SUPERCOMPUTING_UNIT.get();
            case OVERLOAD -> ModBlocks.OVERLOAD_SUPERCOMPUTING_UNIT.get();
            case MULTIDIMENSIONAL -> ModBlocks.MULTIDIMENSIONAL_SUPERCOMPUTING_UNIT.get();
        };
        boolean formed = tag.getBoolean("formed");
        boolean capped = tag.getBoolean("capped");
        var computeTier = tier == null ? null : tier.computeTier();
        var tierName = tier == null ? Component.literal("—")
                : Component.translatable("ae2lt.tianshu.tier." + tier.name().toLowerCase(Locale.ROOT));
        if (!formed || tier == null) {
            return new View(computeTier, core, tierName, formed, capped, issueText(tag.getInt("issue")),
                    List.of(), null, null, 195);
        }
        var limits = tier.computeTier();
        long storage = tag.getLong("storage");
        long maxStorage = STORAGE_LIMITS.computeIfAbsent(tier, CpuInternalCoreCalculator::maximumStorage);
        int dispatches = tag.getInt("dispatches");
        long copies = tag.getLong("copies");
        var metrics = List.of(
                new Metric("ae2lt.tianshu.gui.label_storage",
                        limits.multidimensional() ? "∞" : formatStorage(storage) + " / " + formatStorage(maxStorage),
                        limits.multidimensional() ? Double.POSITIVE_INFINITY : (double) storage / maxStorage,
                        MultiblockControllerUi.BLUE),
                new Metric("ae2lt.tianshu.gui.label_dispatches",
                        MultiblockControllerUi.formatCount(dispatches) + " / "
                                + MultiblockControllerUi.formatCount(limits.dispatchCap()) + "/t"
                                + (capped ? Component.translatable("ae2lt.tianshu.gui.capped").getString() : ""),
                        (double) dispatches / limits.dispatchCap(),
                        capped ? MultiblockControllerUi.AMBER : MultiblockControllerUi.GREEN),
                new Metric("ae2lt.tianshu.gui.label_batch",
                        limits.multidimensional() ? "∞/t"
                                : MultiblockControllerUi.formatCount(copies) + " / "
                                        + MultiblockControllerUi.formatCount(limits.copyCap()) + "/t",
                        limits.multidimensional() ? Double.POSITIVE_INFINITY : (double) copies / limits.copyCap(),
                        MultiblockControllerUi.BLUE));
        String loop = Component.translatable("ae2lt.tianshu.gui.label_loop").getString() + ": "
                + Component.translatable("ae2lt.tianshu.gui.value_loop",
                        MultiblockControllerUi.formatCount(tag.getInt("patternStorages")),
                        MultiblockControllerUi.formatCount(tag.getInt("seedStorages"))).getString();
        return new View(computeTier, core, tierName, true, capped, null, metrics, null, loop, 199);
    }

    private static Component issueText(int ordinal) {
        var values = TianshuMultiblockScanIssue.values();
        String name = ordinal >= 0 && ordinal < values.length
                ? values[ordinal].name().toLowerCase(Locale.ROOT) : "unknown";
        return Component.translatable("ae2lt.tianshu.issue." + name);
    }

    private static String formatStorage(long bytes) {
        if (bytes == Long.MAX_VALUE) return "∞";
        if (bytes >= 1024L * 1024L * 1024L) return String.format(Locale.ROOT, "%.2f GiB", bytes / (1024.0 * 1024 * 1024));
        return String.format(Locale.ROOT, "%.0f MiB", bytes / (1024.0 * 1024));
    }
}
