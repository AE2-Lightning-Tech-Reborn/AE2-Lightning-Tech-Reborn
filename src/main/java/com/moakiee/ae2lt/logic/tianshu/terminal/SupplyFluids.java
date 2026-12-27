package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply.Access;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;
import net.neoforged.neoforge.fluids.capability.IFluidHandlerItem;
import net.neoforged.neoforge.fluids.capability.wrappers.FluidBucketWrapper;
import org.jetbrains.annotations.Nullable;

public final class SupplyFluids {
    private static final Set<UUID> BUSY = new HashSet<>();
    private record Change(ItemStack result, int amount) {}

    private SupplyFluids() {}

    private static @Nullable IFluidHandlerItem handler(ItemStack stack) {
        return stack.isEmpty() ? null : stack.copyWithCount(1).getCapability(Capabilities.FluidHandler.ITEM);
    }

    public static @Nullable AEFluidKey sample(ItemStack stack) {
        var handler = handler(stack);
        if (handler == null) return null;
        for (int tank = 0; tank < handler.getTanks(); tank++) {
            var fluid = handler.getFluidInTank(tank);
            if (!fluid.isEmpty()) return AEFluidKey.of(fluid);
        }
        return null;
    }

    public static long amount(ItemStack stack, AEFluidKey key) {
        var handler = handler(stack);
        if (handler == null) return 0;
        long total = 0;
        for (int tank = 0; tank < handler.getTanks(); tank++) {
            var fluid = handler.getFluidInTank(tank);
            if (key.matches(fluid)) total += fluid.getAmount();
        }
        return total > Long.MAX_VALUE / stack.getCount() ? Long.MAX_VALUE : total * stack.getCount();
    }

    public static boolean canFill(ItemStack stack, AEFluidKey key) {
        return stack.getCount() == 1 && simulate(stack, key, Integer.MAX_VALUE, true) > 0;
    }

    private static int simulate(ItemStack stack, AEFluidKey key, int limit, boolean fill) {
        var handler = handler(stack);
        if (handler == null) return 0;
        var fluid = key.toStack(limit);
        if (fill) {
            if (handler.getClass() == FluidBucketWrapper.class && !fluid.getComponents().isEmpty()) return 0;
            return Math.clamp(handler.fill(fluid, FluidAction.SIMULATE), 0, limit);
        }
        var drained = handler.drain(fluid, FluidAction.SIMULATE);
        return key.matches(drained) ? Math.min(limit, drained.getAmount()) : 0;
    }

    private static Map<AEFluidKey, Long> contents(IFluidHandlerItem handler) {
        var contents = new HashMap<AEFluidKey, Long>();
        for (int tank = 0; tank < handler.getTanks(); tank++) {
            var fluid = handler.getFluidInTank(tank);
            if (!fluid.isEmpty()) contents.merge(AEFluidKey.of(fluid), (long) fluid.getAmount(), Long::sum);
        }
        return contents;
    }

    private static @Nullable Change prepare(ItemStack original, AEFluidKey key, int limit, boolean fill) {
        var handler = handler(original);
        if (handler == null || limit <= 0) return null;
        var expected = contents(handler);
        int moved;
        if (fill) {
            moved = handler.fill(key.toStack(limit), FluidAction.EXECUTE);
        } else {
            var drained = handler.drain(key.toStack(limit), FluidAction.EXECUTE);
            if (!key.matches(drained)) return null;
            moved = drained.getAmount();
        }
        var result = handler.getContainer();
        if (moved <= 0 || moved > limit || result.getCount() != 1 || ItemStack.matches(original, result)) return null;
        if (handler.getClass() == FluidBucketWrapper.class && result.isComponentsPatchEmpty()) {
            result = original.transmuteCopy(result.getItem());
        }
        expected.merge(key, fill ? (long) moved : -moved, Long::sum);
        expected.remove(key, 0L);
        var after = handler(result);
        if (after == null ? !expected.isEmpty() : !contents(after).equals(expected)) return null;
        return new Change(result, moved);
    }

    private static boolean allowed(Access access, AEFluidKey key) {
        return access.node().isActive() && access.visible().test(key);
    }

    private static boolean replaceable(Access access, Slot slot, ItemStack expected, ItemStack result) {
        var player = access.player();
        return ItemStack.matches(slot.getItem(), expected) && slot.mayPickup(player) && slot.mayPlace(result)
                && (!player.isUsingItem() || player.getUseItem() != slot.getItem());
    }

