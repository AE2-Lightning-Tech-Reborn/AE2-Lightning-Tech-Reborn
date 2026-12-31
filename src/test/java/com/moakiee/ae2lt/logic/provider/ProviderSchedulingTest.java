package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;
import com.moakiee.ae2lt.logic.transfer.PeriodicWindow;

class ProviderSchedulingTest {
    @org.junit.jupiter.api.BeforeAll
    static void bootstrapMinecraft() {
        com.moakiee.ae2lt.testing.MinecraftTestBootstrap.bootstrap();
    }

    private static final boolean ACCEPTANCE = Boolean.getBoolean("ae2lt.provider.acceptance");

    @Test
    void overflowRestoredBeforeFirstPrepareResumesWithoutATopologyChange() {
        for (var mode : WirelessDispatchMode.values()) {
            var dispatch = new ProviderWirelessDispatch();
            var machines = targets(1);
            var target = machines.get(0);
            var pattern = new ProviderSchedulerRetentionTest.Pattern();
            var queue = dispatch.overflow();
            queue.restoreBucket(target, WirelessOverflowQueue.Bucket.fallback((short) 0, List.of()), 1);
            dispatch.prepare(machines, 1, false);
            assertFalse(dispatch.dispatchSingleCopy(mode, pattern, 1, false, 1,
                    ignored -> fail(), ignored -> true, ignored -> fail()));
            queue.remove(target);
            dispatch.resumeTarget(target, 2);
            dispatch.prepare(machines, 2, false);
            assertTrue(dispatch.dispatchSingleCopy(mode, pattern, 2, false, 1, connection -> {
                queue.restoreBucket(connection, WirelessOverflowQueue.Bucket.fallback((short) 0, List.of()), 2);
                return WirelessPushOutcome.SUCCESS;
            }, ignored -> true, ignored -> fail()));
            dispatch.prepare(machines, 3, false);
            assertFalse(dispatch.dispatchSingleCopy(mode, pattern, 3, false, 1,
                    ignored -> fail(), ignored -> true, ignored -> fail()));
            queue.remove(target);
            dispatch.resumeTarget(target, 4);
            dispatch.prepare(machines, 4, false);
            assertTrue(dispatch.dispatchSingleCopy(mode, pattern, 4, false, 1,
                    ignored -> WirelessPushOutcome.SUCCESS, ignored -> true, ignored -> fail()));
            dispatch.prepare(List.of(), 5, false);
            dispatch.resumeTarget(target, 5);
            assertFalse(dispatch.dispatchSingleCopy(mode, pattern, 5, false, 1,
                    ignored -> fail(), ignored -> true, ignored -> fail()));
        }
    }

    @Test
    void leavingFastModePreservesPhysicalCooldownDeadline() {
        var machines = targets(1);
        var target = machines.get(0);
        var readiness = new WirelessTargetReadiness(ignored -> false);
        readiness.rebuild(machines, 10);
        var state = readiness.existingState(target);
        readiness.queue.remove(target);
        state.cooldownUntil = 20;
        readiness.scheduleAfterFailure(target, state, true);
        readiness.advance(15, false);
        assertTrue(readiness.queue.isEmpty());
        readiness.advance(20, false);
        assertTrue(readiness.queue.contains(target));
    }

    @Test
    void rebuildAfterClockRollbackKeepsLaterWheelRevolutionsInOrder() {
        var machines = targets(5);
        var readiness = new WirelessTargetReadiness(ignored -> false);
        readiness.rebuild(machines, 100);
        // A topology rebuild sees the earlier clock. A deadline left over from the
        // old clock and two new deadlines can now share a slot across revolutions.
        for (int i = 0; i < 3; i++) readiness.existingState(machines.get(i)).cooldownUntil = 133;
        readiness.rebuild(machines, 65);
        for (int i = 3; i < 5; i++) {
            var target = machines.get(i);
            readiness.queue.remove(target);
            var state = readiness.existingState(target);
            state.cooldownUntil = 69;
            readiness.scheduleAfterFailure(target, state, false);
        }
        readiness.advance(69, false);
        assertEquals(machines.subList(3, 5), new ArrayList<>(readiness.queue));
        readiness.advance(132, false);
        assertEquals(2, readiness.queue.size());
        readiness.advance(133, false);
        assertEquals(List.of(machines.get(3), machines.get(4), machines.get(0), machines.get(1), machines.get(2)),
                new ArrayList<>(readiness.queue));
    }

