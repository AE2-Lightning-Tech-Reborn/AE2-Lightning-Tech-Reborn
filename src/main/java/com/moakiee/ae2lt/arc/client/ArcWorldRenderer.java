package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.List;

/**
 * Zero-entity world-space renderer for:
 * 1. Live fired arc beams (thick bright-white-core surge pulse arcs vs slim steady arcs)
 * 2. Arc Analyzer holographic candidate paths, blocked red boxes, and bound discharger highlights
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class ArcWorldRenderer {

    private ArcWorldRenderer() {
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            return;
        }
        long gameTime = mc.level.getGameTime();
        List<ArcVisualSyncPacket.ArcBeamData> beams = ArcClientState.getActiveBeams(gameTime);
        boolean holdingAnalyzer = ArcClientEvents.isHoldingAnalyzer(mc.player);
        ArcAnalyzerSnapshotPacket snapshot = holdingAnalyzer ? ArcClientState.getAnalyzerSnapshot(gameTime) : null;

        if (beams.isEmpty() && snapshot == null) {
            return;
        }

        PoseStack pose = event.getPoseStack();
        Vec3 cam = event.getCamera().getPosition();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();

        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);

        VertexConsumer lineConsumer = buffers.getBuffer(RenderType.lines());

        // 1. Live fired arc polylines
        float timePhase = (gameTime + event.getPartialTick().getGameTimeDeltaPartialTick(false)) * 0.7F;
        for (ArcVisualSyncPacket.ArcBeamData beam : beams) {
            renderArcBeam(pose, lineConsumer, beam, timePhase);
        }

        // 2. Arc Analyzer holographic overlays
        if (snapshot != null) {
            for (ArcAnalyzerSnapshotPacket.CircuitSnapshot circuit : snapshot.circuits()) {
                int argb = ArcClientState.circuitColor(circuit.colorIndex());
                float r = ((argb >> 16) & 0xFF) / 255.0F;
                float g = ((argb >> 8) & 0xFF) / 255.0F;
                float b = (argb & 0xFF) / 255.0F;

                // Highlight bound/followed discharger block
                AABB dBox = new AABB(circuit.dischargerPos()).inflate(0.02);
                if (circuit.shorted()) {
                    LevelRenderer.renderLineBox(pose, lineConsumer, dBox, 1.0F, 0.18F, 0.18F, 0.95F);
                } else {
                    LevelRenderer.renderLineBox(pose, lineConsumer, dBox, r, g, b, 0.85F);
                }

                // Candidate rays & blocked red markers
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
                            drawSegment(pose, lineConsumer,
                                    a.getX() + 0.5F, a.getY() + 0.5F, a.getZ() + 0.5F,
                                    c.getX() + 0.5F, c.getY() + 0.5F, c.getZ() + 0.5F,
                                    rr, gg, bb, alpha);
                        }
                    }
                    if (!ray.valid()) {
                        AABB blockBox = new AABB(ray.blockedAt()).inflate(0.015);
                        LevelRenderer.renderLineBox(pose, lineConsumer, blockBox, 1.0F, 0.2F, 0.2F, 0.9F);
                    }
                }
            }
        }

        buffers.endBatch(RenderType.lines());
        pose.popPose();
    }

    private static void renderArcBeam(
            PoseStack pose,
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

            // Subdivide segment with subtle deterministic electric jitter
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
                // Core line (bright white in surge pulse, vivid circuit tint in steady state)
                if (surge) {
                    drawSegment(pose, consumer, px, py, pz, nx, ny, nz, 1.0F, 1.0F, 1.0F, 1.0F);
                    // Thick multi-offset outer surge halo
                    float h = 0.045F;
                    drawSegment(pose, consumer, px + h, py, pz, nx + h, ny, nz, r, g, b, 0.85F);
                    drawSegment(pose, consumer, px - h, py, pz, nx - h, ny, nz, r, g, b, 0.85F);
                    drawSegment(pose, consumer, px, py + h, pz, nx, ny + h, nz, r, g, b, 0.85F);
                    drawSegment(pose, consumer, px, py - h, pz, nx, ny - h, nz, r, g, b, 0.85F);
                } else {
                    drawSegment(pose, consumer, px, py, pz, nx, ny, nz, r, g, b, 0.92F);
                }
                px = nx;
                py = ny;
                pz = nz;
            }
        }
    }

    private static void drawSegment(
            PoseStack pose,
            VertexConsumer consumer,
            float x1, float y1, float z1,
            float x2, float y2, float z2,
            float r, float g, float b, float a
    ) {
        PoseStack.Pose last = pose.last();
        Matrix4f mat = last.pose();
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len < 1.0E-4F) {
            return;
        }
        float nx = dx / len, ny = dy / len, nz = dz / len;
        consumer.addVertex(mat, x1, y1, z1).setColor(r, g, b, a).setNormal(last, nx, ny, nz);
        consumer.addVertex(mat, x2, y2, z2).setColor(r, g, b, a).setNormal(last, nx, ny, nz);
    }
}
