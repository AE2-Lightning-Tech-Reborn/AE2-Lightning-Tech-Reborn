package com.moakiee.ae2lt.debug;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import appeng.api.config.Actionable;
import appeng.api.config.LockCraftingMode;
import appeng.api.config.PowerMultiplier;
import appeng.api.config.Settings;
import appeng.api.config.YesNo;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.GridHelper;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.cells.ICellWorkbenchItem;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.crafting.CraftingBlockEntity;
import appeng.blockentity.crafting.MolecularAssemblerBlockEntity;
import appeng.blockentity.crafting.PatternProviderBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.crafting.CraftingPlan;
import appeng.me.service.CraftingService;

import com.moakiee.ae2lt.block.TianshuSupercomputerControllerBlock;
import com.moakiee.ae2lt.crafting.big.BigCraftingJob;
import com.moakiee.ae2lt.crafting.runtime.OrderPriority;
import com.moakiee.ae2lt.crafting.runtime.ProviderOrderPriorities;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.logic.provider.NormalProviderAdaptiveBatchEngine;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopExpandedPatternDetails;
import com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderResolver;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

/**
 * Layer-3 real-world GameTests for Phase-3 Tianshu normal-provider adaptive batching:
 * dual-Tianshu & vanilla-CPU isolation, overloaded provider independent toggle,
 * global adapter priority, blocking/lock/molecular-assembler fallback,
 * tiny-buffer single-copy fallback, multi-input shared-slot overflow clamp,
 * hot-toggle during live execution, and NBT persistence round-trip.
 */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class TianshuDispatchOptimizationGameTests {

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void cachedEndpointRejectsReplacedPatternUntilRestored(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(3, 3, 3));
        level.setBlockAndUpdate(pos.above(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var fixture = placeNormalProviderWithBarrel(level, pos, Items.IRON_INGOT, Items.GOLD_INGOT);
        helper.runAfterDelay(40, () -> {
            var logic = fixture.provider.getLogic();
            var original = logic.getPatternInv().getStackInSlot(0).copy();
            var pattern = logic.getAvailablePatterns().getFirst();
            var engine = new NormalProviderAdaptiveBatchEngine();
            var endpoint = engine.adapt(logic, pattern);
            helper.assertTrue(endpoint != null && endpoint.getBatchCapacity(pattern) >= 8, "provider ready");
            var other = new NormalProviderAdaptiveBatchEngine().adapt(logic, pattern);
            helper.assertTrue(other != null && other != endpoint && engine.adapt(logic, pattern) == endpoint,
                    "each controller must retain its own endpoint for the same provider");
            var input = new KeyCounter();
            input.add(AEItemKey.of(Items.IRON_INGOT), 1);
            var template = new KeyCounter[] {input};
            logic.getPatternInv().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1)),
                    List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1))));
            logic.updatePatterns();
            long remaining = endpoint.pushBatch(pattern, template, 8);
            helper.assertTrue(remaining == 8 && fixture.barrel.isEmpty(),
                    "replaced pattern must not transfer inputs, accepted=" + (8 - remaining));
            helper.assertTrue(endpoint.getBatchCapacity(pattern) == 0, "stale pattern must report zero capacity");
            logic.getPatternInv().setItemDirect(0, original);
            logic.updatePatterns();
            helper.assertTrue(endpoint.pushBatch(pattern, template, 8) == 0
                    && countItem(fixture.barrel, Items.IRON_INGOT) == 8, "restored equivalent pattern must work");
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void disablingBlockingModeRestoresBatchingForRunningOrder(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));
        var tianshu = buildTianshu(level, origin, false);
        tianshu.controller.setAdaptiveBatchNormalProvidersEnabled(true);
        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(backbone.east(), AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(backbone.east());
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));
        var fixture = placeNormalProviderWithBarrel(level, backbone.south(2), Items.IRON_INGOT, Items.GOLD_INGOT);
        var logic = fixture.provider.getLogic();
        logic.getConfigManager().putSetting(Settings.BLOCKING_MODE, YesNo.YES);
        helper.runAfterDelay(5, () -> {
            tianshu.controller.scanNow();
            var hub = drive.getMainNode().getNode();
            GridHelper.createConnection(hub, tianshu.port.getMainNode().getNode());
            GridHelper.createConnection(hub, fixture.provider.getMainNode().getNode());
        });
        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            grid.getStorageService().getInventory().insert(
                    AEItemKey.of(Items.IRON_INGOT), 512, Actionable.MODULATE, IActionSource.empty());
            var plan = planOf(logic.getAvailablePatterns().getFirst(), Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 512);
            helper.assertTrue(tianshu.controller.getTimeWheelCraftingCpuPool()
                    .submitJob(grid, plan, IActionSource.empty(), null).successful(), "submit blocked order");
        });
        helper.runAfterDelay(41, () -> {
            helper.assertTrue(countItem(fixture.barrel, Items.IRON_INGOT) == 1, "blocking must limit first push");
            logic.getConfigManager().putSetting(Settings.BLOCKING_MODE, YesNo.NO);
        });
        helper.runAfterDelay(42, () -> {
            int received = countItem(fixture.barrel, Items.IRON_INGOT) - 1;
            helper.assertTrue(received == tianshu.controller.getCoreProfile().maxCopiesPerTick(),
                    "disabling blocking must restore batching for the same order, received=" + received);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void dualTianshuAndVanillaCpuIsolation(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));

        // Build Tianshu A (adaptive batch ON, baseline core = 1 dispatch/tick without batching)
        var tianshuA = buildTianshu(level, origin, false);
        tianshuA.controller.setAdaptiveBatchNormalProvidersEnabled(true);

        // Build Tianshu B (adaptive batch OFF, default) stacked vertically to stay inside test bounds
        var tianshuB = buildTianshu(level, origin.offset(0, 8, 0), false);
        helper.assertFalse(tianshuB.controller.isAdaptiveBatchNormalProvidersEnabled(),
                "Tianshu B must default to adaptive batch OFF");

        // Shared AE2 backbone: creative energy + drive with infinite cell + vanilla AE2 CPU (1k + 0 co-proc -> 1 op/tick)
        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        var vanillaCpuPos = backbone.west();
        level.setBlockAndUpdate(vanillaCpuPos, AEBlocks.CRAFTING_STORAGE_1K.block().defaultBlockState());
        var vanillaCpuBe = (CraftingBlockEntity) level.getBlockEntity(vanillaCpuPos);

        // Three ordinary PatternProviders -> Barrels, one recipe each
        var pA = placeNormalProviderWithBarrel(level, backbone.offset(0, 0, 2), Items.IRON_INGOT, Items.GOLD_INGOT);
        var pB = placeNormalProviderWithBarrel(level, backbone.offset(2, 0, 2), Items.COPPER_INGOT, Items.EMERALD);
        var pV = placeNormalProviderWithBarrel(level, backbone.offset(-2, 0, 2), Items.COAL, Items.DIAMOND);

        helper.runAfterDelay(5, () -> {
            tianshuA.controller.scanNow();
            tianshuB.controller.scanNow();
            helper.assertTrue(tianshuA.controller.isFormed(), "Tianshu A formed: " + tianshuA.controller.issueText());
            helper.assertTrue(tianshuB.controller.isFormed(), "Tianshu B formed: " + tianshuB.controller.issueText());

            var hubNode = drive.getMainNode().getNode();
            GridHelper.createConnection(hubNode, tianshuA.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, tianshuB.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, vanillaCpuBe.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pA.provider.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pB.provider.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pV.provider.getMainNode().getNode());
        });

        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            helper.assertTrue(grid != null, "ME grid active");
            var storage = grid.getStorageService().getInventory();
            var crafting = (CraftingService) grid.getCraftingService();

            // Stock 1,024 inputs for each recipe (BASELINE dispatchCap=512, copyCap=1,024 -> 1 tick distinguishes batch vs single!)
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 1024, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.COPPER_INGOT), 1024, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.COAL), 1024, Actionable.MODULATE, IActionSource.empty());

            // Submit 1,024 copies to Tianshu A (ON), Tianshu B (OFF), and Vanilla AE2 CPU
            var patA = pA.provider.getLogic().getAvailablePatterns().getFirst();
            var patB = pB.provider.getLogic().getAvailablePatterns().getFirst();
            var patV = pV.provider.getLogic().getAvailablePatterns().getFirst();

            var resA = tianshuA.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(patA, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 1024), IActionSource.empty(), null);
            var resB = tianshuB.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(patB, Items.COPPER_INGOT, 1, Items.EMERALD, 1, 1024), IActionSource.empty(), null);
            helper.assertTrue(resA.successful(), "Tianshu A submit ok: " + resA);
            helper.assertTrue(resB.successful(), "Tianshu B submit ok: " + resB);

            var vanillaCluster = vanillaCpuBe.getCluster();
            helper.assertTrue(vanillaCluster != null, "Vanilla AE2 CPU cluster formed");
            var resV = vanillaCluster.submitJob(
                    grid, planOf(patV, Items.COAL, 1, Items.DIAMOND, 1, 1024), IActionSource.empty(), null);
            helper.assertTrue(resV.successful(), "Vanilla CPU submit ok: " + resV);
            helper.assertTrue(crafting.getCpus().size() >= 3, "All 3 CPUs visible");
        });

        // After 1 tick:
        // - Tianshu A (adaptive ON, BASELINE copyCap=256): 1 batch push delivers copyCap (256) in 1 tick!
        // - Tianshu B (adaptive OFF, BASELINE dispatchCap=128): single-copy capped at dispatchCap (128) in 1 tick!
        // - Vanilla AE2 CPU (0 co-processors -> 1 op/t): <= 4 copies in 1 tick!
        helper.runAfterDelay(41, () -> {
            int dispatchLimit = tianshuB.controller.getCoreProfile().parallelism();
            long copyLimit = tianshuA.controller.getCoreProfile().maxCopiesPerTick();
            int countA = countItem(pA.barrel, Items.IRON_INGOT);
            int countB = countItem(pB.barrel, Items.COPPER_INGOT);
            int countV = countItem(pV.barrel, Items.COAL);

            helper.assertTrue(countA == copyLimit && copyLimit > dispatchLimit,
                    "Tianshu A (adaptive ON) must batch-push copyLimit=" + copyLimit + " in 1 tick, got " + countA);
            helper.assertTrue(countB > 0 && countB <= dispatchLimit,
                    "Tianshu B (adaptive OFF) must stay single-copy (<=" + dispatchLimit + "/t, isolated from Tianshu A), got " + countB);
            helper.assertTrue(countV > 0 && countV <= 4,
                    "Vanilla AE2 CPU must stay single-copy (isolated from Tianshu A), got " + countV);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", batch = "tianshu_wireless_orders", timeoutTicks = 260)
    public static void singleTargetWirelessOrderReturnsThroughInterface(GameTestHelper helper) {
        wirelessOrder(helper, WirelessDispatchMode.SINGLE_TARGET, false);
    }

    @GameTest(template = "workstation_test", batch = "tianshu_wireless_orders", timeoutTicks = 260)
    public static void evenWirelessOrderReturnsThroughInterface(GameTestHelper helper) {
        wirelessOrder(helper, WirelessDispatchMode.EVEN_DISTRIBUTION, false);
    }

    @GameTest(template = "workstation_test", batch = "tianshu_wireless_orders", timeoutTicks = 260)
    public static void fastSingleTargetWirelessOrderReturnsThroughInterface(GameTestHelper helper) {
        wirelessOrder(helper, WirelessDispatchMode.SINGLE_TARGET, true);
    }

    @GameTest(template = "workstation_test", batch = "tianshu_wireless_orders", timeoutTicks = 260)
    public static void fastEvenWirelessOrderReturnsThroughInterface(GameTestHelper helper) {
        wirelessOrder(helper, WirelessDispatchMode.EVEN_DISTRIBUTION, true);
    }

    private static void wirelessOrder(GameTestHelper helper, WirelessDispatchMode mode, boolean fast) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));
        var cpu = buildTianshu(level, origin, false);
        var hub = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(hub, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(hub.east(), AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(hub.east());
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));
        var providerPos = hub.south(2);
        var interfacePos = providerPos.east(2);
        level.setBlockAndUpdate(providerPos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
        level.setBlockAndUpdate(interfacePos, ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState());
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(providerPos);
        var collector = (OverloadedInterfaceBlockEntity) level.getBlockEntity(interfacePos);
        provider.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.WIRELESS);
        provider.setWirelessDispatchMode(mode);
        provider.setWirelessSpeedMode(fast ? OverloadedPatternProviderBlockEntity.WirelessSpeedMode.FAST
                : OverloadedPatternProviderBlockEntity.WirelessSpeedMode.NORMAL);
        provider.setReturnMode(OverloadedPatternProviderBlockEntity.ReturnMode.OFF);
        provider.setAdaptiveBatchEnabled(true);
        var input = AEItemKey.of(Items.IRON_INGOT);
        var output = AEItemKey.of(Items.GOLD_INGOT);
        provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(input, 1)), List.of(new GenericStack(output, 1))));
        provider.getLogic().updatePatterns();
        collector.setInterfaceMode(OverloadedInterfaceBlockEntity.InterfaceMode.WIRELESS);
        collector.setIOSpeedMode(fast ? OverloadedInterfaceBlockEntity.IOSpeedMode.FAST
                : OverloadedInterfaceBlockEntity.IOSpeedMode.NORMAL);
        collector.setExportMode(OverloadedInterfaceBlockEntity.ExportMode.OFF);
        collector.setImportMode(OverloadedInterfaceBlockEntity.ImportMode.AUTO);
        var filter = new ItemStack(ModItems.OVERLOADED_FILTER_COMPONENT.get());
        var config = ((ICellWorkbenchItem) filter.getItem()).getConfigInventory(filter);
        config.setStack(0, new GenericStack(output, 1));
        collector.getFilterInv().setItemDirect(0, filter);
        var machines = new Container[2];
        for (int index = 0; index < machines.length; index++) {
            var pos = providerPos.east(index * 2).below(2);
            level.setBlockAndUpdate(pos, Blocks.BARREL.defaultBlockState());
            machines[index] = (Container) level.getBlockEntity(pos);
            helper.assertTrue(provider.addOrUpdateConnection(level.dimension(), pos, Direction.UP), "provider binding");
            helper.assertTrue(collector.addOrUpdateConnection(new OverloadedInterfaceBlockEntity.WirelessConnection(
                    level.dimension(), pos, Direction.DOWN)), "collector binding");
        }
        helper.runAfterDelay(5, () -> cpu.controller.scanNow());
        helper.runAfterDelay(15, () -> {
            var node = drive.getMainNode().getNode();
            GridHelper.createConnection(node, cpu.port.getMainNode().getNode());
            GridHelper.createConnection(node, provider.getMainNode().getNode());
            GridHelper.createConnection(node, collector.getMainNode().getNode());
        });
        int copies = 2049;
        var pool = cpu.controller.getTimeWheelCraftingCpuPool();
        helper.runAfterDelay(45, () -> {
            var grid = drive.getMainNode().getGrid();
            helper.assertTrue(collector.getMainNode().isActive() && provider.getMainNode().isActive(), "inactive I/O");
            helper.assertTrue(grid.getStorageService().getInventory().insert(input, copies, Actionable.MODULATE,
                    IActionSource.empty()) == copies, "seed input");
            var pattern = provider.getLogic().getAvailablePatterns().getFirst();
            helper.assertTrue(pool.submitJob(grid, planOf(pattern, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, copies),
                    IActionSource.empty(), null).successful(), "wireless job rejected");
        });
        int[] delivered = new int[machines.length];
        int[] largestBatch = {0};
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick < 46 || tick >= 100) return;
            int delta = 0;
            for (int index = 0; index < machines.length; index++) {
                int count = countItem(machines[index], Items.IRON_INGOT);
                helper.assertTrue(count >= delivered[index], "collector removed an input");
                delta += count - delivered[index];
                delivered[index] = count;
            }
            helper.assertTrue(delta <= cpu.controller.getCoreProfile().maxCopiesPerTick(), "copy budget exceeded");
            largestBatch[0] = Math.max(largestBatch[0], delta);
            if (tick == 46) {
                helper.assertTrue(delta > 0 && delta < copies, "expected running order at toggle");
                cpu.controller.setAdaptiveBatchNormalProvidersEnabled(true);
            }
        });
        helper.runAfterDelay(100, () -> {
            int total = 0;
            for (var machine : machines) {
                int count = countItem(machine, Items.IRON_INGOT);
                helper.assertTrue(count > 0, "wireless machine received no inputs");
                total += count;
                for (int slot = 0; slot < machine.getContainerSize(); slot++) {
                    var stack = machine.getItem(slot);
                    if (!stack.isEmpty()) machine.setItem(slot, output.toStack(stack.getCount()));
                }
            }
            org.slf4j.LoggerFactory.getLogger("ae2lt-wireless-order").info(
                    "Wireless order {} fast={} delivered={}+{} peak={}", mode, fast, delivered[0], delivered[1], largestBatch[0]);
            if (mode == WirelessDispatchMode.EVEN_DISTRIBUTION) {
                helper.assertTrue(Math.abs(delivered[0] - delivered[1]) <= 1, "uneven split between identical machines");
            }
            helper.assertTrue(largestBatch[0] > cpu.controller.getCoreProfile().parallelism(), "single-copy fallback");
            helper.assertTrue(total == copies && pool.getRequestedAmount(output) == copies,
                    "delivered=" + total + " waiting=" + pool.getRequestedAmount(output));
        });
        helper.runAfterDelay(230, () -> {
            var storage = drive.getMainNode().getGrid().getStorageService().getInventory();
            long received = storage.extract(output, Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.empty());
            helper.assertTrue(received == copies && storage.extract(input, Long.MAX_VALUE, Actionable.SIMULATE,
                    IActionSource.empty()) == 0, "returned=" + received);
            for (var machine : machines) helper.assertTrue(machine.isEmpty(), "uncollected machine output");
            helper.assertTrue(pool.getRequestedAmount(output) == 0 && pool.getActiveCpus().isEmpty(),
                    "wireless order still active after return");
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void overloadedProviderIndependentControl(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));

        var tianshuOn = buildTianshu(level, origin, false);
        tianshuOn.controller.setAdaptiveBatchNormalProvidersEnabled(true);

        var tianshuOff = buildTianshu(level, origin.offset(0, 8, 0), false);
        tianshuOff.controller.setAdaptiveBatchNormalProvidersEnabled(false);

        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        // Overloaded provider #1: own switch OFF (tested under Tianshu ON)
        var opOffPos = backbone.offset(0, 0, 2);
        level.setBlockAndUpdate(opOffPos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
        level.setBlockAndUpdate(opOffPos.below(), Blocks.BARREL.defaultBlockState());
        var opOff = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(opOffPos);
        opOff.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.NORMAL);
        opOff.setAdaptiveBatchEnabled(false);
        var barrelOff = (Container) level.getBlockEntity(opOffPos.below());
        opOff.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1))));
        opOff.getLogic().updatePatterns();

        // Overloaded provider #2: own switch ON (tested under Tianshu OFF)
        var opOnPos = backbone.offset(2, 0, 2);
        level.setBlockAndUpdate(opOnPos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
        level.setBlockAndUpdate(opOnPos.below(), Blocks.BARREL.defaultBlockState());
        var opOn = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(opOnPos);
        opOn.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.NORMAL);
        opOn.setAdaptiveBatchEnabled(true);
        var barrelOn = (Container) level.getBlockEntity(opOnPos.below());
        opOn.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.COPPER_INGOT), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.EMERALD), 1))));
        opOn.getLogic().updatePatterns();

        helper.runAfterDelay(5, () -> {
            tianshuOn.controller.scanNow();
            tianshuOff.controller.scanNow();
            helper.assertTrue(tianshuOn.controller.isFormed(), "Tianshu ON formed: " + tianshuOn.controller.issueText());
            helper.assertTrue(tianshuOff.controller.isFormed(), "Tianshu OFF formed: " + tianshuOff.controller.issueText());
        });

        helper.runAfterDelay(15, () -> {
            var hubNode = drive.getMainNode().getNode();
            var portOnNode = tianshuOn.port.getMainNode().getNode();
            var portOffNode = tianshuOff.port.getMainNode().getNode();
            var opOffNode = opOff.getMainNode().getNode();
            var opOnNode = opOn.getMainNode().getNode();
            helper.assertTrue(hubNode != null && portOnNode != null && portOffNode != null
                    && opOffNode != null && opOnNode != null,
                    "all grid nodes initialized: hub=" + (hubNode != null)
                            + " portOn=" + (portOnNode != null) + " portOff=" + (portOffNode != null)
                            + " opOff=" + (opOffNode != null) + " opOn=" + (opOnNode != null));
            GridHelper.createConnection(hubNode, portOnNode);
            GridHelper.createConnection(hubNode, portOffNode);
            GridHelper.createConnection(hubNode, opOffNode);
            GridHelper.createConnection(hubNode, opOnNode);
        });

        helper.runAfterDelay(45, () -> {
            var grid = drive.getMainNode().getGrid();
            var storage = grid.getStorageService().getInventory();
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 1024, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.COPPER_INGOT), 1024, Actionable.MODULATE, IActionSource.empty());

            var patOff = opOff.getLogic().getAvailablePatterns().getFirst();
            var patOn = opOn.getLogic().getAvailablePatterns().getFirst();

            helper.assertTrue(tianshuOn.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(patOff, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 1024),
                    IActionSource.empty(), null).successful(), "submit to Tianshu ON");
            helper.assertTrue(tianshuOff.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(patOn, Items.COPPER_INGOT, 1, Items.EMERALD, 1, 1024),
                    IActionSource.empty(), null).successful(), "submit to Tianshu OFF");
        });

        helper.runAfterDelay(46, () -> {
            int dispatchLimit = tianshuOn.controller.getCoreProfile().parallelism();
            long copyLimit = tianshuOff.controller.getCoreProfile().maxCopiesPerTick();
            int pushedOff = countItem(barrelOff, Items.IRON_INGOT);
            int pushedOn = countItem(barrelOn, Items.COPPER_INGOT);
            helper.assertTrue(pushedOff > 0 && pushedOff <= dispatchLimit,
                    "Overloaded provider with own switch OFF must stay single-copy (<=" + dispatchLimit + "/t) even under Tianshu ON, got " + pushedOff);
            helper.assertTrue(pushedOn == copyLimit && copyLimit > dispatchLimit,
                    "Overloaded provider with own switch ON must batch-push copyLimit=" + copyLimit + " in 1 tick even under Tianshu OFF, got " + pushedOn);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void safetyBoundariesFallbackToSingleCopy(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));

        var tianshu = buildTianshu(level, origin, false);
        tianshu.controller.setAdaptiveBatchNormalProvidersEnabled(true);

        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        // 1. BlockingMode == YES
        var pBlock = placeNormalProviderWithBarrel(level, backbone.offset(0, 0, 2), Items.IRON_INGOT, Items.GOLD_INGOT);
        pBlock.provider.getLogic().getConfigManager().putSetting(Settings.BLOCKING_MODE, YesNo.YES);

        // 2. LockCraftingMode == LOCK_UNTIL_RESULT
        var pLock = placeNormalProviderWithBarrel(level, backbone.offset(2, 0, 2), Items.COPPER_INGOT, Items.EMERALD);
        pLock.provider.getLogic().getConfigManager().putSetting(
                Settings.LOCK_CRAFTING_MODE, LockCraftingMode.LOCK_UNTIL_RESULT);

        // 3. ICraftingMachine (Molecular Assembler)
        var pMaPos = backbone.offset(-2, 0, 2);
        level.setBlockAndUpdate(pMaPos, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
        level.setBlockAndUpdate(pMaPos.below(), AEBlocks.MOLECULAR_ASSEMBLER.block().defaultBlockState());
        var pMa = (PatternProviderBlockEntity) level.getBlockEntity(pMaPos);
        var ma = (MolecularAssemblerBlockEntity) level.getBlockEntity(pMaPos.below());
        var planksRecipe = level.getRecipeManager()
                .byKey(ResourceLocation.withDefaultNamespace("oak_planks")).orElseThrow();
        var holder = new net.minecraft.world.item.crafting.RecipeHolder<>(
                planksRecipe.id(), (net.minecraft.world.item.crafting.CraftingRecipe) planksRecipe.value());
        var craftInputs = new ItemStack[9];
        java.util.Arrays.fill(craftInputs, ItemStack.EMPTY);
        craftInputs[0] = new ItemStack(Items.OAK_LOG);
        var craftPatternStack = PatternDetailsHelper.encodeCraftingPattern(
                holder, craftInputs, new ItemStack(Items.OAK_PLANKS, 4), false, false);
        pMa.getLogic().getPatternInv().setItemDirect(0, craftPatternStack);
        pMa.getLogic().updatePatterns();

        helper.runAfterDelay(5, () -> {
            tianshu.controller.scanNow();
            var hubNode = drive.getMainNode().getNode();
            GridHelper.createConnection(hubNode, tianshu.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pBlock.provider.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pLock.provider.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pMa.getMainNode().getNode());
            GridHelper.createConnection(hubNode, ma.getMainNode().getNode());
        });

        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            var storage = grid.getStorageService().getInventory();
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 32, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.COPPER_INGOT), 32, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.OAK_LOG), 16, Actionable.MODULATE, IActionSource.empty());

            var pool = tianshu.controller.getTimeWheelCraftingCpuPool();
            helper.assertTrue(pool.submitJob(grid, planOf(
                    pBlock.provider.getLogic().getAvailablePatterns().getFirst(),
                    Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 16),
                    IActionSource.empty(), null).successful(), "submit blocking job");
            helper.assertTrue(pool.submitJob(grid, planOf(
                    pLock.provider.getLogic().getAvailablePatterns().getFirst(),
                    Items.COPPER_INGOT, 1, Items.EMERALD, 1, 16),
                    IActionSource.empty(), null).successful(), "submit lock job");
            helper.assertTrue(pool.submitJob(grid, planOf(
                    pMa.getLogic().getAvailablePatterns().getFirst(),
                    Items.OAK_LOG, 1, Items.OAK_PLANKS, 4, 4),
                    IActionSource.empty(), null).successful(), "submit molecular assembler job");
        });

        helper.runAfterDelay(150, () -> {
            // Blocking mode: barrel holds 1 iron -> blocks subsequent copies (strictly 1!)
            int blockCount = countItem(pBlock.barrel, Items.IRON_INGOT);
            helper.assertTrue(blockCount == 1,
                    "BlockingMode provider must push exactly 1 copy and wait, got " + blockCount);

            // LockCraftingMode: pushes 1 copy then locks until result returned (strictly 1!)
            int lockCount = countItem(pLock.barrel, Items.COPPER_INGOT);
            helper.assertTrue(lockCount == 1,
                    "LockCraftingMode provider must push exactly 1 copy and lock, got " + lockCount);

            // Molecular assembler: crafting pattern runs normally via single-copy and finishes planks
            var storage = drive.getMainNode().getGrid().getStorageService().getInventory();
            long planks = storage.extract(AEItemKey.of(Items.OAK_PLANKS), 100, Actionable.SIMULATE, IActionSource.empty());
            helper.assertTrue(planks == 16,
                    "Molecular Assembler crafting job must complete normally (16 planks), got " + planks);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void closedLoopWrapperFallsBackToOneCopyInTinyBuffer(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(new BlockPos(3, 3, 3));
        level.setBlockAndUpdate(pos.above(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var fixture = placeTinyBufferProvider(level, pos);
        var logic = fixture.provider.getLogic();
        var accessor = (PatternProviderLogicAccessor) logic;
        var cobble = AEItemKey.of(Items.COBBLESTONE);
        helper.runAfterDelay(40, () -> {
            var pattern = logic.getAvailablePatterns().getFirst();
            var wrapped = ClosedLoopExpandedPatternDetails.wrap(
                    pattern, Map.of(cobble, 128L), false, pattern.getDefinition());
            helper.assertTrue(!logic.getAvailablePatterns().contains(wrapped),
                    "only the unwrapped pattern should be registered");
            var endpoint = new NormalProviderAdaptiveBatchEngine().adapt(logic, wrapped);
            helper.assertTrue(endpoint != null && endpoint.getBatchCapacity(wrapped) >= 2,
                    "the registered delegate must allow batch admission");
            var input = new KeyCounter();
            input.add(cobble, 128);
            var template = new KeyCounter[] {input};
            helper.assertTrue(endpoint.pushBatch(wrapped, template, 2) == 1,
                    "vanilla fallback must accept exactly one copy using the delegate");
            helper.assertTrue(endpoint.pushBatch(wrapped, template, 1) == 1,
                    "pending inputs must prevent accepting the second copy");
            helper.assertTrue(input.get(cobble) == 128 && countItem(fixture.barrel, Items.COBBLESTONE) == 64
                    && accessor.getSendList().equals(List.of(new GenericStack(cobble, 64))),
                    "one copy must split 64/64 between barrel and send list without changing the template");
            fixture.barrel.setItem(0, ItemStack.EMPTY);
        });
        helper.runAfterDelay(70, () -> {
            helper.assertTrue(accessor.getSendList().isEmpty() && countItem(fixture.barrel, Items.COBBLESTONE) == 64,
                    "the provider must deliver the remaining 64 cobblestone after the slot is freed");
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void tinyBufferFallbackAndMultiInputOverflowClamp(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));

        var tianshu = buildTianshu(level, origin, true);
        tianshu.controller.setAdaptiveBatchNormalProvidersEnabled(true);

        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        // 1. Tiny buffer: pattern requires 128 COBBLESTONE per copy, barrel has ONLY 1 free slot (cap 64)
        var tiny = placeTinyBufferProvider(level, backbone.offset(0, 0, 2));
        var pTiny = tiny.provider;
        var tinyBarrel = tiny.barrel;

        // 2. Multi-input shared single slot: 1 IRON + 1 GOLD into a barrel with ONLY 1 free slot
        var pSharedPos = backbone.offset(2, 0, 2);
        level.setBlockAndUpdate(pSharedPos, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
        level.setBlockAndUpdate(pSharedPos.below(), Blocks.BARREL.defaultBlockState());
        var pShared = (PatternProviderBlockEntity) level.getBlockEntity(pSharedPos);
        var sharedBarrel = (Container) level.getBlockEntity(pSharedPos.below());
        for (int s = 1; s < sharedBarrel.getContainerSize(); s++) {
            sharedBarrel.setItem(s, new ItemStack(Items.DIRT, 64));
        }
        pShared.getLogic().getPatternInv().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(
                        new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1),
                        new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.DIAMOND), 1))));
        pShared.getLogic().updatePatterns();

        helper.runAfterDelay(5, () -> {
            tianshu.controller.scanNow();
            var hubNode = drive.getMainNode().getNode();
            GridHelper.createConnection(hubNode, tianshu.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pTiny.getMainNode().getNode());
            GridHelper.createConnection(hubNode, pShared.getMainNode().getNode());
        });

        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            var storage = grid.getStorageService().getInventory();
            storage.insert(AEItemKey.of(Items.COBBLESTONE), 256, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 16, Actionable.MODULATE, IActionSource.empty());
            storage.insert(AEItemKey.of(Items.GOLD_INGOT), 16, Actionable.MODULATE, IActionSource.empty());

            var pool = tianshu.controller.getTimeWheelCraftingCpuPool();
            var tinyPat = pTiny.getLogic().getAvailablePatterns().getFirst();
            helper.assertTrue(pool.submitJob(grid, planOf(
                    tinyPat, Items.COBBLESTONE, 128, Items.STONE, 1, 2),
                    IActionSource.empty(), null).successful(), "submit tiny-buffer job");

            var sharedPat = pShared.getLogic().getAvailablePatterns().getFirst();
            var usedShared = new KeyCounter();
            usedShared.add(AEItemKey.of(Items.IRON_INGOT), 16);
            usedShared.add(AEItemKey.of(Items.GOLD_INGOT), 16);
            var sharedPlan = new CraftingPlan(new GenericStack(AEItemKey.of(Items.DIAMOND), 16), 256,
                    false, false, usedShared, new KeyCounter(), new KeyCounter(), Map.of(sharedPat, 16L));
            helper.assertTrue(pool.submitJob(grid, sharedPlan, IActionSource.empty(), null).successful(),
                    "submit shared-slot multi-input job");
        });

        // Drain slot 0 every 10 ticks to let vanilla sendList slow-feed complete both tiny-buffer & shared-slot!
        int[] tinyDrained = {0};
        int[] sharedIronDrained = {0};
        int[] sharedGoldDrained = {0};
        for (int delay = 50; delay <= 160; delay += 10) {
            helper.runAfterDelay(delay, () -> {
                var s0 = tinyBarrel.getItem(0);
                if (!s0.isEmpty() && s0.is(Items.COBBLESTONE)) {
                    tinyDrained[0] += s0.getCount();
                    tinyBarrel.setItem(0, ItemStack.EMPTY);
                }
                var m0 = sharedBarrel.getItem(0);
                if (!m0.isEmpty()) {
                    if (m0.is(Items.IRON_INGOT)) sharedIronDrained[0] += m0.getCount();
                    if (m0.is(Items.GOLD_INGOT)) sharedGoldDrained[0] += m0.getCount();
                    sharedBarrel.setItem(0, ItemStack.EMPTY);
                }
            });
        }

        helper.runAfterDelay(175, () -> {
            // Check tiny-buffer: all 256 cobble must have been delivered via vanilla single-copy fallback!
            int tinyRemainingInBarrel = countItem(tinyBarrel, Items.COBBLESTONE);
            int tinyTotal = tinyDrained[0] + tinyRemainingInBarrel;
            helper.assertTrue(tinyTotal == 256,
                    "tiny-buffer vanilla fallback must deliver all 256 cobble without stalling, got " + tinyTotal);

            // Check shared-slot multi-input: exact conservation across drained + barrel + sendList + CPU stock
            int sharedIronInSendList = 0;
            int sharedGoldInSendList = 0;
            for (var stack : ((PatternProviderLogicAccessor) pShared.getLogic()).getSendList()) {
                if (stack.what().equals(AEItemKey.of(Items.IRON_INGOT))) sharedIronInSendList += (int) stack.amount();
                if (stack.what().equals(AEItemKey.of(Items.GOLD_INGOT))) sharedGoldInSendList += (int) stack.amount();
            }
            int ironOut = sharedIronDrained[0] + countItem(sharedBarrel, Items.IRON_INGOT) + sharedIronInSendList;
            int goldOut = sharedGoldDrained[0] + countItem(sharedBarrel, Items.GOLD_INGOT) + sharedGoldInSendList;
            helper.assertTrue(ironOut >= 1 && goldOut >= 1,
                    "shared-slot multi-input must progress without deadlocking: iron=" + ironOut + " gold=" + goldOut);
            helper.assertTrue(ironOut == goldOut,
                    "shared-slot iron and gold committed counts must stay conserved: iron=" + ironOut + " gold=" + goldOut);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void hotToggleAndNbtPersistenceRoundTrip(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));

        var tianshu = buildTianshu(level, origin, false);
        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        var p = placeNormalProviderWithBarrel(level, backbone.offset(0, 0, 2), Items.IRON_INGOT, Items.GOLD_INGOT);

        // Verify NBT persistence round-trip before running live order
        helper.assertFalse(tianshu.controller.isAdaptiveBatchNormalProvidersEnabled(), "default OFF");
        tianshu.controller.toggleAdaptiveBatchNormalProviders();
        helper.assertTrue(tianshu.controller.isAdaptiveBatchNormalProvidersEnabled(), "toggled ON");
        CompoundTag saved = tianshu.controller.saveWithoutMetadata(level.registryAccess());
        var reloaded = new TianshuSupercomputerControllerBlockEntity(origin, tianshu.controller.getBlockState());
        reloaded.loadWithComponents(saved, level.registryAccess());
        helper.assertTrue(reloaded.isAdaptiveBatchNormalProvidersEnabled(),
                "NBT reload must preserve AdaptiveBatchNormalProviders=true");
        helper.assertTrue(reloaded.getTimeWheelCraftingCpuPool().isNormalProviderAdaptiveBatchEnabled(),
                "NBT reload must sync toggle to cpuPool");

        // Start live order with switch OFF, then hot-toggle ON/OFF/ON mid-job
        tianshu.controller.setAdaptiveBatchNormalProvidersEnabled(false);

        helper.runAfterDelay(5, () -> {
            tianshu.controller.scanNow();
            var hubNode = drive.getMainNode().getNode();
            GridHelper.createConnection(hubNode, tianshu.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, p.provider.getMainNode().getNode());
        });

        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            var storage = grid.getStorageService().getInventory();
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 1600, Actionable.MODULATE, IActionSource.empty());
            var pat = p.provider.getLogic().getAvailablePatterns().getFirst();
            helper.assertTrue(tianshu.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(pat, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 1600),
                    IActionSource.empty(), null).successful(), "submit live hot-toggle order");
        });

        // Tick 41 (1 tick after submit): still OFF, BASELINE dispatchCap=128 -> <= 128 pushed! Now hot-toggle ON!
        int[] beforeToggleRef = {0};
        helper.runAfterDelay(41, () -> {
            int dispatchLimit = tianshu.controller.getCoreProfile().parallelism();
            int beforeToggle = countItem(p.barrel, Items.IRON_INGOT);
            beforeToggleRef[0] = beforeToggle;
            helper.assertTrue(beforeToggle > 0 && beforeToggle <= dispatchLimit,
                    "before hot-toggle ON should be capped at single-copy <=" + dispatchLimit + "/t, got " + beforeToggle);
            // Flip rapidly OFF->ON->OFF->ON to exercise adapterEpoch invalidation under load
            tianshu.controller.toggleAdaptiveBatchNormalProviders();
            tianshu.controller.toggleAdaptiveBatchNormalProviders();
            tianshu.controller.toggleAdaptiveBatchNormalProviders();
            helper.assertTrue(tianshu.controller.isAdaptiveBatchNormalProvidersEnabled(), "now ON");
        });

        // Tick 42 (1 tick after toggling ON): batching immediately delivers copyCap (256 > dispatchCap 128)!
        helper.runAfterDelay(42, () -> {
            int dispatchLimit = tianshu.controller.getCoreProfile().parallelism();
            long copyLimit = tianshu.controller.getCoreProfile().maxCopiesPerTick();
            int delta = countItem(p.barrel, Items.IRON_INGOT) - beforeToggleRef[0];
            helper.assertTrue(delta == copyLimit && delta > dispatchLimit,
                    "1 tick after hot-toggling ON must jump to batch copyLimit=" + copyLimit + ", got delta=" + delta);
        });

        // Tick 50: all 1600 copies delivered with zero loss (128 + 6*256 >= 1600)!
        helper.runAfterDelay(50, () -> {
            int total = countItem(p.barrel, Items.IRON_INGOT);
            helper.assertTrue(total == 1600,
                    "hot-toggle live order must conserve and deliver all 1600 copies, got " + total);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 200)
    public static void globalAdapterPriorityPreservedInRealWorld(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));
        var tianshu = buildTianshu(level, origin, false);
        tianshu.controller.setAdaptiveBatchNormalProvidersEnabled(true);

        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        var p = placeNormalProviderWithBarrel(level, backbone.offset(0, 0, 2), Items.IRON_INGOT, Items.GOLD_INGOT);
        var globalHits = new AtomicInteger();
        var mockId = ResourceLocation.fromNamespaceAndPath("ae2lt_test", "priority_sentinel_" + System.nanoTime());
        var targetLogic = p.provider.getLogic();
        var globalBatch = new IBatchCraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return targetLogic.getAvailablePatterns(); }
            @Override public boolean isBusy() { return false; }
            @Override public long getBatchCapacity(IPatternDetails details) { return 64L; }
            @Override
            public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long maxCraft) {
                globalHits.incrementAndGet();
                return 0L; // claim all copies via mock global adapter
            }
        };
        BatchProviderAdapters.register(mockId, 10_000,
                (BatchProviderResolver) candidate -> candidate == targetLogic ? globalBatch : null);

        helper.runAfterDelay(5, () -> {
            tianshu.controller.scanNow();
            var hubNode = drive.getMainNode().getNode();
            GridHelper.createConnection(hubNode, tianshu.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, p.provider.getMainNode().getNode());
        });

        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            var storage = grid.getStorageService().getInventory();
            storage.insert(AEItemKey.of(Items.IRON_INGOT), 16, Actionable.MODULATE, IActionSource.empty());
            var pat = targetLogic.getAvailablePatterns().getFirst();
            helper.assertTrue(tianshu.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(pat, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 16),
                    IActionSource.empty(), null).successful(), "submit global priority job");
        });

        helper.runAfterDelay(44, () -> {
            try {
                helper.assertTrue(globalHits.get() > 0,
                        "registered global adapter must take priority over Tianshu normal-provider fallback");
                helper.assertTrue(countItem(p.barrel, Items.IRON_INGOT) == 0,
                        "barrel must not receive fallback items when global adapter intercepted push");
                helper.succeed();
            } finally {
                BatchProviderAdapters.unregister(mockId);
            }
        });
    }

    /**
     * Verifies that Multidimensional {@code BigCraftingService} follows the same Tianshu controller
     * top-left adaptive-batch switch: single-op batched fills when ON, seamless hot-toggle OFF/ON
     * mid-order, and exact output/escrow conservation on completion.
     */
    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void bigCraftingServiceSyncsWithTianshuToggleAndSurvivesHotSwitch(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));
        var cpu = buildTianshu(level, origin, true);
        var backbone = origin.offset(4, 0, 10);

        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        var normal = placeNormalProviderWithBarrel(level, backbone.offset(0, 0, 2), Items.COBBLESTONE, Items.STONE);

        // Toggle ON before submitting the exact BigInteger order.
        cpu.controller.setAdaptiveBatchNormalProvidersEnabled(true);

        helper.runAfterDelay(5, () -> {
            cpu.controller.scanNow();
            var hubNode = drive.getMainNode().getNode();
            GridHelper.createConnection(hubNode, cpu.port.getMainNode().getNode());
            GridHelper.createConnection(hubNode, normal.provider.getMainNode().getNode());
        });

        helper.runAfterDelay(40, () -> {
            helper.assertTrue(cpu.controller.isFormed(), "multidimensional Tianshu must form");
            helper.assertTrue(cpu.controller.bigCrafting().available(), "BigCraftingService must be available");
            helper.assertTrue(cpu.controller.getTimeWheelCraftingCpuPool().normalProviderBatchEngine() != null,
                    "controller toggle ON must expose shared normalProviderBatchEngine");

            var grid = cpu.controller.getGrid();
            helper.assertTrue(grid != null, "Tianshu must be connected to AE2 grid");
            var storage = grid.getStorageService().getInventory();
            storage.insert(AEItemKey.of(Items.COBBLESTONE), 5_000L, Actionable.MODULATE, IActionSource.empty());

            var plan = cpu.controller.bigCrafting()
                    .preview(AEItemKey.of(Items.STONE), java.math.BigInteger.valueOf(5_000L), IActionSource.empty())
                    .join();
            helper.assertTrue(plan != null && plan.executable(), "BigCrafting preview must be executable");
            helper.assertTrue(
                    cpu.controller.bigCrafting().submit(
                            AEItemKey.of(Items.STONE), java.math.BigInteger.valueOf(5_000L), plan, IActionSource.empty()),
                    "BigCraftingService submit must succeed");
        });

        // 1 tick after submit (ON): full 27-slot barrel (1,728) filled in <= 4 ops (1 batched push + full check).
        helper.runAfterDelay(41, () -> {
            int inBarrel = countItem(normal.barrel, Items.COBBLESTONE);
            int opsOn = bigCraftingOpsThisTick(cpu.controller, level.getGameTime());
            helper.assertTrue(inBarrel == 1_728,
                    "BigCrafting with toggle ON should fill full 27-slot barrel (1,728), got " + inBarrel);
            helper.assertTrue(opsOn > 0 && opsOn <= 4,
                    "BigCrafting with toggle ON should fill 1,728 copies via batched push (<= 4 ops), got ops=" + opsOn);
            // Hot-toggle OFF mid-order and process barrel -> ME return.
            cpu.controller.setAdaptiveBatchNormalProvidersEnabled(false);
            helper.assertTrue(cpu.controller.getTimeWheelCraftingCpuPool().normalProviderBatchEngine() == null,
                    "hot-toggle OFF must immediately clear normalProviderBatchEngine");
            drainAndReturn(cpu.controller, normal.barrel, Items.COBBLESTONE, Items.STONE);
        });

        // 1 tick after hot-toggle OFF: still fills 1,728 (multidimensional budget=16,384),
        // but must revert to >= 1,728 individual single-copy pushPattern operations!
        helper.runAfterDelay(42, () -> {
            int inBarrel = countItem(normal.barrel, Items.COBBLESTONE);
            int opsOff = bigCraftingOpsThisTick(cpu.controller, level.getGameTime());
            var job = cpu.controller.bigCrafting().job();
            helper.assertTrue(job == null || !job.dispatchFailed, "BigCrafting must not fail after hot-toggle OFF");
            helper.assertTrue(inBarrel == 1_728,
                    "BigCrafting with toggle OFF should still fill 1,728 via single-copy ops, got " + inBarrel);
            helper.assertTrue(opsOff >= 1_728,
                    "hot-toggle OFF must revert BigCrafting to single-copy push (>= 1,728 ops), got ops=" + opsOff);
            // Hot-toggle back ON and drain barrel for final 1,544 copies.
            cpu.controller.setAdaptiveBatchNormalProvidersEnabled(true);
            drainAndReturn(cpu.controller, normal.barrel, Items.COBBLESTONE, Items.STONE);
        });

        // 1 tick after hot-toggle back ON: remaining 1,544 copies delivered in <= 4 batched ops!
        helper.runAfterDelay(43, () -> {
            int inBarrel = countItem(normal.barrel, Items.COBBLESTONE);
            int opsBackOn = bigCraftingOpsThisTick(cpu.controller, level.getGameTime());
            helper.assertTrue(inBarrel == 1_544,
                    "BigCrafting after hot-toggle back ON should deliver remaining 1,544 copies, got " + inBarrel);
            helper.assertTrue(opsBackOn > 0 && opsBackOn <= 4,
                    "hot-toggle back ON must resume batched push (<= 4 ops), got ops=" + opsBackOn);
            drainAndReturn(cpu.controller, normal.barrel, Items.COBBLESTONE, Items.STONE);
        });

        helper.runAfterDelay(65, () -> {
            var storage = cpu.controller.getGrid().getStorageService().getInventory();
            long stones = storage.extract(AEItemKey.of(Items.STONE), Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.empty());
            long cobbles = storage.extract(AEItemKey.of(Items.COBBLESTONE), Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.empty());
            helper.assertTrue(!cpu.controller.bigCrafting().busy(),
                    "BigCrafting order should finish cleanly, status=" + cpu.controller.bigCrafting().status());
            helper.assertTrue(stones == 5_000L && cobbles == 0L,
                    "BigCrafting must conserve exact 5,000 outputs with 0 leftover cobble, got stone="
                            + stones + " cobble=" + cobbles);
            helper.succeed();
        });
    }

    private static int bigCraftingOpsThisTick(TianshuSupercomputerControllerBlockEntity controller, long gameTime) {
        try {
            var field = controller.bigCrafting().getClass().getDeclaredField("budget");
            field.setAccessible(true);
            var budget = (com.moakiee.ae2lt.crafting.runtime.CraftingTickBudget) field.get(controller.bigCrafting());
            return budget.usedOperations(gameTime);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("Failed to inspect BigCraftingService tick budget", e);
        }
    }

    @GameTest(batch = "maintenanceYieldsOnlySharedProvider", template = "workstation_test", timeoutTicks = 100)
    public static void maintenanceYieldsOnlySharedProvider(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.ORDINARY);
    }

    @GameTest(batch = "ordinaryOrderCanUseAlternateProviderDuringExactOrder", template = "workstation_test", timeoutTicks = 100)
    public static void ordinaryOrderCanUseAlternateProviderDuringExactOrder(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.ALTERNATE);
    }

    @GameTest(batch = "exactOrderRespectsHigherOrdinaryOrder", template = "workstation_test", timeoutTicks = 100)
    public static void exactOrderRespectsHigherOrdinaryOrder(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.EXACT_LOW);
    }

    @GameTest(batch = "ordinaryRefusal", template = "workstation_test", timeoutTicks = 100)
    public static void ordinaryRefusalReleasesSharedProvider(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.ORDINARY_REFUSED);
    }

    @GameTest(batch = "exactRefusal", template = "workstation_test", timeoutTicks = 100)
    public static void exactRefusalReleasesSharedProvider(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.EXACT_REFUSED);
    }

    @GameTest(batch = "priorityCopyLimit", template = "workstation_test", timeoutTicks = 100)
    public static void copyLimitReleasesProviderInSamePool(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.COPY_LIMIT);
    }

    @GameTest(batch = "priorityBatchLimit", template = "workstation_test", timeoutTicks = 100)
    public static void batchLimitReleasesProviderInSamePool(GameTestHelper helper) {
        orderPriority(helper, PriorityCase.BATCH_LIMIT);
    }

    private enum PriorityCase { ORDINARY, ALTERNATE, EXACT_LOW, ORDINARY_REFUSED, EXACT_REFUSED, COPY_LIMIT, BATCH_LIMIT }

    private static void orderPriority(GameTestHelper helper, PriorityCase scenario) {
        boolean alternate = scenario == PriorityCase.ALTERNATE;
        boolean exact = alternate || scenario == PriorityCase.EXACT_LOW || scenario == PriorityCase.EXACT_REFUSED;
        boolean refusal = scenario == PriorityCase.ORDINARY_REFUSED || scenario == PriorityCase.EXACT_REFUSED;
        boolean samePool = scenario == PriorityCase.COPY_LIMIT || scenario == PriorityCase.BATCH_LIMIT;
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));
        var first = buildTianshu(level, origin, false);
        var second = buildTianshu(level, origin.above(8), true);
        first.controller.setAdaptiveBatchNormalProvidersEnabled(exact || scenario == PriorityCase.BATCH_LIMIT);
        second.controller.setAdaptiveBatchNormalProvidersEnabled(exact);
        var hub = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(hub, AEBlocks.ENERGY_CELL.block().defaultBlockState());
        var cell = (appeng.blockentity.networking.EnergyCellBlockEntity) level.getBlockEntity(hub);
        cell.injectAEPower(150000, Actionable.MODULATE);
        level.setBlockAndUpdate(hub.east(), AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(hub.east());
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));
        level.setBlockAndUpdate(hub.west(), AEBlocks.INTERFACE.block().defaultBlockState());
        var requester = (appeng.blockentity.misc.InterfaceBlockEntity) level.getBlockEntity(hub.west());
        var shared = placeNormalProviderWithBarrel(level, hub.south(2), Items.IRON_INGOT, Items.GOLD_INGOT);
        var other = placeNormalProviderWithBarrel(level, hub.south(2).east(2), Items.COAL, Items.DIAMOND);
        var copper = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.COPPER_INGOT), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.EMERALD), 1)));
        shared.provider.getLogic().getPatternInv().setItemDirect(1, copper.copy());
        shared.provider.getLogic().updatePatterns();
        if (alternate) {
            other.provider.getLogic().getPatternInv().setItemDirect(1, copper.copy());
            other.provider.getLogic().updatePatterns();
        }
        helper.runAfterDelay(5, () -> {
            first.controller.scanNow();
            second.controller.scanNow();
            var node = drive.getMainNode().getNode();
            GridHelper.createConnection(node, first.port.getMainNode().getNode());
            GridHelper.createConnection(node, second.port.getMainNode().getNode());
            GridHelper.createConnection(node, shared.provider.getMainNode().getNode());
            GridHelper.createConnection(node, other.provider.getMainNode().getNode());
        });
        helper.runAfterDelay(40, () -> {
            var grid = drive.getMainNode().getGrid();
            var crafting = grid.getCraftingService();
            for (var item : List.of(Items.COPPER_INGOT, Items.IRON_INGOT, Items.COAL)) {
                grid.getStorageService().getInventory().insert(AEItemKey.of(item), 64,
                        Actionable.MODULATE, IActionSource.empty());
            }
            var pool = first.controller.getTimeWheelCraftingCpuPool();
            var manual = OrderPriority.manual(IActionSource.empty(), 37);
            if (samePool) pool.reconfigure(4096, 15, 8, false);
            int ordinaryPriority = scenario == PriorityCase.EXACT_LOW ? 37 : -10;
            var copperPattern = shared.provider.getLogic().getAvailablePatterns().get(1);
            var result = pool.submitJob(grid,
                    planOf(copperPattern, Items.COPPER_INGOT, 1, Items.EMERALD, 1, 64),
                    ordinaryPriority == 37 ? manual : first.controller.getActionSource(),
                    ordinaryPriority == 37 ? null : first.controller.getInventoryMaintenance());
            helper.assertTrue(result.successful(), "ordinary order submitted " + result);
            var cpu = pool.getActiveCpus().getFirst();
            helper.assertTrue(cpu.orderPriority() == ordinaryPriority, "submission source sets order priority");
            if (samePool) {
                // The low order is visited first. A single high order can spend only half the copy capacity.
                var iron = shared.provider.getLogic().getAvailablePatterns().getFirst();
                helper.assertTrue(pool.submitJob(grid, planOf(iron, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 64),
                        manual, null).successful(), "high priority order in the same pool");
                pool.tickCraftingLogic(grid.getEnergyService(), crafting);
                pool.tickCraftingLogic(grid.getEnergyService(), crafting);
                helper.assertTrue(shared.barrel.getItem(0).is(Items.IRON_INGOT), "high priority goes first");
                helper.assertTrue(countItem(shared.barrel, Items.IRON_INGOT) == 8
                        && countItem(shared.barrel, Items.COPPER_INGOT) == 8, "both orders use their copy limits once");
                helper.succeed();
                return;
            }
            var independent = other.provider.getLogic().getAvailablePatterns().getFirst();
            helper.assertTrue(pool.submitJob(grid, planOf(independent, Items.COAL, 1, Items.DIAMOND, 1, 64),
                    OrderPriority.manual(IActionSource.empty(), -10), null).successful(), "independent order");
            var big = second.controller.bigCrafting();
            var otherPool = second.controller.getTimeWheelCraftingCpuPool();
            if (exact) {
                var gold = AEItemKey.of(Items.GOLD_INGOT);
                var amount = java.math.BigInteger.valueOf(64);
                var plan = big.preview(gold, amount, manual).join();
                helper.assertTrue(big.submit(gold, amount, plan, OrderPriority.manual(IActionSource.empty(), 12)),
                        "exact order submitted");
                helper.assertTrue(big.cpu().orderPriority() == 12, "exact order priority");
                var saved = big.job().save(level.registryAccess());
                helper.assertTrue(BigCraftingJob.load(saved, level.registryAccess()).orderPriority == 12,
                        "exact order priority restored");
            } else {
                var ironPattern = shared.provider.getLogic().getAvailablePatterns().getFirst();
                requester.setPriority(37);
                var machine = IActionSource.ofMachine(requester);
                helper.assertTrue(otherPool.submitJob(grid, planOf(ironPattern, Items.IRON_INGOT, 1,
                        Items.GOLD_INGOT, 1, 64), machine, null).successful(), "high priority machine order");
                requester.setPriority(0);
                var high = otherPool.getActiveCpus().getFirst();
                helper.assertTrue(high.orderPriority() == 37, "machine priority captured when submitted");
                var index = ProviderOrderPriorities.find(grid, (CraftingService) crafting, -10);
                var provider = shared.provider.getLogic();
                helper.assertTrue(index != null && index.yieldToHigher(provider, -10)
                        && !index.yieldToHigher(provider, 37), "only lower priorities yield");
                var logic = high.getCraftingLogic();
                logic.setJobSuspended(true);
                helper.assertFalse(index.yieldToHigher(provider, -10), "paused orders release the provider");
                logic.setJobSuspended(false);
                var iron = AEItemKey.of(Items.IRON_INGOT);
                var inv = logic.getInventory();
                helper.assertTrue(inv.extract(iron, 64, Actionable.MODULATE) == 64, "probe never consumes input");
                helper.assertFalse(index.yieldToHigher(provider, -10), "missing materials release the provider");
                inv.insert(iron, 64, Actionable.MODULATE);
                helper.assertTrue(index.yieldToHigher(provider, -10), "inputs restored within the tick");
                var energy = grid.getEnergyService();
                energy.extractAEPower(1_000_000, Actionable.MODULATE, PowerMultiplier.CONFIG);
                helper.assertFalse(index.yieldToHigher(provider, -10), "empty grid releases provider immediately");
                energy.injectPower(100000, Actionable.MODULATE);
                helper.assertTrue(index.yieldToHigher(provider, -10), "power restored without an inventory change");
            }
            if (refusal) {
                // Only copper fits. Let the high order try first and keep it running after refusal.
                for (int i = 1; i < shared.barrel.getContainerSize(); i++) {
                    shared.barrel.setItem(i, new ItemStack(Items.STONE, 64));
                }
                shared.barrel.setItem(0, new ItemStack(Items.COPPER_INGOT, 1));
                if (exact) big.tick();
                else otherPool.tickCraftingLogic(grid.getEnergyService(), crafting);
                pool.tickCraftingLogic(grid.getEnergyService(), crafting);
                helper.assertTrue(countItem(shared.barrel, Items.COPPER_INGOT) == 64, "refusal releases copper");
                shared.barrel.clearContent();
                return;
            }
            // Deliberately tick the lower priority controller first, before its competitor has run.
            if (scenario == PriorityCase.EXACT_LOW) {
                big.tick();
                helper.assertTrue(countItem(shared.barrel, Items.IRON_INGOT) == 0, "exact order yielded");
                pool.tickCraftingLogic(grid.getEnergyService(), crafting);
                helper.assertTrue(countItem(shared.barrel, Items.COPPER_INGOT) == 64, "manual order went first");
            } else {
                pool.tickCraftingLogic(grid.getEnergyService(), crafting);
                helper.assertTrue(countItem(shared.barrel, Items.COPPER_INGOT) == 0, "maintenance yielded");
                helper.assertTrue(countItem(other.barrel, Items.COPPER_INGOT) == (alternate ? 64 : 0),
                        "available alternate received the batch");
                if (exact) big.tick();
                else otherPool.tickCraftingLogic(grid.getEnergyService(), crafting);
                helper.assertTrue(countItem(shared.barrel, Items.IRON_INGOT) == 64, "higher order dispatched");
            }
            helper.assertTrue(countItem(other.barrel, Items.COAL) == 64, "unrelated provider continued");
        });
        if (samePool) return;
        if (refusal) {
            helper.runAfterDelay(52, () -> {
                helper.assertTrue(countItem(shared.barrel, Items.IRON_INGOT) == 64
                        && countItem(shared.barrel, Items.COPPER_INGOT) == 1, "both orders resume without duplicates");
                helper.succeed();
            });
            return;
        }
        helper.runAfterDelay(43, () -> {
            helper.assertTrue(countItem(shared.barrel, Items.COPPER_INGOT)
                    + countItem(other.barrel, Items.COPPER_INGOT) == 64, "released before outputs arrive");
            helper.assertTrue(countItem(shared.barrel, Items.IRON_INGOT) == 64, "no duplicate dispatch");
            var cpu = first.controller.getTimeWheelCraftingCpuPool().getActiveCpus().getFirst();
            var tag = new CompoundTag();
            cpu.writeToNBT(tag, level.registryAccess());
            // A second copy of the same link must never join the running order's grid.
            var detached = new TianshuSupercomputerControllerBlockEntity(origin, first.controller.getBlockState());
            detached.setLevel(level);
            var restored = new TimeWheelCraftingCPU(detached, 4096, 31, 64, false);
            restored.readFromNBT(tag, level.registryAccess());
            helper.assertTrue(restored.orderPriority() == cpu.orderPriority(), "priority restored");
            helper.succeed();
        });
    }

    private static void drainAndReturn(
            TianshuSupercomputerControllerBlockEntity controller,
            Container barrel,
            Item inputItem,
            Item outputItem) {
        var grid = controller.getGrid();
        if (grid == null) return;
        int moved = 0;
        for (int i = 0; i < barrel.getContainerSize(); i++) {
            var stack = barrel.getItem(i);
            if (!stack.isEmpty() && stack.is(inputItem)) {
                moved += stack.getCount();
                barrel.setItem(i, ItemStack.EMPTY);
            }
        }
        if (moved > 0) {
            grid.getStorageService().getInventory().insert(
                    AEItemKey.of(outputItem), moved, Actionable.MODULATE, IActionSource.empty());
        }
    }

    private record TianshuFixture(
            TianshuSupercomputerControllerBlockEntity controller,
            TianshuSupercomputerPortBlockEntity port) {}

    private record NormalProviderFixture(
            PatternProviderBlockEntity provider,
            Container barrel) {}

    private static TianshuFixture buildTianshu(ServerLevel level, BlockPos cpuPos, boolean multidimensional) {
        var facing = Direction.NORTH;
        for (int x = 0; x < 7; x++) {
            for (int y = 0; y < 7; y++) {
                for (int z = 0; z < 7; z++) {
                    var local = new BlockPos(x, y, z);
                    var blockState = switch (TianshuMultiblockTemplate.roleAt(local)) {
                        case CASING -> ModBlocks.TIANSHU_SUPERCOMPUTER_CASING.get().defaultBlockState();
                        case COOLING -> ModBlocks.PHASE_CHANGE_COOLING_UNIT.get().defaultBlockState();
                        case GLASS -> ModBlocks.TIANSHU_SUPERCOMPUTER_GLASS.get().defaultBlockState();
                        case CONTROLLER -> ModBlocks.TIANSHU_SUPERCOMPUTER_CONTROLLER.get().defaultBlockState()
                                .setValue(TianshuSupercomputerControllerBlock.FACING, facing);
                        case PORT_CANDIDATE -> (local.equals(TianshuMultiblockTemplate.LOWER_PORT)
                                ? ModBlocks.TIANSHU_SUPERCOMPUTER_PORT.get()
                                : ModBlocks.PHASE_CHANGE_COOLING_UNIT.get()).defaultBlockState();
                        case CORE_RESERVED -> (local.equals(new BlockPos(3, 3, 3))
                                ? (multidimensional
                                        ? ModBlocks.MULTIDIMENSIONAL_SUPERCOMPUTING_UNIT.get()
                                        : ModBlocks.BASELINE_SUPERCOMPUTING_UNIT.get())
                                : ModBlocks.TIANSHU_BLANK_UNIT.get()).defaultBlockState();
                        case IGNORED -> Blocks.AIR.defaultBlockState();
                    };
                    level.setBlockAndUpdate(TianshuMultiblockScanner.worldPos(cpuPos, local, facing), blockState);
                }
            }
        }
        var controller = (TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(cpuPos);
        controller.initializeIdentityFromItem(ItemStack.EMPTY);
        var portPos = TianshuMultiblockScanner.worldPos(cpuPos, TianshuMultiblockTemplate.LOWER_PORT, facing);
        var port = (TianshuSupercomputerPortBlockEntity) level.getBlockEntity(portPos);
        return new TianshuFixture(controller, port);
    }

    private static NormalProviderFixture placeNormalProviderWithBarrel(
            ServerLevel level, BlockPos pos, Item inputItem, Item outputItem) {
        return placeNormalProviderWithBarrel(level, pos, inputItem, 1, outputItem);
    }

    private static NormalProviderFixture placeTinyBufferProvider(ServerLevel level, BlockPos pos) {
        var fixture = placeNormalProviderWithBarrel(level, pos, Items.COBBLESTONE, 128, Items.STONE);
        for (int slot = 1; slot < fixture.barrel.getContainerSize(); slot++) {
            fixture.barrel.setItem(slot, new ItemStack(Items.DIRT, 64));
        }
        return fixture;
    }

    private static NormalProviderFixture placeNormalProviderWithBarrel(
            ServerLevel level, BlockPos pos, Item inputItem, long inputAmount, Item outputItem) {
        level.setBlockAndUpdate(pos, AEBlocks.PATTERN_PROVIDER.block().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
        level.setBlockAndUpdate(pos.below(), Blocks.BARREL.defaultBlockState());
        var provider = (PatternProviderBlockEntity) level.getBlockEntity(pos);
        var barrel = (Container) level.getBlockEntity(pos.below());
        barrel.clearContent();
        var encoded = PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(inputItem), inputAmount)),
                List.of(new GenericStack(AEItemKey.of(outputItem), 1)));
        provider.getLogic().getPatternInv().setItemDirect(0, encoded);
        provider.getLogic().updatePatterns();
        return new NormalProviderFixture(provider, barrel);
    }

    private static CraftingPlan planOf(
            IPatternDetails pattern, Item inItem, long inPerCopy, Item outItem, long outPerCopy, long copies) {
        var used = new KeyCounter();
        used.add(AEItemKey.of(inItem), inPerCopy * copies);
        return new CraftingPlan(
                new GenericStack(AEItemKey.of(outItem), outPerCopy * copies),
                512L,
                false,
                false,
                used,
                new KeyCounter(),
                new KeyCounter(),
                Map.of(pattern, copies));
    }

    private static int countItem(Container container, Item item) {
        int total = 0;
        for (int i = 0; i < container.getContainerSize(); i++) {
            var stack = container.getItem(i);
            if (!stack.isEmpty() && stack.is(item)) {
                total += stack.getCount();
            }
        }
        return total;
    }
}
