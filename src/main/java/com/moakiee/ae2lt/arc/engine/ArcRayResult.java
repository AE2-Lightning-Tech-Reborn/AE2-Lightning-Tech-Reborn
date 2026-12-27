package com.moakiee.ae2lt.arc.engine;

import java.util.List;

/**
 * Result of casting a single 3D ray from a positive electrode.
 */
public record ArcRayResult(
        boolean valid,
        boolean breakdown,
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
        int coldGapCount,
        int ballastCount,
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
        return open(circuitKey, fromX, fromY, fromZ, fromDir, toX, toY, toZ, toDir, steps, false);
    }

    public static ArcRayResult open(
            long circuitKey,
            int fromX, int fromY, int fromZ, ArcDirection fromDir,
            int toX, int toY, int toZ, ArcDirection toDir,
            List<ArcRayStep> steps, boolean breakdown
    ) {
        int resistance = 0;
        int coldGap = 0;
        int ballasts = 0;
        for (int i = 0, n = steps.size(); i < n; i++) {
            ArcRayStep s = steps.get(i);
            resistance += s.resistance();
            coldGap += s.coldGap();
            if (s.kind() == ArcRayStep.StepKind.BALLAST) {
                ballasts++;
            }
        }
        int len = steps.size();
        return new ArcRayResult(
                true, breakdown, circuitKey,
                fromX, fromY, fromZ, fromDir,
                toX, toY, toZ, toDir,
                steps,
                len, resistance, coldGap, ballasts, len,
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
                false, false, circuitKey,
                fromX, fromY, fromZ, fromDir,
                blockedX, blockedY, blockedZ, fromDir,
                steps,
                steps.size(), 0, 0, 0, 0,
                blockedX, blockedY, blockedZ, reason
        );
    }
}
