package com.moakiee.ae2lt.machine.largeoverload;

import java.util.List;
import net.minecraftforge.fluids.FluidStack;


import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;

/** Shared view of an AE2CS recipe for factory execution and the JEI/EMI catalog. */
public record CrystalScienceRecipe(List<?> inputs,
        List<ItemStack> outputs, FluidStack fluidOutput, long energyAE) {
    // Some releases include the machine before introducing its dedicated recipe type.
    static boolean hasImplementation(LargeFactoryRecipeAccess.Process process) {
        try {
            Class.forName(implementationName(process), false, CrystalScienceRecipe.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError unavailable) {
            return false;
        }
    }

    private static String implementationName(LargeFactoryRecipeAccess.Process process) {
        return "io.github.lounode.ae2cs.common.recipe." + switch (process) {
            case CRYSTAL_AGGREGATOR -> "crystal_aggregator.CrystalAggregatorRecipe";
            case CRYSTAL_PULVERIZER -> "crystal_pulverizer.CrystalPulverizerRecipe";
            case CRYSTAL_INFUSER -> "crystal_infuser.CrystalInfuserRecipe";
            case PULSE_CENTRIFUGE -> "pulse_centrifuge.PulseCentrifugeRecipe";
            case RESONATING_AGGREGATOR_FACTORY -> "crystal_aggregator.ResonatingAggregatorFactoryRecipe";
            default -> throw new IllegalArgumentException("Unknown Crystal Science process " + process);
        };
    }

    public static CrystalScienceRecipe read(LargeFactoryRecipeAccess.Process process, Recipe<?> recipe)
            throws ReflectiveOperationException {
        var type = recipe.getClass();
        if (!type.getName().equals(implementationName(process))) {
            throw new IllegalArgumentException("Unrecognized Crystal Science recipe implementation " + type.getName());
        }

        List<?> inputs = switch (process) {
            case CRYSTAL_PULVERIZER, CRYSTAL_INFUSER, PULSE_CENTRIFUGE ->
                    List.of(type.getMethod("input").invoke(recipe));
            default -> ((List<?>) type.getMethod("required").invoke(recipe));
        };
        List<ItemStack> outputs = switch (process) {
            case CRYSTAL_INFUSER, PULSE_CENTRIFUGE -> ((List<?>) type.getMethod("results").invoke(recipe)).stream()
                    .map(ItemStack.class::cast).toList();
            default -> List.of((ItemStack) type.getMethod("result").invoke(recipe));
        };
        long energy = ((Number) type.getMethod("energyCost").invoke(recipe)).longValue();
        return new CrystalScienceRecipe(inputs, outputs, FluidStack.EMPTY, energy);
    }
}
