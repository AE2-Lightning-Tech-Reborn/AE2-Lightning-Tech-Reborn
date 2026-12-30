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
 * Layer-3 GameTests for overloaded-provider batching, registered adapters, wireless orders, and priority scheduling.
 */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class TianshuDispatchOptimizationGameTests {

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
                helper.assertTrue(delta > 0 && delta < copies, "expected running order at checkpoint");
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

    @GameTest(template = "workstation_test", batch = "waitForProvider", timeoutTicks = 130)
    public static void providerWaitAndLocation(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1,2,1));
        var cpu = buildTianshu(level,origin,false);
        var hub = origin.offset(4,0,10);
        level.setBlockAndUpdate(hub, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(hub.east(), AEBlocks.DRIVE.block().defaultBlockState());
        var drive=(DriveBlockEntity)level.getBlockEntity(hub.east());
        drive.getInternalInventory().setItemDirect(0,new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));
        var fixture=placeNormalProviderWithBarrel(level, hub.south(2), Items.IRON_INGOT,Items.GOLD_INGOT);
        for(int i=0;i<fixture.barrel.getContainerSize();i++) fixture.barrel.setItem(i,new ItemStack(Items.DIRT,64));
        var pool=cpu.controller.getTimeWheelCraftingCpuPool();
        helper.runAfterDelay(5,()->{
            cpu.controller.scanNow();
            var node=drive.getMainNode().getNode();
            GridHelper.createConnection(node,cpu.port.getMainNode().getNode());
            GridHelper.createConnection(node,fixture.provider.getMainNode().getNode());
        });
        helper.runAfterDelay(40,()->{
            var grid=drive.getMainNode().getGrid();
            grid.getStorageService().getInventory().insert(AEItemKey.of(Items.IRON_INGOT),16,Actionable.MODULATE,IActionSource.empty());
            var pat=fixture.provider.getLogic().getAvailablePatterns().getFirst();
            helper.assertTrue(pool.submitJob(grid,planOf(pat,Items.IRON_INGOT,1,Items.GOLD_INGOT,1,16),
                    IActionSource.empty(),null).successful(),"wait order");
            pool.getActiveCpus().getFirst().getCraftingLogic().dispatchWaits(appeng.hooks.ticking.TickHandler.instance().getCurrentTick());
        });
        helper.runAfterDelay(54,()->{
            var waits=pool.getActiveCpus().getFirst().getCraftingLogic().dispatchWaits(appeng.hooks.ticking.TickHandler.instance().getCurrentTick());
            var wait=waits.get(AEItemKey.of(Items.GOLD_INGOT));
            helper.assertTrue(wait!=null && wait.providers().size()==1,"blocked provider not recorded "+waits);
            var location=wait.location(0,drive.getMainNode().getGrid());
            helper.assertTrue(location!=null && location.pos().equals(fixture.provider.getBlockPos()) && location.face()==-1,"wrong provider location");
            fixture.barrel.clearContent();
        });
        helper.runAfterDelay(82,()->{
            var waits=pool.getActiveCpus().getFirst().getCraftingLogic().dispatchWaits(appeng.hooks.ticking.TickHandler.instance().getCurrentTick());
            helper.assertTrue(waits.isEmpty() && countItem(fixture.barrel,Items.IRON_INGOT)==16,"accepted, waiting only for output");
            // Also verify part-based pattern provider preserves its cable face in DeviceLocation.
            var partPos = hub.south(2).east(2);
            level.setBlockAndUpdate(partPos.below(), Blocks.BARREL.defaultBlockState());
            var partBarrel = (Container) level.getBlockEntity(partPos.below());
            for (int i = 0; i < partBarrel.getContainerSize(); i++) partBarrel.setItem(i, new ItemStack(Items.DIRT, 64));
            appeng.api.parts.PartHelper.setPart(level, partPos, null, null,
                    appeng.core.definitions.AEParts.GLASS_CABLE.item(appeng.api.util.AEColor.TRANSPARENT));
            appeng.api.parts.PartHelper.setPart(level, partPos, Direction.DOWN, null,
                    appeng.core.definitions.AEParts.PATTERN_PROVIDER.asItem());
            var part = (appeng.parts.crafting.PatternProviderPart) appeng.api.parts.PartHelper.getPart(level, partPos, Direction.DOWN);
            var loc = com.moakiee.ae2lt.crafting.timewheel.DispatchWait.rejected(null, part.getLogic())
                    .location(0, drive.getMainNode().getGrid());
            helper.assertTrue(loc == null, "disconnected provider must not resolve location");
        });
        helper.runAfterDelay(88, () -> {
            var partPos = hub.south(2).east(2);
            var part = (appeng.parts.crafting.PatternProviderPart) appeng.api.parts.PartHelper.getPart(level, partPos, Direction.DOWN);
            GridHelper.createConnection(drive.getMainNode().getNode(), part.getMainNode().getNode());
        });
        helper.runAfterDelay(108, () -> {
            var partPos = hub.south(2).east(2);
            var part = (appeng.parts.crafting.PatternProviderPart) appeng.api.parts.PartHelper.getPart(level, partPos, Direction.DOWN);
            var loc = com.moakiee.ae2lt.crafting.timewheel.DispatchWait.rejected(null, part.getLogic())
                    .location(0, drive.getMainNode().getGrid());
            helper.assertTrue(loc != null && loc.pos().equals(partPos) && loc.face() == Direction.DOWN.ordinal(),
                    "cable-part provider must preserve face: " + loc);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 240)
    public static void overloadedProviderIndependentControl(GameTestHelper helper) {
        var level = helper.getLevel();
        var origin = helper.absolutePos(new BlockPos(1, 2, 1));

        var tianshuA = buildTianshu(level, origin, false);

        var tianshuB = buildTianshu(level, origin.offset(0, 8, 0), false);

        var backbone = origin.offset(4, 0, 10);
        level.setBlockAndUpdate(backbone, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drivePos = backbone.east();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.INFINITE_STORAGE_CELL.get()));

        // Overloaded provider #1: manually disabled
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

        // Overloaded provider #2: uses the default-on setting
        var opOnPos = backbone.offset(2, 0, 2);
        level.setBlockAndUpdate(opOnPos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.DOWN));
        level.setBlockAndUpdate(opOnPos.below(), Blocks.BARREL.defaultBlockState());
        var opOn = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(opOnPos);
        opOn.setProviderMode(OverloadedPatternProviderBlockEntity.ProviderMode.NORMAL);
        helper.assertTrue(opOn.isAdaptiveBatchEnabled(), "new overloaded provider defaults to ON");
        var barrelOn = (Container) level.getBlockEntity(opOnPos.below());
        opOn.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.COPPER_INGOT), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.EMERALD), 1))));
        opOn.getLogic().updatePatterns();

        helper.runAfterDelay(5, () -> {
            tianshuA.controller.scanNow();
            tianshuB.controller.scanNow();
            helper.assertTrue(tianshuA.controller.isFormed(), "Tianshu A formed: " + tianshuA.controller.issueText());
            helper.assertTrue(tianshuB.controller.isFormed(), "Tianshu B formed: " + tianshuB.controller.issueText());
        });

        helper.runAfterDelay(15, () -> {
            var hubNode = drive.getMainNode().getNode();
            var portANode = tianshuA.port.getMainNode().getNode();
            var portBNode = tianshuB.port.getMainNode().getNode();
            var opOffNode = opOff.getMainNode().getNode();
            var opOnNode = opOn.getMainNode().getNode();
            helper.assertTrue(hubNode != null && portANode != null && portBNode != null
                    && opOffNode != null && opOnNode != null,
                    "all grid nodes initialized: hub=" + (hubNode != null)
                            + " portA=" + (portANode != null) + " portB=" + (portBNode != null)
                            + " opOff=" + (opOffNode != null) + " opOn=" + (opOnNode != null));
            GridHelper.createConnection(hubNode, portANode);
            GridHelper.createConnection(hubNode, portBNode);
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

            helper.assertTrue(tianshuA.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(patOff, Items.IRON_INGOT, 1, Items.GOLD_INGOT, 1, 1024),
                    IActionSource.empty(), null).successful(), "submit to Tianshu A");
            helper.assertTrue(tianshuB.controller.getTimeWheelCraftingCpuPool().submitJob(
                    grid, planOf(patOn, Items.COPPER_INGOT, 1, Items.EMERALD, 1, 1024),
                    IActionSource.empty(), null).successful(), "submit to Tianshu B");
        });

        helper.runAfterDelay(46, () -> {
            int dispatchLimit = tianshuA.controller.getCoreProfile().parallelism();
            long copyLimit = tianshuB.controller.getCoreProfile().maxCopiesPerTick();
            int pushedOff = countItem(barrelOff, Items.IRON_INGOT);
            int pushedOn = countItem(barrelOn, Items.COPPER_INGOT);
            helper.assertTrue(pushedOff > 0 && pushedOff <= dispatchLimit,
                    "Overloaded provider with own switch OFF must stay single-copy (<=" + dispatchLimit + "/t) with Tianshu, got " + pushedOff);
            helper.assertTrue(pushedOn == copyLimit && copyLimit > dispatchLimit,
                    "Overloaded provider with own switch ON must batch-push copyLimit=" + copyLimit + " in 1 tick with Tianshu, got " + pushedOn);
            helper.succeed();
        });
    }

    @GameTest(template = "workstation_test", timeoutTicks = 200)
    public static void globalAdapterPriorityPreservedInRealWorld(GameTestHelper helper) {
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
                        "registered global adapter must handle the provider");
                helper.assertTrue(countItem(p.barrel, Items.IRON_INGOT) == 0,
                        "barrel must not receive fallback items when global adapter intercepted the push");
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
