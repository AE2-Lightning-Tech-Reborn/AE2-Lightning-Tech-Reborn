package com.moakiee.ae2lt.client.railgun;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;

/**
 * Renders live 3D electromagnetic charging visuals around the railgun barrel
 * while a player holds right-click:
 * <ul>
 *   <li>A growing plasma singularity core nested inside the rail cage that shifts
 *       from electric cyan (T0/T1) to cyber violet (T2) to blazing EHV magenta-white (T3).</li>
 *   <li>Three counter-rotating magnetic accelerator rings stacked along the barrel
 *       that contract and spin faster as charge approaches Tier 3.</li>
 *   <li>Converging intake rays pulling energy into the muzzle.</li>
 *   <li>Short high-voltage crackle arcs snapping across the rails at Tier 2–3.</li>
 * </ul>
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunChargeRenderer {

    private static final int RING_SEGMENTS = 24;
    private static final Map<UUID, Long> LAST_SPARK_TICK = new HashMap<>();

    private RailgunChargeRenderer() {
    }

    public static void clear() {
        LAST_SPARK_TICK.clear();
    }

    private record Frame(float[] positions, int[] colors) {}
    private static final net.minecraft.util.context.ContextKey<Frame> CHARGE =
            new net.minecraft.util.context.ContextKey<>(net.minecraft.resources.Identifier.fromNamespaceAndPath(
                    AE2LightningTech.MODID, "railgun_charge"));

    @SubscribeEvent
    public static void extract(net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent event) {
        Minecraft mc = Minecraft.getInstance();
        float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        long gameTick = event.getLevel().getGameTime();
        var camera = event.getRenderState().cameraRenderState.pos;
        var capture = new Capture();
        var matrix = new org.joml.Matrix4f();
        boolean charging = false;
        for (Player player : event.getLevel().players()) {
            if (!isChargingRailgun(player)) continue;
            charging = true;
            long ticks = player.getUseItem().getOrDefault(ModDataComponents.RAILGUN_CHARGE_TICKS.get(), 0L);
            float chargeTicks = ticks > 0 ? ticks : player.getTicksUsingItem();
            float progress = Math.min(1F, (chargeTicks + partialTick * .5F) / RailgunDefaults.CHARGE_TICKS_TIER3);
            if (progress <= .01F) continue;
            var origin = RailgunVisuals.computeBarrelOrigin(player, partialTick);
            var direction = RailgunVisuals.computeBarrelDirection(player, partialTick);
            if (!RailgunArcRenderer.isFinite(origin) || !RailgunArcRenderer.isFinite(direction)) continue;
            renderBarrelCharge(capture, matrix, mc, player, origin, direction, camera,
                    progress, gameTick + partialTick, gameTick);
        }
        if (!charging) LAST_SPARK_TICK.clear();
        if (!capture.colors.isEmpty()) event.getRenderState().setRenderData(CHARGE,
                new Frame(capture.positions.toFloatArray(), capture.colors.toIntArray()));
    }

    @SubscribeEvent
    public static void submit(net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent event) {
        var frame = event.getLevelRenderState().getRenderData(CHARGE);
        if (frame == null) return;
        var camera = event.getLevelRenderState().cameraRenderState.pos;
        var pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        event.getSubmitNodeCollector().submitCustomGeometry(pose,
                net.minecraft.client.renderer.rendertype.RenderTypes.lightning(), (transform, out) -> {
                    for (int i = 0; i < frame.colors.length; i++) {
                        int p = i * 3;
                        out.addVertex(transform, frame.positions[p], frame.positions[p + 1], frame.positions[p + 2])
                                .setColor(frame.colors[i]);
                    }
                });
        pose.popPose();
    }

    private static final class Capture implements VertexConsumer {
        private final it.unimi.dsi.fastutil.floats.FloatArrayList positions = new it.unimi.dsi.fastutil.floats.FloatArrayList();
        private final it.unimi.dsi.fastutil.ints.IntArrayList colors = new it.unimi.dsi.fastutil.ints.IntArrayList();
        @Override public VertexConsumer addVertex(float x, float y, float z) {
            positions.add(x); positions.add(y); positions.add(z); colors.add(-1); return this;
        }
        @Override public VertexConsumer setColor(int r, int g, int b, int a) {
            return setColor(net.minecraft.util.ARGB.color(a, r, g, b));
        }
        @Override public VertexConsumer setColor(int color) { colors.set(colors.size() - 1, color); return this; }
        @Override public VertexConsumer setUv(float u, float v) { return this; }
        @Override public VertexConsumer setUv1(int u, int v) { return this; }
        @Override public VertexConsumer setUv2(int u, int v) { return this; }
        @Override public VertexConsumer setNormal(float x, float y, float z) { return this; }
        @Override public VertexConsumer setLineWidth(float width) { return this; }
    }

    private static boolean isChargingRailgun(Player player) {
        return player != null
                && player.isAlive()
                && player.isUsingItem()
                && player.getUseItem().getItem() instanceof ElectromagneticRailgunItem;
    }

    private static void renderBarrelCharge(VertexConsumer bb, org.joml.Matrix4f matrix,
                                           Minecraft mc, Player player,
                                           Vec3 origin, Vec3 dir, Vec3 camPos,
                                           float progress, double smoothTime, long gameTick) {
        double dx = dir.x, dy = dir.y, dz = dir.z;
        double hx = Math.abs(dy) < 0.95D ? 0.0D : 1.0D;
        double hy = Math.abs(dy) < 0.95D ? 1.0D : 0.0D;
        double hz = 0.0D;
        double e1x = dy * hz - dz * hy;
        double e1y = dz * hx - dx * hz;
        double e1z = dx * hy - dy * hx;
        double e1l = Math.sqrt(e1x * e1x + e1y * e1y + e1z * e1z);
        if (e1l < 1.0E-6D) return;
        e1x /= e1l; e1y /= e1l; e1z /= e1l;
        double e2x = dy * e1z - dz * e1y;
        double e2y = dz * e1x - dx * e1z;
        double e2z = dx * e1y - dy * e1x;

        // Smooth color ramp: Electric Cyan -> Cyber Violet -> Blazing EHV Magenta
        float r, g, b;
        if (progress < 0.5F) {
            float k = progress * 2.0F;
            r = lerp(0.18F, 0.72F, k);
            g = lerp(0.84F, 0.36F, k);
            b = lerp(1.00F, 1.00F, k);
        } else {
            float k = (progress - 0.5F) * 2.0F;
            r = lerp(0.72F, 1.00F, k);
            g = lerp(0.36F, 0.24F, k);
            b = lerp(1.00F, 0.64F, k);
        }

        boolean maxReady = progress >= 0.99F;
        float pulse = 1.0F + (maxReady ? 0.16F : 0.08F) * (float) Math.sin(smoothTime * (maxReady ? 1.45D : 0.65D));
        float intensity = (0.32F + 0.68F * progress) * pulse;

        // Slightly compact in first person so the charge visual frames the barrel without obscuring aim
        boolean firstPerson = player == mc.player && mc.options.getCameraType().isFirstPerson();
        float fpScale = firstPerson ? 0.72F : 1.00F;

        // 1. Growing Plasma Singularity Core framed cleanly at the muzzle opening
        double orbX = origin.x + dx * (0.16D * fpScale);
        double orbY = origin.y + dy * (0.16D * fpScale);
        double orbZ = origin.z + dz * (0.16D * fpScale);
        float orbRadius = (0.048F + 0.125F * progress) * pulse * fpScale;
        emitBillboardFlare(bb, matrix, orbX, orbY, orbZ, camPos,
                orbRadius * 2.40F, r, g, b, 0.34F * intensity);
        emitBillboardFlare(bb, matrix, orbX, orbY, orbZ, camPos,
                orbRadius * 1.18F, lerp(r, 1.0F, 0.45F), lerp(g, 1.0F, 0.45F), lerp(b, 1.0F, 0.45F),
                0.76F * intensity);
        emitBillboardFlare(bb, matrix, orbX, orbY, orbZ, camPos,
                orbRadius * 0.54F, 1.00F, 0.98F, 1.00F, Math.min(1.0F, 0.98F * intensity));

        // 2. Three Counter-Rotating Magnetic Accelerator Rings stacked along the muzzle
        float spinRate = 0.22F + progress * 0.68F;
        for (int ring = 0; ring < 3; ring++) {
            float ringThreshold = ring * 0.22F;
            if (progress < ringThreshold) continue;
            float localP = Math.min(1.0F, (progress - ringThreshold) / (1.0F - ringThreshold));
            double axialOffset = (-0.02D + ring * 0.19D) * fpScale;
            double cx = origin.x + dx * axialOffset;
            double cy = origin.y + dy * axialOffset;
            double cz = origin.z + dz * axialOffset;

            // Rings start wider and tighten inward as magnetic containment locks in
            float baseRad = (0.24F - ring * 0.025F) * (1.28F - 0.38F * localP) * fpScale;
            float ringWidth = (0.022F + 0.016F * localP) * fpScale;
            double ang = smoothTime * spinRate * (ring % 2 == 0 ? 1.0D : -1.35D) + ring * 1.1D;
            double cosA = Math.cos(ang), sinA = Math.sin(ang);
            double uX = e1x * cosA + e2x * sinA, uY = e1y * cosA + e2y * sinA, uZ = e1z * cosA + e2z * sinA;
            double vX = -e1x * sinA + e2x * cosA, vY = -e1y * sinA + e2y * cosA, vZ = -e1z * sinA + e2z * cosA;

            emitSegmentedChargeRing(bb, matrix, cx, cy, cz, uX, uY, uZ, vX, vY, vZ,
                    baseRad - ringWidth, baseRad + ringWidth,
                    ring == 2 ? 3 : 4,
                    lerp(r, 1.0F, 0.35F), lerp(g, 1.0F, 0.35F), lerp(b, 1.0F, 0.35F),
                    Math.min(0.95F, (0.45F + 0.45F * localP) * pulse));
        }

        // 3. Converging Energy Intake Rays pulling plasma into the bore
        int rayCount = maxReady ? 6 : 4;
        for (int i = 0; i < rayCount; i++) {
            double cycle = (smoothTime * (0.08D + progress * 0.08D) + i / (double) rayCount) % 1.0D;
            double rayAngle = i * (Math.PI * 2.0D / rayCount) + smoothTime * 0.18D;
            double cos = Math.cos(rayAngle), sin = Math.sin(rayAngle);
            double startDist = (0.36D - 0.24D * cycle) * fpScale;
            double endDist = Math.max(0.03D, startDist - 0.14D * fpScale);
            double axialLead = (0.14D * (1.0D - cycle)) * fpScale;

            double rx = e1x * cos + e2x * sin;
            double ry = e1y * cos + e2y * sin;
            double rz = e1z * cos + e2z * sin;

            double p0x = orbX + dx * axialLead + rx * startDist;
            double p0y = orbY + dy * axialLead + ry * startDist;
            double p0z = orbZ + dz * axialLead + rz * startDist;
            double p1x = orbX + rx * endDist;
            double p1y = orbY + ry * endDist;
            double p1z = orbZ + rz * endDist;

            float rayFade = (float) Math.sin(cycle * Math.PI) * intensity;
            emitLineBillboard(bb, matrix, p0x, p0y, p0z, p1x, p1y, p1z, camPos,
                    0.014F * fpScale, 1.00F, 0.94F, 1.00F, 0.72F * rayFade);
        }

        // 4. Live Muzzle Crackle Arcs at high charge (Tier 2 -> Tier 3)
        if (progress >= 0.55F && mc.level != null) {
            long interval = maxReady ? 3L : 6L;
            long last = LAST_SPARK_TICK.getOrDefault(player.getUUID(), Long.MIN_VALUE);
            if (gameTick - last >= interval) {
                LAST_SPARK_TICK.put(player.getUUID(), gameTick);
                var rng = mc.level.getRandom();
                double a0 = rng.nextDouble() * Math.PI * 2.0D;
                double rad = (0.20D + rng.nextDouble() * 0.14D) * fpScale;
                double ax = (rng.nextDouble() - 0.5D) * 0.28D * fpScale;
                Vec3 fromSpark = origin.add(dir.scale(ax))
                        .add(e1x * Math.cos(a0) * rad + e2x * Math.sin(a0) * rad,
                                e1y * Math.cos(a0) * rad + e2y * Math.sin(a0) * rad,
                                e1z * Math.cos(a0) * rad + e2z * Math.sin(a0) * rad);
                RailgunArcRenderer.spawn(fromSpark, new Vec3(orbX, orbY, orbZ),
                        5, 0.055F * fpScale, 4,
                        1.00F, 0.94F, 1.00F,
                        r, g, b,
                        0.014F * fpScale, 0.048F * fpScale);
            }
        }
    }

    private static void emitSegmentedChargeRing(VertexConsumer bb, org.joml.Matrix4f matrix,
                                                double cx, double cy, double cz,
                                                double uX, double uY, double uZ,
                                                double vX, double vY, double vZ,
                                                float innerR, float outerR, int arcs,
                                                float r, float g, float b, float alpha) {
        int segsPerArc = Math.max(4, RING_SEGMENTS / arcs);
        double sector = (Math.PI * 2.0D) / arcs;
        double sweep = sector * 0.64D;
        for (int a = 0; a < arcs; a++) {
            double start = a * sector;
            for (int i = 0; i < segsPerArc; i++) {
                double t0 = start + (i / (double) segsPerArc) * sweep;
                double t1 = start + ((i + 1) / (double) segsPerArc) * sweep;
                double c0 = Math.cos(t0), s0 = Math.sin(t0);
                double c1 = Math.cos(t1), s1 = Math.sin(t1);
                double d0x = uX * c0 + vX * s0, d0y = uY * c0 + vY * s0, d0z = uZ * c0 + vZ * s0;
                double d1x = uX * c1 + vX * s1, d1y = uY * c1 + vY * s1, d1z = uZ * c1 + vZ * s1;

                bb.addVertex(matrix, (float) (cx + d0x * innerR), (float) (cy + d0y * innerR), (float) (cz + d0z * innerR))
                        .setColor(r, g, b, alpha);
                bb.addVertex(matrix, (float) (cx + d1x * innerR), (float) (cy + d1y * innerR), (float) (cz + d1z * innerR))
                        .setColor(r, g, b, alpha);
                bb.addVertex(matrix, (float) (cx + d1x * outerR), (float) (cy + d1y * outerR), (float) (cz + d1z * outerR))
                        .setColor(r, g, b, alpha * 0.25F);
                bb.addVertex(matrix, (float) (cx + d0x * outerR), (float) (cy + d0y * outerR), (float) (cz + d0z * outerR))
                        .setColor(r, g, b, alpha * 0.25F);
            }
        }
    }

    private static void emitBillboardFlare(VertexConsumer bb, org.joml.Matrix4f matrix,
                                           double cx, double cy, double cz, Vec3 camPos,
                                           float radius, float r, float g, float b, float alpha) {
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

        int segs = 10;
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

    private static void emitLineBillboard(VertexConsumer bb, org.joml.Matrix4f matrix,
                                          double ax, double ay, double az,
                                          double bx, double by, double bz,
                                          Vec3 camPos, float width,
                                          float r, float g, float b, float alpha) {
        double dx = bx - ax, dy = by - ay, dz = bz - az;
        double lenSqr = dx * dx + dy * dy + dz * dz;
        if (lenSqr < 1.0E-9D) return;
        double inv = 1.0D / Math.sqrt(lenSqr);
        dx *= inv; dy *= inv; dz *= inv;
        double tcx = camPos.x - (ax + bx) * 0.5D;
        double tcy = camPos.y - (ay + by) * 0.5D;
        double tcz = camPos.z - (az + bz) * 0.5D;
        double sx = dy * tcz - dz * tcy;
        double sy = dz * tcx - dx * tcz;
        double sz = dx * tcy - dy * tcx;
        double sLenSqr = sx * sx + sy * sy + sz * sz;
        if (sLenSqr < 1.0E-9D) return;
        double sScale = width / Math.sqrt(sLenSqr);
        sx *= sScale; sy *= sScale; sz *= sScale;

        bb.addVertex(matrix, (float) (ax + sx), (float) (ay + sy), (float) (az + sz)).setColor(r, g, b, alpha * 0.15F);
        bb.addVertex(matrix, (float) (ax - sx), (float) (ay - sy), (float) (az - sz)).setColor(r, g, b, alpha * 0.15F);
        bb.addVertex(matrix, (float) (bx - sx), (float) (by - sy), (float) (bz - sz)).setColor(r, g, b, alpha);
        bb.addVertex(matrix, (float) (bx + sx), (float) (by + sy), (float) (bz + sz)).setColor(r, g, b, alpha);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }
}
