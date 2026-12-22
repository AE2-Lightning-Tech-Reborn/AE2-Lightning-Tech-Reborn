package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.level.storage.loot.LootContext;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraftforge.common.ToolAction;
import net.minecraftforge.common.ToolActions;
import net.minecraftforge.common.loot.CanToolPerformAction;

import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.TiangongItem;

@Mixin(CanToolPerformAction.class)
abstract class TiangongShearsMixin {
    @Shadow(remap = false)
    @Final
    ToolAction action;

    // The tool action query alone has no block context to distinguish hoe and shears.
    @ModifyReturnValue(method = "test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z", at = @At("RETURN"), remap = false)
    private boolean ae2lt$selectedShears(boolean result, LootContext context) {
        if (!result || action != ToolActions.SHEARS_DIG) return result;
        var stack = context.getParamOrNull(LootContextParams.TOOL);
        if (stack == null || !(stack.getItem() instanceof TiangongItem)) return result;
        var state = context.getParamOrNull(LootContextParams.BLOCK_STATE);
        if (state == null) return result;
        Form selected = TiangongItem.settings(stack).select(state);
        return selected == Form.SHEARS || selected == Form.AUTO;
    }
}
