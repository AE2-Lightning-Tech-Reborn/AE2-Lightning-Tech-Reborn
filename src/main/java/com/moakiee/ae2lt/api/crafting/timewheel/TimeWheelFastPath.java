package com.moakiee.ae2lt.api.crafting.timewheel;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.KeyCounter;

/**
 * Whole-batch handover for one provider. The CPU extracts {@code copies} identical copies of
 * {@code oneCopy} up front and hands all of them over in a single call.
 *
 * <p>Only patterns without container remainders, shared inputs or overload/loop-seed accounting use
 * this path; everything else keeps the CPU's ordinary per-push dispatch.</p>
 */
public interface TimeWheelFastPath {
    /**
     * @param oneCopy concrete inputs of exactly one copy; do not mutate
     * @return how many copies {@link #dispatch} would accept right now; {@code <= 0} declines
     */
    long capacity(TimeWheelJobContext job, IPatternDetails pattern, KeyCounter[] oneCopy);

    /**
     * Takes ownership of {@code copies} copies of {@code oneCopy}.
     *
     * @return {@code true} once the provider owns the whole batch; {@code false} if it rejected the
     *         batch without keeping anything, in which case the CPU restores the inputs
     * @throws com.moakiee.ae2lt.api.crafting.IndeterminateSubmissionException if ownership is
     *         unknown. The CPU suspends the job and retains the unresolved inputs without crediting outputs.
     */
    boolean dispatch(TimeWheelJobContext job, IPatternDetails pattern, KeyCounter[] oneCopy, long copies);
}
