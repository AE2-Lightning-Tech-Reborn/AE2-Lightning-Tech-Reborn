package com.moakiee.ae2lt.mixin;

import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.lowdragmc.lowdraglib2.gui.sync.UISyncManager;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.logic.management.RemoteDeviceSession;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Check the session again when LDLib receives input or applies a binding. */
@Mixin(value = UISyncManager.class, remap = false)
abstract class RemoteMachineSyncGuardMixin {
    @Shadow @Final public ModularUI modularUI;

    @Inject(method = {"handEvent", "handEventReturn", "handleSyncPacket"}, at = @At("HEAD"), cancellable = true)
    private void ae2lt$checkRemoteSession(RegistryFriendlyByteBuf buffer, CallbackInfo ci) {
        if (modularUI.player instanceof ServerPlayer player
                && modularUI.getMenu() instanceof ModularUIContainerMenu menu
                && !RemoteDeviceSession.acceptPacket(player, menu)) {
            ci.cancel();
        }
    }
}
