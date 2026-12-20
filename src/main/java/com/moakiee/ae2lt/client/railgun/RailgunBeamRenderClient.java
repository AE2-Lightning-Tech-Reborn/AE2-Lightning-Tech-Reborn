package com.moakiee.ae2lt.client.railgun;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.client.event.RenderLevelStageEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.logic.railgun.RailgunRangePolicy;
import com.moakiee.ae2lt.network.railgun.RailgunBeamUpdatePacket;

/**
 * Renders persistent left-click high-voltage / extreme-high-voltage railgun beams.
 *
 * <p>Visual stack per active beam:
 * <ul>
 *   <li>Three smooth coaxial octagonal plasma tubes (wide outer bloom, mid plasma sheath,
 *       incandescent core) counter-rotating around the beam axis with traveling energy waves.</li>
 *   <li>Dual helical energy ribbons spiraling from muzzle to impact.</li>
 *   <li>Traveling electromagnetic accelerator pulse rings shooting down the beam.</li>
 *   <li>Counter-rotating muzzle collar rings &amp; barrel surge flare.</li>
 *   <li>Multi-layered volumetric starburst &amp; spinning glare blades at the impact point.</li>
 *   <li>Periodic branching crackle arcs along the beam via {@link RailgunArcRenderer}.</li>
 * </ul>
 */
