package com.moakiee.ae2lt.client.crafting;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;

import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;

/**
 * Left-to-right material/pattern graph of one loop candidate, in world units.
 *
 * <p>Seeds are split from the node that produces them again, so the returned material is drawn
 * as an explicit loop-back edge instead of collapsing the cycle into one node.
 */
final class UnencodedLoopGraph {
    static final int MATERIAL_SIZE = 22;
    static final int PATTERN_SIZE = 24;
    static final int CELL = 24;
    static final int COLUMN_WIDTH = CELL + 28;
    static final int ROW_HEIGHT = CELL + 14;
    private static final int LANE_OFFSET = 10;
    private static final int LANE_STEP = 7;
    private static final int REGION_PADDING = 7;

    enum Kind { MATERIAL, PATTERN }

    enum Role { SEED, EXTERNAL, INTERMEDIATE, RETURN, PRIMARY, BYPRODUCT, PATTERN }

    static final class Node {
        final int id;
        final Kind kind;
        Role role;
        final @Nullable AEKey key;
        /** Materials: amount per cycle. Patterns: copies per cycle. */
        long amount;
        long net;
        final int member;
        /** Produced material that refills a seed of this loop. */
        boolean feedsSeed;
        int layer;
        int row;
        float x;
        float y;

        private Node(int id, Kind kind, Role role, @Nullable AEKey key, long amount, int member) {
            this.id = id;
            this.kind = kind;
            this.role = role;
            this.key = key;
            this.amount = amount;
            this.member = member;
        }

        int size() {
            return kind == Kind.PATTERN ? PATTERN_SIZE : MATERIAL_SIZE;
        }

        float right() {
            return x + size();
        }

        float bottom() {
            return y + size();
        }

        float centerX() {
            return x + size() / 2f;
        }

        float centerY() {
            return y + size() / 2f;
        }

        boolean contains(float px, float py) {
            return px >= x && px < right() && py >= y && py < bottom();
        }
    }

    record Edge(int from, int to, long amount, boolean external, boolean back) {
    }

    record Point(float x, float y) {
    }

    record Bounds(float left, float top, float right, float bottom) {
        float width() {
            return right - left;
        }

        float height() {
            return bottom - top;
        }
    }

    final List<Node> nodes;
    final List<Edge> edges;
    final Map<Edge, List<Point>> routes;
    final Bounds bounds;
    final Bounds loopRegion;

    private UnencodedLoopGraph(List<Node> nodes, List<Edge> edges, Map<Edge, List<Point>> routes,
            Bounds bounds, Bounds loopRegion) {
        this.nodes = List.copyOf(nodes);
        this.edges = List.copyOf(edges);
        this.routes = routes;
        this.bounds = bounds;
        this.loopRegion = loopRegion;
    }

    @Nullable Node nodeAt(float x, float y) {
        for (var node : nodes) {
            if (node.contains(x, y)) return node;
        }
        return null;
    }

