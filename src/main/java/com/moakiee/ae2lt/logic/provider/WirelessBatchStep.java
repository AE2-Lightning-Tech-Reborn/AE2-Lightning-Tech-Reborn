package com.moakiee.ae2lt.logic.provider;

import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

import com.moakiee.ae2lt.logic.provider.ProviderTarget.BaselineStatus;
import com.moakiee.ae2lt.logic.provider.ProviderTarget.BatchChunk;
import com.moakiee.ae2lt.logic.provider.ProviderTarget.BatchStepResult;
import com.moakiee.ae2lt.logic.provider.ProviderTarget.BatchStepSnapshot;

/**
 * Physical capacity learned for one wireless target and canonical pattern.
 * Cadence and fairness decide when and how much to offer. This state only
 * decides which physical insertions can establish or reuse that capacity.
 */
final class WirelessBatchStep {
    private static final int BATCH_HISTORY_TTL = 100;

    private int nextChunk = 1;
    private int provenChunk;
    private int provenSuccesses;
    private boolean repeatCurrent = true;
    private boolean growthCapped;
    private boolean backingOff;
    private boolean reservoirMode;
    private boolean preferSegmentedReservoirRefill;
    private int reservoirTailLower;
    private int reservoirTailUpperExclusive;
    private int reservoirTailHint;
    private boolean reservoirTailSuppressed;
    private long lastReservoirTailAttemptTick = Long.MIN_VALUE;
    private long lastSuccessfulTick = Long.MIN_VALUE;
    private long lastAttemptTick = Long.MIN_VALUE;

    WirelessBatchStep() {
    }

    WirelessBatchStep(BatchStepSnapshot snapshot) {
        this.nextChunk = snapshot.nextChunk();
        this.provenChunk = snapshot.provenChunk();
        this.provenSuccesses = snapshot.provenSuccesses();
        this.repeatCurrent = snapshot.repeatCurrent();
        this.growthCapped = snapshot.growthCapped();
        this.backingOff = snapshot.backingOff();
        this.lastSuccessfulTick = snapshot.lastSuccessfulTick();
        this.lastAttemptTick = snapshot.lastAttemptTick();
        this.reservoirMode = snapshot.reservoirMode();
        this.reservoirTailLower = snapshot.reservoirTailLower();
        this.reservoirTailUpperExclusive = snapshot.reservoirTailUpperExclusive();
        this.reservoirTailSuppressed = snapshot.reservoirTailSuppressed();
        this.lastReservoirTailAttemptTick = snapshot.lastReservoirTailAttemptTick();
    }

    BatchStepSnapshot snapshot() {
        return new BatchStepSnapshot(
                nextChunk,
                provenChunk,
                provenSuccesses,
                repeatCurrent,
                growthCapped,
                backingOff,
                lastSuccessfulTick,
                lastAttemptTick,
                reservoirMode,
                reservoirTailLower,
                reservoirTailUpperExclusive,
                reservoirTailSuppressed,
                lastReservoirTailAttemptTick);
    }

    boolean attemptedAt(long gameTick) {
        return lastAttemptTick == gameTick;
    }

    int candidate(long maxCopies) {
        return (int) Math.min(nextChunk, maxCopies);
    }

    int proven(long maxCopies) {
        return (int) Math.min(provenChunk > 0 ? provenChunk : nextChunk, maxCopies);
    }

    boolean hasReservoir() {
        return reservoirMode;
    }

    int refillCapacity() {
        return reservoirMode && reservoirTailLower > 0
                ? (int) Math.min(Integer.MAX_VALUE, 2L * provenChunk + reservoirTailLower)
                : 0;
    }

    long rampAllowance(long maxCopies) {
        if (!growthCapped) return maxCopies;
        return reservoirMode ? Math.min(maxCopies, reservoirAllowance()) : candidate(maxCopies);
    }

    boolean reopenTailAudit() {
        if (!reservoirMode || isReservoirTailSearching() || !reservoirTailSuppressed) return false;
        reservoirTailSuppressed = false;
        return true;
    }

    void preferSegmentedRefill(boolean prefer) {
        preferSegmentedReservoirRefill = prefer;
    }

    boolean takeSegmentedRefillPreference() {
        boolean prefer = preferSegmentedReservoirRefill;
        preferSegmentedReservoirRefill = false;
        return prefer;
    }

