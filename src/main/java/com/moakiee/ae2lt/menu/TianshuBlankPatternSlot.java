package com.moakiee.ae2lt.menu;

import appeng.api.inventories.InternalInventory;
import appeng.core.definitions.AEItems;
import appeng.menu.slot.RestrictedInputSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Tianshu supplies the output slot directly from ME. Some add-ons see a disabled
 * input as empty and withdraw a stack before attempting to fill it. Keep their
 * view occupied for the lifetime of this menu, including between encodes.
 */
public final class TianshuBlankPatternSlot extends RestrictedInputSlot {
    private static final int ROD_COUNT = 64;

    public TianshuBlankPatternSlot(InternalInventory inventory, int index) {
        super(PlacableItemType.BLANK_PATTERN, inventory, index);
        setSlotEnabled(false);
        setActive(false);
        setNotDraggable();
        setStackLimit(ROD_COUNT);
    }

    @Override
    public ItemStack getItem() {
        // A fresh, non-pattern stack cannot be spent by AE2 or mutated across reads.
        return new ItemStack(Items.LIGHTNING_ROD.weathering().unaffected(), ROD_COUNT);
    }

    @Override public ItemStack getDisplayStack() { return ItemStack.EMPTY; }
    @Override public boolean mayPlace(ItemStack stack) { return false; }
    @Override public boolean mayPickup(Player player) { return false; }
    @Override public ItemStack remove(int amount) { return ItemStack.EMPTY; }

    @Override
    public void initialize(ItemStack stack) {
        // AE2's initial client sync normally writes straight through to the host.
    }

    @Override
    public void set(ItemStack stack) {
        if (isRemote() || !AEItems.BLANK_PATTERN.is(stack)) return;
        // An add-on may write a real stack even without checking the slot. The
        // menu drains this persistent inventory back to ME on broadcast.
        var inventory = getInventory();
        if (inventory.getStackInSlot(getSlotIndex()).isEmpty()) {
            inventory.setItemDirect(getSlotIndex(), stack.copy());
        } else {
            // Never overwrite a pending return when the network cannot accept it.
            getMenu().getPlayerInventory().placeItemBackInInventory(stack.copy(), net.minecraft.util.Prediction.SERVER_ONLY);
        }
    }
}
