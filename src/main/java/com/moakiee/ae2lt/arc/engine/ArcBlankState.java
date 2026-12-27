package com.moakiee.ae2lt.arc.engine;

/** Persistent work. The heat and axis mask are projections for the board and analyzer. */
public record ArcBlankState(ArcProgress progress, int heat, int lockedAxesMask, String version) {
    public static final ArcBlankState COLD = new ArcBlankState(ArcProgress.START, 0, 0, "");

    public ArcBlankState {
        heat = Math.max(0, heat);
        lockedAxesMask &= ArcAxis.ALL_3D_MASK;
    }

    public static ArcBlankState of(ArcProgram p, ArcProgress progress, String version) {
        if (progress.equals(ArcProgress.START)) return COLD;
        int heat = progress.current(p).equals(p.initial()) ? Math.min(1, progress.count()) : 2;
        return new ArcBlankState(progress, heat, progress.mask(), version);
    }

    public int idleTicks() { return progress.waiting(); }

    public boolean isCold() {
        return progress.equals(ArcProgress.START) && heat == 0 && lockedAxesMask == 0;
    }
}
