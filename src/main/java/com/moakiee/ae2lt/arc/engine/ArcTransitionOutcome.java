package com.moakiee.ae2lt.arc.engine;

import org.jetbrains.annotations.Nullable;

/**
 * Deterministic result of evaluating a blank block's state transition for one arc tick.
 */
public record ArcTransitionOutcome(
        Kind kind,
        ArcBlankState nextState,
        @Nullable ArcPrismKind resonantPrismKind,
        DiagnosticCode diagnostic,
        int detailA,
        int detailB
) {
    public enum Kind {
        UNCHANGED,
        FORMED_PRODUCT,
        PREHEAT_ADVANCE,
        EXCITED_READY,
        EXCITED_HOLD,
        EXCITED_AXIS_ACCUMULATED,
        COOLED_RESET,
        SCORCHED
    }

    public enum DiagnosticCode {
        NONE,
        LENGTH_TOO_SHORT,
        SURGE_NEEDED_IGNITION,
        SURGE_EXPIRED,
        MISSING_ORTHOGONAL_AXIS,
        PREHEAT_INTERRUPTED,
        PREHEAT_LENGTH_OUT_OF_RANGE,
        SCORCHED_LONG_ARC_COLD,
        SCORCHED_MULTI_AXIS_COLD,
        EXCITED_HOLDING,
        EXCITED_COOLED,
        EXCITED_REHEATED,
        EXCITED_INVALID_LENGTH,
        EXCITED_AXIS_LOCKED,
        EXCITED_MISSING_NEW_AXIS,
        FORMED_SIMULTANEOUS,
        FORMED_STEPPED_AXES
    }

    public static ArcTransitionOutcome unchanged(ArcBlankState state, DiagnosticCode diagnostic, int detailA, int detailB) {
        return new ArcTransitionOutcome(Kind.UNCHANGED, state, null, diagnostic, detailA, detailB);
    }

    public static ArcTransitionOutcome formed(
            @Nullable ArcPrismKind prismKind,
            DiagnosticCode diagnostic,
            int detailA,
            int detailB
    ) {
        return new ArcTransitionOutcome(Kind.FORMED_PRODUCT, ArcBlankState.COLD, prismKind, diagnostic, detailA, detailB);
    }

    public static ArcTransitionOutcome scorched(DiagnosticCode diagnostic) {
        return new ArcTransitionOutcome(Kind.SCORCHED, ArcBlankState.COLD, null, diagnostic, 0, 0);
    }
}
