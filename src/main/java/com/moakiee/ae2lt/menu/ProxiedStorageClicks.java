package com.moakiee.ae2lt.menu;

import com.moakiee.ae2lt.logic.interfaces.OverloadedInterfaceLogic;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import appeng.api.config.Actionable;
import appeng.api.stacks.AEItemKey;

/**
 * ME-terminal-style clicks on the Overloaded Interface's storage view, shared by the AE2 menu and the native
 * LDLib menu. The slots are display-only: every click is turned into an extract or insert on the proxied
 * storage. The player's carried stack is the one on their current container menu.
 */
public final class ProxiedStorageClicks {
    private ProxiedStorageClicks() {
    }

    public static void pickup(OverloadedInterfaceLogic.ProxiedStorageInv proxy,
                              int idx, int button, Player player) {
        var carried = player.containerMenu.getCarried();
        if (carried.isEmpty()) {
            var key = proxy.cfg().getKey(idx);
            if (!(key instanceof AEItemKey itemKey)) return;
            long cap = proxy.capForSlot(idx);
            int maxStack = itemKey.getMaxStackSize();
            long maxExtract = Math.min(cap, maxStack);
            if (button == 1) {
                long available = proxy.proxyExtract(key, maxExtract, Actionable.SIMULATE);
                maxExtract = (available + 1) / 2;
            }
            long extracted = proxy.proxyExtract(key, maxExtract, Actionable.MODULATE);
            if (extracted > 0) {
                player.containerMenu.setCarried(itemKey.toStack((int) Math.min(extracted, Integer.MAX_VALUE)));
            }
        } else {
            var itemKey = AEItemKey.of(carried);
            if (itemKey == null) return;
            int toInsert = (button == 1) ? 1 : carried.getCount();
            long inserted = proxy.proxyInsert(itemKey, toInsert, Actionable.MODULATE);
            if (inserted > 0) {
                carried.shrink((int) inserted);
                if (carried.isEmpty()) player.containerMenu.setCarried(ItemStack.EMPTY);
            }
        }
    }

    public static void quickMove(OverloadedInterfaceLogic.ProxiedStorageInv proxy,
                                 int idx, Player player) {
        var key = proxy.cfg().getKey(idx);
        if (!(key instanceof AEItemKey itemKey)) return;
        long cap = proxy.capForSlot(idx);
        int maxStack = itemKey.getMaxStackSize();
        long maxExtract = Math.min(cap, maxStack);
        long extracted = proxy.proxyExtract(key, maxExtract, Actionable.MODULATE);
        if (extracted > 0) {
            var stack = itemKey.toStack((int) Math.min(extracted, Integer.MAX_VALUE));
            if (!player.getInventory().add(stack)) {
                player.drop(stack, false);
            }
        }
    }

    public static void drop(OverloadedInterfaceLogic.ProxiedStorageInv proxy,
                             int idx, int button, Player player) {
        var key = proxy.cfg().getKey(idx);
        if (!(key instanceof AEItemKey itemKey)) return;
        long maxExtract = (button == 1)
                ? Math.min(proxy.capForSlot(idx), itemKey.getMaxStackSize())
                : 1;
        long extracted = proxy.proxyExtract(key, maxExtract, Actionable.MODULATE);
        if (extracted > 0) {
            player.drop(itemKey.toStack((int) Math.min(extracted, Integer.MAX_VALUE)), true);
        }
    }

    public static void swap(OverloadedInterfaceLogic.ProxiedStorageInv proxy,
                            int idx, int button, Player player) {
        if (button < 0 || button > 8) return;
        var hotbarStack = player.getInventory().getItem(button);
        var key = proxy.cfg().getKey(idx);

        boolean wantInsert  = !hotbarStack.isEmpty();
        boolean wantExtract = key instanceof AEItemKey;

        // Simulate both sides before committing
        long simInserted  = 0;
        AEItemKey hbKey   = null;
        long simExtracted = 0;
        AEItemKey itemKey = null;

        if (wantInsert) {
            hbKey = AEItemKey.of(hotbarStack);
            if (hbKey != null) {
                simInserted = proxy.proxyInsert(hbKey, hotbarStack.getCount(), Actionable.SIMULATE);
            }
        }
        if (wantExtract) {
            itemKey = (AEItemKey) key;
            long cap = proxy.capForSlot(idx);
            long maxExtract = Math.min(cap, itemKey.getMaxStackSize());
            simExtracted = proxy.proxyExtract(key, maxExtract, Actionable.SIMULATE);
        }

        if (simInserted <= 0 && simExtracted <= 0) return;

        // Modulate: extract first, then insert
        ItemStack extractedStack = ItemStack.EMPTY;
        if (simExtracted > 0) {
            long extracted = proxy.proxyExtract(key, simExtracted, Actionable.MODULATE);
            if (extracted > 0) {
                extractedStack = itemKey.toStack((int) Math.min(extracted, Integer.MAX_VALUE));
            }
        }

        if (simInserted > 0 && hbKey != null) {
            long inserted = proxy.proxyInsert(hbKey, hotbarStack.getCount(), Actionable.MODULATE);
            if (inserted > 0) hotbarStack.shrink((int) inserted);
        }

        if (!extractedStack.isEmpty()) {
            if (hotbarStack.isEmpty()) {
                player.getInventory().setItem(button, extractedStack);
            } else if (!player.getInventory().add(extractedStack)) {
                player.drop(extractedStack, false);
            }
        }
    }

    public static void clone(OverloadedInterfaceLogic.ProxiedStorageInv proxy,
                             int idx, Player player) {
        if (!player.isCreative()) return;
        var key = proxy.cfg().getKey(idx);
        if (key instanceof AEItemKey itemKey) {
            player.containerMenu.setCarried(itemKey.toStack(itemKey.getMaxStackSize()));
        }
    }
}
