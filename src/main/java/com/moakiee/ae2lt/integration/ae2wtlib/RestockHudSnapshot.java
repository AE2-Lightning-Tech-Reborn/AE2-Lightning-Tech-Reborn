package com.moakiee.ae2lt.integration.ae2wtlib;

import java.util.Map;

import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class RestockHudSnapshot {
    public static final RestockHudSnapshot EMPTY = new RestockHudSnapshot(ItemStack.EMPTY, Map.of());

    private final ItemStack terminal;
    private final Map<Item, Long> amounts;

    public RestockHudSnapshot(ItemStack terminal, Map<Item, Long> amounts) {
        this.terminal = terminal.copy();
        this.amounts = Map.copyOf(amounts);
    }

    public ItemStack terminal() {
        return terminal.copy();
    }

    public boolean available() {
        return !terminal.isEmpty();
    }

    public boolean isRestockable(ItemStack stack) {
        return available() && amounts.containsKey(stack.getItem());
    }

    public long accessibleAmount(ItemStack stack) {
        return stack.getCount() + (available() ? amounts.getOrDefault(stack.getItem(), 0L) : 0L);
    }
}
