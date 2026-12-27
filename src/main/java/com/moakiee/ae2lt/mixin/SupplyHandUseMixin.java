package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.moakiee.ae2lt.logic.tianshu.terminal.SupplyUse;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(ServerPlayerGameMode.class)
abstract class SupplyHandUseMixin {
    @WrapMethod(method = "useItem")
    private InteractionResult ae2lt$useItem(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                           Operation<InteractionResult> original) {
        var use = SupplyUse.capture(player, hand);
        var result = original.call(player, level, stack, hand);
        if (use != null && result.consumesAction()) use.finish(player, hand, false);
        return result;
    }

    @WrapMethod(method = "useItemOn")
    private InteractionResult ae2lt$useItemOn(ServerPlayer player, Level level, ItemStack stack, InteractionHand hand,
                                             BlockHitResult hit, Operation<InteractionResult> original) {
        var use = SupplyUse.capture(player, hand);
        var result = original.call(player, level, stack, hand, hit);
        if (use != null && result.consumesAction()) use.finish(player, hand, false);
        return result;
    }
}
