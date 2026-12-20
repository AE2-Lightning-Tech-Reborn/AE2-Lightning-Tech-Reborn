package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import com.moakiee.ae2lt.celestweave.PhaseFlightControlRules;
import com.moakiee.ae2lt.celestweave.PhaseFlightPlayerState;
import com.moakiee.ae2lt.celestweave.PhaseWingFlight;

/** Guards the two lowest-level mutation paths used by force and coordinate based movers. */
@Mixin(Entity.class)
public abstract class EntityPhaseMovementMixin {
    @Inject(method = "isCrouching", at = @At("HEAD"), cancellable = true)
    private void ae2lt$exposePhaseFlightCrouchChord(CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this instanceof Player player
                && PhaseFlightControlRules.isCrouchChord(
                        PhaseWingFlight.canUse(player),
                        PhaseFlightPlayerState.isJumpHeld(player),
                        player.isShiftKeyDown())) {
            cir.setReturnValue(true);
        }
    }

    @WrapOperation(
            method = "applyEffectsFromBlocks(Ljava/util/List;)V",
            at = @At(value = "INVOKE",
                    target = "Lnet/minecraft/world/level/block/Block;stepOn("
                            + "Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;"
                            + "Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/Entity;)V"))
    private void ae2lt$stepOnBlock(Block block, Level level, BlockPos pos, BlockState state, Entity entity,
            Operation<Void> original) {
        // Slime applies its native step friction here. Landing and bounce run separately.
        if (entity instanceof Player player && block != Blocks.SLIME_BLOCK
                && PhaseFlightMovementGuard.blocksExternalForces(player)) {
            PhaseFlightMovementGuard.runBlockContact(player, () -> original.call(block, level, pos, state, entity));
        } else {
            original.call(block, level, pos, state, entity);
        }
    }

    @Inject(
            method = "move(Lnet/minecraft/world/entity/MoverType;Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ae2lt$blockExternalPhaseFlightMove(MoverType moverType, Vec3 movement, CallbackInfo ci) {
        if ((Object) this instanceof Player player
                && PhaseFlightMovementGuard.blocksExternalForces(player)
                && !PhaseFlightMovementGuard.isSelfMovementAuthorized(player)) {
            ci.cancel();
        }
    }

    @Inject(
            method = "setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V",
            at = @At("HEAD"),
            cancellable = true)
    private void ae2lt$blockExternalPhaseFlightForce(Vec3 movement, CallbackInfo ci) {
        if ((Object) this instanceof Player player
                && PhaseFlightMovementGuard.blocksExternalForces(player)
                && !PhaseFlightMovementGuard.isSelfMovementAuthorized(player)) {
            ci.cancel();
        }
    }

    @Inject(method = "setPosRaw(DDD)V", at = @At("HEAD"), cancellable = true)
    private void ae2lt$blockExternalPhaseFlightTeleport(double x, double y, double z, CallbackInfo ci) {
        if (!((Object) this instanceof Player player)
                || !PhaseFlightMovementGuard.blocksExternalTeleports(player)
                || PhaseFlightMovementGuard.isSelfTeleportAuthorized(player)
                || PhaseFlightMovementGuard.isMovementPositionUpdate()) {
            return;
        }
        Vec3 current = player.position();
        if (Double.compare(current.x, x) != 0
                || Double.compare(current.y, y) != 0
                || Double.compare(current.z, z) != 0) {
            if (player instanceof ServerPlayer serverPlayer) {
                PhaseFlightMovementGuard.notifyBlockedTeleport(serverPlayer, new Vec3(x, y, z));
            }
            ci.cancel();
        }
    }
}
