package com.moakiee.ae2lt.logic.provider;

import com.moakiee.ae2lt.logic.transfer.TransferPollSchedule;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;
import it.unimi.dsi.fastutil.objects.Reference2LongLinkedOpenHashMap;

import appeng.api.crafting.IPatternDetails;

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;

/** Complete runtime scheduler for wireless provider targets. */
final class ProviderWirelessDispatch {
    private static final int COOLDOWN_INIT = 5;
    private static final int COOLDOWN_MIN = 1;
    private static final int COOLDOWN_MAX = 40;
    private static final int COOLDOWN_NEAR_BAND = 4;
    private static final int COOLDOWN_STABLE_SUCCESSES = 2;
    private static final int REJECTION_HISTORY_TICKS = 100;
    private static final int IDLE_PATTERN_TICKS = 100;
    private static final int PATTERN_CLEANUP_BUDGET = 4;
    private static final float[] PROBE_LEVELS =
            {5f, 3f, 2f, 1f, 0.5f, 0.3f, 0.1f};

    private static final int WHEEL_BITS = 6;
    private static final int WHEEL_SIZE = 1 << WHEEL_BITS;
    private static final int WHEEL_MASK = WHEEL_SIZE - 1;

    private final ProviderDispatchBudget budget = new ProviderDispatchBudget();

    private final WirelessOverflowQueue overflow = new WirelessOverflowQueue();
    private final Predicate<WirelessConnection> blocked = overflow::contains;
    private final Map<WirelessConnection, ConnectionState> states = new HashMap<>();
    private final List<WirelessConnection>[] wheel;
    private final ReadyQueue ready = new ReadyQueue();
    private final DispatchFairnessScheduler<WirelessConnection, IPatternDetails> fairness =
            DispatchFairnessScheduler.forCanonicalPatterns();
    private final WirelessBatchCadence<WirelessConnection> batchCadence =
            new WirelessBatchCadence<>();
    private final Map<IPatternDetails, GroupProbeState> groupProbes =
            CanonicalPatternMaps.create();
    private final Map<WirelessConnection, Map<IPatternDetails, Penalty>> penalties =
            new HashMap<>();
    private final DueTaskQueue<TargetPatternKey<WirelessConnection>> penaltyExpirations =
            new DueTaskQueue<>();
    // Access order finds cold patterns without scanning hot ones. One primitive
    // timestamp per pattern, never one expiry object per dispatch.
    private final Reference2LongLinkedOpenHashMap<IPatternDetails> patternActivity =
            new Reference2LongLinkedOpenHashMap<>();
    private final Runnable wakeMaintenance;
    private final Runnable saveHistoryChanges;
    private long lastMaintenanceTick = Long.MIN_VALUE;

    private List<WirelessConnection> validReference = List.of();
    private boolean structuresDirty = true;
    private long lastWheelTick = -1L;
    private long topologyVersion;

    ProviderWirelessDispatch() {
        this(() -> {}, () -> {});
    }

    @SuppressWarnings("unchecked")
    ProviderWirelessDispatch(Runnable wakeMaintenance, Runnable saveHistoryChanges) {
        this.wakeMaintenance = wakeMaintenance;
        this.saveHistoryChanges = saveHistoryChanges;
        wheel = new List[WHEEL_SIZE];
        for (int i = 0; i < wheel.length; i++) {
            wheel[i] = new ArrayList<>();
        }
    }

    ProviderDispatchBudget budget() {
        return budget;
    }

    WirelessOverflowQueue overflow() {
        return overflow;
    }

    ConnectionState state(WirelessConnection connection) {
        return states.computeIfAbsent(
                connection, ignored -> new ConnectionState());
    }

    @Nullable
    ConnectionState existingState(WirelessConnection connection) {
        return states.get(connection);
    }

    DispatchFairnessScheduler<WirelessConnection, IPatternDetails>.Pass beginFairPass(
            IPatternDetails pattern, long gameTick) {
        touchPattern(pattern, gameTick);
        return fairness.beginPass(
                pattern, validReference, topologyVersion, gameTick);
    }

    long nextFairWakeTick(IPatternDetails pattern, long gameTick) {
        return fairness.nextWakeTick(pattern, gameTick);
    }

    long retryAfter(
            WirelessConnection target,
            IPatternDetails pattern,
            long gameTick) {
        purgeExpiredPenalties(gameTick);
        var byPattern = penalties.get(target);
        if (byPattern == null) {
            return Long.MIN_VALUE;
        }
        var penalty = byPattern.get(pattern);
        return penalty == null || penalty.retryAfter <= gameTick
                ? Long.MIN_VALUE : penalty.retryAfter;
    }

    long recordRejection(
            WirelessConnection target,
            IPatternDetails pattern,
            long gameTick,
            boolean fast) {
        purgeExpiredPenalties(gameTick);
        int maximum = fast ? 10 : 40;
        var byPattern = penalties.computeIfAbsent(
                target, ignored -> CanonicalPatternMaps.create());
        var penalty = byPattern.get(pattern);
        if (penalty == null) {
            penalty = new Penalty();
            byPattern.put(pattern, penalty);
            penaltyExpirations.schedule(new TargetPatternKey<>(target, pattern),
                    gameTick + REJECTION_HISTORY_TICKS);
        }
        penalty.lastActivityTick = gameTick;
        int delay = penalty.schedule.failure(gameTick, maximum);
        if (delay >= maximum) {
            int staggerEvery = fast ? 4 : 1;
            if (++penalty.coldProbes >= staggerEvery) {
                penalty.coldProbes = 0;
                delay = maximum - 1;
            }
        } else {
            penalty.coldProbes = 0;
        }
        penalty.retryAfter = gameTick + delay;
        return penalty.retryAfter;
    }

    void recordSuccess(
            WirelessConnection target, IPatternDetails pattern, long gameTick,
            boolean scheduleNextPoll) {
        var byPattern = penalties.get(target);
        var penalty = byPattern == null ? null : byPattern.get(pattern);
        if (penalty != null) {
            int delay = penalty.schedule.success(gameTick);
            penalty.coldProbes = 0;
            penalty.lastActivityTick = gameTick;
            // Adaptive batches already have their own amount-aware cadence.
            penalty.retryAfter = scheduleNextPoll && delay > 1
                    ? gameTick + delay : Long.MIN_VALUE;
        }
    }

