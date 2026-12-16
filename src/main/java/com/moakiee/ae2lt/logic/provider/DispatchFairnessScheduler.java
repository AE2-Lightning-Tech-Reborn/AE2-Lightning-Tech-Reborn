package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

import it.unimi.dsi.fastutil.longs.Long2IntAVLTreeMap;
import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;

/**
 * Runtime-only, pattern-scoped fair target scheduler.
 *
 * <p>Successfully owned pattern copies are counted in 100-tick accounting windows.
 * A pass always leases the least-served active targets first and leases every
 * target at most once. Targets in rejection cooldown or provider-owned overflow
 * are excluded from both the window average and the priority queue. Normal
 * refill waits only defer polling; their owned copies remain in the window.
 *
 * <p>A target that becomes eligible midway through a window starts at the
 * current window average. This is deliberately a scheduling credit rather than
 * a fabricated physical dispatch: unavailable machines do not accumulate debt
 * that would otherwise monopolize all work when they return.
 */
final class DispatchFairnessScheduler<T, P> {

    static final int WINDOW_TICKS = 100;
    private static final int MIN_READY_COMPACTION_SIZE = 64;
    private static final int READY_COMPACTION_MULTIPLIER = 4;

    private final Map<P, PatternState<T>> patterns;
    private final Set<T> pausedTargets = new HashSet<>();
    private long sequence;

    DispatchFairnessScheduler() {
        this(new HashMap<>());
    }

    private DispatchFairnessScheduler(Map<P, PatternState<T>> patterns) {
        this.patterns = patterns;
    }

    static <T> DispatchFairnessScheduler<T, IPatternDetails>
            forCanonicalPatterns() {
        return new DispatchFairnessScheduler<>(
                CanonicalPatternMaps.create());
    }

    Pass beginPass(
            P pattern,
            Collection<T> currentTargets,
            long topologyVersion,
            long gameTick) {
        var state = stateFor(pattern, gameTick);
        synchronizeTargets(state, currentTargets, topologyVersion);
        activateDueTargets(state, gameTick);
        if (state.passOpen) {
            throw new IllegalStateException("A fairness pass is already open for this pattern");
        }
        state.passOpen = true;
        return new Pass(state, gameTick);
    }

    void excludeUntil(
            P pattern,
            T target,
            long retryAfter,
            long gameTick) {
        var patternState = stateFor(pattern, gameTick);
        var targetState = ensureTarget(patternState, target);
        deactivate(patternState, targetState);
        targetState.cooldownUntil = Math.max(gameTick + 1L, retryAfter);
        targetState.readySinceTick = targetState.cooldownUntil;
        targetState.cooldownVersion++;
        queueCooldown(patternState, targetState);
    }

    void pauseTarget(T target) {
        if (!pausedTargets.add(target)) {
            return;
        }
        for (var patternState : patterns.values()) {
            var targetState = patternState.targets.get(target);
            if (targetState != null) {
                deactivate(patternState, targetState);
                // Pause owns the deadline until resume. The old heap entry may be
                // reclaimed by nextWakeTick without changing the result of resume.
                targetState.cooldownVersion++;
            }
        }
    }

    void resumeTarget(T target, long gameTick) {
        if (!pausedTargets.remove(target)) {
            return;
        }
        for (var patternState : patterns.values()) {
            advanceWindow(patternState, gameTick);
            activateDueTargets(patternState, gameTick);
            var targetState = patternState.targets.get(target);
            if (targetState == null || targetState.active) continue;
            if (targetState.cooldownUntil <= gameTick) {
                activateAtCurrentAverage(patternState, targetState);
            } else {
                targetState.cooldownVersion++;
                queueCooldown(patternState, targetState);
            }
        }
    }

    void removeTarget(T target) {
        pausedTargets.remove(target);
        for (var patternState : patterns.values()) {
            var targetState = patternState.targets.remove(target);
            if (targetState != null) {
                removeState(patternState, targetState);
            }
        }
    }

    void clear() {
        patterns.clear();
        pausedTargets.clear();
    }

    boolean removePattern(P pattern) {
        var state = patterns.get(pattern);
        if (state != null && state.passOpen) return false;
        patterns.remove(pattern);
        return true;
    }

    long dispatchCount(P pattern, T target, long gameTick) {
        var patternState = stateFor(pattern, gameTick);
        activateDueTargets(patternState, gameTick);
        var targetState = patternState.targets.get(target);
        return targetState == null ? 0L : targetState.ownedCopies;
    }

    long minimumActiveDispatchCount(P pattern, long gameTick) {
        var patternState = stateFor(pattern, gameTick);
        activateDueTargets(patternState, gameTick);
        long minimum = Long.MAX_VALUE;
        for (var targetState : patternState.targets.values()) {
            if (targetState.active) {
                minimum = Math.min(minimum, targetState.ownedCopies);
            }
        }
        return minimum == Long.MAX_VALUE ? 0L : minimum;
    }

