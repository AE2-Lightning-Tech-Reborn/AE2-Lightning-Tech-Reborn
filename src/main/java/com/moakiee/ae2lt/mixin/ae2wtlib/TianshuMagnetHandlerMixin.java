package com.moakiee.ae2lt.mixin.ae2wtlib;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuToolAction;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWctIntegration;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = MagnetHandler.class, remap = false)
public abstract class TianshuMagnetHandlerMixin {
    @WrapMethod(method = "handle")
    private static void ae2lt$useOneSource(ServerPlayer player, ItemStack ticked, Operation<Void> original) {
        try (var action = TianshuToolAction.enter(player)) {
            var selected = CraftingTerminalHandler.getCraftingTerminalHandler(player).getCraftingTerminal();
            // WTLib already guards handle() by player and server tick. Keep that single execution gate.
            original.call(player, TianshuWctIntegration.hasTianshuTerminal(selected) ? selected : ticked);
        }
    }
}
