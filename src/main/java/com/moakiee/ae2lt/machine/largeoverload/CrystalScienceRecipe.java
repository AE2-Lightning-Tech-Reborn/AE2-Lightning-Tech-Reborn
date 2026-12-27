package com.moakiee.ae2lt.machine.largeoverload;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Recipe;
import net.neoforged.neoforge.common.crafting.SizedIngredient;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.crafting.SizedFluidIngredient;

/** Shared view of an AE2CS recipe for factory execution and the JEI/EMI catalog. */
public record CrystalScienceRecipe(List<SizedIngredient> inputs, @Nullable SizedFluidIngredient fluidInput,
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

    private static ItemStack stack(Object result) {
        return result instanceof net.minecraft.world.item.ItemStackTemplate template ? template.create() : (ItemStack) result;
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

        List<SizedIngredient> inputs = switch (process) {
            case CRYSTAL_PULVERIZER, CRYSTAL_INFUSER, PULSE_CENTRIFUGE ->
                    List.of((SizedIngredient) type.getMethod("input").invoke(recipe));
            default -> ((List<?>) type.getMethod("required").invoke(recipe)).stream()
                    .map(SizedIngredient.class::cast).toList();
        };
        List<ItemStack> outputs = switch (process) {
            case CRYSTAL_INFUSER, PULSE_CENTRIFUGE -> ((List<?>) type.getMethod("results").invoke(recipe)).stream()
                    .map(CrystalScienceRecipe::stack).toList();
            default -> List.of(stack(type.getMethod("result").invoke(recipe)));
        };
        SizedFluidIngredient in = null;
        FluidStack out = FluidStack.EMPTY;
        switch (process) {
            case CRYSTAL_AGGREGATOR, CRYSTAL_PULVERIZER, RESONATING_AGGREGATOR_FACTORY -> {
                try {
                    in = (SizedFluidIngredient) type.getMethod("fluidInput").invoke(recipe);
                } catch (NoSuchMethodException missing) {
                    // AE2CS 1.2.x had item-only aggregation and pulverization.
                    if (process == LargeFactoryRecipeAccess.Process.RESONATING_AGGREGATOR_FACTORY) throw missing;
                    break;
                }
                out = (FluidStack) type.getMethod("fluidOutput").invoke(recipe);
            }
            case CRYSTAL_INFUSER, PULSE_CENTRIFUGE -> out = (FluidStack) type.getMethod("fluidOutput").invoke(recipe);
            default -> { }
        }
        long energy = ((Number) type.getMethod("energyCost").invoke(recipe)).longValue();
        return new CrystalScienceRecipe(inputs, in, outputs, out, energy);
    }
}
