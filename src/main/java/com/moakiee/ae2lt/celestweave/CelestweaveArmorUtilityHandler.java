package com.moakiee.ae2lt.celestweave;

import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.tags.FluidTags;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.living.MobEffectEvent;
import net.minecraftforge.event.entity.living.LivingEquipmentChangeEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.TickEvent.PlayerTickEvent;

import com.moakiee.ae2lt.integration.EquipmentIntegrations;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.celestweave.module.PhaseFlightSubmodule;
import com.moakiee.ae2lt.celestweave.module.HelmetEffects;
import com.moakiee.ae2lt.celestweave.module.WaterBreathingSubmodule;
import com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector;
import com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector.ActiveCapability;
import com.moakiee.ae2lt.celestweave.service.ArmorInteractionRangeService;
import com.moakiee.ae2lt.celestweave.service.ArmorMovementAssistService;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockService;

@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class CelestweaveArmorUtilityHandler {
    private CelestweaveArmorUtilityHandler() {
    }

    // 1.20.1 fires one PlayerTickEvent per phase instead of the 1.21 Pre/Post pair.
    @SubscribeEvent
    public static void onPlayerTick(PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) {
            return;
        }
        if (!(event.player instanceof ServerPlayer player)) {
            return;
        }
        PhaseLockService.tick(player);
        var capabilities = ArmorCapabilityCollector.collectPerInstalledStack(player);
        extinguishShieldedPlayer(player, capabilities);
        ArmorInteractionRangeService.tick(player, capabilities);
        ArmorMovementAssistService.tick(player, capabilities);
        tickPurification(player, capabilities);
        tickFoodSustain(player, capabilities);
        ActiveCapability phaseTraversal = findActivePhaseTraversal(capabilities);
        if (phaseTraversal != null
                && PhaseFlightSubmodule.shouldUsePhaseTraversal(player, phaseTraversal.armor())) {
            PhaseFlightSubmodule.applyTransientPhaseState(player);
        } else if (phaseTraversal == null && PhaseFlightSubmodule.hasTransientPhaseState(player)) {
            ItemStack escapeArmor = findPhaseFlightArmor(player);
            if (!PhaseFlightSubmodule.tickEscapePhase(player, escapeArmor)) {
                PhaseFlightSubmodule.clearTransientPhaseState(player);
            }
        }
    }

    /** Passive effects use the companion itself; player abilities and food data are separate. */
    public static void tickEntityUtilities(LivingEntity wearer) {
        var capabilities = ArmorCapabilityCollector.collectPerInstalledStack(wearer);
        extinguishShieldedPlayer(wearer, capabilities);
        ArmorInteractionRangeService.tick(wearer, capabilities);
        ArmorMovementAssistService.tick(wearer, capabilities);
        tickPurification(wearer, capabilities);
    }

    @SubscribeEvent
    public static void onLivingEquipmentChange(LivingEquipmentChangeEvent event) {
        LivingEntity player = event.getEntity();
        if (player.level().isClientSide()) {
            return;
        }
        ItemStack removedArmor = event.getFrom();
        if (removedArmor.isEmpty() || !(removedArmor.getItem() instanceof BaseCelestweaveArmorItem)) {
            return;
        }
        if (player instanceof ServerPlayer serverPlayer
                && PhaseLockService.keepsLogicallyEquipped(serverPlayer, event.getSlot(), removedArmor)) {
            return;
        }
        if (!PhaseFlightArmorRemovalRules.shouldDeactivateRemovedArmor(
                CelestweaveArmorState.getArmorId(removedArmor),
                celestweaveArmorId(event.getTo()))) {
            return;
        }
        deactivateRemovedArmor(player, removedArmor);
        if (!(player instanceof Player)) {
            tickEntityUtilities(player);
        }
    }

    @SubscribeEvent
    public static void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        clearPlayerRuntime(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerClone(PlayerEvent.Clone event) {
        clearPlayerRuntime(event.getOriginal());
        clearPlayerRuntime(event.getEntity());
    }

    @SubscribeEvent
    public static void onPlayerChangedDimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) {
            return;
        }
        forceResyncEquippedArmor(player);
    }

    @SubscribeEvent
    public static void onBreakSpeed(PlayerEvent.BreakSpeed event) {
        Player player = event.getEntity();
        var capabilities = ArmorCapabilityCollector.collectPerInstalledStack(player);
        double miningMultiplier = ArmorMovementAssistService.miningSpeedMultiplier(capabilities);
        double underwaterMultiplier = 1.0D;
        double airborneMultiplier = 1.0D;
        for (var active : capabilities) {
            if (!(active.capability() instanceof DeviceCapability.DigAffinity dig)) {
                continue;
            }
            if ("underwater".equals(dig.env())) {
                underwaterMultiplier = Math.max(underwaterMultiplier, dig.speedMul());
            } else if ("airborne".equals(dig.env())) {
                airborneMultiplier = Math.max(airborneMultiplier, dig.speedMul());
            }
        }

        boolean underwater = player.isEyeInFluid(FluidTags.WATER) || player.isUnderWater();
        boolean airborne = !player.onGround();
        double multiplier = miningMultiplier * digSpeedMultiplier(
                underwater,
                airborne,
                underwaterMultiplier,
                airborneMultiplier);
        if (Math.abs(multiplier - 1.0D) <= 1.0E-6D) {
            return;
        }

        event.setNewSpeed((float) (event.getNewSpeed() * multiplier));
    }

    @SubscribeEvent
    public static void onLivingJump(LivingEvent.LivingJumpEvent event) {
        LivingEntity entity = event.getEntity();
        if (!ArmorWearer.isEligible(entity)) {
            return;
        }
        double jump = ArmorMovementAssistService.jumpHeightMultiplier(
                ArmorCapabilityCollector.collectPerInstalledStack(entity));
        if (Math.abs(jump - 1.0D) <= 1.0E-6D) {
            return;
        }
        var motion = entity.getDeltaMovement();
        // Vertical impulse scales with the square root of the requested jump height.
        entity.setDeltaMovement(motion.x, motion.y * Math.sqrt(Math.max(0.0D, jump)), motion.z);
    }

    @SubscribeEvent
    public static void onMobEffectRemove(MobEffectEvent.Remove event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide() && event.getEffect() != null) {
            HelmetEffects.onEffectRemoved(entity, event.getEffect());
        }
    }

    @SubscribeEvent
    public static void onMobEffectExpired(MobEffectEvent.Expired event) {
        LivingEntity entity = event.getEntity();
        if (!entity.level().isClientSide() && event.getEffectInstance() != null) {
            HelmetEffects.onEffectRemoved(entity, event.getEffectInstance().getEffect());
        }
    }

    @SubscribeEvent
    public static void onMobEffectApplicable(MobEffectEvent.Applicable event) {
        LivingEntity player = event.getEntity();
        if (!player.level().isClientSide()) HelmetEffects.yieldToExternalEffect(player, event.getEffectInstance());
        if (!ArmorWearer.canRun(player)
                || !PurificationEffectRules.canPurify(event.getEffectInstance())) {
            return;
        }
        for (var active : ArmorCapabilityCollector.collectPerInstalledStack(player)) {
            if (active.capability() instanceof DeviceCapability.PurificationTuning) {
                // 1.20.1 exposes the cancellable result through the forge Event.Result enum.
                event.setResult(Event.Result.DENY);
                return;
            }
        }
    }

    private static void tickPurification(LivingEntity player, List<ActiveCapability> capabilities) {
        for (var active : capabilities) {
            if (!(active.capability() instanceof DeviceCapability.PurificationTuning purification)) {
                continue;
            }
            if (EquipmentIntegrations.MEKANISM) {
                com.moakiee.ae2lt.integration.mekanism.MekanismArmorIntegration.tickRadiationRegeneration(player);
            }
            int period = Math.max(1, purification.periodTicks());
            if (player.tickCount % period != 0) {
                continue;
            }
            int limit = Math.max(1, purification.strength());
            purifyEffects(player, limit);
        }
    }

    public static int purifyEffects(LivingEntity player, int maxEffects) {
        int removed = 0;
        for (var effect : List.copyOf(player.getActiveEffects())) {
            if (removed >= maxEffects) {
                break;
            }
            if (!PurificationEffectRules.canPurify(effect)) {
                continue;
            }
            if (player.removeEffect(effect.getEffect())) {
                removed++;
            }
        }
        return removed;
    }

    private static void tickFoodSustain(ServerPlayer player, List<ActiveCapability> capabilities) {
        if (player.isCreative() || player.isSpectator()) {
            return;
        }
        for (var active : capabilities) {
            if (!(active.capability() instanceof DeviceCapability.FoodSustain foodSustain)) {
                continue;
            }
            if (WaterBreathingSubmodule.getCooldown(active.armor(), player) > 0) {
                continue;
            }
            int intervalTicks = Math.max(1, foodSustain.checkIntervalTicks());
            int targetFood = Math.max(0, Math.min(20, foodSustain.targetFood()));
            float targetSaturation = Math.max(0.0F, Math.min(20.0F, foodSustain.targetSaturation()));
            FoodData foodData = player.getFoodData();
            int currentFood = foodData.getFoodLevel();
            float currentSaturation = foodData.getSaturationLevel();
            if (currentFood >= targetFood && currentSaturation >= targetSaturation) {
                WaterBreathingSubmodule.setCooldown(active.armor(), player, intervalTicks);
                return;
            }
            if (currentFood < targetFood) {
                foodData.setFoodLevel(Math.max(currentFood, targetFood));
            }
            if (currentSaturation < targetSaturation) {
                foodData.setSaturation(Math.max(currentSaturation, targetSaturation));
            }
            WaterBreathingSubmodule.setCooldown(active.armor(), player, intervalTicks);
            return;
        }
    }

    private static void extinguishShieldedPlayer(
            LivingEntity player,
            List<ActiveCapability> capabilities) {
        if (!player.isOnFire()) {
            return;
        }
        for (var active : capabilities) {
            if (active.capability() instanceof DeviceCapability.PurificationTuning
                    || active.capability() instanceof DeviceCapability.StagedMitigation staged
                    && ArmorMitigationRules.extinguishesFire(staged.stage())) {
                player.clearFire();
                player.setRemainingFireTicks(0);
                return;
            }
        }
    }

    @Nullable
    private static ActiveCapability findActivePhaseTraversal(List<ActiveCapability> capabilities) {
        for (var active : capabilities) {
            if (active.capability() instanceof DeviceCapability.PhaseTraversal) {
                return active;
            }
        }
        return null;
    }

    private static ItemStack findPhaseFlightArmor(Player player) {
        for (EquipmentSlot slot : List.of(
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET)) {
            ItemStack armor = CelestweaveEquipmentAccess.findArmor(player, slot);
            if (armor.isEmpty()) {
                continue;
            }
            if (CelestweaveArmorState.isSubmoduleInstalled(
                    armor,
                    player.level().registryAccess(),
                    PhaseFlightSubmodule.INSTANCE.id())) {
                return armor;
            }
        }
        return ItemStack.EMPTY;
    }

    @Nullable
    private static UUID celestweaveArmorId(ItemStack armor) {
        if (armor.isEmpty() || !(armor.getItem() instanceof BaseCelestweaveArmorItem)) {
            return null;
        }
        return CelestweaveArmorState.getArmorId(armor);
    }

    private static void deactivateRemovedArmor(LivingEntity player, ItemStack armor) {
        ArmorCapabilityCollector.clearCache(player);
        CelestweaveArmorState.syncSubmoduleActiveState(
                player,
                armor,
                player.level().registryAccess(),
                false,
                Dist.DEDICATED_SERVER);
    }

    private static void forceResyncEquippedArmor(ServerPlayer player) {
        ArmorCapabilityCollector.clearCache(player);
        for (EquipmentSlot slot : List.of(
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET)) {
            ItemStack armor = CelestweaveEquipmentAccess.findArmor(player, slot);
            if (armor.isEmpty()) {
                continue;
            }
            // Re-assert the authoritative phase-flight push after a dimension change; every other
            // submodule's active state the client derives from the (already synced) stack.
            CelestweaveArmorState.syncSubmoduleActiveState(
                    player,
                    armor,
                    player.level().registryAccess(),
                    true,
                    Dist.DEDICATED_SERVER,
                    true);
        }
    }

    private static void clearPlayerRuntime(Player player) {
        ArmorCapabilityCollector.clearCache(player);
        PhaseFlightMovementGuard.clear(player);
        PhaseFlightPlayerState.endControl(player);
        PhaseFlightSubmodule.clearTransientPhaseState(player);
        for (EquipmentSlot slot : List.of(
                EquipmentSlot.HEAD,
                EquipmentSlot.CHEST,
                EquipmentSlot.LEGS,
                EquipmentSlot.FEET)) {
            ItemStack armor = CelestweaveEquipmentAccess.findArmor(player, slot);
            if (!armor.isEmpty()) {
                CelestweaveArmorState.clearTransientRuntimeAndCaches(armor);
            }
        }
    }

    private static double digSpeedMultiplier(
            boolean underwater,
            boolean airborne,
            double underwaterMultiplier,
            double airborneMultiplier) {
        double multiplier = 1.0D;
        if (underwater) {
            multiplier *= Math.max(1.0D, underwaterMultiplier);
        }
        if (airborne) {
            multiplier *= Math.max(1.0D, airborneMultiplier);
        }
        return multiplier;
    }

}
