package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.moakiee.ae2lt.logic.tianshu.terminal.SupplyUse;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LivingEntity.class)
abstract class SupplyConsumptionMixin {
    @WrapMethod(method = "completeUsingItem")
    private void ae2lt$finishUsing(Operation<Void> original) {
        if ((Object) this instanceof ServerPlayer player && player.isUsingItem()) {
            var hand = player.getUsedItemHand();
            var use = SupplyUse.capture(player, hand);
            original.call();
            if (use != null) use.finish(player, hand, false);
        } else original.call();
    }

    @WrapOperation(method = "checkTotemDeathProtection", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;shrink(I)V"), require = 1)
    private void ae2lt$consumeTotem(ItemStack stack, int amount, Operation<Void> original, @Local InteractionHand hand) {
        if ((Object) this instanceof ServerPlayer player && player.getItemInHand(hand) == stack) {
            var use = SupplyUse.capture(player, hand);
            original.call(stack, amount);
            if (use != null) use.finish(player, hand, true);
        } else original.call(stack, amount);
    }
}
