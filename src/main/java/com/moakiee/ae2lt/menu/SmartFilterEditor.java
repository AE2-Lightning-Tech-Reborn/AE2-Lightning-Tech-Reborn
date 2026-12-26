package com.moakiee.ae2lt.menu;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.*;
import com.moakiee.ae2lt.item.*;
import com.moakiee.ae2lt.registry.ModDataComponents;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.*;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** Only server-resolved samples enter the filter. The client cannot submit an inventory stack. */
public final class SmartFilterEditor {
    public record Edit(int revision, String action, int index, int group, int slot, String kind,
                       boolean fluid, String field, String op, String value) {
        public static final net.minecraft.network.codec.StreamCodec<net.minecraft.network.RegistryFriendlyByteBuf, Edit> STREAM_CODEC =
                net.minecraft.network.codec.StreamCodec.of(
                (buf, value) -> {
                    buf.writeVarInt(value.revision());
                    buf.writeUtf(value.action());
                    buf.writeVarInt(value.index());
                    buf.writeVarInt(value.group());
                    buf.writeVarInt(value.slot());
                    buf.writeUtf(value.kind());
                    buf.writeBoolean(value.fluid());
                    buf.writeUtf(value.field());
                    buf.writeUtf(value.op());
                    buf.writeUtf(value.value());
                }, buf -> new Edit(buf.readVarInt(), buf.readUtf(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUtf(), buf.readBoolean(), buf.readUtf(), buf.readUtf(), buf.readUtf()));
    }
    // Menu-local only. CustomData is immutable. A component change or a reload invalidates
    // every cached decision including the negative preview for the selected group.
    private CustomData source;
    private int epoch = -1;
    private CompoundTag document;
    private OverloadedFilterComponentItem.Rules compiled, groupPreview;
    private int previewId;
    private final Map<Integer,List<Integer>> groups = new TreeMap<>();
    private final BitSet occupied = new BitSet();
    private String search;
    private ListTag rules;

    SmartFilterEditor() {}

    private void load(ItemStack cell, HolderLookup.Provider access) {
        var current = cell.get(ModDataComponents.SMART_FILTER.get());
        if (document != null && current == source && epoch == SmartFilterItem.epoch()) return;
        source = current;
        epoch = SmartFilterItem.epoch();
        document = SmartFilterItem.document(cell);
        rules = document.getListOrEmpty("rules");
        compiled = SmartFilterItem.compile(document, access);
        groupPreview = null;
        search = null;
    }

    private CompoundTag label(int index, HolderLookup.Provider access) {
        var row = rules.getCompoundOrEmpty(index);
        var result = new CompoundTag();
        for (var key : List.of("kind","field","fluid","op","value"))
            if (row.contains(key)) result.put(key,row.get(key));
        if (row.contains("sample")) {
            var sample = com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(access,row.getCompoundOrEmpty("sample"));
            if (sample != null) result.putString("id",sample.getId().toString());
        }
        result.putInt("index",index);
        return result;
    }

    private boolean matchesQuery(int index, String query, HolderLookup.Provider access) {
        var row = label(index, access);
        for (var key : List.of("kind", "field", "op", "value", "id")) {
            if (row.contains(key) && row.getStringOr(key, "").toLowerCase(Locale.ROOT).contains(query)) return true;
        }
        return false;
    }

    private void index(String query, HolderLookup.Provider access) {
        if (query.equals(search)) return;
        search = query;
        groups.clear();
        occupied.clear();
        for (int i = 0; i < rules.size(); i++) {
            int group = rules.getCompoundOrEmpty(i).getIntOr("group", 0);
            if (group < 0 || group > 4095) continue;
            occupied.set(group);
            if (!query.isEmpty() && !matchesQuery(i, query, access)) continue;
            groups.computeIfAbsent(group, k -> new ArrayList<>()).add(i);
        }
    }

    private boolean matchesGroup(int id, AEKey sample, HolderLookup.Provider access) {
        if (groupPreview == null || id != previewId) {
            var subset = new ListTag();
            for (var row : rules) if (((CompoundTag)row).getIntOr("group", 0) == id) subset.add(row);
            var one = new CompoundTag();
            for (var key : List.of("version","fuzzy","and"+id))
                if (document.contains(key)) one.put(key,document.get(key));
            one.put("rules",subset);
            groupPreview = SmartFilterItem.compile(one,access);
            previewId = id;
        }
        return groupPreview.matcher().test(sample);
    }

    public interface View {
        int revision();
        String page();
        boolean invalid();
        void smart(Edit edit);
    }

    static boolean valid(Edit e, int revision) {
        return e != null && e.revision == revision && e.slot >= -2 && e.slot < 36
                && e.group >= 0 && e.group <= 4095 && e.action != null && e.field != null && e.field.length() <= 160;
    }

    static AEKey sample(appeng.menu.AEBaseMenu menu, Edit e) {
        if (e.slot==-2) return menu instanceof TianshuCraftingTermMenu term ? term.sampleKey() : null;
        var stack = e.slot < 0 ? menu.getCarried() : menu.getPlayer().getInventory().getItem(e.slot);
        var generic = GenericStack.unwrapItemStack(stack);
        return generic == null ? AEItemKey.of(stack) : generic.what();
    }

    public static final int PAGE_SIZE = 7;

    /** Group IDs and counts form the tree. Send labels only for the visible children, never raw samples. */
    String page(Edit e, ItemStack cell, AEKey sample, HolderLookup.Provider access) {
        load(cell,access);
        index(e.field.toLowerCase(Locale.ROOT),access);
        var out = new CompoundTag();
        out.putInt("version",e.revision);
        out.putInt("total",rules.size());
        out.putInt("group",e.group);
        out.putBoolean("and",document.getBooleanOr("and"+e.group, false));
        out.putBoolean("all",document.getBooleanOr("all", false));
        out.putBoolean("inverse",document.getBooleanOr("inverse", false));
        if (document.contains("fuzzy")) out.putString("fuzzy",document.getStringOr("fuzzy", ""));

        var ids = new ArrayList<>(groups.keySet());
        if (search.isEmpty() && !occupied.get(e.group)) ids.add(e.group);
        ids.sort(Integer::compare);
        out.putIntArray("groups",ids.stream().mapToInt(Integer::intValue).toArray());
        out.putIntArray("counts",ids.stream().mapToInt(id -> groups.getOrDefault(id,List.of()).size()).toArray());
        out.putInt("free",occupied.nextClearBit(0));
        out.putString("query",e.field);
        out.putBoolean("reverse",e.fluid);
        out.putInt("slot",e.slot);

        var page = new ListTag();
        var matches = groups.getOrDefault(e.group,List.of());
        int offset = Math.clamp(e.index,0,4095);
        for (int j = offset; j < matches.size() && page.size() < PAGE_SIZE; j++)
            page.add(label(matches.get(e.fluid ? matches.size()-1-j : j),access));
        out.putInt("offset",offset);
        out.putInt("matches",matches.size());
        out.put("rows",page);
        out.putBoolean("invalid",compiled == OverloadedFilterComponentItem.Rules.INVALID);
        if (sample != null) {
            out.putBoolean("allow",compiled.matcher().test(sample));
            if (occupied.get(e.group)) out.putBoolean("hit",matchesGroup(e.group,sample,access));
        }
        return out.toString();
    }

    boolean change(Edit e, ItemStack cell, AEKey sample, HolderLookup.Provider access) {
        if (e.group < 0 || e.group > 4095 || e.kind == null || e.action == null || e.field == null
                || e.op == null || e.value == null || e.field.length() > 160 || e.value.length() > 192
                || e.kind.length() > 16 || e.op.length() > 16) return false;
        var data = SmartFilterItem.document(cell);
        if (data.getIntOr("version", 0) != 1 || !(data.get("rules") instanceof ListTag rows)) return false;
        switch (e.action) {
            case "inverse","all","and" -> {
                var flag = e.action.equals("and") ? "and" + e.group : e.action;
                if (data.getBooleanOr(flag, false)) data.remove(flag); else data.putBoolean(flag,true);
            }
            case "fuzzy" -> {
                int next = 0;
                if (data.contains("fuzzy")) {
                    try { next = FuzzyMode.valueOf(data.getStringOr("fuzzy", "")).ordinal()+1; }
                    catch (IllegalArgumentException ignored) { next = FuzzyMode.values().length; }
                }
                if (next == FuzzyMode.values().length) data.remove("fuzzy");
                else data.putString("fuzzy",FuzzyMode.values()[next].name());
            }
            case "removeGroup" -> {
                if (!rows.removeIf(row -> ((CompoundTag)row).getIntOr("group", 0) == e.group)) return false;
                data.remove("and"+e.group);
            }
            case "remove" -> {
                if (e.index < 0 || e.index >= rows.size() || rows.getCompoundOrEmpty(e.index).getIntOr("group", 0) != e.group) return false;
                rows.remove(e.index);
                if (rows.stream().noneMatch(row -> ((CompoundTag)row).getIntOr("group", 0) == e.group))
                    data.remove("and"+e.group);
            }
            case "add","replace" -> {
                var row = new CompoundTag();
                row.putInt("group",e.group);
                row.putString("kind",e.kind);
                row.putBoolean("fluid",e.fluid);
                row.putString("op",e.op);
                row.putString("field",e.field);
                row.putString("value",e.value);
                if (e.kind.equals("sample") || e.op.equals("same")) {
                    if (sample == null || sample instanceof AEItemKey item && item.getItem() instanceof ImportFilter) return false;
                    row.put("sample",com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(access, sample));
                }
                if (e.action.equals("replace")) {
                    if (e.index < 0 || e.index >= rows.size() || rows.getCompoundOrEmpty(e.index).getIntOr("group", 0) != e.group) return false;
                    rows.set(e.index,row);
                } else rows.add(row);
            }
            default -> { return false; }
        }
        var validated = SmartFilterItem.compile(data,access);
        if (validated == OverloadedFilterComponentItem.Rules.INVALID) return false;
        source = CustomData.of(data);
        cell.set(ModDataComponents.SMART_FILTER.get(),source);
        epoch = SmartFilterItem.epoch();
        document = data;
        rules = rows;
        compiled = validated;
        groupPreview = null;
        search = null;
        return true;
    }
}
