package com.moakiee.ae2lt.arc.engine;

import java.util.*;
import java.util.function.BiPredicate;

import static com.moakiee.ae2lt.arc.engine.ArcMatchPlan.Assignment;
import static com.moakiee.ae2lt.arc.engine.ArcProgram.*;

/** Exact matching between ingredient columns and distinct stand positions on selected paths. */
public final class ArcMaterials implements ArcMatchPlan.Materials {
    public record Shortage(Column column, Long position) {}
    private final Map<Long, List<Long>> paths;
    private Shortage shortage;

    public Shortage shortage() { return shortage; }
    private final BiPredicate<Long, Column> available;

    public ArcMaterials(Map<Long, List<Long>> paths, BiPredicate<Long, Column> available) {
        this.paths = paths;
        this.available = available;
    }

    @Override
    public List<Assignment> assign(Transition t, List<ArcHit> selected) {
        if (t.columns().isEmpty() && t.groups().stream().allMatch(g -> g.columns().isEmpty())) return List.of();
        return allocate(t.groups(), t.columns(), selected);
    }

    public List<Assignment> allocate(List<Group> groups, List<Column> outer, List<ArcHit> hits) {
        var union = new TreeSet<Long>();
        var needs = new ArrayList<Need>();
        for (int i = 0; i < hits.size(); i++) {
            var hit = hits.get(i);
            var allowed = hit.age() < 0 ? List.<Long>of() : paths.getOrDefault(hit.path(), List.of());
            union.addAll(allowed);
            if (!groups.isEmpty()) for (var column : groups.get(i).columns()) needs.add(new Need(column, allowed));
        }
        for (var column : outer) needs.add(new Need(column, union));
        shortage = null;
        var used = new HashMap<Long, Integer>();
        var result = new Assignment[needs.size()];
        for (int i = needs.size() - 1; i >= 0; i--) {
            if (!augment(i, needs, used, result, new HashSet<>())) {
                var missing = needs.get(i);
                shortage = new Shortage(missing.column, missing.positions.stream().filter(k -> !used.containsKey(k))
                        .findFirst().orElse(null));
                return null;
            }
        }
        return List.of(result);
    }

    private record Need(Column column, Collection<Long> positions) {}

    private boolean augment(int i, List<Need> needs, Map<Long, Integer> used, Assignment[] result, Set<Long> seen) {
        var need = needs.get(i);
        for (long pos : need.positions) {
            if (!available.test(pos, need.column) || !seen.add(pos)) continue;
            var previous = used.get(pos);
            if (previous == null || augment(previous, needs, used, result, seen)) {
                used.put(pos, i);
                result[i] = new Assignment(pos, need.column);
                return true;
            }
        }
        return false;
    }
}
