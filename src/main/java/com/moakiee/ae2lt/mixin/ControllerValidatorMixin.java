package com.moakiee.ae2lt.mixin;

import java.util.Collection;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import appeng.api.networking.pathing.ControllerState;
import appeng.blockentity.networking.ControllerBlockEntity;
import appeng.me.pathfinding.ControllerValidator;

import com.moakiee.ae2lt.blockentity.OverloadedControllerBlockEntity;

/**
 * Forces {@link ControllerState#CONTROLLER_CONFLICT} when the grid contains
 * both overloaded and vanilla controllers.  Overloaded controllers must
 * operate on a dedicated network without vanilla controllers.
 */
@Mixin(value = ControllerValidator.class, remap = false)
public abstract class ControllerValidatorMixin {

    @ModifyReturnValue(method = "calculateState", at = @At("RETURN"))
    private static ControllerState ae2lt$forceMixedConflict(
            ControllerState original,
            Collection<ControllerBlockEntity> controllers) {

        if (original == ControllerState.NO_CONTROLLER) return original;

        boolean hasOverloaded = false;
        boolean hasVanilla = false;
        for (var c : controllers) {
            if (c instanceof OverloadedControllerBlockEntity) {
                hasOverloaded = true;
            } else {
                hasVanilla = true;
            }
            if (hasOverloaded && hasVanilla) {
                return ControllerState.CONTROLLER_CONFLICT;
            }
        }
        return original;
    }
}
