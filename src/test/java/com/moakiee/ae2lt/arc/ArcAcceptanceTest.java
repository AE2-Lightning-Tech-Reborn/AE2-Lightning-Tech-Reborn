package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.*;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static com.moakiee.ae2lt.arc.ArcProgramCodecTest.*;
import static com.moakiee.ae2lt.arc.engine.ArcAxis.*;
import static com.moakiee.ae2lt.arc.engine.ArcProgress.START;
import static org.junit.jupiter.api.Assertions.*;

class ArcAcceptanceTest {
    private static final ArcHit X12 = new ArcHit(1, X, 12, 1, true, 1);
    private static final ArcHit Y12 = new ArcHit(2, Y, 12, 1, true, 1);
    private static final ArcHit Z12 = new ArcHit(3, Z, 12, 1, true, 1);
    private static final ArcHit X8 = new ArcHit(1, X, 8, 1, true, 1);
    private static final String AXES = "{'length_groups':[[12],[12],[12]],'next':'b'";
    private static final String STEP = "'output_block':'test:b','length_groups':[[8]],";

    private static ArcMatchPlan beat(ArcProgram p, ArcProgress progress, ArcHit... hits) {
        return ArcMatcher.select(p, progress, List.of(hits), ArcMatchPlan.Materials.EMPTY);
    }

    @Test
    void simultaneousVersusStoredAndGraceWindows() {
        for (var option : List.of("", ",'axis_hold_ticks':0", ",'axis_hold_ticks':2")) {
            var p = machine(AXES + option + "}", "'max_hold':2,");
            var x = beat(p, START, X12).progress();
            var y = beat(p, x, Y12).progress();
            var z = beat(p, y, Z12);
            if (option.endsWith("2")) assertEquals("b", z.target());
            else assertEquals(START, z.progress());
        }
        for (int grace : List.of(0, 1, 2)) {
            var p = machine(AXES + ",'axis_hold_ticks':2}", grace == 2 ? "" : "'max_hold':" + grace + ",");
            var s = beat(p, START, X12).progress();
            for (int i = 0; i < grace; i++) {
                s = beat(p, s).progress();
                assertEquals(1, s.holds().size());
            }
            assertEquals(START, beat(p, s).progress());
        }
        var p = machine(AXES + ",'axis_hold_ticks':2}," + AXES + ",'axis_hold_ticks':5}", "");
        assertEquals(5, p.states().get("a").maxHold());
        var s = beat(p, START, X12).progress();
        for (int i = 1; i <= 5; i++) {
            s = beat(p, s).progress();
            assertEquals(i <= 2 ? 2 : 1, s.holds().size());
        }
        assertEquals(START, beat(p, s).progress());
        var repeat = machine(AXES + ",'axis_hold_ticks':2}", "'max_hold':4,");
        s = beat(repeat, START, X12).progress();
        for (int i = 1; i <= 3; i++) s = beat(repeat, s, X12).progress();
        assertTrue(s.holds().isEmpty());
        assertEquals(3, s.waiting());
        assertFalse(beat(repeat, s, Y12, Z12).ready());
    }

    @Test
    void historicalPathsAndWithdrawnMaterialsCannotPay() {
        var p = machine(AXES + ",'axis_hold_ticks':2,'ingredients':[['iron_ingot'],[]]}", "");
        var s = beat(p, START, X12).progress();
        var x = new ArcMaterials(Map.of(1L, List.of(42L)), (pos, column) -> true);
        var y = new ArcMaterials(Map.of(2L, List.of(42L)), (pos, column) -> true);
        assertFalse(ArcMatcher.select(p, s, List.of(Y12, Z12), x).ready());
        assertTrue(ArcMatcher.select(p, s, List.of(Y12, Z12), y).ready());
        var two = parse(STEP + "'ticks':2,'ingredients':[['iron_ingot'],[]]");
        var first = ArcMatcher.select(two, START, List.of(X8), x);
        assertFalse(first.ready());
        assertEquals(START, beat(two, first.progress(), X8).progress());
    }

