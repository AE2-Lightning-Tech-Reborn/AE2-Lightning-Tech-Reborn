package com.moakiee.ae2lt.integration.recipeviewer;

import com.moakiee.ae2lt.blockentity.CrystalCatalyzerBlockEntity;
import com.moakiee.ae2lt.machine.crystalcatalyzer.recipe.CrystalCatalyzerRecipe;
import net.minecraft.network.chat.Component;

public final class CrystalCatalyzerDisplay {
    private CrystalCatalyzerDisplay() { }

    public static Component time(CrystalCatalyzerRecipe recipe) {
        int ticks = recipe.durationTicks();
        String duration = ticks % 20 == 0 ? (ticks / 20) + "s" : ticks + "t";
        return Component.translatable("jei.ae2lt.crystal_catalyzer.time",
                Component.translatable(recipe.mode().translationKey()), duration);
    }

    public static Component matrix(CrystalCatalyzerRecipe recipe) {
        return recipe.requiresMatrix()
                ? Component.translatable("jei.ae2lt.crystal_catalyzer.matrix_required")
                : Component.translatable("jei.ae2lt.crystal_catalyzer.matrix_note",
                        CrystalCatalyzerBlockEntity.MATRIX_OUTPUT_MULTIPLIER);
    }
}
