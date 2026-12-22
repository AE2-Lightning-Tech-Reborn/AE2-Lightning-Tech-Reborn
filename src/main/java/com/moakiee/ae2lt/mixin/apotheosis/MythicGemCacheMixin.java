package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.tiangong.TiangongItem;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.adventure.socket.SocketHelper", remap = false)
abstract class MythicGemCacheMixin {
    @ModifyReturnValue(method = "hashSockets(Lnet/minecraft/world/item/ItemStack;)I",
            at = @At("RETURN"), require = 0)
    private static int ae2lt$includeForm(int original, ItemStack stack) {
        if (!(stack.getItem() instanceof TiangongItem)) return original;
        return 31 * original + TiangongItem.settings(stack).hashCode();
    }
}
