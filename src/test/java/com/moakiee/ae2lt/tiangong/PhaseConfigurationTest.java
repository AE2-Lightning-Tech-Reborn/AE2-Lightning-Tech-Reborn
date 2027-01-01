package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.celestweave.module.FlightSpeedOption;
import com.moakiee.ae2lt.celestweave.module.PhaseFlightMode;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

final class PhaseConfigurationTest {
    @Test
    void switchesForSharedModulesAreScopedToOnePiece() {
        var legs = new PhaseActions.Switch(Gear.LEGS, "@acceleration", null, true);
        var feet = new PhaseActions.Switch(Gear.FEET, "@acceleration", null, false);
        org.junit.jupiter.api.Assertions.assertNotEquals(legs.id(), feet.id());
    }

    @Test
    void firmamentGemsKeepAllEightPositionsInCustomAndSavedPhases() {
        var profile = new PhaseProfile();
        var gems = new java.util.LinkedHashMap<String, String>();
        for (int slot = 0; slot < 6; slot++) gems.put("gem/" + slot, "apotheosis:core/ballast@3");
        gems.put("gem/6", "apotheosis:the_end/endersurge@4");
        gems.put("gem/7", "apotheosis:the_end/endersurge@5");
        var setup = new Setup(ToolSettings.DEFAULT.withForm(Form.PICK), Map.of(), gems, Setup.DEFAULT.gun());
        var targets = Map.of(Gear.TOOL, setup);
        profile.edit(targets);
        assertTrue(PhaseRows.saveSnapshot(profile, "Firmament", Gear.TOOL, targets, true));
        var json = PhaseProfile.CODEC.encodeStart(JsonOps.INSTANCE, profile).result().orElseThrow();
        var loaded = PhaseProfile.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(gems, loaded.custom.get(Gear.TOOL).options());
        assertEquals(gems, loaded.presets.get(0).targets().get(Gear.TOOL).options());
    }

    @Test
    void onlySuccessfulSnapshotsContainingTheToolChangeTheFormPreference() {
        var profile = new PhaseProfile();
        assertTrue(profile.saveForm);
        var armor = Map.of(Gear.HEAD, Setup.DEFAULT);
        var pick = Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.PICK));
        var tool = Map.of(Gear.TOOL, pick);
        assertTrue(PhaseRows.saveSnapshot(profile, "Helmet", Gear.TOOL, armor, false));
        assertTrue(profile.saveForm);
        assertTrue(PhaseRows.saveSnapshot(profile, "Keep", Gear.HEAD, tool, false));
        assertFalse(profile.saveForm);
        assertTrue(PhaseRows.saveSnapshot(profile, "Night", Gear.TOOL, armor, true));
        assertFalse(PhaseRows.saveSnapshot(profile, "Keep", Gear.TOOL, tool, true));
        assertFalse(profile.saveForm);
        assertEquals(Form.SWORD, profile.presets.get(1).resolvedTargets(Form.SWORD).get(Gear.TOOL).tool().form());
        assertEquals(pick, profile.custom.get(Gear.TOOL));
        assertTrue(PhaseRows.saveSnapshot(profile, "Restore", Gear.HEAD, tool, true));
        assertTrue(profile.saveForm);
        assertEquals(pick, profile.presets.get(profile.presets.size() - 1).resolvedTargets(Form.SWORD).get(Gear.TOOL));
    }

    @Test
    void childEditsPreserveTheMasterOtherOptionsHigherTierTargetsAndBindings() {
        String one = FlightSpeedOption.ONE.toTag().toString();
        String two = FlightSpeedOption.TWO.toTag().toString();
        String mode = PhaseFlightMode.ALL.toTag().toString();
        var original = new Setup(ToolSettings.DEFAULT, Map.of(), Map.of("flight", "false",
                "phase_flight/speed_multiplier", one, "flight/flight_inertia", "1b", "flight/phase_mode", mode),
                Setup.DEFAULT.gun());
        var speed = PhaseRows.withOption(original, PhaseProjection.option("creative_flight/speed_multiplier"), two);
        assertEquals(Map.of("flight", "false", "flight/speed_multiplier", two, "flight/flight_inertia", "1b",
                "flight/phase_mode", mode), speed.options());
        var inertia = PhaseRows.withOption(speed, PhaseProjection.option("phase_flight/flight_inertia"), "0b");
        assertEquals("1b", speed.options().get("flight/flight_inertia"));
        assertEquals("0b", inertia.options().get("flight/flight_inertia"));
        assertEquals(two, inertia.options().get("flight/speed_multiplier"));
        assertEquals(PhaseProjection.option("matrix_shield/hit_feedback"), PhaseProjection.option("phase_shield/hit_feedback"));
        var profile = new PhaseProfile();
        profile.groups.put("Fly", List.of("LEGS:@flight"));
        assertTrue(profile.assignShortcut("s:LEGS:@flight", 0));
        assertTrue(PhaseRows.saveSnapshot(profile, "A", Gear.LEGS, Map.of(Gear.LEGS, speed), true));
        assertTrue(PhaseRows.saveSnapshot(profile, "B", Gear.LEGS, Map.of(Gear.LEGS, inertia), true));
        var json = PhaseProfile.CODEC.encodeStart(JsonOps.INSTANCE, profile).result().orElseThrow();
        var loaded = PhaseProfile.CODEC.parse(JsonOps.INSTANCE, json).result().orElseThrow();
        assertEquals(profile.groups, loaded.groups);
        assertEquals(profile.wheel, loaded.wheel);
        assertEquals(speed, loaded.presets.get(0).targets().get(Gear.LEGS));
        assertEquals(inertia, loaded.presets.get(loaded.presets.size() - 1).targets().get(Gear.LEGS));
    }
}
