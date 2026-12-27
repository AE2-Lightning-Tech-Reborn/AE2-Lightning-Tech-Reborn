package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.ids.AEComponents;
import com.moakiee.ae2lt.registry.ModDataComponents;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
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
        var root = persistent.getCompound(ROOT);
        if (!root.contains(id)) root.put(id, wireless() ? emptyState() : defaults());
        state = root.getCompound(id);
        if (!wireless()) {
            // Keep the original per-player, per-part format for wired terminals.
            rules = state;
            return;
        }

        var stored = terminal.get(ModDataComponents.SUPPLY_RULES);
        // Read-only on ticks and page refreshes. Copy once before an edit, including large filters.
        rules = stored == null ? defaults() : stored.getUnsafe();
        if (stored == null && !state.contains(VERSION) && hasLegacySettings()) {
            migrate();
            saveRules();
        }
        if (!Objects.equals(state.get(VERSION), rules.get(VERSION))
                || state.getList("items", Tag.TAG_COMPOUND).size() != items().size()) {
            // Another holder edited this stack, or the link changed. Never apply stale
            // progress to a different row. Keep pending items and fractional XP intact.
            var rows = new ListTag();
            for (var ignored : items()) rows.add(newState());
            state.put("items", rows);
            for (var k : List.of("hold", "direction", "bulkHeld")) state.remove(k);
            if (rules.hasUUID(VERSION)) state.putUUID(VERSION, rules.getUUID(VERSION));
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
        data.putInt("low", 25);
        data.putInt("target", 30);
        data.putInt("high", 35);
        return data;
    }

    private boolean hasLegacySettings() {
        return !state.getList("items", Tag.TAG_COMPOUND).isEmpty() || state.contains("locks")
                || state.contains("flags") || state.contains("bulk");
    }

    private void migrate() {
        for (var k : THRESHOLDS) move(state, rules, k);
        move(state, rules, "locks");
        move(state, rules, "bulk");
        for (var tag : state.getList("items", Tag.TAG_COMPOUND)) {
            var old = (CompoundTag) tag;
            var row = new CompoundTag();
            move(old, row, "key");
            for (var k : THRESHOLDS) move(old, row, k);
            items().add(row);
        }
    }

    private static void move(CompoundTag from, CompoundTag to, String field) {
        if (from.contains(field)) {
            to.put(field, from.get(field));
            from.remove(field);
        }
    }

    public boolean wireless() { return !terminal.isEmpty(); }
    public boolean hasBinding() { return !wireless() || terminal.has(AEComponents.WIRELESS_LINK_TARGET); }

    @Nullable UUID version() { return rules.hasUUID(VERSION) ? rules.getUUID(VERSION) : null; }

    void beginEdit() {
        if (wireless()) rules = rules.copy();
    }

    ListTag items() { return rules.getList("items", Tag.TAG_COMPOUND); }
    CompoundTag rowState(int index) { return state.getList("items", Tag.TAG_COMPOUND).getCompound(index); }

    private static CompoundTag newState() {
        var row = new CompoundTag();
        row.putUUID("uuid", UUID.randomUUID());
        return row;
    }

    void add(CompoundTag row) {
        if (wireless()) state.getList("items", Tag.TAG_COMPOUND).add(newState());
        else row.putUUID("uuid", UUID.randomUUID());
        items().add(row);
    }

    void remove(int index) {
        items().remove(index);
        if (wireless()) state.getList("items", Tag.TAG_COMPOUND).remove(index);
    }

    void saveRules() {
        if (!wireless()) return;
        var version = UUID.randomUUID();
        rules.putUUID(VERSION, version);
        state.putUUID(VERSION, version);
        terminal.set(ModDataComponents.SUPPLY_RULES, CustomData.of(rules));
        player.getInventory().setChanged();
    }
}
