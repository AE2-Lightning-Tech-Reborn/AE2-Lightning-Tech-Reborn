package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.moakiee.ae2lt.arc.engine.ArcProgram.*;

final class ArcFactoryWitness {
    private final ArcProgram program;
    private final Runnable trial;

    ArcFactoryWitness(ArcProgram program, Runnable trial) {
        this.program = program;
        this.trial = trial;
    }

    boolean wins(String state, Transition target) {
        if (target.kind() == Kind.IDLE) return !state.equals(program.initial()) || canStartWaiting(state);
        if (target.kind() == Kind.FALLBACK) return canMiss(state, target);
        return new Search(state, target).find();
    }

    boolean timeout(String state) {
        var transitions = program.states().get(state).transitions();
        if (transitions.stream().noneMatch(edge -> edge.kind() == Kind.IDLE)) {
            return !state.equals(program.initial()) || canStartWaiting(state) || canMiss(state, null);
        }
        return transitions.stream().noneMatch(edge -> edge.kind() == Kind.FALLBACK) && canMiss(state, null);
    }

    private boolean canStartWaiting(String state) {
        var stage = program.states().get(state);
        if (stage.maxHold() > 0 && canMiss(state, null)) return true;
        for (var edge : stage.transitions()) {
            trial.run();
            if (edge.kind() == Kind.IDLE) continue;
            if ((edge.ticks() > 1 || state.equals(edge.next())) && wins(state, edge)) return true;
            if (edge.axisHold() > 0) {
                for (var group : edge.groups()) {
                    for (int length = group.min(); length <= group.max(); length++) {
                        var hit = new ArcHit(0, ArcAxis.X, length, edge.surge() ? 1 : 0, edge.surge(), 0);
                        var plan = ArcMatcher.select(program, ArcProgress.START, List.of(hit), ArcMatchPlan.Materials.EMPTY, trial);
                        if (plan.reason() == ArcMatchPlan.Reason.HOLDING) return true;
                    }
                }
            }
        }
        return false;
    }

    private boolean canMiss(String state, Transition fallback) {
        for (int length = 1; length < ArcConstants.MAX_RAY_STEPS; length++) {
            trial.run();
            var hits = new ArrayList<ArcHit>();
            for (int path = 0; path < 4; path++) hits.add(new ArcHit(path, ArcAxis.X, length, 0, false, 0));
            var before = new ArcProgress(state, -1, 0, 0, Map.of());
            var plan = ArcMatcher.select(program, before, hits, ArcMatchPlan.Materials.EMPTY, trial);
            if (plan.reason() == ArcMatchPlan.Reason.HOLDING) {
                plan = ArcMatcher.select(program, plan.progress(), hits, ArcMatchPlan.Materials.EMPTY, trial);
                int needed = fallback == null ? program.states().get(state).maxHold() : fallback.ticks() - 1;
                if (plan.winner() == fallback && needed > 0) {
                    int longest = plan.progress().holds().keySet().stream().mapToInt(index ->
                            program.states().get(state).transitions().get(index).axisHold()).max().orElse(0);
                    if (longest < needed) continue;
                }
            }
            if (plan.winner() == fallback && plan.reason() != ArcMatchPlan.Reason.HOLDING) return true;
        }
        return false;
    }

    private final class Search {
        private final Transition target;
        private final ArcProgress start;
        private final int size;
        private final int all;
        private final int[] lengths;
        private final int[] capacity;
        private final BitSet endpoints = new BitSet();
        private final boolean[] exact = new boolean[4];
        private final List<Map<ResourceLocation, Integer>> stock = new ArrayList<>();
        private final List<ResourceLocation> outer;
        private final List<ArcHit> hits = new ArrayList<>();
        private final int scored;
        private boolean shadowed;

        Search(String state, Transition target) {
            this.target = target;
            this.start = new ArcProgress(state, -1, 0, 0, Map.of());
            size = target.groups().size();
            all = (1 << size) - 1;
            lengths = new int[size];
            capacity = new int[size];
            for (int path = 0; path < size; path++) stock.add(new HashMap<>());
            scored = (int) target.groups().stream().filter(group -> group.perfect() != 0).count();
            outer = target.columns().stream().map(Column::input).sorted().toList();
            for (var edge : program.states().get(state).transitions()) {
                if (edge.kind() != Kind.NORMAL) continue;
                trial.run();
                if (edge != target && !edge.contains()) exact[edge.groups().size()] = true;
                if (edge != target && dominates(edge)) shadowed = true;
                for (var group : edge.groups()) {
                    endpoints.set(group.min() - 1);
                    endpoints.set(group.max());
                    if (group.perfect() != 0) endpoints.set(group.min(), group.max() + 1);
                }
            }
        }

        private boolean dominates(Transition other) {
            if (target.axisHold() > 0 || other.groups().size() != size || other.surge() && !target.surge()
                    || target.contains() && !other.contains() || !other.columns().equals(target.columns())
                    || other.minMse() > target.minMse() || other.maxMse() < target.maxMse()) return false;
            if (other.priority() < target.priority() || other.priority() == target.priority() && other.index() > target.index())
                return false;
            if (scored != 0) return other.groups().equals(target.groups());
            for (int index = 0; index < size; index++) {
                var wanted = target.groups().get(index);
                var rival = other.groups().get(index);
                if (rival.perfect() != 0 || rival.min() > wanted.min() || rival.max() < wanted.max()
                        || !rival.columns().equals(wanted.columns())) return false;
            }
            return true;
        }

