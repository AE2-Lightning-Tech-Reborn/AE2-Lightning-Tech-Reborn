package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

/**
 * Data-driven rule for a single world-arc processing transformation.
 * Maps 1:1 to the datapack JSON schema (ae2lt:arc_processing).
 */
public record ArcRecipeRule(
        ResourceLocation id,
        ResourceLocation inputBlockId,
        ResourceLocation outputBlockId,
        int minLength,
        boolean requireSurge,
        int minAxes,
        boolean allowSteppedAxes,
        boolean coldGapExempt,
        @Nullable ArcPreheatSpec preheat,
        ArcProductBehavior productBehavior
) {
    public ArcRecipeRule {
        if (id == null || inputBlockId == null || outputBlockId == null) {
            throw new IllegalArgumentException("Recipe id, inputBlockId, and outputBlockId must not be null");
        }
        if (minLength <= 0 || minLength > ArcConstants.MAX_RAY_STEPS) {
            throw new IllegalArgumentException("minLength must be in 1.." + ArcConstants.MAX_RAY_STEPS + ", got " + minLength);
        }
        if (minAxes < 1 || minAxes > 3) {
            throw new IllegalArgumentException("minAxes must be in 1..3, got " + minAxes);
        }
        if (productBehavior == null) {
            productBehavior = ArcProductBehavior.INSULATOR;
        }
        if (preheat != null && preheat.maxLength() >= minLength) {
            throw new IllegalArgumentException(
                    "Preheat maxLength (" + preheat.maxLength() + ") must be strictly less than lock minLength (" + minLength + ")");
        }
    }

    public boolean requiresPreheat() {
        return preheat != null;
    }
}
