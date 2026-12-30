package com.moakiee.ae2lt.mixin.client;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.crafting.CraftAmountScreen;
import appeng.client.gui.style.ScreenStyle;
import appeng.menu.me.crafting.CraftAmountMenu;
import com.moakiee.ae2lt.client.crafting.AE2LtCraftAmountScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Routes AE2's CraftAmountScreen unconditionally to the LDLib editor. */
@Mixin(value = CraftAmountScreen.class, remap = false)
public abstract class BigCraftAmountScreenMixin extends AEBaseScreen<CraftAmountMenu> {
    protected BigCraftAmountScreenMixin(
            CraftAmountMenu m, Inventory i, Component t, ScreenStyle s) {
        super(m, i, t, s);
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"))
    private void ae2lt$routeToLdlib(CallbackInfo ci) {
        if (((Object) this).getClass() == CraftAmountScreen.class && menu.getWhatToCraft() != null) {
            switchToScreen(new AE2LtCraftAmountScreen(menu, getTitle(), style));
        }
    }
}
