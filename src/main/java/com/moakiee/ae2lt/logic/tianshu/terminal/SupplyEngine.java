package com.moakiee.ae2lt.logic.tianshu.terminal;

import static com.moakiee.ae2lt.logic.tianshu.terminal.SupplyRule.*;

import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.storage.StorageHelper;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply.Access;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

final class SupplyEngine {
    private final SupplyProfile profile;
    private final List<Row> rows = new ArrayList<>();

    SupplyEngine(SupplyProfile profile) {
        this.profile = profile;
        var list = profile.items();
        for (int index = 0; index < list.size(); index++) {
            var data = list.getCompoundOrEmpty(index);
            rows.add(new Row(index, data, profile.rowState(index), SupplyRule.read(profile.player, data)));
        }
    }

    private record Row(int index, CompoundTag data, CompoundTag state, SupplyRule rule) {
        long mask() { return data.getLongOr("mask", 0L) & ALL; }
        int flags() { return data.getIntOr("flags", 0); }
        boolean enabled() { return rule != null && (flags() & ENABLED) != 0 && (flags() & (IN | OUT)) != 0; }
        boolean exact() { return rule.filter() == null && (flags() & FUZZY) == 0; }
        boolean matches(AEKey key) { return rule != null && rule.matches(key, flags()); }

        int direction(long count, long mask) {
            int goal = data.getIntOr("target", 0);
            if ((flags() & IN) != 0 && (count < data.getIntOr("low", 0) || count < goal && (state.getLongOr("pulling", 0L) & mask) != 0)) return 1;
            if ((flags() & OUT) != 0 && (count > data.getIntOr("high", 0) || count > goal && (state.getLongOr("pushing", 0L) & mask) != 0)) return -1;
            return 0;
        }

        void remember(long mask, int direction) {
            state.putLong("pulling", (state.getLongOr("pulling", 0L) & ~mask) | (direction > 0 ? mask : 0));
            state.putLong("pushing", (state.getLongOr("pushing", 0L) & ~mask) | (direction < 0 ? mask : 0));
        }
    }

    static boolean managed(SupplyProfile profile, int index, AEKey key) {
        if (!profile.rules.getBooleanOr("configured", false)) return false;
        var list = profile.items();
        for (int pos = 0; pos < list.size(); pos++) {
            var data = list.getCompoundOrEmpty(pos);
            int flags = data.getIntOr("flags", 0);
            if ((flags & ENABLED) == 0 || (data.getLongOr("mask", 0L) & 1L << index) == 0) continue;
            var rule = SupplyRule.read(profile.player, data);
            if (rule != null && rule.matches(key, flags)) return true;
        }
        return false;
    }

    private long available(Row row, AEKey key, long mask) {
        if (!row.matches(key)) return 0;
        for (int pos = 0; pos < row.index && mask != 0; pos++) {
            var prior = rows.get(pos);
            if (prior.enabled() && (prior.mask() & mask) != 0 && prior.matches(key)) mask &= ~prior.mask();
        }
        return mask;
    }

    @Nullable private AEKey contents(Row row, ItemStack stack, long slot) {
        if (stack.isEmpty() || SupplyItems.reserved(stack)) return null;
        if (!(row.rule.key() instanceof AEFluidKey)) {
            var item = AEItemKey.of(stack);
            if (available(row, item, slot) != 0) return item;
        }
        if (row.rule.filter() == null && !(row.rule.key() instanceof AEFluidKey)) return null;
        var fluid = row.exact() ? (AEFluidKey) row.rule.key() : SupplyFluids.sample(stack);
        return fluid != null && available(row, fluid, slot) != 0 && SupplyFluids.amount(stack, fluid) > 0 ? fluid : null;
    }

    private long count(Row row, long mask, @Nullable Set<AEKey> keys) {
        long count = 0;
        for (long bits = mask; bits != 0; bits &= bits - 1) {
            var stack = profile.player.getInventory().getItem(Long.numberOfTrailingZeros(bits));
            var key = contents(row, stack, Long.lowestOneBit(bits));
            if (key == null) continue;
            if (keys != null) keys.add(key);
            count += key instanceof AEFluidKey fluid ? SupplyFluids.amount(stack, fluid) : stack.getCount();
        }
        return count;
    }

    private boolean pending() {
        return profile.state.contains("pending") || profile.state.contains("pendingFluid");
    }

    private int space(Row row, long mask, AEItemKey key) {
        int free = 0;
        for (long bits = available(row, key, mask); bits != 0; bits &= bits - 1) {
            free += SupplyItems.room(profile.player, Long.numberOfTrailingZeros(bits), key);
        }
        return free;
    }

    private long transfer(Access access, Row row, long mask, AEKey key, long need) {
        long slots = available(row, key, mask);
        if (slots == 0 || !access.visible().test(key)) return 0;
        long moved = 0;
        for (int pass = 0; pass < (need > 0 ? 2 : 1); pass++) {
            for (long bits = slots; bits != 0; bits &= bits - 1) {
                int index = Long.numberOfTrailingZeros(bits);
                var stack = profile.player.getInventory().getItem(index);
                if (SupplyItems.reserved(stack)) continue;
                if (key instanceof AEItemKey item) {
                    if (stack.isEmpty() != (pass == 1) || !stack.isEmpty() && !item.matches(stack)) continue;
                    moved += SupplyItems.move(access, index, item, (int)Math.clamp(need - moved, -65536L, 65536L));
                } else if (key instanceof AEFluidKey fluid) {
                    if (stack.isEmpty() || (SupplyFluids.amount(stack, fluid) == 0) != (pass == 1)) continue;
                    moved += SupplyFluids.move(access, index, fluid, need - moved);
                }
                if (moved == need || pending()) return moved;
            }
        }
        return moved;
    }