    @Test
    void simultaneousCooldownsSkipBlockedAndRemovedTargetsWithoutReordering() {
        var machines = targets(2048);
        var blocked = new java.util.HashSet<WirelessConnection>();
        var readiness = new WirelessTargetReadiness(blocked::contains);
        readiness.rebuild(machines, 10);
        readiness.queue.clear();
        var expected = new ArrayList<WirelessConnection>();
        for (int i = 0; i < machines.size(); i++) {
            var target = machines.get(i);
            var state = readiness.existingState(target);
            state.cooldownUntil = 19;
            readiness.scheduleAfterFailure(target, state, true);
            if (i % 3 == 0) readiness.remove(target);
            else if (i % 3 == 1) blocked.add(target);
            else expected.add(target);
        }
        readiness.advance(14, false);
        assertTrue(readiness.queue.isEmpty());
        readiness.advance(19, false);
        assertEquals(expected, new ArrayList<>(readiness.queue));
    }

    @Test
    void longRejectionsProbeEveryPhaseWithoutBusyPolling() {
        for (var mode : WirelessDispatchMode.values())
            for (boolean fast : List.of(false, true))
                for (boolean batch : List.of(false, true)) verifyProbes(mode, fast, batch);
    }

    private static void verifyProbes(WirelessDispatchMode mode, boolean fast, boolean batch) {
        var machines = targets(1);
        var dispatch = new ProviderWirelessDispatch();
        var pattern = new ProviderSchedulerRetentionTest.Pattern();
        var attempts = new ArrayList<Integer>();
        // Until the first hit the target always rejects. One trace therefore checks all 5050
        // periodic windows without replaying identical rejected calls thousands of times.
        for (int tick = 0; tick <= 20_000; tick++) {
            int now = tick;
            dispatch.prepare(machines, tick, fast);
            if (batch) {
                dispatch.dispatchBatch(mode, pattern, 64, now, fast, (target, n, exploratory, preserve) -> {
                    if (now >= 500) attempts.add(now);
                    return new ProviderWirelessDispatch.BatchAttemptResult(0, Math.toIntExact(n),
                            false, false, ProviderTarget.BaselineStatus.NONE, WirelessPushOutcome.SOFT_FAIL);
                }, target -> true, target -> fail());
            } else {
                dispatch.dispatchSingleCopy(mode, pattern, now, fast, 1, target -> {
                    if (now >= 500) attempts.add(now);
                    return WirelessPushOutcome.SOFT_FAIL;
                }, target -> true, target -> fail());
            }
        }
        var scenario = mode + " fast=" + fast + " batch=" + batch;
        assertTrue(attempts.size() <= (fast ? 2400 : 540), scenario + " calls=" + attempts.size());
        for (int period = 1; period <= 100; period++) {
            var hit = new java.util.BitSet(period);
            for (int attempt : attempts) hit.set(attempt % period);
            assertEquals(period, hit.cardinality(), scenario + " period=" + period);
        }
    }

