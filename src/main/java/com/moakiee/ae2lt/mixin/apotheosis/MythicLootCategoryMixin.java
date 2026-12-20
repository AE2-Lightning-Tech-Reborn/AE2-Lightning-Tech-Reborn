package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.ItemStack;

import dev.shadowsoffire.apotheosis.adventure.loot.LootCategory;

import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.tiangong.MythicIntegration;
import com.moakiee.ae2lt.tiangong.TiangongItem;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.adventure.loot.LootCategory", remap = false)
abstract class MythicLootCategoryMixin {
    @ModifyReturnValue(method = "forItem(Lnet/minecraft/world/item/ItemStack;)Ldev/shadowsoffire/apotheosis/adventure/loot/LootCategory;",
            at = @At("RETURN"), require = 0)
    private static LootCategory ae2lt$phaseCategory(LootCategory original, ItemStack stack) {
        if (stack.getItem() instanceof TiangongItem) return MythicIntegration.category(TiangongItem.settings(stack));
        if (stack.getItem() instanceof ElectromagneticRailgunItem) return MythicIntegration.categoryForRailgun();
        return original;
    }
}
