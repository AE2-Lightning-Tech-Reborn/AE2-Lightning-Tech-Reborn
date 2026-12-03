package com.moakiee.ae2lt.integration.ae2wtlib;

import appeng.api.networking.IGrid;
import appeng.menu.locator.MenuLocator;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** One synchronous WTLib action, including nested pickup-to-ME callbacks, has one source. */
public final class TianshuToolAction implements AutoCloseable {
    private static final ThreadLocal<TianshuToolAction> CURRENT = new ThreadLocal<>();
    private final TianshuToolAction previous;
    private final Player player;
    private final boolean owner;
    private boolean resolved;
    private WTMenuHost host;
    private MenuLocator locator;
    private ItemStack stack;
    private String module;
    private IGrid grid;

    private TianshuToolAction(Player player) {
        previous = CURRENT.get();
        this.player = player;
        owner = previous == null || previous.player != player;
        if (owner) {
            // Discard the library's equality-based inventory cache at the operation boundary.
            CraftingTerminalHandler.getCraftingTerminalHandler(player).invalidateCache();
            CURRENT.set(this);
        }
    }

    public static TianshuToolAction enter(Player player) { return new TianshuToolAction(player); }
    public static TianshuToolAction current(Player player) {
        var action = CURRENT.get();
        return action != null && action.player == player ? action : null;
    }
    public boolean resolved() { return resolved; }
    public void bind(WTMenuHost host, MenuLocator locator) {
        resolved = true;
        this.host = host;
        this.locator = locator;
        if (host == null) return;
        stack = host.getItemStack();
        module = WUTHandler.getCurrentTerminal(stack);
        var node = host.getActionableNode();
        grid = node == null ? null : node.getGrid();
    }
    public WTMenuHost host() {
        if (host == null || locator == null || grid == null) return null;
        if (WUTHandler.getItemStackFromLocator(player, locator) != stack
                || !module.equals(WUTHandler.getCurrentTerminal(stack)) || !WUTHandler.hasTerminal(stack, module)) return null;
        var node = host.getActionableNode();
        return node != null && node.getGrid() == grid && grid.getEnergyService().isNetworkPowered()
                && host.stillValid() && host.rangeCheck() ? host : null;
    }
    @Override public void close() {
        if (owner) {
            if (previous == null) CURRENT.remove(); else CURRENT.set(previous);
        }
    }
}
