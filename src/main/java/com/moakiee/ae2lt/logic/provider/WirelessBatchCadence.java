package com.moakiee.ae2lt.logic.provider;

import com.moakiee.ae2lt.logic.transfer.TransferCadence;

import java.util.HashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;

/** Provider-specific pattern indexing and physical-prefix hints around shared refill timing. */
final class WirelessBatchCadence<T> {
    static final int MAX_COVERAGE_TICKS = TransferCadence.MAX_COVERAGE_TICKS;
    // A slow reservoir can need several hundred ticks to accept a whole proven chunk.
    private static final int STALLED_AFTER_TICKS = 8 * MAX_COVERAGE_TICKS;
    private static final int CAPACITY_AUDIT_INTERVAL = 50;
    private static final int RAPID_POLL_TICKS = 2;
    private static final int RAPID_WINDOW = 4 * RAPID_POLL_TICKS;

    private final Map<T, Map<IPatternDetails, State>> states =
            new HashMap<>();

    int recordSuccess(T target, IPatternDetails pattern, long gameTick,
            long ownedCopies, boolean acceptedFullChunk) {
        return recordSuccess(target, pattern, gameTick, ownedCopies,
                acceptedFullChunk, ProviderTarget.BaselineStatus.NONE);
    }

    int recordSuccess(T target, IPatternDetails pattern, long gameTick,
            long ownedCopies, boolean acceptedFullChunk,
            ProviderTarget.BaselineStatus baselineStatus) {
        return recordSuccess(target, pattern, gameTick, ownedCopies,
                acceptedFullChunk, baselineStatus, false);
    }

    int recordSuccess(T target, IPatternDetails pattern, long gameTick,
            long ownedCopies, boolean acceptedFullChunk,
            ProviderTarget.BaselineStatus baselineStatus, boolean requestLimited) {
        return recordSuccess(target, pattern, gameTick, ownedCopies, acceptedFullChunk,
                baselineStatus, requestLimited, false);
    }

    int recordSuccess(T target, IPatternDetails pattern, long gameTick,
            long ownedCopies, boolean acceptedFullChunk,
            ProviderTarget.BaselineStatus baselineStatus, boolean requestLimited, boolean fast) {
        return recordSuccess(target, pattern, gameTick, ownedCopies, acceptedFullChunk,
                baselineStatus, requestLimited, fast, false, 0L);
    }

