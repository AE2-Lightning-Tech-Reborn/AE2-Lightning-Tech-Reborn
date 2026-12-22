package com.moakiee.ae2lt.client.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

import net.minecraft.world.phys.Vec3;

final class RailgunBeamRenderClientTest {

    @Test
    void turningAwayFromAnOldHitImmediatelyFollowsTheNewSightLine() {
        Vec3 eye = new Vec3(2, 65, -4);
        Vec3 oldHit = eye.add(0, 0, 4);
        assertEquals(eye.add(128, 0, 0),
                RailgunBeamRenderClient.aimPoint(eye, new Vec3(1, 0, 0), oldHit, 128));
        assertEquals(eye.add(0, 0, -64),
                RailgunBeamRenderClient.aimPoint(eye, new Vec3(0, 0, -1), oldHit, 64));
    }

    @Test
    void confirmedDepthDoesNotPullTheBeamAwayFromTheCrosshair() {
        Vec3 eye = new Vec3(23, 65, 20);
        Vec3 look = new Vec3(0, 0, 1);
        assertEquals(eye.add(0, 0, 12),
                RailgunBeamRenderClient.aimPoint(eye, look, eye.add(0.4, -0.6, 12), 64));
        assertEquals(eye.add(0, 0, 64),
                RailgunBeamRenderClient.aimPoint(eye, look, eye.add(0, 0, 180), 64));
    }

    @Test
    void localBeamUpdateUsesServerTrace() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunBeamRenderClient.java"));

        assertTrue(source.contains("prev.from = p.from();"));
        assertTrue(source.contains("prev.to = p.to();"));
        assertFalse(source.contains("do NOT touch from/to"));
    }

    @Test
    void localBeamRefreshDoesNotPerformClientEntityLock() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunBeamRenderClient.java"));
        assertFalse(
                source.contains("ProjectileUtil.getEntityHitResult"),
                "Local beam rendering must not visually lock onto a client-only entity hit.");
        assertFalse(
                source.contains("lockedTargetPoint"),
                "Only the server may lock the beam onto an entity.");
    }

    @Test
    void beamChainsKeepSeparateHighAndExtremeVoltagePalettes() throws Exception {
        String beamChain = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunBeamChainFx.java"));
        String charged = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunClientFx.java"));
        String renderer = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunArcRenderer.java"));

        assertTrue(beamChain.contains("spawnHighVoltageChain(a, b, 14)"));
        assertTrue(beamChain.contains("if (p.ehv())"));
        assertTrue(beamChain.contains("RailgunArcRenderer.spawnChain(a, b, 14)"));
        assertTrue(charged.contains("RailgunArcRenderer.spawnChain(a, b, chainLife)"));
        assertTrue(renderer.contains("public static void spawnHighVoltageChain("));
        assertTrue(renderer.contains("blue-cyan HV glow"));
    }

    @Test
    void arcRendererBoundsUntrustedGeometryWithoutReducingSupportedRangeDetail() throws Exception {
        String renderer = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunArcRenderer.java"));

        assertTrue(renderer.contains("private static final double MAX_ARC_SPAN = 512.0D;"));
        assertTrue(renderer.contains("private static final int MAX_SEGMENTS = 384;"));
        assertTrue(renderer.contains("segments = Math.max(2, Math.min(MAX_SEGMENTS, segments));"));
        assertTrue(renderer.contains("Double.isFinite(value.x)"));
        assertTrue(renderer.contains("Float.isFinite(width)"));
    }
}
