package com.moakiee.ae2lt.mixin.apotheosis;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.event.entity.living.LivingDropsEvent;

import com.moakiee.ae2lt.logic.railgun.RailgunDamageSource;

@Pseudo
@Mixin(targets = {
        "dev.shadowsoffire.apotheosis.ench.enchantments.masterwork.ScavengerEnchant",
        "dev.shadowsoffire.apotheosis.ench.enchantments.masterwork.KnowledgeEnchant"
}, remap = false)
abstract class MythicEnchantLootMixin {
    @ModifyExpressionValue(method = "drops(Lnet/minecraft/world/entity/player/Player;Lnet/minecraftforge/event/entity/living/LivingDropsEvent;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/player/Player;getMainHandItem()Lnet/minecraft/world/item/ItemStack;",
                    remap = true),
            require = 0)
    private ItemStack ae2lt$enchantmentWeapon(ItemStack original, Player player, LivingDropsEvent event) {
        return event.getSource() instanceof RailgunDamageSource shot ? shot.getWeaponItem() : original;
    }
}
