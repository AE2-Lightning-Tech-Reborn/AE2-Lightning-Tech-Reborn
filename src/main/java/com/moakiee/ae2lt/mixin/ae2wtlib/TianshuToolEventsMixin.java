package com.moakiee.ae2lt.mixin.ae2wtlib;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuToolAction;
import de.mari_023.ae2wtlib.AE2wtlibEvents;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(value = AE2wtlibEvents.class, remap = false)
public abstract class TianshuToolEventsMixin {
    @WrapMethod(method = "pickBlock(Lnet/minecraft/server/level/ServerPlayer;Lnet/minecraft/world/item/ItemStack;)V")
    private static void ae2lt$pickFromBoundSource(ServerPlayer player, ItemStack stack, Operation<Void> original) {
        if (stack.isEmpty() || player.isSpectator()) return;
        try (var action = TianshuToolAction.enter(player)) {
            var handler = CraftingTerminalHandler.getCraftingTerminalHandler(player);
            if (!handler.inRange()) return;
            original.call(player, stack);
        }
    }
    @WrapMethod(method = "insertStackInME")
    private static boolean ae2lt$insertIntoBoundSource(ItemStack stack, Player player, Operation<Boolean> original) {
        if (player.level().isClientSide()) return original.call(stack, player);
        try (var action = TianshuToolAction.enter(player)) { return original.call(stack, player); }
    }
    @WrapMethod(method = "restock")
    private static void ae2lt$restockFromBoundSource(ServerPlayer player, ItemStack stack, int count,
            Consumer<ItemStack> setStack, Operation<Void> original) {
        try (var action = TianshuToolAction.enter(player)) { original.call(player, stack, count, setStack); }
    }
}
