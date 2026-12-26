package com.moakiee.ae2lt.arc.engine;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Stateless, order-independent Phase 2 route selector and group energy payer.
 * - Only a breakdown electrode can bypass cold ignition filtering.
 * - Minimum total resistance among feasible paths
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
        FOREIGN_OBSTRUCTION,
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
            boolean hysteresisLatched,
            int detailRequired,
            int detailLimit
    ) {
    }

    public static SelectionResult selectAndPay(
            boolean shorted,
            boolean redstoneEnabled,
            boolean hasAnyElectrode,
            List<ArcRayResult> candidates,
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
        boolean wasCold = !currentlyActive;
        int minColdGap = Integer.MAX_VALUE;
        int minResistance = Integer.MAX_VALUE;
        int totalCost = 0;
        List<ArcRayResult> selected = new ArrayList<>(Math.min(4, candidates.size()));
        for (ArcRayResult cand : candidates) {
            if (cand.blockReason() == ArcBlockReason.FOREIGN_OBSTRUCTION) {
                return inactive(CircuitStatus.FOREIGN_OBSTRUCTION, 0, 0);
            }
            if (!cand.valid()) continue;
            if (wasCold && !cand.breakdown() && cand.coldGapCount() > ArcConstants.COLD_IGNITION_MAX_GAP) {
                minColdGap = Math.min(minColdGap, cand.coldGapCount());
                continue;
            }
            int r = cand.resistance();
            if (r < minResistance) {
                minResistance = r;
                selected.clear();
                selected.add(cand);
                totalCost = cand.cost();
            } else if (r == minResistance) {
                selected.add(cand);
                totalCost += cand.cost();
            }
        }

        if (selected.isEmpty()) {
            return minColdGap == Integer.MAX_VALUE
                    ? inactive(CircuitStatus.NO_OPEN_PATH, 0, 0)
                    : inactive(CircuitStatus.COLD_GAP_TOO_WIDE, minColdGap, ArcConstants.COLD_IGNITION_MAX_GAP);
        }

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
        if (!wasCold) {
            int longestSelected = 0;
            for (ArcRayResult path : selected) {
                longestSelected = Math.max(longestSelected, path.length());
            }
            for (int i = 0, n = candidates.size(); i < n; i++) {
                ArcRayResult p = candidates.get(i);
                if (p.length() < longestSelected && p.resistance() > minResistance) {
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
                detailRequired,
                detailLimit
        );
    }
}