    @Test
    void longBatchRejectionsCannotPinAnUnboundedOrPreviouslySuccessfulTargetToOnePhase() {
        for (boolean unbounded : List.of(false, true)) {
            var machines = targets(1);
            var dispatch = new ProviderWirelessDispatch();
            var pattern = new ProviderSchedulerRetentionTest.Pattern();
            var attempts = new ArrayList<Integer>();
            for (int tick = 0; tick <= 20_000; tick++) {
                int now = tick;
                dispatch.prepare(machines, now, false);
                dispatch.dispatchBatch(WirelessDispatchMode.EVEN_DISTRIBUTION, pattern, 64, now, false,
                        1, (target, n, exploratory, preserve) -> {
                            attempts.add(now);
                            boolean accept = !unbounded && now == 0;
                            return new ProviderWirelessDispatch.BatchAttemptResult(accept ? n : 0, Math.toIntExact(n),
                                    accept, false, ProviderTarget.BaselineStatus.NONE,
                                    accept ? WirelessPushOutcome.SUCCESS : WirelessPushOutcome.SOFT_FAIL);
                        }, target -> true, target -> fail(), target -> unbounded);
            }
            if (!unbounded) {
                assertEquals(List.of(0, 1, 2, 4, 8, 16, 32, 64, 100, 200, 300), attempts.subList(0, 11));
            }
            assertTrue(attempts.size() <= (unbounded ? 560 : 220), "calls=" + attempts.size());
            for (int period = 1; period <= 100; period++) {
                var hits = new java.util.BitSet(period);
                for (int tick : attempts) if (tick >= 500) hits.set(tick % period);
                assertEquals(period, hits.cardinality(), "unbounded=" + unbounded + " period=" + period);
            }
        }
    }

    @ParameterizedTest
    @CsvSource({"SINGLE_TARGET,false,false", "SINGLE_TARGET,false,true",
            "SINGLE_TARGET,true,false", "SINGLE_TARGET,true,true",
            "EVEN_DISTRIBUTION,false,false", "EVEN_DISTRIBUTION,false,true",
            "EVEN_DISTRIBUTION,true,false", "EVEN_DISTRIBUTION,true,true"})
    void wirelessFindsPeriodicWindow(WirelessDispatchMode mode, boolean fast, boolean batch) {
        boolean strict = Boolean.getBoolean("ae2lt.provider.windowAcceptance");
        PeriodicWindow.verify(mode + " fast=" + fast + " batch=" + batch, 40, strict, phase -> {
            var dispatch = new ProviderWirelessDispatch();
            var pattern = new ProviderSchedulerRetentionTest.Pattern();
            var machines = targets(1);
            for (int tick = 0; tick < PeriodicWindow.END; tick++) {
                dispatch.prepare(machines, tick, fast);
                boolean open = PeriodicWindow.open(tick, phase);
                var outcome = open ? WirelessPushOutcome.SUCCESS : WirelessPushOutcome.SOFT_FAIL;
                if (batch) {
                    long remaining = dispatch.dispatchBatch(mode, pattern, 64, tick, fast,
                            (target, allowance, exploratory, preserve) -> new ProviderWirelessDispatch.BatchAttemptResult(
                                    open ? allowance : 0, Math.toIntExact(allowance), open, false,
                                    ProviderTarget.BaselineStatus.NONE, outcome),
                            ignored -> true, ignored -> fail());
                    assertTrue(remaining >= 0 && remaining <= 64);
                    if (remaining < 64) return tick;
                } else if (dispatch.dispatchSingleCopy(mode, pattern, tick, fast, 1,
                        ignored -> outcome, ignored -> true, ignored -> fail())) {
                    return tick;
                }
            }
            return -1;
        });
    }

    @Test
    void interleavedSingleCopiesBalanceIndependentlyForEachPattern() {
        var dispatch = new ProviderWirelessDispatch();
        var machines = targets(2);
        var patterns = List.of(new ProviderSchedulerRetentionTest.Pattern(),
                new ProviderSchedulerRetentionTest.Pattern());
        int[][] received = new int[2][2];
        for (int tick = 0; tick < 100; tick++) {
            dispatch.prepare(machines, tick, false);
            for (int i = 0; i < patterns.size(); i++) {
                var counts = received[i];
                assertTrue(dispatch.dispatchSingleCopy(WirelessDispatchMode.EVEN_DISTRIBUTION,
                        patterns.get(i), tick, false, 2, target -> {
                            counts[target.pos().getX()]++;
                            return WirelessPushOutcome.SUCCESS;
                        }, ignored -> true, ignored -> fail("live target removed")));
            }
        }
        for (var counts : received) assertArrayEquals(new int[]{50, 50}, counts);
    }

