package com.moakiee.ae2lt.mixin;

import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerGamePacketListenerImpl.class)
abstract class SupplyContainerClickMixin {
    @Inject(method = "handleContainerClick", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;broadcastChanges()V", shift = At.Shift.AFTER),
            @At(value = "INVOKE", target = "Lnet/minecraft/world/inventory/AbstractContainerMenu;broadcastFullState()V", shift = At.Shift.AFTER)
    }, require = 2)
    private void ae2lt$afterContainerClick(ServerboundContainerClickPacket packet, CallbackInfo callback) {
        PersonalSupply.afterClick(((ServerGamePacketListenerImpl) (Object) this).player);
    }
}
