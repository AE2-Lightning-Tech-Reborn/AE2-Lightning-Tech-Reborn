package com.moakiee.ae2lt.logic.energy;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

/**
 * Deterministic scheduling, conservation, and micro-benchmark stress tests for
 * wireless FE scheduling primitives (timing wheel, work budget, escrow/buffer
 * lifecycle). Emits structured metrics for before/after comparisons.
 */
class WirelessFeSchedulingStressTest {

    private static final class Entry {
        final int id;
        long due;
        int delay = 1;
        int visits;

        Entry(int id) {
            this.id = id;
        }
    }

    @Test
    void scheduleWheelHighCardinalityThroughputAndFairnessBenchmark() {
        final int count = 8192;
        final int warmup = 200;
        final int ticks = 1000;
        var entries = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            entries.add(new Entry(i));
        }

        var schedule = new WirelessEnergySchedule<Entry>(e -> e.due);
        schedule.rebuild(entries, 0);

        var visited = new ArrayList<Entry>(count);
        long startNanos = 0;
        long totalDispatches = 0;

        for (int tick = 0; tick < warmup + ticks; tick++) {
            if (tick == warmup) {
                startNanos = System.nanoTime();
                totalDispatches = 0;
            }
            schedule.advance(tick);
            int ready = schedule.readyCount();
            visited.clear();
            for (int i = 0; i < ready; i++) {
                Entry e = schedule.remove();
                assertTrue(e.due <= tick, "polled sleeping entry");
                e.visits++;
                e.due = tick + 1;
                visited.add(e);
            }
            for (int i = 0; i < visited.size(); i++) {
                schedule.schedule(visited.get(i));
            }
            totalDispatches += ready;
        }
        long elapsedNanos = System.nanoTime() - startNanos;
        double meanTickUs = elapsedNanos / (ticks * 1_000.0);

        int minVisits = entries.stream().mapToInt(e -> e.visits).min().orElse(0);
        int maxVisits = entries.stream().mapToInt(e -> e.visits).max().orElse(0);
        assertEquals(warmup + ticks, minVisits, "all active 8192 entries must be served every tick");
        assertEquals(warmup + ticks, maxVisits, "no entry may be served twice in one tick");

