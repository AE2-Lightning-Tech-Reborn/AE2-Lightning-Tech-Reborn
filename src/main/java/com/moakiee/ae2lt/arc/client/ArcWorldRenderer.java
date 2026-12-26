package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4fc;

import java.util.List;

/**
 * Zero-entity world-space renderer for:
 * 1. Live fired arc beams (thick bright-white-core surge pulse arcs vs slim steady arcs)
 * 2. Arc Analyzer holographic candidate paths, blocked red boxes, and bound discharger highlights
 * 3. Unified voxel-aligned Arc Formation Burst VFX (flash shell + dual expanding wireframe frames + surface arc crackle + starburst)
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class ArcWorldRenderer {

    private static final float FX_R = 0.22F;
    private static final float FX_G = 0.78F;
    private static final float FX_B = 1.00F;

    private record Frame(
            List<ArcVisualSyncPacket.ArcBeamData> beams,
            @Nullable ArcAnalyzerSnapshotPacket snapshot,
            List<ArcClientState.FormationBurst> formBursts,
            double smoothTime
    ) {
    }

    private static final ContextKey<Frame> RENDER_ARC_WORLD = new ContextKey<>(
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "arc_world_fx"));

    private ArcWorldRenderer() {
    }

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        long gameTime = mc.level.getGameTime();
        float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        double smoothTime = gameTime + partialTick;

        List<ArcVisualSyncPacket.ArcBeamData> beams = ArcClientState.getActiveBeams(gameTime);
        boolean holdingAnalyzer = ArcClientEvents.isHoldingAnalyzer(mc.player);
        ArcAnalyzerSnapshotPacket snapshot = holdingAnalyzer ? ArcClientState.getAnalyzerSnapshot(gameTime) : null;
        List<ArcClientState.FormationBurst> formBursts = ArcClientState.getActiveFormBursts(smoothTime);

        if (beams.isEmpty() && snapshot == null && formBursts.isEmpty()) {
            return;
        }
        event.getRenderState().setRenderData(RENDER_ARC_WORLD,
                new Frame(List.copyOf(beams), snapshot, List.copyOf(formBursts), smoothTime));
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        Frame frame = event.getLevelRenderState().getRenderData(RENDER_ARC_WORLD);
        if (frame == null) {
            return;
        }
        Vec3 cam = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        // 1. Line geometry: fired arc polylines, analyzer holograms, and surface crackle arcs
        event.getSubmitNodeCollector().submitCustomGeometry(pose, RenderTypes.lines(), (lastPose, lineConsumer) -> {
            float timePhase = (float) (frame.smoothTime() * 0.7D);
            for (ArcVisualSyncPacket.ArcBeamData beam : frame.beams()) {
                renderArcBeam(lastPose, lineConsumer, beam, timePhase);
            }
            ArcAnalyzerSnapshotPacket snapshot = frame.snapshot();
            if (snapshot != null) {
                var target = snapshot.targetHint();
                if (target != null && !target.challengeStatus().isEmpty() && !target.challengeStatus().equals("eligible")) {
                    drawBox(lastPose, lineConsumer, new AABB(target.challengePosition()).inflate(0.025),
                            1.0F, 0.2F, 0.2F, 0.9F);
                }
                for (ArcAnalyzerSnapshotPacket.CircuitSnapshot circuit : snapshot.circuits()) {
                    int argb = ArcClientState.circuitColor(circuit.colorIndex());
                    float r = ((argb >> 16) & 0xFF) / 255.0F;
                    float g = ((argb >> 8) & 0xFF) / 255.0F;
                    float b = (argb & 0xFF) / 255.0F;

                    AABB dBox = new AABB(circuit.dischargerPos()).inflate(0.02);
                    if (circuit.shorted()) {
                        drawBox(lastPose, lineConsumer, dBox, 1.0F, 0.18F, 0.18F, 0.95F);
                    } else {
                        drawBox(lastPose, lineConsumer, dBox, r, g, b, 0.85F);
                    }

                    for (ArcAnalyzerSnapshotPacket.RaySnapshot ray : circuit.rays()) {
                        List<BlockPos> pts = ray.points();
                        if (pts.size() >= 2) {
                            float alpha = ray.fired() ? 0.85F : ray.valid() ? 0.35F : 0.55F;
                            float rr = ray.valid() ? r : 1.0F;
                            float gg = ray.valid() ? g : 0.35F;
                            float bb = ray.valid() ? b : 0.35F;
                            for (int i = 0; i < pts.size() - 1; i++) {
                                BlockPos a = pts.get(i);
                                BlockPos c = pts.get(i + 1);
                                drawSegment(lastPose, lineConsumer,
                                        a.getX() + 0.5F, a.getY() + 0.5F, a.getZ() + 0.5F,
                                        c.getX() + 0.5F, c.getY() + 0.5F, c.getZ() + 0.5F,
                                        rr, gg, bb, alpha);
                            }
                        }
                        if (!ray.valid()) {
                            AABB blockBox = new AABB(ray.blockedAt()).inflate(0.015);
                            drawBox(lastPose, lineConsumer, blockBox, 1.0F, 0.2F, 0.2F, 0.9F);
                        }
                    }
                }
            }
            for (ArcClientState.FormationBurst burst : frame.formBursts()) {
                renderFormationCrackle(lastPose, lineConsumer, burst, frame.smoothTime());
            }
        });

        // 2. Additive quad geometry: unified voxel-aligned Formation Burst VFX
        if (!frame.formBursts().isEmpty()) {
            event.getSubmitNodeCollector().submitCustomGeometry(pose, RenderTypes.lightning(), (lastPose, vc) ->
                    renderFormationBursts(vc, lastPose.pose(), cam, frame.formBursts(), frame.smoothTime()));
        }

        pose.popPose();
    }

    // ==================== UNIFIED VOXEL FORMATION VFX ====================

    private static void renderFormationCrackle(
            PoseStack.Pose lastPose,
            VertexConsumer consumer,
            ArcClientState.FormationBurst burst,
            double smoothTime
    ) {
        float t = (float) Math.max(0.0D, Math.min(1.0D, (smoothTime - burst.spawnTime) / burst.lifetimeTicks));
        if (t >= 0.72F) return;
        float ct = t / 0.72F;
        float alpha = (1.0F - ct) * (1.0F - ct) * 0.92F;

        float cx = burst.pos.getX() + 0.5F;
        float cy = burst.pos.getY() + 0.5F;
        float cz = burst.pos.getZ() + 0.5F;
        float h = 0.54F + 0.10F * ct;
        float phase = (float) (smoothTime * 2.2D + (burst.pos.asLong() & 31L) * 1.37D);

        float[][] corners = {
                {-h, -h, -h}, {h, -h, -h}, {h, h, -h}, {-h, h, -h},
                {-h, -h, h}, {h, -h, h}, {h, h, h}, {-h, h, h}
        };
        int[][] pairs = {{0, 2}, {4, 6}, {1, 7}, {3, 5}};
        for (int p = 0; p < pairs.length; p++) {
            float[] a = corners[pairs[p][0]];
            float[] b = corners[pairs[p][1]];
            float px = cx + a[0], py = cy + a[1], pz = cz + a[2];
            int subs = 4;
            for (int s = 1; s <= subs; s++) {
                float u = (float) s / subs;
                float nx = cx + lerp(a[0], b[0], u);
                float ny = cy + lerp(a[1], b[1], u);
                float nz = cz + lerp(a[2], b[2], u);
                if (s < subs) {
                    float seed = phase + p * 4.1F + s * 2.3F;
                    nx += (float) Math.sin(seed * 3.1F) * 0.14F;
                    ny += (float) Math.cos(seed * 3.7F) * 0.14F;
                    nz += (float) Math.sin(seed * 4.3F) * 0.14F;
                }
                float mixW = 1.0F - ct * 0.75F;
                drawSegment(lastPose, consumer, px, py, pz, nx, ny, nz,
                        lerp(FX_R, 1.0F, mixW), lerp(FX_G, 1.0F, mixW), 1.0F, alpha);
                px = nx; py = ny; pz = nz;
            }
        }
    }

    private static void renderFormationBursts(
            VertexConsumer bb,
            Matrix4fc matrix,
            Vec3 camPos,
            List<ArcClientState.FormationBurst> bursts,
            double smoothTime
    ) {
        for (ArcClientState.FormationBurst burst : bursts) {
            float t = (float) Math.max(0.0D, Math.min(1.0D, (smoothTime - burst.spawnTime) / burst.lifetimeTicks));
            double cx = burst.pos.getX() + 0.5D;
            double cy = burst.pos.getY() + 0.5D;
            double cz = burst.pos.getZ() + 0.5D;

            // Layer 1: Tight translucent white-cyan flash shell hugging the formed block (0.00 -> 0.42)
            if (t < 0.42F) {
                float st = t / 0.42F;
                float se = 1.0F - (1.0F - st) * (1.0F - st);
                float half = 0.512F + 0.058F * se;
                float shellFade = (float) Math.pow(1.0F - st, 1.75D);
                emitCubeShell(bb, matrix, cx, cy, cz, half,
                        lerp(1.0F, FX_R, st * 0.75F),
                        lerp(0.98F, FX_G, st * 0.75F),
                        1.0F,
                        0.30F * shellFade);
            }

            // Layer 2: Dual expanding voxel-aligned wireframe pulse frames
            if (t < 0.68F) {
                float it = t / 0.68F;
                float ie = 1.0F - (1.0F - it) * (1.0F - it) * (1.0F - it);
                float innerHalf = 0.52F + 0.17F * ie;
                float innerFade = (float) Math.pow(1.0F - it, 1.25D);
                emitCubeEdges(bb, matrix, cx, cy, cz, innerHalf, lerp(0.024F, 0.011F, it),
                        lerp(1.0F, FX_R, it * 0.45F),
                        lerp(0.99F, FX_G, it * 0.45F),
                        1.0F,
                        0.92F * innerFade);
            }
            if (t > 0.06F) {
                float ot = (t - 0.06F) / 0.94F;
                float oe = 1.0F - (1.0F - ot) * (1.0F - ot) * (1.0F - ot);
                float outerHalf = 0.54F + 0.29F * oe;
                float outerFade = (float) Math.pow(1.0F - ot, 1.35D) * Math.min(1.0F, ot * 5.0F);
                emitCubeEdges(bb, matrix, cx, cy, cz, outerHalf, lerp(0.018F, 0.007F, ot),
                        FX_R, FX_G, FX_B,
                        0.72F * outerFade);
            }

            // Layer 3: Crisp camera-facing starburst glare cross + pinpoint core (0.00 -> 0.58)
            if (t < 0.58F) {
                float ft = t / 0.58F;
                float fade = (1.0F - ft) * (1.0F - ft);
                emitStarburst(bb, matrix, cx, cy, cz, camPos, ft, fade);
            }
        }
    }

    private static void emitCubeShell(
            VertexConsumer bb, Matrix4fc mat,
            double cx, double cy, double cz, float h,
            float r, float g, float b, float a
    ) {
        if (a <= 0.005F) return;
        float x0 = (float) (cx - h), x1 = (float) (cx + h);
        float y0 = (float) (cy - h), y1 = (float) (cy + h);
        float z0 = (float) (cz - h), z1 = (float) (cz + h);

        doubleSidedQuad(bb, mat, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        doubleSidedQuad(bb, mat, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1, r, g, b, a);
        doubleSidedQuad(bb, mat, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, r, g, b, a);
        doubleSidedQuad(bb, mat, x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, r, g, b, a);
        doubleSidedQuad(bb, mat, x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, r, g, b, a);
        doubleSidedQuad(bb, mat, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, r, g, b, a);
    }

    private static void emitCubeEdges(
            VertexConsumer bb, Matrix4fc mat,
            double cx, double cy, double cz, float h, float w,
            float r, float g, float b, float a
    ) {
        if (a <= 0.005F) return;
        float x0 = (float) (cx - h), x1 = (float) (cx + h);
        float y0 = (float) (cy - h), y1 = (float) (cy + h);
        float z0 = (float) (cz - h), z1 = (float) (cz + h);
        emitEdgeRibbon(bb, mat, x0, y0, z0, x1, y0, z0, 0, w, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y1, z0, x1, y1, z0, 0, w, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y0, z1, x1, y0, z1, 0, w, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y1, z1, x1, y1, z1, 0, w, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y0, z0, x0, y1, z0, w, 0, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x1, y0, z0, x1, y1, z0, w, 0, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y0, z1, x0, y1, z1, w, 0, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x1, y0, z1, x1, y1, z1, w, 0, 0, 0, 0, w, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y0, z0, x0, y0, z1, w, 0, 0, 0, w, 0, r, g, b, a);
        emitEdgeRibbon(bb, mat, x1, y0, z0, x1, y0, z1, w, 0, 0, 0, w, 0, r, g, b, a);
        emitEdgeRibbon(bb, mat, x0, y1, z0, x0, y1, z1, w, 0, 0, 0, w, 0, r, g, b, a);
        emitEdgeRibbon(bb, mat, x1, y1, z0, x1, y1, z1, w, 0, 0, 0, w, 0, r, g, b, a);
    }

    private static void emitEdgeRibbon(
            VertexConsumer bb, Matrix4fc mat,
            float x0, float y0, float z0, float x1, float y1, float z1,
            float ux, float uy, float uz, float vx, float vy, float vz,
            float r, float g, float b, float a
    ) {
        doubleSidedQuad(bb, mat,
                x0 - ux, y0 - uy, z0 - uz,
                x1 - ux, y1 - uy, z1 - uz,
                x1 + ux, y1 + uy, z1 + uz,
                x0 + ux, y0 + uy, z0 + uz, r, g, b, a);
        doubleSidedQuad(bb, mat,
                x0 - vx, y0 - vy, z0 - vz,
                x1 - vx, y1 - vy, z1 - vz,
                x1 + vx, y1 + vy, z1 + vz,
                x0 + vx, y0 + vy, z0 + vz, r, g, b, a);
    }

    private static void emitStarburst(
            VertexConsumer bb, Matrix4fc mat,
            double cx, double cy, double cz, Vec3 camPos,
            float ft, float fade
    ) {
        if (fade <= 0.005F) return;
        double tcx = camPos.x - cx, tcy = camPos.y - cy, tcz = camPos.z - cz;
        double lenSq = tcx * tcx + tcy * tcy + tcz * tcz;
        if (lenSq < 1.0E-5D) return;
        double inv = 1.0D / Math.sqrt(lenSq);
        double fx = tcx * inv, fy = tcy * inv, fz = tcz * inv;

        double ox = cx + fx * 0.62D;
        double oy = cy + fy * 0.62D;
        double oz = cz + fz * 0.62D;

        double rx = -fz, ry = 0.0D, rz = fx;
        double rLenSq = rx * rx + rz * rz;
        if (rLenSq < 1.0E-8D) {
            rx = 0.0D; ry = fz; rz = -fy;
            rLenSq = ry * ry + rz * rz;
        }
        double rInv = 1.0D / Math.sqrt(rLenSq);
        rx *= rInv; ry *= rInv; rz *= rInv;

        double ux = ry * fz - rz * fy;
        double uy = rz * fx - rx * fz;
        double uz = rx * fy - ry * fx;
        double uInv = 1.0D / Math.sqrt(ux * ux + uy * uy + uz * uz);
        ux *= uInv; uy *= uInv; uz *= uInv;

        float coreR = 0.30F + 0.14F * ft;
        emitDisc(bb, mat, ox, oy, oz, rx, ry, rz, ux, uy, uz, coreR * 1.40F, FX_R, FX_G, FX_B, 0.42F * fade);
        emitDisc(bb, mat, ox, oy, oz, rx, ry, rz, ux, uy, uz, coreR * 0.55F, 1.0F, 0.99F, 1.0F, 0.92F * fade);

        double spin = ft * 0.24D;
        double cs = Math.cos(spin), sn = Math.sin(spin);
        double b1x = rx * cs + ux * sn, b1y = ry * cs + uy * sn, b1z = rz * cs + uz * sn;
        double b2x = -rx * sn + ux * cs, b2y = -ry * sn + uy * cs, b2z = -rz * sn + uz * cs;

        float bladeScale = 0.88F + 0.35F * (1.0F - (1.0F - ft) * (1.0F - ft));
        emitBlade(bb, mat, ox, oy, oz, b1x, b1y, b1z, b2x, b2y, b2z,
                1.52F * bladeScale, 0.052F * (1.0F - ft * 0.4F), 1.0F, 0.98F, 1.0F, 0.90F * fade);
        emitBlade(bb, mat, ox, oy, oz, b2x, b2y, b2z, b1x, b1y, b1z,
                1.16F * bladeScale, 0.042F * (1.0F - ft * 0.4F), FX_R, FX_G, FX_B, 0.80F * fade);

        double invS2 = 0.70710678D;
        double d1x = (b1x + b2x) * invS2, d1y = (b1y + b2y) * invS2, d1z = (b1z + b2z) * invS2;
        double d2x = (b1x - b2x) * invS2, d2y = (b1y - b2y) * invS2, d2z = (b1z - b2z) * invS2;
        emitBlade(bb, mat, ox, oy, oz, d1x, d1y, d1z, d2x, d2y, d2z,
                0.70F * bladeScale, 0.026F, FX_R, FX_G, FX_B, 0.50F * fade);
        emitBlade(bb, mat, ox, oy, oz, d2x, d2y, d2z, d1x, d1y, d1z,
                0.70F * bladeScale, 0.026F, FX_R, FX_G, FX_B, 0.50F * fade);
    }

    private static void emitDisc(
            VertexConsumer bb, Matrix4fc mat,
            double cx, double cy, double cz,
            double rx, double ry, double rz,
            double ux, double uy, double uz,
            float radius, float r, float g, float b, float alpha
    ) {
        int segs = 12;
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2.0D;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0D;
            double c0 = Math.cos(a0) * radius, s0 = Math.sin(a0) * radius;
            double c1 = Math.cos(a1) * radius, s1 = Math.sin(a1) * radius;
            float px0 = (float) (cx + rx * c0 + ux * s0);
            float py0 = (float) (cy + ry * c0 + uy * s0);
            float pz0 = (float) (cz + rz * c0 + uz * s0);
            float px1 = (float) (cx + rx * c1 + ux * s1);
            float py1 = (float) (cy + ry * c1 + uy * s1);
            float pz1 = (float) (cz + rz * c1 + uz * s1);
            bb.addVertex(mat, (float) cx, (float) cy, (float) cz).setColor(r, g, b, alpha);
            bb.addVertex(mat, (float) cx, (float) cy, (float) cz).setColor(r, g, b, alpha);
            bb.addVertex(mat, px1, py1, pz1).setColor(r, g, b, 0.0F);
            bb.addVertex(mat, px0, py0, pz0).setColor(r, g, b, 0.0F);

            bb.addVertex(mat, (float) cx, (float) cy, (float) cz).setColor(r, g, b, alpha);
            bb.addVertex(mat, px0, py0, pz0).setColor(r, g, b, 0.0F);
            bb.addVertex(mat, px1, py1, pz1).setColor(r, g, b, 0.0F);
            bb.addVertex(mat, (float) cx, (float) cy, (float) cz).setColor(r, g, b, alpha);
        }
    }

    private static void emitBlade(
            VertexConsumer bb, Matrix4fc mat,
            double cx, double cy, double cz,
            double lx, double ly, double lz,
            double wx, double wy, double wz,
            float halfLen, float halfWidth,
            float r, float g, float b, float alpha
    ) {
        float pPx = (float) (cx + lx * halfLen), pPy = (float) (cy + ly * halfLen), pPz = (float) (cz + lz * halfLen);
        float pNx = (float) (cx - lx * halfLen), pNy = (float) (cy - ly * halfLen), pNz = (float) (cz - lz * halfLen);
        float wPx = (float) (cx + wx * halfWidth), wPy = (float) (cy + wy * halfWidth), wPz = (float) (cz + wz * halfWidth);
        float wNx = (float) (cx - wx * halfWidth), wNy = (float) (cy - wy * halfWidth), wNz = (float) (cz - wz * halfWidth);

        bb.addVertex(mat, wPx, wPy, wPz).setColor(r, g, b, alpha);
        bb.addVertex(mat, wNx, wNy, wNz).setColor(r, g, b, alpha);
        bb.addVertex(mat, pPx, pPy, pPz).setColor(r, g, b, 0.0F);
        bb.addVertex(mat, pPx, pPy, pPz).setColor(r, g, b, 0.0F);

        bb.addVertex(mat, wNx, wNy, wNz).setColor(r, g, b, alpha);
        bb.addVertex(mat, wPx, wPy, wPz).setColor(r, g, b, alpha);
        bb.addVertex(mat, pPx, pPy, pPz).setColor(r, g, b, 0.0F);
        bb.addVertex(mat, pPx, pPy, pPz).setColor(r, g, b, 0.0F);

        bb.addVertex(mat, wNx, wNy, wNz).setColor(r, g, b, alpha);
        bb.addVertex(mat, wPx, wPy, wPz).setColor(r, g, b, alpha);
        bb.addVertex(mat, pNx, pNy, pNz).setColor(r, g, b, 0.0F);
        bb.addVertex(mat, pNx, pNy, pNz).setColor(r, g, b, 0.0F);

        bb.addVertex(mat, wPx, wPy, wPz).setColor(r, g, b, alpha);
        bb.addVertex(mat, wNx, wNy, wNz).setColor(r, g, b, alpha);
        bb.addVertex(mat, pNx, pNy, pNz).setColor(r, g, b, 0.0F);
        bb.addVertex(mat, pNx, pNy, pNz).setColor(r, g, b, 0.0F);
    }

    private static void doubleSidedQuad(
            VertexConsumer bb, Matrix4fc mat,
            float x0, float y0, float z0,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float x3, float y3, float z3,
            float r, float g, float b, float a
    ) {
        bb.addVertex(mat, x0, y0, z0).setColor(r, g, b, a);
        bb.addVertex(mat, x1, y1, z1).setColor(r, g, b, a);
        bb.addVertex(mat, x2, y2, z2).setColor(r, g, b, a);
        bb.addVertex(mat, x3, y3, z3).setColor(r, g, b, a);

        bb.addVertex(mat, x3, y3, z3).setColor(r, g, b, a);
        bb.addVertex(mat, x2, y2, z2).setColor(r, g, b, a);
        bb.addVertex(mat, x1, y1, z1).setColor(r, g, b, a);
        bb.addVertex(mat, x0, y0, z0).setColor(r, g, b, a);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    // ==================== ARC BEAMS & BOXES ====================

    private static void drawBox(PoseStack.Pose last, VertexConsumer consumer, AABB box,
                                float r, float g, float b, float a) {
        float x0 = (float) box.minX, y0 = (float) box.minY, z0 = (float) box.minZ;
        float x1 = (float) box.maxX, y1 = (float) box.maxY, z1 = (float) box.maxZ;
        drawSegment(last, consumer, x0, y0, z0, x1, y0, z0, r, g, b, a);
        drawSegment(last, consumer, x0, y1, z0, x1, y1, z0, r, g, b, a);
        drawSegment(last, consumer, x0, y0, z1, x1, y0, z1, r, g, b, a);
        drawSegment(last, consumer, x0, y1, z1, x1, y1, z1, r, g, b, a);
        drawSegment(last, consumer, x0, y0, z0, x0, y1, z0, r, g, b, a);
        drawSegment(last, consumer, x1, y0, z0, x1, y1, z0, r, g, b, a);
        drawSegment(last, consumer, x0, y0, z1, x0, y1, z1, r, g, b, a);
        drawSegment(last, consumer, x1, y0, z1, x1, y1, z1, r, g, b, a);
        drawSegment(last, consumer, x0, y0, z0, x0, y0, z1, r, g, b, a);
        drawSegment(last, consumer, x1, y0, z0, x1, y0, z1, r, g, b, a);
        drawSegment(last, consumer, x0, y1, z0, x0, y1, z1, r, g, b, a);
        drawSegment(last, consumer, x1, y1, z0, x1, y1, z1, r, g, b, a);
    }

    private static void renderArcBeam(
            PoseStack.Pose last,
            VertexConsumer consumer,
            ArcVisualSyncPacket.ArcBeamData beam,
            float timePhase
    ) {
        List<BlockPos> pts = beam.points();
        if (pts.size() < 2) {
            return;
        }
        int argb = ArcClientState.circuitColor(beam.colorIndex());
        float r = ((argb >> 16) & 0xFF) / 255.0F;
        float g = ((argb >> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        boolean surge = beam.surge();

        for (int i = 0; i < pts.size() - 1; i++) {
            BlockPos a = pts.get(i);
            BlockPos c = pts.get(i + 1);
            float x1 = a.getX() + 0.5F, y1 = a.getY() + 0.5F, z1 = a.getZ() + 0.5F;
            float x2 = c.getX() + 0.5F, y2 = c.getY() + 0.5F, z2 = c.getZ() + 0.5F;

            int subs = Math.max(2, Math.min(12, (int) Math.ceil(Math.sqrt(a.distSqr(c))) * 2));
            float amp = surge ? 0.085F : 0.045F;
            float px = x1, py = y1, pz = z1;
            for (int s = 1; s <= subs; s++) {
                float t = (float) s / subs;
                float nx = x1 + (x2 - x1) * t;
                float ny = y1 + (y2 - y1) * t;
                float nz = z1 + (z2 - z1) * t;
                if (s < subs) {
                    float seed = timePhase + i * 3.17F + s * 1.91F + (beam.circuitKey() & 31);
                    nx += (float) Math.sin(seed * 3.7F) * amp;
                    ny += (float) Math.cos(seed * 4.3F) * amp;
                    nz += (float) Math.sin(seed * 5.1F) * amp;
                }
                if (surge) {
                    drawSegment(last, consumer, px, py, pz, nx, ny, nz, 1.0F, 1.0F, 1.0F, 1.0F);
                    float h = 0.045F;
                    drawSegment(last, consumer, px + h, py, pz, nx + h, ny, nz, r, g, b, 0.85F);
                    drawSegment(last, consumer, px - h, py, pz, nx - h, ny, nz, r, g, b, 0.85F);
                    drawSegment(last, consumer, px, py + h, pz, nx, ny + h, nz, r, g, b, 0.85F);
                    drawSegment(last, consumer, px, py - h, pz, nx, ny - h, nz, r, g, b, 0.85F);
                } else {
                    drawSegment(last, consumer, px, py, pz, nx, ny, nz, r, g, b, 0.92F);
                }
                px = nx;
                py = ny;
                pz = nz;
            }
        }
    }

    private static void drawSegment(
            PoseStack.Pose last,
            VertexConsumer consumer,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float r, float g, float b, float a
    ) {
        Matrix4fc mat = last.pose();
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4F) {
            return;
        }
        float nx = dx / len, ny = dy / len, nz = dz / len;
        consumer.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setNormal(last, nx, ny, nz).setLineWidth(2.0F);
        consumer.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setNormal(last, nx, ny, nz).setLineWidth(2.0F);
    }
}