    int recordSuccess(T target, IPatternDetails pattern, long gameTick,
            long ownedCopies, boolean acceptedFullChunk,
            ProviderTarget.BaselineStatus baselineStatus, boolean requestLimited,
            boolean fast, boolean groupSentinelActive, long idleGap) {
        if (ownedCopies <= 0L) {
            throw new IllegalArgumentException(
                    "Successful cadence samples must own at least one copy");
        }

        var state = state(target, pattern);
        state.expireIfIdle(gameTick);
        state.finishCapacityAudit(gameTick);
        state.lastSuccessDetectedSpeedup = false;
        state.coldProbes = 0;
        state.peakAcceptedCopies = Math.max(state.peakAcceptedCopies, ownedCopies);

        boolean unpolledGap = idleGap > 0L
                && (acceptedFullChunk || requestLimited
                        || ownedCopies >= state.timing.estimatedCapacity());
        if (unpolledGap) {
            if (state.bulkInterval > 0 && idleGap >= Math.max(2, state.bulkInterval)) {
                state.clearBulkRefill();
                state.clearStablePrefix();
            }
            if (idleGap >= Math.max(2, state.lastScheduledDelay)) {
                state.rapidRefill = false;
                state.repeatCount = 0;
            }
            state.observeBaseline(gameTick, ownedCopies, baselineStatus, requestLimited);
            int reanchored = state.timing.reanchorAfterGap(gameTick, ownedCopies, idleGap);
            int finalDelay = requestLimited ? 1 : reanchored;
            state.lastRefillTick = gameTick;
            state.lastRefillAmount = requestLimited ? 0 : ownedCopies;
            state.lastScheduledDelay = finalDelay;
            state.nextScheduledTick = gameTick + finalDelay;
            return finalDelay;
        }

        int prevFullInterval = state.timing.fullInterval();
        int prevRefillPeriod = state.refillPeriod;
        int prevBulkInterval = state.bulkInterval;
        long prevBulkCapacity = state.bulkCapacity;
        long prevStablePrefix = state.stablePrefixCopies;
        int prevStablePrefixSamples = state.stablePrefixSamples;
        boolean prevSingleChunk = state.singleChunkRefill;
        boolean prevBlocked = state.timing.wasBlocked();
        long prevCapacity = state.timing.estimatedCapacity();
        long prevSuccessTick = state.timing.lastSuccessTick();
        boolean earlyWake = state.nextScheduledTick != Long.MIN_VALUE
                && gameTick < state.nextScheduledTick;

        boolean earlyBulkProbe = state.nextBulkProbe;
        state.nextBulkProbe = false;
        long sinceBulk = gameTick - state.lastBulkSuccessTick;
        boolean bulkSpeedup = false;
        if (prevBulkInterval >= 12 && earlyWake && !requestLimited
                && state.lastFullBulkSuccessTick != Long.MIN_VALUE && prevBulkCapacity > 0L
                && ownedCopies * 4L >= prevBulkCapacity * 3L) {
            long elapsedBulk = Math.max(1L, gameTick - state.lastFullBulkSuccessTick);
            long impliedBulk = elapsedBulk > Long.MAX_VALUE / prevBulkCapacity
                    ? Long.MAX_VALUE
                    : (elapsedBulk * prevBulkCapacity + ownedCopies - 1L) / ownedCopies;
            if (impliedBulk * 2L <= prevBulkInterval) {
                bulkSpeedup = true;
            }
        }
        boolean blockedSpeedup = !requestLimited && earlyWake && prevBlocked
                && prevFullInterval >= 12 && prevCapacity > 0L
                && ownedCopies * 4L >= prevCapacity * 3L;
        int baselinePeriod = prevRefillPeriod > 0 ? prevRefillPeriod : prevFullInterval;
        boolean singleChunkSpeedup = !requestLimited && prevBulkInterval == 0 && prevSingleChunk
                && prevStablePrefixSamples >= 4 && prevStablePrefix > 0L
                && (prevFullInterval >= 12
                        || (prevFullInterval >= 8 && prevCapacity == 2L * prevStablePrefix))
                && ownedCopies >= 2L * prevStablePrefix
                && ownedCopies * 4L >= prevCapacity * 3L
                && prevSuccessTick != Long.MIN_VALUE
                && Math.max(1L, gameTick - prevSuccessTick) * prevStablePrefix * 2L
                        <= (long) baselinePeriod * ownedCopies;
        boolean detectedSpeedup = bulkSpeedup || blockedSpeedup || singleChunkSpeedup;

        if (detectedSpeedup) {
            state.clearBulkRefill();
            state.clearStablePrefix();
            state.rapidRefill = false;
            state.repeatCount = 0;
            state.timing.resetForSpeedup(gameTick);
            earlyBulkProbe = false;
        }

        boolean shortSegmentedRefill = state.bulkInterval > 0
                && ownedCopies < state.bulkCapacity && !acceptedFullChunk && !requestLimited
                && (baselineStatus == ProviderTarget.BaselineStatus.PREFIX_COMPLETE
                        || baselineStatus == ProviderTarget.BaselineStatus.RESERVOIR_PREFIX_COMPLETE);
        if (shortSegmentedRefill) {
            // Unlike an atomic rejection, a segmented probe already refilled
            // its accepted prefix. Keep its ownership and timing anchor; a
            // short early probe must not restart the entire capacity learner.
            if (!earlyBulkProbe && !earlyWake) {
                state.bulkInterval = Math.min(MAX_COVERAGE_TICKS, state.bulkInterval + 1);
            }
            state.lastBulkSuccessTick = gameTick;
            state.lastBulkAuditTick = gameTick;
            state.bulkRapidProbes = 0;
            state.bulkFailures = 0;
        } else if (state.bulkInterval > 0 && ownedCopies < state.bulkCapacity) {
            // A short success cannot justify the old full-reservoir wait.
            state.clearBulkRefill();
            state.clearStablePrefix();
            // Discard the stale capacity interval in ordinary cadence as well.
            state.timing.reset();
            earlyBulkProbe = false;
        }
        state.observeBaseline(gameTick, ownedCopies, baselineStatus, requestLimited);
        boolean rejectedSinceSuccess = state.timing.wasBlocked();
        int delay = state.timing.success(gameTick, ownedCopies, acceptedFullChunk);
        if (!requestLimited) {
            state.observePartialReservoirCadence(
                    gameTick, ownedCopies, acceptedFullChunk, baselineStatus);
        }
        if (state.bulkInterval > 0) {
            delay = state.bulkInterval;
        }
        if (state.bulkInterval > 0 && ownedCopies >= state.bulkCapacity) {
            if (earlyBulkProbe) {
                int elapsed = (int) Math.max(1L, gameTick - state.lastBulkSuccessTick);
                state.bulkInterval = elapsed;
                state.bulkRapidProbes = 3;
            }
            state.lastBulkSuccessTick = gameTick;
            state.lastFullBulkSuccessTick = gameTick;
            state.bulkFailures = 0;
            int bulkAuditInterval = groupSentinelActive
                    ? CAPACITY_AUDIT_INTERVAL * 2
                    : CAPACITY_AUDIT_INTERVAL;
            if (state.bulkRapidProbes > 0
                    || gameTick - state.lastBulkAuditTick >= bulkAuditInterval) {
                state.nextBulkProbe = true;
                state.lastBulkAuditTick = gameTick;
                state.bulkRapidProbes = Math.max(0, state.bulkRapidProbes - 1);
                delay = Math.max(1, (state.bulkInterval * 3 + 3) / 4);
            } else {
                delay = state.bulkInterval;
            }
        }
        if (shortSegmentedRefill && (earlyBulkProbe || earlyWake)) {
            // A short early visit only filled part of the reservoir. Keep the
            // original deadline and add coverage for the prefix actually delivered.
            delay = (int) Math.max(1, Math.min(state.bulkInterval, state.bulkInterval - sinceBulk
                    + state.bulkInterval * ownedCopies / state.bulkCapacity));
        }
        state.nextCapacityAudit = state.timing.isEarlyProbe()
                && state.bulkInterval == 0
                && !rejectedSinceSuccess
                && gameTick - state.lastCapacityAuditTick >= CAPACITY_AUDIT_INTERVAL;
        int finalDelay = state.refillDelay(
                gameTick, ownedCopies, delay, requestLimited, acceptedFullChunk,
                fast, groupSentinelActive);
        state.lastScheduledDelay = finalDelay;
        state.nextScheduledTick = gameTick + finalDelay;
        state.lastSuccessDetectedSpeedup = detectedSpeedup;
        return finalDelay;
    }

