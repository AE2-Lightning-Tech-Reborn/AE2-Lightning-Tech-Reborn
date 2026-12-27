package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.ids.AEComponents;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/** Wireless settings travel with the stack. Orders and unsettled transfers stay with their owner. */
public final class SupplyProfile {
    static final String ROOT = "ae2lt:supply";
    private static final List<String> THRESHOLDS = List.of("low", "target", "high", "flags");
    private static final String VERSION = "rulesVersion";

    final ServerPlayer player;
    final String id;
    private final ItemStack terminal;
    CompoundTag rules;
    final CompoundTag state;

    public SupplyProfile(ServerPlayer player, String id, ItemStack terminal) {
        this.player = player;
        this.id = id;
        this.terminal = terminal;
        var persistent = player.getPersistentData();
        if (!persistent.contains(ROOT)) persistent.put(ROOT, new CompoundTag());
        var root = persistent.getCompoundOrEmpty(ROOT);
        if (!root.contains(id)) root.put(id, wireless() ? emptyState() : defaults());
        state = root.getCompoundOrEmpty(id);
        state.remove("hold");
        if (!wireless()) {
            // Keep the original per-player, per-part format for wired terminals.
            rules = state;
            if (!rules.contains("schema")) upgrade();
            return;
        }

        var stored = terminal.get(ModDataComponents.SUPPLY_RULES);
        rules = stored == null ? defaults() : stored.copyTag();
        if (stored == null && !state.contains(VERSION) && hasLegacySettings()) {
            migrate();
            upgrade();
            saveRules();
        } else if (stored != null && !rules.contains("schema")) {
            if (!Objects.equals(state.get(VERSION), rules.get(VERSION))) state.put("items", new ListTag());
            upgrade();
            saveRules();
        }
        if (!Objects.equals(state.get(VERSION), rules.get(VERSION))
                || state.getListOrEmpty("items").size() != items().size()) {
            // Another holder edited this stack, or the link changed. Never apply stale
            // progress to a different row. Keep pending items and fractional XP intact.
            var rows = new ListTag();
            for (var ignored : items()) rows.add(newState());
            state.put("items", rows);
            state.remove("direction");
            if (rules.read(VERSION, net.minecraft.core.UUIDUtil.CODEC).isPresent()) state.store(VERSION, net.minecraft.core.UUIDUtil.CODEC, rules.read(VERSION, net.minecraft.core.UUIDUtil.CODEC).orElseThrow());
            else state.remove(VERSION);
        }
    }

    private static CompoundTag emptyState() {
        var data = new CompoundTag();
        data.put("items", new ListTag());
        return data;
    }

    private static CompoundTag defaults() {
        var data = emptyState();
        data.putInt("schema", 2);
        data.putBoolean("configured", true);
        data.putBoolean("experience", true);
        data.putInt("low", 25);
        data.putInt("target", 30);
        data.putInt("high", 35);
        return data;
    }

    private boolean hasLegacySettings() {
        return !state.getListOrEmpty("items").isEmpty() || state.contains("locks")
                || state.contains("flags") || state.contains("bulk");
    }

    private void migrate() {
        for (var k : THRESHOLDS) move(state, rules, k);
        move(state, rules, "locks");
        move(state, rules, "bulk");
        for (var tag : state.getListOrEmpty("items")) {
            var old = (CompoundTag) tag;
            var row = new CompoundTag();
            move(old, row, "key");
            for (var k : THRESHOLDS) move(old, row, k);
            items().add(row);
        }
    }

    private void upgrade() {
        long excluded = rules.getLongOr("locks", 0L);
        for (var entry : items()) {
            var row = (CompoundTag) entry;
            int flags = row.getIntOr("flags", 0);
            long mask = (flags & 8) != 0 ? SupplyRule.INVENTORY : SupplyRule.MAIN;
            row.putLong("mask", mask & ~excluded);
            row.putInt("flags", flags & ~8);
        }
        for (var entry : state.getListOrEmpty("items")) {
            var progress = (CompoundTag) entry;
            if (!progress.read("uuid", net.minecraft.core.UUIDUtil.CODEC).isPresent()) progress.store("uuid", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
        }
        if (rules.contains("bulk")) {
            var marker = new ItemStack(ModItems.SMART_FILTER.get());
            marker.set(ModDataComponents.SMART_FILTER.get(), CustomData.of(rules.getCompoundOrEmpty("bulk")));
            var row = new CompoundTag();
            row.put("key", com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(player.registryAccess(), AEItemKey.of(marker)));
            row.putLong("mask", SupplyRule.MAIN & ~excluded);
            row.putInt("flags", SupplyRule.ENABLED | SupplyRule.OUT);
            add(row);
        }
        rules.remove("bulk");
        rules.remove("locks");
        state.remove("bulkHeld");
        rules.putInt("schema", 2);
        rules.putBoolean("configured", true);
        rules.putBoolean("experience", true);
    }

    private static void move(CompoundTag from, CompoundTag to, String field) {
        if (from.contains(field)) {
            to.put(field, from.get(field));
            from.remove(field);
        }
    }

    public boolean wireless() { return !terminal.isEmpty(); }
    public boolean hasBinding() { return !wireless() || terminal.has(AEComponents.WIRELESS_LINK_TARGET); }

    @Nullable UUID version() { return rules.read(VERSION, net.minecraft.core.UUIDUtil.CODEC).isPresent() ? rules.read(VERSION, net.minecraft.core.UUIDUtil.CODEC).orElseThrow() : null; }

    ListTag items() { return rules.getListOrEmpty("items"); }
    CompoundTag rowState(int index) {
        var row = state.getListOrEmpty("items").getCompoundOrEmpty(index);
        row.remove("hold");
        if ("heldItem".equals(row.getStringOr("status", ""))) row.remove("status");
        return row;
    }

    private static CompoundTag newState() {
        var row = new CompoundTag();
        row.store("uuid", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
        return row;
    }

    void add(CompoundTag row) {
        if (wireless()) state.getListOrEmpty("items").add(newState());
        else row.store("uuid", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
        items().add(row);
    }

    void remove(int index) {
        items().remove(index);
        if (wireless()) state.getListOrEmpty("items").remove(index);
    }

    void moveRow(int from, int to) {
        var rows = items();
        rows.add(to, rows.remove(from));
        if (wireless()) {
            var states = state.getListOrEmpty("items");
            states.add(to, states.remove(from));
        }
    }

    void saveRules() {
        if (!wireless()) return;
        var version = UUID.randomUUID();
        rules.store(VERSION, net.minecraft.core.UUIDUtil.CODEC, version);
        state.store(VERSION, net.minecraft.core.UUIDUtil.CODEC, version);
        terminal.set(ModDataComponents.SUPPLY_RULES, CustomData.of(rules));
        player.getInventory().setChanged();
    }
}
