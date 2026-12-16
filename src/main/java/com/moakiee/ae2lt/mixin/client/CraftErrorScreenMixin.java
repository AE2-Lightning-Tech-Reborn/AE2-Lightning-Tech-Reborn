package com.moakiee.ae2lt.mixin.client;

import appeng.client.gui.me.crafting.CraftErrorScreen;
import appeng.client.gui.me.crafting.CraftConfirmScreen;
import appeng.client.gui.AESubScreen;
import appeng.menu.me.crafting.CraftConfirmMenu;
import com.moakiee.ae2lt.client.crafting.AE2LtCraftConfirmScreen;
import com.moakiee.ae2lt.crafting.report.CraftingReportMenuState;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Preserves AE2's error controls while displaying server-side submission diagnostics. */
@Mixin(value = CraftErrorScreen.class, remap = false)
public abstract class CraftErrorScreenMixin extends AESubScreen<CraftConfirmMenu, CraftConfirmScreen> {
    protected CraftErrorScreenMixin(CraftConfirmScreen parent, String stylePath) {
        super(parent, stylePath);
    }

    @Unique
    private Component ae2lt$originalErrorText;

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/crafting/CraftErrorScreen;setTextContent("
                    + "Ljava/lang/String;Lnet/minecraft/network/chat/Component;)V"), index = 1)
    private Component ae2lt$submitErrorText(Component original) {
        ae2lt$originalErrorText = original;
        return ae2lt$errorText();
    }

    @Inject(method = "updateBeforeRender", at = @At("TAIL"))
    private void ae2lt$refreshSubmitErrorText(CallbackInfo ci) {
        setTextContent("errorText", ae2lt$errorText());
    }

    @Unique
    private Component ae2lt$errorText() {
        if (menu instanceof CraftingReportMenuState state) {
            var text = state.ae2lt$getSubmitErrorText();
            if (!text.getString().isEmpty()) return text;
        }
        return ae2lt$originalErrorText;
    }

    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/WidgetContainer;addButton(Ljava/lang/String;"
                    + "Lnet/minecraft/network/chat/Component;Ljava/lang/Runnable;)Lnet/minecraft/client/gui/components/Button;",
            ordinal = 0), index = 1)
    private Component ae2lt$replanLabel(Component original) {
        return ((CraftErrorScreen) (Object) this).getParent() instanceof AE2LtCraftConfirmScreen
                ? Component.translatable("gui.ae2lt.crafting_report.replan") : original;
    }
}
