package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;

/** Excludes only the phase-flying placer from the normal block obstruction check. */
@Mixin(BlockItem.class)
public abstract class BlockItemPhasePlacementMixin {
    @WrapOperation(
            method = "canPlace",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/level/Level;isUnobstructed(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Z"))
    private boolean ae2lt$ignorePhaseFlyingPlacers(
            Level level,
            BlockState state,
            BlockPos pos,
            CollisionContext collisionContext,
            Operation<Boolean> original,
            @Local(argsOnly = true) BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (!PhaseFlightMovementGuard.isPhaseFlightActive(player)) {
            return original.call(level, state, pos, collisionContext);
        }

        VoxelShape localShape = state.getCollisionShape(level, pos, collisionContext);
        return localShape.isEmpty() || level.isUnobstructed(
                player,
                localShape.move(pos.getX(), pos.getY(), pos.getZ()));
    }
}