    BatchStepResult push(long maxCopies, long gameTick, boolean preserveBatchHistoryOnRejection,
            boolean preferSegmentedRefill, BooleanSupplier blocked, IntFunction<BatchChunk> pushChunk) {
        expireIfIdle(gameTick, preserveBatchHistoryOnRejection);
        lastAttemptTick = gameTick;
        if (backingOff) {
            return pushBackoffStep(maxCopies, gameTick, preserveBatchHistoryOnRejection, pushChunk);
        }
        if (!reservoirMode) {
            return pushSameTickRamp(maxCopies, gameTick, preserveBatchHistoryOnRejection, blocked, pushChunk);
        }
        int capacity = refillCapacity();
        boolean refill = preferSegmentedRefill && capacity > 0 && maxCopies >= capacity;
        // H,H,tail proves aggregate capacity, never an atomic sum request.
        return pushReservoirRamp(refill ? capacity : maxCopies, gameTick,
                preserveBatchHistoryOnRejection, refill, blocked, pushChunk);
    }

    private BatchStepResult pushBackoffStep(
            long maxCopies,
            long gameTick,
            boolean preserveBatchHistoryOnRejection,
            IntFunction<BatchChunk> pushChunk) {
        int attemptedCopies = (int) Math.min(
                Math.min((long) nextChunk, maxCopies),
                Integer.MAX_VALUE);
        boolean requestLimited = attemptedCopies < nextChunk;
        var chunk = pushChunk.apply(attemptedCopies);
        if (chunk.globalAbort()) {
            if (chunk.ownedCopies() > 0L) {
                lastSuccessfulTick = gameTick;
            }
            return BatchStepResult.from(
                    chunk, attemptedCopies, requestLimited);
        }
        if (chunk.ownedCopies() <= 0L) {
            if (!preserveBatchHistoryOnRejection) {
                reject(attemptedCopies, requestLimited);
            }
            return BatchStepResult.from(
                    chunk, attemptedCopies, requestLimited);
        }

        if (!requestLimited) {
            if (chunk.ownedCopies() == attemptedCopies
                    && chunk.fullyInserted()) {
                advance(attemptedCopies);
            } else {
                reject(attemptedCopies, false);
            }
        }
        lastSuccessfulTick = gameTick;
        return BatchStepResult.from(
                chunk, attemptedCopies, requestLimited);
    }

    private BatchStepResult pushSameTickRamp(
            long maxCopies,
            long gameTick,
            boolean preserveBatchHistoryOnRejection,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        int baseline = Math.max(1, provenChunk);
        int nextProbe = baseline;
        int baselineSuccesses = 0;
        boolean allowGrowth = !growthCapped;
        long ownedCopies = 0L;
        long attemptedCopies = 0L;

        while (ownedCopies < maxCopies) {
            if (blocked.getAsBoolean()) {
                break;
            }
            long remaining = maxCopies - ownedCopies;
            int desiredCopies = nextProbe;
            int attemptedChunk = (int) Math.min(
                    Math.min((long) desiredCopies, remaining),
                    Integer.MAX_VALUE);
            boolean requestLimited = attemptedChunk < desiredCopies;
            attemptedCopies = Math.min(
                    Integer.MAX_VALUE,
                    attemptedCopies + attemptedChunk);
            var chunk = pushChunk.apply(attemptedChunk);
            if (chunk.globalAbort()) {
                if (chunk.ownedCopies() > 0L) {
                    ownedCopies += chunk.ownedCopies();
                    lastSuccessfulTick = gameTick;
                }
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        false,
                        true,
                        requestLimited,
                        BaselineStatus.NONE);
            }
            if (chunk.ownedCopies() <= 0L) {
                BaselineStatus stopStatus = baselineSuccesses == 1
                        ? BaselineStatus.PREFIX_COMPLETE
                        : BaselineStatus.NONE;
                if (!preserveBatchHistoryOnRejection) {
                    if (baselineSuccesses == 0) {
                        if (chunk.maxFitHint() != 0) {
                            reject(attemptedChunk, requestLimited);
                        }
                    } else if (baselineSuccesses >= 2) {
                        growthCapped = true;
                        nextChunk = Math.max(1, provenChunk);
                        beginReservoirSearch(attemptedChunk);
                    }
                }
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        false,
                        false,
                        requestLimited,
                        stopStatus,
                        ownedCopies == 0 && chunk.partialUnderOneCopy());
            }

