package com.moakiee.ae2lt.crafting.big;

import java.math.BigInteger;
import java.util.*;
import java.util.function.Function;

import com.moakiee.thunderbolt.core.crafting.planner.PlanningCancellation;

/** Per-export bounds. A discarded option makes a negative result inconclusive. */
final class ExactRecipeChoices {
    private static final int KEYS = 32;
    private static final int LIMIT = 64;
    private boolean truncated;

    boolean truncated() {
        return truncated;
    }

    <K> List<Map<K, Long>> slot(Map<K, Long> amounts, long multiplier, Function<K, BigInteger> stock) {
        PlanningCancellation.check();
        var keys = new ArrayList<>(amounts.keySet());
        keys.sort(Comparator.comparing(stock).reversed());
        if (keys.size() > KEYS) {
            keys.subList(KEYS, keys.size()).clear();
            truncated = true;
        }
        var options = new ArrayList<Map<K, Long>>();
        for (var key : keys) options.add(Map.of(key, Math.multiplyExact(amounts.get(key), multiplier)));
        if (keys.size() > 1 && multiplier > 1) {
            mixed(keys, amounts, 0, multiplier, new LinkedHashMap<>(), options);
            // Generate one extra option to distinguish an exact fit from truncation.
            if (options.size() > LIMIT) {
                options.remove(options.size() - 1);
                truncated = true;
            }
        }
        return options;
    }

    private static <K> void mixed(List<K> keys, Map<K, Long> amounts, int index, long remaining,
            Map<K, Long> selected, List<Map<K, Long>> out) {
        PlanningCancellation.check();
        var key = keys.get(index);
        if (index == keys.size() - 1) {
            if (remaining > 0) selected.put(key, Math.multiplyExact(amounts.get(key), remaining));
            if (selected.size() > 1) out.add(Map.copyOf(selected));
        } else {
            for (long n = remaining; n >= 0 && out.size() <= LIMIT; n--) {
                if (n > 0) selected.put(key, Math.multiplyExact(amounts.get(key), n));
                else selected.remove(key);
                mixed(keys, amounts, index + 1, remaining - n, selected, out);
            }
        }
        selected.remove(key);
    }

    <T> List<List<T>> combine(List<List<T>> choices) {
        PlanningCancellation.check();
        int count = 1;
        for (var slot : choices) {
            if (slot.isEmpty()) return List.of();
            count = Math.min(LIMIT + 1, count * Math.min(slot.size(), LIMIT + 1));
        }
        // Complete products need no de-duplication or hashing of AE keys.
        Collection<List<T>> rows = count > LIMIT ? new LinkedHashSet<>() : new ArrayList<>(count);
        if (count > LIMIT) {
            truncated = true;
            // Cover each slot's first substitution before spending the budget on deeper
            // alternatives. A depth-first prefix could omit every substitution of slot 0.
            var first = new ArrayList<T>(choices.size());
            for (var slot : choices) first.add(slot.get(0));
            rows.add(List.copyOf(first));
            for (int rank = 1; rank < LIMIT; rank++) {
                PlanningCancellation.check();
                boolean more = false;
                for (int i = 0; i < choices.size(); i++) {
                    if (choices.get(i).size() <= rank) continue;
                    more = true;
                    var previous = first.set(i, choices.get(i).get(rank));
                    rows.add(List.copyOf(first));
                    first.set(i, previous);
                    if (rows.size() == LIMIT) return List.copyOf(rows);
                }
                if (!more) break;
            }
        }
        // Keep mixed-radix order on complete products. For large products, rotate each
        // digit by the digits already read, so leading slots vary even on a short prefix.
        // This is reversible from right to left, hence LIMIT indices give LIMIT unique rows.
        for (int index = 0; index < Math.min(count, LIMIT) && rows.size() < LIMIT; index++) {
            PlanningCancellation.check();
            var row = new ArrayList<T>(choices.size());
            int value = index;
            int rotation = 0;
            for (int slotIndex = choices.size() - 1; slotIndex >= 0; slotIndex--) {
                var slot = choices.get(slotIndex);
                int digit = value % slot.size();
                row.add(slot.get((digit + rotation) % slot.size()));
                if (count > LIMIT) rotation += digit;
                value /= slot.size();
            }
            Collections.reverse(row);
            rows.add(List.copyOf(row));
        }
        return List.copyOf(rows);
    }
}
