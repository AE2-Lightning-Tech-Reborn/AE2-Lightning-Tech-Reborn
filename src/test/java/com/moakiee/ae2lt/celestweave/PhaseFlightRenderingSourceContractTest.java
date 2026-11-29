package com.moakiee.ae2lt.celestweave;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class PhaseFlightRenderingSourceContractTest {
    @Test
    void phaseFlightOnlyOverridesTheRendererSpectatorArgument() throws Exception {
        String mixin = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/mixin/client/CameraPhaseFlightMixin.java"));
        String mixinConfig = Files.readString(Path.of("src/main/resources/ae2lt.mixins.json"));

        assertTrue(mixinConfig.contains("client.CameraPhaseFlightMixin"));
        assertTrue(mixin.contains("@ModifyExpressionValue("));
        assertTrue(mixin.contains("method = \"extractRenderState\""));
        assertTrue(mixin.contains("LocalPlayer;isSpectator()Z"));
        assertTrue(mixin.contains("@Mixin(Camera.class)"));
        assertTrue(mixin.contains("spectator || PhaseFlightMovementGuard.isPhaseFlightActive"));
        assertFalse(mixin.contains("player.isSpectator()"));
        assertFalse(mixin.contains("GameType.SPECTATOR"));
    }
}
