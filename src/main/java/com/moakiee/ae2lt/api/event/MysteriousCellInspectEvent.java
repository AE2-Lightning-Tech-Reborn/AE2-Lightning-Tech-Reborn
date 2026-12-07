package com.moakiee.ae2lt.api.event;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.eventbus.api.Event;

/** Fired on the Forge bus when a server player's mysterious cell is inspected. */
public final class MysteriousCellInspectEvent extends Event {
    private final ServerPlayer player;
    private final ItemStack stack;

    public MysteriousCellInspectEvent(ServerPlayer player, ItemStack stack) {
        this.player = player;
        this.stack = stack;
    }

    public ServerPlayer player() {
        return player;
    }

    /** The inspected stack. Listeners should treat it as read-only. */
    public ItemStack stack() {
        return stack;
    }
}
