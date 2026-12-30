package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.*;
import org.junit.jupiter.api.Test;

import java.util.*;

import static com.moakiee.ae2lt.arc.ArcProgramCodecTest.parse;
import static org.junit.jupiter.api.Assertions.*;

class ArcMaterialsTest {
    @Test
    void flexibleColumnCannotStealFromRestrictedOne() {
        var p = parse("'output_block':'test:b','length_groups':[{'length':[4,4],'ingredients':[['iron_ingot'],[]]},[9]],"
                + "'ingredients':[['iron_ingot'],[]]");
        var x = new ArcHit(0, ArcAxis.X, 4, 0, false, 1, 1);
        var y = new ArcHit(0, ArcAxis.Y, 9, 0, false, 1, 2);
        var stock = new ArcMaterials(Map.of(1L, List.of(1L), 2L, List.of(2L)), (k, c) -> true);
        var plan = ArcMatcher.select(p, ArcProgress.START, List.of(x, y), stock);
        assertTrue(plan.ready());
        assertEquals(List.of(1L, 2L), plan.materials().stream().map(ArcMatchPlan.Assignment::position).toList());
        var shared = new ArcMaterials(Map.of(1L, List.of(1L), 2L, List.of(1L, 1L)), (k, c) -> true);
        assertNull(ArcMatcher.recheck(ArcProgress.START, List.of(x, y), plan, shared));
        assertFalse(ArcMatcher.select(p, ArcProgress.START, List.of(x, y), shared).ready());
    }

    @Test
    void equalLengthsCanOnlyDrawFromSelectedPaidPath() {
        var p = parse("'output_block':'test:b','length_groups':[[6]],'match':'contains','ingredients':[['iron_ingot'],[]]");
        var stock = new ArcMaterials(Map.of(2L, List.of(3L)), (k, c) -> true);
        var x = new ArcHit(0, ArcAxis.X, 6, 0, false, 1, 1);
        var y = new ArcHit(0, ArcAxis.X, 6, 0, false, 1, 2);
        assertEquals(List.of(y), ArcMatcher.select(p, ArcProgress.START, List.of(x, y), stock).hits());
        assertFalse(ArcMatcher.select(p, ArcProgress.START, List.of(x), stock).ready());
    }
}
