package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.tiangong.PhaseEnchantments;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.affix.salvaging.SalvagingRecipe", remap = false)
abstract class MythicSalvagingMixin {
    @ModifyReturnValue(method = "matches(Lnet/minecraft/world/item/crafting/SingleRecipeInput;Lnet/minecraft/world/level/Level;)Z",
            at = @At("RETURN"), require = 0)
    private boolean ae2lt$protectPhaseTool(boolean result, SingleRecipeInput input, Level level) {
        return result && !PhaseEnchantments.mythicProtected(input.getItem(0));
    }
}