    int recordFailure(T target, IPatternDetails pattern, long gameTick) {
        return recordFailure(target, pattern, gameTick, false);
    }

    int recordFailure(T target, IPatternDetails pattern, long gameTick, boolean probeWindows) {
        var state = state(target, pattern);
        state.expireIfIdle(gameTick);
        state.finishCapacityAudit(gameTick);
        state.nextCapacityAudit = false;
        state.lastSuccessDetectedSpeedup = false;
        int delay;
        if (state.bulkInterval > 0) {
            state.nextBulkProbe = false;
            if (state.bulkRapidProbes > 0) {
                state.bulkRapidProbes = 0;
            }
            if (++state.bulkFailures >= 3) {
                state.clearBulkRefill();
                state.clearStablePrefix();
                delay = state.timing.blocked(gameTick);
            } else if (state.bulkFailures == 2) {
                // Small corrections avoid prolonged underfeeding after a recipe/speed change.
                state.bulkInterval = Math.min(MAX_COVERAGE_TICKS,
                        state.bulkInterval + 1);
                state.timing.blocked(gameTick);
                delay = Math.max(1, state.bulkInterval / 4);
            } else if (state.lastBulkSuccessTick != Long.MIN_VALUE) {
                state.timing.blocked(gameTick);
                delay = Math.max(1, state.bulkInterval
                        - (int) Math.min(state.bulkInterval,
                                gameTick - state.lastBulkSuccessTick));
            } else {
                delay = state.timing.blocked(gameTick);
            }
        } else {
            delay = state.timing.blocked(gameTick);
            if (state.rapidRefill && gameTick - state.lastRefillTick < RAPID_WINDOW + RAPID_POLL_TICKS) {
                delay = RAPID_POLL_TICKS;
            } else {
                state.rapidRefill = false;
            }
        }
        // Store the actual scheduled delay so a normal retry is not mistaken for an early wake.
        if (probeWindows && delay >= 40 && !state.timing.hasSuccess()) {
            delay = ColdProbeSchedule.normal(state.coldProbes++);
        } else if (probeWindows && delay == MAX_COVERAGE_TICKS && state.timing.hasSuccess()
                && gameTick - state.timing.lastSuccessTick() >= STALLED_AFTER_TICKS) {
            // A 100-tick poll refreshes the 100-tick history TTL indefinitely. After
            // eight full missed intervals vary only the probe, keeping the learned rate.
            delay = ColdProbeSchedule.stalled(state.coldProbes++);
        }
        state.lastScheduledDelay = delay;
        state.nextScheduledTick = gameTick + delay;
        return delay;
    }

