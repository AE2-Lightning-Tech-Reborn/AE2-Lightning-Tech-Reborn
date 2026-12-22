package com.moakiee.ae2lt.mixin.big;

import appeng.menu.AEBaseMenu;
import com.moakiee.ae2lt.crafting.big.BigAmountMenu;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Refreshes BigAmountMenu availability on broadcast without overriding CraftAmountMenu#broadcastChanges. */
@Mixin(value = AEBaseMenu.class, remap = false)
public abstract class BigCraftAmountBroadcastMixin {
    @Inject(method = "broadcastChanges", at = @At("HEAD"))
    private void ae2lt$refreshBigCraftAmountAvailability(CallbackInfo ci) {
        if ((Object) this instanceof BigAmountMenu menu) {
            menu.ae2lt$refreshAvailability();
        }
    }
}
