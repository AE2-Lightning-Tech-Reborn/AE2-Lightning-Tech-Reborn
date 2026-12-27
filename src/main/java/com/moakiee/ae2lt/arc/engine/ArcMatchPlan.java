package com.moakiee.ae2lt.arc.engine;

import java.util.List;
import java.util.Map;

import static com.moakiee.ae2lt.arc.engine.ArcProgram.*;

public record ArcMatchPlan(Transition winner, List<ArcHit> hits, List<Assignment> materials,
                           int squares, int scored, ArcProgress progress, String timeout,
                           Reason reason, Map<Integer, Reason> rejected) {
    public enum Reason { MATCH, COUNTING, LENGTH, SURGE, AXES, MATERIAL, PRECISION, HOLDING, CONFLICT, IDLE, EXTRA }
    public record Assignment(long position, Column column) {}

    @FunctionalInterface
    public interface Materials {
        /** Returns an exact allocation, or null when the selected paths cannot supply every column. */
        List<Assignment> assign(Transition transition, List<ArcHit> selected);

        Materials EMPTY = (t, hits) -> t.materials().findAny().isPresent() ? null : List.of();
    }

    public ArcMatchPlan {
        hits = List.copyOf(hits);
        materials = List.copyOf(materials);
        rejected = Map.copyOf(rejected);
    }

    public boolean ready() { return winner != null && progress.count() >= winner.ticks(); }
    public boolean matched() { return winner != null && winner.kind() == Kind.NORMAL; }
    public String target() { return ready() ? winner.next() : timeout; }
}
