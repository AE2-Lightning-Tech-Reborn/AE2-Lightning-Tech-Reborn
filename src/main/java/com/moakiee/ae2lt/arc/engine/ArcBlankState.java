package com.moakiee.ae2lt.arc.engine;

/** Persistent work. The heat and axis mask are projections for the board and analyzer. */
public record ArcBlankState(ArcProgress progress, int heat, int lockedAxesMask, String version,
                            String scriptState, long lastBeat, String last, boolean pureScript) {
    public ArcBlankState(ArcProgress progress, int heat, int lockedAxesMask, String version) {
        this(progress, heat, lockedAxesMask, version, "null", Long.MIN_VALUE, null, false);
    }

    public ArcBlankState withScript(String version, String data, long beat, String summary, boolean pure) {
        return new ArcBlankState(progress, heat, lockedAxesMask, version, data, beat, summary, pure);
    }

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
        return progress.equals(ArcProgress.START) && heat == 0 && lockedAxesMask == 0 && lastBeat == Long.MIN_VALUE;
    }
}
