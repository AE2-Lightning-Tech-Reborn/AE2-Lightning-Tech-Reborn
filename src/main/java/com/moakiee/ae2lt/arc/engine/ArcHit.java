package com.moakiee.ae2lt.arc.engine;

/**
 * A single arc discharge event hitting a cell during a settled arc tick.
 */
public record ArcHit(
        long circuitKey,
        ArcAxis axis,
        int length,
        int age,
        boolean surge,
        long arcTick
) {
    public static boolean isSurgeAge(int age) {
        return age >= ArcConstants.SURGE_MIN_AGE && age <= ArcConstants.SURGE_MAX_AGE;
    }
}
