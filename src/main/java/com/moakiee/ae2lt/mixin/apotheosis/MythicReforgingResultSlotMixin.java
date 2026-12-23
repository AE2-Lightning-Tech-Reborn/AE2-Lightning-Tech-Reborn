package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.tiangong.PhaseEnchantments;

/**
 * Re-checks the input slot before a reforging result can be picked up,
 * preventing stale previews from being claimed after phase/binding changes.
 */
@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.affix.reforging.ReforgingMenu$ReforgingResultSlot", remap = false)
abstract class MythicReforgingResultSlotMixin {
    @ModifyReturnValue(method = "mayPickup(Lnet/minecraft/world/entity/player/Player;)Z",
            at = @At("RETURN"), require = 0)
    private boolean ae2lt$blockProtectedPickup(boolean result, Player player) {
        if (!result) return false;
        if (player != null && player.containerMenu != null && !player.containerMenu.slots.isEmpty()) {
            Slot input = player.containerMenu.getSlot(0);
            if (PhaseEnchantments.mythicProtected(input.getItem())) {
                return false;
            }
        }
        return true;
    }
}
