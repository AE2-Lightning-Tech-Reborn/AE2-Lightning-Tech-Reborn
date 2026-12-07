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
    private static final int MIN_GAP = 32;
    private static final int RUN_SPACING = 6;
    private static final int RUN_MARGIN_LEFT = 3;
    private static final int RUN_MARGIN_RIGHT = 9;
    private static final int WAYPOINT_GAP = 7;
    private static final float PORT_SPACING = 7;
    private static final float SNAP_DISTANCE = 6;
    static final int ROW_HEIGHT = CELL + 14;
    private static final int LANE_OFFSET = 10;
    private static final int LANE_STEP = 10;
    private static final int LOOP_EXIT = -1;
    private static final int LOOP_ENTRY = -2;
    private static final int REGION_PADDING = 7;
    private static final int REGION_HEADER = 6;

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

    /**
     * One layout row slot: a real card, or a waypoint that carries a long edge through an
     * intermediate column so it never runs across the cards in between.
     */
    private static final class Slot {
        final @Nullable Node node;
        final int layer;
        final int id;
        int row;
        float centerY;

        Slot(@Nullable Node node, int layer, int id) {
            this.node = node;
            this.layer = layer;
            this.id = id;
        }

        float half() {
            return node == null ? 0 : CELL / 2f;
        }
    }

    /** One vertical run of an edge: {@code hop} is its chain index, or a loop exit/entry marker. */
    private record Hop(Edge edge, int hop) {
    }

    /** Runs in one gap sort left to right by group (entries, forward, exits), then by order. */
    private record GapRun(Hop hop, int group, float order) {
    }

    private static void orderLayers(List<List<Slot>> layers, Map<Slot, List<Slot>> neighbours) {
        for (var layer : layers) {
            for (int i = 0; i < layer.size(); i++) layer.get(i).row = i;
        }
        // Alternating barycenter sweeps keep each card near the cards it connects to.
        for (int sweep = 0; sweep < 8; sweep++) {
            for (int l = 0; l < layers.size(); l++) {
                var layer = layers.get(sweep % 2 == 0 ? l : layers.size() - 1 - l);
                var center = new HashMap<Slot, Double>();
                for (var slot : layer) {
                    var others = neighbours.getOrDefault(slot, List.of());
                    double sum = 0;
                    for (var other : others) sum += other.row;
                    center.put(slot, others.isEmpty() ? slot.row : sum / others.size());
                }
                layer.sort(Comparator.<Slot>comparingDouble(center::get).thenComparingInt(slot -> slot.id));
                for (int i = 0; i < layer.size(); i++) layer.get(i).row = i;
            }
        }
        // Then swap neighbours wherever that removes crossings the averages could not see.
        for (int pass = 0; pass < 16; pass++) {
            boolean improved = false;
            for (var layer : layers) {
                for (int i = 0; i + 1 < layer.size(); i++) {
                    var upper = layer.get(i);
                    var lower = layer.get(i + 1);
                    if (crossings(lower, upper, neighbours) < crossings(upper, lower, neighbours)) {
                        layer.set(i, lower);
                        layer.set(i + 1, upper);
                        lower.row = i;
                        upper.row = i + 1;
                        improved = true;
                    }
                }
            }
            if (!improved) break;
        }
    }

    /** Edge crossings between two slots of one layer when {@code upper} sits directly above {@code lower}. */
    private static int crossings(Slot upper, Slot lower, Map<Slot, List<Slot>> neighbours) {
        int count = 0;
        for (var a : neighbours.getOrDefault(upper, List.of())) {
            for (var b : neighbours.getOrDefault(lower, List.of())) {
                if (a.layer == b.layer && a.row > b.row) count++;
            }
        }
        return count;
    }

    /**
     * Moves every slot toward the average height of its neighbours while keeping the layer order
     * and minimum spacing, so edges run straight wherever the order allows.
     */
    private static void assignHeights(List<List<Slot>> layers, Map<Slot, List<Slot>> neighbours) {
        for (var layer : layers) {
            float y = 0;
            for (int i = 0; i < layer.size(); i++) {
                if (i > 0) y += separation(layer.get(i - 1), layer.get(i));
                layer.get(i).centerY = y;
            }
        }
        for (int sweep = 0; sweep < 16; sweep++) {
            for (int l = 0; l < layers.size(); l++) {
                var layer = layers.get(sweep % 2 == 0 ? l : layers.size() - 1 - l);
                int count = layer.size();
                var offset = new float[count];
                var shifted = new float[count];
                for (int i = 0; i < count; i++) {
                    var slot = layer.get(i);
                    if (i > 0) offset[i] = offset[i - 1] + separation(layer.get(i - 1), slot);
                    var others = neighbours.getOrDefault(slot, List.of());
                    float target = slot.centerY;
                    if (!others.isEmpty()) {
                        target = 0;
                        for (var other : others) target += other.centerY;
                        target /= others.size();
                    }
                    shifted[i] = target - offset[i];
                }
                var placed = nonDecreasing(shifted);
                for (int i = 0; i < count; i++) layer.get(i).centerY = placed[i] + offset[i];
            }
        }
        float top = Float.MAX_VALUE;
        for (var layer : layers) {
            for (var slot : layer) top = Math.min(top, slot.centerY - slot.half());
        }
        for (var layer : layers) {
            for (var slot : layer) slot.centerY -= top;
        }
    }

    /** Closest non-decreasing sequence in the least-squares sense (pool adjacent violators). */
    private static float[] nonDecreasing(float[] values) {
        var mean = new float[values.length];
        var size = new int[values.length];
        int blocks = 0;
        for (float value : values) {
            mean[blocks] = value;
            size[blocks++] = 1;
            while (blocks > 1 && mean[blocks - 2] > mean[blocks - 1]) {
                int merged = size[blocks - 2] + size[blocks - 1];
                mean[blocks - 2] = (mean[blocks - 2] * size[blocks - 2] + mean[blocks - 1] * size[blocks - 1]) / merged;
                size[blocks - 2] = merged;
                blocks--;
            }
        }
        var result = new float[values.length];
        int index = 0;
        for (int block = 0; block < blocks; block++) {
            for (int i = 0; i < size[block]; i++) result[index++] = mean[block];
        }
        return result;
    }

    private static float separation(Slot a, Slot b) {
        return a.half() + b.half() + (a.node != null && b.node != null ? ROW_HEIGHT - CELL : WAYPOINT_GAP);
    }

    /** Width of the gap after a column, wide enough for every vertical run and the arrowheads. */
    private static float gapWidth(Map<Integer, Integer> runCounts, int gap) {
        return Math.max(MIN_GAP, (runCounts.getOrDefault(gap, 0) + 1) * RUN_SPACING + RUN_MARGIN_LEFT
                + RUN_MARGIN_RIGHT);
    }

    private static UnencodedLoopGraph place(List<Node> nodes, List<Edge> edges, Set<Edge> back) {
        var forward = new ArrayList<Edge>();
        var looping = new ArrayList<Edge>();
        for (var edge : edges) {
            var from = nodes.get(edge.from());
            var to = nodes.get(edge.to());
            if (back.contains(edge) || to.layer <= from.layer) looping.add(edge);
            else forward.add(edge);
        }

        // Long forward edges get a waypoint in every column they pass, so ordering reserves room for them.
        var slots = new ArrayList<Slot>();
        for (var node : nodes) slots.add(new Slot(node, node.layer, slots.size()));
        var chains = new HashMap<Edge, List<Slot>>();
        var neighbours = new HashMap<Slot, List<Slot>>();
        var runCounts = new HashMap<Integer, Integer>();
        for (var edge : forward) {
            var chain = new ArrayList<Slot>();
            chain.add(slots.get(edge.from()));
            for (int layer = nodes.get(edge.from()).layer + 1; layer < nodes.get(edge.to()).layer; layer++) {
                var waypoint = new Slot(null, layer, slots.size());
                slots.add(waypoint);
                chain.add(waypoint);
            }
            chain.add(slots.get(edge.to()));
            for (int i = 1; i < chain.size(); i++) {
                neighbours.computeIfAbsent(chain.get(i - 1), ignored -> new ArrayList<>()).add(chain.get(i));
                neighbours.computeIfAbsent(chain.get(i), ignored -> new ArrayList<>()).add(chain.get(i - 1));
                runCounts.merge(chain.get(i).layer - 1, 1, Integer::sum);
            }
            chains.put(edge, chain);
        }
        for (var edge : looping) {
            runCounts.merge(nodes.get(edge.from()).layer, 1, Integer::sum);
            runCounts.merge(nodes.get(edge.to()).layer - 1, 1, Integer::sum);
        }
        int maxLayer = 0;
        for (var slot : slots) maxLayer = Math.max(maxLayer, slot.layer);
        var layers = new ArrayList<List<Slot>>();
        for (int i = 0; i <= maxLayer; i++) layers.add(new ArrayList<>());
        for (var slot : slots) layers.get(slot.layer).add(slot);
        orderLayers(layers, neighbours);
        assignHeights(layers, neighbours);

        // Columns are spaced by how many runs their gap carries; gap -1 sits left of the first column.
        var columnX = new float[maxLayer + 1];
        for (int l = 1; l <= maxLayer; l++) columnX[l] = columnX[l - 1] + CELL + gapWidth(runCounts, l - 1);
        float nodesBottom = 0;
        float right = 0;
        for (var slot : slots) {
            nodesBottom = Math.max(nodesBottom, slot.centerY + slot.half());
            var node = slot.node;
            if (node == null) continue;
            node.row = slot.row;
            node.x = columnX[node.layer] + (CELL - node.size()) / 2f;
            node.y = slot.centerY - node.size() / 2f;
            right = Math.max(right, node.right());
        }

        // Forward edges bend only inside the gaps between columns. Loop-back edges leave through the
        // gap after their source, drop to a lane below all cards and climb back up in the gap before
        // their target, so they never cross a card.
        var exitPort = new HashMap<Edge, Float>();
        var entryPort = new HashMap<Edge, Float>();
        for (var node : nodes) {
            var out = new ArrayList<Edge>();
            var in = new ArrayList<Edge>();
            for (var edge : edges) {
                if (edge.from() == node.id) out.add(edge);
                if (edge.to() == node.id) in.add(edge);
            }
            out.sort(Comparator.comparingDouble(edge -> neighbourY(edge, chains, true)));
            in.sort(Comparator.comparingDouble(edge -> neighbourY(edge, chains, false)));
            for (int i = 0; i < out.size(); i++) exitPort.put(out.get(i), port(node, i, out.size()));
            for (int i = 0; i < in.size(); i++) entryPort.put(in.get(i), port(node, i, in.size()));
        }

        // A nearly level edge between neighbouring columns is drawn straight: the end that owns no other
        // edge on that side slides to meet the other, instead of leaving a one-pixel step.
        for (var edge : forward) {
            if (chains.get(edge).size() != 2) continue;
            var from = nodes.get(edge.from());
            var to = nodes.get(edge.to());
            float fromY = exitPort.get(edge);
            float toY = entryPort.get(edge);
            if (Math.abs(fromY - toY) < 0.5f || Math.abs(fromY - toY) > SNAP_DISTANCE) continue;
            if (degree(edges, to.id, false) == 1 && fits(to, fromY)) entryPort.put(edge, fromY);
            else if (degree(edges, from.id, true) == 1 && fits(from, toY)) exitPort.put(edge, toY);
        }

        // Loops whose ends sit higher take deeper lanes, so the lanes nest instead of crossing.
        looping.sort(Comparator.<Edge>comparingDouble(edge -> -(exitPort.get(edge) + entryPort.get(edge)))
                .thenComparingInt(edges::indexOf));
        var laneY = new HashMap<Edge, Float>();
        for (int i = 0; i < looping.size(); i++) {
            laneY.put(looping.get(i), nodesBottom + LANE_OFFSET + i * LANE_STEP);
        }

        // Every bending run in a gap gets its own column. Rising runs sit left of falling ones, and
        // within each direction the run that starts further out sits further right, so runs whose
        // spans only partly overlap never cross.
        var gapRuns = new HashMap<Integer, List<GapRun>>();
        for (var edge : forward) {
            var chain = chains.get(edge);
            for (int i = 1; i < chain.size(); i++) {
                float from = i == 1 ? exitPort.get(edge) : chain.get(i - 1).centerY;
                float to = i == chain.size() - 1 ? entryPort.get(edge) : chain.get(i).centerY;
                if (Math.abs(to - from) < 0.5f) continue;
                float order = to < from ? from - 1e6f : -from;
                gapRuns.computeIfAbsent(chain.get(i).layer - 1, ignored -> new ArrayList<>())
                        .add(new GapRun(new Hop(edge, i), 1, order + to * 1e-4f));
            }
        }
        for (var edge : looping) {
            float lane = laneY.get(edge);
            gapRuns.computeIfAbsent(nodes.get(edge.from()).layer, ignored -> new ArrayList<>())
                    .add(new GapRun(new Hop(edge, LOOP_EXIT), 2, lane - exitPort.get(edge)));
            gapRuns.computeIfAbsent(nodes.get(edge.to()).layer - 1, ignored -> new ArrayList<>())
                    .add(new GapRun(new Hop(edge, LOOP_ENTRY), 0, entryPort.get(edge) - lane));
        }
        var runX = new HashMap<Hop, Float>();
        for (var gap : gapRuns.entrySet()) {
            var runs = gap.getValue();
            runs.sort(Comparator.comparingInt(GapRun::group).thenComparingDouble(GapRun::order));
            int index = gap.getKey();
            float gapLeft = index < 0 ? -gapWidth(runCounts, index) : columnX[index] + CELL;
            // Runs keep clear of the next column so every arrowhead has a straight lead-in.
            float lo = gapLeft + RUN_MARGIN_LEFT;
            float hi = gapLeft + gapWidth(runCounts, index) - RUN_MARGIN_RIGHT;
            for (int i = 0; i < runs.size(); i++) {
                runX.put(runs.get(i).hop(), lo + (hi - lo) * (i + 1) / (runs.size() + 1));
            }
        }

        var routes = new LinkedHashMap<Edge, List<Point>>();
        for (var edge : edges) {
            var from = nodes.get(edge.from());
            var to = nodes.get(edge.to());
            float fromY = exitPort.get(edge);
            float toY = entryPort.get(edge);
            var points = new ArrayList<Point>();
            points.add(new Point(from.right(), fromY));
            if (laneY.containsKey(edge)) {
                float exitX = runX.get(new Hop(edge, LOOP_EXIT));
                float entryX = runX.get(new Hop(edge, LOOP_ENTRY));
                float lane = laneY.get(edge);
                points.add(new Point(exitX, fromY));
                points.add(new Point(exitX, lane));
                points.add(new Point(entryX, lane));
                points.add(new Point(entryX, toY));
            } else {
                var chain = chains.get(edge);
                float y = fromY;
                for (int i = 1; i < chain.size(); i++) {
                    float nextY = i == chain.size() - 1 ? toY : chain.get(i).centerY;
                    var x = runX.get(new Hop(edge, i));
                    if (x != null) {
                        points.add(new Point(x, y));
                        points.add(new Point(x, nextY));
                    }
                    y = nextY;
                }
            }
            points.add(new Point(to.x, toY));
            routes.put(edge, simplify(points));
        }
        float bottom = looping.isEmpty() ? nodesBottom
                : nodesBottom + LANE_OFFSET + (looping.size() - 1) * LANE_STEP;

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
        for (var edge : looping) {
            loopLeft = Math.min(loopLeft, runX.get(new Hop(edge, LOOP_ENTRY)));
            loopRight = Math.max(loopRight, runX.get(new Hop(edge, LOOP_EXIT)));
        }
        var loopRegion = new Bounds(loopLeft - REGION_PADDING, loopTop - REGION_PADDING - REGION_HEADER,
                loopRight + REGION_PADDING, bottom + REGION_PADDING);
        float left = Math.min(0, loopRegion.left());
        float top = loopRegion.top();
        for (var node : nodes) top = Math.min(top, node.y);
        for (var route : routes.values()) {
            for (var point : route) {
                left = Math.min(left, point.x());
                right = Math.max(right, point.x());
            }
        }
        var bounds = new Bounds(left, top, Math.max(right, loopRegion.right()), loopRegion.bottom());
        return new UnencodedLoopGraph(nodes, edges, routes, bounds, loopRegion);
    }

    /** Y of the next card or waypoint along the edge; loop-back neighbours sort below everything. */
    private static double neighbourY(Edge edge, Map<Edge, List<Slot>> chains, boolean outgoing) {
        var chain = chains.get(edge);
        if (chain == null) return 1e9 + (outgoing ? edge.to() : edge.from());
        return chain.get(outgoing ? 1 : chain.size() - 2).centerY;
    }

    private static int degree(List<Edge> edges, int node, boolean outgoing) {
        int count = 0;
        for (var edge : edges) if ((outgoing ? edge.from() : edge.to()) == node) count++;
        return count;
    }

    /** Whether an edge can meet this card's side at {@code y} without its arrowhead overhanging a corner. */
    private static boolean fits(Node node, float y) {
        return y >= node.y + 4 && y <= node.bottom() - 4;
    }

    /** Spreads several edges along one side of a card, far enough apart that arrowheads never touch. */
    private static float port(Node node, int index, int count) {
        if (count == 1) return node.centerY();
        float span = Math.min(node.size() - 6, (count - 1) * PORT_SPACING);
        return node.centerY() - span / 2 + span * index / (count - 1);
    }

    /** Drops zero-length and collinear points so straight edges are drawn without false corners. */
    private static List<Point> simplify(List<Point> points) {
        var result = new ArrayList<Point>();
        for (var point : points) {
            if (!result.isEmpty()) {
                var last = result.get(result.size() - 1);
                if (Math.abs(last.x() - point.x()) < 0.01f && Math.abs(last.y() - point.y()) < 0.01f) continue;
            }
            if (result.size() >= 2) {
                var a = result.get(result.size() - 2);
                int last = result.size() - 1;
                var b = result.get(last);
                boolean straight = (Math.abs(a.x() - b.x()) < 0.01f && Math.abs(b.x() - point.x()) < 0.01f)
                        || (Math.abs(a.y() - b.y()) < 0.01f && Math.abs(b.y() - point.y()) < 0.01f);
                if (straight) result.remove(last);
            }
            result.add(point);
        }
        return List.copyOf(result);
    }
}