    boolean consumeSpeedupDetected(T target, IPatternDetails pattern) {
        var state = existingState(target, pattern);
        if (state == null || !state.lastSuccessDetectedSpeedup) {
            return false;
        }
        state.lastSuccessDetectedSpeedup = false;
        return true;
    }

    boolean isLongSleepSentinelCandidate(
            T target, IPatternDetails pattern, long gameTick, boolean reservoirTarget) {
        var state = existingState(target, pattern);
        if (state == null || state.singleChunkRefill) {
            return false;
        }
        if (state.bulkInterval >= 12) {
            if (state.lastFullBulkSuccessTick == Long.MIN_VALUE) {
                return false;
            }
            long sinceFullBulk = gameTick - state.lastFullBulkSuccessTick;
            return sinceFullBulk >= 2L && sinceFullBulk <= Math.max(4, state.bulkInterval / 3);
        }
        return reservoirTarget
                && state.timing.wasBlocked()
                && state.lastScheduledDelay >= 45;
    }

    boolean isBulkSleeping(T target, IPatternDetails pattern) {
        var state = existingState(target, pattern);
        return state != null && state.bulkInterval > 0;
    }

    boolean isLongSingleChunkAuditCandidate(T target, IPatternDetails pattern) {
        var state = existingState(target, pattern);
        if (state == null || state.bulkInterval != 0
                || !state.singleChunkRefill
                || state.stablePrefixSamples < 4) {
            return false;
        }
        int full = state.timing.fullInterval();
        return full >= 12
                || (full >= 8 && state.timing.estimatedCapacity() == 2L * state.stablePrefixCopies);
    }

    void resetPatternForGroupSpeedup(
            IPatternDetails pattern, long gameTick, @Nullable T excludeA, @Nullable T excludeB) {
        for (var entry : states.entrySet()) {
            var target = entry.getKey();
            if (target == excludeA || target == excludeB) {
                continue;
            }
            var state = entry.getValue().get(pattern);
            if (state == null) {
                continue;
            }
            state.clearBulkRefill();
            state.clearStablePrefix();
            state.rapidRefill = false;
            state.repeatCount = 0;
            state.lastScheduledDelay = 1;
            state.nextScheduledTick = Long.MIN_VALUE;
            state.lastSuccessDetectedSpeedup = false;
            state.timing.resetForSpeedup(gameTick);
        }
    }

    boolean isExploratoryAttempt(T target, IPatternDetails pattern) {
        var state = existingState(target, pattern);
        return state != null && state.timing.isEarlyProbe();
    }

    boolean shouldReopenReservoirTail(
            T target, IPatternDetails pattern) {
        var state = existingState(target, pattern);
        return state != null && state.nextCapacityAudit;
    }

