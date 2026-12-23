package com.moakiee.ae2lt.arc.engine;

import java.util.List;

/**
 * Stateless, deterministic Phase 3 recipe state machine shared by the offline simulator and live MC server.
 * Faithfully implements v4 T1-T5 semantics as well as arbitrary datapack ArcRecipeRules.
 */
public final class ArcRecipeEvaluator {

    private ArcRecipeEvaluator() {
    }

    /**
     * Evaluates a blank block for a single arc tick.
     *
     * @param rule          the recipe rule for this blank block
     * @param currentState  current thermal/axis state (never null; use ArcBlankState.COLD when cold)
     * @param hits          arc hits received on this cell during Phase 2 (may be empty)
     * @param maxWorldAxes  3 in normal 3D Minecraft worlds and multi-layer boards; 2 in single-layer 2D test boards
     */
    public static ArcTransitionOutcome evaluate(
            ArcRecipeRule rule,
            ArcBlankState currentState,
            List<ArcHit> hits,
            int maxWorldAxes
    ) {
        int requiredAxes = Math.min(rule.minAxes(), Math.max(1, maxWorldAxes));
        ArcPreheatSpec preheat = rule.preheat();
        if (preheat == null) {
            return evaluateInstantRecipe(rule, hits, requiredAxes);
        }
        return evaluatePreheatRecipe(rule, preheat, currentState, hits, requiredAxes);
    }

    private static ArcTransitionOutcome evaluateInstantRecipe(
            ArcRecipeRule rule,
            List<ArcHit> hits,
            int requiredAxes
    ) {
        if (hits.isEmpty()) {
            return ArcTransitionOutcome.unchanged(ArcBlankState.COLD, ArcTransitionOutcome.DiagnosticCode.NONE, 0, 0);
        }

        int qualifyingAxisMask = 0;
        int maxHitLen = 0;
        boolean anyLongEnough = false;
        boolean allAgeZero = true;
        boolean allAgeExpired = true;
        int firstAge = hits.get(0).age();

        for (int i = 0, n = hits.size(); i < n; i++) {
            ArcHit hit = hits.get(i);
            if (hit.length() > maxHitLen) {
                maxHitLen = hit.length();
            }
            if (hit.age() != 0) {
                allAgeZero = false;
            }
            if (hit.age() <= ArcConstants.SURGE_MAX_AGE) {
                allAgeExpired = false;
            }
            if (hit.length() >= rule.minLength()) {
                anyLongEnough = true;
                if (!rule.requireSurge() || hit.surge()) {
                    qualifyingAxisMask |= hit.axis().bit();
                }
            }
        }

        int qualifyingAxes = ArcAxis.axisCount(qualifyingAxisMask);
        if (qualifyingAxes >= requiredAxes) {
            ArcPrismKind prism = rule.productBehavior() == ArcProductBehavior.RESONANT_PRISM
                    ? ArcPrismKind.fromLockAxisMask(qualifyingAxisMask)
                    : null;
            return ArcTransitionOutcome.formed(
                    prism,
                    ArcTransitionOutcome.DiagnosticCode.FORMED_SIMULTANEOUS,
                    qualifyingAxisMask,
                    maxHitLen
            );
        }

        if (!anyLongEnough) {
            return ArcTransitionOutcome.unchanged(
                    ArcBlankState.COLD,
                    ArcTransitionOutcome.DiagnosticCode.LENGTH_TOO_SHORT,
                    maxHitLen,
                    rule.minLength()
            );
        }

        if (rule.requireSurge() && qualifyingAxes == 0) {
            if (allAgeZero) {
                return ArcTransitionOutcome.unchanged(
                        ArcBlankState.COLD,
                        ArcTransitionOutcome.DiagnosticCode.SURGE_NEEDED_IGNITION,
                        0,
                        ArcConstants.SURGE_MIN_AGE
                );
            }
            if (allAgeExpired) {
                return ArcTransitionOutcome.unchanged(
                        ArcBlankState.COLD,
                        ArcTransitionOutcome.DiagnosticCode.SURGE_EXPIRED,
                        firstAge,
                        ArcConstants.SURGE_MAX_AGE
                );
            }
            return ArcTransitionOutcome.unchanged(
                    ArcBlankState.COLD,
                    ArcTransitionOutcome.DiagnosticCode.SURGE_NEEDED_IGNITION,
                    firstAge,
                    ArcConstants.SURGE_MAX_AGE
            );
        }

        return ArcTransitionOutcome.unchanged(
                ArcBlankState.COLD,
                ArcTransitionOutcome.DiagnosticCode.MISSING_ORTHOGONAL_AXIS,
                qualifyingAxes,
                requiredAxes
        );
    }

