package com.moakiee.ae2lt.integration.mekanism;

import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ICapabilityProvider;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.event.AttachCapabilitiesEvent;

import mekanism.api.lasers.ILaserDissipation;
import mekanism.api.math.FloatingLong;
import mekanism.api.radiation.IRadiationManager;
import mekanism.api.radiation.capability.IRadiationEntity;
import mekanism.api.radiation.capability.IRadiationShielding;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.lib.radiation.RadiationManager;
import mekanism.common.util.UnitDisplayUtils;

import org.jetbrains.annotations.Nullable;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.celestweave.ArmorWearer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.MekanismProtectionRules;
import com.moakiee.ae2lt.celestweave.module.MultidimensionalProtectionSubmodule;
import com.moakiee.ae2lt.celestweave.module.OverloadProtectionSubmodule;
import com.moakiee.ae2lt.celestweave.module.PurificationSubmodule;
import com.moakiee.ae2lt.celestweave.module.ResistanceSubmodule;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.celestweave.service.ArmorEnergyService;
import com.moakiee.ae2lt.celestweave.service.CelestweaveAdvancementService;
import com.moakiee.ae2lt.celestweave.state.ArmorRuntimeRegistry;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

/**
 * Optional native Mekanism protection capabilities for Celestweave.
 *
 * <p>Damage-event cancellation alone is too late for Mekanism's mechanics: radiation has already
 * been added to the entity and a laser has already passed its dissipation phase. These providers
 * participate in Mekanism's own calculations first; the generic armor damage capability remains
 * a final safety net for already accumulated radiation and direct damage calls.
 */
public final class MekanismArmorIntegration {
    private static final String LAST_RADIATION_PULSE = "ae2lt.last_radiation_pulse";
    private static final String DOSE_PULSES_LEFT = "ae2lt.dose_pulses_left";
    private static final int MAX_DOSE_PULSES = 60;
    private static final FloatingLong MAX_SIGNED_LONG = FloatingLong.createConst(Long.MAX_VALUE);
    private static final IRadiationShielding FULL_RADIATION_SHIELDING = () -> 1.0D;
    private static final CelestweaveLaserDissipation FULL_LASER_DISSIPATION =
            new CelestweaveLaserDissipation();

    public static final class CelestweaveLaserDissipation implements ILaserDissipation {
        private CelestweaveLaserDissipation() {
        }

        @Override
        public double getDissipationPercent() {
            return 1.0D;
        }

        @Override
        public double getRefractionPercent() {
            return 0.0D;
        }
    }

    private MekanismArmorIntegration() {
    }