    @Test
    void maintenanceIsStaggeredAlongEachAxisAndKeepsItsPeriod() {
        for (var axis : Direction.Axis.values()) {
            var slots = new java.util.HashSet<Long>();
            for (int i = -23; i < -3; i++) {
                var pos = BlockPos.ZERO.relative(axis, i);
                long due = ProviderCacheRefresh.next(pos, 37);
                assertTrue(due > 37 && due <= 57);
                assertTrue(slots.add(due));
                assertEquals(due, ProviderCacheRefresh.next(pos, due - 1));
                assertEquals(due + 20, ProviderCacheRefresh.next(pos, due));
            }
        }
    }

    @Test
    void coldStartResumesEqualBatchesWithoutRestartingTheRamp() {
        var nanos = new java.util.concurrent.atomic.AtomicLong();
        var shared = new ProviderDispatchBudget.ServerWindow(nanos::get);
        var dispatch = new ProviderWirelessDispatch();
        var pattern = new ProviderSchedulerRetentionTest.Pattern();
        var machines = targets(16);
        var served = new java.util.HashSet<WirelessConnection>();
        long left = machines.size() * 64L;
        for (int tick = 0; tick < 3; tick++) {
            shared.advance(tick, 0, 50_000_000);
            dispatch.prepare(machines, tick, true);
            for (int call = 0; call < 2 && left > 0; call++) {
                dispatch.budget().begin(shared, tick);
                left = dispatch.dispatchBatch(WirelessDispatchMode.EVEN_DISTRIBUTION,
                        pattern, left, tick, true, (target, allowance, exploratory, preserve) -> {
                            assertTrue(served.add(target));
                            assertEquals(64, allowance);
                            if (served.size() < 3) nanos.addAndGet(26_000_000);
                            return new ProviderWirelessDispatch.BatchAttemptResult(64, 64, true, false,
                                    ProviderTarget.BaselineStatus.NONE, WirelessPushOutcome.SUCCESS);
                        }, ignored -> true, ignored -> fail());
                dispatch.budget().finish();
                if (tick < 2) assertEquals((15 - tick) * 64L, left);
            }
        }
        assertEquals(0, left);
        assertEquals(machines.size(), served.size());
    }

    @Test
    void overloadedServerSharesTimeAcrossProvidersAndRepeatedCpuRequests() {
        var shared = new ProviderDispatchBudget.ServerWindow(() -> 0);
        var first = new ProviderDispatchBudget();
        var second = new ProviderDispatchBudget();
        shared.advance(0, 30_000_000, 50_000_000);
        first.begin(shared, 0);
        second.begin(shared, 0);
        assertFalse(first.limited());
        shared.advance(1, 52_000_000, 50_000_000);
        first.begin(shared, 1);
        assertTrue(first.limited());
        assertTrue(first.allowVisit());
        first.charge(1_100_000);
        first.begin(shared, 1);
        assertFalse(first.allowVisit());
        second.begin(shared, 1);
        assertTrue(second.allowVisit());
        second.charge(1_000_000);
        assertFalse(second.allowVisit());
        shared.advance(2, 43_000_000, 50_000_000);
        first.begin(shared, 2);
        assertTrue(first.limited());
        shared.advance(3, 38_000_000, 50_000_000);
        first.begin(shared, 3);
        assertFalse(first.limited());
        for (int i = 0; i < 1024; i++) assertTrue(first.allowVisit());
        shared.advance(4, 24_000_000, 25_000_000);
        first.begin(shared, 4);
        assertTrue(first.limited(), "use configured tick rate");
    }

