package com.moakiee.ae2lt.mixin.ae2wtlib;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuCraftingLocatorScope;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWctIntegration;
import de.mari_023.ae2wtlib.api.registration.WTDefinition;
import de.mari_023.ae2wtlib.api.terminal.WUTHandler;
import de.mari_023.ae2wtlib.wut.WTDefinitions;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = WUTHandler.class, remap = false)
public abstract class WutCraftingPredicateMixin {
    @ModifyReturnValue(method = "hasTerminal", at = @At("RETURN"), require = 0)
    private static boolean ae2lt$craftingEnhancementSource(boolean original, ItemStack stack, WTDefinition terminal) {
        return original || (TianshuCraftingLocatorScope.active() && terminal == WTDefinitions.CRAFTING
                && TianshuWctIntegration.hasTianshuCrafting(stack));
    }
}
