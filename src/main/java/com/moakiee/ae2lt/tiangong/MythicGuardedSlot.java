package com.moakiee.ae2lt.tiangong;

import com.mojang.datafixers.util.Pair;
import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Thin forwarding Slot wrapper that rejects phase-managed equipment in {@link #mayPlace}
 * while delegating every other slot behavior to the original Apotheosis slot.
 */
public final class MythicGuardedSlot extends Slot {
    private final Slot delegate;

    public MythicGuardedSlot(Slot delegate) {
        super(delegate.container, delegate.getSlotIndex(), delegate.x, delegate.y);
        this.delegate = delegate;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        return !PhaseEnchantments.mythicProtected(stack) && delegate.mayPlace(stack);
    }

    @Override
    public ItemStack getItem() {
        return delegate.getItem();
    }

    @Override
    public boolean hasItem() {
        return delegate.hasItem();
    }

    @Override
    public void setByPlayer(ItemStack newStack, ItemStack oldStack) {
        delegate.setByPlayer(newStack, oldStack);
    }

    @Override
    public void set(ItemStack stack) {
        delegate.set(stack);
    }

    @Override
    public void setChanged() {
        delegate.setChanged();
    }

    @Override
    public int getMaxStackSize() {
        return delegate.getMaxStackSize();
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        return delegate.getMaxStackSize(stack);
    }

    @Override
    public @Nullable Pair<ResourceLocation, ResourceLocation> getNoItemIcon() {
        return delegate.getNoItemIcon();
    }

    @Override
    public ItemStack remove(int amount) {
        return delegate.remove(amount);
    }

    @Override
    public boolean mayPickup(Player player) {
        return delegate.mayPickup(player);
    }

    @Override
    public boolean isActive() {
        return delegate.isActive();
    }

    @Override
    public boolean isHighlightable() {
        return delegate.isHighlightable();
    }

    @Override
    public boolean isFake() {
        return delegate.isFake();
    }

    @Override
    public void onTake(Player player, ItemStack stack) {
        delegate.onTake(player, stack);
    }

    @Override
    public boolean isSameInventory(Slot other) {
        if (other instanceof MythicGuardedSlot guarded) {
            return delegate.isSameInventory(guarded.delegate);
        }
        return delegate.isSameInventory(other);
    }
}
