package com.moakiee.ae2lt.integration.mekanism;

import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

import mekanism.api.lasers.ILaserDissipation;
import mekanism.api.radiation.IRadiationManager;
import mekanism.api.radiation.capability.IRadiationEntity;
import mekanism.api.radiation.capability.IRadiationShielding;
import mekanism.common.capabilities.Capabilities;
import mekanism.common.lib.radiation.RadiationScale;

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
 */
public final class MekanismArmorIntegration {
    private static final String LAST_RADIATION_PULSE = "ae2lt.last_radiation_pulse";
    private static final String DOSE_PULSES_LEFT = "ae2lt.dose_pulses_left";
    private static final int MAX_DOSE_PULSES = 60;
    private static final IRadiationShielding FULL_RADIATION_SHIELDING = () -> 1.0D;
    private static final CelestweaveLaserDissipation FULL_LASER_DISSIPATION =
            new CelestweaveLaserDissipation();

    public static final class CelestweaveLaserDissipation implements ILaserDissipation {
        private CelestweaveLaserDissipation() {
        }

        @Override
        public float getDissipationPercent() {
            return 1.0F;
        }

        @Override
        public float getRefractionPercent() {
            return 0.0F;
        }
    }

    private MekanismArmorIntegration() {
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerItem(
                Capabilities.RADIATION_SHIELDING,
                (stack, context) -> isProtectionActive(stack, PurificationSubmodule.INSTANCE.id())
                        ? FULL_RADIATION_SHIELDING
                        : null,
                ModItems.CELESTWEAVE_CORE.get(),
                ModItems.PHASE_LOCK_PROJECTION.get());
        event.registerItem(
                Capabilities.LASER_DISSIPATION,
                (stack, context) -> hasLaserProtection(stack)
                        ? FULL_LASER_DISSIPATION
                        : null,
                ModItems.CELESTWEAVE_CORE.get(),
                ModItems.PHASE_LOCK_PROJECTION.get());
    }

    private static boolean hasLaserProtection(ItemStack stack) {
        return isProtectionActive(stack, ResistanceSubmodule.T1.id())
                || isProtectionActive(stack, ResistanceSubmodule.T2.id())
                || isProtectionActive(stack, OverloadProtectionSubmodule.ID)
                || isProtectionActive(stack, MultidimensionalProtectionSubmodule.ID);
    }

    static boolean isProtectionActive(ItemStack stack, String submoduleId) {
        var projectionLink = stack.get(ModDataComponents.PHASE_LOCK_PROJECTION_LINK.get());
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
        long lastPulse = data.getLongOr(LAST_RADIATION_PULSE, 0L);
        if (data.contains(LAST_RADIATION_PULSE) && lastPulse == now) return;
        data.putLong(LAST_RADIATION_PULSE, now);
        int pulsesLeft = data.getIntOr(DOSE_PULSES_LEFT, 0);
        if (lastPulse != now - interval || pulsesLeft < 1 || pulsesLeft > MAX_DOSE_PULSES) {
            pulsesLeft = MAX_DOSE_PULSES;
        }
        var body = player.getCapability(Capabilities.RADIATION_ENTITY);
        double removed = cleanseDose(body, radiationManager.baselineRadiation(), pulsesLeft);
        if (removed > 0 && pulsesLeft > 1) {
            data.putInt(DOSE_PULSES_LEFT, pulsesLeft - 1);
        } else {
            data.remove(DOSE_PULSES_LEFT);
        }
        if (player.getHealth() >= player.getMaxHealth()) return;
        double radiationLevel = radiationManager.getRadiationLevel(player);
        double minimum = radiationManager.minRadiationMagnitude();
        float healing = 0;
        if (MekanismProtectionRules.shouldRegenerate(now, radiationLevel, minimum, player.getHealth(), player.getMaxHealth())) {
            healing = MekanismProtectionRules.radiationHealing(RadiationScale.getScaledDoseSeverity(radiationLevel));
        }
        if (removed > 0) {
            double doseHealing = MekanismProtectionRules.radiationHealing(RadiationScale.getScaledDoseSeverity(removed))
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

    private static double cleanseDose(IRadiationEntity body, double baseline, int pulsesLeft) {
        if (body == null) return 0;
        double dose = body.getRadiation();
        if (!Double.isFinite(dose) || dose <= baseline) return 0;
        double next = MekanismProtectionRules.remainingDose(dose, baseline, pulsesLeft);
        body.set(next);
        return dose - body.getRadiation();
    }

    /**
     * Called from the optional laser mixin at Mekanism's dissipation calculation, before the
     * absorbed FE are removed from the beam. Credits are applied after the laser transaction commits.
     */
    public static void absorbLaserEnergy(
            ILaserDissipation dissipation,
            LivingEntity target,
            int availableEnergy,
            float dissipationPercent,
            TransactionContext transaction) {
        if (dissipation != FULL_LASER_DISSIPATION || !ArmorWearer.canRun(target)) {
            return;
        }
        long absorbedEnergy = MekanismProtectionRules.absorbedEnergy(availableEnergy, dissipationPercent);
        long recoveredEnergy = MekanismProtectionRules.recoveredEnergy(
                absorbedEnergy, AE2LTCommonConfig.shieldLaserRecoveryPercent());
        if (recoveredEnergy > 0) {
            LaserCredit.enqueue(transaction, () -> creditLaserEnergy(target, recoveredEnergy));
        }
    }

    private static void creditLaserEnergy(LivingEntity target, long recoveredEnergy) {
        if (!ArmorWearer.canRun(target)) return;
        ItemStack chest = CelestweaveEquipmentAccess.findArmor(target, EquipmentSlot.CHEST);
        if (chest.isEmpty() || !hasLaserProtection(chest)) {
            return;
        }
        ArmorEnergyService.receiveExternalEnergy(target, chest, recoveredEnergy);
    }

    static final class LaserCredit extends SnapshotJournal<Boolean> {
        private final Runnable action;
        private boolean pending;

        private LaserCredit(Runnable action) { this.action = action; }

        static void enqueue(TransactionContext transaction, Runnable action) {
            var credit = new LaserCredit(action);
            credit.updateSnapshots(transaction);
            credit.pending = true;
        }

        @Override protected Boolean createSnapshot() { return pending; }
        @Override protected void revertToSnapshot(Boolean snapshot) { pending = snapshot; }
        @Override protected void onRootCommit(Boolean original) {
            if (pending) {
                pending = false;
                action.run();
            }
        }
    }
}
