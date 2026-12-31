package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.ArcAxis;
import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import com.moakiee.ae2lt.arc.engine.ArcProgress;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.Board;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.SimulationResult;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.StaticBlock;
import com.moakiee.ae2lt.arc.engine.ArcBuiltinRules;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcHit;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRayResult;
import com.moakiee.ae2lt.arc.engine.ArcRayStep;
import com.moakiee.ae2lt.arc.engine.ArcRecipeEvaluator;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome;
import com.moakiee.ae2lt.arc.item.ArcAnalyzerBindings;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.level.Level;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Round 2 adversarial & edge-case test suite probing order-independence,
 * concurrency conflicts, tie-group energy boundaries, stepped-axis edge cases,
 * deflector/schedule/binding extremes, and piston contention.
 */
class ArcAdversarialAndEdgeCaseTest {

    @Test
    void routeSelectionIsStrictlyOrderIndependentAcrossRandomShuffles() {
        List<ArcRayResult> base = List.of(
                fakeOpenRay(0, 1, 12, 24, 0, 0),
                fakeOpenRay(1, 2, 12, 24, 0, 0),
                fakeOpenRay(2, 3, 13, 26, 0, 0),
                fakeOpenRay(3, 4, 14, 28, 0, 0),
                fakeOpenRay(4, 5, 12, 24, 0, 0)
        );

        var baseline = ArcRouteSelector.selectAndPay(false, true, true, base, true, 0L, 1L, 100, 100);
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, baseline.status());
        assertEquals(3, baseline.firedPaths().size());
        assertEquals(36, baseline.totalCost());

