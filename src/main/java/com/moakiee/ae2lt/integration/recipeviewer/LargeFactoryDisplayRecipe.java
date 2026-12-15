package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.List;
import java.util.Objects;

import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryProcessRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * Viewer-neutral display model for one executable Large Overload Processing Factory recipe,
 * shared by both JEI and EMI.
 */
public record LargeFactoryDisplayRecipe(
        String idPath,
        ResourceLocation sourceId,
        ResourceLocation processId,
        List<DisplayInput> inputs,
        List<DisplayOutput> outputs,
        long energy,
        long highVoltage,
        long extremeHighVoltage,
        ItemStack requiredCore,
        List<ItemStack> catalysts) {
    public LargeFactoryDisplayRecipe {
        Objects.requireNonNull(idPath, "idPath");
        Objects.requireNonNull(sourceId, "sourceId");
        Objects.requireNonNull(processId, "processId");
        inputs = List.copyOf(Objects.requireNonNull(inputs, "inputs"));
        outputs = List.copyOf(Objects.requireNonNull(outputs, "outputs"));
        requiredCore = requiredCore == null ? ItemStack.EMPTY : requiredCore.copy();
        catalysts = List.copyOf(Objects.requireNonNull(catalysts, "catalysts"));
    }

    public boolean isFirmament() {
        return LargeFactoryProcessRegistry.isFirmamentProcess(processId);
    }

    public sealed interface DisplayInput permits ItemInput, FluidInput {
        long amount();
    }

    public record ItemInput(List<ItemStack> stacks, long amount) implements DisplayInput {
        public ItemInput {
            stacks = List.copyOf(Objects.requireNonNull(stacks, "stacks"));
            if (stacks.isEmpty() || amount <= 0) throw new IllegalArgumentException("Invalid display item input");
        }
    }

    public record FluidInput(List<FluidStack> stacks, long amount) implements DisplayInput {
        public FluidInput {
            stacks = List.copyOf(Objects.requireNonNull(stacks, "stacks"));
            if (stacks.isEmpty() || amount <= 0) throw new IllegalArgumentException("Invalid display fluid input");
        }
    }

    public sealed interface DisplayOutput permits ItemOutput, FluidOutput {
        long amount();
    }

    public record ItemOutput(ItemStack stack, long amount) implements DisplayOutput {
        public ItemOutput {
            stack = Objects.requireNonNull(stack, "stack").copy();
            if (stack.isEmpty() || amount <= 0) throw new IllegalArgumentException("Invalid display item output");
        }
    }

    public record FluidOutput(FluidStack stack, long amount) implements DisplayOutput {
        public FluidOutput {
            stack = Objects.requireNonNull(stack, "stack").copy();
            if (stack.isEmpty() || amount <= 0) throw new IllegalArgumentException("Invalid display fluid output");
        }
    }
}
