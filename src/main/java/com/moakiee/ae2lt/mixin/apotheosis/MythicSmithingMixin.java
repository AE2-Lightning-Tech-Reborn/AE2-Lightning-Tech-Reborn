package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import dev.shadowsoffire.apotheosis.adventure.AdventureModule;
import dev.shadowsoffire.apotheosis.adventure.socket.AddSocketsRecipe;
import dev.shadowsoffire.apotheosis.adventure.socket.SocketingRecipe;
import dev.shadowsoffire.apotheosis.adventure.socket.UnnamingRecipe;
import dev.shadowsoffire.apotheosis.adventure.socket.WithdrawalRecipe;
import net.minecraft.world.Container;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.tiangong.PhaseEnchantments;

/**
 * Blocks Apotheosis smithing recipes (gem withdrawal, socketing, adding sockets,
 * unnaming) on phase-managed equipment so shared upgrades cannot be extracted,
 * socketed externally, or mutated outside the Phase Workstation.
 */
@Pseudo
@Mixin({
        WithdrawalRecipe.class,
        AddSocketsRecipe.class,
        SocketingRecipe.class,
        UnnamingRecipe.class
})
abstract class MythicSmithingMixin {
    @ModifyReturnValue(method = "matches(Lnet/minecraft/world/Container;Lnet/minecraft/world/level/Level;)Z",
            at = @At("RETURN"), require = 0)
    private boolean ae2lt$protectManagedGear(boolean result, Container inv, Level level) {
        return result && !PhaseEnchantments.mythicProtected(inv.getItem(AdventureModule.ApothSmithingRecipe.BASE));
    }
}
