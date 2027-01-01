package com.moakiee.ae2lt.celestweave;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

final class ArmorMitigationRulesTest {

    @Test
    void everyProtectionTierExtinguishesFireAndCancelsEnvironmentalDamage() {
        for (var stage : java.util.List.of("matrix_shield", "phase_shield", "overload_protection", "multidimensional_protection")) {
            assertTrue(ArmorMitigationRules.extinguishesFire(stage));
            assertEquals(0F, ArmorMitigationRules.apply(stage, ArmorMitigationRules.DamageClass.ENVIRONMENT, 2048F));
        }
    }

    @Test
    void environmentalDamageWinsWhenDamageAlsoBypassesArmor() {
        assertEquals(
                ArmorMitigationRules.DamageClass.ENVIRONMENT,
                ArmorMitigationRules.classify(true, true));
    }

    @Test
    void matrixShieldCancelsEnvironmentalDamage() {
        assertEquals(
                0.0F,
                ArmorMitigationRules.apply(
                        "matrix_shield",
                        ArmorMitigationRules.DamageClass.ENVIRONMENT,
                        8.0F));
    }

    @Test
    void hardDamageRemainsHalfEffectiveAgainstMatrixShield() {
        assertEquals(
                4.0F,
                ArmorMitigationRules.apply(
                        "matrix_shield",
                        ArmorMitigationRules.DamageClass.HARD,
                        8.0F));
    }

    @Test
    void phaseShieldFullyAbsorbsAndBillsOnlyTheFirst1024OfEachHit() {
        for (var damageClass : ArmorMitigationRules.DamageClass.values()) {
            assertEquals(0.0F, ArmorMitigationRules.apply("phase_shield", damageClass, 512.0F));
            assertEquals(0.0F, ArmorMitigationRules.apply("phase_shield", damageClass, 1024.0F));
            assertEquals(512.0F, ArmorMitigationRules.preventedDamage("phase_shield", damageClass, 512.0F));
            assertEquals(1024.0F, ArmorMitigationRules.preventedDamage("phase_shield", damageClass, 2048.0F));
        }
    }

    @Test
    void phaseShieldAppliesMatrixReductionOnceToTheRemainder() {
        var ordinary = ArmorMitigationRules.DamageClass.ORDINARY;
        var hard = ArmorMitigationRules.DamageClass.HARD;
        assertEquals(0.2F, ArmorMitigationRules.apply("phase_shield", ordinary, 1025.0F));
        assertEquals(0.5F, ArmorMitigationRules.apply("phase_shield", hard, 1025.0F));
        assertEquals(204.8F, ArmorMitigationRules.apply("phase_shield", ordinary, 2048.0F));
        assertEquals(512.0F, ArmorMitigationRules.apply("phase_shield", hard, 2048.0F));
    }

    @Test
    void phaseShieldCancelsEnvironmentalOverflowAndExtinguishesFire() {
        assertEquals(0.0F, ArmorMitigationRules.apply(
                "phase_shield", ArmorMitigationRules.DamageClass.ENVIRONMENT, Float.MAX_VALUE));
        assertTrue(ArmorMitigationRules.extinguishesFire("phase_shield"));
    }

    @Test
    void phaseStillBillsItsAbsorptionWhenAnExtremeFloatCannotRepresentTheSubtraction() {
        assertEquals(1024.0F, ArmorMitigationRules.preventedDamage(
                "phase_shield", ArmorMitigationRules.DamageClass.ORDINARY, Float.MAX_VALUE));
        assertEquals(Float.MAX_VALUE * 0.2F, ArmorMitigationRules.apply(
                "phase_shield", ArmorMitigationRules.DamageClass.ORDINARY, Float.MAX_VALUE));
    }

    @Test
    void overloadProtectionHasNoDamageLimit() {
        for (var damageClass : ArmorMitigationRules.DamageClass.values()) {
            assertEquals(0.0F, ArmorMitigationRules.apply("overload_protection", damageClass, Float.MAX_VALUE));
        }
    }

    @Test
    void multidimensionalProtectionCancelsEveryDamageClass() {
        for (var damageClass : ArmorMitigationRules.DamageClass.values()) {
            assertEquals(0.0F, ArmorMitigationRules.apply(
                    "multidimensional_protection",
                    damageClass,
                    Float.MAX_VALUE));
        }
    }
}