        boolean find() {
            if (shadowed) return false;
            int room = 0;
            int worst = 0;
            for (var group : target.groups()) {
                int free = group.max() - 1 - group.columns().size();
                if (free < 0) return false;
                room += free;
                if (group.perfect() > 0) {
                    int delta = Math.max(group.perfect() - group.min(), group.max() - group.perfect());
                    worst += delta * delta;
                }
            }
            if (outer.size() > room || worst < target.minMse() * scored) return false;
            return choose(0);
        }

        private boolean choose(int index) {
            if (index == size) {
                if (test(all, start)) return true;
                if (target.axisHold() == 0) return false;
                for (int previous = 1; previous < all; previous++) {
                    if (accumulate(previous, start, previous)) return true;
                }
                return false;
            }
            var group = target.groups().get(index);
            int minimum = Math.max(group.min(), group.columns().size() + 1);
            int first = group.perfect() >= minimum ? group.perfect() : group.max();
            lengths[index] = first;
            trial.run();
            if (choose(index + 1)) return true;
            for (int length = endpoints.previousSetBit(group.max()); length >= minimum;
                    length = endpoints.previousSetBit(length - 1)) {
                if (length == first) continue;
                trial.run();
                lengths[index] = length;
                if (choose(index + 1)) return true;
            }
            return false;
        }

        private boolean accumulate(int remaining, ArcProgress before, int previous) {
            if (remaining == 0) return test(all ^ previous, before);
            for (int subset = remaining; subset != 0; subset = (subset - 1) & remaining) {
                trial.run();
                if (!prepare(subset, true)) continue;
                var partial = ArcMatcher.select(program, before, hits, ArcMatchPlan.Materials.EMPTY, trial);
                if (partial.reason() == ArcMatchPlan.Reason.HOLDING && partial.progress().holds().containsKey(target.index())
                        && accumulate(remaining ^ subset, partial.progress(), previous)) return true;
            }
            return false;
        }

        private boolean prepare(int mask, boolean historical) {
            hits.clear();
            stock.forEach(Map::clear);
            for (int index = 0; index < size; index++) {
                var group = target.groups().get(index);
                capacity[index] = 0;
                if ((mask & (1 << index)) == 0) {
                    if (!historical && !group.columns().isEmpty()) return false;
                    continue;
                }
                hits.add(new ArcHit(index, ArcAxis.values()[index], lengths[index], target.surge() ? 1 : 0, target.surge(), 0));
                if (historical) continue;
                capacity[index] = lengths[index] - 1 - group.columns().size();
                for (var column : group.columns()) put(index, column.input());
            }
            if (target.contains() && exact[hits.size()]) {
                var first = hits.get(0);
                while (hits.size() < 4) hits.add(new ArcHit(4 + hits.size(), first.axis(), first.length(), first.age(), first.surge(), 0));
            }
            return true;
        }

        private void put(int path, ResourceLocation item) {
            trial.run();
            stock.get(path).merge(item, 1, Integer::sum);
        }

        private List<ArcMatchPlan.Assignment> assign(Transition edge, List<ArcHit> selected) {
            if (!edge.hasMaterials()) return List.of();
            var shared = new HashMap<ResourceLocation, Integer>();
            for (int index = 0; index < selected.size(); index++) {
                var hit = selected.get(index);
                var local = new HashMap<ResourceLocation, Integer>();
                if (hit.age() >= 0 && hit.path() < size) local.putAll(stock.get((int) hit.path()));
                for (var column : edge.groups().get(index).columns()) {
                    trial.run();
                    if (local.merge(column.input(), -1, Integer::sum) < 0) return null;
                }
                local.forEach((item, count) -> shared.merge(item, count, Integer::sum));
            }
            for (var column : edge.columns()) {
                trial.run();
                if (shared.merge(column.input(), -1, Integer::sum) < 0) return null;
            }
            return List.of();
        }

        private boolean test(int mask, ArcProgress before) {
            return prepare(mask, false) && allocate(before, 0, 0);
        }

        private boolean allocate(ArcProgress before, int column, int minimum) {
            if (column == outer.size()) {
                trial.run();
                var winner = ArcMatcher.select(program, before, hits, this::assign, trial).winner();
                if (winner == target) return true;
                if (target.contains() && winner != null && winner.contains() && winner.minMse() > 0) {
                    return undercut(before, winner, 0);
                }
                return false;
            }
            var item = outer.get(column);
            boolean repeat = column + 1 < outer.size() && item.equals(outer.get(column + 1));
            for (int index = minimum; index < size; index++) {
                if (capacity[index] == 0) continue;
                put(index, item);
                capacity[index]--;
                if (allocate(before, column + 1, repeat ? index : 0)) return true;
                capacity[index]++;
                stock.get(index).compute(item, (key, count) -> count == 1 ? null : count - 1);
            }
            return false;
        }

        private boolean undercut(ArcProgress before, Transition rival, int groupIndex) {
            for (int index = groupIndex; index < rival.groups().size(); index++) {
                var group = rival.groups().get(index);
                if (group.perfect() == 0) continue;
                for (var axis : ArcAxis.values()) {
                    trial.run();
                    int path = size + hits.size();
                    hits.add(new ArcHit(path, axis, group.perfect(), rival.surge() ? 1 : 0, rival.surge(), 0));
                    var winner = ArcMatcher.select(program, before, hits, this::assign, trial).winner();
                    if (winner == target || winner == rival && undercut(before, rival, index + 1)) return true;
                    hits.remove(hits.size() - 1);
                }
            }
            return false;
        }
    }
}