    boolean usesSingleChunkRefill(T target, IPatternDetails pattern) {
        var state = existingState(target, pattern);
        return state != null && (state.singleChunkRefill || state.rapidRefill);
    }

    /** Aggregate refill timing is not evidence of atomic target acceptance. */
    boolean usesBulkRefill(T target, IPatternDetails pattern, int reservoirCapacity) {
        var state = existingState(target, pattern);
        if (state != null) {
            state.reservoirCapacity = reservoirCapacity;
            if (state.bulkInterval > 0 && reservoirCapacity < state.bulkCapacity) {
                state.clearBulkRefill();
            }
        }
        return state != null && state.bulkInterval > 0
                && reservoirCapacity >= state.bulkCapacity;
    }

    boolean shouldPreserveBatchHistory(
            T target, IPatternDetails pattern, long gameTick) {
        var state = existingState(target, pattern);
        if (state == null) {
            return false;
        }
        state.expireIfIdle(gameTick);
        return state.singleChunkRefill || state.rapidRefill || state.timing.isEarlyProbe();
    }

    void removeTarget(T target) {
        states.remove(target);
    }

    void removePattern(T target, IPatternDetails pattern) {
        var byPattern = states.get(target);
        if (byPattern == null) return;
        byPattern.remove(pattern);
        if (byPattern.isEmpty()) states.remove(target);
    }

    void clear() {
        states.clear();
    }

    private State state(T target, IPatternDetails pattern) {
        var byPattern = states.computeIfAbsent(
                target, ignored -> CanonicalPatternMaps.create());
        return byPattern.computeIfAbsent(pattern, ignored -> new State());
    }

    private State existingState(T target, IPatternDetails pattern) {
        var byPattern = states.get(target);
        return byPattern == null ? null : byPattern.get(pattern);
    }

    private static final class State {
        private final TransferCadence timing = new TransferCadence();
        private long lastCapacityAuditTick = Long.MIN_VALUE;
        private boolean nextCapacityAudit;
        private long stablePrefixCopies;
        private int stablePrefixSamples;
        private boolean singleChunkRefill;
        private long stablePrefixStartTick;
        private int partialReservoirSamples;
        private long partialReservoirStartTick;
        private long partialReservoirCopies;
        private long partialReservoirMinOwned;
        private int bulkInterval;
        private long bulkCapacity;
        private int reservoirCapacity;
        private long peakAcceptedCopies;
        private long lastBulkSuccessTick = Long.MIN_VALUE;
        private long lastFullBulkSuccessTick = Long.MIN_VALUE;
        private long lastBulkAuditTick = Long.MIN_VALUE;
        private int bulkRapidProbes;
        private int bulkFailures;
        private boolean nextBulkProbe;

        private long lastRefillTick = Long.MIN_VALUE;
        private long lastRefillAmount;
        private int refillPeriod;
        private int repeatCount;
        private boolean rapidRefill;
        private long nextScheduledTick = Long.MIN_VALUE;
        private int lastScheduledDelay;
        private int coldProbes;
        private boolean lastSuccessDetectedSpeedup;

