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
    INSULATOR,
    BREAKER_CLOSED,
    DEFLECTOR_SIDE_BLOCKED,
    PRISM_SIDE_BLOCKED,
    PHASE_PRISM_SIDE_BLOCKED,
    SCORCHED_BLOCK,
    PRODUCT_INSULATOR,
    FOREIGN_OBSTRUCTION,
    HIT_POSITIVE_ELECTRODE,
    NEG_UNPOWERED,
    NEG_SHORTED,
    NEG_OTHER_CIRCUIT,
    NEG_WRONG_FACING,
    ZERO_LENGTH_GAP
}
