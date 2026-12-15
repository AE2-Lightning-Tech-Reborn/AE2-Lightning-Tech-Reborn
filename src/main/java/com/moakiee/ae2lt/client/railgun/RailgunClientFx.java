package com.moakiee.ae2lt.client.railgun;

import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import com.moakiee.ae2lt.network.railgun.RailgunFirePacket;
import com.moakiee.ae2lt.registry.ModSounds;

/**
 * Plays charged-fire client effects:
 *  - hypervelocity coaxial railgun shot + helical plasma coils + Mach shock rings
 *  - forked electric arcs along each chain segment (via {@link RailgunArcRenderer})
 *  - volumetric impact shockwave + 3D plasma dome + discharge pillar + starburst
 *  - radial mini-bolts crackling outward from the impact
 *  - layered vanilla particles (FLASH, ELECTRIC_SPARK, LARGE_SMOKE) for grit
 *  - tier-scaled thunder sound
 */
public final class RailgunClientFx {

    private RailgunClientFx() {}

    public static void playCharged(RailgunFirePacket p) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        Vec3 hit = p.firstHit();
        if (!RailgunArcRenderer.isRenderableSegment(p.from(), hit)) return;
        boolean isMax = p.isMax();
        int tier = Math.max(1, p.tier());

        float partialTick = RailgunVisuals.currentPartialTick();
        Player shooter = mc.level.getPlayerByUUID(p.shooterId());
        Vec3 plasmaOrigin = shooter == null
                ? p.from()
                : RailgunVisuals.computeBarrelOrigin(shooter, partialTick);
        Vec3 plasmaEnd = shooter == null
                ? hit
                : RailgunVisuals.computeBarrelEndpoint(shooter, plasmaOrigin, p.from(), hit, partialTick);

        // 1. Volumetric impact burst: dual ground shockwave + 3D plasma dome + pillar + starburst
        float radius = p.impactRadius();
        if (radius > 0.0F) {
            int waveLife = isMax ? 34 : 20 + tier * 4;
            RailgunShockwaveRenderer.spawn(hit, radius, waveLife, tier, isMax);
            // Faster inner secondary ground ring for a layered "double pop" shock feel
            RailgunShockwaveRenderer.spawn(hit, radius * 0.54F, Math.max(14, waveLife - 8));
        }

        // 2. Chain arcs — forked lightning along each (from -> to) pair
        var path = p.chainPath();
        for (int i = 0; i + 1 < path.size(); i += 2) {
            Vec3 a = path.get(i);
            Vec3 b = path.get(i + 1);
            int chainLife = isMax ? 22 : 16;
            RailgunArcRenderer.spawnChain(a, b, chainLife);
            for (int s = 0; s < 4; s++) {
                mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK, b.x, b.y, b.z,
                        (mc.level.getRandom().nextDouble() - 0.5) * 0.4,
                        (mc.level.getRandom().nextDouble() - 0.5) * 0.4,
                        (mc.level.getRandom().nextDouble() - 0.5) * 0.4);
            }
        }

        // 3. Headline hypervelocity railgun shot: coaxial beam + twin helices + Mach shock rings
        int shotLife = isMax ? 28 : 18 + tier * 3;
        RailgunArcRenderer.spawnRailgunShot(plasmaOrigin, plasmaEnd, tier, isMax, shotLife);
        // Companion jagged plasma arc crackling around the main hypervelocity trajectory
        RailgunArcRenderer.spawnPlasma(plasmaOrigin, plasmaEnd,
                Math.max(10, (int) Math.round(plasmaOrigin.distanceTo(plasmaEnd) * 1.2D)),
                isMax ? 0.34F : 0.20F,
                isMax ? 22 : 16);

        // 4. Radial mini-bolts crackling outward from the impact
        if (radius > 0.0F) {
            int bolts = isMax ? 18 : 8 + tier * 2;
            var rng = mc.level.getRandom();
            for (int i = 0; i < bolts; i++) {
                double yaw = rng.nextDouble() * Math.PI * 2.0D;
                double pitch = (rng.nextDouble() - 0.3D) * Math.PI;
                double r = radius * (0.6F + rng.nextFloat() * 0.6F);
                double dx = Math.cos(yaw) * Math.cos(pitch) * r;
                double dy = Math.sin(pitch) * r;
                double dz = Math.sin(yaw) * Math.cos(pitch) * r;
                Vec3 end = hit.add(dx, dy, dz);
                RailgunArcRenderer.spawnImpactSpark(hit, end, 12 + rng.nextInt(7));
            }
        }

        // 5. Layered vanilla particles for grit + dust
        float radiusScale = Math.max(1.0F, radius / 7.0F);
        mc.level.addParticle(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFF), hit.x, hit.y, hit.z, 0, 0, 0);
        if (isMax) {
            int flashCount = (int) (4 * radiusScale);
            float flashSpread = 0.7F * radiusScale;
            for (int i = 0; i < flashCount; i++) {
                double ox = (mc.level.getRandom().nextDouble() - 0.5D) * flashSpread;
                double oy = (mc.level.getRandom().nextDouble() - 0.5D) * flashSpread;
                double oz = (mc.level.getRandom().nextDouble() - 0.5D) * flashSpread;
                mc.level.addParticle(net.minecraft.core.particles.ColorParticleOption.create(ParticleTypes.FLASH, 0xFFFFFF), hit.x + ox, hit.y + oy, hit.z + oz, 0, 0, 0);
            }
            int smokeCount = (int) (48 * radiusScale);
            double smokeMotion = 0.30D * radiusScale;
            double smokeUp = 0.25D * radiusScale;
            for (int i = 0; i < smokeCount; i++) {
                mc.level.addParticle(ParticleTypes.LARGE_SMOKE,
                        hit.x, hit.y, hit.z,
                        (mc.level.getRandom().nextDouble() - 0.5D) * smokeMotion,
                        (mc.level.getRandom().nextDouble() - 0.2D) * smokeUp,
                        (mc.level.getRandom().nextDouble() - 0.5D) * smokeMotion);
            }
        }
        int sparkCount = (int) ((14 + tier * 8) * radiusScale);
        double sparkVel = (0.4D + tier * 0.18D) * radiusScale;
        for (int i = 0; i < sparkCount; i++) {
            mc.level.addParticle(ParticleTypes.ELECTRIC_SPARK,
                    hit.x, hit.y, hit.z,
                    (mc.level.getRandom().nextDouble() - 0.5D) * sparkVel,
                    (mc.level.getRandom().nextDouble() - 0.5D) * sparkVel,
                    (mc.level.getRandom().nextDouble() - 0.5D) * sparkVel);
        }

        // 6. Sound
        if (p.soundEnabled()) {
            var sound = isMax ? ModSounds.RAILGUN_FIRE_MAX.get() : ModSounds.RAILGUN_FIRE_CHARGED.get();
            float fireVol = isMax ? 1.15f : (tier <= 1 ? 0.85f : 1.00f);
            float firePitch = isMax ? 1.00f : (tier <= 1 ? 1.06f : 0.98f);
            mc.level.playLocalSound(plasmaOrigin.x, plasmaOrigin.y, plasmaOrigin.z, sound, SoundSource.PLAYERS,
                    fireVol, firePitch, false);
            if (isMax) {
                mc.level.playLocalSound(hit.x, hit.y, hit.z, ModSounds.RAILGUN_FIRE_IMPACT.get(),
                        SoundSource.PLAYERS, 0.90f, 0.96f, false);
            }
        }
    }
}
