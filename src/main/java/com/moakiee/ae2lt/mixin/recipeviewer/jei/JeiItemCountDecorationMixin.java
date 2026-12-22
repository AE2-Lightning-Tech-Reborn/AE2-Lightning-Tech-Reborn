package com.moakiee.ae2lt.mixin.recipeviewer.jei;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.integration.jei.LargeStackJeiItemRenderer;
import mezz.jei.api.ingredients.IIngredientRenderer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

@Pseudo
@Mixin(targets = "mezz.jei.common.ingredients.DecoratingIngredientRenderer", remap = false)
public abstract class JeiItemCountDecorationMixin {
    @Shadow @Final private IIngredientRenderer<?> delegate;

    @WrapOperation(method = "renderDecoration", at = @At(value = "INVOKE",
            target = "Lmezz/jei/api/ingredients/rendering/IIngredientDecorator;render(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ljava/lang/Object;IILmezz/jei/api/ingredients/rendering/IIngredientRenderContext;)V"), require = 0)
    private void ae2lt$renderItemDecoration(@Coerce Object decorator, GuiGraphicsExtractor graphics, Object ingredient,
            int x, int y, @Coerce Object context, Operation<Void> original) {
        // Only the vanilla decoration pass needs a count of one. JEI also uses this stack for transfers.
        if (delegate instanceof LargeStackJeiItemRenderer && ingredient instanceof ItemStack stack
                && stack.getCount() > 1 && decorator.getClass().getName().equals("mezz.jei.library.render.ItemStackDecorator")) {
            ingredient = stack.copyWithCount(1);
        }
        original.call(decorator, graphics, ingredient, x, y, context);
    }
}