    private void removeRejectionHistory(WirelessConnection target, IPatternDetails pattern) {
        var byPattern = penalties.get(target);
        if (byPattern == null || byPattern.remove(pattern) == null) {
            return;
        }
        penaltyExpirations.remove(new TargetPatternKey<>(target, pattern));
        if (byPattern.isEmpty()) {
            penalties.remove(target);
        }
    }

    void pauseTarget(WirelessConnection target) {
        fairness.pauseTarget(target);
    }

    void excludeUntil(
            IPatternDetails pattern,
            WirelessConnection target,
            long retryAfter,
            long gameTick) {
        fairness.excludeUntil(pattern, target, retryAfter, gameTick);
    }

    void resumeTarget(WirelessConnection target, long gameTick) {
        fairness.resumeTarget(target, gameTick);
    }

    void removeTarget(WirelessConnection target) {
        removePenalties(target);
        batchCadence.removeTarget(target);
        fairness.removeTarget(target);
        ready.remove(target);
        if (states.remove(target) != null) {
            // A transient hard failure can remove a target while the validated
            // connection list still contains the same address. Force prepare()
            // to rebuild even when the next topology snapshot compares equal,
            // otherwise the recovered target is never added back to a ready queue.
            structuresDirty = true;
        }
    }

    void patternsChanged() {
        // Retained physical proofs must keep their original expiry index, even
        // when no recipe is dispatched again after this scheduling reset.
        penalties.clear();
        penaltyExpirations.clear();
        batchCadence.clear();
        groupProbes.clear();
        fairness.clear();
        // Pattern scheduling state can be rebuilt independently from the target's
        // physical batch proof. Retaining the proven chunk avoids making every
        // target cold-start through 1, 1, 2, 4... after a pattern reload.
    }

    void prepare(
            List<WirelessConnection> valid,
            long gameTick,
            boolean fastMode) {
        maintain(gameTick);
        if (structuresDirty || valid != validReference) {
            if (!structuresDirty && valid.equals(validReference)) {
                validReference = valid;
            } else {
                rebuild(valid, gameTick);
            }
        }
        advance(gameTick, fastMode);
    }

    long dispatchBatch(
            WirelessDispatchMode mode,
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean fastMode,
            BatchAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved) {
        return dispatchBatch(mode, pattern, maxCopies, gameTick, fastMode, 1,
                attempt, alive, targetRemoved);
    }

    long dispatchBatch(
            WirelessDispatchMode mode,
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean fastMode,
            int machineParallelism,
            BatchAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved) {
        return dispatchBatch(mode, pattern, maxCopies, gameTick, fastMode, machineParallelism,
                attempt, alive, targetRemoved, connection -> false);
    }

    long dispatchBatch(
            WirelessDispatchMode mode,
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean fastMode,
            int machineParallelism,
            BatchAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved,
            Predicate<WirelessConnection> unboundedInputs) {
        if (mode == WirelessDispatchMode.SINGLE_TARGET) {
            touchPattern(pattern, gameTick);
            return dispatchSingleTargetBatch(
                    maxCopies, gameTick, fastMode,
                    attempt, alive, targetRemoved);
        }
        return dispatchFairBatch(
                pattern, maxCopies, gameTick, fastMode, machineParallelism,
                attempt, alive, targetRemoved, unboundedInputs);
    }

    boolean dispatchSingleCopy(
            WirelessDispatchMode mode,
            IPatternDetails pattern,
            long gameTick,
            boolean fastMode,
            int targetAttempts,
            SingleAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved) {
        if (mode == WirelessDispatchMode.EVEN_DISTRIBUTION) {
            return dispatchFairSingleCopy(pattern, gameTick, fastMode, targetAttempts,
                    attempt, alive, targetRemoved);
        }
        var readyQueue = ready;
        int scanBudget = Math.min(targetAttempts, readyQueue.size());
        while (scanBudget-- > 0 && !readyQueue.isEmpty()) {
            var connection = readyQueue.peek();
            if (blocked.test(connection)) {
                readyQueue.removeHead();
                continue;
            }
            var state = existingState(connection);
            if (state == null || !state.ready) {
                readyQueue.removeHead();
                continue;
            }
            boolean probing = isProbing(state, gameTick);
            var outcome = attempt.push(connection);
            if (outcome.consumesTargetAttempt()) {
                state.probeArmed = false;
            }

            switch (outcome) {
                case SUCCESS -> {
                    recordPushSuccess(state, probing, gameTick);
                    if (blocked.test(connection)) {
                        readyQueue.removeHead();
                    }
                    return true;
                }
                case HARD_FAIL -> {
                    readyQueue.removeHead();
                    if (!alive.test(connection)) {
                        removeTarget(connection);
                        targetRemoved.accept(connection);
                    } else {
                        recordPushFailure(state, probing, gameTick);
                        scheduleAfterFailure(connection, state, fastMode);
                    }
                }
                case SOFT_FAIL -> {
                    readyQueue.removeHead();
                    recordPushFailure(state, probing, gameTick);
                    scheduleAfterFailure(connection, state, fastMode);
                }
                case GLOBAL_ABORT -> {
                    return false;
                }
            }
        }
        return false;
    }

