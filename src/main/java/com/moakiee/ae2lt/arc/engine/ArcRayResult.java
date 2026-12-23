package com.moakiee.ae2lt.arc.engine;

import java.util.List;

/**
 * Result of casting a single 3D ray from a positive electrode.
 */
public record ArcRayResult(
        boolean valid,
        long circuitKey,
        int fromX,
        int fromY,
        int fromZ,
        ArcDirection fromDir,
        int toX,
        int toY,
        int toZ,
        ArcDirection toDir,
        List<ArcRayStep> steps,
        int length,
        int resistance,
        int priority,
        int coldGapCount,
        int ballastCount,
        int deflectorCount,
        int cost,
        int blockedX,
        int blockedY,
        int blockedZ,
        ArcBlockReason blockReason
) {
    public static ArcRayResult open(
            long circuitKey,
            int fromX, int fromY, int fromZ, ArcDirection fromDir,
            int toX, int toY, int toZ, ArcDirection toDir,
            List<ArcRayStep> steps
    ) {
        int resistance = 0;
        int coldGap = 0;
        int ballasts = 0;
        int deflectors = 0;
        for (int i = 0, n = steps.size(); i < n; i++) {
            ArcRayStep s = steps.get(i);
            resistance += s.resistance();
            coldGap += s.coldGap();
            if (s.kind() == ArcRayStep.StepKind.BALLAST) {
                ballasts++;
            } else if (s.kind() == ArcRayStep.StepKind.DEFLECTOR_ON) {
                deflectors++;
            }
        }
        int len = steps.size();
        int priority = deflectors > 0 ? ArcConstants.PRIORITY_DEFLECTOR : ArcConstants.PRIORITY_NORMAL;
        int cost = len * ArcConstants.BASE_STEP_COST + deflectors * ArcConstants.DEFLECTOR_EXTRA_COST;
        return new ArcRayResult(
                true, circuitKey,
                fromX, fromY, fromZ, fromDir,
                toX, toY, toZ, toDir,
                steps,
                len, resistance, priority, coldGap, ballasts, deflectors, cost,
                toX, toY, toZ, ArcBlockReason.NONE
        );
    }

    public static ArcRayResult blocked(
            long circuitKey,
            int fromX, int fromY, int fromZ, ArcDirection fromDir,
            List<ArcRayStep> steps,
            int blockedX, int blockedY, int blockedZ,
            ArcBlockReason reason
    ) {
        return new ArcRayResult(
                false, circuitKey,
                fromX, fromY, fromZ, fromDir,
                blockedX, blockedY, blockedZ, fromDir,
                steps,
                steps.size(), 0, 0, 0, 0, 0, 0,
                blockedX, blockedY, blockedZ, reason
        );
    }
}
