package com.moakiee.ae2lt.logic.provider;

import com.moakiee.ae2lt.logic.transfer.TransferPollSchedule;
import com.moakiee.ae2lt.logic.provider.WirelessTargetReadiness.ConnectionState;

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
    private static final int REJECTION_HISTORY_TICKS = 100;
    private static final int IDLE_PATTERN_TICKS = 100;
    private static final int PATTERN_CLEANUP_BUDGET = 4;
    private final ProviderDispatchBudget budget = new ProviderDispatchBudget();

    private final WirelessOverflowQueue overflow = new WirelessOverflowQueue();
    private final Predicate<WirelessConnection> blocked = overflow::contains;
    private final WirelessTargetReadiness readiness = new WirelessTargetReadiness(blocked);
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
    private boolean membershipInvalidated;
    private long topologyVersion;

    ProviderWirelessDispatch() {
        this(() -> {}, () -> {});
    }

    ProviderWirelessDispatch(Runnable wakeMaintenance, Runnable saveHistoryChanges) {
        this.wakeMaintenance = wakeMaintenance;
        this.saveHistoryChanges = saveHistoryChanges;
    }

    ProviderDispatchBudget budget() {
        return budget;
    }

    WirelessOverflowQueue overflow() {
        return overflow;
    }

    @Nullable
    ConnectionState existingState(WirelessConnection connection) {
        return readiness.existingState(connection);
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
        if (delay == maximum) {
            int index = penalty.coldProbes++;
            delay = fast ? ColdProbeSchedule.fast(index) : ColdProbeSchedule.normal(index);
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
        readiness.resume(target, gameTick);
    }

    void removeTarget(WirelessConnection target) {
        removePenalties(target);
        batchCadence.removeTarget(target);
        fairness.removeTarget(target);
        if (readiness.remove(target)) {
            // A transient hard failure can remove a target while the validated
            // connection list still contains the same address. Force prepare()
            // to rebuild even when the next topology snapshot compares equal,
            // otherwise the recovered target is never added back to a ready queue.
            structuresDirty = true;
            membershipInvalidated = true;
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
                if (membershipInvalidated || !valid.equals(validReference)) topologyVersion++;
                membershipInvalidated = false;
                validReference = valid;
                structuresDirty = false;
                readiness.rebuild(valid, gameTick);
            }
        }
        readiness.advance(gameTick, fastMode);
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
        var readyQueue = readiness.queue;
        int scanBudget = Math.min(targetAttempts, readyQueue.size());
        while (scanBudget-- > 0 && !readyQueue.isEmpty()) {
            var connection = readyQueue.first();
            if (blocked.test(connection)) {
                readyQueue.remove(connection);
                continue;
            }
            var state = existingState(connection);
            if (state == null || !state.ready) {
                readyQueue.remove(connection);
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
                        readyQueue.remove(connection);
                    }
                    return true;
                }
                case HARD_FAIL -> {
                    readyQueue.remove(connection);
                    if (!alive.test(connection)) {
                        removeTarget(connection);
                        targetRemoved.accept(connection);
                    } else {
                        recordPushFailure(state, probing, gameTick);
                        readiness.scheduleAfterFailure(connection, state, fastMode);
                    }
                }
                case SOFT_FAIL -> {
                    readyQueue.remove(connection);
                    recordPushFailure(state, probing, gameTick);
                    readiness.scheduleAfterFailure(connection, state, fastMode);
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
                            readiness.queue.remove(connection);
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
        var readyQueue = readiness.queue;
        long remaining = maxCopies;
        int attemptBudget = !readyQueue.isEmpty() && budget.allowVisit() ? 1 : 0;
        for (int attempts = 0;
             attempts < attemptBudget && remaining > 0L && !readyQueue.isEmpty();
             attempts++) {
            var connection = readyQueue.first();
            if (blocked.test(connection)) {
                readyQueue.remove(connection);
                continue;
            }
            var state = existingState(connection);
            if (state == null || !state.ready) {
                readyQueue.remove(connection);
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
                    readyQueue.remove(connection);
                }
                return remaining;
            }

            switch (result.outcome) {
                case HARD_FAIL -> {
                    readyQueue.remove(connection);
                    if (!alive.test(connection)) {
                        removeTarget(connection);
                        targetRemoved.accept(connection);
                    } else {
                        recordPushFailure(state, probing, gameTick);
                        readiness.scheduleAfterFailure(connection, state, fastMode);
                    }
                }
                case SOFT_FAIL -> {
                    readyQueue.remove(connection);
                    recordPushFailure(state, probing, gameTick);
                    readiness.scheduleAfterFailure(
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
                        readiness.queue.remove(connection);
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
                    case HARD_FAIL, SOFT_FAIL -> {
                        if (result.outcome == WirelessPushOutcome.HARD_FAIL && !alive.test(connection)) {
                            pass.remove(connection);
                            removeTarget(connection);
                            targetRemoved.accept(connection);
                        } else {
                            pass.cooldown(connection, batchRetryAfter(connection, pattern, gameTick,
                                    fastMode, result, declaredUnbounded));
                        }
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
                readiness.queue.remove(connection);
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

    private long batchRetryAfter(
            WirelessConnection connection,
            IPatternDetails pattern,
            long gameTick,
            boolean fastMode,
            BatchAttemptResult result,
            boolean declaredUnbounded) {
        // Unbounded inputs have no refill history. Retain rejection backoff in the
        // availability schedule instead of restarting the first two-tick probe forever.
        if (result.attemptedCopies > 0 && !declaredUnbounded) {
            int delay = batchCadence.recordFailure(connection, pattern, gameTick, true);
            return gameTick + Math.max(1, delay);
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

    void markDirty() {
        structuresDirty = true;
    }

    void retainStates(Iterable<WirelessConnection> valid) {
        var retained = new java.util.HashSet<WirelessConnection>();
        for (var connection : valid) {
            retained.add(connection);
        }
        var removed = new ArrayList<WirelessConnection>();
        for (var connection : readiness.targets()) {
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
        membershipInvalidated = false;
        readiness.clear();
        patternsChanged();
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
            readiness.state(target);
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
            for (var target : readiness.targets()) {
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
}
