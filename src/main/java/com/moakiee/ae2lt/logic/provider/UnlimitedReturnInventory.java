package com.moakiee.ae2lt.logic.provider;

import java.util.function.IntSupplier;

import org.jetbrains.annotations.Nullable;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.AEKeySlotFilter;
import appeng.helpers.patternprovider.PatternProviderReturnInventory;

/**
 * Return inventory (9 slots, or pages*9 for extended providers) with unlimited
 * per-type capacity and automatic same-type merging. Replaces the vanilla
 * 9-slot return inventory.
 * <p>
 * Insert-only: extraction is blocked to prevent players from using it
 * as storage. Items leave via {@link #injectIntoNetwork} (AE2 doWork)
 * or {@link #addDrops} (block broken).
 */
public class UnlimitedReturnInventory extends PatternProviderReturnInventory {

    private UnlimitedReturnInventory(Runnable listener) {
        super(listener);
    }

    public static UnlimitedReturnInventory create(Runnable listener,
                                                  @Nullable AEKeySlotFilter filter) {
        var inv = new UnlimitedReturnInventory(listener);
        if (filter != null) {
            inv.setFilter(filter);
        }
        return inv;
    }

    public static UnlimitedReturnInventory create(Runnable listener,
                                                  @Nullable AEKeySlotFilter filter,
                                                  int slots) {
        return create(new SizedListener(listener, slots), filter);
    }

    // The AE2 constructor only takes a listener. Carry the requested size through
    // that call without changing the default seen by unrelated providers.
    private record SizedListener(Runnable listener, int slots) implements Runnable, IntSupplier {
        @Override public int getAsInt() { return slots; }
        @Override public void run() {
            if (listener != null) listener.run();
        }
    }

    /**
     * Merge-insert: find an existing slot holding the same key and stack onto
     * it; otherwise use the first empty slot. If all type-slots are
     * occupied by different keys, reject the insert.
     */
    @Override
    public long insert(int slot, AEKey what, long amount, Actionable mode) {
        if (what == null || amount <= 0) return 0;
        // AE2 settles a network transfer after the storage callback returns.
        // Inserting into that same slot during the callback would be overwritten.
        if (!canInsert() || !isAllowedIn(slot, what)) return 0;

        // A hole before an existing key is only a fallback, even if that key is saturated.
        int firstEmpty = -1;
        for (int i = 0; i < size(); i++) {
            var key = getKey(i);
            if (key == null) {
                if (firstEmpty < 0) firstEmpty = i;
            } else if (what.equals(key)) {
                long stored = getAmount(i);
                long accepted = Math.min(amount, Long.MAX_VALUE - stored);
                if (accepted > 0 && mode == Actionable.MODULATE) {
                    setStack(i, new GenericStack(what, stored + accepted));
                }
                return accepted;
            }
        }
        if (firstEmpty < 0) return 0;
        if (mode == Actionable.MODULATE) {
            setStack(firstEmpty, new GenericStack(what, amount));
        }
        return amount;
    }

    @Override
    public long extract(int slot, AEKey what, long amount, Actionable mode) {
        return 0;
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public long getMaxAmount(AEKey key) {
        return Long.MAX_VALUE;
    }

    @Override
    public long getCapacity(AEKeyType space) {
        return Long.MAX_VALUE;
    }
}
