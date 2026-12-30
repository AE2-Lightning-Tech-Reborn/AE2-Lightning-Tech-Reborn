package com.moakiee.ae2lt.ui;

import appeng.api.inventories.InternalInventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandlerModifiable;

/** Exposes an AE2 {@link InternalInventory} (for example an upgrade inventory) as a modifiable item handler. */
public final class InternalInventoryHandler implements IItemHandlerModifiable {
    private final InternalInventory inventory;

    private InternalInventoryHandler(InternalInventory inventory) {
        this.inventory = inventory;
    }

    public static IItemHandlerModifiable of(InternalInventory inventory) {
        return inventory instanceof IItemHandlerModifiable modifiable ? modifiable
                : new InternalInventoryHandler(inventory);
    }

    /** The same slots with a smaller stack limit, for a slot that holds a single item as AE2's menu slot did. */
    public static IItemHandlerModifiable withSlotLimit(IItemHandlerModifiable handler, int limit) {
        return new IItemHandlerModifiable() {
            @Override
            public int getSlots() {
                return handler.getSlots();
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return handler.getStackInSlot(slot);
            }

            @Override
            public void setStackInSlot(int slot, ItemStack stack) {
                handler.setStackInSlot(slot, stack);
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return handler.insertItem(slot, stack, simulate);
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return handler.extractItem(slot, amount, simulate);
            }

            @Override
            public int getSlotLimit(int slot) {
                return Math.min(limit, handler.getSlotLimit(slot));
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return handler.isItemValid(slot, stack);
            }
        };
    }

    @Override
    public int getSlots() {
        return inventory.size();
    }

    @Override
    public ItemStack getStackInSlot(int slot) {
        return inventory.getStackInSlot(slot);
    }

    @Override
    public void setStackInSlot(int slot, ItemStack stack) {
        inventory.setItemDirect(slot, stack);
    }

    @Override
    public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
        return inventory.insertItem(slot, stack, simulate);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        return inventory.extractItem(slot, amount, simulate);
    }

    @Override
    public int getSlotLimit(int slot) {
        return inventory.getSlotLimit(slot);
    }

    @Override
    public boolean isItemValid(int slot, ItemStack stack) {
        return inventory.isItemValid(slot, stack);
    }
}
