package com.moakiee.ae2lt.client.railgun;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;

final class RailgunBeamRenderClientTest {

    @Test
    void localBeamUpdateUsesServerTrace() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunBeamRenderClient.java"));

        assertTrue(source.contains("prev.from = p.from();"));
        assertTrue(source.contains("prev.to = p.to();"));
        assertTrue(source.contains("prev.ehv = p.ehv();"));
        assertTrue(source.contains("new BeamState(p.shooterId(), p.from(), p.to(), p.ehv(), tick)"));
        assertFalse(source.contains("do NOT touch from/to"));
    }

    @Test
    void localBeamRefreshDoesNotPerformClientEntityLock() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunBeamRenderClient.java"));
        String refreshLocalBeam = source.substring(source.indexOf("private static void refreshLocalBeam"));

        assertFalse(
                refreshLocalBeam.contains("ProjectileUtil.getEntityHitResult"),
                "Local beam rendering must not visually lock onto a client-only entity hit.");
        assertFalse(
                refreshLocalBeam.contains("lockedTargetPoint"),
                "Local beam endpoint must come from the server trace, not client-only entity locking.");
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
    void allBeamLayersEndpointAndCrackleKeepTheServerPalette() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/client/railgun/RailgunBeamRenderClient.java"));

        assertTrue(source.contains("addBeam(bb, matrix, g.origin, g.endpoint, camPos, pulse, smoothTime, s.ehv)"));
        assertTrue(source.contains("addEndpointGlow(bb, matrix, g.endpoint, camPos, pulse, smoothTime, s.ehv)"));
        assertTrue(source.contains("outerR = ehv ? 1.00F : 0.14F, outerG = ehv ? 0.18F : 0.56F, outerB = ehv ? 0.56F : 1.00F"));
        assertTrue(source.contains("midR   = ehv ? 1.00F : 0.44F, midG   = ehv ? 0.48F : 0.88F, midB   = ehv ? 0.78F : 1.00F"));
        assertTrue(source.contains("coreR  = ehv ? 1.00F : 0.94F, coreG  = ehv ? 0.90F : 0.99F, coreB  = ehv ? 0.96F : 1.00F"));
        assertTrue(source.contains("outerR = ehv ? 1.00F : 0.24F, outerG = ehv ? 0.24F : 0.72F, outerB = ehv ? 0.62F : 1.00F"));
        assertTrue(source.contains("if (s.ehv)"));
        assertTrue(source.contains("RailgunArcRenderer.spawnImpactSpark(fromArc, toArc, lifetime)"));
        assertTrue(source.contains("RailgunArcRenderer.spawnBeamSpark(fromArc, toArc, lifetime)"));
        assertFalse(source.contains("RailgunSettings"));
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
