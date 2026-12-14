package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.GridHelper;
import appeng.api.networking.IGridConnection;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.networking.CreativeEnergyCellBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import com.moakiee.ae2lt.blockentity.TianshuSeedStorageBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerControllerBlockEntity;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.thunderbolt.core.crafting.algorithm.menu.AutoLoopSettings;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_deferred")
@PrefixGameTestTemplate(false)
public final class TianshuLoopOutageGameTests {
    private enum Outage { POWER, SPLIT, DETACHED_PRODUCT, DETACHED_SEED }
    private enum Action { FINISH, CANCEL, FORCE }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void loopResumesAfterPowerLoss(GameTestHelper h) {
        new Network(h).run(Outage.POWER, Action.FINISH);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void loopCancelledWithoutPower(GameTestHelper h) {
        new Network(h).run(Outage.POWER, Action.CANCEL);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void loopResumesAfterNetworkMerge(GameTestHelper h) {
        new Network(h).run(Outage.SPLIT, Action.FINISH);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void loopCancelledWhileDisconnected(GameTestHelper h) {
        new Network(h).run(Outage.SPLIT, Action.CANCEL);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void reinsertDetachedProductToResumeLoop(GameTestHelper h) {
        new Network(h).run(Outage.DETACHED_PRODUCT, Action.FINISH);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void reinsertDetachedProductToRecoverSeeds(GameTestHelper h) {
        new Network(h).run(Outage.DETACHED_PRODUCT, Action.CANCEL);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void forceCancelWhenDetachedDriveReceivedProduct(GameTestHelper h) {
        new Network(h).run(Outage.DETACHED_PRODUCT, Action.FORCE);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void reinsertDetachedSeedsToCompleteRecovery(GameTestHelper h) {
        new Network(h).run(Outage.DETACHED_SEED, Action.CANCEL);
    }

    @GameTest(template = "empty", timeoutTicks = 240)
    public static void mixedSeedLoansReturnToTheirSourcesAfterSplit(GameTestHelper h) {
        new Network(h).run(Outage.SPLIT, Action.CANCEL, 100);
    }

    // Only the processing machine is simulated. Its outputs must enter through the drive's current grid.
    private static final class Network implements ICraftingProvider {
        final GameTestHelper h;
        final AEItemKey seed = AEItemKey.of(Items.IRON_INGOT);
        final AEItemKey product = AEItemKey.of(Items.GOLD_INGOT);
        final TianshuSupercomputerControllerBlockEntity controller;
        final TianshuSupercomputerPortBlockEntity port;
        final DriveBlockEntity drive;
        final CreativeEnergyCellBlockEntity power;
        final List<IPatternDetails> patterns;
        IGridConnection supply, cable;
        TimeWheelCraftingCPU cpu;
        GenericStack pending;
        int dispatched;

        Network(GameTestHelper h) {
            this.h = h;
            var level = h.getLevel();
            var pos = h.absolutePos(new BlockPos(2, 7, 0));
            var facing = Direction.NORTH;
            TianshuJdbHarness.buildComplete(level, pos, facing);
            controller = (TianshuSupercomputerControllerBlockEntity) level.getBlockEntity(pos);
            controller.initializeIdentityFromItem(ItemStack.EMPTY);
            controller.scanNow();
            h.assertTrue(controller.isFormed(), "Tianshu formed " + controller.issueText());
            port = (TianshuSupercomputerPortBlockEntity) level.getBlockEntity(
                    TianshuMultiblockScanner.worldPos(pos, TianshuMultiblockTemplate.LOWER_PORT, facing));
            var seeds = (TianshuSeedStorageBlockEntity) level.getBlockEntity(
                    TianshuJdbHarness.coolingPosition(pos, facing, 1));
            seeds.getCellInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
            var base = pos.above(8);
            level.setBlockAndUpdate(base, AEBlocks.DRIVE.block().defaultBlockState());
            level.setBlockAndUpdate(base.east(2), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
            drive = (DriveBlockEntity) level.getBlockEntity(base);
            power = (CreativeEnergyCellBlockEntity) level.getBlockEntity(base.east(2));
            drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
            patterns = List.of(processing(seed, 200, product, 300), processing(product, 200, seed, 200));
            drive.getMainNode().addService(ICraftingProvider.class, this);
        }

        IPatternDetails processing(AEItemKey input, int count, AEItemKey output, int amount) {
            return PatternDetailsHelper.decodePattern(PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(input, count)), List.of(new GenericStack(output, amount))), h.getLevel());
        }

        @Override public List<IPatternDetails> getAvailablePatterns() { return patterns; }
        @Override public boolean isBusy() { return pending != null; }
        @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) {
            if (pending != null) return false;
            var input = details.getPrimaryOutput().what().equals(product) ? seed : product;
            h.assertTrue(inputs.length == 1 && inputs[0].get(input) == 200, "machine receives one complete batch");
            pending = details.getPrimaryOutput();
            dispatched++;
            return true;
        }

        void connect() {
            var node = drive.getMainNode().getNode();
            if (supply == null) supply = GridHelper.createConnection(node, power.getMainNode().getNode());
            if (cable == null) cable = GridHelper.createConnection(node, port.getMainNode().getNode());
        }

        void submit(int networkSeeds) {
            h.assertTrue(port.isLinkActive(), "powered Tianshu port");
            port.setAutoLoopSettings(new AutoLoopSettings(true, 64, true));
            int privateSeeds = 200 - networkSeeds;
            h.assertTrue(controller.insertReusableSeed(seed, privateSeeds, Actionable.MODULATE) == privateSeeds,
                    "load private seeds");
            var grid = port.getGrid();
            var plan = TianshuDeferredReturnsGameTests.planAutomaticLoop(h, grid, product, 300);
            var pool = controller.getTimeWheelCraftingCpuPool();
            var result = pool.submitJob(grid, plan, IActionSource.empty(), null);
            h.assertTrue(result.successful(), "submit automatic loop " + result);
            cpu = pool.getActiveCpus().getFirst();
        }

        void deliver() {
            if (pending == null) return;
            var grid = drive.getMainNode().getGrid();
            h.assertTrue(drive.getMainNode().isActive(), "machine can return to ME");
            long accepted = grid.getStorageService().getInventory().insert(
                    pending.what(), pending.amount(), Actionable.MODULATE, IActionSource.empty());
            h.assertTrue(accepted == pending.amount(), "whole batch accepted by network");
            pending = null;
        }

        long stored(AEKey key) {
            return drive.getMainNode().getGrid().getStorageService().getInventory()
                    .extract(key, Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.empty());
        }

        void run(Outage outage, Action action) {
            run(outage, action, 0);
        }

        void run(Outage outage, Action action, int networkSeeds) {
            boolean detached = outage == Outage.DETACHED_PRODUCT || outage == Outage.DETACHED_SEED;
            boolean recycling = outage == Outage.DETACHED_SEED;
            var batch = recycling ? new GenericStack(seed, 200) : new GenericStack(product, 300);
            int before = recycling ? 2 : 1;
            var sequence = h.startSequence().thenIdle(3).thenExecute(this::connect).thenIdle(35);
            if (networkSeeds > 0) {
                sequence.thenExecute(() -> {
                    var inventory = port.getGrid().getStorageService().getInventory();
                    h.assertTrue(inventory.insert(seed, networkSeeds, Actionable.MODULATE, IActionSource.empty())
                            == networkSeeds, "load ME seeds");
                }).thenIdle(10);
            }
            sequence.thenExecute(() -> submit(networkSeeds))
                    .thenWaitUntil(() -> h.assertTrue(pending != null, "first dispatch"));
            if (recycling) {
                sequence.thenExecute(this::deliver).thenWaitUntil(() -> h.assertTrue(pending != null, "seed dispatch"));
            }
            sequence.thenExecute(() -> {
                h.assertTrue(batch.equals(pending) && controller.reusableSeedAmount(seed) == 0
                        && stored(seed) == 0, "batch in flight");
                if (outage == Outage.POWER) {
                    supply.destroy();
                    supply = null;
                } else {
                    cable.destroy();
                    cable = null;
                }
            }).thenIdle(30).thenExecute(() -> {
                var network = drive.getMainNode().getGrid();
                boolean powerLoss = outage == Outage.POWER;
                h.assertTrue(network.getEnergyService().isNetworkPowered() != powerLoss, "drive power");
                h.assertTrue((port.getGrid() == network) == powerLoss, "actual network topology");
                h.assertTrue(!port.isLinkActive() && cpu.isBusy() && dispatched == before, "order retained offline");
                if (action != Action.FINISH) cpu.cancelJob();
                if (detached) {
                    deliver();
                    h.assertTrue(stored(batch.what()) == batch.amount(), "detached drive received the batch");
                }
            }).thenIdle(10).thenExecute(this::connect).thenIdle(35).thenExecute(() -> {
                h.assertTrue(port.isLinkActive() && port.getGrid() == drive.getMainNode().getGrid(), "reconnected");
                h.assertTrue(dispatched == before, "no duplicate dispatch before return");
            });
            if (detached) {
                sequence.thenIdle(200).thenExecute(() -> resolveDetachedBatch(batch, action));
            }
            sequence.thenExecuteFor(30, this::deliver).thenExecute(() -> verify(action, networkSeeds)).thenSucceed();
        }

        void resolveDetachedBatch(GenericStack batch, Action action) {
            // AE2 intercepts new insertions. Rejoining a grid does not replay items already on a cell.
            var logic = cpu.getCraftingLogic();
            h.assertTrue(logic.getWaitingFor(batch.what()) == batch.amount()
                    && stored(batch.what()) == batch.amount() && cpu.isBusy()
                    && controller.reusableSeedAmount(seed) == 0, "detached batch remains in ME until reinserted");
            h.assertTrue(logic.isSoftCancelling() == (action != Action.FINISH), "preserve cancellation state");
            if (action == Action.FORCE) {
                cpu.cancelJob();
                return;
            }
            var inventory = port.getGrid().getStorageService().getInventory();
            long taken = inventory.extract(batch.what(), batch.amount(), Actionable.MODULATE, IActionSource.empty());
            h.assertTrue(taken == batch.amount(), "withdraw only the detached batch");
            pending = new GenericStack(batch.what(), taken);
            deliver();
        }

        void verify(Action action, int networkSeeds) {
            var pool = controller.getTimeWheelCraftingCpuPool();
            h.assertTrue(!cpu.isBusy() && pool.getActiveCpus().isEmpty(), "CPU released");
            h.assertTrue(pool.getAvailableStorage() == pool.getTotalStorage(), "CPU bytes released");
            int privateSeeds = action == Action.FORCE ? 0 : 200 - networkSeeds;
            h.assertTrue(controller.reusableSeedAmount(seed) == privateSeeds && stored(seed) == networkSeeds,
                    "seed balance, private=" + controller.reusableSeedAmount(seed) + ", ME=" + stored(seed));
            h.assertTrue(stored(product) == (action == Action.CANCEL ? 100 : 300), "ME net output " + stored(product));
            int expected = switch (action) {
                case FINISH -> 6;
                case CANCEL -> 2;
                case FORCE -> 1;
            };
            h.assertTrue(pending == null && dispatched == expected, "dispatch count " + dispatched);
        }
    }
}
