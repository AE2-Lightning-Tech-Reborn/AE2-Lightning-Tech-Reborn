package com.moakiee.ae2lt.arc.engine;

import net.minecraft.resources.ResourceLocation;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.UnaryOperator;

import static com.moakiee.ae2lt.arc.engine.ArcProgram.*;

public final class ArcFactoryPlanner {
    public record Limits(int orders, int records, int attempts, int trials) {
        public static final Limits DEFAULT = new Limits(32, 32, 16384, 65536);
    }

    private record Balance(Map<ResourceLocation, Long> required, Map<ResourceLocation, Long> stock) {
        Balance apply(Transition transition, Runnable trial) {
            if (transition == null || !transition.hasMaterials()) return this;
            var inputs = new TreeMap<>(required);
            var inventory = new TreeMap<>(stock);
            transition.materials().forEach(column -> {
                trial.run();
                var item = column.input();
                long available = inventory.getOrDefault(item, 0L);
                if (available == 0) inputs.merge(item, 1L, Math::addExact);
                else if (available == 1) inventory.remove(item);
                else inventory.put(item, available - 1);
            });
            transition.materials().forEach(column -> {
                trial.run();
                if (!column.output().equals(AIR)) inventory.merge(column.output(), 1L, Math::addExact);
            });
            return new Balance(inputs, inventory);
        }

        Order finish(ResourceLocation input, ResourceLocation output) {
            return new Order(amounts(required, input, 32), amounts(stock, output, 8), null, null, null);
        }

        private static List<Amount> amounts(Map<ResourceLocation, Long> items, ResourceLocation main, int limit) {
            var counts = new TreeMap<>(items);
            counts.merge(main, 1L, Math::addExact);
            if (counts.size() > limit) throw new IllegalArgumentException("factory item types " + counts.size() + " > " + limit);
            return counts.entrySet().stream().map(entry -> new Amount(entry.getKey(), entry.getValue())).toList();
        }
    }

    private record Route(String state, Balance balance, BitSet visited) {}

    private final ArcProgram program;
    private final UnaryOperator<ResourceLocation> blockItem;
    private final Limits limits;
    private final Map<String, Integer> indices = new HashMap<>();
    private final Map<String, BitSet> descendants = new HashMap<>();
    private final Map<String, List<Route>> seen = new HashMap<>();
    private final Map<Transition, Boolean> winners = new IdentityHashMap<>();
    private final Map<String, Boolean> timeouts = new HashMap<>();
    private final ArrayDeque<Route> queue = new ArrayDeque<>();
    private final LinkedHashSet<Order> orders = new LinkedHashSet<>();
    private final ArcFactoryWitness witness;
    private int attempts;
    private int trials;
    private String location;

    private ArcFactoryPlanner(ArcProgram program, Limits limits, UnaryOperator<ResourceLocation> blockItem) {
        this.program = program;
        this.limits = limits;
        this.blockItem = blockItem;
        this.witness = new ArcFactoryWitness(program, this::trial);
        for (String state : program.states().keySet()) indices.put(state, indices.size());
    }

    public static List<Order> derive(ArcProgram program, Limits limits, UnaryOperator<ResourceLocation> blockItem) {
        if (program.noFactory()) return List.of();
        if (!program.factory().isEmpty()) return program.factory();
        if (program.scripted()) throw new IllegalArgumentException("scripted recipe requires explicit factory orders");
        return new ArcFactoryPlanner(program, limits, blockItem).run();
    }

    private List<Order> run() {
        location = program.initial();
        enqueue(location, new Balance(Map.of(), Map.of()), new BitSet());
        while (!queue.isEmpty()) {
            var route = queue.removeFirst();
            var stage = program.states().get(route.state());
            for (var transition : stage.transitions()) {
                location = route.state() + "[" + transition.index() + "]";
                follow(route, transition.next(), transition);
            }
            if (!stage.timeout().equals(program.initial())) {
                location = route.state() + ".timeout";
                follow(route, stage.timeout(), null);
            }
        }
        if (orders.isEmpty()) throw new IllegalArgumentException("no reachable non-cyclic product from " + program.initial());
        return List.copyOf(orders);
    }

    private void follow(Route route, String target, Transition transition) {
        if (attempts == limits.attempts()) throw exceeded("transitions", attempts);
        attempts++;
        if (target == null || indices.containsKey(target) && route.visited().get(indices.get(target))) return;
        boolean possible = transition == null
                ? timeouts.computeIfAbsent(route.state(), witness::timeout)
                : winners.computeIfAbsent(transition, edge -> witness.wins(route.state(), edge));
        if (!possible) return;
        var balance = route.balance().apply(transition, this::trial);
        var product = program.results().get(target);
        if (product == null) {
            enqueue(target, balance, route.visited());
        } else {
            var order = balance.finish(blockItem.apply(program.input()), blockItem.apply(product));
            if (!orders.contains(order) && orders.size() == limits.orders()) throw exceeded("orders", orders.size());
            orders.add(order);
        }
    }

    private void enqueue(String state, Balance balance, BitSet ancestors) {
        var routes = seen.computeIfAbsent(state, ignored -> new ArrayList<>());
        var visited = (BitSet) ancestors.clone();
        visited.set(indices.get(state));
        for (var previous : routes) {
            trial();
            if (!previous.balance().equals(balance)) continue;
            if (previous.visited().equals(visited)) return;
            var difference = (BitSet) visited.clone();
            difference.xor(previous.visited());
            if (!difference.intersects(descendants.computeIfAbsent(state, this::reachable))) return;
        }
        if (routes.size() == limits.records()) throw exceeded("records at " + state, routes.size());
        var route = new Route(state, balance, visited);
        routes.add(route);
        queue.addLast(route);
    }

    private BitSet reachable(String start) {
        var reachable = new BitSet();
        var pending = new ArrayDeque<String>();
        pending.add(start);
        while (!pending.isEmpty()) {
            var stage = program.states().get(pending.removeFirst());
            for (var transition : stage.transitions()) visit(transition.next(), pending, reachable);
            visit(stage.timeout(), pending, reachable);
        }
        return reachable;
    }

    private void visit(String target, ArrayDeque<String> pending, BitSet reachable) {
        trial();
        var index = indices.get(target);
        if (index == null || target.equals(program.initial()) || reachable.get(index)) return;
        reachable.set(index);
        pending.addLast(target);
    }

    private void trial() {
        if (trials == limits.trials()) throw exceeded("trial steps", trials);
        trials++;
    }

    private IllegalArgumentException exceeded(String counter, int limit) {
        return new IllegalArgumentException(location + ": " + counter + " " + (limit + 1) + " > " + limit);
    }
}
