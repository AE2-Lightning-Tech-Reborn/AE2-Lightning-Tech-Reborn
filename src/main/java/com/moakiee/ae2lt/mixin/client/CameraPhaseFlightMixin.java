package com.moakiee.ae2lt.mixin.client;

import net.minecraft.client.Minecraft;
import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Camera extraction owns spectator-style occlusion in 26.3; never change the real game mode. */
@Mixin(Camera.class)
public abstract class CameraPhaseFlightMixin {
    @ModifyExpressionValue(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;isSpectator()Z"))
    private boolean ae2lt$phaseFlightCulling(boolean spectator) {
        return spectator || PhaseFlightMovementGuard.isPhaseFlightActive(Minecraft.getInstance().player);
    }
}
