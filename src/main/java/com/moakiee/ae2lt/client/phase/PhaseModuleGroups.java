package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

final class PhaseModuleGroups {
    record Group(Row header, int count, boolean expanded, List<Row> visible) {}

    private final Map<String, Boolean> expanded = new HashMap<>();

    void toggle(String moduleId) {
        expanded.computeIfPresent(moduleId, (key, open) -> !open);
    }

    List<Group> filter(List<Row> rows, String query) {
        var children = new HashMap<String, List<Row>>();
        for (var row : rows) {
            if (!row.optionKey().isEmpty()) children.computeIfAbsent(row.moduleId(), key -> new ArrayList<>()).add(row);
        }
        var result = new ArrayList<Group>();
        boolean first = true;
        for (var header : rows) {
            if (header.moduleId().isEmpty() || !header.optionKey().isEmpty()) continue;
            var options = children.getOrDefault(header.moduleId(), List.of());
            boolean open = true;
            if (options.size() > 1) {
                expanded.putIfAbsent(header.moduleId(), first);
                first = false;
                open = expanded.get(header.moduleId()) || !query.isEmpty();
            }
            var visible = options;
            if (!query.isEmpty() && !matches(header, query)) {
                visible = options.stream().filter(row -> matches(row, query)).toList();
                if (visible.isEmpty()) continue;
            }
            result.add(new Group(header, options.size(), open, open ? visible : List.of()));
        }
        return result;
    }

    private static boolean matches(Row row, String query) {
        return row.title().getString().toLowerCase(Locale.ROOT).contains(query);
    }
}