            ownedCopies += chunk.ownedCopies();
            boolean fullyInserted = chunk.ownedCopies() == attemptedChunk
                    && chunk.fullyInserted();
            if (!fullyInserted) {
                if (!preserveBatchHistoryOnRejection) {
                    if (baselineSuccesses == 0) {
                        reject(attemptedChunk, requestLimited);
                    } else if (baselineSuccesses >= 2) {
                        growthCapped = true;
                        nextChunk = Math.max(1, provenChunk);
                    }
                }
                lastSuccessfulTick = gameTick;
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        false,
                        false,
                        requestLimited,
                        // Partial ownership/overflow is not evidence that the
                        // second H was cleanly rejected, so it must never feed
                        // the stable reservoir-prefix learner.
                        BaselineStatus.NONE);
            }
            if (requestLimited) {
                lastSuccessfulTick = gameTick;
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        true,
                        false,
                        true,
                        BaselineStatus.NONE);
            }

            // A steady-state refill can intentionally stop after this first
            // proven H. Refresh the physical-history lifetime before the
            // prefix branch continues, otherwise repeated single-H refills
            // still expire exactly 100 ticks after the original growth proof.
            lastSuccessfulTick = gameTick;
            if (baselineSuccesses < 2) {
                baselineSuccesses++;
                provenChunk = Math.max(provenChunk, baseline);
                nextChunk = baseline;
                if (baselineSuccesses < 2) {
                    continue;
                }
                if (!allowGrowth) {
                    return new BatchStepResult(
                            ownedCopies,
                            (int) attemptedCopies,
                            true,
                            false,
                            false,
                            BaselineStatus.COMPLETE);
                }
                nextProbe = saturatingDouble(baseline);
            } else {
                provenChunk = desiredCopies;
                nextChunk = saturatingDouble(desiredCopies);
                provenSuccesses = 1;
                repeatCurrent = false;
                growthCapped = false;
                backingOff = false;
                nextProbe = nextChunk;
            }
            if (desiredCopies == Integer.MAX_VALUE) {
                break;
            }
        }

        return new BatchStepResult(
                ownedCopies,
                (int) attemptedCopies,
                true,
                false,
                false,
                baselineSuccesses >= 2
                        ? BaselineStatus.GROWTH_COMPLETE
                        : BaselineStatus.NONE);
    }

    /**
     * Replays the proven baseline twice, then spends at most one additional
     * insertion on the non-power-of-two reservoir tail. The tail is learned
     * between ticks; a failed insertion still ends the current tick, so no
     * rejected chunk is hidden by an in-call binary search.
     */
    private BatchStepResult pushReservoirRamp(
            long maxCopies,
            long gameTick,
            boolean preserveBatchHistoryOnRejection,
            boolean refillProvenTail,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        int baseline = Math.max(1, provenChunk);
        long ownedCopies = 0L;
        long attemptedCopies = 0L;

        for (int baselineIndex = 0; baselineIndex < 2; baselineIndex++) {
            if (blocked.getAsBoolean() || ownedCopies >= maxCopies) {
                break;
            }
            long remaining = maxCopies - ownedCopies;
            int attemptedChunk = (int) Math.min(
                    Math.min((long) baseline, remaining),
                    Integer.MAX_VALUE);
            boolean requestLimited = attemptedChunk < baseline;
            attemptedCopies = Math.min(
                    Integer.MAX_VALUE, attemptedCopies + attemptedChunk);
            var chunk = pushChunk.apply(attemptedChunk);
            if (chunk.globalAbort()) {
                if (chunk.ownedCopies() > 0L) {
                    ownedCopies += chunk.ownedCopies();
                    lastSuccessfulTick = gameTick;
                }
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        false,
                        true,
                        requestLimited,
                        BaselineStatus.NONE);
            }
            boolean fullyInserted = chunk.ownedCopies() == attemptedChunk
                    && chunk.fullyInserted();
            if (!fullyInserted) {
                if (chunk.ownedCopies() > 0L) {
                    ownedCopies += chunk.ownedCopies();
                    lastSuccessfulTick = gameTick;
                } else if (baselineIndex == 0
                        && !preserveBatchHistoryOnRejection
                        && chunk.maxFitHint() != 0) {
                    backOffReservoirBaseline(baseline);
                }
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        false,
                        false,
                        requestLimited,
                        chunk.ownedCopies() <= 0L && baselineIndex == 1
                                ? BaselineStatus.PREFIX_COMPLETE
                                : BaselineStatus.NONE,
                        ownedCopies == 0 && chunk.partialUnderOneCopy());
            }
            ownedCopies += chunk.ownedCopies();
            lastSuccessfulTick = gameTick;
            if (requestLimited) {
                return new BatchStepResult(
                        ownedCopies,
                        (int) attemptedCopies,
                        true,
                        false,
                        true,
                        BaselineStatus.NONE);
            }
        }

        boolean searchingTail = !refillProvenTail && isReservoirTailSearching();
        // Suppression avoids repeating a failed ordinary tail probe. A timed
        // full-reservoir refill must still replay the already proven tail;
        // dropping it here turns H,H,tail into a short H,H success, resets
        // cadence and restarts the rejection/learning loop.
        int tail = refillProvenTail
                ? reservoirTailLower : reservoirTailCandidate();
        if (tail <= 0 || blocked.getAsBoolean() || ownedCopies >= maxCopies) {
            // Reaching the caller's allowance after the first proven H is a
            // normal bounded refill, not completion of the reservoir search.
            // Reporting GROWTH_COMPLETE here made cadence discard the stable
            // single-H refill proof on every successful capped visit.
            boolean completedSearch = searchingTail
                    && tail <= 0
                    && ownedCopies < maxCopies
                    && !blocked.getAsBoolean();
            return new BatchStepResult(
                    ownedCopies,
                    (int) attemptedCopies,
                    true,
                    false,
                    false,
                    completedSearch
                            ? BaselineStatus.GROWTH_COMPLETE
                            : BaselineStatus.NONE);
        }

        long remaining = maxCopies - ownedCopies;
        int attemptedTail = (int) Math.min(
                Math.min((long) tail, remaining),
                Integer.MAX_VALUE);
        boolean requestLimited = attemptedTail < tail;
        attemptedCopies = Math.min(
                Integer.MAX_VALUE, attemptedCopies + attemptedTail);
        var chunk = pushChunk.apply(attemptedTail);
        if (chunk.globalAbort()) {
            if (chunk.ownedCopies() > 0L) {
                ownedCopies += chunk.ownedCopies();
                lastSuccessfulTick = gameTick;
            }
            return new BatchStepResult(
                    ownedCopies,
                    (int) attemptedCopies,
                    false,
                    true,
                    requestLimited,
                    BaselineStatus.NONE);
        }
        boolean fullyInserted = chunk.ownedCopies() == attemptedTail
                && chunk.fullyInserted();
        if (!requestLimited) {
            if (fullyInserted) {
                acceptReservoirTail(tail, gameTick);
            } else if (chunk.ownedCopies() <= 0L) {
                rejectReservoirTail(
                        tail, chunk.maxFitHint(), gameTick, searchingTail);
            }
        }
        if (chunk.ownedCopies() > 0L) {
            ownedCopies += chunk.ownedCopies();
            lastSuccessfulTick = gameTick;
        }
        return new BatchStepResult(
                ownedCopies,
                (int) attemptedCopies,
                fullyInserted,
                false,
                requestLimited,
                searchingTail
                        ? BaselineStatus.GROWTH_COMPLETE
                        : !fullyInserted && chunk.ownedCopies() <= 0L
                                ? BaselineStatus.RESERVOIR_PREFIX_COMPLETE
                                : BaselineStatus.NONE);
    }

    private static int saturatingDouble(int value) {
        return value >= Integer.MAX_VALUE / 2
                ? Integer.MAX_VALUE
                : value * 2;
    }

    boolean expireIfIdle(
            long gameTick, boolean preserveAttemptHistory) {
        long referenceTick = preserveAttemptHistory
                ? lastAttemptTick
                : lastSuccessfulTick;
        if (referenceTick == Long.MIN_VALUE) {
            return false;
        }
        boolean expired = preserveAttemptHistory
                ? gameTick < referenceTick
                        || gameTick - referenceTick > BATCH_HISTORY_TTL
                : gameTick < referenceTick
                        || gameTick - referenceTick >= BATCH_HISTORY_TTL;
        if (expired) {
            nextChunk = 1;
            provenChunk = 0;
            provenSuccesses = 0;
            repeatCurrent = true;
            growthCapped = false;
            backingOff = false;
            clearReservoirSearch();
            lastSuccessfulTick = Long.MIN_VALUE;
            lastAttemptTick = Long.MIN_VALUE;
        }
        return expired;
    }

    private void advance(int acceptedChunk) {
        if (backingOff && provenChunk > 0) {
            nextChunk = provenChunk;
            repeatCurrent = false;
            backingOff = false;
            return;
        }
        if (acceptedChunk != provenChunk) {
            provenChunk = acceptedChunk;
            provenSuccesses = 1;
        } else if (provenSuccesses < Integer.MAX_VALUE) {
            provenSuccesses++;
        }
        if (growthCapped) {
            nextChunk = provenChunk;
            repeatCurrent = false;
            return;
        }
        if (repeatCurrent) {
            nextChunk = acceptedChunk;
            repeatCurrent = false;
            return;
        }
        nextChunk = saturatingDouble(acceptedChunk);
    }

    private void beginReservoirSearch(int rejectedGrowthChunk) {
        if (provenChunk <= 0 || rejectedGrowthChunk <= 1) {
            return;
        }
        reservoirMode = true;
        reservoirTailLower = 0;
        reservoirTailUpperExclusive = rejectedGrowthChunk;
        reservoirTailHint = 0;
        reservoirTailSuppressed = false;
        lastReservoirTailAttemptTick = Long.MIN_VALUE;
    }

    private void clearReservoirSearch() {
        reservoirMode = false;
        reservoirTailLower = 0;
        reservoirTailUpperExclusive = 0;
        reservoirTailHint = 0;
        reservoirTailSuppressed = false;
        lastReservoirTailAttemptTick = Long.MIN_VALUE;
    }

    private void backOffReservoirBaseline(int rejectedBaseline) {
        int smaller = Math.max(1, rejectedBaseline / 2);
        clearReservoirSearch();
        provenChunk = smaller;
        provenSuccesses = 0;
        nextChunk = smaller;
        repeatCurrent = false;
        growthCapped = true;
        backingOff = false;
    }

    private int reservoirTailSearchResolution() {
        long total = 2L * Math.max(1, provenChunk) + reservoirTailLower;
        return Math.max(1, (int) Math.min(Integer.MAX_VALUE, total >> 7));
    }

    private boolean isReservoirTailSearching() {
        return reservoirMode
                && reservoirTailUpperExclusive - reservoirTailLower
                        > reservoirTailSearchResolution();
    }

    private int reservoirTailCandidate() {
        if (!reservoirMode || reservoirTailUpperExclusive <= 1) {
            return reservoirTailLower;
        }
        int gap = reservoirTailUpperExclusive - reservoirTailLower;
        if (gap <= reservoirTailSearchResolution()) {
            reservoirTailHint = 0;
            if (reservoirTailSuppressed) {
                return 0;
            }
            return reservoirTailLower;
        }
        if (reservoirTailHint > reservoirTailLower
                && reservoirTailHint < reservoirTailUpperExclusive) {
            return reservoirTailHint;
        }
        return reservoirTailLower + gap / 2;
    }

    private void acceptReservoirTail(int acceptedTail, long gameTick) {
        reservoirTailLower = Math.max(
                reservoirTailLower, acceptedTail);
        reservoirTailHint = 0;
        reservoirTailSuppressed = false;
        lastReservoirTailAttemptTick = gameTick;
        long transactionCopies = 2L * Math.max(1, provenChunk)
                + reservoirTailLower;
        if (isPositivePowerOfTwo(transactionCopies)) {
            provenChunk = Math.max(provenChunk, acceptedTail);
            nextChunk = Math.max(1, provenChunk);
            growthCapped = true;
            clearReservoirSearch();
        }
    }

    private static boolean isPositivePowerOfTwo(long value) {
        return value > 0L && (value & (value - 1L)) == 0L;
    }

    private void rejectReservoirTail(
            int rejectedTail, int maxFitHint, long gameTick, boolean searching) {
        if (searching) {
            // An instantaneous fit below a proven tail reflects the current fill level.
            // Narrow by the rejected probe alone in that case. Otherwise the saved
            // upper bound could fall below the lower bound and invalidate all history.
            if (maxFitHint > 0 && maxFitHint >= reservoirTailLower && maxFitHint < rejectedTail) {
                reservoirTailUpperExclusive = Math.min(
                        reservoirTailUpperExclusive, maxFitHint + 1);
                reservoirTailHint = maxFitHint > reservoirTailLower ? maxFitHint : 0;
            } else {
                reservoirTailUpperExclusive = Math.min(
                        reservoirTailUpperExclusive, rejectedTail);
                reservoirTailHint = 0;
            }
        } else {
            reservoirTailSuppressed = true;
            reservoirTailHint = 0;
        }
        lastReservoirTailAttemptTick = gameTick;
    }

    private long reservoirAllowance() {
        long baselineCopies = 2L * Math.max(1, provenChunk);
        return Math.min(
                Integer.MAX_VALUE,
                baselineCopies + reservoirTailCandidate());
    }

    private void reject(int rejectedChunk, boolean requestLimited) {
        if (requestLimited) {
            return;
        }
        if (provenChunk > 0 && rejectedChunk > provenChunk) {
            growthCapped = true;
            nextChunk = provenChunk;
            repeatCurrent = false;
            return;
        }
        nextChunk = Math.max(1, rejectedChunk / 2);
        if (provenChunk > 0) {
            backingOff = true;
            repeatCurrent = false;
        } else {
            repeatCurrent = true;
        }
    }
}