    private boolean dispatchFairSingleCopy(
            IPatternDetails pattern,
            long gameTick,
            boolean fastMode,
            int targetAttempts,
            SingleAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved) {
        // A provider-wide cursor can pin interleaved recipes to different
        // machines forever. Account for each recipe's successful copies just
        // as the batch path does, without imposing a batch refill delay.
        try (var pass = beginFairPass(pattern, gameTick)) {
            int budget = Math.min(targetAttempts, pass.activeTargetsAtStart());
            while (budget-- > 0) {
                var connection = pass.poll();
                if (connection == null) break;
                if (blocked.test(connection)) {
                    pauseTarget(connection);
                    continue;
                }
                long due = retryAfter(connection, pattern, gameTick);
                if (due > gameTick) {
                    pass.cooldown(connection, due);
                    continue;
                }
                var state = existingState(connection);
                if (state == null) {
                    pass.remove(connection);
                    continue;
                }
                if (!state.ready) {
                    pass.cooldown(connection, Math.max(gameTick + 1L, state.cooldownUntil));
                    continue;
                }

                boolean probing = isProbing(state, gameTick);
                var outcome = attempt.push(connection);
                if (outcome.consumesTargetAttempt()) state.probeArmed = false;
                switch (outcome) {
                    case SUCCESS -> {
                        pass.success(connection, 1L);
                        recordSuccess(connection, pattern, gameTick, true);
                        recordPushSuccess(state, probing, gameTick);
                        if (blocked.test(connection)) {
                            pauseTarget(connection);
                            ready.remove(connection);
                        } else {
                            long nextPoll = retryAfter(connection, pattern, gameTick);
                            if (nextPoll > gameTick) pass.cooldown(connection, nextPoll);
                        }
                        return true;
                    }
                    case HARD_FAIL -> {
                        if (!alive.test(connection)) {
                            pass.remove(connection);
                            removeTarget(connection);
                            targetRemoved.accept(connection);
                        } else {
                            pass.cooldown(connection,
                                    recordRejection(connection, pattern, gameTick, fastMode));
                        }
                    }
                    case SOFT_FAIL -> pass.cooldown(connection,
                            recordRejection(connection, pattern, gameTick, fastMode));
                    case GLOBAL_ABORT -> {
                        return false;
                    }
                }
            }
        }
        return false;
    }

    private long dispatchSingleTargetBatch(
            long maxCopies,
            long gameTick,
            boolean fastMode,
            BatchAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved) {
        var readyQueue = ready;
        long remaining = maxCopies;
        int attemptBudget = !readyQueue.isEmpty() && budget.allowVisit() ? 1 : 0;
        for (int attempts = 0;
             attempts < attemptBudget && remaining > 0L && !readyQueue.isEmpty();
             attempts++) {
            var connection = readyQueue.peek();
            if (blocked.test(connection)) {
                readyQueue.removeHead();
                continue;
            }
            var state = existingState(connection);
            if (state == null || !state.ready) {
                readyQueue.removeHead();
                continue;
            }
            boolean probing = isProbing(state, gameTick);
            var result = attempt.push(
                    connection, remaining, false, false);
            if (result.outcome.consumesTargetAttempt()) {
                state.probeArmed = false;
            }
            if (result.ownedCopies > 0L) {
                remaining -= result.ownedCopies;
                recordPushSuccess(state, probing, gameTick);
                if (blocked.test(connection)) {
                    readyQueue.removeHead();
                }
                return remaining;
            }

            switch (result.outcome) {
                case HARD_FAIL -> {
                    readyQueue.removeHead();
                    if (!alive.test(connection)) {
                        removeTarget(connection);
                        targetRemoved.accept(connection);
                    } else {
                        recordPushFailure(state, probing, gameTick);
                        scheduleAfterFailure(connection, state, fastMode);
                    }
                }
                case SOFT_FAIL -> {
                    readyQueue.removeHead();
                    recordPushFailure(state, probing, gameTick);
                    scheduleAfterFailure(
                            connection, state, fastMode);
                }
                case GLOBAL_ABORT -> {
                    return remaining;
                }
                case SUCCESS -> {
                }
            }
        }
        return remaining;
    }

    static int groupedTargetCount(long copies, int parallelism, int availableTargets) {
        if (copies <= 0L || availableTargets <= 0) {
            return 0;
        }
        return (int) Math.min(availableTargets,
                1L + (copies - 1L) / Math.max(1, parallelism));
    }

