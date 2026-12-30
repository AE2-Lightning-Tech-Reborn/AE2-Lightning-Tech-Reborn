package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import com.moakiee.ae2lt.logic.railgun.RailgunDamageSource;
import com.moakiee.ae2lt.registry.ModItems;

@Pseudo
@Mixin(targets = "dev.shadowsoffire.apotheosis.affix.effect.TelepathicAffix", remap = false)
abstract class MythicTelepathicMixin {
    private static final String HAND = "Lnet/minecraft/world/entity/LivingEntity;getMainHandItem()Lnet/minecraft/world/item/ItemStack;";

    @ModifyExpressionValue(method = "drops(Lnet/neoforged/neoforge/event/entity/living/LivingDropsEvent;)V",
            at = @At(value = "INVOKE", target = HAND), require = 0)
    private static ItemStack ae2lt$killWeapon(ItemStack original, LivingDropsEvent event) {
        return event.getSource() instanceof RailgunDamageSource shot ? shot.getWeaponItem() : original;
    }

    @ModifyExpressionValue(method = "drops(Lnet/neoforged/neoforge/event/level/BlockDropsEvent;)V",
            at = @At(value = "INVOKE", target = HAND), require = 0)
    private static ItemStack ae2lt$miningTool(ItemStack original, BlockDropsEvent event) {
        var tool = event.getTool();
        return tool.is(ModItems.TIANGONG) || tool.is(ModItems.ELECTROMAGNETIC_RAILGUN) ? tool : original;
    }
}
