package com.moakiee.ae2lt.mixin.recipeviewer.jei;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.entity.player.Player;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.client.compat.JeiRecipeTransferMetadata;
import com.moakiee.ae2lt.client.tianshu.TianshuDirectUploadClient;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import mezz.jei.api.gui.IRecipeLayoutDrawable;
import mezz.jei.api.recipe.transfer.IRecipeTransferManager;
import mezz.jei.gui.recipes.RecipeTransferButtonController;
import mezz.jei.gui.recipes.RecipesGui;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import java.util.function.Supplier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Preserve the transfer result and the existing screen callback on the 26.3 JEI controller. */
@Mixin(value = RecipeTransferButtonController.class, remap = false)
public abstract class JeiRecipeTransferButtonControllerMixin {
    @WrapOperation(method = "transferRecipe(ZZ)Z",
            at = @At(value = "INVOKE", target = "Lmezz/jei/common/transfer/RecipeTransferService;transferRecipe(Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;Lmezz/jei/api/gui/IRecipeLayoutDrawable;Lnet/minecraft/world/entity/player/Player;Z)Z"),
            require = 1)
    private static boolean ae2lt$contextTransfer(@Coerce Object service, AbstractContainerScreen<?> screen,
            IRecipeLayoutDrawable<?> layout, Player player, boolean maximum, Operation<Boolean> original) {
        return JeiRecipeTransferMetadata.withLayout(screen.getMenu(), layout,
                () -> original.call(service, screen, layout, player, maximum));
    }

    @WrapOperation(method = "transferRecipe(ZZ)Z",
            at = @At(value = "INVOKE", target = "Ljava/lang/Runnable;run()V"), require = 1)
    private static void ae2lt$keepRecipePageForDirectUpload(Runnable callback, Operation<Void> original) {
        if (!ae2lt$holdRecipePage(Minecraft.getInstance().gui.screen())) original.call(callback);
    }

    @Unique
    private static boolean ae2lt$holdRecipePage(Screen recipeScreen) {
        var player = Minecraft.getInstance().player;
        // Pinned recipes have their own success callback; always preserve it outside RecipesGui.
        return recipeScreen instanceof RecipesGui
                && Minecraft.getInstance().hasAltDown()
                && player != null
                && player.containerMenu instanceof TianshuPatternEncodingTermMenu menu
                && TianshuDirectUploadClient.holdRecipeScreen(menu, recipeScreen);
    }
}
