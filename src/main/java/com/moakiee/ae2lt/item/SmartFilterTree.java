package com.moakiee.ae2lt.item;

import appeng.api.config.FuzzyMode;
import java.util.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

/** A single expression under a permanent root. The wire format is flat so NBT nesting
 * limits are independent of the expression depth and the contents of sample stacks. */
public final class SmartFilterTree {
    public static final int MAX_DEPTH = 32;
    public static final int MAX_NODES = 4096 + 1024;
    private static final int MAX_BYTES = 524288;

    public static final class Node {
        public final CompoundTag row;
        public final String kind;
        public final List<Node> children = new ArrayList<>();
        public Node parent;
        public int index, end, depth, leafCount;

        public Node(CompoundTag row) {
            this.row = row;
            kind = row.getStringOr("kind", "");
        }

        public Node(String kind) {
            this.row = new CompoundTag();
            this.kind = kind;
            row.putString("kind", kind);
        }

        public boolean logic() { return isLogic(kind); }
        public boolean acceptsChild() {
            return kind.equals("and") || kind.equals("or")
                    || (kind.equals("root") || kind.equals("not")) && children.isEmpty();
        }
    }

    public static boolean isLogic(String kind) {
        return kind.equals("and") || kind.equals("or") || kind.equals("not");
    }

    public final Node root = new Node("root");
    // Preorder indices are valid only for the current document revision.
    public final List<Node> nodes = new ArrayList<>();
    public FuzzyMode fuzzy;
    public int leaves;

    private SmartFilterTree() {}

    public static SmartFilterTree read(CompoundTag data) {
        if (!(data.get("rules") instanceof ListTag rows) || rows.size() > MAX_NODES
                || data.sizeInBytes() > MAX_BYTES) throw new IllegalArgumentException();
        var tree = new SmartFilterTree();
        if (data.contains("fuzzy")) tree.fuzzy = FuzzyMode.valueOf(data.getStringOr("fuzzy", ""));
        switch (data.getIntOr("version", 0)) {
            case 1 -> tree.readLegacy(data, rows);
            case 2 -> {
                var path = new Node[MAX_DEPTH + 1];
                path[0] = tree.root;
                int previous = 0;
                for (var entry : rows) {
                    if (!(entry instanceof CompoundTag row) || !(row.get("depth") instanceof net.minecraft.nbt.ByteTag))
                        throw new IllegalArgumentException();
                    int depth = row.getByteOr("depth", (byte)0);
                    if (depth < 1 || depth > MAX_DEPTH || depth > previous + 1) throw new IllegalArgumentException();
                    var node = new Node(row);
                    path[depth - 1].children.add(node);
                    path[depth] = node;
                    previous = depth;
                }
            }
            default -> throw new IllegalArgumentException();
        }
        tree.reindex();
        return tree;
    }

    private void readLegacy(CompoundTag data, ListTag rows) {
        if (rows.isEmpty()) return;
        var groups = new LinkedHashMap<Integer, Node>();
        for (var entry : rows) {
            if (!(entry instanceof CompoundTag row)) throw new IllegalArgumentException();
            int id = row.getIntOr("group", 0);
            var leaf = new Node(row);
            if (id < 0 || id > 4095 || leaf.logic()) throw new IllegalArgumentException();
            groups.computeIfAbsent(id, key -> new Node(data.getBooleanOr("and" + key, false) ? "and" : "or"))
                    .children.add(leaf);
        }
        if (groups.size() > 512) throw new IllegalArgumentException();
        var outer = new Node(data.getBooleanOr("all", false) ? "and" : "or");
        for (var group : groups.values())
            outer.children.add(group.children.size() == 1 ? group.children.getFirst() : group);
        var expression = outer.children.size() == 1 ? outer.children.getFirst() : outer;
        if (data.getBooleanOr("inverse", false)) {
            var not = new Node("not");
            not.children.add(expression);
            expression = not;
        }
        root.children.add(expression);
    }

    private void reindex() {
        nodes.clear();
        leaves = 0;
        visit(root, null, 0);
        if (leaves > 4096 || nodes.size() - 1 - leaves > 1024) throw new IllegalArgumentException();
    }

    private void visit(Node node, Node parent, int depth) {
        if (depth > MAX_DEPTH || nodes.size() > MAX_NODES) throw new IllegalArgumentException();
        int count = node.children.size();
        int before = leaves;
        boolean valid = switch (node.kind) {
            case "root" -> node == root && count <= 1;
            case "not" -> count <= 1;
            case "and", "or" -> true;
            case "sample", "id", "tag", "component", "nbt" -> {
                leaves++;
                yield count == 0;
            }
            default -> false;
        };
        if (!valid) throw new IllegalArgumentException();
        node.parent = parent;
        node.index = nodes.size();
        node.depth = depth;
        nodes.add(node);
        for (var child : node.children) visit(child, node, depth + 1);
        node.end = nodes.size();
        node.leafCount = leaves - before;
    }

    /** Revalidate every edge before an edited tree can be compiled or persisted. */
    public CompoundTag write() {
        reindex();
        var out = new CompoundTag();
        out.putInt("version", 2);
        if (fuzzy != null) out.putString("fuzzy", fuzzy.name());
        var rows = new ListTag();
        for (var node : nodes) {
            if (node == root) continue;
            var row = node.row.copy();
            row.remove("group");
            row.putByte("depth", (byte)node.depth);
            rows.add(row);
        }
        out.put("rules", rows);
        if (out.sizeInBytes() > MAX_BYTES) throw new IllegalArgumentException();
        return out;
    }
}
