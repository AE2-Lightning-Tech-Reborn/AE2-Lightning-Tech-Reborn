package com.moakiee.ae2lt.mixin;

import com.moakiee.ae2lt.recipe.RainbowPigmeeColoring;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.crafting.RecipeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Rebuild inferred uncolored families from the native server recipe map after reloads. */
@Mixin(RecipeManager.class)
public abstract class RainbowPigmeeRecipeManagerMixin {
    @Inject(method = "<init>",
            at = @At("RETURN"))
    private void ae2lt$bindRainbowColoring(HolderLookup.Provider registries, CallbackInfo ci) {
        RainbowPigmeeColoring.bindRecipes((RecipeManager) (Object) this, registries);
    }
}
