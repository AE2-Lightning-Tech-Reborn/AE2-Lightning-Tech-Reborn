package com.moakiee.ae2lt.mixin.ae2wtlib;

import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ContainerClickHudMixin {
    @Shadow public ServerPlayer player;

    @Inject(method = "handleContainerClick", at = @At("RETURN"), require = 1)
    private void ae2lt$checkHudAfterClick(ServerboundContainerClickPacket packet, CallbackInfo ci) {
        Ae2wtlibIntegration.checkIntegratedHudSelection(player);
    }
}
