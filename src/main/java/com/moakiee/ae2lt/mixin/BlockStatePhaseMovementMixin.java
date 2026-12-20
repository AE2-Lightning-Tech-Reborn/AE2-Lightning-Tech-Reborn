package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStatePhaseMovementMixin {
    @WrapOperation(
            method = "entityInside",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/Block;entityInside("
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/Level;"
                            + "Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/Entity;"
                            + "Lnet/minecraft/world/entity/InsideBlockEffectApplier;Z)V"))
    private void ae2lt$insideBlock(Block block, BlockState state, Level level, BlockPos pos, Entity entity,
            InsideBlockEffectApplier effectApplier, boolean isPrecise, Operation<Void> original) {
        // Honey limits the player's fall speed as part of sliding against a wall.
        if (entity instanceof Player player && block != Blocks.AIR && block != Blocks.HONEY_BLOCK
                && PhaseFlightMovementGuard.blocksExternalForces(player)) {
            PhaseFlightMovementGuard.runBlockContact(player,
                    () -> original.call(block, state, level, pos, entity, effectApplier, isPrecise));
        } else {
            original.call(block, state, level, pos, entity, effectApplier, isPrecise);
        }
    }
}
