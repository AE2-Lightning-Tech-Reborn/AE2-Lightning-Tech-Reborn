package com.moakiee.ae2lt.logic.provider;

import java.util.HashSet;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import appeng.api.behaviors.GenericInternalInventory;
import appeng.api.config.Actionable;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import com.moakiee.ae2lt.logic.energy.PowerCostUtil;
import com.moakiee.ae2lt.recipe.compat.ActionableInventoryTransfer;

/**
 * A read-empty wrapper around {@link UnlimitedReturnInventory} exposed via
 * the capability system. Automation (pipes, hoppers) sees every slot as empty
 * and can freely push items in; extraction is blocked.
 * <p>
 * The item and fluid views share one transaction journal across all faces.
 * AE2's default adapters would replace the apparently empty slot via setStack.
 * <p>
 * The real inventory data (for GUI, {@code injectIntoNetwork}, {@code addDrops})
 * is accessed directly through {@code logic.getReturnInv()}, bypassing this wrapper.
 */
public class InsertOnlyReturnInvWrapper implements GenericInternalInventory {

    private final UnlimitedReturnInventory delegate;
    private final OverloadedPatternProviderLogic logic;
    private final ActionableInventoryTransfer transfer;

    public InsertOnlyReturnInvWrapper(UnlimitedReturnInventory delegate,
                                      OverloadedPatternProviderLogic logic) {
        this.delegate = delegate;
        this.logic = logic;
        this.transfer = new ActionableInventoryTransfer(this, this::limitAfterPending);
    }

    public ActionableInventoryTransfer transfer() {
        return transfer;
    }

    private long limitAfterPending(int slot, AEKey key, long requested, boolean insertion,
                                   List<ActionableInventoryTransfer.Operation> pending) {
        if (!insertion || requested <= 0) return 0;
        if (pending.isEmpty()) return requested; // Already simulated against the live inventory.

        // A new resource needs one free type slot, even if several faces insert it.
        var newTypes = new HashSet<AEKey>();
        newTypes.add(key);
        double reservedPower = 0;
        long reservedAmount = 0;
        for (var op : pending) {
            newTypes.add(op.key());
            reservedPower += PowerCostUtil.cost(op.key(), op.amount());
            if (key.equals(op.key())) reservedAmount += op.amount();
        }

        int free = 0;
        for (int i = 0; i < delegate.size(); i++) {
            var stored = delegate.getKey(i);
            if (stored == null) {
                free++;
            } else {
                newTypes.remove(stored);
                if (key.equals(stored)) {
                    requested = Math.min(requested, Long.MAX_VALUE - delegate.getAmount(i) - reservedAmount);
                }
            }
        }
        if (newTypes.size() > free) return 0;
        return PowerCostUtil.maxAffordable(logic.getGridNode().getGrid(), key, requested, reservedPower);
    }

    @Override
    public int size() {
        return delegate.size();
    }

    @Override
    public @Nullable GenericStack getStack(int slot) {
        return null;
    }

    @Override
    public @Nullable AEKey getKey(int slot) {
        return null;
    }

    @Override
    public long getAmount(int slot) {
        return 0;
    }

    @Override
    public long getMaxAmount(AEKey key) {
        return Long.MAX_VALUE;
    }

    @Override
    public long getCapacity(AEKeyType space) {
        return Long.MAX_VALUE;
    }

    @Override
    public boolean canInsert() {
        return delegate.canInsert();
    }

    @Override
    public boolean canExtract() {
        return false;
    }

    @Override
    public boolean isSupportedType(AEKeyType type) {
        return true;
    }

    @Override
    public boolean isAllowedIn(int slot, AEKey what) {
        return delegate.isAllowedIn(slot, what);
    }

    @Override
    public long insert(int slot, AEKey what, long amount, Actionable mode) {
        if (what == null || amount <= 0 || !canInsert()) return 0;
        long affordable;
        try {
            affordable = logic.maxAffordableExternalReturn(what, amount);
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Cannot simulate return energy, deferring delivery: %s", failure);
            return 0;
        }
        if (affordable <= 0) return 0;
        long inserted = delegate.insert(slot, what, affordable, mode);
        if (inserted > 0 && mode == Actionable.MODULATE) {
            try {
                logic.consumeExternalReturnPower(what, inserted);
            } catch (RuntimeException | LinkageError failure) {
                // The inventory owns this quantity even if the grid cannot confirm payment.
                appeng.core.AELog.warn("[ae2lt] Return energy debit unconfirmed for %d accepted units: %s",
                        inserted, failure);
            }
        }
        return inserted;
    }

    @Override
    public long extract(int slot, AEKey what, long amount, Actionable mode) {
        return 0;
    }

    @Override
    public void setStack(int slot, @Nullable GenericStack stack) {
        // A write to this read-empty view must never replace buffered returns.
        if (stack != null) {
            insert(slot, stack.what(), stack.amount(), Actionable.MODULATE);
        }
    }

    @Override
    public void beginBatch() {
        delegate.beginBatch();
    }

    @Override
    public void endBatch() {
        delegate.endBatch();
    }

    @Override
    public void endBatchSuppressed() {
        delegate.endBatchSuppressed();
    }

    @Override
    public void onChange() {
        delegate.onChange();
    }

    @Override
    public void updateSnapshots(net.neoforged.neoforge.transfer.transaction.TransactionContext transaction) {
        delegate.updateSnapshots(transaction);
    }
}
