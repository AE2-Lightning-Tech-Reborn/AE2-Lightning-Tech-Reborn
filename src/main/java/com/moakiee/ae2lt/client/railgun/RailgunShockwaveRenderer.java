package com.moakiee.ae2lt.client.railgun;

import java.util.ArrayList;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import com.moakiee.ae2lt.AE2LightningTech;

/**
 * Client-side volumetric impact shockwave renderer:
 * <ul>
 *   <li>Occlusion-aware dual-layer ground shockwave (incandescent leading edge + plasma wake).</li>
 *   <li>3D expanding plasma energy dome (hemisphere shell) with bright lower skirt.</li>
 *   <li>Rising ionized electromagnetic pillar at the epicenter on high-tier shots.</li>
 *   <li>Fast-decaying 3D volumetric flash starburst at impact.</li>
 * </ul>
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunShockwaveRenderer {

    private static final int RING_SEGMENTS = 64;
    private static final int DOME_LON = 24;
    private static final int DOME_LAT = 8;
    private static final int PILLAR_SIDES = 10;
    private static final int OCCLUSION_REFRESH_TICKS = 1;
    private static final float SHOCKWAVE_RADIUS_JITTER = 0.095F;

    /** A single live shockwave + volumetric dome + epicenter flash burst. */
    public static final class Burst {
        final Vec3 center;
        final float maxRadius;
        final double totalLifetime;
        double spawnTime;
        final int tier;
        final boolean isMax;
        final boolean withDomeAndPillar;
        final float r, g, b;
        final boolean[] occludedSegments = new boolean[RING_SEGMENTS];
        long lastOcclusionTick = Long.MIN_VALUE;

        Burst(Vec3 center, float maxRadius, double lifetime, double spawnTime,
              int tier, boolean isMax, boolean withDomeAndPillar,
              float r, float g, float b) {
            this.center = center;
            this.maxRadius = maxRadius;
            this.totalLifetime = lifetime;
            this.spawnTime = spawnTime;
            this.tier = tier;
            this.isMax = isMax;
            this.withDomeAndPillar = withDomeAndPillar;
            this.r = r;
            this.g = g;
            this.b = b;
        }
    }

    private static final java.util.List<Burst> ACTIVE = new ArrayList<>();

    private RailgunShockwaveRenderer() {}

    /** Spawn a ground shockwave ring (secondary / legacy overload). */
    public static void spawn(Vec3 center, float maxRadius, int lifetime) {
        spawnInternal(center, maxRadius, lifetime, 1, false, false);
    }

    /** Spawn a full volumetric impact burst (ground wave + 3D plasma dome + pillar + starburst). */
    public static void spawn(Vec3 center, float maxRadius, int lifetime, int tier, boolean isMax) {
        spawnInternal(center, maxRadius, lifetime, Math.max(1, tier), isMax, true);
    }

    private static void spawnInternal(Vec3 center, float maxRadius, int lifetime,
                                      int tier, boolean isMax, boolean withDomeAndPillar) {
        if (!RailgunArcRenderer.isFinite(center)
                || !Float.isFinite(maxRadius) || maxRadius <= 0.0F
                || lifetime <= 0) {
            return;
        }
        float r = 1.00F;
        float g = isMax ? 0.34F : 0.42F;
        float b = isMax ? 0.68F : 0.78F;
        ACTIVE.add(new Burst(center, maxRadius, lifetime, currentSmoothTime(),
                tier, isMax, withDomeAndPillar, r, g, b));
    }

    public static void clear() {
        ACTIVE.clear();
    }

    private static double currentSmoothTime() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0.0D;
        return mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    private record Frame(java.util.List<Burst> bursts, double time) {}
    private static final ContextKey<Frame> RENDER_BURSTS = new ContextKey<>(
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "railgun_shockwaves"));

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        long gameTick = event.getLevel().getGameTime();
        double now = gameTick + event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        ACTIVE.removeIf(burst -> {
            if (now < burst.spawnTime) burst.spawnTime = now;
            return now - burst.spawnTime >= burst.totalLifetime;
        });
        if (ACTIVE.isEmpty()) return;
        var bursts = new ArrayList<Burst>(ACTIVE.size());
        for (Burst burst : ACTIVE) {
            float t = (float) Math.clamp((now - burst.spawnTime) / burst.totalLifetime, 0.0D, 1.0D);
            float easeOut = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
            float radius = burst.maxRadius * easeOut;
            float ringWidth = burst.maxRadius * 0.22F * (1.0F - t * 0.45F);
            if (gameTick - burst.lastOcclusionTick >= OCCLUSION_REFRESH_TICKS) {
                refreshOcclusion(event.getLevel(), burst, radius, ringWidth, t, gameTick);
            }
            var copy = new Burst(burst.center, burst.maxRadius, burst.totalLifetime, burst.spawnTime,
                    burst.tier, burst.isMax, burst.withDomeAndPillar, burst.r, burst.g, burst.b);
            System.arraycopy(burst.occludedSegments, 0, copy.occludedSegments, 0, RING_SEGMENTS);
            bursts.add(copy);
        }
        event.getRenderState().setRenderData(RENDER_BURSTS, new Frame(java.util.List.copyOf(bursts), now));
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        Frame frame = event.getLevelRenderState().getRenderData(RENDER_BURSTS);
        if (frame == null) return;
        Vec3 camPos = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        stack.translate(-camPos.x, -camPos.y, -camPos.z);
        event.getSubmitNodeCollector().submitCustomGeometry(stack, RenderTypes.lightning(),
                (pose, consumer) -> {
                    double now = frame.time();
                    for (Burst burst : frame.bursts()) {
                        float t = (float) Math.max(0.0D, Math.min(1.0D, (now - burst.spawnTime) / burst.totalLifetime));
                        float easeOut = 1.0F - (1.0F - t) * (1.0F - t) * (1.0F - t);
                        float radius = burst.maxRadius * easeOut;
                        float ringFade = (float) Math.pow(1.0F - t, 0.85D);
                        float ringWidth = burst.maxRadius * 0.22F * (1.0F - t * 0.45F);

                        // Dual-layer ground shockwave: wide plasma wake + razor white-hot leading edge
                        addRing(consumer, pose.pose(), burst, radius, ringWidth, t,
                                burst.r, burst.g, burst.b, 0.72F * ringFade, false);
                        addRing(consumer, pose.pose(), burst, radius + ringWidth * 0.32F, ringWidth * 0.24F, t,
                                1.00F, 0.92F, 0.98F, 0.90F * ringFade * ringFade, true);

                        if (burst.withDomeAndPillar) {
                            // 3D expanding translucent plasma dome
                            float domeRadius = burst.maxRadius * 0.78F * easeOut;
                            float domeFade = (float) Math.pow(1.0F - t, 1.35D);
                            if (domeFade > 0.015F && domeRadius > 0.1F) {
                                addPlasmaDome(consumer, pose.pose(), burst.center, domeRadius,
                                        burst.r, burst.g, burst.b, domeFade * (burst.isMax ? 0.34F : 0.24F));
                            }

                            // Epicenter ionized discharge pillar (dramatic on T2/T3)
                            if (t < 0.75F && (burst.tier >= 2 || burst.isMax)) {
                                float pT = t / 0.75F;
                                float pFade = (1.0F - pT) * (1.0F - pT);
                                float pillarHeight = burst.maxRadius * (burst.isMax ? 1.85F : 1.15F) * (0.45F + 0.55F * easeOut);
                                float pillarR = (burst.isMax ? 0.58F : 0.34F) * (1.0F - 0.55F * pT);
                                addEnergyPillar(consumer, pose.pose(), burst.center, pillarHeight, pillarR,
                                        burst.r, burst.g, burst.b, pFade);
                            }

                            // Intense initial 3D flash starburst
                            if (t < 0.42F) {
                                float fT = t / 0.42F;
                                float fFade = (1.0F - fT) * (1.0F - fT);
                                float flashR = burst.maxRadius * (0.48F + 0.32F * fT);
                                addImpactFlash(consumer, pose.pose(), burst.center, camPos, flashR,
                                        burst.r, burst.g, burst.b, fFade, now);
                            }
                        }
                    }
                });
        stack.popPose();
    }


    private static void addPlasmaDome(VertexConsumer bb, org.joml.Matrix4f matrix,
                                      Vec3 center, float radius,
                                      float r, float g, float b, float baseAlpha) {
        double cx = center.x, cy = center.y + 0.04D, cz = center.z;
        for (int lat = 0; lat < DOME_LAT; lat++) {
            double p0 = (lat / (double) DOME_LAT) * (Math.PI * 0.5D);
            double p1 = ((lat + 1) / (double) DOME_LAT) * (Math.PI * 0.5D);
            float y0 = (float) (cy + Math.sin(p0) * radius);
            float y1 = (float) (cy + Math.sin(p1) * radius);
            float r0 = (float) (Math.cos(p0) * radius);
            float r1 = (float) (Math.cos(p1) * radius);

            // Brightest near the ground shock rim, dissolving gently toward the zenith
            float a0 = baseAlpha * (float) Math.pow(Math.cos(p0), 1.4D);
            float a1 = baseAlpha * (float) Math.pow(Math.cos(p1), 1.4D);
            float mix0 = (float) (1.0D - Math.sin(p0)) * 0.45F;
            float mix1 = (float) (1.0D - Math.sin(p1)) * 0.45F;
            float cr0 = r + (1.0F - r) * mix0, cg0 = g + (1.0F - g) * mix0, cb0 = b + (1.0F - b) * mix0;
            float cr1 = r + (1.0F - r) * mix1, cg1 = g + (1.0F - g) * mix1, cb1 = b + (1.0F - b) * mix1;

            for (int lon = 0; lon < DOME_LON; lon++) {
                double t0 = (lon / (double) DOME_LON) * Math.PI * 2.0D;
                double t1 = ((lon + 1) / (double) DOME_LON) * Math.PI * 2.0D;
                float c0 = (float) Math.cos(t0), s0 = (float) Math.sin(t0);
                float c1 = (float) Math.cos(t1), s1 = (float) Math.sin(t1);

                bb.addVertex(matrix, (float) cx + c0 * r0, y0, (float) cz + s0 * r0).setColor(cr0, cg0, cb0, a0);
                bb.addVertex(matrix, (float) cx + c1 * r0, y0, (float) cz + s1 * r0).setColor(cr0, cg0, cb0, a0);
                bb.addVertex(matrix, (float) cx + c1 * r1, y1, (float) cz + s1 * r1).setColor(cr1, cg1, cb1, a1);
                bb.addVertex(matrix, (float) cx + c0 * r1, y1, (float) cz + s0 * r1).setColor(cr1, cg1, cb1, a1);
            }
        }
    }

    private static void addEnergyPillar(VertexConsumer bb, org.joml.Matrix4f matrix,
                                        Vec3 center, float height, float baseRadius,
                                        float r, float g, float b, float fade) {
        double cx = center.x, cy = center.y, cz = center.z;
        float topY = (float) (cy + height);
        float botY = (float) cy;
        // Outer plasma sheath
        addPillarTube(bb, matrix, cx, cz, botY, topY, baseRadius * 1.85F, baseRadius * 0.45F,
                r, g, b, 0.34F * fade, 0.0F);
        // Inner incandescent core column
        addPillarTube(bb, matrix, cx, cz, botY, topY * 0.85F + botY * 0.15F, baseRadius * 0.65F, baseRadius * 0.14F,
                1.00F, 0.94F, 0.98F, 0.78F * fade, 0.0F);
    }

    private static void addPillarTube(VertexConsumer bb, org.joml.Matrix4f matrix,
                                      double cx, double cz, float y0, float y1,
                                      float r0, float r1,
                                      float red, float green, float blue,
                                      float a0, float a1) {
        for (int i = 0; i < PILLAR_SIDES; i++) {
            double ang0 = (i / (double) PILLAR_SIDES) * Math.PI * 2.0D;
            double ang1 = ((i + 1) / (double) PILLAR_SIDES) * Math.PI * 2.0D;
            float c0 = (float) Math.cos(ang0), s0 = (float) Math.sin(ang0);
            float c1 = (float) Math.cos(ang1), s1 = (float) Math.sin(ang1);

            bb.addVertex(matrix, (float) cx + c0 * r0, y0, (float) cz + s0 * r0).setColor(red, green, blue, a0);
            bb.addVertex(matrix, (float) cx + c1 * r0, y0, (float) cz + s1 * r0).setColor(red, green, blue, a0);
            bb.addVertex(matrix, (float) cx + c1 * r1, y1, (float) cz + s1 * r1).setColor(red, green, blue, a1);
            bb.addVertex(matrix, (float) cx + c0 * r1, y1, (float) cz + s0 * r1).setColor(red, green, blue, a1);
        }
    }

    private static void addImpactFlash(VertexConsumer bb, org.joml.Matrix4f matrix,
                                       Vec3 center, Vec3 camPos, float radius,
                                       float r, float g, float b, float fade, double now) {
        double cx = center.x, cy = center.y + 0.15D, cz = center.z;
        double tcx = camPos.x - cx, tcy = camPos.y - cy, tcz = camPos.z - cz;
        double tcLenSqr = tcx * tcx + tcy * tcy + tcz * tcz;
        if (tcLenSqr < 1.0E-6D) return;
        double tcInv = 1.0D / Math.sqrt(tcLenSqr);
        double fx = tcx * tcInv, fy = tcy * tcInv, fz = tcz * tcInv;

        double rx = -fz, ry = 0.0D, rz = fx;
        double rLenSqr = rx * rx + rz * rz;
        if (rLenSqr < 1.0E-9D) {
            rx = 0.0D; ry = fz; rz = -fy;
            rLenSqr = ry * ry + rz * rz;
        }
        double rInv = 1.0D / Math.sqrt(rLenSqr);
        rx *= rInv; ry *= rInv; rz *= rInv;
        double ux = ry * fz - rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy - ry * fx;
        double uInv = 1.0D / Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux *= uInv; uy *= uInv; uz *= uInv;

        // Soft feathered radial flash bloom + blinding white core
        emitFlashDisc(bb, matrix, cx, cy, cz, rx, ry, rz, ux, uy, uz,
                radius, r, g, b, 0.52F * fade);
        emitFlashDisc(bb, matrix, cx, cy, cz, rx, ry, rz, ux, uy, uz,
                radius * 0.42F, 1.00F, 0.96F, 1.00F, 0.95F * fade);

        // Anisotropic horizontal + vertical glare blades
        double spin = now * 0.12D;
        double c = Math.cos(spin), s = Math.sin(spin);
        double b1x = rx * c + ux * s, b1y = ry * c + uy * s, b1z = rz * c + uz * s;
        double b2x = -rx * s + ux * c, b2y = -ry * s + uy * c, b2z = -rz * s + uz * c;
        emitBlade(bb, matrix, cx, cy, cz, b1x, b1y, b1z, b2x, b2y, b2z,
                radius * 1.45F, radius * 0.10F, 1.00F, 0.92F, 0.98F, 0.80F * fade);
        emitBlade(bb, matrix, cx, cy, cz, b2x, b2y, b2z, b1x, b1y, b1z,
                radius * 1.10F, radius * 0.08F, r, g, b, 0.65F * fade);
    }

    private static void emitFlashDisc(VertexConsumer bb, org.joml.Matrix4f matrix,
                                      double cx, double cy, double cz,
                                      double rx, double ry, double rz,
                                      double ux, double uy, double uz,
                                      float radius, float r, float g, float b, float alpha) {
        int segs = 12;
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2.0D;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0D;
            double c0 = Math.cos(a0) * radius, s0 = Math.sin(a0) * radius;
            double c1 = Math.cos(a1) * radius, s1 = Math.sin(a1) * radius;
            bb.addVertex(matrix, (float) cx, (float) cy, (float) cz).setColor(r, g, b, alpha);
            bb.addVertex(matrix, (float) cx, (float) cy, (float) cz).setColor(r, g, b, alpha);
            bb.addVertex(matrix, (float) (cx + rx * c1 + ux * s1), (float) (cy + ry * c1 + uy * s1), (float) (cz + rz * c1 + uz * s1))
                    .setColor(r, g, b, 0.0F);
            bb.addVertex(matrix, (float) (cx + rx * c0 + ux * s0), (float) (cy + ry * c0 + uy * s0), (float) (cz + rz * c0 + uz * s0))
                    .setColor(r, g, b, 0.0F);
        }
    }

    private static void emitBlade(VertexConsumer bb, org.joml.Matrix4f matrix,
                                  double cx, double cy, double cz,
                                  double lx, double ly, double lz,
                                  double wx, double wy, double wz,
                                  float halfLen, float halfWidth,
                                  float r, float g, float b, float alpha) {
        double pPx = cx + lx * halfLen, pPy = cy + ly * halfLen, pPz = cz + lz * halfLen;
        double pNx = cx - lx * halfLen, pNy = cy - ly * halfLen, pNz = cz - lz * halfLen;
        double wPx = cx + wx * halfWidth, wPy = cy + wy * halfWidth, wPz = cz + wz * halfWidth;
        double wNx = cx - wx * halfWidth, wNy = cy - wy * halfWidth, wNz = cz - wz * halfWidth;

        bb.addVertex(matrix, (float) wPx, (float) wPy, (float) wPz).setColor(r, g, b, alpha);
        bb.addVertex(matrix, (float) wNx, (float) wNy, (float) wNz).setColor(r, g, b, alpha);
        bb.addVertex(matrix, (float) pPx, (float) pPy, (float) pPz).setColor(r, g, b, 0.0F);
        bb.addVertex(matrix, (float) pPx, (float) pPy, (float) pPz).setColor(r, g, b, 0.0F);

        bb.addVertex(matrix, (float) wNx, (float) wNy, (float) wNz).setColor(r, g, b, alpha);
        bb.addVertex(matrix, (float) wPx, (float) wPy, (float) wPz).setColor(r, g, b, alpha);
        bb.addVertex(matrix, (float) pNx, (float) pNy, (float) pNz).setColor(r, g, b, 0.0F);
        bb.addVertex(matrix, (float) pNx, (float) pNy, (float) pNz).setColor(r, g, b, 0.0F);
    }

    private static void refreshOcclusion(Level level, Burst burst, float radius, float thickness,
                                         float progress, long gameTick) {
        burst.lastOcclusionTick = gameTick;
        if (level == null || radius <= 0.0F || thickness <= 0.0F) {
            java.util.Arrays.fill(burst.occludedSegments, false);
            return;
        }
        Vec3 center = burst.center;
        double cy = center.y + 0.05D;
        Vec3 castFrom = new Vec3(center.x, cy, center.z);
        for (int i = 0; i < RING_SEGMENTS; i++) {
            double a0 = (i / (double) RING_SEGMENTS) * Math.PI * 2.0D;
            double a1 = ((i + 1) / (double) RING_SEGMENTS) * Math.PI * 2.0D;
            float radius0 = irregularRadius(center, radius, i, progress);
            float radius1 = irregularRadius(center, radius, i + 1, progress);
            float outer0 = radius0 + thickness * 0.5F;
            float outer1 = radius1 + thickness * 0.5F;
            double midA = (a0 + a1) * 0.5D;
            double testR = Math.max(outer0, outer1) + 0.05D;
            double mx = center.x + Math.cos(midA) * testR;
            double mz = center.z + Math.sin(midA) * testR;
            HitResult hr = level.clip(new ClipContext(castFrom,
                    new Vec3(mx, cy, mz),
                    ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE,
                    CollisionContext.empty()));
            burst.occludedSegments[i] = hr.getType() != HitResult.Type.MISS;
        }
    }

    private static void addRing(VertexConsumer bb, org.joml.Matrix4f matrix, Burst burst,
                                float radius, float thickness, float progress,
                                float r, float g, float b, float alpha, boolean sharpRim) {
        if (radius <= 0.0F || thickness <= 0.0F || alpha <= 0.005F) return;
        Vec3 center = burst.center;
        float y = (float) (center.y + (sharpRim ? 0.075D : 0.05D));
        float innerAlpha = sharpRim ? alpha : alpha * 0.08F;
        float outerAlpha = sharpRim ? alpha * 0.15F : alpha * 0.85F;
        for (int i = 0; i < RING_SEGMENTS; i++) {
            if (burst.occludedSegments[i]) continue;
            double a0 = (i / (double) RING_SEGMENTS) * Math.PI * 2.0D;
            double a1 = ((i + 1) / (double) RING_SEGMENTS) * Math.PI * 2.0D;
            float radius0 = irregularRadius(center, radius, i, progress);
            float radius1 = irregularRadius(center, radius, i + 1, progress);
            float inner0 = Math.max(0.0F, radius0 - thickness * 0.5F);
            float inner1 = Math.max(0.0F, radius1 - thickness * 0.5F);
            float outer0 = radius0 + thickness * 0.5F;
            float outer1 = radius1 + thickness * 0.5F;
            double cos0 = Math.cos(a0), sin0 = Math.sin(a0);
            double cos1 = Math.cos(a1), sin1 = Math.sin(a1);
            float ix0 = (float) (center.x + cos0 * inner0);
            float iz0 = (float) (center.z + sin0 * inner0);
            float ix1 = (float) (center.x + cos1 * inner1);
            float iz1 = (float) (center.z + sin1 * inner1);
            float ox0 = (float) (center.x + cos0 * outer0);
            float oz0 = (float) (center.z + sin0 * outer0);
            float ox1 = (float) (center.x + cos1 * outer1);
            float oz1 = (float) (center.z + sin1 * outer1);
            bb.addVertex(matrix, ix0, y, iz0).setColor(r, g, b, innerAlpha);
            bb.addVertex(matrix, ix1, y, iz1).setColor(r, g, b, innerAlpha);
            bb.addVertex(matrix, ox1, y, oz1).setColor(r, g, b, outerAlpha);
            bb.addVertex(matrix, ox0, y, oz0).setColor(r, g, b, outerAlpha);
        }
    }

    private static float irregularRadius(Vec3 center, float radius, int segment, float progress) {
        if (radius <= 0.0F) return radius;
        double phase = center.x * 0.17D + center.y * 0.11D + center.z * 0.13D;
        double slow = Math.sin(segment * 0.59D + phase + progress * 2.4D);
        double fast = Math.sin(segment * 1.37D + phase * 0.43D - progress * 3.1D);
        float offset = (float) (slow * 0.68D + fast * 0.32D);
        return radius * (1.0F + offset * SHOCKWAVE_RADIUS_JITTER);
    }
}
