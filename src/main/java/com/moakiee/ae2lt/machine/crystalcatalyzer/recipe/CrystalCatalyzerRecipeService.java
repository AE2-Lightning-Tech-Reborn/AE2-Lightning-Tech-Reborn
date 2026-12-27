package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraftforge.fluids.FluidStack;

import com.moakiee.ae2lt.machine.crystalcatalyzer.CrystalCatalyzerInventory;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import com.moakiee.ae2lt.util.RecipeManagerByTypeAccess;

public final class CrystalCatalyzerRecipeService {
    private CrystalCatalyzerRecipeService() {
    }

    public static Optional<CrystalCatalyzerRecipeCandidate> findRecipe(
            @Nullable Level level,
            CrystalCatalyzerInventory inventory) {
        return findRecipe(level, inventory, Mode.CRYSTAL);
    }

    public static Optional<CrystalCatalyzerRecipeCandidate> findRecipe(
            @Nullable Level level,
            CrystalCatalyzerInventory inventory,
            Mode mode) {
        return findRecipe(level, inventory, mode, CrystalCatalyzerRecipe.defaultFluidInput(), false);
    }

    public static Optional<CrystalCatalyzerRecipeCandidate> findRecipe(
            @Nullable Level level,
            CrystalCatalyzerInventory inventory,
            Mode mode,
            FluidStack fluid,
            boolean waterOnly) {
        if (level == null) {
            return Optional.empty();
        }

        CrystalCatalyzerRecipeInput input = CrystalCatalyzerRecipeInput.fromMachine(inventory, fluid);
        CrystalCatalyzerRecipe fallback = null;
        for (CrystalCatalyzerRecipe recipe : getRecipes(level)) {
            if (recipe.mode() != mode || (waterOnly && !recipe.isWaterRecipe())) {
                continue;
            }
            if (fallback != null && !recipe.requiresMatrix()) continue;
            if (!recipe.matches(input, level) || recipe.getOutputTemplate().isEmpty()) continue;
            if (!input.hasMatrix() || recipe.requiresMatrix()) {
                return Optional.of(new CrystalCatalyzerRecipeCandidate(recipe));
            }
            // Preserve recipe order within each group, independent of datapack file names.
            fallback = recipe;
        }
        return Optional.ofNullable(fallback).map(CrystalCatalyzerRecipeCandidate::new);
    }

    public static Optional<CrystalCatalyzerRecipeCandidate> findRecipeById(
            @Nullable Level level,
            ResourceLocation recipeId) {
        if (level == null) {
            return Optional.empty();
        }
        var recipe = RecipeManagerByTypeAccess.findById(
                level.getRecipeManager(),
                ModRecipeTypes.CRYSTAL_CATALYZER_TYPE.get(),
                recipeId).orElse(null);
        return recipe == null ? Optional.empty() : Optional.of(new CrystalCatalyzerRecipeCandidate(recipe));
    }

    public static boolean isKnownCatalyst(@Nullable Level level, ItemStack stack) {
        return isKnownCatalyst(level, stack, Mode.CRYSTAL);
    }

    public static boolean isKnownCatalyst(@Nullable Level level, ItemStack stack, Mode mode) {
        return isKnownCatalyst(level, stack, mode, false);
    }

    public static boolean isKnownCatalyst(@Nullable Level level, ItemStack stack, Mode mode, boolean waterOnly) {
        return isKnownCatalyst(level, stack, mode, waterOnly, true);
    }

    public static boolean isKnownCatalyst(@Nullable Level level, ItemStack stack, Mode mode,
            boolean waterOnly, boolean supportsMatrix) {
        if (level == null || stack.isEmpty()) {
            return false;
        }
        for (CrystalCatalyzerRecipe recipe : getRecipes(level)) {
            if (recipe.mode() != mode || (waterOnly && !recipe.isWaterRecipe())) {
                continue;
            }
            if (recipe.requiresMatrix() && !supportsMatrix) continue;
            if (recipe.getOutputTemplate().isEmpty()) {
                continue;
            }
            var catalyst = recipe.catalyst();
            if (catalyst.isPresent() && catalyst.get().test(stack)) {
                return true;
            }
        }
        return false;
    }

    private static List<CrystalCatalyzerRecipe> getRecipes(Level level) {
        return level.getRecipeManager().getAllRecipesFor(ModRecipeTypes.CRYSTAL_CATALYZER_TYPE.get());
    }
}
