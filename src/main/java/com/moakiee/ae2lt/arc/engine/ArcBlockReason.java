package com.moakiee.ae2lt.arc.engine;

/**
 * Deterministic diagnostic codes explaining why a candidate arc ray was terminated.
 */
public enum ArcBlockReason {
    NONE,
    OUT_OF_BOUNDS,
    UNLOADED_CHUNK,
    MAX_RAY_STEPS,
    MAX_PRISM_BOUNCES,
    COAXIAL_SELF_LOOP,
    PISTON_WALL_HEAD,
    DEFLECTOR_SIDE_BLOCKED,
    PRISM_SIDE_BLOCKED,
    RESONANT_PRISM_SIDE_BLOCKED,
    SCORCHED_BLOCK,
    PRODUCT_INSULATOR,
    SOLID_OR_FLUID_BLOCK,
    HIT_POSITIVE_ELECTRODE,
    NEG_UNPOWERED,
    NEG_SHORTED,
    NEG_OTHER_CIRCUIT,
    NEG_WRONG_FACING,
    ZERO_LENGTH_GAP
}
