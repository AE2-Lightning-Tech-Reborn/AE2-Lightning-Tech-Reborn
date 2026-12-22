package com.moakiee.ae2lt.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.server.level.ServerLevel;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorDamageHandler;

@Mixin(value = LivingEntity.class, priority = 900)
public abstract class LivingEntityShieldHitFeedbackMixin {
    @WrapOperation(
            method = "hurtServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/server/level/ServerLevel;broadcastDamageEvent(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/damagesource/DamageSource;)V"),
            require = 0)
    private void ae2lt$skipShieldDamageEvent(
            ServerLevel level,
            Entity entity,
            DamageSource source,
            Operation<Void> original) {
        if (entity instanceof LivingEntity living
                && CelestweaveArmorDamageHandler.shouldSuppressShieldHitFeedback(living)) {
            return;
        }
        original.call(level, entity, source);
    }

    @WrapOperation(
            method = "hurtServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;markHurt()V"))
    private void ae2lt$skipShieldMarkHurt(LivingEntity entity, Operation<Void> original) {
        if (CelestweaveArmorDamageHandler.shouldSuppressShieldHitFeedback(entity)) {
            return;
        }
        original.call(entity);
    }

    @WrapOperation(
            method = "dealDefaultKnockback",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;indicateDamage(DD)V"))
    private void ae2lt$skipShieldDamageIndication(
            LivingEntity entity,
            double x,
            double z,
            Operation<Void> original) {
        if (CelestweaveArmorDamageHandler.shouldSuppressShieldHitFeedback(entity)) {
            return;
        }
        original.call(entity, x, z);
    }

    @WrapOperation(
            method = "hurtServer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/LivingEntity;playHurtSound(Lnet/minecraft/world/damagesource/DamageSource;)V"),
            require = 0)
    private void ae2lt$skipShieldHurtSound(
            LivingEntity entity,
            DamageSource source,
            Operation<Void> original) {
        if (CelestweaveArmorDamageHandler.shouldSuppressShieldHitFeedback(entity)) {
            return;
        }
        original.call(entity, source);
    }

    @Inject(method = "hurtServer", at = @At("RETURN"))
    private void ae2lt$clearShieldHitFeedbackSuppression(
            ServerLevel level,
            DamageSource source,
            float amount,
            CallbackInfoReturnable<Boolean> cir) {
        LivingEntity entity = (LivingEntity) (Object) this;
        if (CelestweaveArmorDamageHandler.shouldSuppressShieldHitFeedback(entity)) {
            CelestweaveArmorDamageHandler.suppressShieldHitFeedback(entity);
        }
        CelestweaveArmorDamageHandler.clearSuppressShieldHitFeedback(entity);
    }
}
