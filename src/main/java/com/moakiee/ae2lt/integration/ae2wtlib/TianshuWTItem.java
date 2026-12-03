package com.moakiee.ae2lt.integration.ae2wtlib;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import de.mari_023.ae2wtlib.terminal.ItemWT;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import de.mari_023.ae2wtlib.wut.ItemWUT;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.type.capability.ICurioItem;

import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;

/**
 * ae2wtlib-aware variant of the wireless Tianshu terminal item.
 *
 * <p>Only loaded and registered when AE2WTLib is present. Extending {@link ItemWT} directly keeps
 * its access-point and quantum-bridge lookup without constructing an unregistered helper item.</p>
 */
public final class TianshuWTItem extends ItemWT implements ICurioItem {
    private static final String DESCRIPTION_ID =
            Ae2wtlibIntegration.TIANSHU_TERMINAL_DESCRIPTION_ID;

    public TianshuWTItem() {
        super();
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        super.inventoryTick(stack, level, entity, slot, selected);
        if (!level.isClientSide() && entity instanceof ServerPlayer player
                && !WUTHandler.hasTerminal(stack, Ae2wtlibIntegration.NATIVE_CRAFTING_TERMINAL_NAME)
                && CraftingTerminalHandler.getCraftingTerminalHandler(player).getCraftingTerminal() == stack) {
            MagnetHandler.handle(player, stack);
        }
    }

    @Override
    public void curioTick(SlotContext context, ItemStack stack) {
        var wearer = context.entity();
        inventoryTick(stack, wearer.level(), wearer, 0, false);
    }

    @Override
    public MenuType<?> getMenuType() {
        return TianshuWirelessPatternEncodingTermMenu.TYPE;
    }

    @Override
    public MenuType<?> getMenuType(ItemStack stack) {
        return TianshuWirelessPatternEncodingTermMenu.TYPE;
    }

    @Override
    public boolean checkUniversalPreconditions(ItemStack stack, Player player) {
        if (stack.isEmpty()
                || player.level().isClientSide()
                || (stack.getItem() != this && !(stack.getItem() instanceof ItemWUT))) {
            return false;
        }

        // A resolved frequency route is authoritative. In particular, do not open against an
        // unrelated native wireless link when the selected frequency network is out of power.
        var frequencyRoute = WirelessTerminalFrequencyLink.resolveRoute(player, stack);
        if (frequencyRoute.usesFrequencyRoute()) {
            return frequencyRoute.isNetworkPowered();
        }
        return super.checkUniversalPreconditions(stack, player);
    }

    @Override
    public String getDescriptionId() {
        return DESCRIPTION_ID;
    }
}