    long maximumActiveDispatchCount(P pattern, long gameTick) {
        var patternState = stateFor(pattern, gameTick);
        activateDueTargets(patternState, gameTick);
        long maximum = 0L;
        for (var targetState : patternState.targets.values()) {
            if (targetState.active) {
                maximum = Math.max(maximum, targetState.ownedCopies);
            }
        }
        return maximum;
    }

    int activeTargetCount(P pattern, long gameTick) {
        var patternState = stateFor(pattern, gameTick);
        activateDueTargets(patternState, gameTick);
        return patternState.activeCount;
    }

    long nextWakeTick(P pattern, long gameTick) {
        var state = patterns.get(pattern);
        if (state == null) {
            return Long.MIN_VALUE;
        }
        if (state.activeCount > 0) {
            return gameTick + 1L;
        }
        while (!state.cooldowns.isEmpty()) {
            var entry = state.cooldowns.peek();
            var target = entry.targetState;
            if (target.removed
                    || target.cooldownVersion != entry.cooldownVersion
                    || pausedTargets.contains(target.target)) {
                var stale = state.cooldowns.poll();
                stale.targetState = null;
                state.freeCooldowns.addLast(stale);
                continue;
            }
            return Math.max(gameTick + 1L, entry.retryAfter);
        }
        return Long.MIN_VALUE;
    }

    private PatternState<T> stateFor(P pattern, long gameTick) {
        var state = patterns.computeIfAbsent(pattern, ignored -> new PatternState<>());
        advanceWindow(state, gameTick);
        return state;
    }

    private void advanceWindow(PatternState<T> state, long gameTick) {
        if (state.lastAdvancedTick == gameTick) {
            return;
        }

        if (state.lastAdvancedTick != Long.MIN_VALUE
                && gameTick < state.lastAdvancedTick) {
            while (!state.history.isEmpty()) recycleHistory(state, state.history.removeFirst());
            state.interruptedRampCeiling = 0L;
            state.windowSum = 0L;
            state.windowCountFrequencies.clear();
            for (var targetState : state.targets.values()) {
                targetState.ownedCopies = 0L;
                targetState.schedulingCredit = 0L;
                targetState.leased = false;
                targetState.leasedAllowance = 0L;
                targetState.queueVersion++;
                if (targetState.participatesInWindow()) {
                    addFrequency(state, 0L);
                    offer(state, targetState);
                }
            }
        }
        state.lastAdvancedTick = gameTick;

        long expireThrough = gameTick - WINDOW_TICKS;
        var first = state.history.peekFirst();
        if (first == null || first.gameTick > expireThrough) {
            return;
        }
        state.interruptedRampCeiling = 0L;
        if (state.history.peekLast().gameTick <= expireThrough) {
            while (!state.history.isEmpty()) {
                recycleHistory(state, state.history.removeFirst());
            }
            for (var targetState : state.targets.values()) {
                targetState.ownedCopies = 0L;
                targetState.schedulingCredit = 0L;
            }
            rebuildWindowAndReadyQueue(state);
            return;
        }

        var expired = state.history.removeFirst();
        var second = state.history.peekFirst();
        if (second == null || second.gameTick > expireThrough) {
            // Single-tick steady-state fast path: only one bucket expired.
            expireAmounts(state, expired.ownedCopies, false);
            expireAmounts(state, expired.schedulingCredits, true);
            recycleHistory(state, expired);
            return;
        }

        // Multiple buckets expired (e.g. warm restart after an idle gap):
        // apply all subtractions first, then rebuild the frequency map and
        // ready heap once in O(N) instead of O(buckets * N).
        subtractExpiredAmounts(state, expired.ownedCopies, false);
        subtractExpiredAmounts(state, expired.schedulingCredits, true);
        recycleHistory(state, expired);
        while (!state.history.isEmpty()
                && state.history.peekFirst().gameTick <= expireThrough) {
            var nextExpired = state.history.removeFirst();
            subtractExpiredAmounts(state, nextExpired.ownedCopies, false);
            subtractExpiredAmounts(state, nextExpired.schedulingCredits, true);
            recycleHistory(state, nextExpired);
        }
        rebuildWindowAndReadyQueue(state);
    }

