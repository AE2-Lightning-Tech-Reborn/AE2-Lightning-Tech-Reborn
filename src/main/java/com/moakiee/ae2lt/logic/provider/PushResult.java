package com.moakiee.ae2lt.logic.provider;

import java.util.List;

import appeng.api.stacks.GenericStack;

/**
 * Result of a {@link MachineAdapter#pushCopies} call.
 *
 * @param acceptedCopies number of pattern copies whose ownership left the CPU
 *                       (0 .. maxCopies). A generic target that accepted part of
 *                       an aggregate transfers ownership of the whole aggregate:
 *                       the provider retains the remainder in {@code overflow}.
 * @param overflow       owned inputs that were committed but could not be fully
 *                       inserted; must be retried via
 *                       {@link MachineAdapter#flushOverflow}
 */
public record PushResult(
        int acceptedCopies,
        List<GenericStack> overflow,
        int maxFitHint,
        boolean partialUnderOneCopy) {

    /** Sentinel indicating no capacity upper-bound hint is available (e.g. all-or-nothing target). */
    public static final int UNKNOWN_HINT = -1;

    /** Convenience constant for "nothing was accepted" without a capacity hint. */
    public static final PushResult REJECTED = new PushResult(0, List.of(), UNKNOWN_HINT, false);

    /** Target confirmed unable to accept even one full copy (completely full). */
    public static final PushResult FULL = new PushResult(0, List.of(), 0, false);

    /**
     * Target is not completely full ({@code 0 < simulated < oneCopyAmount}),
     * yet cannot accept one complete copy atomically under {@code COMPLETE_BATCH}.
     */
    public static final PushResult PARTIAL_UNDER_ONE_COPY = new PushResult(0, List.of(), 0, true);

    public PushResult(int acceptedCopies, List<GenericStack> overflow) {
        this(acceptedCopies, overflow, UNKNOWN_HINT, false);
    }

    // A successful dispatch with no retained inputs has no per-target state. Keep
    // the common one-stack counts bounded, even when a caller requests billions.
    private static final PushResult[] ACCEPTED = new PushResult[64];
    static {
        for (int i = 0; i < ACCEPTED.length; i++) {
            ACCEPTED[i] = new PushResult(i + 1, List.of());
        }
    }

    static PushResult accepted(int copies) {
        return copies > 0 && copies <= ACCEPTED.length
                ? ACCEPTED[copies - 1] : new PushResult(copies, List.of());
    }

    public static PushResult rejectedWithHint(int maxFitHint) {
        if (maxFitHint == 0) {
            return FULL;
        }
        if (maxFitHint < 0) {
            return REJECTED;
        }
        return new PushResult(0, List.of(), maxFitHint, false);
    }
}
