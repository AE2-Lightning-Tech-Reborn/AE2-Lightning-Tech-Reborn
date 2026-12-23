package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;

import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.item.railgun.RailgunEnergyRules;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.logic.railgun.OverloadExecutionService;
import com.moakiee.ae2lt.logic.railgun.RailgunEnergyBuffer;
import com.moakiee.ae2lt.logic.railgun.RailgunTargetRules;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.TiangongItem;
import com.moakiee.ae2lt.tiangong.TiangongModuleStorage;

@Mixin(Player.class)
abstract class TiangongMeleeMixin {
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target =
            "Lnet/minecraft/world/entity/Entity;hurtOrSimulate(Lnet/minecraft/world/damagesource/DamageSource;F)Z"))
    private boolean ae2lt$directMelee(Entity target, DamageSource source, float damage, Operation<Boolean> original) {
        if (!((Object) this instanceof ServerPlayer player) || !(target instanceof LivingEntity living)
                || !(damage > 0) || !Float.isFinite(damage)) return original.call(target, source, damage);
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof TiangongItem) || Form.of(stack) == Form.RAILGUN || player.isAutoSpinAttack())
            return original.call(target, source, damage);
        var modules = TiangongModuleStorage.effective(stack);
        if (!modules.hasAnyExecution()) return original.call(target, source, damage);
        var settings = stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT);
        if (!RailgunTargetRules.canAffect(player, living, settings.allowsPlayerTargets(AE2LTCommonConfig.railgunDamagePlayers())))
            return original.call(target, source, damage);
        boolean multi = modules.hasMultidimensionalExecution();
        var mode = multi ? settings.executionMode().forMultidimensional() : settings.executionMode();
        if (!AE2LTCommonConfig.overloadExecutionEnabled() || mode == RailgunExecutionMode.OFF)
            return original.call(target, source, multi ? Float.MAX_VALUE : damage);
        if (mode == RailgunExecutionMode.PERCENTAGE) {
            double bonus = OverloadExecutionService.paidPercentageBonus(player, stack, living, AE2LTCommonConfig.railgunPercentageTier3());
            boolean hit = original.call(target, source, (float) Math.min(Float.MAX_VALUE, damage + bonus));
            if (!hit && bonus > 0) RailgunEnergyBuffer.refund(stack, RailgunEnergyRules.overloadExecutionCostFe());
            return hit;
        }
        float healthBefore = living.getHealth();
        boolean hit = original.call(target, source, damage);
        if (hit) OverloadExecutionService.meleeHit(player, stack, living, source, mode, multi, damage, healthBefore);
        return hit;
    }
}
