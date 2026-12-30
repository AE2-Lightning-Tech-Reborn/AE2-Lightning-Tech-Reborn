package com.moakiee.ae2lt.logic.provider;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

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
import appeng.me.storage.ExternalStorageFacade;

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