    static UnencodedLoopGraph build(AEKey primary, UnencodedLoopSync.Loop loop) {
        var nodes = new ArrayList<Node>();
        var edges = new ArrayList<Edge>();
        var seedKeys = amounts(loop.seeds());
        var externalKeys = amounts(loop.externalInputs());
        var netKeys = amounts(loop.netOutputs());

        var consumerSide = new LinkedHashMap<AEKey, Node>();
        var producerSide = new LinkedHashMap<AEKey, Node>();
        seedKeys.forEach((key, amount) -> consumerSide.put(key, add(nodes, Kind.MATERIAL, Role.SEED, key, amount, -1)));
        externalKeys.forEach((key, amount) -> {
            if (!consumerSide.containsKey(key)) {
                consumerSide.put(key, add(nodes, Kind.MATERIAL, Role.EXTERNAL, key, amount, -1));
            }
        });

        var members = loop.members();
        for (int i = 0; i < members.size(); i++) {
            var member = members.get(i);
            var pattern = add(nodes, Kind.PATTERN, Role.PATTERN, null, member.copiesPerCycle(), i);
            for (var input : member.inputs()) {
                long amount = scaled(input, member.copiesPerCycle());
                var source = consumerSide.get(input.what());
                if (source == null && producerSide.containsKey(input.what())) {
                    // Produced by an earlier member: the same node now also feeds this one.
                    source = producerSide.get(input.what());
                    source.role = Role.INTERMEDIATE;
                    consumerSide.put(input.what(), source);
                }
                if (source == null) {
                    source = add(nodes, Kind.MATERIAL, Role.INTERMEDIATE, input.what(), 0, -1);
                    consumerSide.put(input.what(), source);
                    producerSide.put(input.what(), source);
                }
                edges.add(new Edge(source.id, pattern.id, amount, source.role == Role.EXTERNAL, false));
            }
            for (var output : member.outputs()) {
                long amount = scaled(output, member.copiesPerCycle());
                var key = output.what();
                var target = producerSide.get(key);
                if (target == null) {
                    var consumer = consumerSide.get(key);
                    target = consumer != null && consumer.role == Role.INTERMEDIATE ? consumer
                            : add(nodes, Kind.MATERIAL, Role.BYPRODUCT, key, 0, -1);
                    producerSide.put(key, target);
                }
                target.amount += amount;
                edges.add(new Edge(pattern.id, target.id, amount, false, false));
            }
        }

        for (var entry : producerSide.entrySet()) {
            var key = entry.getKey();
            var node = entry.getValue();
            node.net = netKeys.getOrDefault(key, 0L);
            var seed = seedKeys.containsKey(key) ? consumerSide.get(key) : null;
            if (seed != null && seed != node) {
                node.feedsSeed = true;
                edges.add(new Edge(node.id, seed.id, Math.min(node.amount, seed.amount), false, true));
            }
            if (key.equals(primary)) node.role = Role.PRIMARY;
            else if (node.net > 0) node.role = Role.BYPRODUCT;
            else if (node.feedsSeed) node.role = Role.RETURN;
            else if (node.role != Role.INTERMEDIATE) node.role = Role.BYPRODUCT;
        }

        var backEdges = markCycleEdges(nodes, edges);
        assignLayers(nodes, edges, backEdges);
        assignRows(nodes, edges, backEdges);
        return place(nodes, edges, backEdges);
    }

    private static Node add(List<Node> nodes, Kind kind, Role role, @Nullable AEKey key, long amount, int member) {
        var node = new Node(nodes.size(), kind, role, key, amount, member);
        nodes.add(node);
        return node;
    }

