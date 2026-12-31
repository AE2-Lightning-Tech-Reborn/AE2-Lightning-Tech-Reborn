package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.moakiee.ae2lt.arc.ArcProgramCodecTest.machine;
import static com.moakiee.ae2lt.arc.engine.ArcAxis.*;
import static com.moakiee.ae2lt.arc.engine.ArcProgress.START;
import static org.junit.jupiter.api.Assertions.*;

class ArcMatcherTest {
    private static ArcHit hit(ArcAxis axis, int length) {
        return new ArcHit(length, axis, length, 1, true, 1);
    }

    private static ArcMatchPlan beat(ArcProgram p, ArcProgress state, ArcHit... hits) {
        return ArcMatcher.select(p, state, List.of(hits), ArcMatchPlan.Materials.EMPTY);
    }

    @Test
    void lengthsAndUnorderedAxes() {
        var p = machine("{'length_groups':[[8,8]],'next':'b'},{'length_groups':[[8]],'next':'c'}", "");
        assertFalse(beat(p, START, hit(X, 7)).ready());
        assertEquals("b", beat(p, START, hit(X, 8)).target());
        assertEquals("c", beat(p, START, hit(X, 9)).target());
        var three = machine("{'length_groups':[[8,8],[4,4],[9]],'match':'contains','next':'b'}", "");
        assertEquals("b", beat(three, START, hit(Y, 10), hit(Z, 14), hit(Z, 8), hit(X, 4)).target());
        assertFalse(beat(three, START, hit(Y, 10), hit(Y, 8), hit(X, 4)).ready());
    }

    @Test
    void minimumBeforeThresholdAndScoredBeforePriority() {
        var p = machine("{'length_groups':[[6,8,12],[8,12,14]],'min_mse':1,'max_mse':4,'next':'b'},"
                + "{'length_groups':[[1],[1]],'priority':10,'next':'c'}", "");
        assertEquals(ArcMatchPlan.Reason.PRECISION, beat(p, START, hit(X, 8), hit(Y, 12)).rejected().get(0));
        assertEquals("c", beat(p, START, hit(X, 9), hit(Y, 12)).target());
        assertEquals("b", beat(p, START, hit(X, 9), hit(Y, 11)).target());
        assertEquals("b", beat(p, START, hit(X, 10), hit(Y, 10)).target());
        assertEquals("c", beat(p, START, hit(X, 11), hit(Y, 12)).target());
        var tie = machine("{'length_groups':[[6,8,10]],'next':'b'},{'length_groups':[[6,8,10]],'priority':1,'next':'c'}", "");
        assertEquals("c", beat(tie, START, hit(X, 8)).target());
    }

    @Test
    void winnerSwitchIdleFallbackAndSelfLoop() {
        var p = machine("{'length_groups':[[8]],'ticks':2,'next':'a'},{'fallback':true,'ticks':2,'next':'b'},"
                + "{'idle':true,'ticks':2,'next':null}", "");
        var good = hit(X, 8);
        var first = beat(p, START, good).progress();
        var bad = beat(p, first, hit(X, 4));
        assertFalse(bad.ready());
        assertFalse(beat(p, bad.progress(), good).ready());
        var ready = beat(p, first, good);
        assertFalse(beat(p, ArcMatcher.advance(p, first, ready, "a"), good).ready());
        var idle = beat(p, beat(p, bad.progress()).progress());
        assertTrue(idle.ready());
        assertNull(idle.target());
        assertEquals(START, ArcMatcher.advance(p, first, idle, null));
    }

    @Test
    void independentHoldsAndExplicitZero() {
        String rules = "{'length_groups':[[12],[12],[12]],'axis_hold_ticks':2,'next':'b'},"
                + "{'length_groups':[[12],[12],[16]],'axis_hold_ticks':5,'next':'c'}";
        var p = machine(rules, "");
        var x = hit(X, 12);
        var s = beat(p, START, x).progress();
        assertEquals(2, s.holds().size());
        for (int i = 0; i < 3; i++) s = beat(p, s, x).progress();
        assertFalse(s.holds().containsKey(0));
        assertTrue(s.holds().containsKey(1));
        assertEquals("c", beat(p, s, hit(Y, 12), hit(Z, 16)).target());
        var zero = machine(rules, "'max_hold':0,");
        assertEquals(START, beat(zero, beat(zero, START, x).progress()).progress());
    }
}