@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunBeamRenderClient {

    private static final Map<UUID, BeamState> ACTIVE = new ConcurrentHashMap<>();
    private static final long STALE_TICKS = 6L;
    private static final int TUBE_SIDES = 8;
    private static final int BEAM_SEGMENTS = 16;
    private static final float OUTER_RADIUS = 0.24F;
    private static final float MID_RADIUS = 0.115F;
    private static final float CORE_RADIUS = 0.042F;
    private static final double PULSE_RATE = 0.34D;
    private static final double FLOW_RATE = 0.38D;
    private static final double SPIN_OUTER = 0.16D;
    private static final double SPIN_MID = -0.34D;
    private static final double SPIN_CORE = 0.58D;
    private static final long ARC_INTERVAL_TICKS = 3L;
    private static final float[] UNIT_COS = new float[TUBE_SIDES + 1];
    private static final float[] UNIT_SIN = new float[TUBE_SIDES + 1];

    static {
        for (int i = 0; i <= TUBE_SIDES; i++) {
            double a = (i / (double) TUBE_SIDES) * Math.PI * 2.0D;
            UNIT_COS[i] = (float) Math.cos(a);
            UNIT_SIN[i] = (float) Math.sin(a);
        }
    }

    private static volatile boolean localRequestedFiring = false;
    private static volatile boolean localFiring = false;
    private static double localRange = RailgunDefaults.BEAM_RANGE;

    /** Per-shooter beam state (mutable; updated in place by packet handler). */
    public static final class BeamState {
        public final UUID shooterId;
        public Vec3 from;
        public Vec3 to;
        public boolean ehv;
        public long lastUpdateTick;
        public long lastArcTick;

        BeamState(UUID shooterId, Vec3 f, Vec3 t, boolean ehv, long tick) {
            this.shooterId = shooterId;
            this.from = f;
            this.to = t;
            this.ehv = ehv;
            this.lastUpdateTick = tick;
            this.lastArcTick = tick;
        }
    }

    private record BeamGeometry(Vec3 origin, Vec3 endpoint) {}

    private static BeamGeometry resolveBeamGeometry(BeamState s, Minecraft mc, float partialTick) {
        Player shooter = mc.level == null ? null : mc.level.getPlayerByUUID(s.shooterId);
        if (shooter == null) {
            return new BeamGeometry(s.from, s.to);
        }
        Vec3 origin = RailgunVisuals.computeBarrelOrigin(shooter, partialTick);
        Vec3 endpoint = shooter == mc.player ? localEndpoint(mc, shooter, partialTick, s.to) : s.to;
        return new BeamGeometry(origin, endpoint);
    }

    private static Vec3 localEndpoint(Minecraft mc, Player player, float partialTick, Vec3 confirmed) {
        // The hand pose lags behind the crosshair. In third person the camera can
        // even face back at the shooter, so use the player's own view there.
        Camera camera = mc.gameRenderer.getMainCamera();
        boolean firstPerson = mc.options.getCameraType().isFirstPerson();
        Vec3 eye = firstPerson ? camera.getPosition() : player.getEyePosition(partialTick);
        Vec3 look;
        if (firstPerson) {
            var lv = camera.getLookVector();
            look = new Vec3(lv.x(), lv.y(), lv.z());
        } else {
            look = player.getViewVector(partialTick);
        }
        Vec3 end = aimPoint(eye, look, confirmed, localRange);
        var wall = player.level().clip(new ClipContext(eye, end,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (wall.getType() == HitResult.Type.MISS) return end;
        double distance = eye.distanceTo(wall.getLocation());
        return distance < eye.distanceTo(end) ? eye.add(look.scale(distance)) : end;
    }

    // A server hit may supply depth while it is still within a block of the
    // current sight line (e.g. an entity's center). Never steer toward an old hit.
    static Vec3 aimPoint(Vec3 eye, Vec3 look, Vec3 confirmed, double range) {
        double depth = confirmed.subtract(eye).dot(look);
        if (depth > 0.0D && depth < range) {
            Vec3 projected = eye.add(look.scale(depth));
            if (projected.distanceToSqr(confirmed) <= 1.0D) return projected;
        }
        return eye.add(look.scale(range));
    }

    private RailgunBeamRenderClient() {}

    public static void reset() {
        ACTIVE.clear();
        localRequestedFiring = false;
        localFiring = false;
    }

    public static void setLocalRequestedFiring(boolean firing) {
        localRequestedFiring = firing;
        if (!firing) {
            setLocalFiring(false);
        }
    }

    private static void setLocalFiring(boolean firing) {
        localFiring = firing;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (!firing) {
            ACTIVE.remove(mc.player.getUUID());
        }
    }

    /** 本地玩家当前是否在持续左键开火（供音效控制器读取）。 */
    public static boolean isLocalFiring() {
        return localFiring;
    }

    public static void applyUpdate(RailgunBeamUpdatePacket p) {
        Minecraft mc = Minecraft.getInstance();
        long tick = Minecraft.getInstance().level == null ? 0L : Minecraft.getInstance().level.getGameTime();
        if (!p.active()) {
            ACTIVE.remove(p.shooterId());
            if (mc.player != null && p.shooterId().equals(mc.player.getUUID())) {
                localRequestedFiring = false;
                localFiring = false;
            }
            return;
        }
        boolean isLocal = mc.player != null && p.shooterId().equals(mc.player.getUUID());
        if (isLocal) {
            if (!localRequestedFiring) return;
            localFiring = true;
            localRange = RailgunRangePolicy.effectiveRange(RailgunDefaults.BEAM_RANGE,
                    RailgunModuleStorage.effective(mc.player.getMainHandItem()).capabilities());
        }
        ACTIVE.compute(p.shooterId(), (k, prev) -> {
            if (prev == null) {
                return new BeamState(p.shooterId(), p.from(), p.to(), p.ehv(), tick);
            }
            prev.from = p.from();
            prev.to = p.to();
            prev.ehv = p.ehv();
            prev.lastUpdateTick = tick;
            return prev;
        });
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        long now = mc.level.getGameTime();
        float partialTick = mc.getFrameTime();
        ACTIVE.entrySet().removeIf(en -> now - en.getValue().lastUpdateTick > STALE_TICKS);
        refreshLocalBeam(mc);
        if (ACTIVE.isEmpty()) return;

        Camera cam = e.getCamera();
        Vec3 camPos = cam.getPosition();
        PoseStack stack = e.getPoseStack();
        stack.pushPose();
        stack.translate(-camPos.x, -camPos.y, -camPos.z);

        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(
                GlStateManager.SourceFactor.SRC_ALPHA,
                GlStateManager.DestFactor.ONE,
                GlStateManager.SourceFactor.ONE,
                GlStateManager.DestFactor.ZERO);
        RenderSystem.setShader(GameRenderer::getPositionColorShader);

        double smoothTime = now + partialTick;
        float pulse = 0.94F + 0.11F * (float) Math.sin(smoothTime * PULSE_RATE);

        var bb = Tesselator.getInstance().getBuilder();
        bb.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        var matrix = stack.last().pose();
        for (BeamState s : ACTIVE.values()) {
            BeamGeometry g = resolveBeamGeometry(s, mc, partialTick);
            addBeam(bb, matrix, g.origin, g.endpoint, camPos, pulse, smoothTime, s.ehv);
            addEndpointGlow(bb, matrix, g.endpoint, camPos, pulse, smoothTime, s.ehv);
            if (now - s.lastArcTick >= ARC_INTERVAL_TICKS) {
                s.lastArcTick = now;
                spawnCrackleArcs(mc, g, s.ehv);
            }
        }
        var built = bb.endOrDiscardIfEmpty();
        if (built != null) {
            BufferUploader.drawWithShader(built);
        }

        RenderSystem.disableBlend();
        RenderSystem.defaultBlendFunc();
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        stack.popPose();
    }

    private static void refreshLocalBeam(Minecraft mc) {
        if (!localFiring || mc.player == null || mc.level == null) return;
        ItemStack stack = mc.player.getMainHandItem();
        if (!ElectromagneticRailgunItem.active(stack) || mc.screen != null || !ACTIVE.containsKey(mc.player.getUUID())) {
            setLocalFiring(false);
        }
    }

    private static void addBeam(BufferBuilder bb, org.joml.Matrix4f matrix,
                                Vec3 origin, Vec3 endpoint, Vec3 camPos,
                                float pulse, double smoothTime, boolean ehv) {
        double ax = endpoint.x - origin.x;
        double ay = endpoint.y - origin.y;
        double az = endpoint.z - origin.z;
        double len = Math.sqrt(ax * ax + ay * ay + az * az);
        if (len < 1.0E-3D) return;
        double inv = 1.0D / len;
        double dx = ax * inv, dy = ay * inv, dz = az * inv;

        // Orthonormal basis perpendicular to beam axis
        double hx, hy, hz;
        if (Math.abs(dy) < 0.95D) { hx = 0.0D; hy = 1.0D; hz = 0.0D; }
        else                       { hx = 1.0D; hy = 0.0D; hz = 0.0D; }
        double e1x = dy * hz - dz * hy;
        double e1y = dz * hx - dx * hz;
        double e1z = dx * hy - dy * hx;
        double e1l = Math.sqrt(e1x * e1x + e1y * e1y + e1z * e1z);
        e1x /= e1l; e1y /= e1l; e1z /= e1l;
        double e2x = dy * e1z - dz * e1y;
        double e2y = dz * e1x - dx * e1z;
        double e2z = dx * e1y - dy * e1x;

        // Layer palettes (HV = Electric Ice Cyan; EHV = Overload Plasma Magenta-Rose)
        float outerR = ehv ? 1.00F : 0.14F, outerG = ehv ? 0.18F : 0.56F, outerB = ehv ? 0.56F : 1.00F;
        float midR   = ehv ? 1.00F : 0.44F, midG   = ehv ? 0.48F : 0.88F, midB   = ehv ? 0.78F : 1.00F;
        float coreR  = ehv ? 1.00F : 0.94F, coreG  = ehv ? 0.90F : 0.99F, coreB  = ehv ? 0.96F : 1.00F;

        double cO = Math.cos(smoothTime * SPIN_OUTER), sO = Math.sin(smoothTime * SPIN_OUTER);
        double cM = Math.cos(smoothTime * SPIN_MID),   sM = Math.sin(smoothTime * SPIN_MID);
        double cC = Math.cos(smoothTime * SPIN_CORE),  sC = Math.sin(smoothTime * SPIN_CORE);

        double oUx = e1x * cO + e2x * sO, oUy = e1y * cO + e2y * sO, oUz = e1z * cO + e2z * sO;
        double oVx = -e1x * sO + e2x * cO, oVy = -e1y * sO + e2y * cO, oVz = -e1z * sO + e2z * cO;
        double mUx = e1x * cM + e2x * sM, mUy = e1y * cM + e2y * sM, mUz = e1z * cM + e2z * sM;
        double mVx = -e1x * sM + e2x * cM, mVy = -e1y * sM + e2y * cM, mVz = -e1z * sM + e2z * cM;
        double cUx = e1x * cC + e2x * sC, cUy = e1y * cC + e2y * sC, cUz = e1z * cC + e2z * sC;
        double cVx = -e1x * sC + e2x * cC, cVy = -e1y * sC + e2y * cC, cVz = -e1z * sC + e2z * cC;

        double ox = origin.x, oy = origin.y, oz = origin.z;

        // 1. Coaxial smooth octagonal plasma beam tubes with energy flow waves
        for (int i = 0; i < BEAM_SEGMENTS; i++) {
            float t0 = i / (float) BEAM_SEGMENTS;
            float t1 = (i + 1) / (float) BEAM_SEGMENTS;
            double afx = ox + ax * t0, afy = oy + ay * t0, afz = oz + az * t0;
            double atx = ox + ax * t1, aty = oy + ay * t1, atz = oz + az * t1;

            float wave0 = 0.08F * (float) Math.sin(t0 * 14.0F - smoothTime * 0.65D);
            float wave1 = 0.08F * (float) Math.sin(t1 * 14.0F - smoothTime * 0.65D);
            float taper0 = (1.0F - 0.18F * t0) * (1.0F + wave0);
            float taper1 = (1.0F - 0.18F * t1) * (1.0F + wave1);
            float flow0 = 0.58F + 0.42F * (float) Math.sin(t0 * 11.0F - smoothTime * FLOW_RATE);
            float flow1 = 0.58F + 0.42F * (float) Math.sin(t1 * 11.0F - smoothTime * FLOW_RATE);
            float a0 = pulse * flow0;
            float a1 = pulse * flow1;

            addTubeSegment(bb, matrix, afx, afy, afz, atx, aty, atz,
                    oUx, oUy, oUz, oVx, oVy, oVz,
                    OUTER_RADIUS * taper0, OUTER_RADIUS * taper1,
                    outerR, outerG, outerB, 0.14F * a0, 0.14F * a1);
            addTubeSegment(bb, matrix, afx, afy, afz, atx, aty, atz,
                    mUx, mUy, mUz, mVx, mVy, mVz,
                    MID_RADIUS * taper0, MID_RADIUS * taper1,
                    midR, midG, midB, 0.34F * a0, 0.34F * a1);
            addTubeSegment(bb, matrix, afx, afy, afz, atx, aty, atz,
                    cUx, cUy, cUz, cVx, cVy, cVz,
                    CORE_RADIUS * taper0, CORE_RADIUS * taper1,
                    coreR, coreG, coreB,
                    Math.min(1.0F, 0.86F * a0), Math.min(1.0F, 0.86F * a1));
        }

        // 2. Dual counter-winding helical plasma ribbons spiraling along the beam
        addHelixRibbons(bb, matrix, ox, oy, oz, ax, ay, az, len,
                e1x, e1y, e1z, e2x, e2y, e2z, camPos,
                smoothTime, pulse, midR, midG, midB, coreR, coreG, coreB);

        // 3. Traveling electromagnetic pulse rings shooting down the beam axis
        addBeamPulseRings(bb, matrix, ox, oy, oz, dx, dy, dz, len,
                e1x, e1y, e1z, e2x, e2y, e2z,
                smoothTime, pulse, outerR, outerG, outerB, coreR, coreG, coreB);

        // 4. Muzzle barrel surge flare & accelerator collar rings
        addMuzzleFlare(bb, matrix, ox, oy, oz, dx, dy, dz,
                e1x, e1y, e1z, e2x, e2y, e2z, camPos,
                smoothTime, pulse, outerR, outerG, outerB, midR, midG, midB);
    }

    private static void addHelixRibbons(BufferBuilder bb, org.joml.Matrix4f matrix,
                                        double ox, double oy, double oz,
                                        double ax, double ay, double az, double len,
                                        double e1x, double e1y, double e1z,
                                        double e2x, double e2y, double e2z,
                                        Vec3 camPos, double smoothTime, float pulse,
                                        float midR, float midG, float midB,
                                        float coreR, float coreG, float coreB) {
        int steps = Math.max(12, Math.min(44, (int) (len * 1.4D)));
        double turns = Math.max(1.5D, len * 0.28D);
        double phaseShift = smoothTime * 0.55D;

        for (int strand = 0; strand < 2; strand++) {
            double strandOffset = strand * Math.PI;
            double dirSign = strand == 0 ? 1.0D : -1.0D;
            double prevX = 0, prevY = 0, prevZ = 0;
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps;
                double envelope = Math.sin(t * Math.PI);
                double helixRadius = (0.145D + 0.055D * envelope) * (1.0D - 0.16D * t);
                double angle = dirSign * (t * turns * Math.PI * 2.0D - phaseShift) + strandOffset;
                double cos = Math.cos(angle), sin = Math.sin(angle);
                double px = ox + ax * t + (e1x * cos + e2x * sin) * helixRadius;
                double py = oy + ay * t + (e1y * cos + e2y * sin) * helixRadius;
                double pz = oz + az * t + (e1z * cos + e2z * sin) * helixRadius;
                if (i > 0) {
                    float a = 0.42F * pulse * (float) (0.35D + 0.65D * envelope);
                    emitBillboardSegment(bb, matrix, prevX, prevY, prevZ, px, py, pz, camPos,
                            0.044F, midR, midG, midB, a);
                    emitBillboardSegment(bb, matrix, prevX, prevY, prevZ, px, py, pz, camPos,
                            0.017F, coreR, coreG, coreB, Math.min(1.0F, a * 1.45F));
                }
                prevX = px; prevY = py; prevZ = pz;
            }
        }
    }

    private static void addBeamPulseRings(BufferBuilder bb, org.joml.Matrix4f matrix,
                                          double ox, double oy, double oz,
                                          double dx, double dy, double dz, double len,
                                          double e1x, double e1y, double e1z,
                                          double e2x, double e2y, double e2z,
                                          double smoothTime, float pulse,
                                          float ringR, float ringG, float ringB,
                                          float coreR, float coreG, float coreB) {
        if (len < 1.5D) return;
        int ringCount = Math.max(2, Math.min(5, (int) (len / 5.5D) + 1));
        double speed = 0.055D;
        for (int i = 0; i < ringCount; i++) {
            double u = (smoothTime * speed + i / (double) ringCount) % 1.0D;
            double dist = 0.6D + u * (len - 0.8D);
            if (dist >= len) continue;
            double cx = ox + dx * dist;
            double cy = oy + dy * dist;
            double cz = oz + dz * dist;
            float fade = (float) Math.sin(u * Math.PI) * pulse;
            float outerRad = 0.24F + 0.16F * (float) u;
            float innerRad = outerRad * 0.72F;
            emitAxisRing(bb, matrix, cx, cy, cz, e1x, e1y, e1z, e2x, e2y, e2z,
                    innerRad, outerRad,
                    coreR, coreG, coreB, 0.58F * fade,
                    ringR, ringG, ringB, 0.12F * fade, 16);
        }
    }

    private static void addMuzzleFlare(BufferBuilder bb, org.joml.Matrix4f matrix,
                                       double ox, double oy, double oz,
                                       double dx, double dy, double dz,
                                       double e1x, double e1y, double e1z,
                                       double e2x, double e2y, double e2z,
                                       Vec3 camPos, double smoothTime, float pulse,
                                       float outerR, float outerG, float outerB,
                                       float midR, float midG, float midB) {
        // Two tight electromagnetic collar rings just ahead of the barrel opening
        double spinA = smoothTime * 0.42D;
        double cosA = Math.cos(spinA), sinA = Math.sin(spinA);
        double u1x = e1x * cosA + e2x * sinA, u1y = e1y * cosA + e2y * sinA, u1z = e1z * cosA + e2z * sinA;
        double v1x = -e1x * sinA + e2x * cosA, v1y = -e1y * sinA + e2y * cosA, v1z = -e1z * sinA + e2z * cosA;

        emitAxisRing(bb, matrix, ox + dx * 0.08D, oy + dy * 0.08D, oz + dz * 0.08D,
                u1x, u1y, u1z, v1x, v1y, v1z,
                0.14F * pulse, 0.24F * pulse,
                1.00F, 0.96F, 1.00F, 0.62F * pulse,
                outerR, outerG, outerB, 0.08F * pulse, 16);
        emitAxisRing(bb, matrix, ox + dx * 0.30D, oy + dy * 0.30D, oz + dz * 0.30D,
                u1x, u1y, u1z, v1x, v1y, v1z,
                0.20F * pulse, 0.29F * pulse,
                midR, midG, midB, 0.46F * pulse,
                outerR, outerG, outerB, 0.04F * pulse, 16);

        // Compact bright muzzle bloom billboard
        emitStarburstBillboard(bb, matrix, ox, oy, oz, camPos,
                0.30F * pulse, smoothTime * 0.35D,
                outerR, outerG, outerB, midR, midG, midB, 0.55F * pulse);
    }

    private static void addEndpointGlow(BufferBuilder bb, org.joml.Matrix4f matrix, Vec3 center,
                                        Vec3 cameraPos, float pulse, double smoothTime, boolean ehv) {
        float outerR = ehv ? 1.00F : 0.24F, outerG = ehv ? 0.24F : 0.72F, outerB = ehv ? 0.62F : 1.00F;
        float midR   = ehv ? 1.00F : 0.62F, midG   = ehv ? 0.64F : 0.94F, midB   = ehv ? 0.86F : 1.00F;
        emitStarburstBillboard(bb, matrix, center.x, center.y, center.z, cameraPos,
                0.78F * pulse, -smoothTime * 0.28D,
                outerR, outerG, outerB, midR, midG, midB, 0.95F * pulse);
    }

    private static void emitStarburstBillboard(BufferBuilder bb, org.joml.Matrix4f matrix,
                                               double cx, double cy, double cz, Vec3 cameraPos,
                                               float radius, double spinRad,
                                               float outerR, float outerG, float outerB,
                                               float midR, float midG, float midB, float intensity) {
        double tcx = cameraPos.x - cx;
        double tcy = cameraPos.y - cy;
        double tcz = cameraPos.z - cz;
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

        // Soft wide outer bloom octagon (center bright -> rim zero)
        emitRadialDisc(bb, matrix, cx, cy, cz, rx, ry, rz, ux, uy, uz,
                radius, outerR, outerG, outerB, 0.34F * intensity, 12);
        emitRadialDisc(bb, matrix, cx, cy, cz, rx, ry, rz, ux, uy, uz,
                radius * 0.56F, midR, midG, midB, 0.62F * intensity, 12);
        emitRadialDisc(bb, matrix, cx, cy, cz, rx, ry, rz, ux, uy, uz,
                radius * 0.28F, 1.00F, 1.00F, 1.00F, Math.min(1.0F, 0.96F * intensity), 10);

        // 4 spinning flare blades (crossed anisotropic lens glare)
        double cosS = Math.cos(spinRad), sinS = Math.sin(spinRad);
        double b1x = rx * cosS + ux * sinS, b1y = ry * cosS + uy * sinS, b1z = rz * cosS + uz * sinS;
        double b2x = -rx * sinS + ux * cosS, b2y = -ry * sinS + uy * cosS, b2z = -rz * sinS + uz * cosS;
        emitFlareBlade(bb, matrix, cx, cy, cz, b1x, b1y, b1z, b2x, b2y, b2z,
                radius * 1.25F, radius * 0.09F, midR, midG, midB, 0.55F * intensity);
        emitFlareBlade(bb, matrix, cx, cy, cz, b2x, b2y, b2z, b1x, b1y, b1z,
                radius * 1.25F, radius * 0.09F, midR, midG, midB, 0.55F * intensity);
    }

    private static void emitRadialDisc(BufferBuilder bb, org.joml.Matrix4f matrix,
                                       double cx, double cy, double cz,
                                       double rx, double ry, double rz,
                                       double ux, double uy, double uz,
                                       float radius, float r, float g, float b, float centerA, int segs) {
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2.0D;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0D;
            double c0 = Math.cos(a0) * radius, s0 = Math.sin(a0) * radius;
            double c1 = Math.cos(a1) * radius, s1 = Math.sin(a1) * radius;
            double p0x = cx + rx * c0 + ux * s0, p0y = cy + ry * c0 + uy * s0, p0z = cz + rz * c0 + uz * s0;
            double p1x = cx + rx * c1 + ux * s1, p1y = cy + ry * c1 + uy * s1, p1z = cz + rz * c1 + uz * s1;
            // Degenerate quad acting as feathered triangle fan slice
            bb.vertex(matrix, (float) cx, (float) cy, (float) cz).color(r, g, b, centerA).endVertex();
            bb.vertex(matrix, (float) cx, (float) cy, (float) cz).color(r, g, b, centerA).endVertex();
            bb.vertex(matrix, (float) p1x, (float) p1y, (float) p1z).color(r, g, b, 0.0F).endVertex();
            bb.vertex(matrix, (float) p0x, (float) p0y, (float) p0z).color(r, g, b, 0.0F).endVertex();
        }
    }

    private static void emitFlareBlade(BufferBuilder bb, org.joml.Matrix4f matrix,
                                       double cx, double cy, double cz,
                                       double lx, double ly, double lz,
                                       double wx, double wy, double wz,
                                       float halfLen, float halfWidth,
                                       float r, float g, float b, float alpha) {
        // Two diamond halves from center -> tips, fading cleanly to 0 at tips
        double tipPx = cx + lx * halfLen, tipPy = cy + ly * halfLen, tipPz = cz + lz * halfLen;
        double tipNx = cx - lx * halfLen, tipNy = cy - ly * halfLen, tipNz = cz - lz * halfLen;
        double sidePx = cx + wx * halfWidth, sidePy = cy + wy * halfWidth, sidePz = cz + wz * halfWidth;
        double sideNx = cx - wx * halfWidth, sideNy = cy - wy * halfWidth, sideNz = cz - wz * halfWidth;

        bb.vertex(matrix, (float) sidePx, (float) sidePy, (float) sidePz).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) sideNx, (float) sideNy, (float) sideNz).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) tipPx, (float) tipPy, (float) tipPz).color(r, g, b, 0.0F).endVertex();
        bb.vertex(matrix, (float) tipPx, (float) tipPy, (float) tipPz).color(r, g, b, 0.0F).endVertex();

        bb.vertex(matrix, (float) sideNx, (float) sideNy, (float) sideNz).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) sidePx, (float) sidePy, (float) sidePz).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) tipNx, (float) tipNy, (float) tipNz).color(r, g, b, 0.0F).endVertex();
        bb.vertex(matrix, (float) tipNx, (float) tipNy, (float) tipNz).color(r, g, b, 0.0F).endVertex();
    }

    private static void addTubeSegment(BufferBuilder bb, org.joml.Matrix4f matrix,
                                       double fx, double fy, double fz,
                                       double tx, double ty, double tz,
                                       double uX, double uY, double uZ,
                                       double vX, double vY, double vZ,
                                       float radiusFrom, float radiusTo,
                                       float r, float g, float b,
                                       float aFrom, float aTo) {
        for (int i = 0; i < TUBE_SIDES; i++) {
            float c0 = UNIT_COS[i], s0 = UNIT_SIN[i];
            float c1 = UNIT_COS[i + 1], s1 = UNIT_SIN[i + 1];

            double d0x = uX * c0 + vX * s0, d0y = uY * c0 + vY * s0, d0z = uZ * c0 + vZ * s0;
            double d1x = uX * c1 + vX * s1, d1y = uY * c1 + vY * s1, d1z = uZ * c1 + vZ * s1;

            bb.vertex(matrix, (float) (fx + d0x * radiusFrom), (float) (fy + d0y * radiusFrom), (float) (fz + d0z * radiusFrom))
                    .color(r, g, b, aFrom).endVertex();
            bb.vertex(matrix, (float) (fx + d1x * radiusFrom), (float) (fy + d1y * radiusFrom), (float) (fz + d1z * radiusFrom))
                    .color(r, g, b, aFrom).endVertex();
            bb.vertex(matrix, (float) (tx + d1x * radiusTo), (float) (ty + d1y * radiusTo), (float) (tz + d1z * radiusTo))
                    .color(r, g, b, aTo).endVertex();
            bb.vertex(matrix, (float) (tx + d0x * radiusTo), (float) (ty + d0y * radiusTo), (float) (tz + d0z * radiusTo))
                    .color(r, g, b, aTo).endVertex();
        }
    }

    private static void emitAxisRing(BufferBuilder bb, org.joml.Matrix4f matrix,
                                     double cx, double cy, double cz,
                                     double uX, double uY, double uZ,
                                     double vX, double vY, double vZ,
                                     float innerR, float outerR,
                                     float ir, float ig, float ib, float ia,
                                     float or, float og, float ob, float oa,
                                     int segs) {
        for (int i = 0; i < segs; i++) {
            double a0 = (i / (double) segs) * Math.PI * 2.0D;
            double a1 = ((i + 1) / (double) segs) * Math.PI * 2.0D;
            double c0 = Math.cos(a0), s0 = Math.sin(a0);
            double c1 = Math.cos(a1), s1 = Math.sin(a1);
            double d0x = uX * c0 + vX * s0, d0y = uY * c0 + vY * s0, d0z = uZ * c0 + vZ * s0;
            double d1x = uX * c1 + vX * s1, d1y = uY * c1 + vY * s1, d1z = uZ * c1 + vZ * s1;

            bb.vertex(matrix, (float) (cx + d0x * innerR), (float) (cy + d0y * innerR), (float) (cz + d0z * innerR))
                    .color(ir, ig, ib, ia).endVertex();
            bb.vertex(matrix, (float) (cx + d1x * innerR), (float) (cy + d1y * innerR), (float) (cz + d1z * innerR))
                    .color(ir, ig, ib, ia).endVertex();
            bb.vertex(matrix, (float) (cx + d1x * outerR), (float) (cy + d1y * outerR), (float) (cz + d1z * outerR))
                    .color(or, og, ob, oa).endVertex();
            bb.vertex(matrix, (float) (cx + d0x * outerR), (float) (cy + d0y * outerR), (float) (cz + d0z * outerR))
                    .color(or, og, ob, oa).endVertex();
        }
    }

    private static void emitBillboardSegment(BufferBuilder bb, org.joml.Matrix4f matrix,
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

        bb.vertex(matrix, (float) (ax + sx), (float) (ay + sy), (float) (az + sz)).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) (ax - sx), (float) (ay - sy), (float) (az - sz)).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) (bx - sx), (float) (by - sy), (float) (bz - sz)).color(r, g, b, alpha).endVertex();
        bb.vertex(matrix, (float) (bx + sx), (float) (by + sy), (float) (bz + sz)).color(r, g, b, alpha).endVertex();
    }

    private static void spawnCrackleArcs(Minecraft mc, BeamGeometry g, boolean ehv) {
        Vec3 axis = g.endpoint.subtract(g.origin);
        double len = axis.length();
        if (len < 1.0D) return;
        int n = 1 + mc.level.random.nextInt(2);
        for (int i = 0; i < n; i++) {
            double t = 0.08D + mc.level.random.nextDouble() * 0.86D;
            Vec3 fromArc = g.origin.add(axis.scale(t));
            Vec3 randDir = new Vec3(
                    mc.level.random.nextDouble() - 0.5D,
                    mc.level.random.nextDouble() - 0.5D,
                    mc.level.random.nextDouble() - 0.5D);
            if (randDir.lengthSqr() < 1.0E-6D) continue;
            randDir = randDir.normalize().scale(0.45D + mc.level.random.nextDouble() * 0.85D);
            Vec3 toArc = fromArc.add(randDir);
            int lifetime = 7 + mc.level.random.nextInt(5);
            if (ehv) {
                RailgunArcRenderer.spawnImpactSpark(fromArc, toArc, lifetime);
            } else {
                RailgunArcRenderer.spawnBeamSpark(fromArc, toArc, lifetime);
            }
        }
    }
}
