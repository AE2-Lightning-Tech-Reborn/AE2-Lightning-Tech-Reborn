package com.moakiee.ae2lt.mixin.client;

import java.util.function.Consumer;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.widgets.VerticalButtonBar;
import com.moakiee.ae2lt.client.provider.OverloadedPatternProviderScreen;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AE2 owns the single panel behind the native buttons and the provider's LDLib extension. */
@Mixin(value = VerticalButtonBar.class, remap = false)
public abstract class VerticalButtonBarLdlibMixin {
    @Unique private OverloadedPatternProviderScreen<?> ae2lt$provider;

    @Shadow private Rect2i bounds;

    @Inject(method = "populateScreen", at = @At("HEAD"))
    private void ae2lt$bindProviderToolbar(Consumer<AbstractWidget> widgets, Rect2i bounds,
                                         AEBaseScreen<?> owner, CallbackInfo ci) {
        ae2lt$provider = owner instanceof OverloadedPatternProviderScreen<?> provider ? provider : null;
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"))
    private void ae2lt$appendProviderControls(CallbackInfo ci) {
        if (ae2lt$provider != null) {
            bounds = ae2lt$provider.layoutToolbarExtension(bounds);
        }
    }
}
