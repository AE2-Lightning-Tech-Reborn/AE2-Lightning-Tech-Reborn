package com.moakiee.ae2lt.mixin;

import appeng.menu.AEBaseMenu;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.moakiee.ae2lt.logic.management.RemoteDeviceLocator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = AEBaseMenu.class, remap = false)
public abstract class RemoteDeviceMenuValidityMixin {
    @ModifyReturnValue(method = "isValidMenu", at = @At("RETURN"))
    private boolean ae2lt$validateRemoteSession(boolean original) {
        if (!original) return false;
        var menu = (AEBaseMenu) (Object) this;
        return !(menu.getLocator() instanceof RemoteDeviceLocator remote) || remote.valid(menu.getPlayer());
    }
}