    private long dispatchFairBatch(
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean fastMode,
            int machineParallelism,
            BatchAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved,
            Predicate<WirelessConnection> unboundedInputs) {
        long remaining = maxCopies;
        try (var pass = beginFairPass(pattern, gameTick)) {
            boolean grouped = machineParallelism > 1;
            boolean groupSentinelEnabled = !grouped && validReference.size() >= 4;
            GroupProbeState groupProbe = groupSentinelEnabled
                    ? groupProbes.computeIfAbsent(pattern, ignored -> new GroupProbeState())
                    : null;

            long nonSpeedupMinResumeTick = Long.MIN_VALUE;
            if (groupSentinelEnabled
                    && pass.activeTargetsNow() == 0
                    && remaining > 0L
                    && !budget.limited()
                    && gameTick >= groupProbe.suppressSentinelUntil
                    && (groupProbe.lastSentinelTick == Long.MIN_VALUE
                            || gameTick - groupProbe.lastSentinelTick >= (fastMode ? 2L : 4L))) {
                groupProbe.lastSentinelTick = gameTick;
                var sentinel = pickSleepingSentinel(pass, pattern, groupProbe, null, gameTick);
                if (sentinel != null && budget.allowVisit()) {
                    long originalCooldown = pass.sleepingUntil(sentinel);
                    boolean sentinelWasBulk = batchCadence.isBulkSleeping(sentinel, pattern);
                    var outcome = probeSleepingSentinel(
                            pass, pattern, sentinel, remaining, gameTick, fastMode,
                            originalCooldown, attempt, alive, targetRemoved, unboundedInputs);
                    remaining = outcome.remaining;
                    if (outcome.globalAbort) {
                        return remaining;
                    }
                    if ((outcome.speedupDetected || (outcome.accepted && !sentinelWasBulk))
                            && remaining > 0L
                            && (groupProbe.lastCohortWakeTick == Long.MIN_VALUE
                                    || gameTick - groupProbe.lastCohortWakeTick >= 10L)) {
                        var confirm = pickSleepingSentinel(pass, pattern, groupProbe, sentinel, gameTick);
                        if (confirm != null && budget.allowVisit()) {
                            long confirmCooldown = pass.sleepingUntil(confirm);
                            var confirmOutcome = probeSleepingSentinel(
                                    pass, pattern, confirm, remaining, gameTick, fastMode,
                                    confirmCooldown, attempt, alive, targetRemoved, unboundedInputs);
                            remaining = confirmOutcome.remaining;
                            if (confirmOutcome.globalAbort) {
                                return remaining;
                            }
                            if (outcome.speedupDetected && confirmOutcome.speedupDetected) {
                                batchCadence.resetPatternForGroupSpeedup(
                                        pattern, gameTick, sentinel, confirm);
                                for (var peer : validReference) {
                                    ((ProviderTarget) peer)
                                            .reopenReservoirTailAudit(pattern, gameTick);
                                }
                                pass.wakeAllSleepingForUpgrade(
                                        Math.max(outcome.ownedCopies, confirmOutcome.ownedCopies));
                                groupProbe.lastCohortWakeTick = gameTick;
                                groupProbe.suppressSentinelUntil = Long.MIN_VALUE;
                            } else if (!sentinelWasBulk
                                    && confirmOutcome.accepted
                                    && originalCooldown == confirmCooldown
                                    && pass.allSleepingMatchCooldown(originalCooldown)) {
                                // Synchronized non-bulk peers became ready ahead of their
                                // sleep deadline: wake the cohort together without resetting
                                // cadence and align their resume tick with sentinel/confirm.
                                nonSpeedupMinResumeTick = originalCooldown + 1L;
                                pass.wakeAllSleepingForCohortReady(
                                        Math.max(outcome.ownedCopies, confirmOutcome.ownedCopies));
                                groupProbe.lastCohortWakeTick = gameTick;
                                groupProbe.suppressSentinelUntil = Long.MIN_VALUE;
                            } else if (originalCooldown > gameTick) {
                                groupProbe.suppressSentinelUntil = originalCooldown;
                            }
                        }
                    } else if (outcome.accepted && originalCooldown > gameTick) {
                        groupProbe.suppressSentinelUntil = originalCooldown;
                    }
                }
            }

            int attemptBudget = pass.activeTargetsNow();
            int targetLimit = grouped
                    ? groupedTargetCount(maxCopies, machineParallelism, attemptBudget)
                    : attemptBudget;
            int successfulTargets = 0;
            int singleChunkAuditsRemaining = groupSentinelEnabled
                    && !budget.limited()
                    && (fastMode
                            || groupProbe.lastSingleChunkAuditTick == Long.MIN_VALUE
                            || gameTick - groupProbe.lastSingleChunkAuditTick >= 2L)
                    ? 1 : 0;
            int auditPool = groupProbe != null ? Math.max(1, groupProbe.lastAuditCandidates) : 1;
            int auditMod = auditPool > 1 ? auditPool - 1 : 1;
            int auditTargetOrdinal = singleChunkAuditsRemaining > 0 && attemptBudget > 0
                    ? Math.floorMod(groupProbe.auditCursor++, auditMod)
                    : -1;
            boolean auditConfirmImmediate = false;
            int activeAuditSeen = 0;
            for (int attempts = 0;
                 attempts < attemptBudget && remaining > 0L
                        && successfulTargets < targetLimit;
                 attempts++) {
                if (!budget.allowVisit()) {
                    if (!grouped) pass.deferRamp();
                    break;
                }
                var connection = pass.poll();
                if (connection == null) {
                    break;
                }
                if (blocked.test(connection)) {
                    pauseTarget(connection);
                    continue;
                }

                boolean declaredUnbounded = unboundedInputs.test(connection);
                if (declaredUnbounded) batchCadence.removePattern(connection, pattern);
                long retryAfter = declaredUnbounded ? gameTick : retryAfter(connection, pattern, gameTick);
                if (retryAfter > gameTick) {
                    pass.cooldown(connection, retryAfter);
                    continue;
                }
                var state = existingState(connection);
                if (state == null) {
                    pass.remove(connection);
                    continue;
                }
                if (!state.ready) {
                    pass.cooldown(
                            connection,
                            Math.max(gameTick + 1L, state.cooldownUntil));
                    continue;
                }

                boolean probing = isProbing(state, gameTick);
                boolean exploratoryAttempt = !declaredUnbounded &&
                        batchCadence.isExploratoryAttempt(
                                connection, pattern);
                boolean reopenReservoirTail =
                        batchCadence.shouldReopenReservoirTail(
                                connection, pattern);
                if (reopenReservoirTail) {
                    ((ProviderTarget) connection)
                            .reopenReservoirTailAudit(pattern, gameTick);
                }
                // P is a grouping hint, not a physical batch size. Let the
                // existing H,H,2H ramp prove what the selected machine accepts.
                int groupedSlotsLeft = Math.min(
                        targetLimit - successfulTargets, attemptBudget - attempts);
                long groupedShare = grouped
                        ? 1L + (remaining - 1L) / groupedSlotsLeft
                        : remaining;
                long share = Math.min(
                        remaining, grouped
                                ? pass.raiseAllowance(connection, groupedShare)
                                : pass.allowance(connection));
                int targetsLeft = attemptBudget - attempts;
                long equalShareLimit = grouped ? remaining / targetsLeft : pass.rampShare(remaining, targetsLeft);
                long rampAllowance = declaredUnbounded ? equalShareLimit : ((ProviderTarget) connection)
                        .batchStepRampAllowance(
                                pattern, equalShareLimit, gameTick);
                int reservoirCapacity = ((ProviderTarget) connection)
                        .reservoirRefillCapacity(pattern, gameTick);
                boolean bulkRefill = batchCadence.usesBulkRefill(
                        connection, pattern, reservoirCapacity);
                if (rampAllowance > share
                        && rampAllowance <= equalShareLimit) {
                    share = Math.min(
                            remaining,
                            pass.raiseRampAllowance(
                                    connection, rampAllowance));
                }
                boolean singleChunkAudited = false;
                int singleChunkCap = 0;
                if (!declaredUnbounded && !bulkRefill && batchCadence.usesSingleChunkRefill(connection, pattern)
                        && (!exploratoryAttempt || !reopenReservoirTail)) {
                    int candidate = ((ProviderTarget) connection)
                            .batchStepProvenChunk(
                                    pattern, remaining, gameTick);
                    boolean isAuditCandidate = batchCadence.isLongSingleChunkAuditCandidate(connection, pattern);
                    boolean auditThisTarget = singleChunkAuditsRemaining > 0
                            && isAuditCandidate
                            && (auditConfirmImmediate || activeAuditSeen == auditTargetOrdinal);
                    if (isAuditCandidate) {
                        activeAuditSeen++;
                    }
                    if (auditThisTarget) {
                        singleChunkAuditsRemaining--;
                        auditConfirmImmediate = false;
                        singleChunkAudited = true;
                        singleChunkCap = candidate;
                        groupProbe.lastSingleChunkAuditTick = gameTick;
                    } else {
                        share = Math.min(share, candidate);
                    }
                }
                if (grouped) {
                    share = Math.min(share, groupedShare);
                }
                if (share <= 0L) {
                    continue;
                }
                ((ProviderTarget) connection).preferSegmentedReservoirRefill(
                        pattern, bulkRefill && share >= reservoirCapacity);
                boolean preserveBatchHistory =
                        batchCadence.shouldPreserveBatchHistory(
                                connection, pattern, gameTick)
                        || ((ProviderTarget) connection)
                                .hasReservoirBatchState(pattern, gameTick);
                BatchAttemptResult result;
                try {
                    result = attempt.push(
                            connection,
                            share,
                            exploratoryAttempt,
                            preserveBatchHistory);
                } finally {
                    ((ProviderTarget) connection)
                            .preferSegmentedReservoirRefill(pattern, false);
                }
                if (result.outcome.consumesTargetAttempt()) {
                    state.probeArmed = false;
                }
                if (result.ownedCopies > 0L) {
                    // A partially accepting machine must not strand the remainder
                    // while backup machines are idle. Each target still gets at most one visit.
                    if (!grouped || result.ownedCopies >= groupedShare) {
                        successfulTargets++;
                    }
                    boolean callerLimited = result.requestLimited;
                    // When an active single-chunk audit rejects its 2nd chunk, it proved
                    // the machine is still draining 1 chunk — keep the exact same cadence
                    // sample flag as its non-audited peers so it stays in phase.
                    boolean effectiveFullChunk = result.acceptedFullChunk
                            || (singleChunkAudited && result.ownedCopies == singleChunkCap);
                    int coverageTicks = declaredUnbounded ? 1 : batchCadence.recordSuccess(
                            connection,
                            pattern,
                            gameTick,
                            result.ownedCopies,
                            effectiveFullChunk,
                            result.baselineStatus,
                            callerLimited,
                            fastMode && !budget.limited(),
                            groupSentinelEnabled,
                            pass.idleGap(connection));
                    if (nonSpeedupMinResumeTick > gameTick + coverageTicks) {
                        coverageTicks = (int) Math.min(
                                Integer.MAX_VALUE, nonSpeedupMinResumeTick - gameTick);
                    }
                    pass.successAndCover(
                            connection, result.ownedCopies, coverageTicks);
                    recordSuccess(connection, pattern, gameTick, false);
                    remaining -= result.ownedCopies;
                    recordPushSuccess(state, probing, gameTick);
                    if (blocked.test(connection)) {
                        pauseTarget(connection);
                        ready.remove(connection);
                    }
                    if (result.outcome == WirelessPushOutcome.GLOBAL_ABORT) {
                        return remaining;
                    }
                    if (groupSentinelEnabled
                            && batchCadence.consumeSpeedupDetected(connection, pattern)
                            && (groupProbe.lastCohortWakeTick == Long.MIN_VALUE
                                    || gameTick - groupProbe.lastCohortWakeTick >= 10L)) {
                        if (groupProbe.recordSpeedupConfirmation(gameTick, connection)) {
                            batchCadence.resetPatternForGroupSpeedup(
                                    pattern, gameTick, groupProbe.lastAuditConfirmTarget, connection);
                            for (var peer : validReference) {
                                ((ProviderTarget) peer)
                                        .reopenReservoirTailAudit(pattern, gameTick);
                            }
                            int woken = pass.wakeAllSleeping();
                            attemptBudget += woken;
                            targetLimit += woken;
                            groupProbe.lastCohortWakeTick = gameTick;
                        } else if (singleChunkAudited) {
                            // Confirm immediately on one more peer in the same tick.
                            singleChunkAuditsRemaining++;
                            auditConfirmImmediate = true;
                        }
                    }
                    continue;
                }

                switch (result.outcome) {
                    case HARD_FAIL -> {
                        int retryDelay = recordBatchFailure(
                                connection, pattern, gameTick, result);
                        if (!alive.test(connection)) {
                            pass.remove(connection);
                            removeTarget(connection);
                            targetRemoved.accept(connection);
                        } else {
                            long due = batchRetryAfter(
                                    connection, pattern, gameTick,
                                    fastMode, result, retryDelay);
                            pass.cooldown(connection, due);
                        }
                    }
                    case SOFT_FAIL -> {
                        int retryDelay = recordBatchFailure(
                                connection, pattern, gameTick, result);
                        long due = batchRetryAfter(
                                connection, pattern, gameTick,
                                fastMode, result, retryDelay);
                        pass.cooldown(connection, due);
                    }
                    case GLOBAL_ABORT -> {
                        return remaining;
                    }
                    case SUCCESS -> {
                    }
                }
            }
            if (groupProbe != null && activeAuditSeen > 0) {
                groupProbe.lastAuditCandidates = activeAuditSeen;
            }
        }
        return remaining;
    }

