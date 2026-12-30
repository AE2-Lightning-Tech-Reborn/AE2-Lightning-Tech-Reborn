package com.moakiee.ae2lt.mixin.ae2wtlib;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWctIntegration;
import de.mari_023.ae2wtlib.wut.recipe.Combine;
import de.mari_023.ae2wtlib.wut.recipe.Upgrade;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = {Combine.class, Upgrade.class}, remap = false)
public abstract class TianshuTerminalRecipeMixin {
    @ModifyReturnValue(method = "matches(Lnet/minecraft/world/item/crafting/CraftingInput;Lnet/minecraft/world/level/Level;)Z", at = @At("RETURN"), require = 0)
    private boolean ae2lt$rejectConflictingInputs(boolean original, CraftingInput input, Level level) {
        if (!original) return false;
        for (var stack : input.items()) {
            if (TianshuWctIntegration.hasTianshuCrafting(stack)) {
                return !((CraftingRecipe) this).assemble(input, level.registryAccess()).isEmpty();
            }
        }
        return true;
    }
}
