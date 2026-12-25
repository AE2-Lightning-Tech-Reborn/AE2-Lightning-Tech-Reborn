package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.ResourceLocation;

/**
 * Optional two-step preheat specification for T4/T5-style world arc recipes.
 */
public record ArcPreheatSpec(
        int minLength,
        int maxLength,
        int ticks,
        int maxHold,
        ResourceLocation scorchedBlockId
) {
    public ArcPreheatSpec {
        if (minLength <= 0 || maxLength < minLength) {
            throw new IllegalArgumentException("Invalid preheat length range: " + minLength + ".." + maxLength);
        }
        if (ticks <= 0) {
            throw new IllegalArgumentException("Preheat ticks must be >= 1, got " + ticks);
        }
        if (maxHold < 0) {
            throw new IllegalArgumentException("Preheat maxHold must be >= 0, got " + maxHold);
        }
        if (scorchedBlockId == null) {
            throw new IllegalArgumentException("scorchedBlockId must not be null");
        }
    }

    public boolean isWarmArcLength(int length) {
        return length >= minLength && length <= maxLength;
    }
}
