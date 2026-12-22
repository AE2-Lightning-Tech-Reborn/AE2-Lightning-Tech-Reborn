package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.common.loot.CanItemPerformAbility;

import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.TiangongItem;

@Mixin(CanItemPerformAbility.class)
abstract class TiangongShearsMixin {
    @Shadow @Final ItemAbility ability;

    // The item ability query alone has no block context to distinguish hoe and shears.
    @ModifyReturnValue(method = "test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z", at = @At("RETURN"))
    private boolean ae2lt$selectedShears(boolean result, LootContext context) {
        if (!result || ability != ItemAbilities.SHEARS_DIG) return result;
        var tool = context.getOptionalParameter(LootContextParams.TOOL);
        if (!(tool instanceof net.minecraft.world.item.ItemStack stack) || !(stack.getItem() instanceof TiangongItem)) return result;
        var state = context.getOptionalParameter(LootContextParams.BLOCK_STATE);
        if (state == null) return result;
        Form selected = TiangongItem.settings(stack).select(state);
        return selected == Form.SHEARS || selected == Form.AUTO;
    }
}
