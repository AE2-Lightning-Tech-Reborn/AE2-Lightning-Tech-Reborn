package com.moakiee.ae2lt.mixin.client;

import appeng.client.gui.AESubScreen;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.TerminalSettingsScreen;
import appeng.menu.me.common.MEStorageMenu;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.menu.TianshuMaintenanceMenu;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = TerminalSettingsScreen.class, remap = false)
public abstract class TianshuNativeTerminalSettingsLdlibMixin<M extends MEStorageMenu>
        extends AESubScreen<M, MEStorageScreen<M>> {
    @Unique private IGuiTexture ae2lt$background;

    protected TianshuNativeTerminalSettingsLdlibMixin(MEStorageScreen<M> parent, String stylePath) {
        super(parent, stylePath);
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void ae2lt$buildBackground(MEStorageScreen<M> parent, CallbackInfo ci) {
        if (menu instanceof TianshuMaintenanceMenu) {
            ae2lt$background = LdlibStyleSprite.background(style);
        }
    }

    @Override
    public void drawBG(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float ticks) {
        // This external AE2 host owns its controls and pre-slot background stage.
        if (ae2lt$background != null) {
            ae2lt$background.draw(graphics, mouseX, mouseY, x, y, imageWidth, imageHeight, ticks);
        } else {
            super.drawBG(graphics, x, y, mouseX, mouseY, ticks);
        }
    }
}
