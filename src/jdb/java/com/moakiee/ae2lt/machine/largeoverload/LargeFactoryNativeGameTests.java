package com.moakiee.ae2lt.machine.largeoverload;

import java.util.UUID;

import appeng.api.config.PowerUnit;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.recipe.compat.LegacyValueIo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Exercises factory ownership and persistence with the registered native capabilities and AE keys. */
public final class LargeFactoryNativeGameTests {
    private static final BlockPos POS = new BlockPos(2, 2, 2);

    private LargeFactoryNativeGameTests() {}

    public static void ledgerKeepsNativeKeysLongAmountsAndExclusiveOwnership(GameTestHelper helper) {
        var level = helper.getLevel();
        var position = helper.absolutePos(POS);
        var id = UUID.randomUUID();
        var ledger = new LargeFactoryLedger();
        var account = ledger.claim(id, level, position);
        var named = new ItemStack(Items.DIAMOND);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Factory ledger"));
        account.resources.put(AEItemKey.of(named), 5_000_000_000L);
        account.resources.put(AEFluidKey.of(Fluids.WATER), 6_000_000_000L);
        account.resources.put(LightningKey.HIGH_VOLTAGE, 7_000_000_000L);
        account.resources.put(LightningKey.EXTREME_HIGH_VOLTAGE, 8_000_000_000L);
        account.origin = UUID.randomUUID();
        account.externalFE = 9_000_000_000L;
        account.energyCreditAE = 125;
        account.commitSequence = 10_000_000_000L;

        var restored = load(ledger.save(new CompoundTag(), level.registryAccess()), helper);
        check(restored.claim(id, level, position.offset(1, 0, 0)) == null, "another controller claimed owned resources");
        var claimed = restored.claim(id, level, position);
        check(claimed != null && claimed.resources.equals(account.resources), "native keys or long amounts changed on reload");
        check(account.origin.equals(claimed.origin) && claimed.commitSequence == account.commitSequence,
                "ledger origin or commit sequence changed on reload");
        restored.release(claimed);
        var parcelLedger = load(restored.save(new CompoundTag(), level.registryAccess()), helper);
        var parcel = parcelLedger.parcel(id);
        check(parcel != null && parcel.resources.equals(account.resources) && parcel.owner == null,
                "released resources lost their parcel ownership");
        check(parcel.externalFE == 0 && parcel.energyCreditAE == 125 + PowerUnit.FE.convertTo(PowerUnit.AE, 9_000_000_000L),
                "released FE credit changed on reload");
        check(parcelLedger.claim(id, level, position) == null, "a parcel became spendable by a controller");
        helper.succeed();
    }

    public static void processCoreCapabilityHonorsTransactionsAndRemoval(GameTestHelper helper) {
        var hatch = fixture(helper);
        var absolute = hatch.getBlockPos();
        var handler = helper.getLevel().getCapability(Capabilities.Item.BLOCK, absolute, Direction.UP);
        var core = ItemResource.of(LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.ASSEMBLY).get());
        check(handler != null && handler.size() == LargeFactoryConfig.processSlots(), "missing native process-core inventory");
        check(!handler.isValid(0, ItemResource.of(Items.STONE)), "ordinary items were accepted as process cores");
        try (var transaction = Transaction.openRoot()) {
            check(handler.insert(0, core, 2, transaction) == 1, "process-core slot limit was ignored");
            check(hatch.inventory().getStackInSlot(0).isEmpty(), "uncommitted input reached the inventory");
        }
        check(hatch.inventory().getStackInSlot(0).isEmpty(), "root rollback retained a process core");
        try (var root = Transaction.openRoot()) {
            try (var child = Transaction.open(root)) {
                check(handler.insert(0, core, 1, child) == 1, "nested insertion failed");
                child.commit();
            }
        }
        check(hatch.inventory().getStackInSlot(0).isEmpty(), "nested commit escaped root rollback");
        try (var transaction = Transaction.openRoot()) {
            check(handler.insert(0, core, 1, transaction) == 1, "committed insertion failed");
            transaction.commit();
        }
        check(core.matches(hatch.inventory().getStackInSlot(0)), "committed process core was lost");
        try (var transaction = Transaction.openRoot()) {
            check(handler.insert(1, core, 1, transaction) == 0, "duplicate process type was accepted");
        }
        helper.setBlock(POS, Blocks.AIR);
        check(hatch.inventory().getStackInSlot(0).isEmpty(), "removal retained a second copy in the hatch");
        int dropped = helper.getLevel().getEntitiesOfClass(ItemEntity.class, new AABB(absolute).inflate(1))
                .stream().filter(entity -> core.matches(entity.getItem())).mapToInt(entity -> entity.getItem().getCount()).sum();
        check(dropped == 1, "removal did not drop exactly the committed process core: " + dropped);
        check(helper.getLevel().getCapability(Capabilities.Item.BLOCK, absolute, Direction.UP) == null,
                "removed hatch still advertised a capability");
        helper.succeed();
    }

    public static void processCoreValueIoMigratesOldSlotCount(GameTestHelper helper) {
        var hatch = fixture(helper);
        var core = new ItemStack(LargeFactoryRegistration.PROCESS_CORES.get(LargeFactoryRecipeAccess.Process.CATALYZER).get());
        hatch.inventory().setStackInSlot(0, core);
        hatch.bind(helper.absolutePos(POS.offset(1, 0, 0)), UUID.randomUUID());
        var saved = hatch.saveWithoutMetadata(helper.getLevel().registryAccess());
        saved.getCompoundOrEmpty("ProcessCores").putInt("Size", 9);
        var restored = new LargeFactoryAuxBlockEntity(hatch.getBlockPos(), hatch.getBlockState());
        restored.setLevel(helper.getLevel());
        restored.loadWithComponents(LegacyValueIo.input(saved, helper.getLevel().registryAccess()));
        check(restored.inventory().getSlots() == 36, "legacy slot count replaced the current process-core capacity");
        check(ItemStack.matches(restored.inventory().getStackInSlot(0), core), "ValueIO reload lost the registered process core");
        check(restored.controller() == null, "reload retained a stale controller binding");
        helper.succeed();
    }

    private static LargeFactoryAuxBlockEntity fixture(GameTestHelper helper) {
        helper.setBlock(POS, LargeFactoryRegistration.block(LargeFactoryComponent.PROCESS_CORE_HATCH));
        return helper.getBlockEntity(POS, LargeFactoryAuxBlockEntity.class);
    }

    private static LargeFactoryLedger load(CompoundTag tag, GameTestHelper helper) {
        try {
            var method = LargeFactoryLedger.class.getDeclaredMethod("load", CompoundTag.class, net.minecraft.core.HolderLookup.Provider.class);
            method.setAccessible(true);
            return (LargeFactoryLedger) method.invoke(null, tag, helper.getLevel().registryAccess());
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Factory ledger reload failed", exception);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
