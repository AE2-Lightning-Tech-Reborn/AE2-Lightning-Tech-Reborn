package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;

import com.moakiee.ae2lt.logic.railgun.RailgunDamageSource;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apothic_enchanting.ApothEnchEvents", remap = false)
abstract class MythicEnchantLootMixin {
    @ModifyExpressionValue(method = {"drops", "dropsLowest"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/player/Player;getWeaponItem()Lnet/minecraft/world/item/ItemStack;"), require = 0)
    private ItemStack ae2lt$enchantmentWeapon(ItemStack original, LivingDropsEvent event) {
        return event.getSource() instanceof RailgunDamageSource shot ? shot.getWeaponItem() : original;
    }
}