    private void subtractExpiredAmounts(
            PatternState<T> state,
            Reference2LongOpenHashMap<TargetState<T>> amounts,
            boolean schedulingCredit) {
        if (amounts.isEmpty()) {
            return;
        }
        var entries = amounts.reference2LongEntrySet().fastIterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            var targetState = entry.getKey();
            if (targetState.removed) {
                continue;
            }
            if (schedulingCredit) {
                long amount = Math.min(targetState.schedulingCredit, entry.getLongValue());
                if (amount > 0L) {
                    targetState.schedulingCredit -= amount;
                }
            } else {
                long amount = Math.min(targetState.ownedCopies, entry.getLongValue());
                if (amount > 0L) {
                    targetState.ownedCopies -= amount;
                }
            }
        }
    }

    private void rebuildWindowAndReadyQueue(PatternState<T> state) {
        state.windowSum = 0L;
        state.windowCountFrequencies.clear();
        for (var entry : state.ready) {
            recycleReady(state, entry);
        }
        state.ready.clear();
        for (var targetState : state.targets.values()) {
            if (!targetState.participatesInWindow()) {
                continue;
            }
            long count = targetState.effectiveCount();
            state.windowSum = saturatingAdd(state.windowSum, count);
            addFrequency(state, count);
            if (targetState.active && !targetState.leased) {
                long version = ++targetState.queueVersion;
                queueReady(state, targetState, version);
            }
        }
    }

    private void expireAmounts(
            PatternState<T> state,
            Reference2LongOpenHashMap<TargetState<T>> amounts,
            boolean schedulingCredit) {
        var entries = amounts.reference2LongEntrySet().fastIterator();
        while (entries.hasNext()) {
            var entry = entries.next();
            var targetState = entry.getKey();
            if (targetState.removed) {
                continue;
            }
            long amount = Math.min(
                    schedulingCredit
                            ? targetState.schedulingCredit
                            : targetState.ownedCopies,
                    entry.getLongValue());
            if (amount <= 0L) {
                continue;
            }
            if (targetState.participatesInWindow()) {
                removeFrequency(state, targetState.effectiveCount());
                state.windowSum -= amount;
            }
            if (schedulingCredit) {
                targetState.schedulingCredit -= amount;
            } else {
                targetState.ownedCopies -= amount;
            }
            if (targetState.participatesInWindow()) {
                addFrequency(state, targetState.effectiveCount());
                offer(state, targetState);
            }
        }
    }

    private void synchronizeTargets(
            PatternState<T> state,
            Collection<T> currentTargets,
            long topologyVersion) {
        if (state.topologyVersion == topologyVersion) {
            return;
        }

        var retained = new HashSet<T>(currentTargets);
        var iterator = state.targets.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next();
            if (!retained.contains(entry.getKey())) {
                removeState(state, entry.getValue());
                iterator.remove();
            }
        }
        for (var target : currentTargets) {
            ensureTarget(state, target);
        }
        state.interruptedRampCeiling = 0L;
        state.topologyVersion = topologyVersion;
    }

    private TargetState<T> ensureTarget(PatternState<T> state, T target) {
        var existing = state.targets.get(target);
        if (existing != null) {
            return existing;
        }

        var created = new TargetState<>(target);
        state.targets.put(target, created);
        if (!pausedTargets.contains(target)) {
            activateAtCurrentAverage(state, created);
        }
        return created;
    }

    private void activateDueTargets(PatternState<T> state, long gameTick) {
        while (!state.cooldowns.isEmpty()
                && state.cooldowns.peek().retryAfter <= gameTick) {
            var due = state.cooldowns.poll();
            var targetState = due.targetState;
            boolean stale = due.cooldownVersion != targetState.cooldownVersion
                    || due.retryAfter != targetState.cooldownUntil
                    || !state.targets.containsKey(targetState.target)
                    || pausedTargets.contains(targetState.target)
                    || targetState.active;
            due.targetState = null;
            state.freeCooldowns.addLast(due);
            if (stale) {
                continue;
            }
            activateAtCurrentAverage(state, targetState);
        }
    }

    private void activateAtCurrentAverage(
            PatternState<T> state,
            TargetState<T> targetState) {
        long baseline = ceilingAverage(state.windowSum, state.windowTargetCount);
        // A planned refill delay is still normal participation in the window.
        // Crediting it as unavailable repeatedly hides real dispatch imbalance.
        if (!targetState.refillCoverage && targetState.effectiveCount() < baseline) {
            addSchedulingCredit(
                    state, targetState, baseline - targetState.effectiveCount());
        }
        if (!targetState.refillCoverage) {
            state.windowTargetCount++;
            state.windowSum = saturatingAdd(state.windowSum, targetState.effectiveCount());
            addFrequency(state, targetState.effectiveCount());
        }
        targetState.cooldownUntil = Long.MIN_VALUE;
        targetState.refillCoverage = false;
        targetState.active = true;
        targetState.leased = false;
        state.activeCount++;
        offer(state, targetState);
    }

    private void activateSentinelForSuccess(
            PatternState<T> state,
            TargetState<T> targetState) {
        long baseline = ceilingAverage(state.windowSum, state.windowTargetCount);
        if (!targetState.refillCoverage && targetState.effectiveCount() < baseline) {
            addSchedulingCredit(
                    state, targetState, baseline - targetState.effectiveCount());
        }
        if (!targetState.refillCoverage) {
            state.windowTargetCount++;
            state.windowSum = saturatingAdd(state.windowSum, targetState.effectiveCount());
            addFrequency(state, targetState.effectiveCount());
        }
        targetState.cooldownUntil = Long.MIN_VALUE;
        targetState.cooldownVersion++;
        targetState.refillCoverage = false;
        targetState.sentinel = false;
        targetState.active = true;
        state.activeCount++;
    }

    private void deactivate(PatternState<T> state, TargetState<T> targetState) {
        if (targetState.active) {
            state.activeCount--;
        }
        if (targetState.participatesInWindow()) {
            state.windowTargetCount--;
            state.windowSum -= targetState.effectiveCount();
            removeFrequency(state, targetState.effectiveCount());
        }
        targetState.active = false;
        targetState.refillCoverage = false;
        targetState.leased = false;
        targetState.sentinel = false;
        targetState.leasedAllowance = 0L;
        targetState.readySinceTick = Long.MIN_VALUE;
        targetState.lastIdleGap = 0L;
        targetState.queueVersion++;
    }

    private void removeState(PatternState<T> state, TargetState<T> targetState) {
        deactivate(state, targetState);
        targetState.removed = true;
        targetState.cooldownVersion++;
    }

    private void addSuccessfulCopies(
            PatternState<T> state,
            TargetState<T> targetState,
            long ownedCopies) {
        removeFrequency(state, targetState.effectiveCount());
        targetState.ownedCopies = saturatingAdd(
                targetState.ownedCopies, ownedCopies);
        state.windowSum = saturatingAdd(state.windowSum, ownedCopies);
        addFrequency(state, targetState.effectiveCount());
        addHistory(state, targetState, ownedCopies, false);
        targetState.lastSuccessfulSequence = ++sequence;
    }

    private void addSchedulingCredit(
            PatternState<T> state,
            TargetState<T> targetState,
            long credit) {
        if (credit <= 0L) {
            return;
        }
        if (targetState.active) {
            removeFrequency(state, targetState.effectiveCount());
            state.windowSum = saturatingAdd(state.windowSum, credit);
        }
        targetState.schedulingCredit = saturatingAdd(
                targetState.schedulingCredit, credit);
        if (targetState.active) {
            addFrequency(state, targetState.effectiveCount());
            offer(state, targetState);
        }
        addHistory(state, targetState, credit, true);
    }

    private void addHistory(
            PatternState<T> state,
            TargetState<T> targetState,
            long amount,
            boolean schedulingCredit) {
        if (amount <= 0L) {
            return;
        }
        WindowBucket<T> bucket = state.history.peekLast();
        if (bucket == null || bucket.gameTick != state.lastAdvancedTick) {
            bucket = state.spareHistory;
            state.spareHistory = null;
            if (bucket == null) bucket = new WindowBucket<>();
            bucket.gameTick = state.lastAdvancedTick;
            state.history.addLast(bucket);
        }
        var amounts = schedulingCredit
                ? bucket.schedulingCredits
                : bucket.ownedCopies;
        amounts.mergeLong(
                targetState,
                amount,
                DispatchFairnessScheduler::saturatingAdd);
    }

    private static <T> void recycleHistory(PatternState<T> state, WindowBucket<T> bucket) {
        // One spare is enough for the next writing tick. After a long idle gap,
        // release the other expired buckets instead of retaining a full window.
        if (state.spareHistory == null) {
            bucket.ownedCopies.clear();
            bucket.schedulingCredits.clear();
            state.spareHistory = bucket;
        }
    }

    private static <T> void queueCooldown(PatternState<T> state, TargetState<T> target) {
        var entry = state.freeCooldowns.pollFirst();
        if (entry == null) entry = new CooldownEntry<>();
        entry.retryAfter = target.cooldownUntil;
        entry.cooldownVersion = target.cooldownVersion;
        entry.targetState = target;
        state.cooldowns.add(entry);
    }

    private static <T> void addFrequency(PatternState<T> state, long count) {
        state.windowCountFrequencies.addTo(count, 1);
    }

    private static <T> void removeFrequency(PatternState<T> state, long count) {
        var occurrences = state.windowCountFrequencies.get(count);
        if (occurrences == 0) {
            return;
        }
        if (occurrences <= 1) {
            state.windowCountFrequencies.remove(count);
        } else {
            state.windowCountFrequencies.put(count, occurrences - 1);
        }
    }

    private void offer(PatternState<T> state, TargetState<T> targetState) {
        if (!targetState.active || targetState.leased) {
            return;
        }
        long version = ++targetState.queueVersion;
        queueReady(state, targetState, version);
        compactReadyIfNeeded(state);
    }

    private void compactReadyIfNeeded(PatternState<T> state) {
        int threshold = Math.max(
                MIN_READY_COMPACTION_SIZE,
                state.activeCount * READY_COMPACTION_MULTIPLIER);
        if (state.ready.size() <= threshold) {
            return;
        }
        for (var entry : state.ready) recycleReady(state, entry);
        state.ready.clear();
        for (var targetState : state.targets.values()) {
            if (!targetState.active || targetState.leased) {
                continue;
            }
            long version = ++targetState.queueVersion;
            queueReady(state, targetState, version);
        }
    }

    private void queueReady(PatternState<T> state, TargetState<T> target, long version) {
        var entry = state.freeReady.pollFirst();
        if (entry == null) entry = new ReadyEntry<>();
        // A queued entry remains an immutable snapshot until it leaves the heap.
        // Reusing only detached entries preserves stale-version and tie ordering.
        entry.dispatchCount = target.effectiveCount();
        entry.lastSuccessfulSequence = target.lastSuccessfulSequence;
        entry.tieSequence = ++sequence;
        entry.queueVersion = version;
        entry.targetState = target;
        state.ready.add(entry);
    }

    private static <T> void recycleReady(PatternState<T> state, ReadyEntry<T> entry) {
        entry.targetState = null;
        state.freeReady.addLast(entry);
    }

    @Nullable
    private TargetState<T> pollState(PatternState<T> state) {
        while (!state.ready.isEmpty()) {
            var entry = state.ready.poll();
            var targetState = entry.targetState;
            boolean stale = entry.queueVersion != targetState.queueVersion
                    || !targetState.active
                    || targetState.leased
                    || !state.targets.containsKey(targetState.target);
            recycleReady(state, entry);
            if (stale) {
                continue;
            }
            targetState.leased = true;
            targetState.queueVersion++;
            return targetState;
        }
        return null;
    }

    private static long ceilingAverage(long sum, int count) {
        if (sum <= 0L || count <= 0) {
            return 0L;
        }
        return 1L + (sum - 1L) / count;
    }

    private static long doubledAverageFloor(long sum, int count) {
        if (sum <= 0L || count <= 0) {
            return 0L;
        }
        long quotient = sum / count;
        long remainder = sum % count;
        long doubledQuotient = saturatingAdd(quotient, quotient);
        long doubledRemainder = (remainder * 2L) / count;
        return saturatingAdd(doubledQuotient, doubledRemainder);
    }

    private static long saturatingAdd(long left, long right) {
        if (right > 0L && left > Long.MAX_VALUE - right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    final class Pass implements AutoCloseable {
        private final PatternState<T> state;
        private final long gameTick;
        private final boolean balancedWindow;
        private final int servedBeforePass;
        private final ArrayList<TargetState<T>> leased;
        private boolean closed;

        private Pass(PatternState<T> state, long gameTick) {
            this.state = state;
            this.gameTick = gameTick;
            this.leased = state.leased;
            if (state.interruptedRampCeiling > 0L
                    && !state.windowCountFrequencies.isEmpty()
                    && state.windowCountFrequencies.firstLongKey() >= state.interruptedRampCeiling) {
                state.interruptedRampCeiling = 0L;
            }
            this.servedBeforePass = state.interruptedRampCeiling > 0L && state.activeCount == state.windowTargetCount
                    ? state.windowCountFrequencies.get(state.interruptedRampCeiling) : 0;
            this.balancedWindow = state.windowCountFrequencies.size() <= 1
                    && state.activeCount == state.windowTargetCount;
        }

        int activeTargetsAtStart() {
            return state.activeCount;
        }

        int activeTargetsNow() {
            return state.activeCount;
        }

        /** Maximum pattern copies this target may own during the current pass. */
        long allowance(T target) {
            var targetState = state.targets.get(target);
            if (targetState == null) {
                return 0L;
            }
            if (targetState.leased) {
                return targetState.leasedAllowance;
            }
            if (!targetState.active) {
                return 0L;
            }
            return allowanceFor(state, targetState);
        }

        long raiseAllowance(T target, long minimumAllowance) {
            // Explicit grouping and balanced batch ramps can reserve more than
            // the incremental window allowance while retaining target order.
            var targetState = requireLeased(target);
            targetState.leasedAllowance = Math.max(
                    targetState.leasedAllowance,
                    Math.max(0L, minimumAllowance));
            return targetState.leasedAllowance;
        }

        long rampShare(long remaining, int targetsLeft) {
            // A retried CPU remainder already excludes copies owned by the
            // first part of the ramp. Divide it among the unserved targets.
            return remaining / Math.max(1, targetsLeft - servedBeforePass);
        }

        long raiseRampAllowance(T target, long requestedAllowance) {
            if (balancedWindow || state.windowTargetCount <= 1) {
                return raiseAllowance(target, requestedAllowance);
            }
            if (state.interruptedRampCeiling > 0L) {
                long gap = state.interruptedRampCeiling - requireLeased(target).effectiveCount();
                if (gap > 0L) return raiseAllowance(target, Math.min(gap, requestedAllowance));
            }
            return allowance(target);
        }

        // Resume a time-sliced equal ramp up to the amount already served.
        // Without this, one cold visit can limit every other machine to two copies.
        void deferRamp() {
            if (balancedWindow && !state.windowCountFrequencies.isEmpty()) {
                state.interruptedRampCeiling = state.windowCountFrequencies.lastLongKey();
            }
        }

        private long allowanceFor(
                PatternState<T> patternState,
                TargetState<T> targetState) {
            long averageCeiling = doubledAverageFloor(
                    patternState.windowSum, patternState.windowTargetCount);
            long minimum = patternState.windowCountFrequencies.isEmpty()
                    ? 0L
                    : patternState.windowCountFrequencies.firstLongKey();
            long ratioCeiling = saturatingAdd(
                    Math.max(1L, minimum),
                    Math.max(1L, minimum));
            long ceiling = Math.max(
                    1L,
                    Math.min(averageCeiling, ratioCeiling));
            return Math.max(0L, ceiling - targetState.effectiveCount());
        }

        @Nullable
        T poll() {
            ensureOpen();
            var targetState = pollState(state);
            if (targetState == null) {
                return null;
            }
            targetState.leasedAllowance = allowanceFor(state, targetState);
            if (targetState.leasedAllowance <= 0L) {
                targetState.leased = false;
                targetState.leasedAllowance = 0L;
                offer(state, targetState);
                return null;
            }
            targetState.lastIdleGap = targetState.readySinceTick != Long.MIN_VALUE
                    && gameTick > targetState.readySinceTick
                    ? gameTick - targetState.readySinceTick
                    : 0L;
            targetState.readySinceTick = Long.MIN_VALUE;
            leased.add(targetState);
            return targetState.target;
        }

        long idleGap(T target) {
            var targetState = state.targets.get(target);
            return targetState == null ? 0L : targetState.lastIdleGap;
        }

        long sleepingUntil(T target) {
            ensureOpen();
            var targetState = state.targets.get(target);
            if (targetState == null || targetState.active || targetState.leased
                    || pausedTargets.contains(target)) {
                return Long.MIN_VALUE;
            }
            return targetState.cooldownUntil;
        }

        boolean isSentinelEligible(T target) {
            ensureOpen();
            var targetState = state.targets.get(target);
            return targetState != null
                    && !targetState.active
                    && !targetState.leased
                    && !pausedTargets.contains(target)
                    && targetState.cooldownUntil > gameTick + 1L;
        }

        boolean leaseSentinel(T target) {
            ensureOpen();
            var targetState = state.targets.get(target);
            if (targetState == null
                    || targetState.active
                    || targetState.leased
                    || pausedTargets.contains(target)
                    || targetState.cooldownUntil <= gameTick + 1L) {
                return false;
            }
            long allowance = allowanceFor(state, targetState);
            if (allowance <= 0L) {
                return false;
            }
            targetState.leased = true;
            targetState.sentinel = true;
            targetState.leasedAllowance = allowance;
            leased.add(targetState);
            return true;
        }

        void restoreSentinelCooldown(T target) {
            ensureOpen();
            var targetState = requireLeased(target);
            targetState.sentinel = false;
            targetState.leased = false;
            targetState.leasedAllowance = 0L;
        }

        boolean allSleepingMatchCooldown(long expectedCooldown) {
            ensureOpen();
            for (var targetState : state.targets.values()) {
                if (targetState.active || targetState.leased
                        || targetState.lastCoveredTick == gameTick
                        || pausedTargets.contains(targetState.target)) {
                    continue;
                }
                if (targetState.cooldownUntil != expectedCooldown) {
                    return false;
                }
            }
            return true;
        }

        int wakeAllSleeping() {
            return wakeAllSleeping(false, 0L, true);
        }

        int wakeAllSleepingForUpgrade(long sentinelCeiling) {
            return wakeAllSleeping(true, sentinelCeiling, true);
        }

        int wakeAllSleepingForCohortReady(long sentinelCeiling) {
            return wakeAllSleeping(true, sentinelCeiling, false);
        }

        private int wakeAllSleeping(
                boolean preserveBalance, long sentinelCeiling, boolean shortenSameTickSleep) {
            ensureOpen();
            // On a confirmed group upgrade while the whole cohort was asleep,
            // align all waking peers to the cohort maximum so a prior stage's
            // phase drift cannot collapse fairness allowance after wakeup.
            // For non-speedup cohort wakes (e.g. synchronized fill-fallback
            // models), keep the strict windowTargetCount <= 2 guard.
            boolean upgradeCohortWake = preserveBalance && shortenSameTickSleep
                    && state.activeCount == 0;
            boolean balancedCohortWake = upgradeCohortWake
                    || (preserveBalance && !shortenSameTickSleep && state.windowTargetCount <= 2);
            int woken = 0;
            ArrayList<CooldownEntry<T>> keepSleeping = null;
            ArrayList<TargetState<T>> toWake = null;
            long maxWakingEffective = 0L;
            while (!state.cooldowns.isEmpty()) {
                var due = state.cooldowns.poll();
                var targetState = due.targetState;
                boolean stale = due.cooldownVersion != targetState.cooldownVersion
                        || due.retryAfter != targetState.cooldownUntil
                        || !state.targets.containsKey(targetState.target)
                        || pausedTargets.contains(targetState.target)
                        || targetState.active
                        || targetState.leased;
                if (stale) {
                    due.targetState = null;
                    state.freeCooldowns.addLast(due);
                    continue;
                }
                if (targetState.lastCoveredTick == gameTick) {
                    // Already served in this pass: never visit it twice on the same
                    // tick. On a confirmed speedup, shorten any long sleep scheduled
                    // before the speedup so peers join the woken cohort next tick.
                    if (shortenSameTickSleep && targetState.cooldownUntil > gameTick + 1L) {
                        targetState.cooldownUntil = gameTick + 1L;
                        targetState.readySinceTick = targetState.cooldownUntil;
                        targetState.cooldownVersion++;
                        due.retryAfter = targetState.cooldownUntil;
                        due.cooldownVersion = targetState.cooldownVersion;
                    }
                    if (keepSleeping == null) {
                        keepSleeping = new ArrayList<>(4);
                    }
                    keepSleeping.add(due);
                    continue;
                }
                due.targetState = null;
                state.freeCooldowns.addLast(due);
                if (balancedCohortWake) {
                    if (toWake == null) {
                        toWake = new ArrayList<>();
                    }
                    toWake.add(targetState);
                    maxWakingEffective = Math.max(
                            maxWakingEffective, targetState.effectiveCount());
                } else {
                    activateAtCurrentAverage(state, targetState);
                    targetState.readySinceTick = Long.MIN_VALUE;
                    targetState.lastIdleGap = 0L;
                    woken++;
                }
            }
            if (toWake != null) {
                for (var targetState : toWake) {
                    if (upgradeCohortWake && targetState.effectiveCount() < maxWakingEffective) {
                        long credit = maxWakingEffective - targetState.effectiveCount();
                        if (targetState.refillCoverage) {
                            removeFrequency(state, targetState.effectiveCount());
                            state.windowSum = saturatingAdd(state.windowSum, credit);
                            targetState.schedulingCredit = saturatingAdd(
                                    targetState.schedulingCredit, credit);
                            addFrequency(state, targetState.effectiveCount());
                            addHistory(state, targetState, credit, true);
                        } else {
                            addSchedulingCredit(state, targetState, credit);
                        }
                    }
                    if (!targetState.refillCoverage) {
                        state.windowTargetCount++;
                        state.windowSum = saturatingAdd(
                                state.windowSum, targetState.effectiveCount());
                        addFrequency(state, targetState.effectiveCount());
                    }
                    targetState.cooldownUntil = Long.MIN_VALUE;
                    targetState.refillCoverage = false;
                    targetState.active = true;
                    targetState.leased = false;
                    state.activeCount++;
                    offer(state, targetState);
                    targetState.readySinceTick = Long.MIN_VALUE;
                    targetState.lastIdleGap = 0L;
                    woken++;
                }
            }
            if (keepSleeping != null) {
                for (var kept : keepSleeping) {
                    state.cooldowns.offer(kept);
                }
            }
            if (balancedCohortWake && sentinelCeiling > 0L) {
                long ceiling = upgradeCohortWake
                        ? saturatingAdd(maxWakingEffective, sentinelCeiling)
                        : sentinelCeiling;
                state.interruptedRampCeiling = Math.max(
                        state.interruptedRampCeiling, ceiling);
            }
            return woken;
        }

        void success(T target, long ownedCopies) {
            ensureOpen();
            if (ownedCopies <= 0L) {
                throw new IllegalArgumentException(
                        "A successful dispatch must own at least one copy");
            }
            var targetState = requireLeased(target);
            if (ownedCopies > targetState.leasedAllowance) {
                throw new IllegalArgumentException(
                        "Successful copies exceed this target's fairness allowance");
            }
            if (targetState.sentinel) {
                activateSentinelForSuccess(state, targetState);
            }
            addSuccessfulCopies(state, targetState, ownedCopies);
        }

        /**
         * Records physically owned copies and waits for the learned refill
         * interval. Keeping the observed phase is required for machines whose
         * processing completion is synchronized.
         */
        void successAndCover(
                T target,
                long ownedCopies,
                int coverageTicks) {
            success(target, ownedCopies);
            var targetState = requireLeased(target);
            int boundedCoverage = Math.max(1, coverageTicks);
            long delay = boundedCoverage;
            // Keep this target in the fairness window while skipping physical
            // probes until its learned refill time.
            state.activeCount--;
            targetState.active = false;
            targetState.leased = false;
            targetState.leasedAllowance = 0L;
            targetState.queueVersion++;
            targetState.refillCoverage = true;
            targetState.lastCoveredTick = gameTick;
            targetState.cooldownUntil = saturatingAdd(gameTick, delay);
            targetState.readySinceTick = targetState.cooldownUntil;
            targetState.lastIdleGap = 0L;
            targetState.cooldownVersion++;
            queueCooldown(state, targetState);
        }

        void successAndCooldownWithoutWindowBias(
                T target,
                long ownedCopies,
                long retryAfter) {
            ensureOpen();
            if (ownedCopies <= 0L) {
                throw new IllegalArgumentException(
                        "A successful dispatch must own at least one copy");
            }
            var targetState = requireLeased(target);
            if (ownedCopies > targetState.leasedAllowance) {
                throw new IllegalArgumentException(
                        "Successful copies exceed this target's fairness allowance");
            }
            // Account for the physically owned copies on this target, then return
            // it to deactivated cooldown so a single non-speedup sentinel does not
            // create a window-average / scheduling-credit bias for sleeping peers.
            if (targetState.participatesInWindow()) {
                deactivate(state, targetState);
            } else {
                targetState.leased = false;
                targetState.sentinel = false;
                targetState.leasedAllowance = 0L;
            }
            targetState.ownedCopies = saturatingAdd(targetState.ownedCopies, ownedCopies);
            addHistory(state, targetState, ownedCopies, false);
            targetState.lastSuccessfulSequence = ++sequence;
            // Allow sleeping peers to catch up to this sentinel's early refill on
            // their next wake instead of collapsing their allowance to 1 copy.
            state.interruptedRampCeiling = Math.max(
                    state.interruptedRampCeiling, targetState.effectiveCount());
            targetState.lastCoveredTick = gameTick;
            targetState.cooldownUntil = Math.max(gameTick + 1L, retryAfter);
            targetState.readySinceTick = targetState.cooldownUntil;
            targetState.lastIdleGap = 0L;
            targetState.cooldownVersion++;
            queueCooldown(state, targetState);
        }

        void cooldown(T target, long retryAfter) {
            ensureOpen();
            var targetState = requireLeased(target);
            deactivate(state, targetState);
            targetState.cooldownUntil = Math.max(gameTick + 1L, retryAfter);
            targetState.readySinceTick = targetState.cooldownUntil;
            targetState.cooldownVersion++;
            queueCooldown(state, targetState);
        }

        void remove(T target) {
            ensureOpen();
            var targetState = requireLeased(target);
            state.targets.remove(target);
            removeState(state, targetState);
        }

        @Override
        public void close() {
            if (closed) {
                return;
            }
            closed = true;
            for (var targetState : leased) {
                if (targetState.leased) {
                    boolean wasSentinel = targetState.sentinel;
                    targetState.sentinel = false;
                    targetState.leased = false;
                    targetState.leasedAllowance = 0L;
                    if (!wasSentinel) {
                        offer(state, targetState);
                    }
                }
            }
            leased.clear();
            state.passOpen = false;
        }

        private TargetState<T> requireLeased(T target) {
            var targetState = state.targets.get(target);
            if (targetState == null || !targetState.leased) {
                throw new IllegalStateException("Target is not leased by this fairness pass");
            }
            return targetState;
        }

        private void ensureOpen() {
            if (closed) {
                throw new IllegalStateException("Fairness pass is already closed");
            }
        }
    }

    private static final class PatternState<T> {
        private final Map<T, TargetState<T>> targets = new HashMap<>();
        private final PriorityQueue<ReadyEntry<T>> ready = new PriorityQueue<>();
        private final PriorityQueue<CooldownEntry<T>> cooldowns = new PriorityQueue<>();
        private final ArrayDeque<ReadyEntry<T>> freeReady = new ArrayDeque<>();
        private final ArrayDeque<CooldownEntry<T>> freeCooldowns = new ArrayDeque<>();
        private final ArrayList<TargetState<T>> leased = new ArrayList<>();
        private final Long2IntAVLTreeMap windowCountFrequencies = new Long2IntAVLTreeMap();
        private final ArrayDeque<WindowBucket<T>> history = new ArrayDeque<>();
        private WindowBucket<T> spareHistory;
        private long lastAdvancedTick = Long.MIN_VALUE;
        private long topologyVersion = Long.MIN_VALUE;
        private long interruptedRampCeiling;
        private long windowSum;
        private int activeCount;
        private int windowTargetCount;
        private boolean passOpen;
    }

    private static final class TargetState<T> {
        private final T target;
        private long ownedCopies;
        private long schedulingCredit;
        private long lastSuccessfulSequence;
        private long queueVersion;
        private long cooldownVersion;
        private long cooldownUntil = Long.MIN_VALUE;
        private long readySinceTick = Long.MIN_VALUE;
        private long lastIdleGap;
        private long lastCoveredTick = Long.MIN_VALUE;
        private long leasedAllowance;
        private boolean active;
        private boolean refillCoverage;
        private boolean leased;
        private boolean sentinel;
        private boolean removed;

        private TargetState(T target) {
            this.target = target;
        }

        private long effectiveCount() {
            return saturatingAdd(ownedCopies, schedulingCredit);
        }

        private boolean participatesInWindow() {
            return active || refillCoverage;
        }
    }

    private static final class ReadyEntry<T> implements Comparable<ReadyEntry<T>> {
        private long dispatchCount;
        private long lastSuccessfulSequence;
        private long tieSequence;
        private long queueVersion;
        private TargetState<T> targetState;

        @Override
        public int compareTo(ReadyEntry<T> other) {
            int cmp = Long.compare(dispatchCount, other.dispatchCount);
            if (cmp != 0) return cmp;
            cmp = Long.compare(lastSuccessfulSequence, other.lastSuccessfulSequence);
            if (cmp != 0) return cmp;
            return Long.compare(tieSequence, other.tieSequence);
        }
    }

    private static final class CooldownEntry<T> implements Comparable<CooldownEntry<T>> {
        private long retryAfter;
        private long cooldownVersion;
        private TargetState<T> targetState;

        @Override
        public int compareTo(CooldownEntry<T> other) {
            return Long.compare(retryAfter, other.retryAfter);
        }
    }

    private static final class WindowBucket<T> {
        private long gameTick;
        private final Reference2LongOpenHashMap<TargetState<T>> ownedCopies =
                new Reference2LongOpenHashMap<>();
        private final Reference2LongOpenHashMap<TargetState<T>> schedulingCredits =
                new Reference2LongOpenHashMap<>(0);
    }
}
