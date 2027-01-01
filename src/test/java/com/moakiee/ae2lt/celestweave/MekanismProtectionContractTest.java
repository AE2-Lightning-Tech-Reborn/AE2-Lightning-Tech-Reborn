package com.moakiee.ae2lt.celestweave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class MekanismProtectionContractTest {

    @Test
    void protectionModulesTargetMekanismsExactDamageTypes() {
        assertEquals("mekanism:radiation", MekanismProtectionRules.RADIATION.location().toString());
        assertEquals("mekanism:laser", MekanismProtectionRules.LASER.location().toString());
    }

    @Test
    void optionalIntegrationSupportsRealAndPhaseLockedChestplates() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/integration/mekanism/MekanismArmorIntegration.java"));

        assertTrue(source.contains("Capabilities.RADIATION_SHIELDING"));
        assertTrue(source.contains("Capabilities.LASER_DISSIPATION"));
        assertTrue(source.contains("ModItems.CELESTWEAVE_CORE.get()"));
        assertTrue(source.contains("ModItems.PHASE_LOCK_PROJECTION.get()"));
        assertTrue(source.contains("projectionLink.armorId()"));
        assertTrue(source.contains("ArmorEnergyService.receiveExternalEnergy"));
        assertTrue(source.contains("IRadiationManager.INSTANCE"));
        assertTrue(source.contains("RadiationManager.BASELINE"));
        assertTrue(source.contains("RadiationManager.MIN_MAGNITUDE"));
        assertTrue(source.contains("RadiationManager.RadiationScale.getScaledDoseSeverity"));
    }

    @Test
    void doseIsRecomputedFromTheRemainingBodyBurden() {
        double baseline = 1e-7;
        double dose = baseline + 6;
        for (int left = 60; left > 0; left--) {
            if (left == 30) dose = baseline + 1.5;
            double next = MekanismProtectionRules.remainingDose(dose, baseline, left);
            assertEquals(left > 30 ? 0.1 : 0.05, dose - next, 1e-12);
            dose = next;
        }
        assertEquals(baseline, dose);
        assertEquals(baseline, MekanismProtectionRules.remainingDose(Math.nextUp(baseline), baseline, 60));
    }

    @Test
    void radiationRegenerationUsesBoundedOneSecondCadence() {
        assertFalse(MekanismProtectionRules.shouldRegenerate(19L, 1.0D, 0.001D, 10.0F, 20.0F));
        assertFalse(MekanismProtectionRules.shouldRegenerate(20L, 0.0001D, 0.001D, 10.0F, 20.0F));
        assertFalse(MekanismProtectionRules.shouldRegenerate(20L, 1.0D, 0.001D, 20.0F, 20.0F));
        assertTrue(MekanismProtectionRules.shouldRegenerate(20L, 1.0D, 0.001D, 10.0F, 20.0F));
        assertEquals(2.0F, MekanismProtectionRules.radiationHealing(0.0D));
        assertEquals(6.0F, MekanismProtectionRules.radiationHealing(0.5D));
        assertEquals(10.0F, MekanismProtectionRules.radiationHealing(1.0D));
    }

    @Test
    void radiationAdvancementRequiresHealthToActuallyIncrease() throws Exception {
        String integration = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/integration/mekanism/MekanismArmorIntegration.java"));
        String advancement = Files.readString(Path.of(
                "src/main/resources/data/ae2lt/advancements/main/radiation_assimilation.json"));

        assertTrue(integration.contains("float healthBefore = player.getHealth()"));
        assertTrue(integration.contains("player.getHealth() > healthBefore && player instanceof ServerPlayer serverPlayer"));
        assertTrue(integration.contains("CelestweaveAdvancementService.awardRadiationAssimilation(serverPlayer)"));
        assertTrue(advancement.contains("\"trigger\": \"minecraft:impossible\""));
        assertTrue(advancement.contains("\"frame\": \"challenge\""));
        assertTrue(advancement.contains("\"hidden\": true"));
        assertTrue(advancement.contains("\"radiation_healing\""));
        assertTrue(advancement.contains("\"type\": \"forge:mod_loaded\""));
    }

    @Test
    void laserConversionUsesActualAbsorbedJoulesAndConfiguredRatio() {
        assertEquals(0L, MekanismProtectionRules.recoveredEnergy(400, 0));
        assertEquals(133L, MekanismProtectionRules.recoveredEnergy(405, 33));
        assertEquals(Long.MAX_VALUE, MekanismProtectionRules.recoveredEnergy(Long.MAX_VALUE, 100));
        assertEquals(1_000L, MekanismProtectionRules.absorbedJoules(1_000L, 1.0D));
        assertEquals(250L, MekanismProtectionRules.absorbedJoules(1_000L, 0.25D));
        assertEquals(400L, MekanismProtectionRules.joulesToForgeEnergy(1_000L, 2.5D));
        assertEquals(0L, MekanismProtectionRules.joulesToForgeEnergy(1_000L, 0.0D));
    }

    @Test
    void laserMixinRemainsGatedByMekanismMixinPlugin() throws Exception {
        String config = Files.readString(Path.of("src/main/resources/ae2lt.mekanism.mixins.json"));
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/mekanism/TileEntityBasicLaserMixin.java"));

        assertTrue(config.contains("\"required\": false"));
        assertTrue(config.contains("\"plugin\": \"com.moakiee.ae2lt.mixin.mekanism.MekanismMixinPlugin\""));
        assertTrue(config.contains("\"TileEntityBasicLaserMixin\""));
        assertTrue(source.contains("FloatingLong;timesEqual"));
        assertTrue(source.contains("MekanismArmorIntegration.absorbLaserEnergy"));
    }
}
