package com.moakiee.ae2lt.mixin.ae2wtlib;

import appeng.api.networking.IGrid;
import appeng.menu.locator.MenuLocator;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuCraftingLocatorScope;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuToolAction;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(value = CraftingTerminalHandler.class, remap = false)
public abstract class CraftingTerminalHandlerMixin {
    @Shadow private Player player;
    @Shadow private MenuLocator locator;
    @Shadow private WTMenuHost menuHost;
    @Shadow private WTMenuHost getMenuHost() { throw new AssertionError(); }

    @WrapMethod(method = "getMenuHost")
    private WTMenuHost ae2lt$resolveTools(Operation<WTMenuHost> original) {
        var action = TianshuToolAction.current(player);
        if (action != null && action.resolved()) return action.host();
        boolean previous = TianshuCraftingLocatorScope.enter();
        try {
            var host = original.call();
            if (action == null) return host;
            action.bind(host, locator);
            return action.host();
        } finally { TianshuCraftingLocatorScope.restore(previous); }
    }

    @WrapMethod(method = "getCraftingTerminal")
    private ItemStack ae2lt$resolveDirectAccess(Operation<ItemStack> original) {
        if (TianshuToolAction.current(player) != null) {
            var host = getMenuHost();
            return host == null ? ItemStack.EMPTY : host.getItemStack();
        }
        return original.call();
    }

    @WrapMethod(method = "getTargetGrid")
    private IGrid ae2lt$validateGrid(Operation<IGrid> original) {
        if (TianshuToolAction.current(player) == null) return original.call();
        var host = getMenuHost();
        var node = host == null ? null : host.getActionableNode();
        return node == null ? null : node.getGrid();
    }
}