        Random rng = new Random(42L);
        for (int trial = 0; trial < 25; trial++) {
            List<ArcRayResult> shuffled = new ArrayList<>(base);
            Collections.shuffle(shuffled, rng);
            var res = ArcRouteSelector.selectAndPay(false, true, true, shuffled, true, 0L, 1L, 100, 100);
            assertEquals(baseline.status(), res.status());
            assertEquals(baseline.totalCost(), res.totalCost());
            assertEquals(baseline.firedPaths().size(), res.firedPaths().size());
            assertEquals(baseline.age(), res.age());
            assertEquals(baseline.surge(), res.surge());
        }
    }

    @Test
    void multiCircuitOrderReversalProducesBitIdenticalSimulation() {
        // Two independent circuits crossing the same T3 core blank simultaneously
        Board ab = buildDualCircuitCrossBoard(0, 1);
        Board ba = buildDualCircuitCrossBoard(1, 0);

        SimulationResult simAB = ArcBoardSimulator.simulate(ab, 6);
        SimulationResult simBA = ArcBoardSimulator.simulate(ba, 6);

        assertEquals(simAB.totalEnergySpent(), simBA.totalEnergySpent());
        assertEquals(simAB.peakPower(), simBA.peakPower());
        assertEquals(simAB.totalScorched(), simBA.totalScorched());
        assertEquals(simAB.lastFrame().totalOutput(ArcBuiltinRules.T3_CORE),
                simBA.lastFrame().totalOutput(ArcBuiltinRules.T3_CORE));
        assertEquals(1, simAB.lastFrame().totalOutput(ArcBuiltinRules.T3_CORE));
    }

    private static Board buildDualCircuitCrossBoard(int idFirst, int idSecond) {
        // 3 layers: Y=0 Circuit 0 wiring, Y=1 reaction layer, Y=2 Circuit 1 wiring (zero vertical touch)
        Board b = new Board(3, 18, 18);
        if (idFirst == 0) {
            b.addCircuit(0, 40, 0, 16, ArcSchedule.always());
            b.addCircuit(1, 40, 0, 16, ArcSchedule.always());
        } else {
            b.addCircuit(1, 40, 0, 16, ArcSchedule.always());
            b.addCircuit(0, 40, 0, 16, ArcSchedule.always());
        }
        // Circuit 0: Y=0 wiring -> Y=1 X-axis L=12 across (8,1,8)
        b.setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 1, 1, StaticBlock.pos(ArcDirection.E)).setBlock(4, 1, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 1, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1, 1)))
                .setBlock(2, 1, 8, StaticBlock.pos(ArcDirection.E)).setBlock(15, 1, 8, StaticBlock.neg(ArcDirection.W))
                .setBlock(8, 1, 8, StaticBlock.blank(ArcBuiltinRules.T3_CORE))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1}, new int[]{1, 1, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 0}, new int[]{16, 0, 0}, new int[]{16, 0, 8}, new int[]{15, 0, 8}, new int[]{15, 1, 8})
                .wirePath(new int[]{4, 0, 0}, new int[]{4, 0, 1}, new int[]{4, 1, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 8}, new int[]{2, 0, 8}, new int[]{2, 1, 8});

        // Circuit 1: Y=2 wiring -> Y=1 Z-axis L=12 across (8,1,8)
        b.setBlock(17, 2, 17, StaticBlock.generator(1))
                .setBlock(13, 1, 16, StaticBlock.pos(ArcDirection.E)).setBlock(16, 1, 16, StaticBlock.neg(ArcDirection.W))
                .setBlock(14, 1, 16, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1, 1)))
                .setBlock(8, 1, 2, StaticBlock.pos(ArcDirection.S)).setBlock(8, 1, 15, StaticBlock.neg(ArcDirection.N))
                .wirePath(new int[]{17, 2, 17}, new int[]{17, 2, 2}, new int[]{8, 2, 2}, new int[]{8, 1, 2})
                .wirePath(new int[]{17, 2, 17}, new int[]{16, 2, 17}, new int[]{16, 2, 16}, new int[]{16, 1, 16})
                .wirePath(new int[]{17, 2, 17}, new int[]{8, 2, 17}, new int[]{8, 2, 15}, new int[]{8, 1, 15})
                .wirePath(new int[]{13, 2, 17}, new int[]{13, 2, 16}, new int[]{13, 1, 16});
        return b;
    }

    @Test
    void verticalCrossLayerWireTouchTriggersShortOnBothCircuits() {
        Board b = new Board(2, 6, 4)
                .addCircuit(0, 40, 0, 16, ArcSchedule.always())
                .addCircuit(1, 40, 0, 16, ArcSchedule.always())
                .setBlock(0, 0, 0, StaticBlock.generator(0))
                .setBlock(5, 1, 0, StaticBlock.generator(1))
                .wirePath(new int[]{0, 0, 0}, new int[]{3, 0, 0})
                .wirePath(new int[]{5, 1, 0}, new int[]{3, 1, 0}); // touches (3,0,0) vertically!

        SimulationResult sim = ArcBoardSimulator.simulate(b, 1);
        assertEquals(ArcRouteSelector.CircuitStatus.SHORTED, sim.frames().get(0).circuitResults().get(0).status());
        assertEquals(ArcRouteSelector.CircuitStatus.SHORTED, sim.frames().get(0).circuitResults().get(1).status());
    }

    @Test
    void equalTieGroupInsufficientPower_extinguishesAllWithZeroCost() {
        List<ArcRayResult> twoEqual = List.of(
                fakeOpenRay(0, 1, 12, 24, 0, 0),
                fakeOpenRay(1, 2, 12, 24, 0, 0)
        );
        // Total cost = 24, energy = 100 (plenty), maxPower = 23 (1 short!) -> whole group extinguishes
        var res = ArcRouteSelector.selectAndPay(false, true, true, twoEqual, true, 0L, 1L, 100, 23);
        assertEquals(ArcRouteSelector.CircuitStatus.INSUFFICIENT_POWER, res.status());
        assertEquals(0, res.totalCost());
        assertTrue(res.firedPaths().isEmpty());
        assertFalse(res.nextActive());
        assertEquals(24, res.detailRequired());
        assertEquals(23, res.detailLimit());
    }

    @Test
    void coldMultiAxisHitOnT4AndT5_scorchesImmediately_regardlessOfOrder() {
        // Simultaneous X + Z warm hits on COLD T4/T5 blank -> SCORCHED immediately
        List<ArcHit> xzWarm = List.of(
                new ArcHit(0, ArcAxis.X, 6, 1, true, 1),
                new ArcHit(1, ArcAxis.Z, 6, 1, true, 1)
        );
        var t4Scorch = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T4_FIRMAMENT_ARC, ArcBlankState.COLD, xzWarm, 3);
        var t5Scorch = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T5_CELESTIAL, ArcBlankState.COLD, xzWarm, 3);
        assertEquals(ArcTransitionOutcome.Kind.SCORCHED, t4Scorch.kind());
        assertEquals(ArcTransitionOutcome.Kind.SCORCHED, t5Scorch.kind());
        assertEquals(ArcTransitionOutcome.DiagnosticCode.SCORCHED_MULTI_AXIS_COLD, t4Scorch.diagnostic());
        assertEquals(ArcTransitionOutcome.DiagnosticCode.SCORCHED_MULTI_AXIS_COLD, t5Scorch.diagnostic());
    }

    @Test
    void matrixBridgedBetweenTwoCircuits_shortsBothAndGrantsZeroDischarge() {
        Board b = new Board(1, 7, 3)
                .addCircuit(0, 20, 4, 16, ArcSchedule.always())
                .addCircuit(1, 20, 4, 16, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.matrix())
                .setBlock(2, 0, 1, StaticBlock.generator(1));
        SimulationResult sim = ArcBoardSimulator.simulate(b, 2);
        assertEquals(ArcRouteSelector.CircuitStatus.SHORTED, sim.frames().get(0).circuitResults().get(0).status());
        assertEquals(ArcRouteSelector.CircuitStatus.SHORTED, sim.frames().get(0).circuitResults().get(1).status());
        assertEquals(0, sim.totalEnergySpent());
    }

    @Test
    void blankStateClampsNegativeAndMasksExtraAxisBits() {
        ArcBlankState clamped = new ArcBlankState(new ArcProgress(null, -1, 0, -2, java.util.Map.of()), -5, 0xFF, "");
        assertEquals(0, clamped.heat());
        assertEquals(0, clamped.idleTicks());
        assertEquals(ArcAxis.ALL_3D_MASK, clamped.lockedAxesMask());
        assertFalse(clamped.isCold());
        assertTrue(new ArcBlankState(new ArcProgress(null, -1, 0, -1, java.util.Map.of()), -1, 0, "").isCold());
    }

    @Test
    void equalTieGroupInsufficientEnergy_extinguishesAllWithZeroCostDeducted() {
        List<ArcRayResult> threeEqual = List.of(
                fakeOpenRay(0, 1, 12, 24, 0, 0),
                fakeOpenRay(1, 2, 12, 24, 0, 0),
                fakeOpenRay(2, 3, 12, 24, 0, 0)
        );
        var base = ArcRouteSelector.selectAndPay(false, true, true, threeEqual, true, 0, 1, 80, 24);
        assertEquals(ArcRouteSelector.CircuitStatus.INSUFFICIENT_POWER, base.status());
        assertEquals(0, base.totalCost());
        var matrix = ArcRouteSelector.selectAndPay(false, true, true, threeEqual, true, 0, 1, 80,
                24 + ArcConstants.MATRIX_BONUS_POWER);
        assertEquals(3, matrix.firedPaths().size());
        assertEquals(36, matrix.totalCost());

        // Total cost = 36, maxPower = 48 (OK), but energy = 35 (1 short!) -> whole group extinguishes
        var res = ArcRouteSelector.selectAndPay(false, true, true, threeEqual, true, 0L, 1L, 35, 48);
        assertEquals(ArcRouteSelector.CircuitStatus.INSUFFICIENT_ENERGY, res.status());
        assertEquals(0, res.totalCost());
        assertTrue(res.firedPaths().isEmpty());
        assertFalse(res.nextActive());
        assertEquals(36, res.detailRequired());
        assertEquals(35, res.detailLimit());
    }

    @Test
    void t4LockAxisPolarization_isOrderIndependentAndDeterministic() {
        ArcBlankState excited = new ArcBlankState(new ArcProgress("excited", -1, 0, 0, java.util.Map.of()), 2, 0, "");
        // X + Z simultaneous -> always SLASH regardless of hit ordering
        var xz = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T4_FIRMAMENT_ARC, excited, List.of(
                new ArcHit(0, ArcAxis.X, 12, 2, true, 3),
                new ArcHit(1, ArcAxis.Z, 12, 2, true, 3)
        ), 3);
        var zx = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T4_FIRMAMENT_ARC, excited, List.of(
                new ArcHit(1, ArcAxis.Z, 12, 2, true, 3),
                new ArcHit(0, ArcAxis.X, 12, 2, true, 3)
        ), 3);
        assertEquals(ArcPrismKind.SLASH, xz.phasePrismKind());
        assertEquals(ArcPrismKind.SLASH, zx.phasePrismKind());

        // Z + Y -> BACKSLASH; Y only -> XU
        var zy = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T4_FIRMAMENT_ARC, excited, List.of(
                new ArcHit(0, ArcAxis.Y, 12, 2, true, 3),
                new ArcHit(1, ArcAxis.Z, 12, 2, true, 3)
        ), 3);
        assertEquals(ArcPrismKind.BACKSLASH, zy.phasePrismKind());

        var yOnly = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T4_FIRMAMENT_ARC, excited, List.of(
                new ArcHit(0, ArcAxis.Y, 12, 2, true, 3)
        ), 3);
        assertEquals(ArcPrismKind.XU, yOnly.phasePrismKind());
    }

    @Test
    void customSteppedRecipeRepeatedAxisDoesNotRefreshHold() {
        // Excited custom blank locks X
        ArcBlankState s = new ArcBlankState(new ArcProgress("excited", -1, 0, 0, java.util.Map.of()), 2, 0, "");
        var lockX = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s,
                List.of(new ArcHit(0, ArcAxis.X, 12, 1, true, 3)), 3);
        assertEquals(ArcTransitionOutcome.Kind.EXCITED_AXIS_ACCUMULATED, lockX.kind());
        s = lockX.nextState();

        // Hit X again twice -> idleTicks climbs 1 -> 2 (does NOT refresh)
        s = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s,
                List.of(new ArcHit(0, ArcAxis.X, 12, 2, true, 4)), 3).nextState();
        assertEquals(1, s.idleTicks());
        assertEquals(ArcAxis.X.bit(), s.lockedAxesMask());

        s = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s,
                List.of(new ArcHit(0, ArcAxis.X, 12, 3, true, 5)), 3).nextState();
        assertEquals(2, s.idleTicks());

        // Warm reheat refreshes idleTicks to 0 AND preserves locked X axis!
        var reheat = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s,
                List.of(new ArcHit(0, ArcAxis.X, 6, 4, true, 6)), 3);
        assertEquals(ArcTransitionOutcome.Kind.EXCITED_HOLD, reheat.kind());
        assertEquals(0, reheat.nextState().idleTicks());
        assertEquals(ArcAxis.X.bit(), reheat.nextState().lockedAxesMask());

        // Now hit X 3 times in a row without new axis -> exceeds maxHold=2 -> safe cool reset (NOT scorched!)
        s = reheat.nextState();
        s = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s, List.of(new ArcHit(0, ArcAxis.X, 12, 5, false, 7)), 3).nextState();
        s = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s, List.of(new ArcHit(0, ArcAxis.X, 12, 6, false, 8)), 3).nextState();
        var cooled = ArcRecipeEvaluator.evaluate(ArcEngineRulesTest.STEPPED, s, List.of(new ArcHit(0, ArcAxis.X, 12, 7, false, 9)), 3);
        assertEquals(ArcTransitionOutcome.Kind.COOLED_RESET, cooled.kind());
        assertTrue(cooled.nextState().isCold());
    }

    private static ArcRayResult trace(Board board, long tick) {
        return ArcBoardSimulator.traceRay3D(board, 0, 0, 10, ArcDirection.E, 0,
                new ArcBoardSimulator.DynamicItem[1][16][16], new boolean[1][16][16],
                new Object[1][16][16], new int[1][16][16], tick);
    }

    @Test
    void scheduledTurnsChargeOnlyDistanceAndNeverFallBack() {
        Board b = new Board(1, 16, 16)
                .setBlock(2, 0, 10, StaticBlock.deflector(ArcPrismKind.SLASH, ArcSchedule.cycle(3, 6)))
                .setBlock(9, 0, 10, StaticBlock.neg(ArcDirection.W));
        assertEquals(8, trace(b, 0).cost());
        assertFalse(trace(b, 1).valid());
        b.setBlock(2, 0, 7, StaticBlock.deflector(ArcPrismKind.SLASH, ArcSchedule.cycle(3, 4)))
                .setBlock(2, 0, 3, StaticBlock.neg(ArcDirection.S))
                .setBlock(6, 0, 7, StaticBlock.neg(ArcDirection.W));
        for (int i = 0; i < 3; i++) {
            var ray = trace(b, i);
            assertTrue(ray.valid());
            assertEquals(8, ray.length());
            assertEquals(8, ray.cost());
            assertEquals(i, ray.steps().stream().filter(s -> s.dirIn() != s.dirOut()).count());
            assertEquals(ArcAxis.X, ray.steps().get(1).axis());
            assertEquals(i == 0 ? ArcDirection.E : ArcDirection.N, ray.steps().get(1).dirOut());
        }
        b.setBlock(2, 0, 10, StaticBlock.deflector(ArcPrismKind.ZU, ArcSchedule.cycle(2, 2)));
        assertTrue(trace(b, 0).valid());
        assertEquals(ArcBlockReason.DEFLECTOR_SIDE_BLOCKED, trace(b, 1).blockReason());
    }

    @Test
    void turningSharesBounceBudgetWithPrisms() {
        Board b = new Board(1, 16, 16);
        for (int i = 1; i <= 3; i++) {
            b.setBlock(i, 0, 11 - i, StaticBlock.prism(ArcPrismKind.SLASH));
            b.setBlock(i, 0, 10 - i, StaticBlock.prism(ArcPrismKind.SLASH));
        }
        b.setBlock(4, 0, 7, StaticBlock.deflector(ArcPrismKind.SLASH, ArcSchedule.cycle(2, 2)))
                .setBlock(5, 0, 7, StaticBlock.neg(ArcDirection.W));
        assertEquals(7, trace(b, 0).cost());
        assertEquals(ArcBlockReason.MAX_PRISM_BOUNCES, trace(b, 1).blockReason());
    }

    @Test
    void deflectorCompetesByResistanceAndSharesAtomicPayment() {
        Board b = new Board(1, 16, 16)
                .setBlock(4, 0, 10, StaticBlock.deflector(ArcPrismKind.SLASH, ArcSchedule.always()))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.S));
        var turn = trace(b, 0);
        var tie = List.of(turn, fakeOpenRay(1, 0, 12, 24, 12, 0));
        var paid = ArcRouteSelector.selectAndPay(false, true, true, tie, true, 0, 1, 24, 24);
        assertEquals(24, paid.totalCost());
        assertEquals(2, paid.firedPaths().size());
        var failed = ArcRouteSelector.selectAndPay(false, true, true, tie, true, 0, 1, 23, 24);
        assertEquals(ArcRouteSelector.CircuitStatus.INSUFFICIENT_ENERGY, failed.status());
        assertEquals(0, failed.totalCost());
        assertTrue(failed.firedPaths().isEmpty());

        var low = fakeOpenRay(0, 0, 4, 8, 4, 0);
        b.setBlock(4, 0, 6, StaticBlock.neg(ArcDirection.S));
        var chosen = ArcRouteSelector.selectAndPay(false, true, true, List.of(trace(b, 0), low), true, 0, 1, 24, 24);
        assertEquals(List.of(low), chosen.firedPaths());
        assertEquals(4, chosen.totalCost());
        var hot = fakeOpenRay(1, 0, 7, 7, 0, 1);
        assertTrue(ArcRouteSelector.selectAndPay(false, true, true, List.of(hot, low), true, 0, 1, 24, 24)
                .hysteresisLatched());

        b.setBlock(2, 0, 10, StaticBlock.deflector(ArcPrismKind.SLASH, ArcSchedule.always()))
                .setBlock(2, 0, 8, StaticBlock.neg(ArcDirection.S));
        var cold = ArcRouteSelector.selectAndPay(false, true, true, List.of(trace(b, 0)), false, -1, 0, 24, 24);
        assertEquals(ArcRouteSelector.CircuitStatus.COLD_GAP_TOO_WIDE, cold.status());
        assertEquals(3, cold.detailRequired());
    }

    @Test
    void twoPistonsContendingForSameCell_secondIsBlockedSafely() {
        Board board = new Board(1, 7, 7)
                .addCircuit(0, 20, 0, 12, ArcSchedule.always())
                .setBlock(0, 0, 0, StaticBlock.generator(0))
                .setBlock(3, 0, 2, StaticBlock.pistonWall(ArcDirection.S, ArcSchedule.always()))
                .setBlock(2, 0, 3, StaticBlock.pistonWall(ArcDirection.E, ArcSchedule.always()));

        SimulationResult sim = ArcBoardSimulator.simulate(board, 1);
        assertEquals(1, sim.frames().get(0).blockedPistons());
    }

    @Test
    void hotPathHintSurvivesEitherOrderOfAnUnequalLengthTie() {
        var shortPath = fakeOpenRay(0, 0, 4, 8, 4, 0);
        var longPath = fakeOpenRay(1, 0, 8, 8, 0, 1);
        var bypass = fakeOpenRay(2, 0, 6, 12, 6, 0);
        for (var paths : List.of(List.of(shortPath, longPath, bypass), List.of(longPath, shortPath, bypass))) {
            var result = ArcRouteSelector.selectAndPay(false, true, true, paths, true, 0, 1, 24, 24);
            assertEquals(12, result.totalCost());
            assertTrue(result.hysteresisLatched());
        }
    }

    @Test
    void analyzerCodecPreservesTurnOrderAndActualPayment() {
        var ray = new ArcAnalyzerSnapshotPacket.RaySnapshot(true, false, 12, 14, 2, 12, true, "E→N N→U",
                ArcBlockReason.NONE, BlockPos.ZERO, List.of(BlockPos.ZERO, BlockPos.ZERO.east()));
        var idle = new ArcAnalyzerSnapshotPacket.RaySnapshot(true, false, 8, 16, 8, 0, false, "E→E",
                ArcBlockReason.NONE, BlockPos.ZERO, List.of());
        var circuit = new ArcAnalyzerSnapshotPacket.CircuitSnapshot(0, BlockPos.ZERO, 68, 80, true, 24,
                0, true, 1, true, false, false, ArcRouteSelector.CircuitStatus.FIRING, 12, 24, List.of(ray, idle));
        var hint = new ArcAnalyzerSnapshotPacket.TargetBlockHint(BlockPos.ZERO, "blank", 2, 2, 1, 2,
                6, false, 3, false, "", 0, 0, "matrix", 0, BlockPos.ZERO.east(), "cold", "", "", "", null);
        var packet = new ArcAnalyzerSnapshotPacket(12, true, List.of(circuit), hint, null);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            packet.write(buffer);
            assertEquals(packet, ArcAnalyzerSnapshotPacket.read(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    void sequencerModesShareStepsWithoutChangingDischargerPulses() {
        ArcSchedule cycle = ArcSchedule.cycleBits(1, 1, 0, 1);
        ArcSchedule pulsed = cycle.withMode(cycle.mode().nextSequencerMode());
        assertEquals(ArcSchedule.Mode.CYCLE_PULSE, pulsed.mode());
        assertEquals(ArcSchedule.Mode.ALWAYS, pulsed.mode().nextSequencerMode());
        assertEquals(ArcSchedule.Mode.CYCLE, ArcSchedule.Mode.ALWAYS.nextSequencerMode());
        assertEquals(cycle, pulsed.withMode(ArcSchedule.Mode.ALWAYS).withMode(ArcSchedule.Mode.CYCLE));
        for (long beat = 0; beat < 12; beat++) {
            assertEquals(cycle.isActive(beat), pulsed.isActive(beat));
        }
        assertEquals(ArcSchedule.Mode.CYCLE_PULSE, ArcSchedule.Mode.sequencerMode("cycle_pulse"));
        assertEquals(ArcSchedule.Mode.CYCLE, ArcSchedule.Mode.sequencerMode("pulse"));
        assertEquals(ArcSchedule.Mode.CYCLE, ArcSchedule.Mode.sequencerMode("cycle"));
        assertEquals(ArcSchedule.Mode.ALWAYS, ArcSchedule.Mode.sequencerMode("always"));
    }

    @Test
    void scheduleAndAnalyzerBindingBoundaries() {
        // Pulse fires for exactly 5 ticks: [10, 14]
        ArcSchedule pulse = ArcSchedule.pulse(10L);
        assertFalse(pulse.isActive(9L));
        for (long t = 10L; t <= 14L; t++) {
            assertTrue(pulse.isActive(t), "Expected pulse active at " + t);
        }
        assertFalse(pulse.isActive(15L));

        // Cycle handles very large game ticks cleanly without overflow
        ArcSchedule cyc = ArcSchedule.cycle(16, 0b1000_0000_0000_0001);
        assertTrue(cyc.isActive(0L));
        assertTrue(cyc.isActive(15L));
        assertFalse(cyc.isActive(1L));
        assertTrue(cyc.isActive(16_000_000_000L));

        // Analyzer bindings cap at 4, toggle removes, 5th returns null
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        ArcAnalyzerBindings b = ArcAnalyzerBindings.EMPTY;
        for (int i = 0; i < ArcConstants.MAX_ANALYZER_BINDINGS; i++) {
            b = b.toggle(GlobalPos.of(Level.OVERWORLD, new BlockPos(i, 64, 0)));
            assertNotNull(b);
            assertEquals(i + 1, b.dischargers().size());
        }
        assertNull(b.toggle(GlobalPos.of(Level.OVERWORLD, new BlockPos(99, 64, 0))));
        // Removing an existing binding succeeds
        ArcAnalyzerBindings removed = b.toggle(GlobalPos.of(Level.OVERWORLD, new BlockPos(2, 64, 0)));
        assertNotNull(removed);
        assertEquals(3, removed.dischargers().size());
        assertEquals(-1, removed.indexOf(GlobalPos.of(Level.OVERWORLD, new BlockPos(2, 64, 0))));
    }

    private static ArcRayResult fakeOpenRay(int id, int fromX, int len, int resistance, int coldGap, int deflectorCount) {
        List<ArcRayStep> steps = new ArrayList<>(len);
        int remR = resistance;
        for (int i = 0; i < len; i++) {
            int r = (i == len - 1) ? remR : Math.min(2, remR - (len - 1 - i));
            remR -= r;
            ArcRayStep.StepKind kind = (i < deflectorCount) ? ArcRayStep.StepKind.DEFLECTOR_ON : ArcRayStep.StepKind.AIR;
            steps.add(new ArcRayStep(fromX + i + 1, 0, id, ArcDirection.E, ArcDirection.E, ArcAxis.X,
                    kind, null, i >= coldGap, r, i < coldGap ? 1 : 0));
        }
        return ArcRayResult.open(0L, fromX, 0, id, ArcDirection.E, fromX + len + 1, 0, id, ArcDirection.W, steps);
    }
}
