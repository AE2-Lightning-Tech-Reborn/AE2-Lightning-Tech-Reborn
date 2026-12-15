package com.moakiee.ae2lt.client.railgun;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;

import com.moakiee.ae2lt.AE2LightningTech;

/**
 * Client-side volumetric electric arc &amp; hypervelocity railgun shot renderer.
 *
 * <p>Features frame-rate-independent smooth game-time lifetimes, natural forked
 * lightning sub-branches, tapered multi-layer plasma glow, and dedicated charged
 * railgun shots with coaxial 8-sided plasma tubes, dual helical coils, muzzle
 * blast flash, and expanding supersonic Mach shock rings.
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class RailgunArcRenderer {

    /** Above the railgun's supported range, an arc is malformed rather than useful FX. */
    private static final double MAX_ARC_SPAN = 512.0D;
    /** Preserves full detail at the maximum supported 256-block range (about 307 segments). */
    private static final int MAX_SEGMENTS = 384;
    private static final int MAX_ACTIVE_ARCS = 512;
    private static final int MAX_ACTIVE_SHOTS = 32;
    private static final int SHOT_TUBE_SIDES = 8;
    private static final float[] UNIT_COS = new float[SHOT_TUBE_SIDES + 1];
    private static final float[] UNIT_SIN = new float[SHOT_TUBE_SIDES + 1];

    static {
        for (int i = 0; i <= SHOT_TUBE_SIDES; i++) {
            double a = (i / (double) SHOT_TUBE_SIDES) * Math.PI * 2.0D;
            UNIT_COS[i] = (float) Math.cos(a);
            UNIT_SIN[i] = (float) Math.sin(a);
        }
    }

    /** A single live forked electric arc instance. */
    public static final class Arc {
        final List<Vec3> points;
        final List<List<Vec3>> forks;
        final double totalLifetime;
        double spawnTime;
        final float flickerSeed;
        final float coreR, coreG, coreB;
        final float glowR, glowG, glowB;
        final float coreWidth;
        final float glowWidth;

        Arc(List<Vec3> points, List<List<Vec3>> forks, double lifetime, double spawnTime,
            float flickerSeed,
            float coreR, float coreG, float coreB,
            float glowR, float glowG, float glowB,
            float coreWidth, float glowWidth) {
            this.points = points;
            this.forks = forks;
            this.totalLifetime = lifetime;
            this.spawnTime = spawnTime;
            this.flickerSeed = flickerSeed;
            this.coreR = coreR; this.coreG = coreG; this.coreB = coreB;
            this.glowR = glowR; this.glowG = glowG; this.glowB = glowB;
            this.coreWidth = coreWidth;
            this.glowWidth = glowWidth;
        }
    }

    /** A hypervelocity charged railgun shot (coaxial core + twin helices + Mach rings). */
    private static final class RailgunShot {
        final Vec3 origin;
        final Vec3 endpoint;
        final int tier;
        final boolean isMax;
        final double totalLifetime;
        double spawnTime;
        final float phaseSeed;

        RailgunShot(Vec3 origin, Vec3 endpoint, int tier, boolean isMax,
                    double lifetime, double spawnTime, float phaseSeed) {
            this.origin = origin;
            this.endpoint = endpoint;
            this.tier = tier;
            this.isMax = isMax;
            this.totalLifetime = lifetime;
            this.spawnTime = spawnTime;
            this.phaseSeed = phaseSeed;
        }
    }

    // Render-thread-only: packet handlers route via ctx.enqueueWork to the client thread.
    private static final List<Arc> ACTIVE = new ArrayList<>();
    private static final List<RailgunShot> ACTIVE_SHOTS = new ArrayList<>();
    private static final Random RAND = new Random();

    private RailgunArcRenderer() {}

    /**
     * Spawn an arc from {@code from} to {@code to} that lives for {@code lifetime}
     * ticks.
     */
    public static void spawnPlasma(Vec3 from, Vec3 to, int segments, float spread, int lifetime) {
        spawn(from, to, segments, spread, lifetime,
                1.00F, 0.86F, 0.94F,   // hot white-pink core
                1.00F, 0.24F, 0.62F,   // wider neon pink-magenta glow
                0.055F, 0.19F);
    }

    /** Variant for the chain-lightning "branch" look (slightly thicker, more spread). */
    public static void spawnChain(Vec3 from, Vec3 to, int lifetime) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1.0E-3) return;
        int segments = Math.max(6, Math.min(28, (int) Math.round(len * 1.5D)));
        float spread = (float) Math.min(0.58D, 0.12D + len * 0.022D);
        spawnPlasma(from, to, segments, spread, lifetime);
    }

    /** Ordinary-beam chain arc using the High Voltage cyan-white palette. */
    public static void spawnHighVoltageChain(Vec3 from, Vec3 to, int lifetime) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        if (len < 1.0E-3) return;
        int segments = Math.max(6, Math.min(28, (int) Math.round(len * 1.5D)));
        float spread = (float) Math.min(0.55D, 0.10D + len * 0.02D);
        spawn(from, to, segments, spread, lifetime,
                0.95F, 1.00F, 1.00F,   // hot cyan-white HV core
                0.22F, 0.76F, 1.00F,   // blue-cyan HV glow
                0.052F, 0.18F);
    }

    /** Short crackling arc radiating from an explosion impact (warmer color). */
    public static void spawnImpactSpark(Vec3 from, Vec3 to, int lifetime) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        int segments = Math.max(4, Math.min(14, (int) Math.round(len * 2.5D)));
        float spread = (float) Math.min(0.38D, 0.07D + len * 0.045D);
        spawn(from, to, segments, spread, lifetime,
                1.00F, 0.88F, 0.94F,   // hot pale-pink core (electric snap)
                0.96F, 0.22F, 0.58F,   // deep neon pink glow
                0.042F, 0.15F);
    }

    /** Short crackling arc branching from the sustained beam (cyan-white beam palette). */
    public static void spawnBeamSpark(Vec3 from, Vec3 to, int lifetime) {
        Vec3 dir = to.subtract(from);
        double len = dir.length();
        int segments = Math.max(4, Math.min(14, (int) Math.round(len * 2.5D)));
        float spread = (float) Math.min(0.35D, 0.06D + len * 0.04D);
        spawn(from, to, segments, spread, lifetime,
                0.95F, 1.00F, 1.00F,   // hot cyan-white core
                0.42F, 0.86F, 1.00F,   // bright cyan glow
                0.040F, 0.14F);
    }

    /**
     * Spawn the headline charged hypervelocity railgun shot: blazing coaxial plasma
     * tube + twin counter-winding helical coils + supersonic Mach shock rings.
     */
    public static void spawnRailgunShot(Vec3 origin, Vec3 endpoint, int tier, boolean isMax, int lifetime) {
        if (!isRenderableSegment(origin, endpoint) || lifetime <= 0) {
            return;
        }
        if (origin.distanceToSqr(endpoint) < 1.0E-4D) {
            return;
        }
        int overflow = ACTIVE_SHOTS.size() - MAX_ACTIVE_SHOTS + 1;
        if (overflow > 0) {
            ACTIVE_SHOTS.subList(0, overflow).clear();
        }
        ACTIVE_SHOTS.add(new RailgunShot(
                origin, endpoint, Math.max(1, tier), isMax,
                lifetime, currentSmoothTime(), RAND.nextFloat() * 100.0F));
    }

    public static void spawn(Vec3 from, Vec3 to, int segments, float spread, int lifetime,
                             float coreR, float coreG, float coreB,
                             float glowR, float glowG, float glowB,
                             float coreWidth, float glowWidth) {
        if (!isRenderableSegment(from, to)
                || !Float.isFinite(spread) || spread < 0.0F
                || !Float.isFinite(coreWidth) || coreWidth <= 0.0F
                || !Float.isFinite(glowWidth) || glowWidth <= 0.0F
                || lifetime <= 0) {
            return;
        }
        segments = Math.max(2, Math.min(MAX_SEGMENTS, segments));
        Vec3 axis = to.subtract(from);
        double len = axis.length();
        if (len < 1.0E-3) return;
        Vec3 dir = axis.normalize();
        Vec3 perpA = Math.abs(dir.y) > 0.95D
                ? new Vec3(1.0D, 0.0D, 0.0D)
                : new Vec3(0.0D, 1.0D, 0.0D);
        Vec3 sideX = dir.cross(perpA).normalize();
        Vec3 sideY = dir.cross(sideX).normalize();

        List<Vec3> pts = new ArrayList<>(segments + 1);
        pts.add(from);
        for (int i = 1; i < segments; i++) {
            double t = i / (double) segments;
            double attenuation = 4.0D * t * (1.0D - t);
            double jx = (RAND.nextDouble() - 0.5D) * 2.0D * spread * attenuation;
            double jy = (RAND.nextDouble() - 0.5D) * 2.0D * spread * attenuation;
            Vec3 base = from.add(axis.scale(t));
            pts.add(base.add(sideX.scale(jx)).add(sideY.scale(jy)));
        }
        pts.add(to);

        // Generate 1–3 natural secondary lightning forks off interior vertices
        List<List<Vec3>> forks = buildForks(pts, dir, sideX, sideY, len, spread);

        int overflow = ACTIVE.size() - MAX_ACTIVE_ARCS + 1;
        if (overflow > 0) {
            ACTIVE.subList(0, overflow).clear();
        }
        ACTIVE.add(new Arc(pts, forks, lifetime, currentSmoothTime(),
                RAND.nextFloat() * 50.0F,
                coreR, coreG, coreB,
                glowR, glowG, glowB,
                coreWidth, glowWidth));
    }

    private static List<List<Vec3>> buildForks(List<Vec3> mainPts, Vec3 dir,
                                               Vec3 sideX, Vec3 sideY,
                                               double len, float spread) {
        if (mainPts.size() < 6 || len < 1.2D || spread < 0.04F) {
            return List.of();
        }
        int forkCount = Math.min(3, Math.max(1, (int) (len / 4.5D)));
        List<List<Vec3>> forks = new ArrayList<>(forkCount);
        int innerSpan = mainPts.size() - 2;
        for (int f = 0; f < forkCount; f++) {
            int idx = 1 + RAND.nextInt(Math.max(1, innerSpan));
            Vec3 start = mainPts.get(idx);
            double angle = RAND.nextDouble() * Math.PI * 2.0D;
            double outScale = 0.45D + RAND.nextDouble() * 0.55D;
            double fwdScale = 0.25D + RAND.nextDouble() * 0.55D;
            Vec3 forkDir = dir.scale(fwdScale)
                    .add(sideX.scale(Math.cos(angle) * outScale))
                    .add(sideY.scale(Math.sin(angle) * outScale));
            if (forkDir.lengthSqr() < 1.0E-6D) continue;
            forkDir = forkDir.normalize();
            double forkLen = Math.min(2.8D, Math.max(0.45D, len * (0.14D + RAND.nextDouble() * 0.16D)));
            int forkSegs = 3 + RAND.nextInt(3);

            Vec3 fPerp = Math.abs(forkDir.y) > 0.95D ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0);
            Vec3 fx = forkDir.cross(fPerp).normalize();
            Vec3 fy = forkDir.cross(fx).normalize();
            double forkSpread = Math.min(0.32D, spread * 0.72D);

            List<Vec3> fPts = new ArrayList<>(forkSegs + 1);
            fPts.add(start);
            for (int k = 1; k <= forkSegs; k++) {
                double kt = k / (double) forkSegs;
                double jx = (RAND.nextDouble() - 0.5D) * 2.0D * forkSpread * kt;
                double jy = (RAND.nextDouble() - 0.5D) * 2.0D * forkSpread * kt;
                fPts.add(start.add(forkDir.scale(forkLen * kt))
                        .add(fx.scale(jx)).add(fy.scale(jy)));
            }
            forks.add(fPts);
        }
        return forks;
    }

    public static void clear() {
        ACTIVE.clear();
        ACTIVE_SHOTS.clear();
    }

    private static double currentSmoothTime() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return 0.0D;
        return mc.level.getGameTime() + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
    }

    private record Frame(List<Arc> arcs, List<RailgunShot> shots, double time) {}
    private static final ContextKey<Frame> RENDER_ARCS = new ContextKey<>(
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "railgun_arcs"));

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event) {
        double now = event.getLevel().getGameTime()
                + event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        ACTIVE.removeIf(arc -> {
            if (now < arc.spawnTime) arc.spawnTime = now;
            return now - arc.spawnTime >= arc.totalLifetime;
        });
        ACTIVE_SHOTS.removeIf(shot -> {
            if (now < shot.spawnTime) shot.spawnTime = now;
            return now - shot.spawnTime >= shot.totalLifetime;
        });
        if (ACTIVE.isEmpty() && ACTIVE_SHOTS.isEmpty()) return;
        var arcs = new ArrayList<Arc>(ACTIVE.size());
        for (Arc arc : ACTIVE) {
            arcs.add(new Arc(arc.points, arc.forks, arc.totalLifetime, arc.spawnTime, arc.flickerSeed,
                    arc.coreR, arc.coreG, arc.coreB, arc.glowR, arc.glowG, arc.glowB,
                    arc.coreWidth, arc.glowWidth));
        }
        var shots = new ArrayList<RailgunShot>(ACTIVE_SHOTS.size());
        for (RailgunShot shot : ACTIVE_SHOTS) {
            shots.add(new RailgunShot(shot.origin, shot.endpoint, shot.tier, shot.isMax,
                    shot.totalLifetime, shot.spawnTime, shot.phaseSeed));
        }
        event.getRenderState().setRenderData(RENDER_ARCS,
                new Frame(List.copyOf(arcs), List.copyOf(shots), now));
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event) {
        Frame frame = event.getLevelRenderState().getRenderData(RENDER_ARCS);
        if (frame == null) return;
        Vec3 camPos = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack stack = event.getPoseStack();
        stack.pushPose();
        stack.translate(-camPos.x, -camPos.y, -camPos.z);
        event.getSubmitNodeCollector().submitCustomGeometry(stack, RenderTypes.lightning(),
                (pose, consumer) -> {
                    double now = frame.time();
                    for (RailgunShot shot : frame.shots()) {
                        float progress = (float) Math.clamp((now - shot.spawnTime) / shot.totalLifetime, 0.0D, 1.0D);
                        drawRailgunShot(consumer, pose.pose(), shot, camPos, progress, now);
                    }
                    for (Arc arc : frame.arcs()) {
                        float elapsed = (float) Math.max(0.0D, now - arc.spawnTime);
                        float lifeT = Math.max(0.0F, 1.0F - elapsed / (float) arc.totalLifetime);
                        float flicker = 0.88F + 0.12F * (float) Math.sin(now * 2.8D + arc.flickerSeed);
                        float alpha = (float) Math.pow(lifeT, 0.58D) * flicker;
                        drawArc(consumer, pose.pose(), arc, camPos, alpha, lifeT);
                    }
                });
        stack.popPose();
    }


    // ── Charged Hypervelocity Railgun Shot Rendering ──────────────────────────

    private static void drawRailgunShot(VertexConsumer bb, org.joml.Matrix4f matrix,
                                        RailgunShot shot, Vec3 camPos,
                                        float t, double now) {
        Vec3 from = shot.origin;
        Vec3 to = shot.endpoint;
        double ax = to.x - from.x, ay = to.y - from.y, az = to.z - from.z;
        double len = Math.sqrt(ax * ax + ay * ay + az * az);
        if (len < 1.0E-3D) return;
        double inv = 1.0D / len;
        double dx = ax * inv, dy = ay * inv, dz = az * inv;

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

        // Tier-scaled visual power: T1 bright rose-violet -> T2 EHV magenta -> T3 blazing gold-magenta
        float scale = shot.isMax ? 1.48F : 0.88F + shot.tier * 0.22F;
        float coreFade = (float) Math.pow(Math.max(0.0F, 1.0F - t), 1.35D);
        float glowFade = (float) Math.pow(Math.max(0.0F, 1.0F - t), 0.72D);
        float coreRadius = (0.095F * scale) * (1.0F - 0.65F * t);
        float midRadius  = (0.21F * scale) * (1.0F - 0.30F * t);
        float outerRadius = (0.42F * scale) * (0.95F + 0.45F * t);

        float outerR = 1.00F, outerG = shot.isMax ? 0.22F : 0.26F, outerB = shot.isMax ? 0.56F : 0.68F;
        float midR   = 1.00F, midG   = shot.isMax ? 0.56F : 0.50F, midB   = shot.isMax ? 0.80F : 0.86F;
        float coreR  = 1.00F, coreG  = shot.isMax ? 0.96F : 0.92F, coreB  = shot.isMax ? 0.92F : 0.98F;

        // 1. Coaxial 8-sided hypervelocity plasma tube (3 volumetric layers)
        addTube(bb, matrix, from.x, from.y, from.z, to.x, to.y, to.z,
                e1x, e1y, e1z, e2x, e2y, e2z,
                outerRadius, outerRadius * 0.82F,
                outerR, outerG, outerB, 0.26F * glowFade);
        addTube(bb, matrix, from.x, from.y, from.z, to.x, to.y, to.z,
                e1x, e1y, e1z, e2x, e2y, e2z,
                midRadius, midRadius * 0.86F,
                midR, midG, midB, 0.52F * glowFade);
        if (coreRadius > 0.008F) {
            addTube(bb, matrix, from.x, from.y, from.z, to.x, to.y, to.z,
                    e1x, e1y, e1z, e2x, e2y, e2z,
                    coreRadius, coreRadius * 0.85F,
                    coreR, coreG, coreB, Math.min(1.0F, 0.96F * coreFade));
        }

        // 2. Twin counter-winding helical plasma coils expanding & dissipating around the shot
        int helixSteps = Math.max(16, Math.min(72, (int) (len * 1.8D)));
        double turns = Math.max(2.0D, len * 0.34D);
        double expandRadius = (0.20D + 0.38D * t) * scale;
        double spinPhase = now * 0.28D + shot.phaseSeed;
        for (int strand = 0; strand < 2; strand++) {
            double dirSign = strand == 0 ? 1.0D : -1.0D;
            double offset = strand * Math.PI;
            double px0 = 0, py0 = 0, pz0 = 0;
            for (int i = 0; i <= helixSteps; i++) {
                double u = i / (double) helixSteps;
                double env = Math.sin(u * Math.PI);
                double rad = expandRadius * (0.45D + 0.55D * env);
                double ang = dirSign * (u * turns * Math.PI * 2.0D - spinPhase) + offset;
                double cos = Math.cos(ang), sin = Math.sin(ang);
                double px = from.x + ax * u + (e1x * cos + e2x * sin) * rad;
                double py = from.y + ay * u + (e1y * cos + e2y * sin) * rad;
                double pz = from.z + az * u + (e1z * cos + e2z * sin) * rad;
                if (i > 0) {
                    float a = 0.65F * glowFade * (float) (0.30D + 0.70D * env);
                    addSegmentBillboard(bb, matrix, new Vec3(px0, py0, pz0), new Vec3(px, py, pz),
                            camPos, 0.075F * scale * (1.0F - 0.35F * t),
                            outerR, outerG, outerB, a * 0.65F);
                    addSegmentBillboard(bb, matrix, new Vec3(px0, py0, pz0), new Vec3(px, py, pz),
                            camPos, 0.028F * scale * (1.0F - 0.45F * t),
                            coreR, coreG, coreB, Math.min(1.0F, a * 1.15F));
                }
                px0 = px; py0 = py; pz0 = pz;
            }
        }

        // 3. Spaced Supersonic Mach Shock Rings along the trajectory
        int ringCount = Math.max(2, Math.min(14, (int) (len / 3.8D) + 1));
        for (int i = 0; i < ringCount; i++) {
            double u = (i + 0.35D) / (double) ringCount;
            double dist = Math.min(len - 0.3D, 0.9D + u * (len - 1.2D));
            if (dist <= 0.2D) continue;
            // Rings closer to the muzzle start blooming slightly earlier than rings downrange
            float localT = Math.max(0.0F, Math.min(1.0F, (t - (float) (u * 0.14D)) / 0.86F));
            if (localT <= 0.0F) continue;
            float ringFade = (float) Math.pow(1.0F - localT, 0.95D);
            float ease = 1.0F - (1.0F - localT) * (1.0F - localT);
            float maxRingR = (0.58F + (i == 0 ? 0.30F : 0.0F)) * scale;
            float outerRRing = (0.18F + maxRingR * ease);
            float thickness = Math.max(0.03F, (0.16F * scale) * (1.0F - 0.55F * localT));
            float innerRRing = Math.max(0.02F, outerRRing - thickness);

            double cx = from.x + dx * dist;
            double cy = from.y + dy * dist;
            double cz = from.z + dz * dist;
            emitShockRing(bb, matrix, cx, cy, cz, e1x, e1y, e1z, e2x, e2y, e2z,
                    innerRRing, outerRRing,
                    coreR, coreG, coreB, 0.78F * ringFade,
                    outerR, outerG, outerB, 0.08F * ringFade, 20);
        }

        // 4. Muzzle recoil flash collar right at barrel origin (fast punchy burst)
        if (t < 0.45F) {
            float mT = t / 0.45F;
            float mFade = (1.0F - mT) * (1.0F - mT);
            float mRad = (0.28F + 0.72F * mT) * scale;
            emitShockRing(bb, matrix,
                    from.x + dx * 0.18D, from.y + dy * 0.18D, from.z + dz * 0.18D,
                    e1x, e1y, e1z, e2x, e2y, e2z,
                    mRad * 0.45F, mRad,
                    1.00F, 0.98F, 1.00F, 0.92F * mFade,
                    outerR, outerG, outerB, 0.05F * mFade, 20);
        }
    }

    private static void addTube(VertexConsumer bb, org.joml.Matrix4f matrix,
                                double fx, double fy, double fz,
                                double tx, double ty, double tz,
                                double uX, double uY, double uZ,
                                double vX, double vY, double vZ,
                                float rFrom, float rTo,
                                float r, float g, float b, float alpha) {
        for (int i = 0; i < SHOT_TUBE_SIDES; i++) {
            float c0 = UNIT_COS[i], s0 = UNIT_SIN[i];
            float c1 = UNIT_COS[i + 1], s1 = UNIT_SIN[i + 1];
            double d0x = uX * c0 + vX * s0, d0y = uY * c0 + vY * s0, d0z = uZ * c0 + vZ * s0;
            double d1x = uX * c1 + vX * s1, d1y = uY * c1 + vY * s1, d1z = uZ * c1 + vZ * s1;

            bb.addVertex(matrix, (float) (fx + d0x * rFrom), (float) (fy + d0y * rFrom), (float) (fz + d0z * rFrom))
                    .setColor(r, g, b, alpha);
            bb.addVertex(matrix, (float) (fx + d1x * rFrom), (float) (fy + d1y * rFrom), (float) (fz + d1z * rFrom))
                    .setColor(r, g, b, alpha);
            bb.addVertex(matrix, (float) (tx + d1x * rTo), (float) (ty + d1y * rTo), (float) (tz + d1z * rTo))
                    .setColor(r, g, b, alpha);
            bb.addVertex(matrix, (float) (tx + d0x * rTo), (float) (ty + d0y * rTo), (float) (tz + d0z * rTo))
                    .setColor(r, g, b, alpha);
        }
    }

    private static void emitShockRing(VertexConsumer bb, org.joml.Matrix4f matrix,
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

            bb.addVertex(matrix, (float) (cx + d0x * innerR), (float) (cy + d0y * innerR), (float) (cz + d0z * innerR))
                    .setColor(ir, ig, ib, ia);
            bb.addVertex(matrix, (float) (cx + d1x * innerR), (float) (cy + d1y * innerR), (float) (cz + d1z * innerR))
                    .setColor(ir, ig, ib, ia);
            bb.addVertex(matrix, (float) (cx + d1x * outerR), (float) (cy + d1y * outerR), (float) (cz + d1z * outerR))
                    .setColor(or, og, ob, oa);
            bb.addVertex(matrix, (float) (cx + d0x * outerR), (float) (cy + d0y * outerR), (float) (cz + d0z * outerR))
                    .setColor(or, og, ob, oa);
        }
    }

    // ── Forked Lightning Arc Rendering ────────────────────────────────────────

    private static void drawArc(VertexConsumer bb, org.joml.Matrix4f matrix, Arc arc,
                                Vec3 camPos, float alpha, float lifeT) {
        float widthScale = 0.72F + 0.38F * lifeT;
        drawPolyline(bb, matrix, arc.points, camPos,
                arc.coreR, arc.coreG, arc.coreB,
                arc.glowR, arc.glowG, arc.glowB,
                arc.coreWidth * widthScale, arc.glowWidth * widthScale,
                alpha, false);

        // Secondary forked branches (thinner, tapered cleanly to tips)
        for (List<Vec3> fork : arc.forks) {
            drawPolyline(bb, matrix, fork, camPos,
                    arc.coreR, arc.coreG, arc.coreB,
                    arc.glowR, arc.glowG, arc.glowB,
                    arc.coreWidth * 0.56F * widthScale, arc.glowWidth * 0.58F * widthScale,
                    alpha * 0.78F, true);
        }
    }

    private static void drawPolyline(VertexConsumer bb, org.joml.Matrix4f matrix,
                                     List<Vec3> pts, Vec3 camPos,
                                     float coreR, float coreG, float coreB,
                                     float glowR, float glowG, float glowB,
                                     float coreWidth, float glowWidth,
                                     float alpha, boolean taperToTip) {
        int segCount = pts.size() - 1;
        for (int i = 0; i < segCount; i++) {
            Vec3 a = pts.get(i);
            Vec3 b = pts.get(i + 1);
            float tMid = (i + 0.5F) / Math.max(1, segCount);
            float taper = taperToTip ? (1.0F - 0.72F * tMid) : (0.86F + 0.24F * (float) Math.sin(tMid * Math.PI));
            float gw = glowWidth * taper;
            float cw = coreWidth * taper;

            // Wide soft atmospheric outer bloom
            addSegmentBillboard(bb, matrix, a, b, camPos, gw * 1.45F,
                    glowR, glowG, glowB, 0.22F * alpha);
            // Primary saturated plasma halo
            addSegmentBillboard(bb, matrix, a, b, camPos, gw * 0.88F,
                    glowR, glowG, glowB, 0.48F * alpha);
            // Mid blended plasma sheath
            addSegmentBillboard(bb, matrix, a, b, camPos, gw * 0.46F,
                    (glowR + coreR) * 0.5F,
                    (glowG + coreG) * 0.5F,
                    (glowB + coreB) * 0.5F,
                    0.72F * alpha);
            // Blazing hot core filament
            addSegmentBillboard(bb, matrix, a, b, camPos, cw,
                    coreR, coreG, coreB, Math.min(1.0F, 0.98F * alpha));
        }
    }

    private static void addSegmentBillboard(VertexConsumer bb, org.joml.Matrix4f matrix,
                                            Vec3 a, Vec3 b, Vec3 camPos, float width,
                                            float r, float g, float bCol, float alpha) {
        if (!isRenderableSegment(a, b)
                || !isFinite(camPos)
                || !Float.isFinite(width) || width <= 0.0F
                || !Float.isFinite(r) || !Float.isFinite(g) || !Float.isFinite(bCol)
                || !Float.isFinite(alpha)) {
            return;
        }
        Vec3 axis = b.subtract(a);
        double axisLengthSqr = axis.lengthSqr();
        if (!Double.isFinite(axisLengthSqr) || axisLengthSqr < 1.0E-9D) return;
        Vec3 dir = axis.normalize();
        Vec3 mid = a.add(b).scale(0.5D);
        Vec3 toCam = camPos.subtract(mid);
        Vec3 side = dir.cross(toCam);
        double sideLengthSqr = side.lengthSqr();
        if (!Double.isFinite(sideLengthSqr) || sideLengthSqr < 1.0E-9D) {
            side = dir.cross(new Vec3(0.0D, 1.0D, 0.0D));
            sideLengthSqr = side.lengthSqr();
            if (!Double.isFinite(sideLengthSqr) || sideLengthSqr < 1.0E-9D) {
                side = dir.cross(new Vec3(1.0D, 0.0D, 0.0D));
            }
        }
        side = side.normalize().scale(width);
        if (!isFinite(side)) return;
        Vec3 a1 = a.add(side);
        Vec3 a2 = a.subtract(side);
        Vec3 b1 = b.add(side);
        Vec3 b2 = b.subtract(side);
        bb.addVertex(matrix, (float) a1.x, (float) a1.y, (float) a1.z).setColor(r, g, bCol, alpha);
        bb.addVertex(matrix, (float) a2.x, (float) a2.y, (float) a2.z).setColor(r, g, bCol, alpha);
        bb.addVertex(matrix, (float) b2.x, (float) b2.y, (float) b2.z).setColor(r, g, bCol, alpha);
        bb.addVertex(matrix, (float) b1.x, (float) b1.y, (float) b1.z).setColor(r, g, bCol, alpha);
    }

    static boolean isRenderableSegment(Vec3 from, Vec3 to) {
        if (!isFinite(from) || !isFinite(to)) return false;
        double lengthSqr = from.distanceToSqr(to);
        return Double.isFinite(lengthSqr) && lengthSqr <= MAX_ARC_SPAN * MAX_ARC_SPAN;
    }

    static boolean isFinite(Vec3 value) {
        return value != null
                && Double.isFinite(value.x)
                && Double.isFinite(value.y)
                && Double.isFinite(value.z);
    }
}
