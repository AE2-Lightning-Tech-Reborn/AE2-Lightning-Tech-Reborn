package com.moakiee.ae2lt.mixin;

import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.tiangong.TiangongItem;

/** These two slots receive their validation predicate from the owning menu. */
@Pseudo
@Mixin(targets = {
        "dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingMenu$1",
        "dev.shadowsoffire.apotheosis.affix.reforging.ReforgingMenu$1"
}, remap = false)
abstract class MythicWorkbenchSlotMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true, require = 0)
    private static Predicate<ItemStack> ae2lt$filter(Predicate<ItemStack> original) {
        return stack -> !(stack.getItem() instanceof TiangongItem)
                && !(stack.getItem() instanceof ElectromagneticRailgunItem) && original.test(stack);
    }
}