    @Nullable
    private WirelessConnection pickSleepingSentinel(
            DispatchFairnessScheduler<WirelessConnection, IPatternDetails>.Pass pass,
            IPatternDetails pattern,
            GroupProbeState groupProbe,
            @Nullable WirelessConnection exclude,
            long gameTick) {
        int size = validReference.size();
        if (size == 0) {
            return null;
        }
        int scan = Math.min(8, size);
        for (int i = 0; i < scan; i++) {
            int idx = Math.floorMod(groupProbe.cursor++, size);
            var candidate = validReference.get(idx);
            if (candidate == exclude || blocked.test(candidate)) {
                continue;
            }
            var state = existingState(candidate);
            if (state == null || !state.ready) {
                continue;
            }
            boolean reservoirTarget = ((ProviderTarget) candidate)
                    .hasReservoirBatchState(pattern, gameTick);
            if (pass.isSentinelEligible(candidate)
                    && batchCadence.isLongSleepSentinelCandidate(
                            candidate, pattern, gameTick, reservoirTarget)) {
                return candidate;
            }
        }
        return null;
    }

    private SentinelProbeOutcome probeSleepingSentinel(
            DispatchFairnessScheduler<WirelessConnection, IPatternDetails>.Pass pass,
            IPatternDetails pattern,
            WirelessConnection connection,
            long remaining,
            long gameTick,
            boolean fastMode,
            long originalCooldown,
            BatchAttempt attempt,
            Predicate<WirelessConnection> alive,
            Consumer<WirelessConnection> targetRemoved,
            Predicate<WirelessConnection> unboundedInputs) {
        boolean declaredUnbounded = unboundedInputs.test(connection);
        if (declaredUnbounded) {
            return new SentinelProbeOutcome(remaining, 0L, false, false, false);
        }
        if (retryAfter(connection, pattern, gameTick) > gameTick) {
            return new SentinelProbeOutcome(remaining, 0L, false, false, false);
        }
        var state = existingState(connection);
        if (state == null || !state.ready || !pass.leaseSentinel(connection)) {
            return new SentinelProbeOutcome(remaining, 0L, false, false, false);
        }
        var providerTarget = (ProviderTarget) connection;
        int reservoirCapacity = providerTarget.reservoirRefillCapacity(pattern, gameTick);
        boolean segmentedSentinel = reservoirCapacity > 0;
        long share = Math.min(remaining, pass.allowance(connection));
        int targets = Math.max(1, validReference.size());
        long equalShareLimit = Math.max(1L, remaining / targets);
        long rampAllowance = providerTarget
                .batchStepRampAllowance(pattern, equalShareLimit, gameTick);
        if (segmentedSentinel && reservoirCapacity > rampAllowance) {
            rampAllowance = Math.min(equalShareLimit, reservoirCapacity);
        }
        if (rampAllowance > share && rampAllowance <= equalShareLimit) {
            share = Math.min(remaining, pass.raiseAllowance(connection, rampAllowance));
        }
        if (share <= 0L) {
            pass.restoreSentinelCooldown(connection);
            return new SentinelProbeOutcome(remaining, 0L, false, false, false);
        }
        boolean probing = isProbing(state, gameTick);
        providerTarget.preferSegmentedReservoirRefill(
                pattern, segmentedSentinel && share >= reservoirCapacity);
        BatchAttemptResult result;
        try {
            result = attempt.push(connection, share, true, true);
        } finally {
            providerTarget.preferSegmentedReservoirRefill(pattern, false);
        }
        if (result.outcome.consumesTargetAttempt()) {
            state.probeArmed = false;
        }
        if (result.ownedCopies > 0L) {
            int coverageTicks = batchCadence.recordSuccess(
                    connection,
                    pattern,
                    gameTick,
                    result.ownedCopies,
                    result.acceptedFullChunk,
                    result.baselineStatus,
                    result.requestLimited,
                    fastMode && !budget.limited(),
                    true,
                    0L);
            boolean speedup = batchCadence.consumeSpeedupDetected(connection, pattern);
            if (speedup) {
                pass.successAndCover(connection, result.ownedCopies, coverageTicks);
            } else {
                long resumeAt = originalCooldown > gameTick
                        ? Math.max(originalCooldown + 1L, gameTick + coverageTicks)
                        : gameTick + coverageTicks;
                pass.successAndCooldownWithoutWindowBias(
                        connection, result.ownedCopies, resumeAt);
            }
            recordSuccess(connection, pattern, gameTick, false);
            long nextRemaining = remaining - result.ownedCopies;
            recordPushSuccess(state, probing, gameTick);
            if (blocked.test(connection)) {
                pauseTarget(connection);
                ready.remove(connection);
            }
            return new SentinelProbeOutcome(
                    nextRemaining,
                    result.ownedCopies,
                    true,
                    speedup,
                    result.outcome == WirelessPushOutcome.GLOBAL_ABORT);
        }
        if (result.outcome == WirelessPushOutcome.HARD_FAIL && !alive.test(connection)) {
            pass.remove(connection);
            removeTarget(connection);
            targetRemoved.accept(connection);
        } else {
            // A rejected sentinel probe must not disturb the sleeping target's
            // learned backoff, phase, or fairness window.
            pass.restoreSentinelCooldown(connection);
        }
        return new SentinelProbeOutcome(
                remaining,
                0L,
                false,
                false,
                result.outcome == WirelessPushOutcome.GLOBAL_ABORT);
    }

