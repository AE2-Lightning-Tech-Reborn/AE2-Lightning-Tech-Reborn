package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.ResourceLocation;

import java.util.*;
import java.util.stream.Stream;

/** A compiled definition. Transition indices are local to a state and stable in declaration order. */
public record ArcProgram(ResourceLocation input, String initial, Map<String, Stage> states,
                         Map<String, ResourceLocation> results, ResourceLocation onTick,
                         ResourceLocation scriptCommit, List<Order> factory, boolean noFactory,
                         boolean stateMachine, String source) {
    public static final ResourceLocation AIR = ResourceLocation.withDefaultNamespace("air");

    public ArcProgram {
        states = Collections.unmodifiableMap(new LinkedHashMap<>(states));
        results = Collections.unmodifiableMap(new LinkedHashMap<>(results));
        factory = List.copyOf(factory);
    }

    public record Stage(int maxHold, String timeout, List<Transition> transitions) {
        public Stage { transitions = List.copyOf(transitions); }
    }

    public enum Kind { NORMAL, IDLE, FALLBACK }
    public record Transition(int index, Kind kind, List<Group> groups, List<Column> columns,
                             boolean contains, boolean surge, double minMse, double maxMse,
                             int priority, int ticks, int axisHold, String next, ResourceLocation onCommit) {
        public Transition {
            groups = List.copyOf(groups);
            columns = List.copyOf(columns);
        }
        public boolean hasMaterials() {
            if (!columns.isEmpty()) return true;
            for (var group : groups) if (!group.columns.isEmpty()) return true;
            return false;
        }

        public Stream<Column> materials() {
            return Stream.concat(groups.stream().flatMap(g -> g.columns().stream()), columns.stream());
        }
    }

    public record Group(int min, int perfect, int max, List<Column> columns) {
        public Group { columns = List.copyOf(columns); }
        public boolean accepts(int length) { return length >= min && length <= max; }
    }

    public record Column(ResourceLocation input, ResourceLocation output) {
        public boolean keep() { return input.equals(output); }
    }

    public record Amount(ResourceLocation item, long count) {}
    public record Order(List<Amount> inputs, List<Amount> outputs, Long energy, Long highVoltage, Long extremeHighVoltage) {
        public Order {
            inputs = List.copyOf(inputs);
            outputs = List.copyOf(outputs);
        }
    }

    public Stream<Transition> transitions() {
        return states.values().stream().flatMap(s -> s.transitions().stream());
    }

    public boolean pureScript() { return states.isEmpty(); }
    public boolean scripted() {
        return pureScript() || onTick != null || transitions().anyMatch(t -> t.onCommit() != null);
    }

    public boolean knownTarget(String name) {
        return name == null || states.containsKey(name) || results.containsKey(name);
    }
}
