package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import com.moakiee.ae2lt.logic.railgun.RailgunDamageSource;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.AdventureEvents", remap = false)
abstract class MythicLootWeaponMixin {
    @ModifyExpressionValue(method = "drops", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getMainHandItem()Lnet/minecraft/world/item/ItemStack;"), require = 0)
    private ItemStack ae2lt$affixWeapon(ItemStack original, LivingDropsEvent event) {
        return event.getSource() instanceof RailgunDamageSource shot ? shot.getWeaponItem() : original;
    }
}