    private record SentinelProbeOutcome(
            long remaining, long ownedCopies, boolean accepted,
            boolean speedupDetected, boolean globalAbort) {
    }

    private static final class GroupProbeState {
        private int cursor;
        private int auditCursor;
        private int lastAuditCandidates = 1;
        private long lastSentinelTick = Long.MIN_VALUE;
        private long suppressSentinelUntil = Long.MIN_VALUE;
        private long lastSingleChunkAuditTick = Long.MIN_VALUE;
        private long lastCohortWakeTick = Long.MIN_VALUE;
        private long pendingSpeedupTick = Long.MIN_VALUE;
        @Nullable
        private WirelessConnection pendingSpeedupTarget;
        @Nullable
        private WirelessConnection lastAuditConfirmTarget;

        private boolean recordSpeedupConfirmation(long gameTick, WirelessConnection target) {
            if (pendingSpeedupTick != Long.MIN_VALUE
                    && gameTick - pendingSpeedupTick <= 2L
                    && pendingSpeedupTarget != target) {
                lastAuditConfirmTarget = pendingSpeedupTarget;
                pendingSpeedupTick = Long.MIN_VALUE;
                pendingSpeedupTarget = null;
                return true;
            }
            pendingSpeedupTick = gameTick;
            pendingSpeedupTarget = target;
            return false;
        }
    }

    private int recordBatchFailure(
            WirelessConnection connection,
            IPatternDetails pattern,
            long gameTick,
            BatchAttemptResult result) {
        if (result.attemptedCopies > 0) {
            return batchCadence.recordFailure(connection, pattern, gameTick);
        }
        return 0;
    }

    private long batchRetryAfter(
            WirelessConnection connection,
            IPatternDetails pattern,
            long gameTick,
            boolean fastMode,
            BatchAttemptResult result,
            int retryDelay) {
        if (result.attemptedCopies > 0) {
            int delay = Math.max(1, retryDelay);
            if (delay >= COOLDOWN_MAX
                    && !batchCadence.hasSuccess(connection, pattern)) {
                delay = COOLDOWN_MAX - 1;
            }
            return gameTick + delay;
        }
        return recordRejection(connection, pattern, gameTick, fastMode);
    }

    private static boolean isProbing(
            ConnectionState state, long gameTick) {
        return state.probeArmed
                && state.cooldownUntil >= 0L
                && gameTick < state.cooldownUntil;
    }

    private static void recordPushSuccess(
            ConnectionState state, boolean probing, long gameTick) {
        if (probing) {
            state.onProbeSuccess();
        } else {
            state.onPushSuccess(gameTick);
        }
    }

