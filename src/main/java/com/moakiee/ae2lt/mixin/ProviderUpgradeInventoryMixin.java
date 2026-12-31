package com.moakiee.ae2lt.mixin;

import appeng.api.upgrades.UpgradeInventories;
import com.llamalad7.mixinextras.sugar.Local;
import com.moakiee.ae2lt.block.OverloadedPatternProviderBlock;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.level.ItemLike;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(value = UpgradeInventories.class, remap = false)
public abstract class ProviderUpgradeInventoryMixin {
    // Applied Flux creates a single-slot inventory during provider construction.
    @ModifyVariable(method = "forMachine", at = @At("HEAD"), argsOnly = true)
    private static int ae2lt$providerSlots(int slots, @Local(argsOnly = true) ItemLike machine) {
        return machine instanceof BlockItem item && item.getBlock() instanceof OverloadedPatternProviderBlock<?>
                ? Math.max(slots, OverloadedPatternProviderBlockEntity.UPGRADE_SLOTS) : slots;
    }
}
