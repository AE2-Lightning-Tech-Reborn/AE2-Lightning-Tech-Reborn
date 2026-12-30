package com.moakiee.ae2lt.arc.engine;

/**
 * Transient thermal/axis-accumulation state of a preheating blank block.
 * Cold state is (0, 0, 0) and requires zero map storage.
 */
public record ArcBlankState(int heat, int idleTicks, int lockedAxesMask) {
    public static final ArcBlankState COLD = new ArcBlankState(0, 0, 0);

    public ArcBlankState {
        heat = Math.max(0, heat);
        idleTicks = Math.max(0, idleTicks);
        lockedAxesMask = lockedAxesMask & ArcAxis.ALL_3D_MASK;
    }

    public boolean isCold() {
        return heat == 0 && idleTicks == 0 && lockedAxesMask == 0;
    }
}
