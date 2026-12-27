package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.config.FuzzyMode;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.moakiee.ae2lt.item.ImportFilter;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.item.SmartFilterItem;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.registry.ModDataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import org.jetbrains.annotations.Nullable;

record SupplyRule(AEKey key, @Nullable Rules filter) {
    static final long INVENTORY = (1L << 36) - 1, MAIN = INVENTORY & ~511L, ALL = (1L << 41) - 1;
    static final int IN = 1, OUT = 2, CRAFT = 4, ENABLED = 16, FUZZY = 32, EACH = 64, CONTENTS = 128;
    private static final Cache<CompoundTag, SupplyRule> CACHE = CacheBuilder.newBuilder().weakKeys().maximumSize(2048).build();

    @Nullable static SupplyRule read(ServerPlayer player, CompoundTag row) {
        var tag = row.getCompoundOrEmpty("key");
        var cached = CACHE.getIfPresent(tag);
        if (cached != null && (cached.filter == null || !SmartFilterItem.stale(cached.filter))) return cached;
        var rule = compile(player, com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(player.registryAccess(), tag));
        if (rule != null) CACHE.put(tag, rule);
        return rule;
    }

    @Nullable private static SupplyRule compile(ServerPlayer player, @Nullable AEKey key) {
        if (key instanceof AEFluidKey) return new SupplyRule(key, null);
        if (!(key instanceof AEItemKey item) || item.getItem() instanceof WirelessTerminalItem) return null;
        var stack = item.toStack();
        if (stack.isEmpty() || stack.has(ModDataComponents.SUPPLY_RULES)) return null;
        if (!(item.getItem() instanceof ImportFilter)) return new SupplyRule(key, null);
        var rules = ImportFilter.read(stack, player.registryAccess());
        return rules == Rules.INVALID || rules == Rules.ALL ? null : new SupplyRule(key, rules);
    }

    boolean matches(AEKey candidate, int flags) {
        if (candidate instanceof AEItemKey item) {
            if (item.getItem() instanceof WirelessTerminalItem || item.getItem() instanceof ImportFilter) return false;
        } else if (!(candidate instanceof AEFluidKey)) return false;
        if (filter != null) return filter.matcher().test(candidate);
        return key.equals(candidate) || (flags & FUZZY) != 0 && key.fuzzyEquals(candidate, FuzzyMode.IGNORE_ALL);
    }

    void describe(CompoundTag out) {
        out.putString("name", key.getId().toString());
        out.putBoolean("fluid", key instanceof AEFluidKey);
        out.putBoolean("filter", filter != null);
    }

    @Nullable private static AEKey marker(String marker) {
        if (marker == null || marker.length() < 3 || marker.length() > 258) return null;
        var id = Identifier.tryParse(marker.substring(2));
        if (id == null) return null;
        if (marker.startsWith("i:")) {
            var item = BuiltInRegistries.ITEM.getValue(id);
            if (item == Items.AIR || item instanceof ImportFilter) return null;
            return AEItemKey.of(item);
        }
        if (!marker.startsWith("f:")) return null;
        var fluid = BuiltInRegistries.FLUID.getValue(id);
        return fluid == Fluids.EMPTY ? null : AEFluidKey.of(fluid);
    }

    @Nullable private static AEKey sample(ServerPlayer player, boolean online, PersonalSupply.Edit edit) {
        int slot = edit.slot();
        if (slot == -3) return marker(edit.marker());
        if (slot == -2) return online && player.containerMenu instanceof TianshuCraftingTermMenu menu ? menu.sampleKey() : null;
        if (slot < -1 || slot > 40) return null;
        ItemStack stack = slot == -1 ? player.containerMenu.getCarried() : player.getInventory().getItem(slot);
        if (stack.isEmpty()) return null;
        return (edit.flags() & CONTENTS) != 0 ? SupplyFluids.sample(stack) : AEItemKey.of(stack);
    }

    static boolean save(SupplyProfile profile, boolean online, PersonalSupply.Edit edit) {
        if (edit.mask() == 0 || (edit.mask() & ~ALL) != 0) return false;
        var rows = profile.items();
        boolean add = edit.op().equals("item");
        boolean update = edit.op().equals("update");
        int index = add ? rows.size() : edit.index();
        if (add ? rows.size() >= PersonalSupply.MAX_RULES : index < 0 || index >= rows.size()) return false;
        var row = add ? new CompoundTag() : rows.getCompoundOrEmpty(index);
        var rule = update ? read(profile.player, row) : compile(profile.player, sample(profile.player, online, edit));
        if (rule == null) return false;
        int flags = edit.flags() & ~CONTENTS;
        if ((flags & ~(IN | OUT | CRAFT | EACH | ENABLED | FUZZY)) != 0 || (flags & (IN | OUT)) == 0) return false;
        if (rule.filter != null) flags &= ~FUZZY;
        if ((flags & CRAFT) != 0 && (rule.filter != null || !(rule.key instanceof AEItemKey)
                || (flags & (FUZZY | IN)) != IN)) return false;
        if (!PersonalSupply.valid(edit, rule.key instanceof AEFluidKey || rule.filter != null ? 1_000_000_000 : 65536, false)) return false;
        if (!update) {
            var keyTag = com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(profile.player.registryAccess(), rule.key);
            if (keyTag.sizeInBytes() > 131072) return false;
            int size = keyTag.sizeInBytes();
            for (int other = 0; other < rows.size(); other++) {
                if (other == index) continue;
                size += rows.getCompoundOrEmpty(other).getCompoundOrEmpty("key").sizeInBytes();
                if (size > 524288) return false;
            }
            row.put("key", keyTag);
        }
        row.putLong("mask", edit.mask());
        row.putInt("low", edit.low());
        row.putInt("target", edit.target());
        row.putInt("high", edit.high());
        row.putInt("flags", flags);
        if (add) profile.add(row);
        var state = profile.rowState(index);
        for (var field : new String[]{"direction", "pulling", "pushing", "status", "last"}) state.remove(field);
        return true;
    }
}
