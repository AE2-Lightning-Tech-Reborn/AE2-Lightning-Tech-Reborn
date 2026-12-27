package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.StorageHelper;
import appeng.items.tools.powered.WirelessTerminalItem;
import com.moakiee.ae2lt.item.ImportFilter;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply.Access;
import com.moakiee.ae2lt.registry.ModDataComponents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

final class SupplyItems {
    static boolean reserved(ItemStack stack) {
        return stack.getItem() instanceof WirelessTerminalItem || stack.getItem() instanceof ImportFilter
                || stack.has(ModDataComponents.SUPPLY_RULES);
    }

    private static Slot slot(ServerPlayer player, int index) {
        int menuSlot = index < 9 ? index + 36 : index < 36 ? index : index == 40 ? 45 : 44 - index;
        return player.inventoryMenu.getSlot(menuSlot);
    }

    private static boolean using(ServerPlayer player, int index) {
        return player.isUsingItem() && player.getUseItem() == player.getInventory().getItem(index);
    }

    static int room(ServerPlayer player, int index, AEItemKey key) {
        var current = player.getInventory().getItem(index);
        if (!current.isEmpty() && !key.matches(current) || using(player, index)) return 0;
        var item = key.toStack();
        var slot = slot(player, index);
        if (reserved(item) || !slot.mayPlace(item)) return 0;
        return Math.max(0, Math.min(item.getMaxStackSize(), slot.getMaxStackSize(item)) - current.getCount());
    }

    static boolean settle(Access access) {
        var state = access.profile().state;
        if (!state.contains("pending")) return true;
        if (!(com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(access.player().registryAccess(), state.getCompoundOrEmpty("pending")) instanceof AEItemKey key)
                || !access.visible().test(key)) return false;
        int amount = state.getIntOr("pendingCount", 0);
        if (amount > 0) amount -= (int) StorageHelper.poweredInsert(access.energy(), access.storage(), key, amount, access.source());
        if (amount > 0) {
            state.putInt("pendingCount", amount);
            return false;
        }
        state.remove("pending");
        state.remove("pendingCount");
        return true;
    }

    private static void retain(Access access, AEItemKey key, int count) {
        var state = access.profile().state;
        state.put("pending", com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(access.player().registryAccess(), key));
        state.putInt("pendingCount", count);
    }

    static int move(Access access, int index, AEItemKey key, int need) {
        var player = access.player();
        var inventory = player.getInventory();
        if (need > 0) {
            int available = Math.min(need, room(player, index, key));
            if (available == 0) return 0;
            int got = (int) StorageHelper.poweredExtraction(access.energy(), access.storage(), key, available, access.source());
            if (got == 0) return 0;
            if (room(player, index, key) < got) {
                int refund = (int) StorageHelper.poweredInsert(access.energy(), access.storage(), key, got, access.source());
                if (refund < got) retain(access, key, got - refund);
                return 0;
            }
            inventory.setItem(index, key.toStack(inventory.getItem(index).getCount() + got));
            inventory.setChanged();
            return got;
        }
        var stack = inventory.getItem(index);
        if (!key.matches(stack) || reserved(stack) || using(player, index) || !slot(player, index).mayPickup(player)) return 0;
        int amount = (int) StorageHelper.poweredInsert(access.energy(), access.storage(), key,
                Math.min(-need, stack.getCount()), access.source(), Actionable.SIMULATE);
        if (amount == 0 || !key.matches(inventory.getItem(index))) return 0;
        var removed = inventory.removeItem(index, amount);
        int moved = (int) StorageHelper.poweredInsert(access.energy(), access.storage(), key, removed.getCount(), access.source());
        removed.shrink(moved);
        if (!removed.isEmpty()) {
            int restore = Math.min(room(player, index, key), removed.getCount());
            if (restore > 0) inventory.setItem(index, key.toStack(inventory.getItem(index).getCount() + restore));
            if (removed.getCount() > restore) retain(access, key, removed.getCount() - restore);
        }
        inventory.setChanged();
        return -moved;
    }

    static void regular(Access access, int target, AEItemKey key) {
        var player = access.player();
        var inventory = player.getInventory();
        if (!inventory.getItem(target).isEmpty() || !access.visible().test(key)) return;
        int capacity = room(player, target, key);
        if (capacity == 0) return;
        for (int order = 0; order < 36; order++) {
            int index = (order + 9) % 36;
            if (index == target || index == inventory.getSelectedSlot() || !key.matches(inventory.getItem(index))
                    || SupplyEngine.managed(access.profile(), index, key)) continue;
            var moved = inventory.removeItem(index, capacity);
            inventory.setItem(target, moved);
            inventory.setChanged();
            return;
        }
        move(access, target, key, capacity);
    }
}
