package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.ArcAxis;
import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import com.moakiee.ae2lt.arc.engine.ArcProgress;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.Board;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.DynamicItem;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.Frame;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.ItemKind;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.SimulationResult;
import com.moakiee.ae2lt.arc.engine.ArcBoardSimulator.StaticBlock;
import com.moakiee.ae2lt.arc.engine.ArcBuiltinRules;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcHit;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRecipeEvaluator;
import com.moakiee.ae2lt.arc.engine.ArcRecipeRule;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ArcEngineRulesTest {
    private static final ArcRecipeRule T5 = ArcBuiltinRules.T5_CELESTIAL;
    static final ArcRecipeRule STEPPED = stepped();

    private static ArcRecipeRule stepped() {
        var json = com.google.gson.JsonParser.parseString(T5.program().source()).getAsJsonObject();
        json.getAsJsonObject("state_machine").getAsJsonObject("states").getAsJsonObject("excited")
                .getAsJsonArray("transitions").get(0).getAsJsonObject().addProperty("axis_hold_ticks", 2);
        return new ArcRecipeRule(T5.id(), com.moakiee.ae2lt.arc.engine.ArcProgramCodec.parse(json, false),
                T5.productBehavior(), false);
    }

    @Test
    void partialLongHitsSpendHoldWithoutSavingAxes() {
        var state = new ArcBlankState(new ArcProgress("excited", -1, 0, 0, java.util.Map.of()), 2, 0, "");
        for (ArcAxis axis : ArcAxis.values()) {
            state = ArcRecipeEvaluator.evaluate(T5, state, List.of(new ArcHit(0, axis, 12, 6, false, 1)), 3).nextState();
            assertEquals(0, state.lockedAxesMask());
            if (axis != ArcAxis.Z) assertEquals(axis.ordinal() + 1, state.idleTicks());
        }
        assertEquals(ArcBlankState.COLD, state);
    }


    @Test
    void t1StaticDirectBurn_alloyBlanksAreColdGapExempt_formedAlloyCountsColdGap() {
        // 4-cell gap: [blank, air, blank, air] -> coldGap = 2 <= 2, cold ignition succeeds at t=0 and forms 2 T1 alloys!
        Board board = new Board(1, 10, 5)
                .addCircuit(0, 24, 0, 12, ArcSchedule.always())
                .setBlock(1, 0, 2, StaticBlock.generator(0))
                .setBlock(2, 0, 2, StaticBlock.pos(ArcDirection.E))
                .setBlock(7, 0, 2, StaticBlock.neg(ArcDirection.W))
                .setBlock(3, 0, 2, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .setBlock(5, 0, 2, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .wirePath(new int[]{1, 0, 2}, new int[]{1, 0, 1}, new int[]{7, 0, 1}, new int[]{7, 0, 2});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 2);
        Frame f0 = sim.frames().get(0);
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, f0.circuitResults().get(0).status());
        assertEquals(4, f0.totalEnergySpent());
        assertEquals(2, f0.totalOutput(ArcBuiltinRules.T1_ALLOY));
        assertEquals(ItemKind.PRODUCT, f0.items()[0][2][3].kind());
        assertEquals(ItemKind.PRODUCT, f0.items()[0][2][5].kind());

        // Now turn off at t=1 (so ionization decays), try cold re-ignition at t=2:
        // Formed T1 alloys are NO LONGER coldGapExempt -> 4 cold cells -> cannot cold-ignite!
        Board board2 = new Board(1, 10, 5)
                .addCircuit(0, 24, 0, 12, ArcSchedule.onceBits(1, 0, 1))
                .setBlock(1, 0, 2, StaticBlock.generator(0))
                .setBlock(2, 0, 2, StaticBlock.pos(ArcDirection.E))
                .setBlock(7, 0, 2, StaticBlock.neg(ArcDirection.W))
                .setBlock(3, 0, 2, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .setBlock(5, 0, 2, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .wirePath(new int[]{1, 0, 2}, new int[]{1, 0, 1}, new int[]{7, 0, 1}, new int[]{7, 0, 2});

        SimulationResult sim2 = ArcBoardSimulator.simulate(board2, 3);
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, sim2.frames().get(0).circuitResults().get(0).status());
        assertEquals(ArcRouteSelector.CircuitStatus.REDSTONE_OFF, sim2.frames().get(1).circuitResults().get(0).status());
        assertEquals(ArcRouteSelector.CircuitStatus.COLD_GAP_TOO_WIDE, sim2.frames().get(2).circuitResults().get(0).status());
        assertEquals(4, sim2.frames().get(2).circuitResults().get(0).detailRequired());
    }

    @Test
    void t1AlloyWeldGate_conductsNextTickAndPowersIsolatedCircuitB() {
        Board board = new Board(1, 16, 10)
                .addCircuit(0, 32, 0, 16, ArcSchedule.always())
                .addCircuit(1, 32, 0, 16, ArcSchedule.always())
                // Circuit A: burns alloy blank at (7,0,5) via L=4 static warm arc at t=0
                .setBlock(1, 0, 5, StaticBlock.generator(0))
                .setBlock(4, 0, 5, StaticBlock.pos(ArcDirection.E))
                .setBlock(9, 0, 5, StaticBlock.neg(ArcDirection.W))
                .setBlock(6, 0, 5, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .setBlock(7, 0, 5, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .wirePath(new int[]{1, 0, 5}, new int[]{4, 0, 5})
                .wirePath(new int[]{1, 0, 5}, new int[]{1, 0, 0}, new int[]{9, 0, 0}, new int[]{9, 0, 5})
                // Circuit B: generator north of (7,0,5), electrode pair south of (7,0,5), bridged ONLY through (7,0,5)
                // Keep wires strictly clear of Circuit A at (4,0,5) and (9,0,5)
                .setBlock(7, 0, 2, StaticBlock.generator(1))
                .wirePath(new int[]{7, 0, 2}, new int[]{7, 0, 4})
                .wirePath(new int[]{7, 0, 6}, new int[]{7, 0, 7}, new int[]{5, 0, 7}, new int[]{5, 0, 8})
                .wirePath(new int[]{5, 0, 7}, new int[]{8, 0, 7}, new int[]{8, 0, 8})
                .setBlock(5, 0, 8, StaticBlock.pos(ArcDirection.E))
                .setBlock(8, 0, 8, StaticBlock.neg(ArcDirection.W));

        SimulationResult sim = ArcBoardSimulator.simulate(board, 2);
        // At t=0: alloy forms during Phase 3/4, so Circuit B is NOT powered yet at t=0
        assertEquals(ArcRouteSelector.CircuitStatus.NO_ELECTRODE, sim.frames().get(0).circuitResults().get(1).status());
        // At t=1: T1 alloy at (7,0,5) bridges Circuit B!
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, sim.frames().get(1).circuitResults().get(1).status());
    }

    @Test
    void t2SurgePulseAndAutoInsulatingHop_withBallastNoExtraEnergyCost() {
        // Three 12-cell rows with 0 / 1 / 2 ballasts -> resistances 24 / 28 / 32, energy cost ALL 12!
        // Peak power = 12/t -> verifies ballast adds ZERO energy cost, and T2 crystal insulates each row after forming!
        Board board = new Board(1, 18, 9)
                .addCircuit(0, 60, 0, 12, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                // Short ignition gap at z=1: (1,1)->(4,1), L=2
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1, 1, 1, 1)))
                // 3 rows of L=12 at z=3, 5, 7
                .setBlock(2, 0, 3, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 3, StaticBlock.neg(ArcDirection.W))
                .setBlock(8, 0, 3, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                .setBlock(2, 0, 5, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 5, StaticBlock.neg(ArcDirection.W))
                .setBlock(4, 0, 5, StaticBlock.ballast())
                .setBlock(8, 0, 5, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                .setBlock(2, 0, 7, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 7, StaticBlock.neg(ArcDirection.W))
                .setBlock(4, 0, 7, StaticBlock.ballast()).setBlock(5, 0, 7, StaticBlock.ballast())
                .setBlock(8, 0, 7, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 8}, new int[]{16, 0, 8}, new int[]{16, 0, 1}, new int[]{4, 0, 1})
                .wirePath(new int[]{0, 0, 3}, new int[]{2, 0, 3})
                .wirePath(new int[]{0, 0, 5}, new int[]{2, 0, 5})
                .wirePath(new int[]{0, 0, 7}, new int[]{2, 0, 7})
                .wirePath(new int[]{15, 0, 3}, new int[]{16, 0, 3})
                .wirePath(new int[]{15, 0, 5}, new int[]{16, 0, 5})
                .wirePath(new int[]{15, 0, 7}, new int[]{16, 0, 7});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 5);
        // t=0: ignite (L=2, age=0, cost=2)
        // t=1: row z=3 (L=12, age=1 surge 1/4, cost=12) -> forms crystal #1, insulates row 1
        // t=2: row z=5 (L=12, age=2 surge 2/4, cost=12) -> forms crystal #2, insulates row 2
        // t=3: row z=7 (L=12, age=3 surge 3/4, cost=12) -> forms crystal #3, insulates row 3
        assertEquals(3, sim.frames().get(3).totalOutput(ArcBuiltinRules.T2_CRYSTAL));
        assertEquals(38, sim.frames().get(3).totalEnergySpent()); // 2 + 12 + 12 + 12 = 38!
        assertEquals(12, sim.frames().get(3).peakPower());
    }

    @Test
    void t2SurgeWindowExpiredAtAge5_doesNotFormCrystal() {
        ArcTransitionOutcome atIgnition = ArcRecipeEvaluator.evaluate(
                ArcBuiltinRules.T2_CRYSTAL, ArcBlankState.COLD,
                List.of(new ArcHit(0, ArcAxis.X, 12, 0, false, 0)), 3);
        assertEquals(ArcTransitionOutcome.Kind.UNCHANGED, atIgnition.kind());
        assertEquals(ArcTransitionOutcome.DiagnosticCode.SURGE_NEEDED_IGNITION, atIgnition.diagnostic());

        ArcTransitionOutcome atAge4 = ArcRecipeEvaluator.evaluate(
                ArcBuiltinRules.T2_CRYSTAL, ArcBlankState.COLD,
                List.of(new ArcHit(0, ArcAxis.X, 12, 4, true, 4)), 3);
        assertEquals(ArcTransitionOutcome.Kind.FORMED_PRODUCT, atAge4.kind());

        ArcTransitionOutcome atAge5 = ArcRecipeEvaluator.evaluate(
                ArcBuiltinRules.T2_CRYSTAL, ArcBlankState.COLD,
                List.of(new ArcHit(0, ArcAxis.X, 12, 5, false, 5)), 3);
        assertEquals(ArcTransitionOutcome.Kind.UNCHANGED, atAge5.kind());
        assertEquals(ArcTransitionOutcome.DiagnosticCode.SURGE_EXPIRED, atAge5.diagnostic());
    }

    @Test
    void equalResistanceTieExceedingPeakPower_extinguishesWholeGroupDeterministically() {
        // Two identical L=12 rows (R=24 each), total cost 24 > maxPower 16 -> entire group extinguishes!
        Board board = new Board(1, 18, 8)
                .addCircuit(0, 60, 0, 16, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1)))
                .setBlock(2, 0, 3, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 3, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 5, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 5, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 7}, new int[]{16, 0, 7}, new int[]{16, 0, 1}, new int[]{4, 0, 1})
                .wirePath(new int[]{0, 0, 3}, new int[]{2, 0, 3}).wirePath(new int[]{15, 0, 3}, new int[]{16, 0, 3})
                .wirePath(new int[]{0, 0, 5}, new int[]{2, 0, 5}).wirePath(new int[]{15, 0, 5}, new int[]{16, 0, 5});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 2);
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, sim.frames().get(0).circuitResults().get(0).status());
        ArcRouteSelector.SelectionResult r1 = sim.frames().get(1).circuitResults().get(0);
        assertEquals(ArcRouteSelector.CircuitStatus.INSUFFICIENT_POWER, r1.status());
        assertEquals(24, r1.detailRequired());
        assertEquals(16, r1.detailLimit());
        assertTrue(r1.firedPaths().isEmpty());
        assertFalse(r1.nextActive());
    }

    @Test
    void l05SingleArcSelfIntersection_formsT3PhaseCoreUnder16PowerCap() {
        // P-loop with 3 prisms: pos(3,4) E -> (7,4) core -> (9,4) '\' -> S to (9,7) '/' -> W to (7,7) '\' -> N through (7,4) -> (7,2) neg S
        // Steps: (4,4),(5,4),(6,4),(7,4)[X],(8,4),(9,4)[\],(9,5),(9,6),(9,7)[/],(8,7),(7,7)[\],(7,6),(7,5),(7,4)[Z],(7,3) -> L=15 >= 12!
        Board board = new Board(1, 14, 10)
                .addCircuit(0, 40, 0, 16, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1)))
                .setBlock(3, 0, 4, StaticBlock.pos(ArcDirection.E))
                .setBlock(7, 0, 4, StaticBlock.blank(ArcBuiltinRules.T3_CORE))
                .setBlock(9, 0, 4, StaticBlock.prism(ArcPrismKind.BACKSLASH))
                .setBlock(9, 0, 7, StaticBlock.prism(ArcPrismKind.SLASH))
                .setBlock(7, 0, 7, StaticBlock.prism(ArcPrismKind.BACKSLASH))
                .setBlock(7, 0, 2, StaticBlock.neg(ArcDirection.S))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 4}, new int[]{3, 0, 4})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 9}, new int[]{11, 0, 9}, new int[]{11, 0, 1}, new int[]{4, 0, 1})
                .wirePath(new int[]{7, 0, 1}, new int[]{7, 0, 2});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 2);
        Frame f1 = sim.frames().get(1);
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, f1.circuitResults().get(0).status());
        assertEquals(15, f1.circuitResults().get(0).totalCost());
        assertEquals(1, f1.totalOutput(ArcBuiltinRules.T3_CORE));
    }

    @Test
    void raySafetyGuardrails_maxBounces_maxSteps_prismSide_negDiagnostics() {
        // 1. Exceeding MAX_PRISM_BOUNCES (6) -> MAX_PRISM_BOUNCES on the 7th prism
        Board bounceBoard = new Board(1, 14, 10)
                .addCircuit(0, 40, 0, 40, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(3, 0, 1, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #1 E->S
                .setBlock(3, 0, 3, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #2 S->E
                .setBlock(5, 0, 3, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #3 E->S
                .setBlock(5, 0, 5, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #4 S->E
                .setBlock(7, 0, 5, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #5 E->S
                .setBlock(7, 0, 7, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #6 S->E
                .setBlock(9, 0, 7, StaticBlock.prism(ArcPrismKind.BACKSLASH)) // #7 -> blocked!
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1});

        DynamicItem[][][] bItems = new DynamicItem[1][10][14];
        boolean[][][] bIon = new boolean[1][10][14];
        Object[][][] bPis = new Object[1][10][14];
        var bConn = ArcBoardSimulator.solveConnectivity(bounceBoard, bItems);
        var bRay = ArcBoardSimulator.traceRay3D(bounceBoard, 1, 0, 1, ArcDirection.E, 0, bItems, bIon, bPis, bConn.owner(), 0);
        assertFalse(bRay.valid());
        assertEquals(ArcBlockReason.MAX_PRISM_BOUNCES, bRay.blockReason());

        // 2. Exceeding MAX_RAY_STEPS (32)
        Board longBoard = new Board(1, 40, 3)
                .addCircuit(0, 40, 0, 40, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(36, 0, 1, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 0}, new int[]{36, 0, 0}, new int[]{36, 0, 1});
        DynamicItem[][][] lItems = new DynamicItem[1][3][40];
        boolean[][][] lIon = new boolean[1][3][40];
        Object[][][] lPis = new Object[1][3][40];
        var lConn = ArcBoardSimulator.solveConnectivity(longBoard, lItems);
        var lRay = ArcBoardSimulator.traceRay3D(longBoard, 1, 0, 1, ArcDirection.E, 0, lItems, lIon, lPis, lConn.owner(), 0);
        assertFalse(lRay.valid());
        assertEquals(ArcBlockReason.MAX_RAY_STEPS, lRay.blockReason());
        longBoard.setBlock(33, 0, 1, StaticBlock.neg(ArcDirection.W));
        lConn = ArcBoardSimulator.solveConnectivity(longBoard, lItems);
        var lastStep = ArcBoardSimulator.traceRay3D(longBoard, 1, 0, 1, ArcDirection.E, 0,
                lItems, lIon, lPis, lConn.owner(), 0);
        assertTrue(lastStep.valid());
        assertEquals(31, lastStep.cost());

        // 3. Perpendicular prism side hit (E hitting ZU prism in ZY plane)
        Board sideBoard = new Board(1, 6, 3)
                .addCircuit(0, 20, 0, 20, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(3, 0, 1, StaticBlock.prism(ArcPrismKind.ZU));
        DynamicItem[][][] sItems = new DynamicItem[1][3][6];
        boolean[][][] sIon = new boolean[1][3][6];
        Object[][][] sPis = new Object[1][3][6];
        var sConn = ArcBoardSimulator.solveConnectivity(sideBoard, sItems);
        var sRay = ArcBoardSimulator.traceRay3D(sideBoard, 1, 0, 1, ArcDirection.E, 0, sItems, sIon, sPis, sConn.owner(), 0);
        assertFalse(sRay.valid());
        assertEquals(ArcBlockReason.PRISM_SIDE_BLOCKED, sRay.blockReason());

        // 4. Zero-length gap (adjacent pos & neg)
        Board zeroBoard = new Board(1, 5, 3)
                .addCircuit(0, 20, 0, 20, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(2, 0, 1, StaticBlock.neg(ArcDirection.W));
        DynamicItem[][][] zItems = new DynamicItem[1][3][5];
        boolean[][][] zIon = new boolean[1][3][5];
        Object[][][] zPis = new Object[1][3][5];
        var zConn = ArcBoardSimulator.solveConnectivity(zeroBoard, zItems);
        var zRay = ArcBoardSimulator.traceRay3D(zeroBoard, 1, 0, 1, ArcDirection.E, 0, zItems, zIon, zPis, zConn.owner(), 0);
        assertFalse(zRay.valid());
        assertEquals(ArcBlockReason.ZERO_LENGTH_GAP, zRay.blockReason());
    }

    @Test
    void l06CrossSpark_and_l10AndGate3D() {
        // Exact L10 3-layer AND gate from arc-lab.html (par: T=2, E=44, peak=36)
        Board board = new Board(3, 18, 13)
                .addCircuit(0, 4, 0, 3, ArcSchedule.onceBits(1, 0, 0, 0, 0))
                .addCircuit(1, 4, 0, 3, ArcSchedule.onceBits(1, 0, 0, 0, 0))
                .addCircuit(2, 48, 0, 36, ArcSchedule.always())
                .setBlock(1, 0, 2, StaticBlock.generator(0))
                .setBlock(1, 2, 4, StaticBlock.generator(1))
                .setBlock(16, 1, 1, StaticBlock.generator(2))
                // C's 4-cell cold gap at x=7, z=2..5
                .setBlock(7, 1, 1, StaticBlock.pos(ArcDirection.S))
                .setBlock(7, 1, 6, StaticBlock.neg(ArcDirection.N))
                .wirePath(new int[]{16, 1, 1}, new int[]{16, 1, 0}, new int[]{7, 1, 0}, new int[]{7, 1, 1})
                .wirePath(new int[]{16, 1, 1}, new int[]{16, 1, 12}, new int[]{1, 1, 12}, new int[]{1, 1, 7})
                .wirePath(new int[]{16, 1, 6}, new int[]{7, 1, 6})
                // A crosses (7,1,2)
                .setBlock(5, 1, 2, StaticBlock.pos(ArcDirection.E))
                .setBlock(8, 1, 2, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{1, 0, 2}, new int[]{5, 0, 2}, new int[]{5, 1, 2})
                .wirePath(new int[]{5, 0, 2}, new int[]{8, 0, 2}, new int[]{8, 1, 2})
                // B crosses (7,1,4)
                .setBlock(5, 1, 4, StaticBlock.pos(ArcDirection.E))
                .setBlock(8, 1, 4, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{1, 2, 4}, new int[]{5, 2, 4}, new int[]{5, 1, 4})
                .wirePath(new int[]{5, 2, 4}, new int[]{8, 2, 4}, new int[]{8, 1, 4})
                // The breaker closes at t=2
                .setBlock(7, 1, 3, StaticBlock.breaker(ArcSchedule.onceBits(0, 0, 1, 1, 1)));

        for (int z : new int[]{7, 9, 11}) {
            board.setBlock(2, 1, z, StaticBlock.pos(ArcDirection.E))
                    .setBlock(15, 1, z, StaticBlock.neg(ArcDirection.W))
                    .setBlock(8, 1, z, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                    .wirePath(new int[]{1, 1, z}, new int[]{2, 1, z})
                    .wirePath(new int[]{15, 1, z}, new int[]{16, 1, z});
        }

        SimulationResult sim = ArcBoardSimulator.simulate(board, 4);
        // t=0: A and B fire (2+2=4), C fails cold ignition (coldGap=4)
        assertEquals(ArcRouteSelector.CircuitStatus.COLD_GAP_TOO_WIDE, sim.frames().get(0).circuitResults().get(2).status());
        // t=1: C's 4-cell gap now has coldGap=2 -> spark-triggered!
        assertTrue(sim.frames().get(1).circuitResults().get(2).sparkTriggered());
        // t=2: C fires 3x12 simultaneously -> 3 crystals, total E=44, peak=36!
        assertEquals(3, sim.frames().get(2).totalOutput(ArcBuiltinRules.T2_CRYSTAL));
        assertEquals(44, sim.frames().get(2).totalEnergySpent());
        assertEquals(36, sim.frames().get(2).peakPower());
    }

    @Test
    void l07ThermalHysteresisLatch_and_sameTickHarvestRefillStream() {
        // 8-cell cold bypass (R=16) opens at t=2, but 12-cell hot channel (R=12) stays latched while collector+feeder stream crystals!
        Board board = new Board(1, 16, 9)
                .addCircuit(0, 80, 0, 14, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                // Short ignition gap L=2 at z=1
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1, 1, 1, 1, 1)))
                // 8-cell cold bypass at z=3 (blocked ONLY at t=1, open from t=2 onward!)
                .setBlock(2, 0, 3, StaticBlock.pos(ArcDirection.E))
                .setBlock(11, 0, 3, StaticBlock.neg(ArcDirection.W))
                .setBlock(5, 0, 3, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 0, 0, 0, 0, 0)))
                // 12-cell main channel at z=6 with blank + same-tick collector & feeder at t=2,3,4,5
                .setBlock(1, 0, 6, StaticBlock.pos(ArcDirection.E))
                .setBlock(14, 0, 6, StaticBlock.neg(ArcDirection.W))
                .setBlock(7, 0, 6, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                .setCollector(7, 0, 6, ArcSchedule.onceBits(0, 0, 1, 1, 1, 1, 1))
                .setFeeder(7, 0, 6, ArcBuiltinRules.T2_CRYSTAL, ArcSchedule.onceBits(0, 0, 1, 1, 1, 1, 1))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 8}, new int[]{15, 0, 8}, new int[]{15, 0, 1}, new int[]{4, 0, 1})
                .wirePath(new int[]{0, 0, 3}, new int[]{2, 0, 3}).wirePath(new int[]{11, 0, 3}, new int[]{15, 0, 3})
                .wirePath(new int[]{0, 0, 6}, new int[]{1, 0, 6}).wirePath(new int[]{14, 0, 6}, new int[]{15, 0, 6});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 6);
        // t=1..4 are age 1..4 (all 4 surge ticks!), each forms a crystal while staying latched on hot L=12 over cold L=8!
        assertTrue(sim.frames().get(2).circuitResults().get(0).hysteresisLatched());
        assertEquals(4, sim.frames().get(5).harvested().getOrDefault(ArcBuiltinRules.T2_CRYSTAL, 0));
    }

    @Test
    void l08T3CatalystPermanentIonizationAura_wakesCircuitBAcrossLayer() {
        // Y=0 burns T3 core at (6,0,4) -> persists after A turns off -> permanently ionizes (6,1,4) above it -> wakes B's 3-cell gap!
        Board board = new Board(2, 16, 11)
                .addCircuit(0, 32, 0, 28, ArcSchedule.onceBits(1, 1, 0, 0, 0))
                .addCircuit(1, 32, 0, 16, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 0, 0, 0)))
                // A forms T3 core at (6,0,4) using orthogonal X (L=12) + Z (L=12, via prism) or direct orthogonal pair
                .setBlock(1, 0, 4, StaticBlock.pos(ArcDirection.E)).setBlock(14, 0, 4, StaticBlock.neg(ArcDirection.W))
                .setBlock(6, 0, 4, StaticBlock.blank(ArcBuiltinRules.T3_CORE))
                // Z-axis L=12 crossing (6,0,4): (6,0,2) S -> (6,0,8) '\' -> (13,0,8) neg W: 6+6 = 12 (R=24, matches X L=12 R=24)!
                .setBlock(6, 0, 2, StaticBlock.pos(ArcDirection.S))
                .setBlock(6, 0, 8, StaticBlock.prism(ArcPrismKind.BACKSLASH))
                .setBlock(13, 0, 8, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 10}, new int[]{15, 0, 10}, new int[]{15, 0, 1}, new int[]{4, 0, 1})
                .wirePath(new int[]{0, 0, 4}, new int[]{1, 0, 4}).wirePath(new int[]{14, 0, 4}, new int[]{15, 0, 4})
                .wirePath(new int[]{6, 0, 1}, new int[]{6, 0, 2}).wirePath(new int[]{13, 0, 8}, new int[]{15, 0, 8})
                // Y=1 Circuit B: 3-cell gap (4,1,4)->(8,1,4), coldGap=3 normally, drops to 2 once (6,0,4) becomes T3 core!
                // Keep B's wiring away from x=0 / z=1 / x=15 so Y=0 and Y=1 wires never touch vertically!
                .setBlock(2, 1, 6, StaticBlock.generator(1))
                .setBlock(4, 1, 4, StaticBlock.pos(ArcDirection.E))
                .setBlock(8, 1, 4, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{2, 1, 6}, new int[]{4, 1, 6}, new int[]{4, 1, 4})
                .wirePath(new int[]{2, 1, 6}, new int[]{8, 1, 6}, new int[]{8, 1, 4});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 4);
        assertEquals(ArcRouteSelector.CircuitStatus.COLD_GAP_TOO_WIDE, sim.frames().get(1).circuitResults().get(1).status());
        assertEquals(1, sim.frames().get(1).totalOutput(ArcBuiltinRules.T3_CORE));
        // At t=2, A is OFF, yet B cold-ignites permanently thanks to T3 catalyst aura!
        assertEquals(ArcRouteSelector.CircuitStatus.REDSTONE_OFF, sim.frames().get(2).circuitResults().get(0).status());
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, sim.frames().get(2).circuitResults().get(1).status());
        assertTrue(sim.frames().get(2).circuitResults().get(1).sparkTriggered());
    }

    @Test
    void l09T4StateAsOptics_selfRefractsWithoutBuiltInPrisms() {
        // Exact L09 from arc-lab.html (par: T=4, E=38, peak=12, noScorched=true)
        Board board = new Board(1, 16, 15)
                .addCircuit(0, 48, 0, 12, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(7, 0, 8, StaticBlock.blank(ArcBuiltinRules.T4_FIRMAMENT_ARC))
                .setBlock(10, 0, 8, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1, 1, 1, 1, 1)))
                .setBlock(5, 0, 8, StaticBlock.pos(ArcDirection.E))
                .setBlock(12, 0, 8, StaticBlock.neg(ArcDirection.W))
                .setBlock(6, 0, 8, StaticBlock.breaker(ArcSchedule.onceBits(0, 0, 0, 1, 1, 1, 1)))
                .setBlock(7, 0, 0, StaticBlock.pos(ArcDirection.S))
                .setBlock(7, 0, 13, StaticBlock.neg(ArcDirection.N))
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 0}, new int[]{7, 0, 0})
                .wirePath(new int[]{4, 0, 0}, new int[]{4, 0, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 14}, new int[]{14, 0, 14}, new int[]{14, 0, 8}, new int[]{12, 0, 8})
                .wirePath(new int[]{0, 0, 8}, new int[]{5, 0, 8})
                .wirePath(new int[]{7, 0, 14}, new int[]{7, 0, 13});

        SimulationResult sim = ArcBoardSimulator.simulate(board, 6);
        assertEquals(0, sim.totalScorched());
        // t=3: T4 Firmament Arc Core locks along Z axis -> polarizes into BACKSLASH ('\') prism
        DynamicItem resItem = sim.frames().get(3).items()[0][8][7];
        assertEquals(ItemKind.PRODUCT, resItem.kind());
        assertEquals(ArcPrismKind.BACKSLASH, resItem.productPrismKind());
        // t=4: Z-axis arc hits (7,8) '\' prism, reflects East into (12,8), L=12 surge 4/4 -> forms T2 crystal!
        assertEquals(1, sim.frames().get(4).totalOutput(ArcBuiltinRules.T2_CRYSTAL));
        assertEquals(38, sim.frames().get(4).totalEnergySpent());
        assertEquals(12, sim.frames().get(4).peakPower());
    }

    @Test
    void l15TernaryCascadeSteadyFactory_runsMultiCyclesWithoutScorchOrShort() {
        // Exact L15 P=6 3-layer factory from arc-lab.html (par: T=10 -> 2 alloy + 2 crystal + 2 core, E=94, peak=25)
        Board board = new Board(3, 18, 13)
                .addCircuit(0, 64, 10, 20, ArcSchedule.cycleBits(1, 1, 1, 1, 0, 0))
                .addCircuit(1, 48, 6, 16, ArcSchedule.cycleBits(1, 1, 1, 1, 0, 0))
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(12, 2, 1, StaticBlock.generator(1))
                // Circuit A
                .setBlock(1, 1, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(4, 1, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 1, 1, StaticBlock.breaker(ArcSchedule.cycleBits(0, 1, 1, 1, 0, 0)))
                // Alloy weld at (9,1,2)
                .setBlock(5, 1, 2, StaticBlock.pos(ArcDirection.E))
                .setBlock(12, 1, 2, StaticBlock.neg(ArcDirection.W))
                .setBlock(6, 1, 2, StaticBlock.breaker(ArcSchedule.cycleBits(0, 0, 1, 1, 0, 0)))
                .setBlock(9, 1, 2, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY))
                .setCollector(9, 1, 2, ArcSchedule.cycleBits(0, 0, 0, 0, 1, 0))
                .setFeeder(9, 1, 2, ArcBuiltinRules.T1_ALLOY, ArcSchedule.cycleBits(0, 0, 0, 0, 1, 0))
                // Crystal auto-insulator at (6,1,6)
                .setBlock(2, 1, 6, StaticBlock.pos(ArcDirection.E))
                .setBlock(15, 1, 6, StaticBlock.neg(ArcDirection.W))
                .setBlock(6, 1, 6, StaticBlock.blank(ArcBuiltinRules.T2_CRYSTAL))
                .setCollector(6, 1, 6, ArcSchedule.cycleBits(0, 0, 0, 0, 1, 0))
                .setFeeder(6, 1, 6, ArcBuiltinRules.T2_CRYSTAL, ArcSchedule.cycleBits(0, 0, 0, 0, 1, 0))
                // Core at (11,1,9)
                .setBlock(1, 1, 9, StaticBlock.pos(ArcDirection.E))
                .setBlock(15, 1, 9, StaticBlock.neg(ArcDirection.W))
                .setBlock(11, 1, 9, StaticBlock.blank(ArcBuiltinRules.T3_CORE))
                .setCollector(11, 1, 9, ArcSchedule.cycleBits(0, 0, 0, 0, 1, 0))
                .setFeeder(11, 1, 9, ArcBuiltinRules.T3_CORE, ArcSchedule.cycleBits(0, 0, 0, 0, 1, 0))
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 0}, new int[]{15, 0, 0}, new int[]{15, 0, 9}, new int[]{15, 1, 9})
                .wirePath(new int[]{0, 0, 1}, new int[]{1, 0, 1}, new int[]{1, 1, 1})
                .wirePath(new int[]{4, 0, 0}, new int[]{4, 0, 1}, new int[]{4, 1, 1})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 9}, new int[]{1, 0, 9}, new int[]{1, 1, 9})
                .wirePath(new int[]{0, 0, 2}, new int[]{5, 0, 2}, new int[]{5, 1, 2})
                .wirePath(new int[]{15, 0, 2}, new int[]{12, 0, 2}, new int[]{12, 1, 2})
                .wirePath(new int[]{0, 0, 6}, new int[]{2, 0, 6}, new int[]{2, 1, 6})
                .wirePath(new int[]{15, 0, 6}, new int[]{15, 1, 6})
                // Circuit B
                .wirePath(new int[]{12, 2, 1}, new int[]{9, 2, 1}, new int[]{9, 2, 2})
                .setBlock(7, 0, 5, StaticBlock.pos(ArcDirection.E))
                .setBlock(10, 0, 5, StaticBlock.neg(ArcDirection.W))
                .setBlock(8, 0, 5, StaticBlock.breaker(ArcSchedule.cycleBits(0, 0, 0, 1, 0, 0)))
                .setBlock(11, 1, 5, StaticBlock.pos(ArcDirection.S))
                .setBlock(11, 1, 12, StaticBlock.prism(ArcPrismKind.SLASH))
                .setBlock(5, 1, 12, StaticBlock.neg(ArcDirection.E))
                .wirePath(new int[]{9, 0, 2}, new int[]{9, 0, 4}, new int[]{7, 0, 4}, new int[]{7, 0, 5})
                .wirePath(new int[]{9, 0, 4}, new int[]{11, 0, 4}, new int[]{11, 0, 5}, new int[]{11, 1, 5})
                .wirePath(new int[]{10, 0, 4}, new int[]{10, 0, 5})
                .wirePath(new int[]{7, 0, 5}, new int[]{5, 0, 5}, new int[]{5, 0, 12}, new int[]{5, 1, 12});

        // Run 5 full cycles (30 ticks) to prove infinite steady-state operation!
        SimulationResult sim = ArcBoardSimulator.simulate(board, 30);
        assertEquals(0, sim.totalScorched());
        for (Frame f : sim.frames()) {
            assertTrue(f.shortedCircuits().isEmpty(), "Unexpected short at tick " + f.tick());
        }

        // Exact parity at T=10 (arc-lab.html par: T=10, E=94, peak=25)
        Frame f10 = sim.frames().get(10);
        assertEquals(2, f10.harvested().getOrDefault(ArcBuiltinRules.T1_ALLOY, 0));
        assertEquals(2, f10.harvested().getOrDefault(ArcBuiltinRules.T2_CRYSTAL, 0));
        assertEquals(2, f10.harvested().getOrDefault(ArcBuiltinRules.T3_CORE, 0));
        assertEquals(94, f10.totalEnergySpent());
        assertEquals(25, f10.peakPower());

        // Steady state after 5 cycles (t=28 harvests cycle 5): 5+5+5
        Frame f28 = sim.frames().get(28);
        assertEquals(5, f28.harvested().getOrDefault(ArcBuiltinRules.T1_ALLOY, 0));
        assertEquals(5, f28.harvested().getOrDefault(ArcBuiltinRules.T2_CRYSTAL, 0));
        assertEquals(5, f28.harvested().getOrDefault(ArcBuiltinRules.T3_CORE, 0));
    }

    @Test
    void onlyBreakdownPathBypassesColdFilter() {
        Board board = new Board(1, 12, 7)
                .addCircuit(0, 80, 0, 24, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(5, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(1, 0, 4, StaticBlock.breakdown(ArcDirection.E))
                .setBlock(8, 0, 4, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{0,0,1}, new int[]{0,0,4})
                .wirePath(new int[]{0,0,1}, new int[]{0,0,0}, new int[]{8,0,0}, new int[]{8,0,4});
        var frames = ArcBoardSimulator.simulate(board, 1).frames();
        var first = frames.get(0).circuitResults().get(0);
        assertEquals(6, first.totalCost());
        assertEquals(6, first.firedPaths().get(0).coldGapCount());
        assertFalse(first.surge());
        assertEquals(0, first.age());
        assertEquals(2, frames.get(frames.size() - 1).firedPaths().size());
        assertEquals(9, frames.get(frames.size() - 1).tickPower());
    }

    @Test
    void t5Simultaneous3DLockSteadyLine() {
        Board board = new Board(15, 16, 16)
                .addCircuit(0, 80, 12, 24, ArcSchedule.cycleBits(1, 1, 1, 0, 0))
                .setBlock(0, 0, 0, StaticBlock.generator(0))
                .setBlock(1, 0, 0, StaticBlock.matrix())
                .setBlock(5, 6, 6, StaticBlock.breakdown(ArcDirection.E))
                .setBlock(10, 6, 6, StaticBlock.neg(ArcDirection.W))
                .setBlock(8, 6, 6, StaticBlock.deflector(ArcPrismKind.BACKSLASH, ArcSchedule.cycleBits(0, 0, 1, 0, 0)))
                .setBlock(7, 6, 6, StaticBlock.blank(T5))
                .setCollector(7, 6, 6, ArcSchedule.cycleBits(0, 0, 0, 1, 0))
                .setFeeder(7, 6, 6, T5, ArcSchedule.cycleBits(0, 0, 0, 0, 1))
                .setBlock(7, 6, 1, StaticBlock.pos(ArcDirection.S))
                .setBlock(7, 6, 14, StaticBlock.neg(ArcDirection.N))
                .setBlock(7, 1, 6, StaticBlock.pos(ArcDirection.U))
                .setBlock(7, 14, 6, StaticBlock.neg(ArcDirection.D))
                .setBlock(8, 6, 12, StaticBlock.prism(ArcPrismKind.BACKSLASH))
                .setBlock(13, 6, 12, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{0,0,0}, new int[]{0,0,6}, new int[]{0,6,6}, new int[]{5,6,6})
                .wirePath(new int[]{0,0,0}, new int[]{13,0,0}, new int[]{13,0,12}, new int[]{13,6,12})
                .wirePath(new int[]{13,0,6}, new int[]{10,0,6}, new int[]{10,6,6})
                .wirePath(new int[]{7,0,0}, new int[]{7,0,14}, new int[]{7,6,14})
                .wirePath(new int[]{7,0,1}, new int[]{7,6,1})
                .wirePath(new int[]{0,6,6}, new int[]{0,14,6}, new int[]{7,14,6});
        SimulationResult sim = ArcBoardSimulator.simulate(board, 9);
        assertEquals(0, sim.totalScorched());
        assertEquals(2, sim.lastFrame().harvested().getOrDefault(T5, 0));
        assertEquals(90, sim.totalEnergySpent());
        assertEquals(37, sim.peakPower());
    }

    @Test
    void customRecipeCanStillAccumulateAxes() {
        ArcBlankState s = ArcBlankState.COLD;
        s = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(new ArcHit(0, ArcAxis.X, 6, 1, true, 1)), 3).nextState();
        assertEquals(1, s.heat());
        s = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(new ArcHit(0, ArcAxis.X, 6, 2, true, 2)), 3).nextState();
        assertEquals(2, s.heat());
        // Wait 2 idle ticks (within maxHold=2)
        s = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(), 3).nextState();
        assertEquals(1, s.idleTicks());
        s = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(), 3).nextState();
        assertEquals(2, s.idleTicks());
        // Lock X -> refreshes idleTicks to 0!
        var accX = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(new ArcHit(0, ArcAxis.X, 12, 3, true, 5)), 3);
        assertEquals(ArcTransitionOutcome.Kind.EXCITED_AXIS_ACCUMULATED, accX.kind());
        assertEquals(0, accX.nextState().idleTicks());
        assertEquals(ArcAxis.X.bit(), accX.nextState().lockedAxesMask());
        // Wait 2 idle ticks again, lock Y -> refreshes idleTicks to 0
        s = ArcRecipeEvaluator.evaluate(STEPPED, accX.nextState(), List.of(), 3).nextState();
        s = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(), 3).nextState();
        var accY = ArcRecipeEvaluator.evaluate(STEPPED, s, List.of(new ArcHit(1, ArcAxis.Y, 12, 1, true, 8)), 3);
        assertEquals(ArcTransitionOutcome.Kind.EXCITED_AXIS_ACCUMULATED, accY.kind());
        assertEquals(ArcAxis.X.bit() | ArcAxis.Y.bit(), accY.nextState().lockedAxesMask());
        // Lock Z -> formed via stepped axes!
        var formed = ArcRecipeEvaluator.evaluate(STEPPED, accY.nextState(), List.of(new ArcHit(2, ArcAxis.Z, 12, 1, true, 9)), 3);
        assertEquals(ArcTransitionOutcome.Kind.FORMED_PRODUCT, formed.kind());
        assertEquals(ArcTransitionOutcome.DiagnosticCode.FORMED_STEPPED_AXES, formed.diagnostic());

        // Exceeding hold window (3rd idle tick) safely resets heat AND lockedAxes without scorching!
        ArcBlankState held = accY.nextState();
        held = ArcRecipeEvaluator.evaluate(STEPPED, held, List.of(), 3).nextState();
        held = ArcRecipeEvaluator.evaluate(STEPPED, held, List.of(), 3).nextState();
        var cooled = ArcRecipeEvaluator.evaluate(STEPPED, held, List.of(), 3);
        assertEquals(ArcTransitionOutcome.Kind.COOLED_RESET, cooled.kind());
        assertTrue(cooled.nextState().isCold());

        // Cold scorch guard: unpreheated blank hit by L>=12 OR multi-axis immediately scorches
        var scorchLong = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T5_CELESTIAL, ArcBlankState.COLD,
                List.of(new ArcHit(0, ArcAxis.X, 12, 1, true, 1)), 3);
        assertEquals(ArcTransitionOutcome.Kind.SCORCHED, scorchLong.kind());
        var scorchMulti = ArcRecipeEvaluator.evaluate(ArcBuiltinRules.T4_FIRMAMENT_ARC, new ArcBlankState(new ArcProgress("cold", 2, 1, 0, java.util.Map.of()), 1, 0, ""),
                List.of(new ArcHit(0, ArcAxis.X, 6, 1, true, 1), new ArcHit(1, ArcAxis.Z, 6, 1, true, 1)), 3);
        assertEquals(ArcTransitionOutcome.Kind.SCORCHED, scorchMulti.kind());
    }

    @Test
    void downstreamTurnLocksT4OnOriginalAxisForTwentyEnergyAfterIgnition() {
        Board board = new Board(1, 9, 14)
                .addCircuit(0, 22, 0, 12, ArcSchedule.always())
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1, 1)))
                .setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(1, 0, 12, StaticBlock.pos(ArcDirection.E))
                .setBlock(3, 0, 12, StaticBlock.blank(ArcBuiltinRules.T4_FIRMAMENT_ARC))
                .setBlock(5, 0, 12, StaticBlock.deflector(ArcPrismKind.SLASH, ArcSchedule.onceBits(0, 0, 0, 1)))
                .setBlock(6, 0, 12, StaticBlock.neg(ArcDirection.W))
                .setBlock(5, 0, 3, StaticBlock.neg(ArcDirection.S))
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 12}, new int[]{1, 0, 12})
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 0}, new int[]{7, 0, 0}, new int[]{7, 0, 12})
                .wirePath(new int[]{4, 0, 0}, new int[]{4, 0, 1})
                .wirePath(new int[]{5, 0, 0}, new int[]{5, 0, 3});
        SimulationResult sim = ArcBoardSimulator.simulate(board, 3);
        assertEquals(22, sim.totalEnergySpent());
        assertEquals(ArcPrismKind.SLASH, sim.lastFrame().items()[0][12][3].productPrismKind());
        var turn = sim.lastFrame().circuitResults().get(0).firedPaths().get(0);
        assertEquals(12, turn.length());
        assertEquals(1, turn.steps().get(3).resistance());
        assertEquals(0, turn.steps().get(3).coldGap());
    }

    @Test
    void officialDevices_matrixBonus_shortProtection() {
        // Short protection + Discharge Matrix bonus
        Board shortBoard = new Board(1, 8, 5)
                .addCircuit(0, 20, 0, 12, ArcSchedule.always())
                .addCircuit(1, 20, 0, 12, ArcSchedule.always())
                .setBlock(1, 0, 2, StaticBlock.generator(0))
                .setBlock(3, 0, 2, StaticBlock.matrix())
                .setBlock(5, 0, 2, StaticBlock.generator(1))
                .wirePath(new int[]{1, 0, 2}, new int[]{5, 0, 2});

        SimulationResult shortSim = ArcBoardSimulator.simulate(shortBoard, 1);
        assertEquals(ArcRouteSelector.CircuitStatus.SHORTED, shortSim.frames().get(0).circuitResults().get(0).status());
        assertEquals(ArcRouteSelector.CircuitStatus.SHORTED, shortSim.frames().get(0).circuitResults().get(1).status());
        assertTrue(shortSim.frames().get(0).shortedCircuits().contains(0));
        assertTrue(shortSim.frames().get(0).shortedCircuits().contains(1));

        // Matrix adds +48/t peak power and +80 energy cap, NOT chargeRate
        Board matBoard = new Board(1, 18, 7)
                .addCircuit(0, 20, 5, 16, ArcSchedule.always()) // base E=20, P=16; +1 matrix -> E=100, P=64!
                .setBlock(0, 0, 1, StaticBlock.generator(0))
                .setBlock(0, 0, 2, StaticBlock.matrix())
                .setBlock(1, 0, 1, StaticBlock.pos(ArcDirection.E)).setBlock(4, 0, 1, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 1, StaticBlock.breaker(ArcSchedule.onceBits(0, 1, 1)))
                .setBlock(2, 0, 3, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 3, StaticBlock.neg(ArcDirection.W))
                .setBlock(2, 0, 5, StaticBlock.pos(ArcDirection.E)).setBlock(15, 0, 5, StaticBlock.neg(ArcDirection.W))
                .wirePath(new int[]{0, 0, 1}, new int[]{0, 0, 6}, new int[]{16, 0, 6}, new int[]{16, 0, 1}, new int[]{4, 0, 1})
                .wirePath(new int[]{0, 0, 3}, new int[]{2, 0, 3}).wirePath(new int[]{15, 0, 3}, new int[]{16, 0, 3})
                .wirePath(new int[]{0, 0, 5}, new int[]{2, 0, 5}).wirePath(new int[]{15, 0, 5}, new int[]{16, 0, 5});

        SimulationResult matSim = ArcBoardSimulator.simulate(matBoard, 2);
        // t=1 fires BOTH L=12 rows simultaneously (cost=24 <= 64 effMaxPower, <= 100 effMaxEnergy)!
        assertEquals(ArcRouteSelector.CircuitStatus.FIRING, matSim.frames().get(1).circuitResults().get(0).status());
        assertEquals(24, matSim.frames().get(1).circuitResults().get(0).totalCost());
        assertEquals(2, matSim.frames().get(1).circuitResults().get(0).firedPaths().size());
    }

    @Test
    void pistonBlockedByOccupiedCell_doesNotOverwriteBlockOrItem() {
        Board board = new Board(1, 6, 5)
                .addCircuit(0, 20, 0, 12, ArcSchedule.always())
                .setBlock(0, 0, 2, StaticBlock.generator(0))
                .setBlock(2, 0, 1, StaticBlock.pistonWall(ArcDirection.S, ArcSchedule.always()))
                .setBlock(2, 0, 2, StaticBlock.blank(ArcBuiltinRules.T1_ALLOY));

        SimulationResult sim = ArcBoardSimulator.simulate(board, 1);
        assertEquals(1, sim.frames().get(0).blockedPistons());
        assertNotNull(sim.frames().get(0).items()[0][2][2]);
        assertEquals(ItemKind.BLANK, sim.frames().get(0).items()[0][2][2].kind());
    }
}