    private static ArcTransitionOutcome evaluatePreheatRecipe(
            ArcRecipeRule rule,
            ArcPreheatSpec preheat,
            ArcBlankState currentState,
            List<ArcHit> hits,
            int requiredAxes
    ) {
        int heat = currentState.heat();
        int targetHeat = preheat.ticks();

        // Case 1: No hits this tick
        if (hits.isEmpty()) {
            if (heat >= targetHeat) {
                int newIdle = currentState.idleTicks() + 1;
                if (newIdle > preheat.maxHold()) {
                    return new ArcTransitionOutcome(
                            ArcTransitionOutcome.Kind.COOLED_RESET,
                            ArcBlankState.COLD,
                            null,
                            ArcTransitionOutcome.DiagnosticCode.EXCITED_COOLED,
                            newIdle,
                            preheat.maxHold()
                    );
                }
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.EXCITED_HOLD,
                        new ArcBlankState(heat, newIdle, currentState.lockedAxesMask()),
                        null,
                        ArcTransitionOutcome.DiagnosticCode.EXCITED_HOLDING,
                        newIdle,
                        preheat.maxHold()
                );
            }
            if (heat > 0) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.COOLED_RESET,
                        ArcBlankState.COLD,
                        null,
                        ArcTransitionOutcome.DiagnosticCode.PREHEAT_INTERRUPTED,
                        heat,
                        targetHeat
                );
            }
            return ArcTransitionOutcome.unchanged(ArcBlankState.COLD, ArcTransitionOutcome.DiagnosticCode.NONE, 0, 0);
        }

        // Gather hit properties
        int allAxisMask = 0;
        int qualifyingLongAxisMask = 0;
        boolean anyOverlong = false;
        boolean anyWarm = false;
        int maxHitLen = 0;
        for (int i = 0, n = hits.size(); i < n; i++) {
            ArcHit hit = hits.get(i);
            allAxisMask |= hit.axis().bit();
            if (hit.length() > maxHitLen) {
                maxHitLen = hit.length();
            }
            if (hit.length() >= rule.minLength()) {
                anyOverlong = true;
                if (!rule.requireSurge() || hit.surge()) {
                    qualifyingLongAxisMask |= hit.axis().bit();
                }
            }
            if (preheat.isWarmArcLength(hit.length())) {
                anyWarm = true;
            }
        }

        // Case 2: Not yet fully preheated (heat < preheat.ticks)
        if (heat < targetHeat) {
            int allAxisCount = ArcAxis.axisCount(allAxisMask);
            if (anyOverlong || allAxisCount >= 2) {
                return ArcTransitionOutcome.scorched(
                        allAxisCount >= 2
                                ? ArcTransitionOutcome.DiagnosticCode.SCORCHED_MULTI_AXIS_COLD
                                : ArcTransitionOutcome.DiagnosticCode.SCORCHED_LONG_ARC_COLD
                );
            }
            if (anyWarm) {
                int newHeat = heat + 1;
                ArcBlankState next = new ArcBlankState(newHeat, 0, 0);
                return new ArcTransitionOutcome(
                        newHeat >= targetHeat ? ArcTransitionOutcome.Kind.EXCITED_READY : ArcTransitionOutcome.Kind.PREHEAT_ADVANCE,
                        next,
                        null,
                        ArcTransitionOutcome.DiagnosticCode.NONE,
                        newHeat,
                        targetHeat
                );
            }
            if (heat > 0) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.COOLED_RESET,
                        ArcBlankState.COLD,
                        null,
                        ArcTransitionOutcome.DiagnosticCode.PREHEAT_LENGTH_OUT_OF_RANGE,
                        maxHitLen,
                        preheat.minLength()
                );
            }
            return ArcTransitionOutcome.unchanged(
                    ArcBlankState.COLD,
                    ArcTransitionOutcome.DiagnosticCode.PREHEAT_LENGTH_OUT_OF_RANGE,
                    maxHitLen,
                    preheat.minLength()
            );
        }

        // Case 3: Excited state (heat >= targetHeat)
        if (!rule.allowSteppedAxes()) {
            // Single-tick lock-in (e.g. T4 Resonant Core or custom strict multi-axis recipe)
            int longAxesCount = ArcAxis.axisCount(qualifyingLongAxisMask);
            if (longAxesCount >= requiredAxes) {
                ArcPrismKind prism = rule.productBehavior() == ArcProductBehavior.RESONANT_PRISM
                        ? ArcPrismKind.fromLockAxisMask(qualifyingLongAxisMask)
                        : null;
                return ArcTransitionOutcome.formed(
                        prism,
                        ArcTransitionOutcome.DiagnosticCode.FORMED_SIMULTANEOUS,
                        qualifyingLongAxisMask,
                        maxHitLen
                );
            }
            if (anyWarm) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.EXCITED_HOLD,
                        new ArcBlankState(heat, 0, currentState.lockedAxesMask()),
                        null,
                        ArcTransitionOutcome.DiagnosticCode.EXCITED_REHEATED,
                        0,
                        preheat.maxHold()
                );
            }
            int newIdle = currentState.idleTicks() + 1;
            if (newIdle > preheat.maxHold()) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.COOLED_RESET,
                        ArcBlankState.COLD,
                        null,
                        ArcTransitionOutcome.DiagnosticCode.EXCITED_INVALID_LENGTH,
                        maxHitLen,
                        rule.minLength()
                );
            }
            return new ArcTransitionOutcome(
                    ArcTransitionOutcome.Kind.EXCITED_HOLD,
                    new ArcBlankState(heat, newIdle, currentState.lockedAxesMask()),
                    null,
                    ArcTransitionOutcome.DiagnosticCode.EXCITED_INVALID_LENGTH,
                    maxHitLen,
                    rule.minLength()
            );
        } else {
            // Stepped axis accumulation allowed (T5 Celestial Singularity Core):
            // Simultaneous all-axes lock forms immediately; partial new axes refresh idleTicks = 0.
            int prevMask = currentState.lockedAxesMask();
            int combinedMask = prevMask | qualifyingLongAxisMask;
            boolean addedNew = (combinedMask != prevMask);
            int combinedCount = ArcAxis.axisCount(combinedMask);

            if (combinedCount >= requiredAxes) {
                boolean simultaneous = ArcAxis.axisCount(qualifyingLongAxisMask) >= requiredAxes;
                ArcPrismKind prism = rule.productBehavior() == ArcProductBehavior.RESONANT_PRISM
                        ? ArcPrismKind.fromLockAxisMask(combinedMask)
                        : null;
                return ArcTransitionOutcome.formed(
                        prism,
                        simultaneous
                                ? ArcTransitionOutcome.DiagnosticCode.FORMED_SIMULTANEOUS
                                : ArcTransitionOutcome.DiagnosticCode.FORMED_STEPPED_AXES,
                        combinedMask,
                        requiredAxes
                );
            }

            if (addedNew) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.EXCITED_AXIS_ACCUMULATED,
                        new ArcBlankState(heat, 0, combinedMask),
                        null,
                        ArcTransitionOutcome.DiagnosticCode.EXCITED_AXIS_LOCKED,
                        combinedMask,
                        requiredAxes
                );
            }

            if (!anyOverlong && anyWarm) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.EXCITED_HOLD,
                        new ArcBlankState(heat, 0, prevMask),
                        null,
                        ArcTransitionOutcome.DiagnosticCode.EXCITED_REHEATED,
                        0,
                        preheat.maxHold()
                );
            }

            int newIdle = currentState.idleTicks() + 1;
            if (newIdle > preheat.maxHold()) {
                return new ArcTransitionOutcome(
                        ArcTransitionOutcome.Kind.COOLED_RESET,
                        ArcBlankState.COLD,
                        null,
                        ArcTransitionOutcome.DiagnosticCode.EXCITED_MISSING_NEW_AXIS,
                        combinedMask,
                        requiredAxes
                );
            }
            return new ArcTransitionOutcome(
                    ArcTransitionOutcome.Kind.EXCITED_HOLD,
                    new ArcBlankState(heat, newIdle, prevMask),
                    null,
                    ArcTransitionOutcome.DiagnosticCode.EXCITED_MISSING_NEW_AXIS,
                    combinedMask,
                    requiredAxes
            );
        }
    }
}
