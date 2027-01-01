package com.moakiee.ae2lt.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.sugar.Local;
import com.llamalad7.mixinextras.sugar.ref.LocalFloatRef;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorDamageHandler;

/** Supplies the pre-processing damage stage that Forge 1.20.1 lacks. */
@Mixin(LivingEntity.class)
public abstract class LivingEntityIncomingDamageMixin {
    @Inject(
            method = "hurt",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;isSleeping()Z"),
            cancellable = true)
    private void ae2lt$applyIncomingDamage(
            DamageSource source,
            float amount,
            CallbackInfoReturnable<Boolean> cir,
            @Local(argsOnly = true) LocalFloatRef mutableAmount) {
        LivingEntity entity = (LivingEntity) (Object) this;
        var result = CelestweaveArmorDamageHandler.onIncomingDamage(entity, source, amount);
        if (result.canceled()) {
            cir.setReturnValue(false);
            return;
        }
        mutableAmount.set(result.amount());
    }
}
