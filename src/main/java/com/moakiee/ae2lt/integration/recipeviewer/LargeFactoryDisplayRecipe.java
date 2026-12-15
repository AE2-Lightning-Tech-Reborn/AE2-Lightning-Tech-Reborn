package com.moakiee.ae2lt.integration.recipeviewer;

import java.util.List;
import java.util.Objects;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryProcessRegistry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Viewer-neutral display model for one executable Large Overload Processing Factory recipe,
 * unified on {@link AEKey} and shared by both JEI and EMI.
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

    public record DisplayInput(List<AEKey> keys, long amount) {
        public DisplayInput {
            keys = List.copyOf(Objects.requireNonNull(keys, "keys"));
            if (keys.isEmpty() || amount <= 0) throw new IllegalArgumentException("Invalid display input");
        }
    }

    public record DisplayOutput(AEKey key, long amount) {
        public DisplayOutput {
            Objects.requireNonNull(key, "key");
            if (amount <= 0) throw new IllegalArgumentException("Invalid display output");
        }
    }
}
