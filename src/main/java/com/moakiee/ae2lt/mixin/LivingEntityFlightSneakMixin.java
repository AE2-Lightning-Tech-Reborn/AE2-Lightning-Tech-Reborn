package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.moakiee.ae2lt.celestweave.FlightSneakMovement;

@Mixin(LivingEntity.class)
public abstract class LivingEntityFlightSneakMixin {
    @ModifyReturnValue(method = "getFrictionInfluencedSpeed", at = @At("RETURN"))
    private float ae2lt$useSneakHoverSpeed(float original, float friction) {
        if ((Object) this instanceof Player player && FlightSneakMovement.isActive(player)) {
            return FlightSneakMovement.movementSpeed(player.getSpeed());
        }
        return original;
    }
}
