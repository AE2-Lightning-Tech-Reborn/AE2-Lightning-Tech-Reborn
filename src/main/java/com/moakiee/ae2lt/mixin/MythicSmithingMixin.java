package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.tiangong.TiangongItem;

@Pseudo
@Mixin(targets = {
        "dev.shadowsoffire.apotheosis.socket.WithdrawalRecipe",
        "dev.shadowsoffire.apotheosis.socket.AddSocketsRecipe",
        "dev.shadowsoffire.apotheosis.socket.SocketingRecipe",
        "dev.shadowsoffire.apotheosis.recipe.MaliceRecipe",
        "dev.shadowsoffire.apotheosis.recipe.SupremacyRecipe",
        "dev.shadowsoffire.apotheosis.affix.UnnamingRecipe"
}, remap = false)
abstract class MythicSmithingMixin {
    @ModifyReturnValue(method = "matches(Lnet/minecraft/world/item/crafting/SmithingRecipeInput;Lnet/minecraft/world/level/Level;)Z",
            at = @At("RETURN"), require = 0)
    private boolean ae2lt$protectTool(boolean result, SmithingRecipeInput input, Level level) {
        return result && !(input.base().getItem() instanceof TiangongItem)
                && !(input.base().getItem() instanceof ElectromagneticRailgunItem);
    }
}
