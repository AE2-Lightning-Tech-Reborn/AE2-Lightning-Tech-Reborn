package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import dev.shadowsoffire.apotheosis.adventure.affix.reforging.ReforgingMenu;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.tiangong.MythicGuardedSlot;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;

/**
 * Prevents phase-managed equipment from being placed into or reforged in the
 * Apotheosis Reforging Table.
 */
@Pseudo
@Mixin(ReforgingMenu.class)
abstract class MythicReforgingMenuMixin {
    @WrapOperation(
            method = "<init>(ILnet/minecraft/world/entity/player/Inventory;Lnet/minecraft/core/BlockPos;)V",
            at = @At(value = "INVOKE",
                    target = "Ldev/shadowsoffire/apotheosis/adventure/affix/reforging/ReforgingMenu;addSlot(Lnet/minecraft/world/inventory/Slot;)Lnet/minecraft/world/inventory/Slot;",
                    ordinal = 0),
            require = 0)
    private Slot ae2lt$guardMainSlot(ReforgingMenu instance, Slot slot, Operation<Slot> original) {
        return original.call(instance, new MythicGuardedSlot(slot));
    }

    @Inject(method = "slotsChanged(Lnet/minecraft/world/Container;)V",
            at = @At("HEAD"), cancellable = true, require = 0)
    private void ae2lt$clearProtectedChoices(Container container, CallbackInfo ci) {
        if ((Object) this instanceof AbstractContainerMenu menu && menu.slots.size() >= 6) {
            ItemStack main = menu.getSlot(0).getItem();
            if (PhaseEnchantments.mythicProtected(main)) {
                for (int i = 3; i <= 5; i++) {
                    menu.getSlot(i).set(ItemStack.EMPTY);
                }
                ci.cancel();
            }
        }
    }
}
