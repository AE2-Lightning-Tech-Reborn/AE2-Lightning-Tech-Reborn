package com.moakiee.ae2lt.mixin.ae2wtlib;

import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;
import de.mari_023.ae2wtlib.networking.c2s.TerminalSettingsPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TerminalSettingsPacket.class, remap = false)
public abstract class TerminalSettingsHudMixin {
    @Inject(method = "processPacketData(Lnet/minecraft/world/entity/player/Player;)V", at = @At("RETURN"), require = 1)
    private void ae2lt$checkHudAfterSettings(Player player, CallbackInfo ci) {
        if (player instanceof ServerPlayer serverPlayer) Ae2wtlibIntegration.checkIntegratedHudSelection(serverPlayer);
    }
}
