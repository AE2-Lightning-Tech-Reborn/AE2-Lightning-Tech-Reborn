package com.moakiee.ae2lt.arc.engine;

import java.util.*;

import static com.moakiee.ae2lt.arc.engine.ArcMatchPlan.*;
import static com.moakiee.ae2lt.arc.engine.ArcProgram.*;
import static com.moakiee.ae2lt.arc.engine.ArcProgress.*;

/** One beat of matching. No world, callback or inventory mutation is performed here. */
public final class ArcMatcher {
    private ArcMatcher() {}

    private record Candidate(Transition t, List<ArcHit> hits, List<Assignment> allocation, int squares, int scored) {
        boolean beats(Candidate other) {
            if (other == null) return true;
            if ((scored == 0) != (other.scored == 0)) return scored > 0;
            int delta = squares * other.scored - other.squares * scored;
            return delta < 0 || delta == 0 && t.priority() > other.t.priority();
        }
    }

    public static ArcMatchPlan select(ArcProgram program, ArcProgress before, List<ArcHit> hits, Materials materials) {
        return select(program, before, hits, materials, null);
    }

    static ArcMatchPlan select(ArcProgram program, ArcProgress before, List<ArcHit> hits, Materials materials, Runnable trial) {
        String current = before.current(program);
        var stage = program.states().get(current);
        var rejected = new LinkedHashMap<Integer, Reason>();
        Map<Integer, Hold> holds = null;
        Candidate best = null;
        Transition fallback = null;
        Reason reason = hits.isEmpty() ? Reason.IDLE : Reason.LENGTH;
        for (var t : stage.transitions()) {
            if (trial != null) trial.run();
            if (t.kind() != Kind.NORMAL) {
                if ((t.kind() == Kind.IDLE) == hits.isEmpty()) fallback = t;
                continue;
            }
            if (hits.isEmpty()) continue;
            var search = new Search(t, hits, before.holds().get(t.index()), materials, trial);
            var candidate = search.find();
            if (candidate != null) {
                if (candidate.beats(best)) best = candidate;
            } else {
                rejected.put(t.index(), search.reason);
                if (search.reason.ordinal() > reason.ordinal()) reason = search.reason;
                if (search.partial != null) {
                    if (holds == null) holds = new TreeMap<>(age(stage, before));
                    holds.put(t.index(), new Hold(0, search.partial));
                }
            }
        }
        if (best == null && holds != null) {
            return new ArcMatchPlan(null, hits, List.of(), 0, 0,
                    new ArcProgress(current, -1, 0, 0, holds), null, Reason.HOLDING, rejected);
        }
        if (best == null && fallback == null) return waitBeat(program, before, hits, reason, rejected);
        if (best == null) best = new Candidate(fallback, hits, List.of(), 0, 0);
        var t = best.t;
        int count = before.winner() == t.index() ? before.count() + 1 : 1;
        var progress = new ArcProgress(current, t.index(), count, 0, age(stage, before));
        return new ArcMatchPlan(t, best.hits, best.allocation, best.squares, best.scored, progress,
                null, count == t.ticks() ? Reason.MATCH : Reason.COUNTING, rejected);
    }

    /** Re-evaluate only the original winner against the current stock, preserving its best score. */
    public static ArcMatchPlan recheck(ArcProgress before, List<ArcHit> hits, ArcMatchPlan plan, Materials available) {
        if (!plan.matched() || plan.materials().isEmpty()) return plan;
        var t = plan.winner();
        var candidate = new Search(t, hits, before.holds().get(t.index()), available, null).find();
        if (candidate == null || candidate.squares != plan.squares()) return null;
        return new ArcMatchPlan(t, candidate.hits, candidate.allocation, candidate.squares, candidate.scored,
                plan.progress(), null, plan.reason(), plan.rejected());
    }

    private static Map<Integer, Hold> age(Stage stage, ArcProgress before) {
        if (before.holds().isEmpty()) return Map.of();
        var holds = new TreeMap<Integer, Hold>();
        before.holds().forEach((index, hold) -> {
            if (hold.age() < stage.transitions().get(index).axisHold()) {
                holds.put(index, new Hold(hold.age() + 1, hold.axes()));
            }
        });
        return holds;
    }

    public static ArcMatchPlan conflict(ArcProgram program, ArcProgress before, ArcMatchPlan plan) {
        return waitBeat(program, before, plan.hits(), Reason.CONFLICT, plan.rejected());
    }

    private static ArcMatchPlan waitBeat(ArcProgram p, ArcProgress before, List<ArcHit> hits, Reason reason,
                                         Map<Integer, Reason> rejected) {
        String name = before.current(p);
        var stage = p.states().get(name);
        boolean expired = before.waiting() >= stage.maxHold();
        var progress = expired ? enter(p, stage.timeout(), true)
                : new ArcProgress(name, -1, 0, before.waiting() + 1, age(stage, before));
        return new ArcMatchPlan(null, hits, List.of(), 0, 0, progress, expired ? stage.timeout() : null, reason, rejected);
    }