    private static void recordPushFailure(
            ConnectionState state, boolean probing, long gameTick) {
        if (probing) {
            state.onProbeFail();
        } else {
            state.onPushFail(gameTick);
        }
    }

    void scheduleAfterFailure(
            WirelessConnection connection,
            ConnectionState state,
            boolean fastMode) {
        if (blocked.test(connection)) {
            return;
        }
        state.ready = false;
        state.probeArmed = false;
        if (state.cooldownUntil < 0) {
            state.ready = true;
            enqueue(connection, state);
            return;
        }

        long targetTick = state.cooldownUntil;
        if (fastMode && !state.probedThisCycle) {
            float level = PROBE_LEVELS[state.probeLevelIndex];
            if (level >= 1.0f) {
                long probeTick = state.cooldownUntil - (int) level;
                if (probeTick > lastWheelTick) {
                    targetTick = probeTick;
                }
            } else {
                int interval = Math.round(1.0f / level);
                if (state.probeSkipCounter >= interval) {
                    long probeTick = state.cooldownUntil - 1;
                    if (probeTick > lastWheelTick) {
                        targetTick = probeTick;
                    }
                }
            }
        }
        targetTick = Math.max(targetTick, lastWheelTick + 1);
        wheel[(int) (targetTick & WHEEL_MASK)].add(connection);
    }

    void markDirty() {
        structuresDirty = true;
    }

    void retainStates(Iterable<WirelessConnection> valid) {
        var retained = new java.util.HashSet<WirelessConnection>();
        for (var connection : valid) {
            retained.add(connection);
        }
        var removed = new ArrayList<WirelessConnection>();
        for (var connection : states.keySet()) {
            if (!retained.contains(connection)) {
                removed.add(connection);
            }
        }
        for (var connection : removed) {
            removeTarget(connection);
        }
    }

    void clear() {
        validReference = List.of();
        structuresDirty = true;
        lastWheelTick = -1L;
        for (var slot : wheel) {
            slot.clear();
        }
        ready.clear();
        patternsChanged();
        states.clear();
    }

    private void removePenalties(WirelessConnection target) {
        var byPattern = penalties.remove(target);
        if (byPattern == null) {
            return;
        }
        for (var pattern : byPattern.keySet()) {
            penaltyExpirations.remove(
                    new TargetPatternKey<>(target, pattern));
        }
    }

    private void touchPattern(IPatternDetails pattern, long gameTick) {
        boolean wasEmpty = patternActivity.isEmpty();
        patternActivity.putAndMoveToLast(pattern, gameTick);
        if (wasEmpty) wakeMaintenance.run();
    }

    boolean hasMaintenanceWork() {
        return !patternActivity.isEmpty() || penaltyExpirations.size() > 0;
    }

    void registerRestoredHistory(List<WirelessConnection> connections, long gameTick) {
        for (var target : connections) {
            state(target);
            ((ProviderTarget) target).forEachBatchHistoryPattern(
                    pattern -> touchPattern(pattern, gameTick));
        }
    }

    void maintain(long gameTick) {
        if (lastMaintenanceTick == gameTick) return;
        lastMaintenanceTick = gameTick;
        purgeExpiredPenalties(gameTick);
        boolean historyRemoved = false;
        for (int budget = PATTERN_CLEANUP_BUDGET; budget > 0 && !patternActivity.isEmpty(); budget--) {
            var pattern = patternActivity.firstKey();
            long lastUsed = patternActivity.getOrDefault(pattern, 0L);
            if (gameTick >= lastUsed && gameTick - lastUsed <= IDLE_PATTERN_TICKS) break;
            if (!fairness.removePattern(pattern)) {
                // A reentrant world callback must not invalidate an open pass.
                patternActivity.putAndMoveToLast(pattern, gameTick);
                continue;
            }
            patternActivity.removeFirstLong();
            groupProbes.remove(pattern);
            historyRemoved = true;
            for (var target : states.keySet()) {
                batchCadence.removePattern(target, pattern);
                ((ProviderTarget) target).clearBatchHistory(pattern);
                removeRejectionHistory(target, pattern);
            }
        }
        if (historyRemoved) saveHistoryChanges.run();
    }

    private void purgeExpiredPenalties(long gameTick) {
        TargetPatternKey<WirelessConnection> expired;
        while ((expired = penaltyExpirations.pollDue(gameTick)) != null) {
            var byPattern = penalties.get(expired.target());
            if (byPattern == null) {
                continue;
            }
            var penalty = byPattern.get(expired.pattern());
            if (penalty == null) continue;
            // Renew only when the old expiry is reached, not on every transfer.
            // Retry readiness and forgetting the learned period are separate.
            long expires = penalty.lastActivityTick + REJECTION_HISTORY_TICKS;
            if (expires > gameTick) {
                penaltyExpirations.schedule(expired, expires);
                continue;
            }
            byPattern.remove(expired.pattern());
            if (byPattern.isEmpty()) {
                penalties.remove(expired.target());
            }
        }
    }

    private void rebuild(
            List<WirelessConnection> valid,
            long gameTick) {
        for (var slot : wheel) {
            slot.clear();
        }
        ready.clear();
        for (var connection : valid) {
            if (blocked.test(connection)) {
                continue;
            }
            var state = state(connection);
            if (state.cooldownUntil >= 0 && gameTick < state.cooldownUntil) {
                state.ready = false;
                state.probeArmed = false;
                wheel[(int) (state.cooldownUntil & WHEEL_MASK)].add(connection);
            } else {
                state.ready = true;
                state.probeArmed = false;
                enqueue(connection, state);
            }
        }
        validReference = valid;
        topologyVersion++;
        structuresDirty = false;
        lastWheelTick = gameTick;
    }

