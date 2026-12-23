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
