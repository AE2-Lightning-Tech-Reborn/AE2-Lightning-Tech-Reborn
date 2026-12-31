package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.arc.engine.ArcProgram;
import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.function.Consumer;
import java.util.function.Predicate;

/** Validate a whole reload before publishing any of its entries. */
public final class ArcCatalog {
    private ArcCatalog() {}

    public record Entry(ResourceLocation id, ArcProgram program) {}

    public static List<Entry> resolve(List<Entry> definitions, Predicate<ResourceLocation> blocks,
                                      Predicate<ResourceLocation> items, Predicate<ResourceLocation> ticks,
                                      Predicate<ResourceLocation> commits, Consumer<String> error) {
        Map<ResourceLocation, List<ResourceLocation>> owners = new TreeMap<>();
        Set<ResourceLocation> ids = new HashSet<>(), duplicates = new HashSet<>();
        for (var entry : definitions) {
            owners.computeIfAbsent(entry.program.input(), k -> new ArrayList<>()).add(entry.id);
            if (!ids.add(entry.id)) duplicates.add(entry.id);
        }
        owners.forEach((input, recipes) -> {
            if (recipes.size() > 1) error.accept("Conflicting input_block " + input + " in " + recipes);
        });
        for (var id : duplicates) error.accept("Duplicate arc recipe " + id);
        List<Entry> valid = new ArrayList<>();
        for (var entry : definitions) {
            var p = entry.program;
            if (owners.get(p.input()).size() > 1 || duplicates.contains(entry.id)) continue;
            Set<String> errors = new LinkedHashSet<>();
            if (!blocks.test(p.input())) errors.add("input_block " + p.input());
            p.results().forEach((key, id) -> {
                if (!blocks.test(id)) errors.add("results." + key + " " + id);
            });
            if (p.onTick() != null && !ticks.test(p.onTick())) errors.add("on_tick " + p.onTick());
            if (p.scriptCommit() != null && !commits.test(p.scriptCommit())) errors.add("on_commit " + p.scriptCommit());
            Consumer<ResourceLocation> checkItem = id -> {
                if (!ArcProgram.AIR.equals(id) && !items.test(id)) errors.add("item " + id);
            };
            p.transitions().forEach(t -> {
                if (t.onCommit() != null && !commits.test(t.onCommit())) errors.add("on_commit " + t.onCommit());
                t.materials().forEach(c -> {
                    checkItem.accept(c.input());
                    checkItem.accept(c.output());
                });
            });
            for (var order : p.factory()) {
                order.inputs().forEach(q -> checkItem.accept(q.item()));
                order.outputs().forEach(q -> checkItem.accept(q.item()));
            }
            if (errors.isEmpty()) valid.add(entry);
            else error.accept("Disabled " + entry.id + " due to invalid or missing " + errors);
        }
        valid.sort(Comparator.comparing(Entry::id));
        return List.copyOf(valid);
    }
}
