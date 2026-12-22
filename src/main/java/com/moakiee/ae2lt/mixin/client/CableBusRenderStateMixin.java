package com.moakiee.ae2lt.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import appeng.client.render.cablebus.CableBusRenderState;

import com.moakiee.ae2lt.client.render.OverloadedCableRenderStateAccess;

@Mixin(value = CableBusRenderState.class, remap = false)
public class CableBusRenderStateMixin implements OverloadedCableRenderStateAccess {
    @Unique
    private boolean ae2lt$overloadedCable;

    @Override
    public boolean ae2lt$isOverloadedCable() {
        return ae2lt$overloadedCable;
    }

    @Override
    public void ae2lt$setOverloadedCable(boolean overloadedCable) {
        this.ae2lt$overloadedCable = overloadedCable;
    }

    @ModifyReturnValue(method = "hashCode", at = @At("RETURN"))
    private int ae2lt$includeOverloadedFlagInHash(int original) {
        return 31 * original + Boolean.hashCode(ae2lt$overloadedCable);
    }

    @ModifyReturnValue(method = "equals", at = @At("RETURN"))
    private boolean ae2lt$includeOverloadedFlagInEquals(boolean original, Object obj) {
        if (!original) {
            return false;
        }
        return obj instanceof OverloadedCableRenderStateAccess access
                && ae2lt$overloadedCable == access.ae2lt$isOverloadedCable();
    }
}