    public static ArcProgress reject(ArcMatchPlan plan) {
        var progress = plan.progress();
        return new ArcProgress(progress.stage(), -1, 0, 0, progress.holds());
    }

    public static ArcProgress advance(ArcProgram p, ArcProgress before, ArcMatchPlan plan, String target) {
        if (!plan.ready()) return plan.progress();
        if (!p.knownTarget(target)) throw new IllegalArgumentException("Unknown next " + target);
        if (!before.current(p).equals(target)) return enter(p, target, false);
        var t = plan.winner();
        var holds = new TreeMap<>(plan.progress().holds());
        if (t.axisHold() > 0) holds.remove(t.index());
        else if (t.kind() == Kind.NORMAL) before.holds().forEach((i, h) -> holds.put(i, new Hold(0, h.axes())));
        return new ArcProgress(target, -1, 0, 0, holds);
    }

    private static ArcProgress enter(ArcProgram p, String target, boolean timeout) {
        if (target == null || p.results().containsKey(target) || timeout && target.equals(p.initial())) return START;
        return new ArcProgress(target, -1, 0, 0, Map.of());
    }

    /** Depth is limited to the three physical axes. Historical hits have no usable path. */
    private static final class Search {
        static final Comparator<ArcHit> ORDER = Comparator.comparing(ArcHit::axis).thenComparingLong(ArcHit::path);
        final Transition t;
        final List<ArcHit> options;
        final int actual;
        final Materials materials;
        final Runnable trial;
        final ArcHit[] chosen;
        final int oldMask;
        Reason reason = Reason.LENGTH;
        Candidate best;
        List<Axis> partial;
        boolean complete;

        Search(Transition t, List<ArcHit> hits, Hold hold, Materials materials, Runnable trial) {
            this.t = t;
            this.trial = trial;
            this.actual = hits.size();
            this.materials = materials;
            chosen = new ArcHit[t.groups().size()];
            if (hold == null && (hits.size() < 2 || hits.size() == 2 && ORDER.compare(hits.get(0), hits.get(1)) <= 0)) {
                options = hits;
            } else {
                options = new ArrayList<>(hits);
                options.sort(ORDER);
            }
            int mask = 0;
            if (hold != null) {
                for (var h : hold.axes()) {
                    mask |= h.axis().bit();
                    options.add(new ArcHit(0, h.axis(), h.length(), -1, h.surge(), -1, -1));
                }
            }
            oldMask = mask;
        }

        Candidate find() {
            if (!t.contains() && actual > chosen.length) {
                reason = Reason.EXTRA;
                return null;
            }
            visit(0, 0, 0, 0, 0, false);
            if (complete) partial = null;
            if (best != null && best.scored > 0 && (best.squares < t.minMse() * best.scored
                    || best.squares > t.maxMse() * best.scored)) {
                reason = Reason.PRECISION;
                return null;
            }
            return best;
        }

        void visit(int index, int mask, int count, int squares, int scored, boolean repeated) {
            if (trial != null) trial.run();
            if (index == chosen.length) {
                if (count == 0 || !t.contains() && count != actual) return;
                if (Integer.bitCount(mask) < chosen.length) {
                    if (complete || repeated || (mask & oldMask) != oldMask || mask == oldMask
                            || partial != null && partial.size() >= Integer.bitCount(mask)) return;
                    partial = Arrays.stream(chosen).filter(Objects::nonNull)
                            .map(h -> new Axis(h.axis(), h.length(), h.surge())).toList();
                    return;
                }
                complete = true;
                if (best != null && squares >= best.squares) return;
                List<ArcHit> selected = List.of(chosen);
                var allocation = materials.assign(t, selected);
                if (allocation == null) {
                    reason = Reason.MATERIAL;
                    return;
                }
                var real = count == selected.size() ? selected : selected.stream().filter(h -> h.age() >= 0).toList();
                best = new Candidate(t, real, allocation, squares, scored);
                return;
            }
            var group = t.groups().get(index);
            boolean any = false;
            for (var h : options) {
                if (trial != null) trial.run();
                int bit = h.axis().bit();
                if (!group.accepts(h.length())) continue;
                if (t.surge() && !h.surge()) {
                    if (reason == Reason.LENGTH) reason = Reason.SURGE;
                    continue;
                }
                if ((mask & bit) != 0) continue;
                any = true;
                boolean real = h.age() >= 0;
                chosen[index] = h;
                int d = group.perfect() == 0 ? 0 : h.length() - group.perfect();
                visit(index + 1, mask | bit, count + (real ? 1 : 0), squares + d * d,
                        scored + (group.perfect() > 0 ? 1 : 0), repeated || real && (oldMask & bit) != 0);
            }
            if (!any && index > 0 && reason == Reason.LENGTH) reason = Reason.AXES;
            chosen[index] = null;
            if (t.axisHold() > 0 && !complete) visit(index + 1, mask, count, squares, scored, repeated);
        }
    }
}
