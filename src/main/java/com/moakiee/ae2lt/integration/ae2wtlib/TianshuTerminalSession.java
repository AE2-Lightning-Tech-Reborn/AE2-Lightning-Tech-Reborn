package com.moakiee.ae2lt.integration.ae2wtlib;

import appeng.api.networking.IGrid;
import de.mari_023.ae2wtlib.Platform;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import net.minecraft.world.item.ItemStack;

/** A menu must never replace a newly inserted terminal with its old ItemMenuHost stack. */
public final class TianshuTerminalSession {
    private final ItemStack stack;
    private final String module;
    private final IGrid grid;

    public TianshuTerminalSession(WTMenuHost host) {
        stack = host.getItemStack();
        module = WUTHandler.getCurrentTerminal(stack);
        var node = host.getActionableNode();
        grid = node == null ? null : node.getGrid();
    }

    public boolean stillValid(WTMenuHost host) {
        if (host.getPlayer().level().isClientSide()) return true;
        if (!module.equals(WUTHandler.getCurrentTerminal(stack)) || !WUTHandler.hasTerminal(stack, module)) return false;
        if (host.getSlot() != null) {
            if (host.getPlayer().getInventory().getItem(host.getSlot()) != stack) return false;
        } else if (!Platform.trinketsPresent() || !Platform.isStillPresentTrinkets(host.getPlayer(), stack)) {
            return false;
        }
        var node = host.getActionableNode();
        return grid != null && node != null && node.getGrid() == grid;
    }
}
