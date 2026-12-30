package com.moakiee.ae2lt.arc.engine;

import java.util.List;

import static com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome.*;
import static com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome.DiagnosticCode.*;
import static com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome.Kind.*;

/** Converts the shared matcher result into board events and world feedback. */
public final class ArcRecipeEvaluator {
    private ArcRecipeEvaluator() {}

    public static ArcTransitionOutcome evaluate(ArcRecipeRule rule, ArcBlankState state, List<ArcHit> hits, int dimensions) {
        var p = rule.program();
        var plan = ArcMatcher.select(p, state.progress(), hits, ArcMatchPlan.Materials.EMPTY);
        var next = ArcMatcher.advance(p, state.progress(), plan, plan.target());
        return describe(state, ArcBlankState.of(p, next, ""), hits, plan,
                plan.target() != null && p.results().containsKey(plan.target()), "scorched".equals(plan.target()),
                rule.productBehavior() == ArcProductBehavior.PHASE_PRISM);
    }

    public static int axes(List<ArcHit> hits, int minLength) {
        int mask = 0;
        for (var hit : hits) if (hit.length() >= minLength) mask |= hit.axis().bit();
        return mask;
    }

    public static ArcTransitionOutcome describe(ArcBlankState state, ArcBlankState next, List<ArcHit> hits,
                                                 ArcMatchPlan plan, boolean product, boolean scorched, boolean prism) {
        int mask = axes(hits, ArcConstants.LONG_ARC_MIN_LENGTH);
        if (scorched) return ArcTransitionOutcome.scorched(mask != 0 ? SCORCHED_LONG_ARC_COLD : SCORCHED_MULTI_AXIS_COLD);
        if (product) {
            boolean stepped = plan.winner() != null && plan.hits().size() < plan.winner().groups().size();
            return formed(prism ? ArcPrismKind.fromLockAxisMask(mask) : null,
                    stepped ? FORMED_STEPPED_AXES : FORMED_SIMULTANEOUS, mask, 0);
        }
        if (next.isCold() && !state.isCold()) return new ArcTransitionOutcome(COOLED_RESET, next, null, EXCITED_COOLED, 0, 0);
        if (next.heat() > state.heat()) return new ArcTransitionOutcome(next.heat() == 2 ? EXCITED_READY : PREHEAT_ADVANCE,
                next, null, NONE, next.heat(), 0);
        if (plan.reason() == ArcMatchPlan.Reason.HOLDING) return new ArcTransitionOutcome(EXCITED_AXIS_ACCUMULATED,
                next, null, EXCITED_AXIS_LOCKED, next.lockedAxesMask(), 0);
        if (next.heat() >= 2) return new ArcTransitionOutcome(EXCITED_HOLD, next, null,
                plan.ready() ? EXCITED_REHEATED : EXCITED_HOLDING, next.idleTicks(), 0);
        return unchanged(next, switch (plan.reason()) {
            case SURGE -> hits.stream().anyMatch(h -> h.age() == 0) ? SURGE_NEEDED_IGNITION : SURGE_EXPIRED;
            case LENGTH -> LENGTH_TOO_SHORT;
            case AXES -> MISSING_ORTHOGONAL_AXIS;
            default -> NONE;
        }, 0, 0);
    }
}
