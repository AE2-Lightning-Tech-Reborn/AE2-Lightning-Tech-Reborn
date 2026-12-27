package com.moakiee.ae2lt.menu;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.*;
import com.moakiee.ae2lt.item.*;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.item.SmartFilterTree.Node;
import com.moakiee.ae2lt.registry.ModDataComponents;
import java.util.*;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Only server-resolved samples enter the filter. The client cannot submit an inventory stack. */
public final class SmartFilterEditor {
    // Page requests share the menu's action channel. Their presentation fields are
    // independent of the condition being edited, and never enter the saved document.
    public record Edit(int revision, String action, int index, int offset, int slot, String kind,
                       boolean fluid, String field, String op, String value) {
        public static Edit page(int revision, int index, int offset, int slot, String mode,
                                boolean reverse, String query, int requestId) {
            return new Edit(revision, "page", index, offset, slot, mode, reverse, query, Integer.toString(requestId), "");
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
    private SmartFilterItem.Evaluation evaluation;
    private final BitSet folded = new BitSet();
    private final List<Node> visible = new ArrayList<>();
    private final BitSet matches = new BitSet();
    private String search;
    private boolean reverse;
    private int focus;

    SmartFilterEditor() {}

    static boolean valid(Edit e, int revision) {
        return e != null && e.revision == revision && e.slot >= -2 && e.slot < 36
                && e.index >= 0 && e.index <= SmartFilterTree.MAX_NODES
                && e.offset >= 0 && e.offset <= SmartFilterTree.MAX_NODES
                && e.action != null && e.kind != null && e.kind.length() <= 16
                && e.field != null && e.field.length() <= 160 && e.op != null && e.op.length() <= 16
                && e.value != null && e.value.length() <= 192;
    }

    static AEKey sample(appeng.menu.AEBaseMenu menu, Edit e) {
        if (e.slot == -2) return menu instanceof TianshuCraftingTermMenu term ? term.sampleKey() : null;
        var stack = e.slot < 0 ? menu.getCarried() : menu.getPlayer().getInventory().getItem(e.slot);
        var generic = GenericStack.unwrapItemStack(stack);
        return generic == null ? AEItemKey.of(stack) : generic.what();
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
            evaluation = SmartFilterItem.evaluate(tree, access);
        } catch (IllegalArgumentException invalid) {
            tree = null;
            evaluation = null;
        }
    }

    private CompoundTag label(Node node, HolderLookup.Provider access) {
        var row = node.row;
        var result = new CompoundTag();
        for (var key : List.of("kind", "field", "op", "value"))
            if (row.contains(key, Tag.TAG_STRING)) result.putString(key, row.getString(key));
        result.putBoolean("fluid", row.getBoolean("fluid"));
        if (row.contains("sample")) {
            var sample = AEKey.fromTagGeneric(access, row.getCompound("sample"));
            if (sample != null) result.putString("id", sample.getId().toString());
        }
        return result;
    }

    private boolean matchesQuery(Node node, String query, HolderLookup.Provider access) {
        var row = label(node, access);
        for (var key : List.of("kind", "field", "op", "value", "id"))
            if (row.contains(key) && row.getString(key).toLowerCase(Locale.ROOT).contains(query)) return true;
        return false;
    }

    private void index(String query, boolean descending, HolderLookup.Provider access) {
        if (query.equals(search) && reverse == descending) return;
        search = query;
        reverse = descending;
        visible.clear();
        matches.clear();
        if (!query.isEmpty()) {
            for (var node : tree.nodes) {
                if (!matchesQuery(node, query, access)) continue;
                for (var p = node; p != null && !matches.get(p.index); p = p.parent) matches.set(p.index);
            }
        }
        collect(tree.root);
    }

    private void collect(Node node) {
        if (!search.isEmpty() && !matches.get(node.index)) return;
        visible.add(node);
        if (search.isEmpty() && folded.get(node.index)) return;
        for (var child : reverse ? node.children.reversed() : node.children) collect(child);
    }

    /** Search reveals ancestor paths. Folding and sorting are presentation state only.
     * Send just the visible labels, never the sample stacks or the entire expression. */
    String page(Edit e, ItemStack cell, AEKey sample, HolderLookup.Provider access) {
        load(cell, access);
        var out = new CompoundTag();
        out.putInt("version", e.revision);
        out.putString("request", e.op);
        out.putString("query", e.field);
        out.putBoolean("reverse", e.fluid);
        out.putInt("slot", e.slot);
        boolean invalid = evaluation == null || evaluation.rules() == Rules.INVALID;
        out.putBoolean("invalid", invalid);
        if (tree == null) return out.toString();
        out.putInt("total", tree.nodes.size() - 1);
        if (tree.fuzzy != null) out.putString("fuzzy", tree.fuzzy.name());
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
        index(e.field.toLowerCase(Locale.ROOT), e.fluid, access);
        int offset = e.kind.isEmpty() ? e.offset : Math.max(0, visible.indexOf(selected));
        offset = Math.min(offset, Math.max(0, visible.size() - 1)) / PAGE_SIZE * PAGE_SIZE;
        out.putInt("offset", offset);
        out.putInt("selected", target);
        out.putInt("matches", visible.size());
        if (sample != null) out.putBoolean("allow", !invalid && evaluation.hit(0, sample));
        var page = new ListTag();
        for (int i = offset; i < visible.size() && page.size() < PAGE_SIZE; i++) {
            var node = visible.get(i);
            var row = label(node, access);
            row.putInt("index", node.index);
            row.putInt("depth", node.depth);
            row.putInt("children", node.children.size());
            row.putBoolean("folded", search.isEmpty() && folded.get(node.index));
            if (node.parent != null) {
                row.putInt("parent", node.parent.index);
                var ancestor = node.parent;
                while (ancestor != null && ancestor.children.size() == 1) ancestor = ancestor.parent;
                row.putBoolean("clears", ancestor == null);
            }
            if (sample != null && !invalid) row.putBoolean("hit", evaluation.hit(node.index, sample));
            page.add(row);
        }
        out.put("rows", page);
        return out.toString();
    }

    private static Node leaf(Edit e, AEKey sample, HolderLookup.Provider access) {
        var node = new Node(e.kind);
        if (node.logic() || e.kind.equals("root")) throw new IllegalArgumentException();
        var row = node.row;
        row.putBoolean("fluid", e.kind.equals("sample") ? sample instanceof AEFluidKey : e.fluid);
        if (!e.kind.equals("sample")) row.putString("field", e.field);
        if (e.kind.equals("component") || e.kind.equals("nbt")) {
            row.putString("op", e.op);
            row.putString("value", e.value);
        }
        if (e.kind.equals("sample") || row.getString("op").equals("same")) {
            if (sample == null || sample instanceof AEItemKey item && item.getItem() instanceof ImportFilter)
                throw new IllegalArgumentException();
            row.put("sample", sample.toTagGeneric(access));
        }
        return node;
    }

    private static Node apply(SmartFilterTree draft, Edit e, AEKey sample, HolderLookup.Provider access) {
        var node = draft.nodes.get(e.index);
        var parent = node.parent;
        switch (e.action) {
            case "fuzzy" -> {
                int next = draft.fuzzy == null ? 0 : draft.fuzzy.ordinal() + 1;
                draft.fuzzy = next == FuzzyMode.values().length ? null : FuzzyMode.values()[next];
                return node;
            }
            case "add" -> {
                if (!node.acceptsChild()) return null;
                var child = leaf(e, sample, access);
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
                var replacement = node.logic() ? new Node(e.kind) : leaf(e, sample, access);
                replacement.children.addAll(node.children);
                parent.children.set(parent.children.indexOf(node), replacement);
                return replacement;
            }
            case "remove" -> {
                if (parent == null) return null;
                // Drop empty ancestors too. Never persist an empty NOT, AND or OR.
                while (parent != draft.root && parent.children.size() == 1) {
                    node = parent;
                    parent = node.parent;
                }
                parent.children.remove(node);
                return parent;
            }
            default -> { return null; }
        }
    }

    boolean change(Edit e, ItemStack cell, AEKey sample, HolderLookup.Provider access) {
        try {
            var draft = SmartFilterTree.read(SmartFilterItem.document(cell));
            if (e.index >= draft.nodes.size()) return false;
            var target = apply(draft, e, sample, access);
            if (target == null) return false;
            var stillFolded = draft.nodes.stream().filter(n -> folded.get(n.index)).toList();
            var data = draft.write();
            var validated = SmartFilterItem.evaluate(draft, access);
            if (validated.rules() == Rules.INVALID) return false;
            source = CustomData.of(data);
            cell.set(ModDataComponents.SMART_FILTER.get(), source);
            epoch = SmartFilterItem.epoch();
            tree = draft;
            evaluation = validated;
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
