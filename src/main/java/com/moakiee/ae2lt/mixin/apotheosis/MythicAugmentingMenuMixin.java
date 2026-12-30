package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingMenu;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.tiangong.MythicGuardedSlot;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;

/**
 * Prevents phase-managed equipment from being placed into or augmented by the
 * Apotheosis Augmenting Table. Hooks public menu methods instead of anonymous
 * slot subclasses, and re-validates on button execution so open menus cannot
 * bypass protection after phase switches or binding changes.
 */
@Pseudo
@Mixin(value = AugmentingMenu.class, remap = false)
abstract class MythicAugmentingMenuMixin {
    @WrapOperation(
            method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE",
                    target = "Ldev/shadowsoffire/apotheosis/affix/augmenting/AugmentingMenu;addSlot(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;",
                    ordinal = 0),
            require = 0)
    private Slot ae2lt$guardMainSlot(AugmentingMenu instance, Slot slot, Operation<Slot> original) {
        return original.call(instance, new MythicGuardedSlot(slot));
    }

    @Inject(method = "clickMenuButton(Lnet/minecraft/world/entity/player/Player;I)Z",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ae2lt$guardClick(Player player, int id, CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof AbstractContainerMenu menu && !menu.slots.isEmpty()) {
            ItemStack main = menu.getSlot(0).getItem();
            if (PhaseEnchantments.mythicProtected(main)) {
                cir.setReturnValue(false);
            }
        }
    }
}