    @Test
    void noWorsePairingCanRescueMinimumScore() {
        var p = machine("{'length_groups':[[8,8,12],[8,12,12]],'min_mse':1,'next':'b'}", "");
        var result = beat(p, START, X8, Y12);
        assertEquals(ArcMatchPlan.Reason.PRECISION, result.reason());
        assertFalse(result.ready());
        var exact = machine("{'length_groups':[[8,10,12]],'min_mse':4,'max_mse':4,'next':'b'}", "");
        assertTrue(beat(exact, START, X12).ready());
        assertFalse(beat(exact, START, new ArcHit(1, X, 11, 1, true, 1)).ready());
    }

    @Test
    void rejectsInvalidThresholdsHoldsAndMissingLengths() {
        for (var fields : List.of("'min_mse':-1", "'min_mse':2,'max_mse':1", "'max_mse':1")) {
            assertThrows(RuntimeException.class, () -> parse(STEP + fields));
        }
        for (var options : List.of("'axis_hold_ticks':-1", "'axis_hold_ticks':1.3",
                "'axis_hold_ticks':1,'on_commit':'test:hook'", "'axis_hold_ticks':1,'ticks':2")) {
            assertThrows(RuntimeException.class, () -> machine(AXES + "," + options + "}", ""));
        }
        for (var prefix : List.of("'idle':true", "'fallback':true", "'length_groups':[[1]]"))
            assertThrows(RuntimeException.class, () -> machine("{" + prefix + ",'axis_hold_ticks':1}", ""));
        assertThrows(RuntimeException.class, () -> parse("'output_block':'test:b'"));
    }

    @Test
    void columnsAlignFromEndRegardlessOfPathOrder() {
        String start = STEP + "'ingredients':[['iron_ingot','gold_ingot','diamond'],";
        var shortRow = parse(start + "['copper_ingot','diamond']]");
        var fullRow = parse(start + "['air','copper_ingot','diamond']]");
        assertEquals(shortRow.states(), fullRow.states());
        assertEquals(parse(start + "[]]").states(), parse(start + "['air','air','air']]").states());
        var items = Map.of(1L, "iron_ingot", 2L, "gold_ingot", 3L, "diamond");
        for (var path : List.of(List.of(1L, 2L, 3L), List.of(3L, 2L, 1L), List.of(2L, 1L, 3L))) {
            var stock = new ArcMaterials(Map.of(1L, path), (pos, col) -> items.get(pos).equals(col.input().getPath()));
            var plan = ArcMatcher.select(shortRow, START, List.of(X8), stock);
            assertEquals(List.of(1L, 2L, 3L), plan.materials().stream().map(ArcMatchPlan.Assignment::position).toList());
        }
        var repeated = new ArcMaterials(Map.of(1L, List.of(1L, 1L, 1L)), (pos, col) -> true);
        assertFalse(ArcMatcher.select(parse(STEP + "'ingredients':[['iron_ingot','iron_ingot'],[]]"),
                START, List.of(X8), repeated).ready());
    }

    @Test
    void resetAndFallbackRestartCounts() {
        for (var next : List.of("", ",'next':null")) {
            var p = machine("{'length_groups':[[8]],'ticks':3" + next + "}", "");
            var s = START;
            for (int i = 1; i <= 6; i++) {
                var plan = beat(p, s, X8);
                assertEquals(i % 3 == 0, plan.ready());
                s = ArcMatcher.advance(p, s, plan, plan.target());
                assertEquals(i % 3, s.count());
            }
        }
        var p = machine("{'length_groups':[[8,8]],'ticks':3},{'fallback':true,'ticks':3}", "");
        var s = START;
        for (var h : List.of(X12, X12, X8, X12)) {
            var plan = beat(p, s, h);
            assertFalse(plan.ready());
            s = plan.progress();
        }
        assertEquals(1, s.count());
    }
}
