package com.moakiee.ae2lt.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import com.moakiee.ae2lt.celestweave.FlightSneakMovement;
import com.moakiee.ae2lt.celestweave.PhaseFlightControlRules;
import com.moakiee.ae2lt.celestweave.PhaseFlightPlayerState;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.network.PhaseFlightInputPacket;

/** Authorizes the vanilla space/shift vertical-flight impulse without authorizing world forces. */
@Mixin(LocalPlayer.class)
public abstract class LocalPlayerPhaseMovementMixin implements PhaseFlightPlayerState.ClientAccess {
    @Override
    public boolean ae2lt$isLocalClientPlayer() {
        return (Object) this == Minecraft.getInstance().player;
    }

    @ModifyExpressionValue(
            method = "aiStep",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;isMovingSlowly()Z"))
    private boolean ae2lt$applySneakInputWithoutKeyDelay(boolean movingSlowly) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (PhaseFlightPlayerState.isControlled(player) && PhaseFlightPlayerState.isFlying(player)) {
            var options = Minecraft.getInstance().options;
            return FlightSneakMovement.isActive(player, options.keyJump.isDown(), options.keyShift.isDown());
        }
        return movingSlowly;
    }

    @ModifyExpressionValue(
            method = "aiStep",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z",
                    opcode = Opcodes.GETFIELD))
    private boolean ae2lt$readEffectiveFlightState(boolean vanillaFlying) {
        return PhaseFlightPlayerState.readEffectiveFlying(
                (LocalPlayer) (Object) this,
                vanillaFlying);
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z",
                    opcode = Opcodes.PUTFIELD,
                    ordinal = 0))
    private void ae2lt$rejectAlwaysFlyingOverride(
            Abilities abilities,
            boolean requestedFlying,
            Operation<Void> original) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        original.call(
                abilities,
                PhaseFlightPlayerState.isFlightLocked(player)
                        ? PhaseFlightPlayerState.isFlying(player)
                        : requestedFlying);
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;onUpdateAbilities()V",
                    ordinal = 0))
    private void ae2lt$syncAlwaysFlyingUnlessLocked(LocalPlayer player, Operation<Void> original) {
        if (!PhaseFlightPlayerState.isFlightLocked(player)) {
            original.call(player);
        }
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z",
                    opcode = Opcodes.PUTFIELD,
                    ordinal = 1))
    private void ae2lt$applyPhaseFlightInput(
            Abilities abilities,
            boolean requestedFlying,
            Operation<Void> original) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        if (!ae2lt$isLocalClientPlayer()
                || !CelestweaveArmorState.isAnyClientFlightControlActive()
                && !PhaseFlightPlayerState.isFlightLocked(player)) {
            original.call(abilities, requestedFlying);
            return;
        }
        PhaseFlightPlayerState.activate(player);
        if (PhaseFlightControlRules.rejectFlightToggle(
                PhaseFlightMovementGuard.isPhaseModeEnabled(player),
                PhaseFlightControlRules.intersectsWorldCollision(player),
                requestedFlying)) {
            requestedFlying = true;
        }
        if (requestedFlying && player.isFallFlying()) {
            player.stopFallFlying();
        }
        PhaseFlightPlayerState.applyFlightInput(player, requestedFlying);
        PacketDistributor.sendToServer(PhaseFlightInputPacket.flight(
                PhaseFlightPlayerState.isJumpHeld(player),
                requestedFlying));
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;onUpdateAbilities()V",
                    ordinal = 1))
    private void ae2lt$useSinglePhaseFlightInputPath(LocalPlayer player, Operation<Void> original) {
        if (!ae2lt$isLocalClientPlayer()
                || !CelestweaveArmorState.isAnyClientFlightControlActive()
                && !PhaseFlightPlayerState.isFlightLocked(player)) {
            original.call(player);
        }
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "FIELD",
                    target = "Lnet/minecraft/world/entity/player/Abilities;flying:Z",
                    opcode = Opcodes.PUTFIELD,
                    ordinal = 2))
    private void ae2lt$preserveLockedFlightOnLanding(
            Abilities abilities,
            boolean requestedFlying,
            Operation<Void> original) {
        LocalPlayer player = (LocalPlayer) (Object) this;
        boolean effectiveFlying = PhaseFlightControlRules.preserveFlightOnLanding(
                PhaseFlightPlayerState.isFlightLocked(player),
                PhaseFlightMovementGuard.isPhaseModeEnabled(player),
                PhaseFlightPlayerState.isFlying(player))
                ? PhaseFlightPlayerState.isFlying(player)
                : requestedFlying;
        original.call(abilities, effectiveFlying);
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;onUpdateAbilities()V",
                    ordinal = 2))
    private void ae2lt$syncLandingExitUnlessLocked(LocalPlayer player, Operation<Void> original) {
        if (!PhaseFlightControlRules.preserveFlightOnLanding(
                PhaseFlightPlayerState.isFlightLocked(player),
                PhaseFlightMovementGuard.isPhaseModeEnabled(player),
                PhaseFlightPlayerState.isFlying(player))) {
            original.call(player);
        }
    }

    @ModifyReturnValue(method = "isCrouching", at = @At("RETURN"))
    private boolean ae2lt$exposePhaseFlightCrouchChord(boolean original) {
        if (original || !ae2lt$isLocalClientPlayer()) {
            return original;
        }
        LocalPlayer player = (LocalPlayer) (Object) this;
        boolean crouchChord = PhaseFlightControlRules.isCrouchChord(
                CelestweaveArmorState.isAnyClientFlightControlActive(),
                PhaseFlightPlayerState.isJumpHeld(player),
                player.isShiftKeyDown());
        boolean groundCrouch = PhaseFlightControlRules.exposeGroundCrouch(
                PhaseFlightPlayerState.isFlightLocked(player),
                PhaseFlightMovementGuard.isPhaseModeEnabled(player),
                PhaseFlightPlayerState.isFlying(player),
                player.onGround(),
                player.isShiftKeyDown());
        return crouchChord || groundCrouch;
    }

    @WrapOperation(
            method = "aiStep",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/client/player/LocalPlayer;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void ae2lt$authorizeVerticalFlightInput(
            LocalPlayer player,
            Vec3 movement,
            Operation<Void> original) {
        PhaseFlightMovementGuard.runAsSelfMovement(
                player,
                () -> original.call(player, movement));
    }
}
