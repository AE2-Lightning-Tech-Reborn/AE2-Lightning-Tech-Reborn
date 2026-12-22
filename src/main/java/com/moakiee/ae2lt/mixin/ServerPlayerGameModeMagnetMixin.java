package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;

import com.moakiee.ae2lt.tiangong.MagnetDrops;

@Mixin(ServerPlayerGameMode.class)
abstract class ServerPlayerGameModeMagnetMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    @WrapMethod(method = "destroyBlock")
    private boolean ae2lt$magnetDestroyBlock(BlockPos pos, Operation<Boolean> original) {
        MagnetDrops.pushMining(level, player, player.getMainHandItem());
        try {
            return original.call(pos);
        } finally {
            MagnetDrops.popMining(level, player);
        }
    }
}
