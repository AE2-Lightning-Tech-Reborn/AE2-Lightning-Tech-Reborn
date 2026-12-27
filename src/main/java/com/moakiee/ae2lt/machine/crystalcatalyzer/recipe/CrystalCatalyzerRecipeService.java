package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;

import com.moakiee.ae2lt.machine.crystalcatalyzer.CrystalCatalyzerInventory;
import com.moakiee.ae2lt.registry.ModRecipeTypes;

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
        RecipeHolder<CrystalCatalyzerRecipe> fallback = null;
        for (RecipeHolder<CrystalCatalyzerRecipe> holder : getRecipes(level)) {
            CrystalCatalyzerRecipe recipe = holder.value();
            if (recipe.mode() != mode || (waterOnly && !recipe.isWaterRecipe())) {
                continue;
            }
            if (fallback != null && !recipe.requiresMatrix()) continue;
            if (!recipe.matches(input, level) || recipe.getOutputTemplate().isEmpty()) continue;
            if (!input.hasMatrix() || recipe.requiresMatrix()) {
                return Optional.of(new CrystalCatalyzerRecipeCandidate(holder));
            }
            // Preserve recipe order within each group, independent of datapack file names.
            fallback = holder;
        }
        return Optional.ofNullable(fallback).map(CrystalCatalyzerRecipeCandidate::new);
    }

    public static Optional<CrystalCatalyzerRecipeCandidate> findRecipeById(
            @Nullable Level level,
            net.minecraft.resources.Identifier recipeId) {
        if (level == null) {
            return Optional.empty();
        }
        return com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.manager(level)
                .byKey(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.RECIPE, recipeId))
                .flatMap(CrystalCatalyzerRecipeService::toCrystalCatalyzerCandidate);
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
        for (RecipeHolder<CrystalCatalyzerRecipe> holder : getRecipes(level)) {
            CrystalCatalyzerRecipe recipe = holder.value();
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

    private static List<RecipeHolder<CrystalCatalyzerRecipe>> getRecipes(Level level) {
        return com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.recipesOfType(com.moakiee.ae2lt.recipe.compat.LegacyRecipeAccess.manager(level), ModRecipeTypes.CRYSTAL_CATALYZER_TYPE.get());
    }

    private static Optional<CrystalCatalyzerRecipeCandidate> toCrystalCatalyzerCandidate(RecipeHolder<?> holder) {
        Recipe<?> recipe = holder.value();
        if (!(recipe instanceof CrystalCatalyzerRecipe crystalCatalyzerRecipe)
                || recipe.getType() != ModRecipeTypes.CRYSTAL_CATALYZER_TYPE.get()) {
            return Optional.empty();
        }

        return Optional.of(new CrystalCatalyzerRecipeCandidate(
                new RecipeHolder<>(holder.id(), crystalCatalyzerRecipe)));
    }
}
