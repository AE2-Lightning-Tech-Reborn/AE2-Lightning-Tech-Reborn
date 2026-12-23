package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

class MeleeSettingsTest {
    @Test
    void oldProfilesUseInstalledCapsAndNeverOverwriteHigherTargets() {
        var json = ToolSettings.CODEC.encodeStart(JsonOps.INSTANCE, ToolSettings.DEFAULT).result().orElseThrow();
        assertFalse(json.getAsJsonObject().has("melee"));
        var melee = ToolSettings.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow().melee();
        for (int count : new int[] {2, 1, 0, 2}) {
            assertEquals(16 * count, melee.damageBonus(count));
            assertEquals(5.0 * count, melee.speedBonus(count));
        }
    }

    @Test
    void numericInputAndArrowsRespectPrecisionAndModuleLimits() {
        var melee = MeleeSettings.DEFAULT;
        assertNull(melee.adjust(true, 50, "5.1", 0));
        assertNull(melee.adjust(true, 100, "0.01", 0));
        assertNull(melee.adjust(false, 16, "17", 0));
        assertNull(melee.adjust(false, 32, "1.5", 0));
        assertNull(melee.adjust(true, 100, "NaN", 0));
        assertEquals(4.9, melee.adjust(true, 50, "", -1).speedBonus(1));
        assertEquals(0, melee.adjust(false, 32, "0", 0).adjust(false, 32, "", -1).damageBonus(2));
    }

    @Test
    void pausedBonusSurvivesPresetsEnchantmentAndFormChanges() {
        var melee = MeleeSettings.DEFAULT.adjust(true, 100, "7.3", 0).adjust(false, 32, "24", 0);
        var tool = ToolSettings.DEFAULT.withMelee(melee).withForm(Form.RAILGUN).withTime(0.2, 3).withEffects(java.util.List.of());
        var paused = HandheldModules.toggle(Setup.DEFAULT.tool(tool), HandheldModules.ACCELERATION, false);
        var saved = Setup.CODEC.encodeStart(JsonOps.INSTANCE, paused).result().orElseThrow();
        var restored = Setup.CODEC.parse(JsonOps.INSTANCE, saved).result().orElseThrow();
        assertEquals(0, restored.tool().melee().speedBonus(2));
        assertEquals(24, restored.tool().melee().damageBonus(2));
        var resumed = HandheldModules.toggle(restored, HandheldModules.ACCELERATION, true);
        assertEquals(melee, resumed.tool().withForm(Form.SWORD).melee());
    }
}
