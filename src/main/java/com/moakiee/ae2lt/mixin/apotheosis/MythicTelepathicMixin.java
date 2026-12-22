package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;

import com.moakiee.ae2lt.logic.railgun.RailgunDamageSource;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.adventure.affix.effect.TelepathicAffix", remap = false)
abstract class MythicTelepathicMixin {
    @ModifyExpressionValue(method = "drops(Lnet/minecraftforge/event/entity/living/LivingDropsEvent;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;",
                    remap = true),
            require = 0)
    private static ItemStack ae2lt$killWeapon(ItemStack original, LivingDropsEvent event) {
        return event.getSource() instanceof RailgunDamageSource shot ? shot.getWeaponItem() : original;
    }
}