    public static long move(Access access, int slot, AEFluidKey key, long need) {
        var player = access.player();
        if (need == 0 || slot < 0 || slot > Inventory.SLOT_OFFHAND || access.profile().state.contains("pendingFluid")
                || access.profile().state.getLong("pendingMb") > 0 || !BUSY.add(player.getUUID())) return 0;
        try {
            var index = player.inventoryMenu.findSlot(player.getInventory(), slot);
            if (index.isEmpty() || !allowed(access, key)) return 0;
            var target = player.inventoryMenu.getSlot(index.getAsInt());
            var original = target.getItem().copy();
            if (original.getCount() != 1 || !replaceable(access, target, original, original)) return 0;
            boolean fill = need > 0;
            int limit = Math.abs(Math.clamp(need, -Integer.MAX_VALUE, Integer.MAX_VALUE));
            int possible = simulate(original, key, limit, fill);
            if (possible == 0) return 0;
            long available = fill
                    ? StorageHelper.poweredExtraction(access.energy(), access.storage(), key, possible, access.source(), Actionable.SIMULATE)
                    : StorageHelper.poweredInsert(access.energy(), access.storage(), key, possible, access.source(), Actionable.SIMULATE);
            if (available <= 0) return 0;
            var change = prepare(original, key, (int) Math.min(available, possible), fill);
            if (change == null || !allowed(access, key) || !replaceable(access, target, original, change.result)) return 0;
            return fill ? fill(access, key, target, original, change) : drain(access, key, target, original, change);
        } finally {
            BUSY.remove(player.getUUID());
        }
    }

    private static long fill(Access access, AEFluidKey key, Slot slot, ItemStack original, Change change) {
        long taken = StorageHelper.poweredExtraction(access.energy(), access.storage(), key, change.amount, access.source());
        if (taken <= 0) return 0;
        if (taken == change.amount && allowed(access, key) && replaceable(access, slot, original, change.result)) {
            slot.set(change.result);
            return taken;
        }
        long returned = allowed(access, key)
                ? StorageHelper.poweredInsert(access.energy(), access.storage(), key, taken, access.source()) : 0;
        if (returned < taken) retain(access, key, taken - returned);
        return 0;
    }

    private static long drain(Access access, AEFluidKey key, Slot slot, ItemStack original, Change change) {
        slot.set(change.result.copy());
        long stored = StorageHelper.poweredInsert(access.energy(), access.storage(), key, change.amount, access.source());
        if (stored == change.amount) return -stored;
        if (replaceable(access, slot, change.result, original)) {
            if (stored == 0) {
                slot.set(original);
                return 0;
            }
            var partial = prepare(original, key, (int) stored, false);
            if (partial != null && partial.amount == stored && replaceable(access, slot, change.result, partial.result)) {
                slot.set(partial.result);
                return -stored;
            }
            if (allowed(access, key) && StorageHelper.poweredExtraction(access.energy(), access.storage(), key,
                    stored, access.source(), Actionable.SIMULATE) == stored) {
                stored -= StorageHelper.poweredExtraction(access.energy(), access.storage(), key, stored, access.source());
                if (stored == 0 && replaceable(access, slot, change.result, original)) {
                    slot.set(original);
                    return 0;
                }
            }
        }
        retain(access, key, change.amount - stored);
        return -stored;
    }

    private static void retain(Access access, AEFluidKey key, long amount) {
        var state = access.profile().state;
        state.put("pendingFluid", key.toTagGeneric(access.player().registryAccess()));
        state.putLong("pendingMb", amount);
    }

    public static boolean settle(Access access) {
        var state = access.profile().state;
        long amount = state.getLong("pendingMb");
        if (!state.contains("pendingFluid")) return amount == 0;
        if (!BUSY.add(access.player().getUUID())) return false;
        try {
            if (!(AEKey.fromTagGeneric(access.player().registryAccess(), state.getCompound("pendingFluid")) instanceof AEFluidKey key)
                    || !allowed(access, key) || amount < 0) return false;
            if (amount > 0) amount -= StorageHelper.poweredInsert(access.energy(), access.storage(), key, amount, access.source());
            if (amount > 0) {
                state.putLong("pendingMb", amount);
                return false;
            }
            state.remove("pendingFluid");
            state.remove("pendingMb");
            return true;
        } finally {
            BUSY.remove(access.player().getUUID());
        }
    }
}
