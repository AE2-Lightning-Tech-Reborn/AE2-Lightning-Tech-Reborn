package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.slot.ItemHandlerSlot;
import com.moakiee.ae2lt.machine.lightningchamber.LargeStackItemHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;

/** A native slot with machine-sized storage and vanilla-sized direct extraction. */
public final class NativeMachineStackSlot extends ItemHandlerSlot {
    private final LargeStackItemHandler inventory;
    private final int index;

    public NativeMachineStackSlot(LargeStackItemHandler inventory, int index) {
        super(inventory, index);
        this.inventory = inventory;
        this.index = index;
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        // Vanilla drag must not shrink a legacy stack above today's slot limit; safeInsert enforces that limit.
        return Math.max(getMaxStackSize(), getItem().getCount());
    }

    @Override
    public void set(ItemStack stack) {
        inventory.setItemDirect(index, stack);
        setChanged();
    }

    @Override
    public ItemStack remove(int amount) {
        return super.remove(Math.min(amount, getItem().getMaxStackSize()));
    }

    @Override
    public ItemStack safeInsert(ItemStack stack, int increment) {
        if (!stack.isEmpty() && increment > 0 && mayPlace(stack)) {
            int offered = Math.min(increment, stack.getCount());
            var remainder = inventory.insertItem(index, stack.copyWithCount(offered), false);
            stack.shrink(offered - remainder.getCount());
        }
        return stack;
    }

    /** Only the vanilla paths that bypass bounded extraction need slot-specific handling. */
    public boolean clicked(AbstractContainerMenu menu, int button, ClickType click, Player player) {
        var stored = getItem();
        var carried = menu.getCarried();
        int directLimit = Math.min(stored.getMaxStackSize(), getMaxStackSize());
        if (click == ClickType.SWAP && stored.getCount() > directLimit) {
            if ((button >= 0 && button < 9 || button == 40) && mayPickup(player)) {
                var hotbar = player.getInventory().getItem(button);
                if (hotbar.isEmpty()) {
                    player.getInventory().setItem(button,
                            safeTake(stored.getMaxStackSize(), stored.getMaxStackSize(), player));
                } else if (mayPlace(hotbar) && ItemStack.isSameItemSameComponents(hotbar, stored)) {
                    var taken = safeTake(stored.getMaxStackSize(), stored.getMaxStackSize(), player);
                    var remainder = inventory.insertItem(index, hotbar, false);
                    player.getInventory().setItem(button, taken);
                    if (!remainder.isEmpty()) player.getInventory().placeItemBackInInventory(remainder);
                }
            }
            return true;
        }
        if (click == ClickType.PICKUP && stored.getCount() > directLimit
                && !carried.isEmpty() && !ItemStack.isSameItemSameComponents(carried, stored)) {
            // An oversized remainder cannot be replaced by a different carried stack.
            return true;
        }
        if (click == ClickType.PICKUP_ALL && !carried.isEmpty()
                && ItemStack.isSameItemSameComponents(carried, stored)) {
            int remaining = carried.getMaxStackSize() - carried.getCount();
            if (remaining > 0) carried.grow(safeTake(remaining, remaining, player).getCount());
            return true;
        }
        return false;
    }

    @Override
    public boolean allowModification(Player player) {
        return mayPickup(player);
    }
}
