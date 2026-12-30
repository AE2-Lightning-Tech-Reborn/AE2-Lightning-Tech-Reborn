package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.tiangong.PhaseEnchantments;

/**
 * Blocks Apotheosis smithing recipes (gem withdrawal, socketing, adding sockets,
 * malice, supremacy, unnaming) on phase-managed equipment so shared upgrades
 * cannot be extracted, socketed externally, or mutated outside the Phase Workstation.
 */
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
    private boolean ae2lt$protectManagedGear(boolean result, SmithingRecipeInput input, Level level) {
        return result && !PhaseEnchantments.mythicProtected(input.base());
    }
}
