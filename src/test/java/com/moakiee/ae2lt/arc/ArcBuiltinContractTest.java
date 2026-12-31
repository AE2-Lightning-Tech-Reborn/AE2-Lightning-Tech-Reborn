package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.engine.*;
import org.junit.jupiter.api.Test;

import java.util.List;

import static com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome.Kind.*;
import static org.junit.jupiter.api.Assertions.*;

class ArcBuiltinContractTest {
    private static final ArcHit WARM = new ArcHit(0, ArcAxis.X, 4, 0, false, 0);
    private static final ArcHit LONG = new ArcHit(0, ArcAxis.X, 12, 0, false, 0);
    private static final ArcHit Y = new ArcHit(1, ArcAxis.Y, 12, 1, true, 0);
    private static final ArcHit Z = new ArcHit(2, ArcAxis.Z, 12, 1, true, 0);

    @Test
    void normalFailureAndEmptyBeats() {
        for (var rule : ArcBuiltinRules.ALL) {
            var cold = ArcBlankState.COLD;
            assertTrue(ArcRecipeEvaluator.evaluate(rule, cold, List.of(), 3).nextState().isCold());
            assertTrue(ArcRecipeEvaluator.evaluate(rule, cold,
                    List.of(new ArcHit(0, ArcAxis.X, 3, 0, false, 0)), 3).nextState().isCold());
            if (rule == ArcBuiltinRules.T1_ALLOY) {
                assertEquals(FORMED_PRODUCT, ArcRecipeEvaluator.evaluate(rule, cold, List.of(WARM), 3).kind());
            } else if (rule == ArcBuiltinRules.T2_CRYSTAL || rule == ArcBuiltinRules.T3_CORE) {
                assertNotEquals(FORMED_PRODUCT, ArcRecipeEvaluator.evaluate(rule, cold, List.of(LONG), 3).kind());
                assertEquals(FORMED_PRODUCT, ArcRecipeEvaluator.evaluate(rule, cold, List.of(LONG, Y), 3).kind());
            } else {
                assertEquals(SCORCHED, ArcRecipeEvaluator.evaluate(rule, cold, List.of(LONG), 3).kind());
                var first = ArcRecipeEvaluator.evaluate(rule, cold, List.of(WARM), 3).nextState();
                assertTrue(ArcRecipeEvaluator.evaluate(rule, first, List.of(), 3).nextState().isCold());
                var ready = ArcRecipeEvaluator.evaluate(rule, first, List.of(WARM), 3).nextState();
                assertEquals(FORMED_PRODUCT, ArcRecipeEvaluator.evaluate(rule, ready, List.of(LONG, Y, Z), 3).kind());
                for (int i = 1; i <= 3; i++) {
                    ready = ArcRecipeEvaluator.evaluate(rule, ready, List.of(), 3).nextState();
                    assertEquals(i == 3, ready.isCold());
                }
            }
        }
    }
}
