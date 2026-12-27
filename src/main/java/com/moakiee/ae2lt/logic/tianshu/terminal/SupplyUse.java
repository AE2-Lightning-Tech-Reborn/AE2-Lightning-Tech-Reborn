package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.stacks.AEItemKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public record SupplyUse(int slot, AEItemKey key, int count) {
    private static int index(ServerPlayer player, InteractionHand hand) {
        return hand == InteractionHand.OFF_HAND ? Inventory.SLOT_OFFHAND : player.getInventory().getSelectedSlot();
    }

    @Nullable public static SupplyUse capture(ServerPlayer player, InteractionHand hand) {
        if (player.isCreative() || player.isSpectator() || !PersonalSupply.watching(player)) return null;
        ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty() || SupplyItems.reserved(stack)) return null;
        return new SupplyUse(index(player, hand), AEItemKey.of(stack), stack.getCount());
    }

    public void finish(ServerPlayer player, InteractionHand hand, boolean totem) {
        if (index(player, hand) != slot || !totem && player.isUsingItem()) return;
        var current = player.getItemInHand(hand);
        if (!current.isEmpty() && current.getCount() >= count && key.matches(current)) return;
        boolean regular = current.isEmpty() && key.toStack().getMaxStackSize() > 1;
        PersonalSupply.consumed(player, slot, key, regular, totem);
    }
}
