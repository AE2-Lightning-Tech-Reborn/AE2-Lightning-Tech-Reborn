package com.moakiee.ae2lt.logic.provider;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.items.ItemStackHandler;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.MEStorage;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.me.storage.ExternalStorageFacade;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;

@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class ProviderOutputRecoveryGameTests {
    @GameTest(template = "wireless_io_empty")
    public static void filteredItemReturnRespectsComponentsAndBackpressure(GameTestHelper helper) {
        var items = new ItemStackHandler(3) {
            boolean locked;
            int simulations;

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                if (simulate) simulations++;
                return locked ? ItemStack.EMPTY : super.extractItem(slot, amount, simulate);
            }
        };
        var named = new ItemStack(Items.STONE, 3);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("reserve"));
        items.setStackInSlot(0, named);
        items.setStackInSlot(1, new ItemStack(Items.STONE, 8));
        items.setStackInSlot(2, new ItemStack(Items.DIRT, 5));
        var stone = AEItemKey.of(Items.STONE);
        var filter = new AllowedOutputFilter();
        filter.allowStrict(stone);
        filter.allowStrict(stone);
        var facade = ExternalStorageFacade.of(items);
        var sink = new MachineAdapter.OutputSink() {
            long room = 2;
            long received;

            @Override
            public long maxAccept(AEKey key, long available) {
                return Math.min(room, available);
            }

            @Override
            public long accept(AEKey key, long amount) {
                received += amount;
                room -= amount;
                return amount;
            }

            @Override
            public void acceptOverflow(AEKey key, long amount) {
                helper.fail("unexpected overflow");
            }

            OutputReturnResult collect(AllowedOutputFilter allowed) {
                return AE2NativeMachineAdapter.extractOutputsFromStorages(
                        List.of(facade), allowed, IActionSource.empty(), this, true);
            }
        };
        helper.assertTrue(sink.collect(filter) == OutputReturnResult.EXTRACTED && sink.received == 2
                && items.simulations == 1 && items.getStackInSlot(1).getCount() == 6, "partial exact return");
        helper.assertTrue(sink.collect(filter) == OutputReturnResult.BLOCKED, "full sink");
        sink.room = 64;
        items.locked = true;
        helper.assertTrue(sink.collect(filter) == OutputReturnResult.BLOCKED, "locked output");
        items.locked = false;
        helper.assertTrue(sink.collect(filter) == OutputReturnResult.EXTRACTED && sink.received == 8
                && sink.collect(filter) == OutputReturnResult.EMPTY && items.getStackInSlot(0).getCount() == 3,
                "strict filter extracted component variant");
        filter.allowIdOnly(stone);
        helper.assertTrue(sink.collect(filter) == OutputReturnResult.EXTRACTED && sink.received == 11,
                "ID-only variant skipped");
        var several = new AllowedOutputFilter();
        several.allowStrict(stone);
        several.allowStrict(AEItemKey.of(Items.DIRT));
        helper.assertTrue(several.singleStrictItem() == null && sink.collect(several) == OutputReturnResult.EXTRACTED
                && sink.received == 16, "multiple allowed keys");
        helper.succeed();
    }

    @GameTest(template = "wireless_io_empty")
    public static void returnMergePrefersExistingKeyOverEarlierHole(GameTestHelper helper) {
        var inventory = UnlimitedReturnInventory.create(() -> {}, null, 18);
        var stone = AEItemKey.of(Items.STONE);
        var dirt = AEItemKey.of(Items.DIRT);
        inventory.setStack(17, new GenericStack(stone, Long.MAX_VALUE - 2));
        helper.assertTrue(inventory.insert(0, stone, 5, Actionable.SIMULATE) == 2
                && inventory.getAmount(17) == Long.MAX_VALUE - 2, "simulation changed the second page");
        helper.assertTrue(inventory.insert(0, stone, 5, Actionable.MODULATE) == 2
                && inventory.insert(0, stone, 1, Actionable.MODULATE) == 0
                && inventory.getAmount(17) == Long.MAX_VALUE && inventory.getKey(0) == null,
                "same key split between pages");
        helper.assertTrue(inventory.insert(0, dirt, 3, Actionable.MODULATE) == 3
                && dirt.equals(inventory.getKey(0)), "new key skipped the first free slot");
        helper.succeed();
    }

    @GameTest(template = "wireless_io_empty")
    public static void networkInjectionCannotOverwriteAReentrantReturn(GameTestHelper helper) {
        var stone = AEItemKey.of(Items.STONE);
        var full = UnlimitedReturnInventory.create(() -> {}, null);
        full.insert(0, stone, 10, Actionable.MODULATE);
        var nested = new AtomicLong();
        var network = new MEStorage() {
            @Override public Component getDescription() { return Component.literal("return test"); }
            @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                nested.addAndGet(full.insert(0, stone, 5, Actionable.MODULATE));
                return 3;
            }
        };
        full.injectIntoNetwork(network, IActionSource.empty(), ignored -> {});
        helper.assertTrue(nested.get() == 0 && full.getAmount(0) == 7,
                "network callback accepted a return that was overwritten: " + nested.get());
        helper.assertTrue(full.insert(0, stone, 5, Actionable.MODULATE) == 5 && full.getAmount(0) == 12,
                "blocked callback cannot prevent the next return");
        helper.succeed();
    }

    @GameTest(template = "wireless_io_empty")
    public static void externalReturnKeepsReceiptsAcrossHostAndPowerFailures(GameTestHelper helper) {
        var stone = AEItemKey.of(Items.STONE);
        var outputs = new AllowedOutputFilter();
        outputs.allowStrict(stone);
        var debited = new AtomicLong();
        var state = ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState();
        var host = new OverloadedPatternProviderBlockEntity(helper.absolutePos(BlockPos.ZERO), state) {
            boolean failSimulation;
            boolean failSave;
            @Override protected PatternProviderLogic createLogic() {
                return new OverloadedPatternProviderLogic(getMainNode(), this, 36) {
                    @Override protected AllowedOutputFilter getOrBuildOutputFilter() { return outputs; }
                    @Override public long maxAffordableExternalReturn(AEKey key, long amount) {
                        if (failSimulation) throw new IllegalStateException("test simulation failure");
                        return Math.min(4, amount);
                    }
                    @Override public void consumeExternalReturnPower(AEKey key, long amount) {
                        debited.addAndGet(amount);
                        throw new IllegalStateException("test debit failure");
                    }
                };
            }
            @Override public void saveChanges() {
                if (failSave) throw new IllegalStateException("test host notification failure");
            }
        };
        var logic = (OverloadedPatternProviderLogic) host.getLogic();
        var full = (UnlimitedReturnInventory) logic.getInternalReturnInv();
        var view = new InsertOnlyReturnInvWrapper(full, logic);
        host.failSimulation = true;
        helper.assertTrue(view.insert(0, stone, 10, Actionable.MODULATE) == 0 && full.isEmpty(),
                "simulation failure must leave the entire offer with the caller");
        host.failSimulation = false;
        helper.assertTrue(view.insert(0, stone, 10, Actionable.SIMULATE) == 4 && debited.get() == 0 && full.isEmpty(),
                "simulation must not store or debit");
        helper.assertTrue(view.insert(0, stone, 10, Actionable.MODULATE) == 4 && full.getAmount(0) == 4,
                "failed debit replayed the first receipt");
        host.failSave = true;
        helper.assertTrue(view.insert(0, stone, 6, Actionable.MODULATE) == 4 && full.getAmount(0) == 8
                && debited.get() == 8, "failed save lost the receipt or skipped the debit");
        helper.succeed();
    }

    @GameTest(template = "wireless_io_empty")
    public static void returnBatchWakesOnFirstWriteAndResetsOnExit(GameTestHelper helper) {
        var notifications = new AtomicLong();
        var stone = AEItemKey.of(Items.STONE);
        var dirt = AEItemKey.of(Items.DIRT);
        var returns = new OverloadedReturnInventoryController(
                72, notifications::incrementAndGet, (slot, key) -> stone.equals(key));
        var full = returns.full();
        full.setStack(17, new GenericStack(stone, 1));
        helper.assertTrue(notifications.get() == 1, "standalone change did not notify immediately");
        returns.beginReturnBatch();
        try {
            helper.assertTrue(full.insert(0, stone, 2, Actionable.SIMULATE) == 2
                    && full.insert(0, dirt, 1, Actionable.MODULATE) == 0, "unexpected capacity");
        } finally {
            returns.endReturnBatch();
        }
        helper.assertTrue(notifications.get() == 1, "empty batch notified");
        var interruption = new IllegalStateException("interrupted dispatch");
        try {
            returns.beginReturnBatch();
            try {
                full.insert(0, stone, 2, Actionable.MODULATE);
                helper.assertTrue(notifications.get() == 2, "first real return failed to wake the grid");
                returns.beginReturnBatch();
                try {
                    full.insert(0, stone, 3, Actionable.MODULATE);
                } finally {
                    returns.endReturnBatch();
                }
                full.insert(0, stone, 4, Actionable.MODULATE);
                throw interruption;
            } finally {
                returns.endReturnBatch();
            }
        } catch (IllegalStateException expected) {
            if (expected != interruption) throw expected;
        }
        returns.setCurrentPage(1);
        helper.assertTrue(notifications.get() == 2 && returns.pageView().getAmount(8) == 10,
                "nested dispatch lost output or woke more than once");
        full.insert(0, stone, 1, Actionable.MODULATE);
        helper.assertTrue(notifications.get() == 3, "failed dispatch suppressed next external write");
        full.beginBatch();
        try {
            returns.beginReturnBatch();
            try {
                full.insert(0, stone, 1, Actionable.MODULATE);
            } finally {
                returns.endReturnBatch();
            }
            helper.assertTrue(notifications.get() == 3, "capability batch flushed early");
        } finally {
            full.endBatch();
        }
        helper.assertTrue(notifications.get() == 4 && full.getAmount(17) == 12,
                "capability batch failed to flush");
        helper.succeed();
    }

    @GameTest(template = "wireless_io_empty")
    public static void partialReturnSurvivesReload(GameTestHelper helper) {
        var key = AEItemKey.of(Items.STONE);
        var saved = new CompoundTag();
        var registries = helper.getLevel().registryAccess();
        var storage = new OverloadedProviderStorageController(null, null, 36);
        storage.retainOutput(key, 64);
        var returned = new AtomicLong();
        storage.drainOutputs((what, amount) -> amount, stack -> helper.fail("false unlock"),
                () -> helper.fail("failed delivery marked dirty"));
        storage.drainOutputs((what, amount) -> amount - 7, stack -> returned.addAndGet(stack.amount()), () -> {});
        helper.assertTrue(returned.get() == 7, "partial return");
        storage.writeToNBT(saved, registries);
        var restored = new OverloadedProviderStorageController(null, null, 36);
        restored.readPendingOutputs(saved, registries);
        helper.assertTrue(restored.hasPendingRestore(), "missing saved output");
        restored.drainOutputs((what, amount) -> {
            helper.assertTrue(key.equals(what) && amount == 57, "incorrect remainder");
            return 0;
        }, stack -> returned.addAndGet(stack.amount()), () -> {});
        helper.assertTrue(returned.get() == 64 && !restored.hasPendingRestore(), "incorrect total");
        var inventory = UnlimitedReturnInventory.create(() -> {}, null);
        inventory.insert(0, key, Long.MAX_VALUE - 3, Actionable.MODULATE);
        helper.assertTrue(inventory.insert(0, key, 64, Actionable.SIMULATE) == 3, "simulation overflow");
        helper.assertTrue(inventory.insert(0, key, 64, Actionable.MODULATE) == 3
                && inventory.getAmount(0) == Long.MAX_VALUE, "return amount overflow");
        helper.succeed();
    }
}
