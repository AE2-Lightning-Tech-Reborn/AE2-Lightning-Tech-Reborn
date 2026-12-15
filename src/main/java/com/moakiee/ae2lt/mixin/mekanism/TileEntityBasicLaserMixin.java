package com.moakiee.ae2lt.mixin.mekanism;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import net.minecraft.world.entity.LivingEntity;

import mekanism.api.lasers.ILaserDissipation;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import com.moakiee.ae2lt.integration.mekanism.MekanismArmorIntegration;

/**
 * Captures native FE at the armor-dissipation step and credits Celestweave after commit.
 */
@Pseudo
@Mixin(targets = "mekanism.common.tile.laser.TileEntityBasicLaser", remap = false)
public abstract class TileEntityBasicLaserMixin {

    @WrapOperation(
            method = "fireLaser(Lnet/minecraft/server/level/ServerLevel;ILnet/neoforged/neoforge/transfer/transaction/TransactionContext;)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lmekanism/api/lasers/ILaserDissipation;getDissipationPercent()F"),
            require = 1)
    private float ae2lt$chargeCelestweaveFromAbsorbedLaser(
            ILaserDissipation dissipation,
            Operation<Float> original,
            @Local(name = "remainingEnergy") int remainingEnergy,
            @Local(argsOnly = true) TransactionContext transaction,
            @Local LivingEntity target) {
        float percent = original.call(dissipation);
        MekanismArmorIntegration.absorbLaserEnergy(
                dissipation,
                target,
                remainingEnergy,
                percent,
                transaction);
        return percent;
    }
}
