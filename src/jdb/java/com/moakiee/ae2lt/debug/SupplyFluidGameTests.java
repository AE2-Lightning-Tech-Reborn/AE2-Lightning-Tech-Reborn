package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply.Access;
import com.moakiee.ae2lt.logic.tianshu.terminal.SupplyFluids;
import com.moakiee.ae2lt.logic.tianshu.terminal.SupplyProfile;
import com.mojang.authlib.GameProfile;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

public final class SupplyFluidGameTests {
    private static final class ShortReceipts implements MEStorage {
        private final MEStorage storage;
        long insertLimit = Long.MAX_VALUE;
        long extractLimit = Long.MAX_VALUE;
        Runnable onExtract = () -> {};

        ShortReceipts(Access access) { storage = access.storage(); }

        @Override public Component getDescription() { return storage.getDescription(); }

        @Override
        public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (mode == Actionable.MODULATE) amount = Math.min(amount, insertLimit);
            return amount == 0 ? 0 : storage.insert(key, amount, mode, source);
        }

        @Override
        public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
            if (mode == Actionable.MODULATE) {
                onExtract.run();
                amount = Math.min(amount, extractLimit);
            }
            return amount == 0 ? 0 : storage.extract(key, amount, mode, source);
        }
    }

    private static void withDrive(GameTestHelper helper, Consumer<Access> check) {
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, AEBlocks.DRIVE.block());
        helper.setBlock(pos.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        DriveBlockEntity drive = helper.getBlockEntity(pos, DriveBlockEntity.class);
        drive.getInternalInventory().setItemDirect(0, AEItems.FLUID_CELL_1K.stack());
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "FluidSupplyQA"));
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(drive.getMainNode().isActive(), "ME drive online"))
                .thenExecute(() -> {
                    var node = drive.getMainNode().getNode();
                    var grid = node.getGrid();
                    check.accept(new Access(new SupplyProfile(player, "fluid", ItemStack.EMPTY), node,
                            grid.getStorageService().getInventory(), grid.getEnergyService(), IActionSource.ofPlayer(player), key -> true));
                }).thenSucceed();
    }

    private static long waterInMe(Access access) {
        return access.storage().extract(AEFluidKey.of(Fluids.WATER), 10000, Actionable.SIMULATE, access.source());
    }

    public static void fluidRuleUsesOnlyMarkedSlots(GameTestHelper helper) {
        withDrive(helper, access -> {
            var inventory = access.player().getInventory();
            var water = AEFluidKey.of(Fluids.WATER);
            inventory.setItem(9, new ItemStack(Items.WATER_BUCKET));
            inventory.setItem(10, new ItemStack(Items.BUCKET));
            inventory.setItem(40, new ItemStack(Items.BUCKET));
            access.storage().insert(water, 2000, Actionable.MODULATE, access.source());
            long mask = 1L << 40;
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", 9, 1000, 1000, 1000, 145, 0, 0, mask, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("once", -1, 0, 0, 0, 0, 0, 1), 0);
            helper.assertTrue(inventory.getItem(40).is(Items.WATER_BUCKET) && waterInMe(access) == 1000
                    && inventory.getItem(10).is(Items.BUCKET) && inventory.getItem(9).is(Items.WATER_BUCKET), "fluid sample and offhand refill");
            PersonalSupply.edit(access, new PersonalSupply.Edit("update", -1, 0, 0, 0, 18, 0, 2, mask, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("once", -1, 0, 0, 0, 0, 0, 3), 0);
            helper.assertTrue(inventory.getItem(40).is(Items.BUCKET) && waterInMe(access) == 2000
                    && inventory.getItem(9).is(Items.WATER_BUCKET), "return only the selected container fluid");
        });
    }

    public static void supplyWholeBucketsOnly(GameTestHelper helper) {
        withDrive(helper, access -> {
            var inventory = access.player().getInventory();
            var water = AEFluidKey.of(Fluids.WATER);
            var lava = AEFluidKey.of(Fluids.LAVA);
            var empty = new ItemStack(Items.BUCKET);
            empty.set(DataComponents.CUSTOM_NAME, Component.literal("QA"));
            inventory.setItem(40, empty);
            inventory.setItem(0, new ItemStack(Items.LAVA_BUCKET));
            helper.assertTrue(SupplyFluids.canFill(empty, water) && SupplyFluids.sample(empty) == null, "non-mutating bucket preview");
            var namedWater = water.toStack(1000);
            namedWater.set(DataComponents.CUSTOM_NAME, Component.literal("QA water"));
            helper.assertTrue(!SupplyFluids.canFill(empty, AEFluidKey.of(namedWater)), "a plain bucket cannot preserve fluid components");
            helper.assertTrue(access.storage().insert(water, 999, Actionable.MODULATE, access.source()) == 999, "seed fluid cell");
            helper.assertTrue(SupplyFluids.move(access, 40, water, 1000) == 0 && waterInMe(access) == 999
                    && inventory.getItem(40).is(Items.BUCKET), "insufficient ME stock leaves empty bucket untouched");
            access.storage().insert(water, 1, Actionable.MODULATE, access.source());
            var unpowered = new Access(access.profile(), access.node(), access.storage(), IEnergySource.empty(), access.source(), key -> true);
            var hidden = new Access(access.profile(), access.node(), access.storage(), access.energy(), access.source(), key -> false);
            helper.assertTrue(SupplyFluids.move(access, 40, water, 999) == 0 && SupplyFluids.move(unpowered, 40, water, 1000) == 0
                    && SupplyFluids.move(hidden, 40, water, 1000) == 0 && waterInMe(access) == 1000, "fraction, power and view gates");
            inventory.setItem(1, new ItemStack(Items.BUCKET, 2));
            inventory.setItem(39, new ItemStack(Items.BUCKET));
            helper.assertTrue(!SupplyFluids.canFill(inventory.getItem(1), water) && SupplyFluids.move(access, 1, water, 1000) == 0
                    && inventory.getItem(1).getCount() == 2 && SupplyFluids.move(access, 39, water, 1000) == 0, "no stack split or invalid armor");
            helper.assertTrue(SupplyFluids.move(access, 40, water, Long.MAX_VALUE) == 1000 && waterInMe(access) == 0
                    && inventory.getItem(40).is(Items.WATER_BUCKET) && water.equals(SupplyFluids.sample(inventory.getItem(40)))
                    && SupplyFluids.amount(inventory.getItem(40), water) == 1000, "fill offhand with a whole bucket");
            helper.assertTrue(SupplyFluids.move(access, 40, water, -999) == 0 && SupplyFluids.move(hidden, 40, water, -1000) == 0
                    && SupplyFluids.move(access, 40, lava, -1000) == 0, "no fractional or mismatched drain");
            helper.assertTrue(SupplyFluids.move(access, 40, water, Long.MIN_VALUE) == -1000 && waterInMe(access) == 1000
                    && ItemStack.matches(inventory.getItem(40), empty), "empty bucket and custom name survive return");
            helper.assertTrue(!SupplyFluids.canFill(inventory.getItem(0), water) && SupplyFluids.move(access, 0, water, 1000) == 0
                    && inventory.getItem(0).is(Items.LAVA_BUCKET) && waterInMe(access) == 1000, "do not overwrite another fluid");
        });
    }

    public static void supplyFluidEscrowSurvivesRetry(GameTestHelper helper) {
        withDrive(helper, access -> {
            var water = AEFluidKey.of(Fluids.WATER);
            var inventory = access.player().getInventory();
            inventory.setItem(8, new ItemStack(Items.BUCKET));
            access.storage().insert(water, 1000, Actionable.MODULATE, access.source());
            var receipts = new ShortReceipts(access);
            receipts.extractLimit = 400;
            receipts.insertLimit = 150;
            var limited = new Access(access.profile(), access.node(), receipts, access.energy(), access.source(), key -> true);
            helper.assertTrue(SupplyFluids.move(limited, 8, water, 1000) == 0 && waterInMe(access) == 750
                    && inventory.getItem(8).is(Items.BUCKET), "short extraction never creates a full bucket");
            var reloaded = new SupplyProfile(access.player(), access.id(), ItemStack.EMPTY);
            var hidden = new Access(reloaded, access.node(), receipts, access.energy(), access.source(), key -> false);
            helper.assertTrue(!SupplyFluids.settle(hidden) && waterInMe(access) == 750, "hidden escrow remains on original profile");
            var retry = new Access(reloaded, access.node(), receipts, access.energy(), access.source(), key -> true);
            helper.assertTrue(!SupplyFluids.settle(retry) && waterInMe(access) == 900, "partial settlement retains exactly 100 mB");
            helper.assertTrue(SupplyFluids.settle(retry) && SupplyFluids.settle(retry) && waterInMe(access) == 1000, "settlement is idempotent");
            receipts.extractLimit = 1000;
            receipts.insertLimit = 1000;
            receipts.onExtract = () -> inventory.setItem(8, new ItemStack(Items.DIAMOND));
            helper.assertTrue(SupplyFluids.move(retry, 8, water, 1000) == 0 && inventory.getItem(8).is(Items.DIAMOND)
                    && waterInMe(access) == 1000, "ME callback cannot overwrite a replacement stack");
            receipts.onExtract = () -> {};
            inventory.setItem(8, new ItemStack(Items.WATER_BUCKET));
            receipts.insertLimit = 300;
            helper.assertTrue(SupplyFluids.move(retry, 8, water, -1000) == 0 && inventory.getItem(8).is(Items.WATER_BUCKET)
                    && waterInMe(access) == 1000, "reverse a partial bucket deposit when ME can return it");
            receipts.extractLimit = 0;
            helper.assertTrue(SupplyFluids.move(retry, 8, water, -1000) == -300 && inventory.getItem(8).is(Items.BUCKET)
                    && waterInMe(access) == 1300, "when reversal fails, retain only the refused 700 mB");
            helper.assertTrue(SupplyFluids.move(access, 8, water, 1000) == 0 && SupplyFluids.settle(access)
                    && waterInMe(access) == 2000, "unsettled transfer blocks new moves and settles exactly once");
        });
    }
}