    private void advance(
            long gameTick,
            boolean fastMode) {
        if (lastWheelTick < 0) {
            lastWheelTick = gameTick - 1;
        }
        long delta = gameTick - lastWheelTick;
        if (delta <= 0) {
            return;
        }
        int steps = (int) Math.min(delta, WHEEL_SIZE);
        for (int i = 0; i < steps; i++) {
            long tick = lastWheelTick + 1 + i;
            var slot = wheel[(int) (tick & WHEEL_MASK)];
            var iterator = slot.iterator();
            while (iterator.hasNext()) {
                var connection = iterator.next();
                if (blocked.test(connection)) {
                    iterator.remove();
                    continue;
                }
                var state = states.get(connection);
                if (state == null) {
                    iterator.remove();
                    continue;
                }
                boolean fire = state.cooldownUntil < 0
                        || tick >= state.cooldownUntil;
                boolean probe = false;
                if (!fire && fastMode && !state.probedThisCycle
                        && state.isInProbeWindow(tick)) {
                    fire = true;
                    probe = true;
                }
                if (fire) {
                    iterator.remove();
                    state.ready = true;
                    state.probeArmed = probe;
                    enqueue(connection, state);
                }
            }
        }
        lastWheelTick = gameTick;
    }

    private void enqueue(
            WirelessConnection connection,
            ConnectionState state) {
        if (!state.ready || blocked.test(connection)) {
            return;
        }
        ready.offer(connection);
    }

    static final class ConnectionState {
        long cooldownUntil = -1L;
        int cooldown = COOLDOWN_INIT;
        int searchLow = COOLDOWN_MIN;
        int searchHigh = COOLDOWN_MAX;
        int stableSuccesses;
        int failureStreak;
        int probeLevelIndex;
        int probeSkipCounter;
        boolean probedThisCycle;
        boolean ready = true;
        boolean probeArmed;
        boolean queued;

        boolean isInProbeWindow(long gameTick) {
            if (cooldownUntil < 0 || gameTick >= cooldownUntil
                    || probedThisCycle) {
                return false;
            }
            float level = PROBE_LEVELS[probeLevelIndex];
            if (level >= 1.0f) {
                return gameTick == cooldownUntil - (int) level;
            }
            int interval = Math.round(1.0f / level);
            return probeSkipCounter >= interval
                    && gameTick == cooldownUntil - 1;
        }

        void onProbeSuccess() {
            probeLevelIndex = 0;
            probeSkipCounter = 0;
            probedThisCycle = true;
            cooldownUntil = -1L;
        }

        void onProbeFail() {
            probeLevelIndex = Math.min(
                    probeLevelIndex + 1, PROBE_LEVELS.length - 1);
            probeSkipCounter = 0;
            probedThisCycle = true;
        }

        void onPushSuccess(long gameTick) {
            if (cooldownUntil < 0) {
                return;
            }
            failureStreak = 0;
            if (nearBand()) {
                stableSuccesses++;
                if (stableSuccesses >= COOLDOWN_STABLE_SUCCESSES) {
                    cooldown = Math.max(COOLDOWN_MIN, cooldown - 1);
                    stableSuccesses = 0;
                }
            } else {
                stableSuccesses = 0;
                searchHigh = cooldown;
                cooldown = Math.max(searchLow, (searchLow + searchHigh) / 2);
                cooldown = Math.clamp(cooldown, COOLDOWN_MIN, COOLDOWN_MAX);
            }
            cooldownUntil = -1L;
        }

        void onPushFail(long gameTick) {
            if (cooldownUntil < 0) {
                int delay = cooldown >= COOLDOWN_MAX ? COOLDOWN_MAX - 1 : cooldown;
                cooldownUntil = gameTick + delay;
                stableSuccesses = 0;
                probedThisCycle = false;
                probeSkipCounter++;
                return;
            }
            stableSuccesses = 0;
            if (nearBand()) {
                failureStreak++;
                int step = Math.min(2, 1 + (failureStreak - 1) / 4);
                cooldown = Math.min(COOLDOWN_MAX, cooldown + step);
            } else {
                failureStreak = 0;
                searchLow = cooldown + 1;
                if (searchLow > searchHigh) {
                    searchLow = COOLDOWN_MAX;
                    searchHigh = COOLDOWN_MAX;
                    cooldown = COOLDOWN_MAX;
                } else {
                    cooldown = (searchLow + searchHigh) / 2;
                    cooldown = Math.clamp(
                            cooldown, COOLDOWN_MIN, COOLDOWN_MAX);
                }
            }
            int delay = cooldown >= COOLDOWN_MAX ? COOLDOWN_MAX - 1 : cooldown;
            cooldownUntil = gameTick + delay;
            probedThisCycle = false;
            probeSkipCounter++;
        }

        private boolean nearBand() {
            return searchHigh - searchLow <= COOLDOWN_NEAR_BAND;
        }

    }

    private static final class Penalty {
        private final TransferPollSchedule schedule = new TransferPollSchedule();
        private int coldProbes;
        private long lastActivityTick;
        private long retryAfter;
    }

    @FunctionalInterface
    interface BatchAttempt {
        BatchAttemptResult push(
                WirelessConnection connection,
                long maxCopies,
                boolean exploratoryAttempt,
                boolean preserveBatchHistoryOnRejection);
    }

    record BatchAttemptResult(
            long ownedCopies,
            int attemptedCopies,
            boolean acceptedFullChunk,
            boolean requestLimited,
            ProviderTarget.BaselineStatus baselineStatus,
            WirelessPushOutcome outcome) {
    }

    @FunctionalInterface
    interface SingleAttempt {
        WirelessPushOutcome push(WirelessConnection connection);
    }

    /** Ready-queue ownership is local because queued state belongs to dispatch. */
    private final class ReadyQueue {
        private final ArrayDeque<WirelessConnection> queue = new ArrayDeque<>();

        boolean offer(WirelessConnection target) {
            var state = states.get(target);
            if (state == null || state.queued) {
                return false;
            }
            state.queued = true;
            queue.addLast(target);
            return true;
        }

        WirelessConnection peek() {
            return queue.peekFirst();
        }

        WirelessConnection removeHead() {
            var target = queue.pollFirst();
            if (target != null) {
                var state = states.get(target);
                if (state != null) {
                    state.queued = false;
                }
            }
            return target;
        }

        WirelessConnection rotateHeadToTail() {
            var target = queue.pollFirst();
            if (target != null) {
                queue.addLast(target);
            }
            return target;
        }

        boolean remove(WirelessConnection target) {
            if (!queue.remove(target)) {
                return false;
            }
            var state = states.get(target);
            if (state != null) {
                state.queued = false;
            }
            return true;
        }

        boolean isEmpty() {
            return queue.isEmpty();
        }

        int size() {
            return queue.size();
        }

        void clear() {
            queue.clear();
            for (var state : states.values()) {
                state.queued = false;
            }
        }
    }
}
