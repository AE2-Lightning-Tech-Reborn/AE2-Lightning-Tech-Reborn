package com.moakiee.ae2lt.api.largefactory;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.RegistryAccess;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.SingleItemRecipe;

/**
 * Converts a Minecraft {@link RecipeHolder} belonging to a registered {@code RecipeType}
 * into an executable {@link LargeFactoryRecipeDefinition}.
 *
 * <p>Return {@code null} to skip a recipe that cannot be safely executed by the factory.
 */
@FunctionalInterface
public interface LargeFactoryRecipeAdapter {
    @Nullable
    LargeFactoryRecipeDefinition adapt(RecipeHolder<?> holder, RecipeManager manager);

    /**
     * Built-in adapter for vanilla and modded {@link AbstractCookingRecipe} types
     * (smelting, blasting, smoking, campfire cooking) using default lightning cost (1 HV).
     */
    static LargeFactoryRecipeAdapter cooking(long baseEnergy) {
        return cooking(baseEnergy, 1, 0);
    }

    /**
     * Built-in adapter for {@link AbstractCookingRecipe} types with explicit lightning costs.
     */
    static LargeFactoryRecipeAdapter cooking(long baseEnergy, long highVoltage, long extremeHighVoltage) {
        return (holder, manager) -> {
            if (!(holder.value() instanceof AbstractCookingRecipe cooking)) return null;
            var ingredients = java.util.List.of(cooking.input());
            if (ingredients.isEmpty() || ingredients.getFirst().isEmpty()) return null;
            var result = cooking.assemble(new net.minecraft.world.item.crafting.SingleRecipeInput(net.minecraft.world.item.ItemStack.EMPTY));
            if (result.isEmpty()) return null;
            return LargeFactoryRecipeDefinition.builder(holder.id().identifier())
                    .itemInput(ingredients.getFirst(), 1)
                    .itemOutput(result)
                    .energy(baseEnergy)
                    .lightning(highVoltage, extremeHighVoltage)
                    .build();
        };
    }

    /**
     * Built-in adapter for vanilla and modded {@link SingleItemRecipe} types (such as stonecutting)
     * using default lightning cost (1 HV).
     */
    static LargeFactoryRecipeAdapter singleItem(long baseEnergy) {
        return singleItem(baseEnergy, 1, 0);
    }

    /**
     * Built-in adapter for {@link SingleItemRecipe} types with explicit lightning costs.
     */
    static LargeFactoryRecipeAdapter singleItem(long baseEnergy, long highVoltage, long extremeHighVoltage) {
        return (holder, manager) -> {
            if (!(holder.value() instanceof SingleItemRecipe single)) return null;
            var ingredients = java.util.List.of(single.input());
            if (ingredients.isEmpty() || ingredients.getFirst().isEmpty()) return null;
            var result = single.assemble(new net.minecraft.world.item.crafting.SingleRecipeInput(net.minecraft.world.item.ItemStack.EMPTY));
            if (result.isEmpty()) return null;
            return LargeFactoryRecipeDefinition.builder(holder.id().identifier())
                    .itemInput(ingredients.getFirst(), 1)
                    .itemOutput(result)
                    .energy(baseEnergy)
                    .lightning(highVoltage, extremeHighVoltage)
                    .build();
        };
    }
}
