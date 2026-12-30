package com.moakiee.ae2lt.logic.world;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

class FloatingMatterCaptureContractTest {

    @Test
    void captureUsesTheActuallyImpactedFrontFace() throws Exception {
        String capture = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/logic/world/FloatingMatterCapture.java"));
        String mixinConfig = Files.readString(Path.of("src/main/resources/ae2lt.mixins.json"));

        assertTrue(capture.contains("host.getPart(hit.getDirection())"));
        assertFalse(capture.contains("getDirection().getOpposite()"));
        assertTrue(capture.contains("ProjectileImpactEvent"));
        assertTrue(capture.contains("event.setCanceled(true)"));
        assertFalse(mixinConfig.contains("\"ShulkerBulletMixin\""));
        assertFalse(mixinConfig.contains("\"AnnihilationPlaneShulkerMixin\""));
    }
}