    private static long scaled(GenericStack stack, long copies) {
        try {
            return Math.multiplyExact(stack.amount(), copies);
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    private static Map<AEKey, Long> amounts(List<GenericStack> stacks) {
        var result = new LinkedHashMap<AEKey, Long>();
        for (var stack : stacks) result.merge(stack.what(), stack.amount(), Long::sum);
        return result;
    }

    /** Explicit seed returns plus any remaining cycle found by DFS from the loop's sources. */
    private static Set<Edge> markCycleEdges(List<Node> nodes, List<Edge> edges) {
        var back = new HashSet<Edge>();
        var outgoing = new HashMap<Integer, List<Edge>>();
        for (var edge : edges) {
            if (edge.back()) back.add(edge);
            else outgoing.computeIfAbsent(edge.from(), ignored -> new ArrayList<>()).add(edge);
        }
        int[] state = new int[nodes.size()];
        for (var node : nodes) {
            if (state[node.id] != 0) continue;
            // Iterative DFS: 1 = on stack, 2 = finished.
            var stack = new ArrayDeque<int[]>();
            stack.push(new int[] {node.id, 0});
            state[node.id] = 1;
            while (!stack.isEmpty()) {
                var frame = stack.peek();
                var next = outgoing.getOrDefault(frame[0], List.of());
                if (frame[1] >= next.size()) {
                    state[frame[0]] = 2;
                    stack.pop();
                    continue;
                }
                var edge = next.get(frame[1]++);
                if (state[edge.to()] == 1) back.add(edge);
                else if (state[edge.to()] == 0) {
                    state[edge.to()] = 1;
                    stack.push(new int[] {edge.to(), 0});
                }
            }
        }
        return back;
    }

    private static void assignLayers(List<Node> nodes, List<Edge> edges, Set<Edge> back) {
        int[] indegree = new int[nodes.size()];
        for (var edge : edges) if (!back.contains(edge)) indegree[edge.to()]++;
        var queue = new ArrayDeque<Node>();
        for (var node : nodes) if (indegree[node.id] == 0) queue.add(node);
        while (!queue.isEmpty()) {
            var node = queue.poll();
            for (var edge : edges) {
                if (back.contains(edge) || edge.from() != node.id) continue;
                var target = nodes.get(edge.to());
                target.layer = Math.max(target.layer, node.layer + 1);
                if (--indegree[target.id] == 0) queue.add(target);
            }
        }
        // Pull external inputs next to their first consumer so dashed edges stay short.
        for (var node : nodes) {
            if (node.role != Role.EXTERNAL) continue;
            int consumer = Integer.MAX_VALUE;
            for (var edge : edges) if (edge.from() == node.id) consumer = Math.min(consumer, nodes.get(edge.to()).layer);
            if (consumer != Integer.MAX_VALUE) node.layer = Math.max(0, consumer - 1);
        }
    }

    private static void assignRows(List<Node> nodes, List<Edge> edges, Set<Edge> back) {
        var layers = byLayer(nodes);
        for (var layer : layers) {
            for (int i = 0; i < layer.size(); i++) layer.get(i).row = i;
        }
        // Two barycenter sweeps keep each pattern near the materials it touches.
        for (int sweep = 0; sweep < 2; sweep++) {
            for (var layer : layers) {
                var center = new HashMap<Node, Double>();
                for (var node : layer) {
                    double sum = 0;
                    int count = 0;
                    for (var edge : edges) {
                        if (back.contains(edge)) continue;
                        int other = edge.to() == node.id ? edge.from() : edge.from() == node.id ? edge.to() : -1;
                        if (other < 0) continue;
                        sum += nodes.get(other).row;
                        count++;
                    }
                    center.put(node, count == 0 ? node.row : sum / count);
                }
                layer.sort(Comparator.<Node>comparingDouble(center::get).thenComparingInt(node -> node.id));
                for (int i = 0; i < layer.size(); i++) layer.get(i).row = i;
            }
        }
    }

    private static List<List<Node>> byLayer(List<Node> nodes) {
        int maxLayer = 0;
        for (var node : nodes) maxLayer = Math.max(maxLayer, node.layer);
        var layers = new ArrayList<List<Node>>();
        for (int i = 0; i <= maxLayer; i++) layers.add(new ArrayList<>());
        for (var node : nodes) layers.get(node.layer).add(node);
        return layers;
    }

    private static UnencodedLoopGraph place(List<Node> nodes, List<Edge> edges, Set<Edge> back) {
        var layers = byLayer(nodes);
        int tallest = 0;
        for (var layer : layers) tallest = Math.max(tallest, layer.size());
        for (var layer : layers) {
            float offset = (tallest - layer.size()) * ROW_HEIGHT / 2f;
            for (var node : layer) {
                float inset = (CELL - node.size()) / 2f;
                node.x = node.layer * COLUMN_WIDTH + inset;
                node.y = offset + node.row * ROW_HEIGHT + inset;
            }
        }
        float nodesBottom = 0;
        float right = 0;
        for (var node : nodes) {
            nodesBottom = Math.max(nodesBottom, node.bottom());
            right = Math.max(right, node.right());
        }

        var routes = new LinkedHashMap<Edge, List<Point>>();
        int lane = 0;
        for (var edge : edges) {
            var from = nodes.get(edge.from());
            var to = nodes.get(edge.to());
            if (back.contains(edge) || to.x <= from.right()) {
                float laneY = nodesBottom + LANE_OFFSET + lane++ * LANE_STEP;
                routes.put(edge, List.of(new Point(from.centerX(), from.bottom()), new Point(from.centerX(), laneY),
                        new Point(to.centerX(), laneY), new Point(to.centerX(), to.bottom())));
            } else {
                float middle = (from.right() + to.x) / 2f;
                routes.put(edge, List.of(new Point(from.right(), from.centerY()), new Point(middle, from.centerY()),
                        new Point(middle, to.centerY()), new Point(to.x, to.centerY())));
            }
        }
        float bottom = lane == 0 ? nodesBottom : nodesBottom + LANE_OFFSET + (lane - 1) * LANE_STEP;

        float loopLeft = Float.MAX_VALUE;
        float loopTop = Float.MAX_VALUE;
        float loopRight = -Float.MAX_VALUE;
        for (var node : nodes) {
            if (node.role == Role.EXTERNAL) continue;
            loopLeft = Math.min(loopLeft, node.x);
            loopTop = Math.min(loopTop, node.y);
            loopRight = Math.max(loopRight, node.right());
        }
        if (loopLeft == Float.MAX_VALUE) {
            loopLeft = 0;
            loopTop = 0;
            loopRight = right;
        }
        var loopRegion = new Bounds(loopLeft - REGION_PADDING, loopTop - REGION_PADDING - 4,
                loopRight + REGION_PADDING, bottom + REGION_PADDING);
        var bounds = new Bounds(Math.min(0, loopRegion.left()), loopRegion.top(),
                Math.max(right, loopRegion.right()), loopRegion.bottom());
        return new UnencodedLoopGraph(nodes, edges, routes, bounds, loopRegion);
    }
}
