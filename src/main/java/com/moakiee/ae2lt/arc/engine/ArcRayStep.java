package com.moakiee.ae2lt.arc.engine;

import org.jetbrains.annotations.Nullable;

/**
 * One discrete voxel step traversed by a 3D arc ray.
 */
public record ArcRayStep(
        int x,
        int y,
        int z,
        ArcDirection dirIn,
        ArcDirection dirOut,
        ArcAxis axis,
        StepKind kind,
        @Nullable ArcPrismKind prismKind,
        boolean ionized,
        int resistance,
        int coldGap
) {
    public static @Nullable ArcRayStep deflector(int x, int y, int z, ArcDirection in,
                                                  @Nullable ArcPrismKind mirror, boolean ionized) {
        ArcDirection out = mirror == null ? in : mirror.reflect(in);
        if (out == null) return null;
        return new ArcRayStep(x, y, z, in, out, in.axis(),
                mirror == null ? StepKind.DEFLECTOR_OFF : StepKind.DEFLECTOR_ON,
                mirror, ionized, ionized ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD,
                ionized ? 0 : 1);
    }

    public enum StepKind {
        AIR,
        BLANK,
        ALLOY_BRIDGE,
        CORE_CATALYST,
        PRISM,
        RESONANT_PRISM,
        BALLAST,
        DEFLECTOR_ON,
        DEFLECTOR_OFF
    }

    /**
     * Whether traversing this step leaves 1-arc-tick ionization trail and delivers a cellHit.
     * Matches arc-lab.html line 1629: prisms and ballasts do not leave ionization trail or deliver blank hits.
     */
    public boolean ionizesAndHits() {
        return switch (kind) {
            case AIR, BLANK, ALLOY_BRIDGE, CORE_CATALYST, DEFLECTOR_ON, DEFLECTOR_OFF -> true;
            case PRISM, RESONANT_PRISM, BALLAST -> false;
        };
    }
}