        System.out.printf(
                "FE_STRESS_SCHEDULE_8192_ACTIVE dispatches=%d meanTickUs=%.2f nsPerEntry=%.2f%n",
                totalDispatches, meanTickUs, elapsedNanos / (double) totalDispatches);
    }

    @Test
    void scheduleWheelMixedActiveAndBackoffUnderBudgetPressure() {
        final int total = 4096;
        final int activeCount = 512;
        final int ticks = 600;
        final int perTickBudget = 1024;
        var entries = new ArrayList<Entry>(total);
        for (int i = 0; i < total; i++) {
            entries.add(new Entry(i));
        }

        var schedule = new WirelessEnergySchedule<Entry>(e -> e.due);
        schedule.rebuild(entries, 0);

        var rng = new Random(0xFE20270102L);
        var visited = new ArrayList<Entry>(perTickBudget);
        long activeVisits = 0;
        long idleVisits = 0;
        long startNanos = System.nanoTime();

        for (int tick = 0; tick < ticks; tick++) {
            schedule.advance(tick);
            int budget = Math.min(perTickBudget, schedule.readyCount());
            visited.clear();
            for (int i = 0; i < budget; i++) {
                Entry e = schedule.remove();
                e.visits++;
                boolean active = e.id < activeCount;
                if (active) {
                    activeVisits++;
                } else {
                    idleVisits++;
                }
                int prevDelay = e.delay;
                int nextDelay = WirelessEnergyBackoff.nextDelay(prevDelay, active);
                e.delay = nextDelay;
                int steps = nextDelay == WirelessEnergyBackoff.MAX_DELAY && prevDelay < WirelessEnergyBackoff.MAX_DELAY
                        ? WirelessEnergyBackoff.alignedPhaseSteps(tick, e.id * 0x9e3779b9)
                        : nextDelay;
                e.due = tick + steps;
                visited.add(e);
            }
            // Occasional churn simulates machines being placed/broken.
            if (tick == 250 || tick == 450) {
                int idx = activeCount + rng.nextInt(total - activeCount);
                entries.set(idx, new Entry(idx));
                schedule.rebuild(entries, tick);
            } else {
                for (int i = 0; i < visited.size(); i++) {
                    schedule.schedule(visited.get(i));
                }
            }
        }
        long elapsedNanos = System.nanoTime() - startNanos;

        int minActiveVisits = entries.stream().filter(e -> e.id < activeCount).mapToInt(e -> e.visits).min().orElse(0);
        assertTrue(minActiveVisits >= 575,
                "anti-resonance spread backoff should keep active endpoints near full throughput: minActiveVisits=" + minActiveVisits);

        System.out.printf(
                "FE_STRESS_SCHEDULE_MIXED total=%d active=%d minActiveVisits=%d/%d activeVisits=%d idleVisits=%d meanTickUs=%.2f%n",
                total, activeCount, minActiveVisits, ticks, activeVisits, idleVisits, elapsedNanos / (ticks * 1_000.0));
    }

    @Test
    void escrowHighFrequencyDeliveryAndSettlementConservesEnergy() {
        var dirtyCalls = new AtomicInteger();
        var escrow = new EnergyEscrow(0, 0, dirtyCalls::incrementAndGet);
        final int iterations = 200_000;
        long delivered = 0;
        long initial = 100_000_000_000L;
        escrow.credit(initial);

        long startNanos = System.nanoTime();
        for (int i = 0; i < iterations; i++) {
            long offer = 100_000L;
            long taken = escrow.debit(offer);
            escrow.quarantine(taken);
            long accepted = (i & 3) == 0 ? 0L : (i & 1) == 0 ? 40_000L : taken;
            escrow.settle(taken, accepted);
            delivered += accepted;
        }
        long elapsedNanos = System.nanoTime() - startNanos;

        assertEquals(initial, delivered + escrow.available() + escrow.uncertain());
        assertEquals(0, escrow.uncertain());
        System.out.printf(
                "FE_STRESS_ESCROW iterations=%d elapsedMs=%.2f dirtyCalls=%d%n",
                iterations, elapsedNanos / 1e6, dirtyCalls.get());
    }

    @Test
    void sharedBackoffWakesImmediatelyAndConvergesFast() {
        int[] expectedIdle = {2, 3, 4, 6, 9, 14, 20, 20};
        int delay = WirelessEnergyBackoff.MIN_DELAY;
        for (int expected : expectedIdle) {
            delay = WirelessEnergyBackoff.nextDelay(delay, false);
            assertEquals(expected, delay);
        }
        assertEquals(WirelessEnergyBackoff.MIN_DELAY, WirelessEnergyBackoff.nextDelay(20, true));
        assertEquals(WirelessEnergyBackoff.MIN_DELAY, WirelessEnergyBackoff.nextDelay(9, true));

        // Verify phase-aligned transition hits all 20 phases uniformly and stays within [1, 20].
        boolean[] phases = new boolean[WirelessEnergyBackoff.MAX_DELAY];
        for (int seed = 0; seed < 200; seed++) {
            long tick = 100L;
            int d = WirelessEnergyBackoff.MIN_DELAY;
            int guard = 0;
            while (d < WirelessEnergyBackoff.MAX_DELAY) {
                int next = WirelessEnergyBackoff.nextDelay(d, false);
                int steps = next == WirelessEnergyBackoff.MAX_DELAY
                        ? WirelessEnergyBackoff.alignedPhaseSteps(tick, seed)
                        : next;
                assertTrue(steps >= 1 && steps <= WirelessEnergyBackoff.MAX_DELAY,
                        "step must stay within [1, 20]: " + steps);
                tick += steps;
                d = next;
                assertTrue(++guard <= 10, "backoff took too many steps");
            }
            phases[Math.floorMod(tick, WirelessEnergyBackoff.MAX_DELAY)] = true;
        }
        for (int p = 0; p < phases.length; p++) {
            assertTrue(phases[p], "missing phase " + p + " in phase-aligned backoff");
        }
    }
}
