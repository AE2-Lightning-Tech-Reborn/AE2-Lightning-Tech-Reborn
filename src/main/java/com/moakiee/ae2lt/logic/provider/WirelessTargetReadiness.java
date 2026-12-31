package com.moakiee.ae2lt.logic.provider;

import java.util.*;
import java.util.function.Predicate;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import org.jetbrains.annotations.Nullable;

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;

/** Physical cooldowns and ordered ready targets, independent of per-pattern fairness. */
final class WirelessTargetReadiness {
    private static final int COOLDOWN_INIT = 5;
    private static final int COOLDOWN_MIN = 1;
    private static final int COOLDOWN_MAX = 40;
    private static final int COOLDOWN_NEAR_BAND = 4;
    private static final int COOLDOWN_STABLE_SUCCESSES = 2;
    private static final float[] PROBE_LEVELS =
            {5f, 3f, 2f, 1f, 0.5f, 0.3f, 0.1f};

    private static final int WHEEL_BITS = 6;
    private static final int WHEEL_SIZE = 1 << WHEEL_BITS;
    private static final int WHEEL_MASK = WHEEL_SIZE - 1;

    private final Predicate<WirelessConnection> blocked;
    private final Map<WirelessConnection, ConnectionState> states = new HashMap<>();
    private final List<WirelessConnection>[] wheel;
    private long lastWheelTick = -1L;
    final ObjectLinkedOpenHashSet<WirelessConnection> queue = new ObjectLinkedOpenHashSet<>();

    @SuppressWarnings("unchecked")
    WirelessTargetReadiness(Predicate<WirelessConnection> blocked) {
        this.blocked = blocked;
        wheel = new List[WHEEL_SIZE];
        for (int i = 0; i < wheel.length; i++) {
            wheel[i] = new ArrayList<>();
        }
    }

    ConnectionState state(WirelessConnection connection) {
        return states.computeIfAbsent(
                connection, ignored -> new ConnectionState());
    }

    @Nullable
    ConnectionState existingState(WirelessConnection connection) {
        return states.get(connection);
    }

    Set<WirelessConnection> targets() {
        return states.keySet();
    }

    boolean remove(WirelessConnection target) {
        queue.remove(target);
        return states.remove(target) != null;
    }

    void clear() {
        queue.clear();
        states.clear();
        for (var slot : wheel) slot.clear();
        lastWheelTick = -1L;
    }

    void rebuild(List<WirelessConnection> valid, long gameTick) {
        queue.clear();
        for (var slot : wheel) slot.clear();
        for (var state : states.values()) state.member = false;
        for (var connection : valid) {
            // A restored bucket may already own this target during the first prepare.
            var state = state(connection);
            state.member = true;
            state.probeArmed = false;
            state.ready = !blocked.test(connection) && state.cooldownUntil <= gameTick;
            if (state.ready) queue.add(connection);
            else if (state.cooldownUntil > gameTick)
                wheel[(int) (state.cooldownUntil & WHEEL_MASK)].add(connection);
        }
        lastWheelTick = gameTick;
    }

    void resume(WirelessConnection target, long gameTick) {
        var state = states.get(target);
        // An overflow bucket can outlive a removed endpoint. Never requeue an orphan.
        if (state == null || !state.member || blocked.test(target)) return;
        state.ready = state.cooldownUntil <= gameTick;
        state.probeArmed = false;
        if (state.ready) {
            queue.add(target);
        } else {
            var slot = wheel[(int) (state.cooldownUntil & WHEEL_MASK)];
            if (!slot.contains(target)) slot.add(target);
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

    void advance(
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
            if (slot.isEmpty()) continue;
            // Compact in order. Removing the head for every expired target shifts the
            // same array repeatedly when a large group becomes ready together.
            int kept = 0;
            for (int index = 0; index < slot.size(); index++) {
                var connection = slot.get(index);
                if (blocked.test(connection)) continue;
                var state = states.get(connection);
                if (state == null || !state.member) continue;
                boolean fire = state.cooldownUntil < 0 || gameTick >= state.cooldownUntil;
                boolean probe = false;
                if (!fire && fastMode && !state.probedThisCycle
                        && state.isInProbeWindow(tick)) {
                    fire = true;
                    probe = true;
                }
                if (!fire) {
                    // Leaving FAST mode can defer a probe to the normal deadline. After
                    // a clock rollback the same slot may also hold a later revolution.
                    var due = wheel[(int) (state.cooldownUntil & WHEEL_MASK)];
                    if (due == slot) slot.set(kept++, connection);
                    else due.add(connection);
                } else {
                    state.ready = true;
                    state.probeArmed = probe;
                    enqueue(connection, state);
                }
            }
            if (kept == 0) slot.clear();
            else while (slot.size() > kept) slot.removeLast();
        }
        lastWheelTick = gameTick;
    }

    private void enqueue(
            WirelessConnection connection,
            ConnectionState state) {
        if (!state.ready || blocked.test(connection)) {
            return;
        }
        queue.add(connection);
    }

    static final class ConnectionState {
        long cooldownUntil = -1L;
        int cooldown = COOLDOWN_INIT;
        int searchLow = COOLDOWN_MIN;
        int searchHigh = COOLDOWN_MAX;
        int stableSuccesses;
        int failureStreak;
        private int coldProbes;
        int probeLevelIndex;
        int probeSkipCounter;
        boolean probedThisCycle;
        boolean ready = true;
        boolean probeArmed;
        boolean member;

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
            coldProbes = 0;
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
            coldProbes = 0;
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
                int delay = cooldown >= COOLDOWN_MAX ? ColdProbeSchedule.normal(coldProbes++) : cooldown;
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
            int delay = cooldown >= COOLDOWN_MAX ? ColdProbeSchedule.normal(coldProbes++) : cooldown;
            cooldownUntil = gameTick + delay;
            probedThisCycle = false;
            probeSkipCounter++;
        }

        private boolean nearBand() {
            return searchHigh - searchLow <= COOLDOWN_NEAR_BAND;
        }

    }
}
