package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.Board;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.StaticBlock;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.SteadyStateStepper;
import com.moakiee.ae2lt.arc.engine.ArcBuiltinRules;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Round 3 Performance & GC Stress Benchmark:
 * 10 independent 4x4 intersection multiplier arrays = 80 concurrent L=12 arcs
 * judging & forming 160 T3 Phase Cores simultaneously every steady-state cycle.
 *
 * Target: avg < 0.5 ms/tick, zero steady-state BFS rebuilds, zero sustained heap growth.
 */
class ArcPerformanceBenchmarkTest {

    private static final int ARRAY_COUNT = 10;
    private static final int STRIDE_X = 18; // Each 4x4 module occupies 16x16 with 2-cell air isolation

    /**
     * Builds 10 side-by-side 4x4 intersection arrays on a 3-layer board:
     * - Y=0: Horizontal circuit wiring (4 parallel E-bound L=12 arcs per array, rows z=4,6,8,10)
     * - Y=1: Reaction layer with 4x4 = 16 T3 Phase Core blanks at (ox+4,6,8,10) x (z=4,6,8,10)
     * - Y=2: Vertical circuit wiring (4 parallel S-bound L=12 arcs per array, cols x=ox+4,6,8,10)
     * Each circuit has 4 equal-resistance L=12 paths (total 4*12=48 energy/tick, maxPower=64, chargeRate=48),
     * plus a 2-cell ignition gap closed by a piston after tick 0 so all 80 L=12 arcs fire every steady tick!
     */
    private static Board build10x4x4StressBoard() {
        int totalW = ARRAY_COUNT * STRIDE_X;
        int totalH = 18;
        Board b = new Board(3, totalW, totalH);

        // Collector & feeder alternate every tick in steady state (collect even, feed even -> every tick 160 blanks ready!)
        // Specifically: Phase 0b harvests formed T3, Phase 0c immediately feeds fresh T3 blank in the same tick!
        ArcSchedule always = ArcSchedule.always();
        // Place a Programmable Electrode on the 2-cell ignition gap scheduled ONLY on tick 0 (ArcSchedule.onceBits(1)).
        // On tick 0 it ignites the circuit (cost=2, coldGap=2); on tick >= 1 it disables itself,
        // so the circuit stays hot and fires all 4 L=12 arcs EVERY tick forever!
        ArcSchedule ignitionOnlyT0 = ArcSchedule.onceBits(1);

        for (int m = 0; m < ARRAY_COUNT; m++) {
            int ox = m * STRIDE_X;
            int cidH = m * 2;
            int cidV = m * 2 + 1;

            b.addCircuit(cidH, 200, 48, 64, always);
            b.addCircuit(cidV, 200, 48, 64, always);

            // --- Horizontal circuit (cidH, Y=0 bus, Y=1 electrodes) ---
            b.setBlock(ox + 0, 0, 1, StaticBlock.generator(cidH));
            // 2-cell ignition gap on tick 0 only at z=2, x=ox+0..ox+3 (completely clear of cols x=ox+4,6,8,10!)
            b.setBlock(ox + 0, 1, 2, StaticBlock.progPos(ArcDirection.E, ignitionOnlyT0));
            b.setBlock(ox + 3, 1, 2, StaticBlock.neg(ArcDirection.W));
            b.wirePath(new int[]{ox + 0, 0, 1}, new int[]{ox + 0, 0, 10});
            b.wirePath(new int[]{ox + 0, 0, 2}, new int[]{ox + 0, 1, 2});
            b.wirePath(new int[]{ox + 0, 0, 1}, new int[]{ox + 0, 0, 0}, new int[]{ox + 15, 0, 0}, new int[]{ox + 15, 0, 10});
            b.wirePath(new int[]{ox + 3, 0, 0}, new int[]{ox + 3, 0, 2}, new int[]{ox + 3, 1, 2});

            // 4 parallel L=12 East arcs at z = 4, 6, 8, 10: pos(ox+1,1,z E) -> neg(ox+14,1,z W) (12 air/blank cells: ox+2..ox+13)
            int[] rows = {4, 6, 8, 10};
            for (int z : rows) {
                b.setBlock(ox + 1, 1, z, StaticBlock.pos(ArcDirection.E));
                b.setBlock(ox + 14, 1, z, StaticBlock.neg(ArcDirection.W));
                b.wirePath(new int[]{ox + 0, 0, z}, new int[]{ox + 1, 0, z}, new int[]{ox + 1, 1, z});
                b.wirePath(new int[]{ox + 15, 0, z}, new int[]{ox + 14, 0, z}, new int[]{ox + 14, 1, z});
            }

            // --- Vertical circuit (cidV, Y=2 bus, Y=1 electrodes) ---
            b.setBlock(ox + 15, 2, 16, StaticBlock.generator(cidV));
            // 2-cell ignition gap on tick 0 only: progPos(ox+11,1,16 E) -> neg(ox+14,1,16 W)
            b.setBlock(ox + 11, 1, 16, StaticBlock.progPos(ArcDirection.E, ignitionOnlyT0));
            b.setBlock(ox + 14, 1, 16, StaticBlock.neg(ArcDirection.W));
            b.wirePath(new int[]{ox + 15, 2, 16}, new int[]{ox + 11, 2, 16}, new int[]{ox + 11, 1, 16});
            b.wirePath(new int[]{ox + 14, 2, 16}, new int[]{ox + 14, 1, 16});

            // 4 parallel L=12 South arcs at x = ox+4, ox+6, ox+8, ox+10: pos(x,1,1 S) -> neg(x,1,14 N) (12 cells: z=2..13)
            b.wirePath(new int[]{ox + 15, 2, 16}, new int[]{ox + 15, 2, 1}, new int[]{ox + 4, 2, 1});
            b.wirePath(new int[]{ox + 15, 2, 16}, new int[]{ox + 4, 2, 16});
            int[] cols = {4, 6, 8, 10};
            for (int c : cols) {
                int x = ox + c;
                b.setBlock(x, 1, 1, StaticBlock.pos(ArcDirection.S));
                b.setBlock(x, 1, 14, StaticBlock.neg(ArcDirection.N));
                b.wirePath(new int[]{x, 2, 1}, new int[]{x, 1, 1});
                b.wirePath(new int[]{x, 2, 16}, new int[]{x, 2, 14}, new int[]{x, 1, 14});
            }

            // 4x4 = 16 T3 Phase Core intersections per array (160 total across 10 arrays)
            for (int c : cols) {
                for (int z : rows) {
                    int x = ox + c;
                    b.setCollector(x, 1, z, always);
                    b.setFeeder(x, 1, z, ArcBuiltinRules.T3_CORE, always);
                }
            }
        }
        return b;
    }

