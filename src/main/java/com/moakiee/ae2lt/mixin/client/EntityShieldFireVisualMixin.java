package com.moakiee.ae2lt.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.Entity;

import com.moakiee.ae2lt.client.equipment.CelestweaveShieldFireVisuals;

@Mixin(Entity.class)
public abstract class EntityShieldFireVisualMixin {
    @ModifyReturnValue(method = "displayFireAnimation", at = @At("RETURN"))
    private boolean ae2lt$hideShieldedPlayerFire(boolean original) {
        return original && !CelestweaveShieldFireVisuals.shouldHideFire((Entity) (Object) this);
    }
}
