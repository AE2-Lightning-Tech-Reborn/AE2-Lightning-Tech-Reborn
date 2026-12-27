package com.moakiee.ae2lt.arc.engine;

import java.util.List;
import java.util.Map;

/** Only committed work survives the beat. Historical hits deliberately have no path. */
public record ArcProgress(String stage, int winner, int count, int waiting, Map<Integer, Hold> holds) {
    public static final ArcProgress START = new ArcProgress(null, -1, 0, 0, Map.of());

    public ArcProgress {
        waiting = Math.max(0, waiting);
        holds = Map.copyOf(holds);
    }

    public record Axis(ArcAxis axis, int length, boolean surge) {}
    public record Hold(int age, List<Axis> axes) {
        public Hold { axes = List.copyOf(axes); }
    }

    public String current(ArcProgram p) { return stage == null ? p.initial() : stage; }

    public int mask() {
        int mask = 0;
        for (var h : holds.values()) for (var hit : h.axes()) mask |= hit.axis().bit();
        return mask;
    }
}