    @Test
    void fourProvidersReduceVisitsTogetherAndRecoverAfterLoadDrops() {
        var nanos = new java.util.concurrent.atomic.AtomicLong();
        var shared = new ProviderDispatchBudget.ServerWindow(nanos::get);
        var providers = new ProviderDispatchBudget[4];
        java.util.Arrays.setAll(providers, ignored -> new ProviderDispatchBudget());
        int[] mspt = {20, 46, 52, 41, 39, 30};
        // At 39 ms the 11 ms of headroom pays for 55 visits at 50 us on each grid.
        int[] expectedVisits = {64, 21, 10, 21, 55, 64};
        for (int tick = 0; tick < mspt.length; tick++) {
            shared.advance(tick, mspt[tick] * 1_000_000L, 50_000_000L);
            for (var provider : providers) {
                provider.begin(shared, tick);
                int visits = 0;
                while (visits < 64 && provider.allowVisit()) {
                    nanos.addAndGet(50_000L);
                    visits++;
                }
                provider.finish();
                assertEquals(expectedVisits[tick], visits);
            }
        }
    }

    @Test
    void budgetStopsBetweenMachinesAndResumesWithTheLeastServed() {
        var shared = new ProviderDispatchBudget.ServerWindow(() -> 0);
        var dispatch = new ProviderWirelessDispatch();
        var pattern = new ProviderSchedulerRetentionTest.Pattern();
        var targets = targets(32);
        var served = new java.util.HashSet<WirelessConnection>();
        for (int tick = 0; tick < targets.size(); tick++) {
            shared.advance(tick, 60_000_000, 50_000_000);
            dispatch.prepare(targets, tick, true);
            for (int call = 0; call < 3; call++) {
                dispatch.budget().begin(shared, tick);
                long left = dispatch.dispatchBatch(WirelessDispatchMode.EVEN_DISTRIBUTION,
                        pattern, 32, tick, true, (target, allowance, exploratory, preserve) -> {
                            assertTrue(served.add(target));
                            dispatch.budget().charge(3_000_000);
                            return new ProviderWirelessDispatch.BatchAttemptResult(1, 1, true, false,
                                    ProviderTarget.BaselineStatus.NONE, WirelessPushOutcome.SUCCESS);
                        }, ignored -> true, ignored -> fail());
                assertEquals(call == 0 ? 31 : 32, left);
            }
        }
        assertEquals(32, served.size());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void liveMachineRejoinsSingleTargetAfterTemporaryCapabilityLoss(boolean batch) {
        var dispatch = new ProviderWirelessDispatch();
        var pattern = new ProviderSchedulerRetentionTest.Pattern();
        var targets = targets(1);
        boolean recovered = false;
        for (int tick = 0; tick < 20 && !recovered; tick++) {
            dispatch.prepare(targets, tick, true);
            var outcome = tick == 0 ? WirelessPushOutcome.HARD_FAIL : WirelessPushOutcome.SUCCESS;
            if (batch) {
                recovered = dispatch.dispatchBatch(WirelessDispatchMode.SINGLE_TARGET,
                        pattern, 1, tick, true, (target, allowance, exploratory, preserve) ->
                                new ProviderWirelessDispatch.BatchAttemptResult(
                                        outcome == WirelessPushOutcome.SUCCESS ? 1 : 0, 1, true, false,
                                        ProviderTarget.BaselineStatus.NONE, outcome),
                        ignored -> true, ignored -> fail()) == 0;
            } else {
                recovered = dispatch.dispatchSingleCopy(WirelessDispatchMode.SINGLE_TARGET,
                        pattern, tick, true, 2, ignored -> outcome, ignored -> true, ignored -> fail());
            }
        }
        assertTrue(recovered);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void sameMachinesStaggeredStartsJamAndGroupUpgrade(boolean fast) {
        var dispatch = new ProviderWirelessDispatch();
        var pattern = new ProviderSchedulerRetentionTest.Pattern();
        var targets = targets(64);
        int[] stock = new int[64];
        long[] processed = new long[64];
        long[] planned = new long[64];
        long[] delivered = new long[64];
        int[] visits = new int[64];
        int[] production = new int[1600];
        for (int tick = 0; tick < 1600; tick++) {
            int period = tick < 800 ? 5 : 1;
            for (int i = 0; i < stock.length; i++) {
                if ((tick + i) % period != 0 || (tick >= 350 && tick < 420 && i < 3)) continue;
                int used = Math.min(64, stock[i]);
                stock[i] -= used;
                processed[i] += used;
                planned[i] += 64;
                production[tick] += used;
            }
            int now = tick;
            dispatch.prepare(targets, tick, fast);
            dispatch.dispatchBatch(WirelessDispatchMode.EVEN_DISTRIBUTION, pattern, 1_000_000,
                    tick, fast, (target, allowance, probe, preserve) -> {
                        int i = target.pos().getX();
                        visits[i]++;
                        var step = target.pushPatternStep(pattern, allowance, now, true, preserve,
                                () -> false, n -> {
                                    if (stock[i] + n > 256) return ProviderTarget.BatchChunk.REJECTED;
                                    stock[i] += n;
                                    delivered[i] += n;
                                    return new ProviderTarget.BatchChunk(n, true, false);
                                });
                        return new ProviderWirelessDispatch.BatchAttemptResult(step.ownedCopies(),
                                step.attemptedCopies(), step.acceptedFullChunk(), step.requestLimited(),
                                step.baselineStatus(), step.ownedCopies() > 0
                                        ? WirelessPushOutcome.SUCCESS : WirelessPushOutcome.SOFT_FAIL);
                    }, ignored -> true, ignored -> fail());
        }
        assertProductionWindows(production, 50, 350, 64, 5, fast ? 99 : 98);
        assertProductionWindows(production, 350, 420, 61, 5, fast ? 99 : 98);
        if (ACCEPTANCE) {
            assertProductionWindows(production, 800 + (fast ? 5 : 10), 1600, 64, 1, fast ? 99 : 95);
        } else {
            assertProductionWindows(production, 900, 1600, 64, 1, fast ? 99 : 95);
        }
        for (int i = 0; i < stock.length; i++) {
            assertEquals(delivered[i], processed[i] + stock[i]);
            assertTrue(processed[i] >= planned[i] * 0.95, "target=" + i + " processed="
                    + processed[i] + "/" + planned[i] + " visits=" + visits[i]);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void multiplePatternsAndShortOrdersKeepLowFirstWaitAndFairness(boolean fast) {
        var dispatch = new ProviderWirelessDispatch();
        var targets = targets(32);
        var patterns = new ProviderSchedulerRetentionTest.Pattern[8];
        java.util.Arrays.setAll(patterns, ignored -> new ProviderSchedulerRetentionTest.Pattern());
        int[] stock = new int[32];
        long[] processed = new long[32];
        long[] delivered = new long[32];
        long[] patternDelivered = new long[patterns.length];
        long[] patternOrdered = new long[patterns.length];
        int[] sizes = {1, 4, 8, 16, 32, 64};

        record Order(int patternIndex, int arrivalTick, long total, long[] remaining, int[] firstAcceptedTick) {}
        var pending = new ArrayList<Order>();
        var completedOrders = new ArrayList<Order>();
        int nextOrder = 0;

        for (int tick = 0; tick < 700; tick++) {
            for (int i = 0; i < stock.length; i++) {
                int used = Math.min(16, stock[i]);
                stock[i] -= used;
                processed[i] += used;
            }
            if (tick < 480 && tick % 2 == 0) {
                // Four CPUs submit distinct short orders in the same tick.
                for (int cpu = 0; cpu < 4; cpu++) {
                    int patternIndex = (nextOrder * 3) % patterns.length;
                    long amount = sizes[(nextOrder + cpu) % sizes.length];
                    patternOrdered[patternIndex] += amount;
                    pending.add(new Order(patternIndex, tick, amount, new long[] {amount}, new int[] {-1}));
                    nextOrder++;
                }
            }
            if (pending.isEmpty()) continue;

            int now = tick;
            dispatch.prepare(targets, tick, fast);
            var iterator = pending.iterator();
            while (iterator.hasNext()) {
                var order = iterator.next();
                long before = order.remaining[0];
                long left = dispatch.dispatchBatch(WirelessDispatchMode.EVEN_DISTRIBUTION,
                        patterns[order.patternIndex], before, tick, fast,
                        (target, allowance, probe, preserve) -> {
                            int i = target.pos().getX();
                            var step = target.pushPatternStep(patterns[order.patternIndex], allowance, now,
                                    true, preserve, () -> false, n -> {
                                        if (stock[i] + n > 128) return ProviderTarget.BatchChunk.REJECTED;
                                        stock[i] += n;
                                        delivered[i] += n;
                                        patternDelivered[order.patternIndex] += n;
                                        return new ProviderTarget.BatchChunk(n, true, false);
                                    });
                            return new ProviderWirelessDispatch.BatchAttemptResult(step.ownedCopies(),
                                    step.attemptedCopies(), step.acceptedFullChunk(), step.requestLimited(),
                                    step.baselineStatus(), step.ownedCopies() > 0
                                            ? WirelessPushOutcome.SUCCESS : WirelessPushOutcome.SOFT_FAIL);
                        }, ignored -> true, ignored -> fail());
                if (left < before && order.firstAcceptedTick[0] < 0) {
                    order.firstAcceptedTick[0] = tick;
                }
                order.remaining[0] = left;
                if (left == 0) {
                    completedOrders.add(order);
                    iterator.remove();
                }
            }
        }

        assertTrue(pending.isEmpty(), "uncompleted short orders=" + pending.size());
        assertEquals(nextOrder, completedOrders.size());
        int[] firstWaits = completedOrders.stream()
                .mapToInt(order -> order.firstAcceptedTick[0] - order.arrivalTick)
                .sorted()
                .toArray();
        int p99Wait = firstWaits[firstWaits.length * 99 / 100 - 1];
        if (ACCEPTANCE) {
            assertTrue(p99Wait <= (fast ? 1 : 2), "short-order firstWait p99=" + p99Wait);
        }
        for (int p = 0; p < patterns.length; p++) {
            assertEquals(patternOrdered[p], patternDelivered[p], "pattern=" + p);
        }
        long minDelivered = Long.MAX_VALUE;
        long maxDelivered = 0;
        for (int i = 0; i < stock.length; i++) {
            assertEquals(delivered[i], processed[i] + stock[i]);
            minDelivered = Math.min(minDelivered, delivered[i]);
            maxDelivered = Math.max(maxDelivered, delivered[i]);
        }
        assertTrue(minDelivered > 0 && maxDelivered <= minDelivered * 2,
                "unfair target distribution min=" + minDelivered + " max=" + maxDelivered);
    }

    @Test
    void overdueCacheRefreshReStaggersAfterIdleInsteadOfThunderingHerd() {
        int refreshNowCount = 0;
        var deferredSlots = new java.util.HashSet<Long>();
        for (int i = 0; i < ProviderCacheRefresh.PERIOD; i++) {
            var pos = new BlockPos(i, 64, 0);
            long scheduled = ProviderCacheRefresh.next(pos, 100);
            // Normal steady tick right at scheduled time refreshes immediately.
            assertEquals(0L, ProviderCacheRefresh.reuseUntilOrRefreshNow(pos, scheduled, scheduled));
            // Clock moving backwards forces immediate refresh.
            assertEquals(0L, ProviderCacheRefresh.reuseUntilOrRefreshNow(pos, 50, scheduled));
            // Idle for 60 ticks (> PERIOD): only the 1 matching phase refreshes on tick 200.
            long afterIdle = ProviderCacheRefresh.reuseUntilOrRefreshNow(pos, 200, scheduled);
            if (afterIdle == 0L) {
                refreshNowCount++;
            } else {
                assertTrue(afterIdle > 200 && afterIdle < 200 + ProviderCacheRefresh.PERIOD);
                assertTrue(deferredSlots.add(afterIdle));
            }
        }
        assertEquals(1, refreshNowCount);
        assertEquals(ProviderCacheRefresh.PERIOD - 1, deferredSlots.size());
    }

    @Test
    void idleToActiveBurstCapBoundsFirstTickThenRestoresSteadyBudget() {
        var nanos = new java.util.concurrent.atomic.AtomicLong();
        var shared = new ProviderDispatchBudget.ServerWindow(nanos::get);
        var first = new ProviderDispatchBudget();
        var second = new ProviderDispatchBudget();
        // Idle server (average 1 ms, target 50 ms): first tick burst cap is 10 ms.
        shared.advance(0, 1_000_000L, 50_000_000L);
        first.begin(shared, 0);
        assertFalse(first.exhaustedBurst());
        assertTrue(first.allowVisit());
        nanos.addAndGet(11_000_000L);
        assertFalse(first.allowVisit());
        first.finish();
        // Second provider on the same burst-capped tick defers immediately.
        second.begin(shared, 0);
        assertTrue(second.exhaustedBurst());
        assertFalse(second.allowVisit());
        second.finish();
        // Next tick has active providers from tick 0: full 25 ms steady budget applies.
        shared.advance(1, 1_000_000L, 50_000_000L);
        first.begin(shared, 1);
        assertFalse(first.exhaustedBurst());
        assertTrue(first.allowVisit());
        nanos.addAndGet(15_000_000L);
        assertTrue(first.allowVisit());
        first.finish();
        // After an idle gap (no provider calls for 60 ticks), burst cap re-arms.
        shared.advance(61, 1_000_000L, 50_000_000L);
        first.begin(shared, 61);
        assertTrue(first.allowVisit());
        nanos.addAndGet(11_000_000L);
        assertFalse(first.allowVisit());
        first.finish();
        second.begin(shared, 61);
        assertTrue(second.exhaustedBurst());
        second.finish();
    }

    @Test
    void multiBucketWindowExpiryAfterIdleMatchesExactCounts() {
        var scheduler = new DispatchFairnessScheduler<String, String>();
        var machines = List.of("a", "b", "c", "d");
        for (int tick = 0; tick < 80; tick++) {
            try (var pass = scheduler.beginPass("p", machines, 1L, tick)) {
                for (int i = 0; i < machines.size(); i++) {
                    var target = pass.poll();
                    assertNotNull(target);
                    pass.raiseRampAllowance(target, 64L);
                    pass.success(target, 64L);
                }
            }
        }
        // Jump ahead by 60 ticks (partial multi-bucket expiry: ticks 0..39 expire, 40..79 remain).
        for (var m : machines) {
            assertEquals(40L * 64L, scheduler.dispatchCount("p", m, 139));
        }
        // Jump past full 100-tick window (all buckets expire cleanly to 0).
        for (var m : machines) {
            assertEquals(0L, scheduler.dispatchCount("p", m, 240));
        }
    }

    private static void assertProductionWindows(int[] production, int first, int end,
            int available, int period, int threshold) {
        int width = Math.min(end - first, 100);
        int planned = available * 64 * (width / period);
        for (int start = first; start + width <= end; start++) {
            int actual = java.util.Arrays.stream(production, start, start + width).sum();
            assertTrue(actual * 100 >= planned * threshold, "tick " + start + ": " + actual + "/" + planned);
        }
    }

    private static List<WirelessConnection> targets(int count) {
        var targets = new ArrayList<WirelessConnection>();
        for (int i = 0; i < count; i++) {
            targets.add(new WirelessConnection(Level.OVERWORLD, new BlockPos(i, 64, 0), Direction.NORTH));
        }
        return targets;
    }
}
