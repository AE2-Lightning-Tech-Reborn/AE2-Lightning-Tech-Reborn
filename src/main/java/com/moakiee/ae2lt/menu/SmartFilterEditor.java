package com.moakiee.ae2lt.menu;

import appeng.api.stacks.AEKeyTypes;
import com.moakiee.ae2lt.item.*;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.item.SmartFilterTree.Node;
import com.moakiee.ae2lt.registry.ModDataComponents;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public final class SmartFilterEditor {
    public record Edit(int revision, String action, int index, int offset, String kind, String keyType,
                       String field, String op, String value, boolean reverse) {
        public static Edit page(int revision, int index, int offset, String mode,
                                boolean reverse, String query, int requestId) {
            return new Edit(revision, "page", index, offset, mode, "", query, Integer.toString(requestId), "", reverse);
        }

        public static Edit node(int revision, String action, int index, String kind) {
            return new Edit(revision, action, index, 0, kind, "", "", "", "", false);
        }

        public static Edit move(int revision, int index, int target, String placement) {
            return new Edit(revision, "move", index, target, placement, "", "", "", "", false);
        }

        public static Edit condition(int revision, String action, int index, String kind, String keyType,
                                     String field, String op, String value) {
            return new Edit(revision, action, index, 0, kind, keyType, field, op, value, false);
        }
    }

    public interface View {
        int revision();
        String page();
        boolean invalid();
        void smart(Edit edit);
    }

    public static final int PAGE_SIZE = 7;
    private CustomData source;
    private int epoch = -1;
    private SmartFilterTree tree;
    private boolean invalid;
    private final BitSet folded = new BitSet();
    private final List<Node> visible = new ArrayList<>();
    private int[] guides;
    private final BitSet matches = new BitSet();
    private String search;
    private boolean reverse;
    private int focus;

    SmartFilterEditor() {}

    static boolean valid(Edit e, int revision) {
        return e != null && e.action != null && e.revision == revision
                && e.index >= 0 && e.index <= SmartFilterTree.MAX_NODES
                && e.offset >= 0 && e.offset <= SmartFilterTree.MAX_NODES
                && e.keyType != null && e.keyType.length() <= 160
                && e.kind != null && e.kind.length() <= 16
                && e.field != null && e.field.length() <= 160 && e.op != null && e.op.length() <= 16
                && e.value != null && e.value.length() <= 192;
    }

    private void load(ItemStack cell, HolderLookup.Provider access) {
        var current = cell.get(ModDataComponents.SMART_FILTER.get());
        if (epoch == SmartFilterItem.epoch() && current == source) return;
        if (current != source) {
            folded.clear();
            focus = 0;
        }
        source = current;
        epoch = SmartFilterItem.epoch();
        search = null;
        try {
            tree = SmartFilterTree.read(SmartFilterItem.document(cell));
            invalid = SmartFilterItem.compile(tree, access) == Rules.INVALID;
        } catch (IllegalArgumentException malformed) {
            tree = null;
            invalid = true;
        }
    }

    private CompoundTag label(Node node) {
        var row = node.row;
        var result = new CompoundTag();
        for (var key : List.of("kind", "field", "op", "value"))
            if (row.contains(key, Tag.TAG_STRING)) result.putString(key, row.getString(key));
        if (node.kind.equals("tag") || node.kind.equals("id")) {
            result.putString("kind", "id");
            String field = row.getString("field");
            if (node.kind.equals("tag") && !field.startsWith("#")) result.putString("field", "#" + field);
            if (row.contains("keyType")) result.putString("keyType", row.getString("keyType"));
            else result.putString("keyType", SmartFilterItem.keyType(row).getId().toString());
        } else if (node.kind.equals("sample") || node.kind.equals("component")
                || node.kind.equals("nbt") && !row.getBoolean("keyNbt")) {
            result.putString("kind", "legacy");
            result.remove("op");
            result.remove("value");
        }
        return result;
    }

    private boolean matchesQuery(Node node, String query) {
        var row = label(node);
        for (var key : List.of("kind", "field", "op", "value", "keyType"))
            if (row.contains(key) && row.getString(key).toLowerCase(Locale.ROOT).contains(query)) return true;
        return false;
    }

    private void index(String query, boolean descending) {
        if (query.equals(search) && reverse == descending) return;
        search = query;
        reverse = descending;
        visible.clear();
        matches.clear();
        if (!query.isEmpty()) {
            for (var node : tree.nodes) {
                if (!matchesQuery(node, query)) continue;
                for (var p = node; p != null && !matches.get(p.index); p = p.parent) matches.set(p.index);
            }
        }
        guides = new int[tree.nodes.size()];
        if (query.isEmpty() || matches.get(0)) collect(tree.root, 0);
    }

    private void collect(Node node, int mask) {
        visible.add(node);
        guides[node.index] = mask;
        if (search.isEmpty() && folded.get(node.index)) return;
        var children = reverse ? node.children.reversed() : node.children;
        int last = children.size() - 1;
        while (last >= 0 && !search.isEmpty() && !matches.get(children.get(last).index)) last--;
        for (int index = 0; index <= last; index++) {
            var child = children.get(index);
            if (search.isEmpty() || matches.get(child.index))
                collect(child, index == last ? mask : mask | (1 << node.depth));
        }
    }

    String page(Edit e, ItemStack cell, HolderLookup.Provider access) {
        load(cell, access);
        var out = new CompoundTag();
        out.putInt("version", e.revision);
        out.putString("request", e.op);
        out.putString("query", e.field);
        out.putBoolean("reverse", e.reverse);
        out.putBoolean("invalid", invalid);
        if (tree == null) return out.toString();
        out.putInt("total", tree.nodes.size() - 1);
        out.putInt("leaves", tree.leaves);
        int target = e.kind.equals("follow") ? focus : e.index;
        if (target >= tree.nodes.size()) target = 0;
        var selected = tree.nodes.get(target);
        if (e.kind.equals("fold") && e.field.isEmpty() && !selected.children.isEmpty()) {
            folded.flip(target);
            search = null;
        } else if (e.kind.equals("focus") || e.kind.equals("follow")) {
            for (var p = selected.parent; p != null; p = p.parent) folded.clear(p.index);
            search = null;
        }
        index(e.field.toLowerCase(Locale.ROOT), e.reverse);
        int offset = e.kind.isEmpty() ? e.offset : Math.max(0, visible.indexOf(selected));
        offset = Math.min(offset, Math.max(0, visible.size() - 1)) / PAGE_SIZE * PAGE_SIZE;
        out.putInt("offset", offset);
        out.putInt("selected", target);
        out.putInt("matches", visible.size());
        var page = new ListTag();
        for (int i = offset; i < visible.size() && page.size() < PAGE_SIZE; i++) {
            var node = visible.get(i);
            var row = label(node);
            row.putInt("index", node.index);
            row.putInt("end", node.end);
            row.putInt("guides", guides[node.index]);
            row.putInt("depth", node.depth);
            row.putInt("children", node.children.size());
            row.putBoolean("empty", node.logic() && node.leafCount == 0);
            row.putBoolean("folded", search.isEmpty() && folded.get(node.index));
            if (node.parent != null) {
                row.putInt("parent", node.parent.index);
                row.putBoolean("siblings", node.parent.kind.equals("and") || node.parent.kind.equals("or"));
                row.putBoolean("clears", node.leafCount > 0 && node.leafCount == tree.leaves);
            }
            page.add(row);
        }
        out.put("rows", page);
        return out.toString();
    }

    private static Node leaf(Edit edit) {
        var node = new Node(edit.kind);
        if (edit.field.isBlank()) throw new IllegalArgumentException();
        node.row.putString("field", edit.field);
        switch (edit.kind) {
            case "id" -> {
                var id = ResourceLocation.tryParse(edit.keyType);
                if (id == null) throw new IllegalArgumentException();
                var type = AEKeyTypes.get(id);
                node.row.putString("keyType", type.getId().toString());
            }
            case "nbt" -> {
                if (!SmartFilterItem.NBT_OPERATORS.contains(edit.op)) throw new IllegalArgumentException();
                node.row.putBoolean("keyNbt", true);
                node.row.putString("op", edit.op);
                node.row.putString("value", edit.value);
            }
            default -> throw new IllegalArgumentException();
        }
        return node;
    }

    private static Node move(SmartFilterTree draft, Node node, Edit edit) {
        if (node.parent == null || edit.offset >= draft.nodes.size()) return null;
        var target = draft.nodes.get(edit.offset);
        if (target.index >= node.index && target.index < node.end) return null;
        boolean inside = edit.kind.equals("inside");
        if (!inside && !edit.kind.equals("before") && !edit.kind.equals("after")) return null;
        var destination = inside ? target : target.parent;
        if (destination == null || !destination.acceptsChild()) return null;
        node.parent.children.remove(node);
        int position = inside ? destination.children.size() : destination.children.indexOf(target);
        if (edit.kind.equals("after")) position++;
        destination.children.add(position, node);
        return node;
    }

    private static Node apply(SmartFilterTree draft, Edit e) {
        var node = draft.nodes.get(e.index);
        var parent = node.parent;
        switch (e.action) {
            case "move" -> { return move(draft, node, e); }
            case "add" -> {
                if (!node.acceptsChild()) return null;
                var child = SmartFilterTree.isLogic(e.kind) ? new Node(e.kind) : leaf(e);
                node.children.add(child);
                return child;
            }
            case "wrap" -> {
                if (parent == null || !SmartFilterTree.isLogic(e.kind)) return null;
                var wrapper = new Node(e.kind);
                wrapper.children.add(node);
                parent.children.set(parent.children.indexOf(node), wrapper);
                return wrapper;
            }
            case "unwrap" -> {
                if (!node.logic() || node.children.size() != 1) return null;
                var child = node.children.getFirst();
                parent.children.set(parent.children.indexOf(node), child);
                return child;
            }
            case "replace" -> {
                if (parent == null || node.logic() != SmartFilterTree.isLogic(e.kind)) return null;
                var replacement = node.logic() ? new Node(e.kind) : leaf(e);
                replacement.children.addAll(node.children);
                parent.children.set(parent.children.indexOf(node), replacement);
                return replacement;
            }
            case "remove" -> {
                if (parent == null) return null;
                parent.children.remove(node);
                return parent;
            }
            default -> { return null; }
        }
    }

    boolean change(Edit e, ItemStack cell, HolderLookup.Provider access) {
        try {
            var draft = SmartFilterTree.read(SmartFilterItem.document(cell));
            if (e.index >= draft.nodes.size()) return false;
            var target = apply(draft, e);
            if (target == null) return false;
            var stillFolded = draft.nodes.stream().filter(n -> folded.get(n.index)).toList();
            var data = draft.write();
            if (SmartFilterItem.compile(draft, access) == Rules.INVALID) return false;
            source = CustomData.of(data);
            cell.set(ModDataComponents.SMART_FILTER.get(), source);
            epoch = SmartFilterItem.epoch();
            tree = draft;
            invalid = false;
            search = null;
            folded.clear();
            for (var n : stillFolded)
                if (n.index < tree.nodes.size() && tree.nodes.get(n.index) == n) folded.set(n.index);
            focus = target.index;
            return true;
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }
}
