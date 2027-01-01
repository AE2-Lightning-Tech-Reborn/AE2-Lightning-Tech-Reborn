package com.moakiee.ae2lt.celestweave.service;

import java.util.List;
import java.util.UUID;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.common.ForgeMod;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.FlightSneakMovement;
import com.moakiee.ae2lt.celestweave.MovementAssistRules;
import com.moakiee.ae2lt.celestweave.module.EquipmentTuningSubmodule;
import com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector.ActiveCapability;
import com.moakiee.ae2lt.device.capability.DeviceCapability;

public final class ArmorMovementAssistService {
    private static final UUID SPEED_MODIFIER_ID =
            UUID.fromString("a1b2c3d4-5e6f-4a7b-8c9d-0e1f2a3b4c5d");
    private static final UUID STEP_HEIGHT_MODIFIER_ID =
            UUID.fromString("b2c3d4e5-6f7a-4b8c-9d0e-1f2a3b4c5d6e");
    private static final UUID SWIM_MODIFIER_ID =
            UUID.fromString("c3d4e5f6-7a8b-4c9d-0e1f-2a3b4c5d6e7f");
    private static final double EPSILON = 1.0E-6D;

    private ArmorMovementAssistService() {
    }

    public static void tick(LivingEntity player, List<ActiveCapability> capabilities) {
        double swim = 1.0D;
        double movementMultiplier = 1.0D;
        double stepHeight = MovementAssistRules.VANILLA_STEP_HEIGHT;
        boolean flightSneaking = player instanceof Player realPlayer && FlightSneakMovement.isActive(realPlayer);
        boolean suppressGroundMovement = player instanceof Player realPlayer && realPlayer.getAbilities().flying && !flightSneaking
                || player.isFallFlying()
                || player.isSwimming();

        for (var capability : capabilities) {
            if (!(capability.capability() instanceof DeviceCapability.MovementAssist)) {
                continue;
            }
            var speed = EquipmentTuningSubmodule.SPEED;
            var armor = capability.armor();
            if (speed.id().equals(capability.submoduleId())) {
                switch (CelestweaveArmorState.armorPart(armor)) {
                    case LEGS -> movementMultiplier = MovementAssistRules.movementMultiplier(
                            suppressGroundMovement || player.isInWater(), flightSneaking || player.isCrouching(),
                            player.isSprinting(), speed.multiplier(armor, "walk_speed_multiplier"),
                            speed.multiplier(armor, "sprint_speed_multiplier"), speed.multiplier(armor, "sneak_speed_multiplier"));
                    case FEET -> swim = speed.multiplier(armor, player.isSwimming() ? "swim_speed" : "underwater_speed");
                    case CHEST, HEAD -> {}
                }
                continue;
            }
            var distance = EquipmentTuningSubmodule.DISTANCE;
            if (distance.id().equals(capability.submoduleId())) {
                stepHeight = distance.stepHeight(armor);
            }
        }

        // 1.20.1 lacks BLOCK_BREAK_SPEED and JUMP_STRENGTH attributes; CelestweaveArmorUtilityHandler
        // applies chest mining speed in PlayerEvent.BreakSpeed and leg jump height in LivingJumpEvent.
        updateModifier(
                player,
                ForgeMod.SWIM_SPEED.get(),
                SWIM_MODIFIER_ID,
                player.isInWater() && !player.isFallFlying() ? swim - 1.0D : 0.0D,
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        updateModifier(
                player,
                Attributes.MOVEMENT_SPEED,
                SPEED_MODIFIER_ID,
                MovementAssistRules.speedModifierAmount(movementMultiplier),
                AttributeModifier.Operation.MULTIPLY_TOTAL);
        updateModifier(
                player,
                ForgeMod.STEP_HEIGHT_ADDITION.get(),
                STEP_HEIGHT_MODIFIER_ID,
                MovementAssistRules.stepHeightModifierAmount(stepHeight),
                AttributeModifier.Operation.ADDITION);
    }

    public static double miningSpeedMultiplier(List<ActiveCapability> capabilities) {
        double mining = 1.0D;
        for (var capability : capabilities) {
            if (!(capability.capability() instanceof DeviceCapability.MovementAssist)) {
                continue;
            }
            var speed = EquipmentTuningSubmodule.SPEED;
            if (speed.id().equals(capability.submoduleId())
                    && CelestweaveArmorState.armorPart(capability.armor()) == com.moakiee.ae2lt.celestweave.ArmorPart.CHEST) {
                mining = speed.multiplier(capability.armor(), "mining_speed");
            }
        }
        return mining;
    }

    public static double jumpHeightMultiplier(List<ActiveCapability> capabilities) {
        double jump = 1.0D;
        for (var capability : capabilities) {
            if (!(capability.capability() instanceof DeviceCapability.MovementAssist)) {
                continue;
            }
            var distance = EquipmentTuningSubmodule.DISTANCE;
            if (distance.id().equals(capability.submoduleId())) {
                jump = distance.multiplier(capability.armor(), "jump_height");
            }
        }
        return jump;
    }

    private static void updateModifier(
            LivingEntity player,
            Attribute attribute,
            UUID id,
            double amount,
            AttributeModifier.Operation operation) {
        AttributeInstance instance = player.getAttribute(attribute);
        if (instance == null) {
            return;
        }

        AttributeModifier existing = instance.getModifier(id);
        if (Math.abs(amount) < EPSILON) {
            if (existing != null) {
                instance.removeModifier(existing);
            }
            return;
        }

        if (existing != null
                && Math.abs(existing.getAmount() - amount) < EPSILON
                && existing.getOperation() == operation) {
            return;
        }

        if (existing != null) {
            instance.removeModifier(existing);
        }
        instance.addTransientModifier(new AttributeModifier(id, "celestweave_movement_assist", amount, operation));
    }
}