    @Test
    void ten4x4IntersectionArrays_80Arcs160PhaseCores_underHalfMillisecondAndZeroHeapGrowth() {
        Board board = build10x4x4StressBoard();
        SteadyStateStepper stepper = new SteadyStateStepper(board);

        // Tick 0: cold ignition (20 circuits x 1 ignition arc = 20 arcs)
        var t0 = stepper.step();
        assertEquals(20, t0.firedArcs(), "All 20 circuits should ignite on tick 0");

        // Warmup 500 steady ticks so HotSpot C2 reliably compiles step() and all inner loops before sampling
        for (int i = 0; i < 500; i++) {
            var st = stepper.step();
            assertEquals(80, st.firedArcs(), "Expected exactly 80 L=12 arcs firing simultaneously on steady tick " + i);
            assertEquals(160, st.formedThisTick(), "Expected exactly 160 T3 Phase Cores formed simultaneously on tick " + i);
            if (i > 0) {
                assertEquals(160, st.harvestedThisTick(), "Expected 160 T3 Phase Cores harvested on tick " + i);
            }
        }
        assertEquals(1L, stepper.totalBfsRebuilds(), "Steady state must trigger ZERO topology BFS rebuilds");

        // Formal latency measurement: 3 batches x 200 steady-state ticks (median batch filters transient OS scheduling stalls)
        int batches = 3;
        int measuredTicks = 200;
        double[] batchAvgs = new double[batches];
        long[] allNanos = new long[batches * measuredTicks];
        for (int b = 0; b < batches; b++) {
            long batchTotal = 0L;
            for (int i = 0; i < measuredTicks; i++) {
                long start = System.nanoTime();
                var st = stepper.step();
                long elapsed = System.nanoTime() - start;
                allNanos[b * measuredTicks + i] = elapsed;
                batchTotal += elapsed;
                assertEquals(80, st.firedArcs());
                assertEquals(160, st.formedThisTick());
            }
            batchAvgs[b] = (batchTotal / (double) measuredTicks) / 1_000_000.0;
        }

        Arrays.sort(batchAvgs);
        Arrays.sort(allNanos);
        double avgMs = batchAvgs[batches / 2];
        double p50Ms = allNanos[allNanos.length / 2] / 1_000_000.0;
        double p95Ms = allNanos[(int) (allNanos.length * 0.95)] / 1_000_000.0;
        double p99Ms = allNanos[(int) (allNanos.length * 0.99)] / 1_000_000.0;
        double maxMs = allNanos[allNanos.length - 1] / 1_000_000.0;

        // Sustained GC & heap stability test: 1,000 steady ticks (160,000 Phase Core transformations!)
        Runtime rt = Runtime.getRuntime();
        System.gc();
        long heapBefore = rt.totalMemory() - rt.freeMemory();
        for (int i = 0; i < 1000; i++) {
            var st = stepper.step();
            assertEquals(80, st.firedArcs());
            assertEquals(160, st.formedThisTick());
        }
        System.gc();
        long heapAfter = rt.totalMemory() - rt.freeMemory();
        long heapDeltaBytes = heapAfter - heapBefore;

        System.out.printf(
                "[ARC-BENCH 10x4x4 | 80 L=12 arcs | 160 T3 cores/tick] avg=%.4f ms/t, p50=%.4f ms/t, p95=%.4f ms/t, p99=%.4f ms/t, max=%.4f ms/t, bfsRebuilds=%d, heapDelta=%+.2f KB%n",
                avgMs, p50Ms, p95Ms, p99Ms, maxMs, stepper.totalBfsRebuilds(), heapDeltaBytes / 1024.0
        );

        assertEquals(1L, stepper.totalBfsRebuilds(), "Zero BFS rebuilds across 1,280 steady ticks");
        assertTrue(avgMs < 0.5, "Expected avg < 0.5 ms/tick, got " + avgMs + " ms/tick");
        assertTrue(heapDeltaBytes < 4L * 1024L * 1024L,
                "Expected no sustained heap growth over 1,000 ticks, delta=" + (heapDeltaBytes / 1024.0) + " KB");
    }
}