    private long move(Access access, Row row, long mask, long need, Set<AEKey> candidates, @Nullable AEKey consumed) {
        if (need > 0) {
            if (consumed != null && row.matches(consumed)) candidates.add(consumed);
            if (row.rule.filter() == null) candidates.add(row.rule.key());
        }
        long moved = 0;
        for (var candidate : candidates) {
            moved += transfer(access, row, mask, candidate, need - moved);
            if (moved == need || pending()) return moved;
        }
        if (need > 0 && !row.exact()) {
            var inventory = access.node().getGrid().getStorageService().getCachedInventory();
            var filter = row.rule.filter();
            if (filter != null && !filter.fuzzy() && !filter.whitelist().isEmpty()) {
                for (var key : filter.whitelist()) {
                    if (candidates.contains(key)) continue;
                    moved += transfer(access, row, mask, key, need - moved);
                    if (moved == need || pending()) break;
                }
                return moved;
            }
            var entries = filter == null ? inventory.findFuzzy(row.rule.key(), FuzzyMode.IGNORE_ALL) : inventory;
            for (var entry : entries) {
                var candidate = entry.getKey();
                if (entry.getLongValue() <= 0 || candidates.contains(candidate) || !row.matches(candidate)) continue;
                moved += transfer(access, row, mask, candidate, need - moved);
                if (moved == need || pending()) break;
            }
        }
        return moved;
    }

    private static long group(Row row, long bits) {
        return (row.flags() & EACH) != 0 ? Long.lowestOneBit(bits) : row.mask();
    }

    void run(Access access, long changed, @Nullable AEKey consumed, @Nullable Set<UUID> requests) {
        for (var row : rows) {
            if (!row.enabled()) continue;
            long total = 0;
            int order = 0;
            String status = null;
            for (long bits = row.mask() & changed; bits != 0;) {
                long mask = group(row, bits);
                bits &= ~mask;
                var candidates = new LinkedHashSet<AEKey>();
                long count = count(row, mask, candidates);
                int direction = row.direction(count, mask);
                if (direction == 0) {
                    row.remember(mask, 0);
                    continue;
                }
                long need = row.data.getIntOr("target", 0) - count;
                long moved = move(access, row, mask, need, candidates, consumed);
                total += moved;
                row.remember(mask, moved == need ? 0 : direction);
                if (pending()) return;
                if (moved == need) {
                    if (status == null) status = "done";
                } else if (direction < 0) status = "full";
                else {
                    status = "stock";
                    if (row.exact() && row.rule.key() instanceof AEItemKey item && access.visible().test(item)) {
                        int room = space(row, mask, item);
                        if (room == 0) status = "space";
                        else if ((row.flags() & CRAFT) != 0) order += (int)Math.min(room, need - moved);
                    }
                }
            }
            if (order > 0 && requests != null && row.rule.key() instanceof AEItemKey item
                    && StorageHelper.poweredExtraction(access.energy(), access.storage(), item, 1, access.source(), Actionable.SIMULATE) == 0
                    && access.node().getGrid().getStorageService().getCachedInventory().get(item) == 0) {
                var owner = row.state.read("uuid", net.minecraft.core.UUIDUtil.CODEC).orElseThrow();
                requests.add(owner);
                status = RefillOrders.request(access, owner, item, order);
            }
            if (status != null) {
                row.state.putString("status", status);
                row.state.putLong("last", total);
            }
        }
    }

    void describe(CompoundTag out, int index, @Nullable Access access) {
        var summaries = new net.minecraft.nbt.ListTag();
        for (var row : rows) {
            var summary = new CompoundTag();
            if (row.rule != null) row.rule.describe(summary);
            summary.putInt("flags", row.flags());
            summaries.add(summary);
        }
        out.put("rows", summaries);
        if (index < 0 || index >= rows.size()) return;
        var row = rows.get(index);
        var settings = new CompoundTag();
        for (var field : List.of("flags", "target", "low", "high")) settings.putInt(field, row.data.getIntOr(field, 0));
        settings.putLong("mask", row.mask());
        for (var field : List.of("status", "last")) {
            if (row.state.contains(field)) settings.put(field, row.state.get(field).copy());
        }
        out.put("rule", settings);
        if (row.rule == null) return;
        row.rule.describe(out);
        out.putLong("count", count(row, row.mask(), null));
        if (access == null || !row.enabled() || !row.exact()
                || !(row.rule.key() instanceof AEItemKey item) || !access.visible().test(item)) return;
        long take = 0, give = 0;
        for (long bits = row.mask(); bits != 0;) {
            long mask = group(row, bits);
            bits &= ~mask;
            long count = count(row, mask, null);
            int direction = row.direction(count, mask);
            if (direction > 0) take += Math.min(space(row, mask, item), row.data.getIntOr("target", 0) - count);
            if (direction < 0) give += count - row.data.getIntOr("target", 0);
        }
        if (take > 0) {
            long available = StorageHelper.poweredExtraction(access.energy(), access.storage(), item, take, access.source(), Actionable.SIMULATE);
            out.putLong("take", available);
            if ((row.flags() & CRAFT) != 0 && !access.node().getGrid().getCraftingService().isRequesting(item)) {
                out.putLong("order", Math.min(4096, take - available));
            }
        }
        if (give > 0) out.putLong("give", StorageHelper.poweredInsert(access.energy(), access.storage(), item, give, access.source(), Actionable.SIMULATE));
    }
}
