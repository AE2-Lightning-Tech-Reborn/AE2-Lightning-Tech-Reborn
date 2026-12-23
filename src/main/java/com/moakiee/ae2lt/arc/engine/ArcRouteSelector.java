package com.moakiee.ae2lt.arc.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stateless, order-independent Phase 2 route selector and group energy payer.
 * Implements all v4 routing laws:
 * - Cold ignition requires coldGapCount <= 2
 * - Priority descending (deflector active = 1 > normal = 0), then resistance R ascending
 * - Exact ties fire together and pay together; if total cost exceeds effMaxPower or currentEnergy, the whole group extinguishes
 */
public final class ArcRouteSelector {

    private ArcRouteSelector() {
    }

    public enum CircuitStatus {
        FIRING,
        SHORTED,
        REDSTONE_OFF,
        NO_ELECTRODE,
        NO_OPEN_PATH,
        COLD_GAP_TOO_WIDE,
        INSUFFICIENT_POWER,
        INSUFFICIENT_ENERGY
    }

    public record SelectionResult(
            CircuitStatus status,
            List<ArcRayResult> firedPaths,
            int totalCost,
            boolean nextActive,
            long nextIgnitionTick,
            int age,
            boolean surge,
            boolean sparkTriggered,
            boolean deflected,
            boolean hysteresisLatched,
            int detailRequired,
            int detailLimit
    ) {
    }

    public static SelectionResult selectAndPay(
            boolean shorted,
            boolean redstoneEnabled,
            boolean hasAnyElectrode,
            List<ArcRayResult> openCandidates,
            boolean currentlyActive,
            long currentIgnitionTick,
            long currentArcTick,
            int currentEnergy,
            int effMaxPower
    ) {
        if (shorted) {
            return inactive(CircuitStatus.SHORTED, 0, 0);
        }
        if (!redstoneEnabled) {
            return inactive(CircuitStatus.REDSTONE_OFF, 0, 0);
        }
        if (!hasAnyElectrode) {
            return inactive(CircuitStatus.NO_ELECTRODE, 0, 0);
        }
        if (openCandidates.isEmpty()) {
            return inactive(CircuitStatus.NO_OPEN_PATH, 0, 0);
        }

        boolean wasCold = !currentlyActive;
        List<ArcRayResult> pool = openCandidates;

        if (wasCold) {
            int minColdGap = Integer.MAX_VALUE;
            int ignitableCount = 0;
            for (int i = 0, n = openCandidates.size(); i < n; i++) {
                int cg = openCandidates.get(i).coldGapCount();
                if (cg < minColdGap) {
                    minColdGap = cg;
                }
                if (cg <= ArcConstants.COLD_IGNITION_MAX_GAP) {
                    ignitableCount++;
                }
            }
            if (ignitableCount == 0) {
                return inactive(CircuitStatus.COLD_GAP_TOO_WIDE, minColdGap, ArcConstants.COLD_IGNITION_MAX_GAP);
            }
            if (ignitableCount < openCandidates.size()) {
                List<ArcRayResult> filtered = new ArrayList<>(ignitableCount);
                for (int i = 0, n = openCandidates.size(); i < n; i++) {
                    ArcRayResult cand = openCandidates.get(i);
                    if (cand.coldGapCount() <= ArcConstants.COLD_IGNITION_MAX_GAP) {
                        filtered.add(cand);
                    }
                }
                pool = filtered;
            }
        }

        // Step 1: Highest priority
        int maxPriority = Integer.MIN_VALUE;
        for (int i = 0, n = pool.size(); i < n; i++) {
            int p = pool.get(i).priority();
            if (p > maxPriority) {
                maxPriority = p;
            }
        }

        // Step 2: Minimum resistance among highest priority candidates
        int minResistance = Integer.MAX_VALUE;
        for (int i = 0, n = pool.size(); i < n; i++) {
            ArcRayResult cand = pool.get(i);
            if (cand.priority() == maxPriority && cand.resistance() < minResistance) {
                minResistance = cand.resistance();
            }
        }

        // Step 3: Collect exact tied group and compute total group cost
        List<ArcRayResult> selected = new ArrayList<>(4);
        int totalCost = 0;
        for (int i = 0, n = pool.size(); i < n; i++) {
            ArcRayResult cand = pool.get(i);
            if (cand.priority() == maxPriority && cand.resistance() == minResistance) {
                selected.add(cand);
                totalCost += cand.cost();
            }
        }

        // Step 4: All-or-nothing payment check (power cap first, then energy, matching arc-lab.html lines 1577-1586)
        if (totalCost > effMaxPower) {
            return inactive(CircuitStatus.INSUFFICIENT_POWER, totalCost, effMaxPower);
        }
        if (totalCost > currentEnergy) {
            return inactive(CircuitStatus.INSUFFICIENT_ENERGY, totalCost, currentEnergy);
        }

        long nextIgnition = wasCold ? currentArcTick : currentIgnitionTick;
        int age = (int) Math.max(0L, currentArcTick - nextIgnition);
        boolean surge = ArcHit.isSurgeAge(age);

        boolean sparkTriggered = false;
        boolean deflected = maxPriority > ArcConstants.PRIORITY_NORMAL;
        if (wasCold) {
            for (int i = 0, n = selected.size(); i < n; i++) {
                ArcRayResult p = selected.get(i);
                if (p.length() > ArcConstants.COLD_IGNITION_MAX_GAP && p.coldGapCount() <= ArcConstants.COLD_IGNITION_MAX_GAP) {
                    sparkTriggered = true;
                    break;
                }
            }
        }

        boolean hysteresisLatched = false;
        if (!wasCold && !deflected) {
            int chosenLen = selected.get(0).length();
            int chosenRes = selected.get(0).resistance();
            for (int i = 0, n = openCandidates.size(); i < n; i++) {
                ArcRayResult p = openCandidates.get(i);
                if (p.length() < chosenLen && p.resistance() > chosenRes) {
                    hysteresisLatched = true;
                    break;
                }
            }
        }

        return new SelectionResult(
                CircuitStatus.FIRING,
                selected,
                totalCost,
                true,
                nextIgnition,
                age,
                surge,
                sparkTriggered,
                deflected,
                hysteresisLatched,
                totalCost,
                effMaxPower
        );
    }

    private static SelectionResult inactive(CircuitStatus status, int detailRequired, int detailLimit) {
        return new SelectionResult(
                status,
                Collections.emptyList(),
                0,
                false,
                -1L,
                -1,
                false,
                false,
                false,
                false,
                detailRequired,
                detailLimit
        );
    }
}
