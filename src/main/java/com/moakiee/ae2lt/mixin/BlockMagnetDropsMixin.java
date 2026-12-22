package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import com.moakiee.ae2lt.tiangong.MagnetDrops;

@Mixin(Block.class)
abstract class BlockMagnetDropsMixin {
    @WrapMethod(method = "dropResources(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/entity/BlockEntity;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/ItemStack;Z)V",
            remap = false)
    private static void ae2lt$magnetDropResources(BlockState state, Level level, BlockPos pos,
            @Nullable BlockEntity blockEntity, @Nullable Entity entity, ItemStack tool, boolean dropXp,
            Operation<Void> original) {
        ServerPlayer player = entity instanceof ServerPlayer sp ? sp : null;
        if (player != null) MagnetDrops.pushMining(level, player, tool);
        try {
            original.call(state, level, pos, blockEntity, entity, tool, dropXp);
        } finally {
            if (player != null) MagnetDrops.popMining(level, player);
        }
    }
}
