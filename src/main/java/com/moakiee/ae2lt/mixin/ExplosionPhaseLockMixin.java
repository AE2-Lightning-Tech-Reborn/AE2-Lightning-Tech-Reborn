package com.moakiee.ae2lt.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import java.util.Map;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Forge 1.20.1 does not have NeoForge's ExplosionKnockbackEvent. Zero both server velocity
 * and the per-player ClientboundExplodePacket impulse while preserving explosion damage.
 */
@Mixin(Explosion.class)
public abstract class ExplosionPhaseLockMixin {
    @WrapOperation(
            method = "explode",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/world/entity/Entity;setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V"))
    private void ae2lt$blockExplosionKnockback(Entity entity, Vec3 movement, Operation<Void> original) {
        if (entity instanceof Player player && PhaseFlightMovementGuard.blocksExternalForces(player)) {
            return;
        }
        original.call(entity, movement);
    }

    @WrapOperation(
            method = "explode",
            at = @At(
                    value = "INVOKE",
                    target = "Ljava/util/Map;put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;"))
    private Object ae2lt$zeroExplosionPlayerPacketKnockback(
            Map<Player, Vec3> hitPlayers, Object key, Object value, Operation<Object> original) {
        if (key instanceof Player player && PhaseFlightMovementGuard.blocksExternalForces(player)) {
            return original.call(hitPlayers, key, Vec3.ZERO);
        }
        return original.call(hitPlayers, key, value);
    }
}
