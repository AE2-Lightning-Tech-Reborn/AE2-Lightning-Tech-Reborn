package com.moakiee.ae2lt.test;

import com.moakiee.ae2lt.util.LegacyTransferBridge.MutableItemSlots;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Ordinary transactional slots exposed through the mod's simulated machine inventory contract. */
public class MachineItemSlots implements MutableItemSlots {
    private final ItemStacksResourceHandler contents;
    public MachineItemSlots(int slots) { contents = new ItemStacksResourceHandler(slots); }
    @Override public int getSlots() { return contents.size(); }
    @Override public int getSlotLimit(int slot) { return 64; }
    @Override public boolean isItemValid(int slot, ItemStack stack) { return true; }
    @Override public ItemStack getStackInSlot(int slot) { return contents.getResource(slot).toStack(contents.getAmountAsInt(slot)); }
    @Override public void setStackInSlot(int slot, ItemStack stack) { contents.set(slot, ItemResource.of(stack), stack.getCount()); }
    @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        if (stack.isEmpty() || !isItemValid(slot, stack)) return stack;
        try (var tx = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int room = Math.max(0, getSlotLimit(slot) - contents.getAmountAsInt(slot));
            int moved = contents.insert(slot, ItemResource.of(stack), Math.min(stack.getCount(), room), tx);
            if (!simulate) tx.commit();
            return stack.copyWithCount(stack.getCount() - moved);
        }
    }
    @Override public ItemStack extractItem(int slot, int amount, boolean simulate) {
        var resource = contents.getResource(slot);
        if (resource.isEmpty()) return ItemStack.EMPTY;
        try (var tx = Transaction.open(Transaction.getCurrentOpenedTransaction())) {
            int moved = contents.extract(slot, resource, amount, tx);
            if (!simulate) tx.commit();
            return resource.toStack(moved);
        }
    }
}
