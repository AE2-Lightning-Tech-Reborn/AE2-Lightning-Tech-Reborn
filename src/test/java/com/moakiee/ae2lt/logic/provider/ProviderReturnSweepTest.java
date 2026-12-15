package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

class ProviderReturnSweepTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @Test
    void repeatedSnapshotQueriesDoNotTraverseTargetsOrRestartTheRound() {
        var entries = List.of(target(0), target(1));
        var reads = new java.util.concurrent.atomic.AtomicInteger();
        var snapshot = new java.util.AbstractList<ProviderTarget>() {
            @Override public ProviderTarget get(int index) { reads.incrementAndGet(); return entries.get(index); }
            @Override public int size() { return entries.size(); }
        };
        var sweep = new ProviderReturnSweep();
        sweep.synchronize(snapshot, 0);
        reads.set(0);
        for (int i = 0; i < 1000; i++) {
            sweep.synchronize(snapshot, i);
            assertEquals(9L, sweep.nextDueTick());
        }
        assertEquals(0, reads.get());
        assertSame(entries.getFirst(), sweep.pollDue(9));
        sweep.recordScan(entries.getFirst(), 9, OutputReturnResult.EMPTY, false);
        sweep.synchronize(List.copyOf(entries), 10);
        assertEquals(19L, sweep.nextDueTick(), "equivalent snapshots preserve progress");
        sweep.clear();
        sweep.synchronize(snapshot, 100);
        assertEquals(109L, sweep.nextDueTick(), "clear must release the snapshot too");
    }

    @Test
    void emptyRoundsBackOffProviderTo128Ticks() {
        var sweep = new ProviderReturnSweep();
        var target = target(0);
        sweep.synchronize(List.of(target), 0L);

        long tick = sweep.nextDueTick();
        int[] expected = {40, 80, 128, 128};
        for (int interval : expected) {
            assertSame(target, sweep.pollDue(tick));
            sweep.recordScan(target, tick, OutputReturnResult.EMPTY, false);
            long nextTick = sweep.nextDueTick();
            assertEquals(interval, nextTick - tick);
            tick = nextTick;
        }
    }

    @Test
    void dispatchWakesOnlyTheMachineWithPendingOutput() {
        for (boolean fast : new boolean[]{false, true}) {
            var hot = target(0);
            var cold = target(1);
            var sweep = new ProviderReturnSweep();
            sweep.synchronize(List.of(hot, cold), 0);
            sweep.recordScan(sweep.pollDue(9), 9, OutputReturnResult.EMPTY, fast);
            sweep.recordScan(sweep.pollDue(19), 19, OutputReturnResult.EMPTY, fast);
            sweep.recordDispatch(hot, 25, fast);
            int next = fast ? 27 : 29;
            assertEquals(next, sweep.nextDueTick());
            assertSame(hot, sweep.pollDue(next));
            sweep.recordScan(hot, next, OutputReturnResult.EXTRACTED, fast);
            assertEquals(next + (fast ? 2 : 4), sweep.nextDueTick());
            sweep.synchronize(List.of(cold), next + 1);
            assertEquals(59, sweep.nextDueTick(), "the cold target keeps its original deadline");
            assertSame(cold, sweep.pollDue(59));
        }
    }

    @Test
    void blockedOutputRetriesWithinTwentyTicksAndRecovers() {
        var sweep = new ProviderReturnSweep();
        var target = target(0);
        sweep.synchronize(List.of(target), 0);
        sweep.recordDispatch(target, 0, true);
        long tick = 2;
        for (int i = 0; i < 8; i++) {
            assertSame(target, sweep.pollDue(tick));
            sweep.recordScan(target, tick, OutputReturnResult.BLOCKED, true);
            long next = sweep.nextDueTick();
            assertTrue(next > tick && next <= tick + 20);
            tick = next;
        }
        assertSame(target, sweep.pollDue(tick));
        sweep.recordScan(target, tick, OutputReturnResult.EXTRACTED, true);
        assertEquals(tick + 2, sweep.nextDueTick());
    }

    @Test
    void oneBusyMachineCannotKeepAnotherThousandMachinesHot() {
        var targets = new ArrayList<ProviderTarget>();
        for (int i = 0; i < 1024; i++) targets.add(target(i));
        var sweep = new ProviderReturnSweep();
        sweep.synchronize(targets, 0);
        long[] last = new long[targets.size()];
        int checks = 0;
        for (int tick = 0; tick < 1536; tick++) {
            var hot = targets.getFirst();
            sweep.recordScan(hot, tick, OutputReturnResult.EMPTY, true);
            sweep.recordDispatch(hot, tick, true);
            for (int i = 0; i < 64; i++) {
                var due = sweep.pollDue(tick);
                if (due == null) break;
                int index = due.pos().getX();
                assertTrue(index > 0 && tick - last[index] <= 128);
                last[index] = tick;
                if (tick >= 512) checks++;
                sweep.recordScan(due, tick, OutputReturnResult.EMPTY, true);
            }
        }
        assertEquals(1023 * 8, checks);
    }

    @ParameterizedTest
    @CsvSource({"64,2,4", "256,5,7", "1024,17,19"})
    void simultaneousFinishesRespectTheLastPollDeadline(int count, int fastLimit, int normalLimit) {
        var targets = new ArrayList<ProviderTarget>();
        for (int i = 0; i < count; i++) targets.add(target(i));
        for (boolean fast : new boolean[]{false, true}) {
            var sweep = new ProviderReturnSweep();
            sweep.synchronize(targets, 0);
            targets.forEach(target -> sweep.recordDispatch(target, 0, fast));
            var seen = new java.util.HashSet<ProviderTarget>();
            int deadline = fast ? fastLimit : normalLimit;
            for (int tick = 1; tick <= deadline; tick++) {
                for (int i = 0; i < 64; i++) {
                    var due = sweep.pollDue(tick);
                    if (due == null) break;
                    assertTrue(seen.add(due), "rechecked a face before all pending outputs were served");
                    sweep.recordScan(due, tick, OutputReturnResult.EXTRACTED, fast);
                }
                assertEquals(Math.clamp((tick - (fast ? 2 : 4) + 1) * 64, 0, count), seen.size());
            }
            assertEquals(count, seen.size());
        }
    }

    @Test
    void unloadedFaceDoesNotDelayOtherMachinesAndCanBeRebound() {
        var first = target(0);
        var other = target(1);
        var sweep = new ProviderReturnSweep();
        sweep.synchronize(List.of(first, other), 0);
        sweep.recordScan(sweep.pollDue(9), 9, OutputReturnResult.UNAVAILABLE, false);
        sweep.synchronize(List.of(other), 10);
        assertEquals(19, sweep.nextDueTick());
        var rebound = target(0);
        sweep.synchronize(List.of(other, rebound), 12);
        sweep.recordDispatch(rebound, 12, true);
        assertSame(rebound, sweep.pollDue(14));
        sweep.recordScan(rebound, 14, OutputReturnResult.EMPTY, true);
        assertSame(rebound, sweep.pollDue(18));
        sweep.recordScan(rebound, 18, OutputReturnResult.EMPTY, true);
        assertSame(other, sweep.pollDue(19));
    }

    @Test
    void roundIsSpreadAcrossConfiguredInterval() {
        var sweep = new ProviderReturnSweep();
        var targets = new ArrayList<ProviderTarget>();
        for (int i = 0; i < 1_024; i++) {
            targets.add(target(i));
        }
        sweep.synchronize(targets, 100L);

        int total = 0;
        for (long tick = 100L; tick < 120L; tick++) {
            int thisTick = 0;
            ProviderTarget due;
            while ((due = sweep.pollDue(tick)) != null) {
                thisTick++;
                total++;
                sweep.recordScan(due, tick, OutputReturnResult.EMPTY, false);
            }
            assertTrue(
                    thisTick == 51 || thisTick == 52);
        }
        assertEquals(1_024, total);
        assertNull(sweep.pollDue(119L));
    }

    private static ProviderTarget target(int x) {
        return new ProviderTarget(
                Level.OVERWORLD,
                new BlockPos(x, 64, 0),
                Direction.NORTH);
    }
}