        private int refillDelay(long tick, long amount, int delay,
                boolean limited, boolean complete, boolean fast, boolean groupSentinelActive) {
            int elapsed = lastRefillTick == Long.MIN_VALUE ? 0
                    : (int) Math.max(0, Math.min(MAX_COVERAGE_TICKS, tick - lastRefillTick));
            if (!limited && amount == lastRefillAmount && elapsed > 0 && elapsed == refillPeriod) {
                repeatCount++;
            } else {
                repeatCount = 0;
            }
            long knownCapacity = Math.max(
                    timing.estimatedCapacity(),
                    Math.min(peakAcceptedCopies, reservoirCapacity));
            // If a full reservoir held two proven chunks and a refill accepted
            // just one, try smaller steps while the target remains productive.
            rapidRefill = fast && !limited && bulkInterval == 0 && stablePrefixSamples > 0
                    && amount == stablePrefixCopies && knownCapacity == 2 * amount
                    && (rapidRefill || lastRefillAmount == knownCapacity)
                    && elapsed <= (rapidRefill ? RAPID_WINDOW + RAPID_POLL_TICKS : RAPID_WINDOW)
                    && elapsed > 0;
            refillPeriod = elapsed;
            lastRefillTick = tick;
            lastRefillAmount = limited ? 0 : amount;
            // A regular consumer needs one visit per period. Occasionally check
            // for an upgrade rather than failing an early probe every cycle.
            if (bulkInterval == 0 && singleChunkRefill && !limited && repeatCount >= 2
                    && amount == stablePrefixCopies && elapsed > 0 && elapsed <= 8
                    && reservoirCapacity > 0 && amount <= Integer.MAX_VALUE
                    && knownCapacity >= 3L * amount && knownCapacity <= 4L * amount) {
                bulkCapacity = reservoirCapacity;
                long drains = 1 + (bulkCapacity - 1) / amount;
                bulkInterval = (int) Math.min(MAX_COVERAGE_TICKS, (long) elapsed * drains);
                lastBulkSuccessTick = tick;
                lastBulkAuditTick = tick;
                return bulkInterval;
            }
            if (bulkInterval == 0 && (singleChunkRefill || rapidRefill) && amount == stablePrefixCopies
                    && !limited && repeatCount >= 3 && elapsed == RAPID_POLL_TICKS
                    && timing.estimatedCapacity() == 2 * amount) {
                return repeatCount % (fast ? 12 : 24) == 0 ? 1 : elapsed;
            }
            if (bulkInterval == 0 && !limited && repeatCount >= 3 && elapsed == RAPID_POLL_TICKS
                    && reservoirCapacity > amount && amount * 2L >= reservoirCapacity) {
                return repeatCount % 100 == 0 ? 1 : elapsed;
            }
            if (rapidRefill) return RAPID_POLL_TICKS;
            if (limited) return 1;
            // When no group sentinel is watching peers, check halfway through a
            // long refill in fast mode; grouped machines use rotating sentinels.
            if (fast && !groupSentinelActive && complete && singleChunkRefill && bulkInterval == 0
                    && elapsed >= RAPID_WINDOW && timing.estimatedCapacity() == 2 * amount
                    && amount == stablePrefixCopies) {
                return Math.min(delay, elapsed / 2);
            }
            return delay;
        }

        private void observeBaseline(
                long gameTick, long ownedCopies,
                ProviderTarget.BaselineStatus baselineStatus, boolean limited) {
            boolean prefix = baselineStatus
                            == ProviderTarget.BaselineStatus.PREFIX_COMPLETE
                    || baselineStatus
                            == ProviderTarget.BaselineStatus.RESERVOIR_PREFIX_COMPLETE;
            if (prefix) {
                if (stablePrefixCopies == ownedCopies) {
                    stablePrefixSamples++;
                } else {
                    stablePrefixCopies = ownedCopies;
                    stablePrefixSamples = 1;
                    stablePrefixStartTick = gameTick;
                }
                singleChunkRefill = stablePrefixSamples >= 4;
                long knownCapacity = Math.max(
                        timing.estimatedCapacity(),
                        Math.min(peakAcceptedCopies, reservoirCapacity));
                if (stablePrefixSamples == 4 && bulkInterval == 0
                        && gameTick - stablePrefixStartTick <= 25
                        && reservoirCapacity > 0
                        && ownedCopies <= Integer.MAX_VALUE
                        && knownCapacity >= 3L * ownedCopies
                        && knownCapacity <= 4L * ownedCopies) {
                    bulkCapacity = reservoirCapacity;
                    long elapsed = gameTick - stablePrefixStartTick;
                    // A partly filled last processing cycle still takes a whole period.
                    long period = Math.max(1, (elapsed + 1) / 3);
                    long drains = 1 + (bulkCapacity - 1) / ownedCopies;
                    bulkInterval = (int) Math.min(MAX_COVERAGE_TICKS, period * drains);
                    lastBulkSuccessTick = gameTick;
                    lastBulkAuditTick = gameTick;
                }
            } else if (singleChunkRefill
                    && (ownedCopies > stablePrefixCopies
                            || baselineStatus
                                    == ProviderTarget.BaselineStatus.GROWTH_COMPLETE)) {
                clearStablePrefix();
            }
        }

