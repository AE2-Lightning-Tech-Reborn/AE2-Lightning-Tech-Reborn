package com.moakiee.ae2lt.mixin;

import appeng.util.InteractionUtil;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.TiangongItem;

@Mixin(value = InteractionUtil.class, remap = false)
abstract class TiangongWrenchMixin {
    @ModifyReturnValue(method = {"canWrenchRotate", "canWrenchDisassemble"}, at = @At("RETURN"))
    private static boolean ae2lt$wrench(boolean result, ItemStack stack) {
        return result || stack.getItem() instanceof TiangongItem && TiangongItem.settings(stack).uses(Form.WRENCH);
    }
}