    /**
     * Forge 1.20.1 has no RegisterCapabilitiesEvent.registerItem; item capabilities
     * are attached per-stack through AttachCapabilitiesEvent on the game bus.
     */
    public static void attachCapabilities(AttachCapabilitiesEvent<ItemStack> event) {
        ItemStack stack = event.getObject();
        if (!stack.is(ModItems.CELESTWEAVE_CORE.get())
                && !stack.is(ModItems.PHASE_LOCK_PROJECTION.get())) {
            return;
        }
        event.addCapability(
                new ResourceLocation(AE2LightningTech.MODID, "mekanism_armor_protection"),
                new ICapabilityProvider() {
                    @Override
                    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
                        if (cap == Capabilities.RADIATION_SHIELDING
                                && isProtectionActive(stack, PurificationSubmodule.INSTANCE.id())) {
                            return LazyOptional.of(() -> FULL_RADIATION_SHIELDING).cast();
                        }
                        if (cap == Capabilities.LASER_DISSIPATION
                                && hasLaserProtection(stack)) {
                            return LazyOptional.of(() -> FULL_LASER_DISSIPATION).cast();
                        }
                        return LazyOptional.empty();
                    }
                });
    }

    private static boolean hasLaserProtection(ItemStack stack) {
        return isProtectionActive(stack, ResistanceSubmodule.T1.id())
                || isProtectionActive(stack, ResistanceSubmodule.T2.id())
                || isProtectionActive(stack, OverloadProtectionSubmodule.ID)
                || isProtectionActive(stack, MultidimensionalProtectionSubmodule.ID);
    }

    static boolean isProtectionActive(ItemStack stack, String submoduleId) {
        var projectionLink = ModDataComponents.PHASE_LOCK_PROJECTION_LINK.get(stack);
        if (projectionLink != null) {
            return ArmorRuntimeRegistry.isSubmoduleRuntimeActive(projectionLink.armorId(), submoduleId);
        }
        return CelestweaveArmorState.isSubmoduleRuntimeActive(stack, submoduleId);
    }

    public static void tickRadiationRegeneration(LivingEntity player) {
        long now = player.level().getGameTime();
        int interval = MekanismProtectionRules.RADIATION_REGEN_INTERVAL_TICKS;
        if (now % interval != 0 || !player.isAlive()) return;
        var radiationManager = IRadiationManager.INSTANCE;
        if (!radiationManager.isRadiationEnabled()) return;
        var data = player.getPersistentData();
        long lastPulse = data.getLong(LAST_RADIATION_PULSE);
        if (data.contains(LAST_RADIATION_PULSE) && lastPulse == now) return;
        data.putLong(LAST_RADIATION_PULSE, now);
        int pulsesLeft = data.getInt(DOSE_PULSES_LEFT);
        if (lastPulse != now - interval || pulsesLeft < 1 || pulsesLeft > MAX_DOSE_PULSES) {
            pulsesLeft = MAX_DOSE_PULSES;
        }
        // 1.20.1: Capabilities.RADIATION_ENTITY returns LazyOptional; BASELINE/MIN_MAGNITUDE/RadiationScale
        // live on RadiationManager.
        var body = player.getCapability(Capabilities.RADIATION_ENTITY).resolve().orElse(null);
        double removed = cleanseDose(body, RadiationManager.BASELINE, pulsesLeft);
        if (removed > 0 && pulsesLeft > 1) {
            data.putInt(DOSE_PULSES_LEFT, pulsesLeft - 1);
        } else {
            data.remove(DOSE_PULSES_LEFT);
        }
        if (player.getHealth() >= player.getMaxHealth()) return;
        double radiationLevel = radiationManager.getRadiationLevel(player);
        double minimum = RadiationManager.MIN_MAGNITUDE;
        float healing = 0;
        if (MekanismProtectionRules.shouldRegenerate(now, radiationLevel, minimum, player.getHealth(), player.getMaxHealth())) {
            healing = MekanismProtectionRules.radiationHealing(RadiationManager.RadiationScale.getScaledDoseSeverity(radiationLevel));
        }
        if (removed > 0) {
            double doseHealing = MekanismProtectionRules.radiationHealing(RadiationManager.RadiationScale.getScaledDoseSeverity(removed))
                    * Math.min(1.0D, removed / Math.max(Double.MIN_NORMAL, minimum));
            healing = Math.max(healing, (float) doseHealing);
        }
        if (healing <= 0) return;
        float healthBefore = player.getHealth();
        player.heal(healing);
        if (player.getHealth() > healthBefore && player instanceof ServerPlayer serverPlayer) {
            CelestweaveAdvancementService.awardRadiationAssimilation(serverPlayer);
        }
    }

    private static double cleanseDose(@Nullable IRadiationEntity body, double baseline, int pulsesLeft) {
        if (body == null) return 0;
        double dose = body.getRadiation();
        if (!Double.isFinite(dose) || dose <= baseline) return 0;
        // Re-read the dose each second so Mekanism's own decay and external treatments still apply.
        double next = MekanismProtectionRules.remainingDose(dose, baseline, pulsesLeft);
        body.set(next);
        return dose - body.getRadiation();
    }

    /**
     * Called from the optional laser mixin at Mekanism's dissipation calculation, before the
     * absorbed Joules are removed from the beam.
     */
    public static void absorbLaserEnergy(
            LivingEntity target,
            FloatingLong absorbedEnergy) {
        if (!ArmorWearer.canRun(target)) {
            return;
        }
        ItemStack chest = CelestweaveEquipmentAccess.findArmor(target, EquipmentSlot.CHEST);
        if (chest.isEmpty() || !hasLaserProtection(chest)) {
            return;
        }
        var laserDissipation = chest.getCapability(Capabilities.LASER_DISSIPATION).resolve();
        if (laserDissipation.isEmpty() || laserDissipation.get() != FULL_LASER_DISSIPATION) {
            return;
        }
        if (absorbedEnergy == null || absorbedEnergy.isZero()) {
            return;
        }
        FloatingLong convertedEnergy = UnitDisplayUtils.EnergyUnit.FORGE_ENERGY
                .convertFrom(absorbedEnergy);
        long forgeEnergy = convertedEnergy.greaterThan(MAX_SIGNED_LONG)
                ? Long.MAX_VALUE
                : Math.max(0L, convertedEnergy.longValue());
        forgeEnergy = MekanismProtectionRules.recoveredEnergy(forgeEnergy, AE2LTCommonConfig.shieldLaserRecoveryPercent());
        ArmorEnergyService.receiveExternalEnergy(target, chest, forgeEnergy);
    }
}