        private void observePartialReservoirCadence(
                long gameTick,
                long ownedCopies,
                boolean acceptedFullChunk,
                ProviderTarget.BaselineStatus baselineStatus) {
            long knownCapacity = Math.max(
                    timing.estimatedCapacity(),
                    Math.min(peakAcceptedCopies, reservoirCapacity));
            boolean prefix = !acceptedFullChunk
                    && (baselineStatus == ProviderTarget.BaselineStatus.PREFIX_COMPLETE
                            || baselineStatus
                                    == ProviderTarget.BaselineStatus.RESERVOIR_PREFIX_COMPLETE);
            if (bulkInterval == 0
                    && reservoirCapacity > 0
                    && ownedCopies < reservoirCapacity
                    && knownCapacity >= reservoirCapacity) {
                if (partialReservoirSamples == 0) {
                    if (prefix) {
                        partialReservoirStartTick = gameTick;
                        partialReservoirCopies = 0L;
                        partialReservoirMinOwned = ownedCopies;
                        partialReservoirSamples = 1;
                    }
                } else {
                    partialReservoirCopies += ownedCopies;
                    if (prefix) {
                        partialReservoirMinOwned = Math.min(partialReservoirMinOwned, ownedCopies);
                        partialReservoirSamples++;
                    }
                }
                if (partialReservoirSamples >= 4
                        && partialReservoirMinOwned > 0L
                        && partialReservoirCopies * 2L >= 3L * reservoirCapacity) {
                    long elapsed = Math.max(1L, gameTick - partialReservoirStartTick);
                    long chunks = Math.max(1L, partialReservoirCopies / partialReservoirMinOwned);
                    long period = Math.max(1L, (elapsed + Math.max(0L, chunks - 2L)) / chunks);
                    long drains = 1L + (reservoirCapacity - 1L) / partialReservoirMinOwned;
                    long candidateBulk = period * drains;
                    if (partialReservoirMinOwned <= Integer.MAX_VALUE
                            && partialReservoirMinOwned * 3L <= reservoirCapacity
                            && candidateBulk >= 8L && candidateBulk <= 28L) {
                        bulkCapacity = reservoirCapacity;
                        bulkInterval = (int) candidateBulk;
                        lastBulkSuccessTick = gameTick;
                        lastBulkAuditTick = gameTick;
                    }
                    partialReservoirSamples = 0;
                    partialReservoirCopies = 0L;
                    partialReservoirMinOwned = 0L;
                }
            } else {
                partialReservoirSamples = 0;
                partialReservoirCopies = 0L;
                partialReservoirMinOwned = 0L;
            }
        }

        private void clearStablePrefix() {
            stablePrefixCopies = 0L;
            stablePrefixSamples = 0;
            singleChunkRefill = false;
            partialReservoirSamples = 0;
        }

        private void clearBulkRefill() {
            bulkInterval = 0;
            nextBulkProbe = false;
            bulkRapidProbes = 0;
            bulkFailures = 0;
            lastFullBulkSuccessTick = Long.MIN_VALUE;
        }

        private void finishCapacityAudit(long gameTick) {
            if (!timing.hasSuccess()) {
                lastCapacityAuditTick = gameTick;
            } else if (nextCapacityAudit) {
                lastCapacityAuditTick = gameTick;
            }
            nextCapacityAudit = false;
        }

        private void expireIfIdle(long gameTick) {
            if (timing.expireIfIdle(gameTick)) {
                lastCapacityAuditTick = Long.MIN_VALUE;
                nextCapacityAudit = false;
                clearStablePrefix();
                clearBulkRefill();
                rapidRefill = false;
                lastRefillAmount = 0;
                repeatCount = 0;
                nextScheduledTick = Long.MIN_VALUE;
                lastScheduledDelay = 0;
                coldProbes = 0;
                lastSuccessDetectedSpeedup = false;
                peakAcceptedCopies = 0L;
            }
        }
    }
}
