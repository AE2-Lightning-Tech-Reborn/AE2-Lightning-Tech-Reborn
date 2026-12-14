package com.moakiee.ae2lt.mixin.client;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.crafting.CraftingCPUScreen;
import com.moakiee.ae2lt.crafting.timewheel.SeedRecoveryMenuState;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value = CraftingCPUScreen.class, remap = false)
public abstract class CraftingCPURecoveryTitleMixin {
    @ModifyArg(method = "updateBeforeRender", at = @At(value = "INVOKE",
            target = "Lappeng/client/gui/me/crafting/CraftingCPUScreen;setTextContent(Ljava/lang/String;Lnet/minecraft/network/chat/Component;)V"),
            index = 1, require = 0)
    private Component ae2lt$seedRecoveryTitle(String id, Component original) {
        var menu = ((CraftingCPUScreen<?>) (Object) this).getMenu();
        if (!AEBaseScreen.TEXT_ID_DIALOG_TITLE.equals(id)
                || !(menu instanceof SeedRecoveryMenuState state) || !state.ae2lt$isRecoveringSeeds()) {
            return original;
        }
        var key = menu.isCantStoreItems()
                ? "gui.ae2lt.crafting_status.seed_storage_blocked"
                : "gui.ae2lt.crafting_status.seed_recovery";
        return Component.translatable(key).withStyle(ChatFormatting.DARK_RED);
    }
}
