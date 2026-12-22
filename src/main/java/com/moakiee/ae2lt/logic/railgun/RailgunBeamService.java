package com.moakiee.ae2lt.logic.railgun;

import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.event.TickEvent.ServerTickEvent;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.railgun.RailgunChargeTier;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.network.NetworkHandler;
import com.moakiee.ae2lt.network.railgun.RailgunBeamChainFxPacket;
import com.moakiee.ae2lt.network.railgun.RailgunBeamUpdatePacket;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModDamageTypes;

/**
 * State machine for the held-left-click beam. One {@link BeamState} per
 * actively-firing player. Resources are deducted on every settle interval
 * (default 2 ticks); chain jumps fire at most every {@code chainThrottleTicks}.
 */
@EventBusSubscriber(modid = AE2LightningTech.MODID)
public final class RailgunBeamService {

    /** Mutable per-player beam state. */
    public static final class BeamState {
        private final InteractionHand hand;
        private int lastSettleTick;
        private int lastChainTick;
        private ItemStack paidStack = ItemStack.EMPTY;
        private int completedHvSettles;

        BeamState(InteractionHand hand, int now) {
            this.hand = hand;
            this.lastSettleTick = now;
            this.lastChainTick = now;
        }
        public InteractionHand hand() { return hand; }
    }

    private record BeamTrace(Vec3 from, Vec3 endPoint, EntityHitResult entityHit) {}

    private static final Map<UUID, BeamState> ACTIVE = new ConcurrentHashMap<>();

    private RailgunBeamService() {}

    public static void setFiring(ServerPlayer player, InteractionHand hand, boolean firing) {
        if (firing) {
            int max = RailgunDefaults.BEAM_MAX_CONCURRENT;
            if (ACTIVE.size() >= max && !ACTIVE.containsKey(player.getUUID())) {
                broadcastStop(player);
                return;
            }
            ACTIVE.put(player.getUUID(), new BeamState(hand, player.tickCount));
        } else {
            BeamState removed = ACTIVE.remove(player.getUUID());
            if (removed != null) {
                broadcastStop(player);
            }
        }
    }

    public static boolean isFiring(ServerPlayer player) {
        return ACTIVE.containsKey(player.getUUID());
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (e.phase != TickEvent.Phase.END) return;
        if (ACTIVE.isEmpty()) return;
        var server = e.getServer();
        Iterator<Map.Entry<UUID, BeamState>> it = ACTIVE.entrySet().iterator();
        int settleInterval = Math.max(1, RailgunDefaults.BEAM_SETTLE_INTERVAL_TICKS);
        int chainThrottle = Math.max(1, RailgunDefaults.BEAM_CHAIN_THROTTLE_TICKS);
        while (it.hasNext()) {
            var entry = it.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            BeamState s = entry.getValue();
            if (player == null || player.isDeadOrDying() || player.isRemoved()) {
                it.remove();
                continue;
            }
            ItemStack stack = player.getItemInHand(s.hand);
            if (!ElectromagneticRailgunItem.active(stack)) {
                it.remove();
                broadcastStop(player);
                continue;
            }
            // Cannot fire beam while charged-using.
            if (player.isUsingItem() && player.getUseItem() == stack) {
                it.remove();
                broadcastStop(player);
                continue;
            }
            if (player.tickCount - s.lastSettleTick < settleInterval) {
                // Settle (every 2 ticks) re-broadcasts the beam; client STALE_TICKS=6
                // covers the gap. No keepalive needed between settles.
                continue;
            }
            s.lastSettleTick = player.tickCount;
            boolean cont = settle((ServerLevel) player.level(), player, stack, s, chainThrottle);
            if (!cont) {
                it.remove();
                broadcastStop(player);
            }
        }
    }

    private static boolean settle(ServerLevel level, ServerPlayer player, ItemStack stack,
                                  BeamState s, int chainThrottle) {
        if (!RailgunStructuralCore.hasCore(stack)) {
            RailgunFireService.sendFail(player, "ae2lt.railgun.structural_core_required");
            return false;
        }
        RailgunModuleEntries mods = RailgunModuleStorage.effective(stack);
        RailgunSettings settings = ModDataComponents.RAILGUN_SETTINGS.getOrDefault(stack, RailgunSettings.DEFAULT);
        boolean allowPlayerTargets = settings.allowsPlayerTargets(AE2LTCommonConfig.railgunDamagePlayers());

        RailgunBeamProfile profile = RailgunBeamProfile.resolve(mods, settings);
        // Count successful HV pulses on this stack. A fresh trigger, weapon swap or
        // switch back from EHV starts a new paid interval at pulse zero.
        int completed = s.paidStack == stack ? s.completedHvSettles : 0;
        if (!RailgunPayment.tryPay(player, stack, mods, profile.lightningKey(),
                profile.lightningForSettle(completed), profile.feCost())) {
            return false;
        }
        s.paidStack = stack;
        s.completedHvSettles = profile.ehv() ? 0 : completed + 1;

        // Raycast & damage
        BeamTrace trace = traceBeam(level, player, allowPlayerTargets, mods);
        EntityHitResult ehr = trace.entityHit();
        DamageContext ctx = DamageContext.buildBeam(player, mods, level, allowPlayerTargets, profile.damage());
        Entity target = ehr != null ? ehr.getEntity() : null;

        if (target != null) {
            DamageSource ds = beamDamageSource(level, player, stack, profile.ehv());
            if (target instanceof LivingEntity primary) {
                ItemStack attackSource = PhaseEnchantments.attackSource(stack);
                double attributeBonus = RailgunFireService.attackAttributeDamageBonus(player, stack);
                float modifiedDamage = (float) (ctx.firstDamage() + attributeBonus)
                        + EnchantmentHelper.getDamageBonus(attackSource, primary.getMobType());
                double armorReduction = DamageContext.effectiveArmorReduction(primary);
                double finalDamage = DamageContext.finalDamage(
                        modifiedDamage, ctx.bypassRatio(), armorReduction);
                boolean hurt = primary.hurt(ds, (float) finalDamage);
                if (hurt) {
                    EnchantmentHelper.doPostDamageEffects(player, primary);
                    RailgunFireService.applyWeaponKnockback(player, attackSource, primary);
                }
                if (primary.isAlive() && RailgunDefaults.PARALYSIS_DURATION_TICKS > 0) {
                    primary.addEffect(new net.minecraft.world.effect.MobEffectInstance(
                            com.moakiee.ae2lt.registry.ModMobEffects.ELECTROMAGNETIC_PARALYSIS.get(),
                            RailgunDefaults.PARALYSIS_DURATION_TICKS,
                            0, false, true, true), player);
                }
            } else {
                target.hurt(ds, (float) ctx.firstDamage());
            }
        }

        // Only a block hit or miss may start a fresh search from the endpoint.
        // An ineligible direct target must not relay the beam to nearby mobs.
        if (settings.chainDamage() && player.tickCount - s.lastChainTick >= chainThrottle) {
            s.lastChainTick = player.tickCount;
            Vec3 chainOrigin = trace.endPoint();
            List<RailgunChainResolver.Hit> chain = List.of();
            if (target instanceof LivingEntity primary) {
                chain = RailgunChainResolver.resolveChain(level, player, primary, ctx);
            } else if (target == null) {
                chain = RailgunChainResolver.resolveChainFromPoint(level, player, chainOrigin, ctx);
            }
            // Pass HV as the "tier" sentinel — ordinary-beam chains never carry execution.
            RailgunFireService.applyAll(level, player, chain, ctx, stack, RailgunChargeTier.HV);
            if (!chain.isEmpty()) {
                broadcastBeamChainFx(level, player, chainOrigin, chain, settings.soundEnabled(), profile.ehv());
            }
        }

        // Broadcast beam segment
        broadcastTrace(level, player, trace, profile.ehv());
        return true;
    }

    private static BeamTrace traceBeam(
            ServerLevel level,
            ServerPlayer player,
            boolean pvp,
            RailgunModuleEntries mods) {
        Vec3 from = player.getEyePosition();
        double range = RailgunRangePolicy.effectiveRange(
                RailgunDefaults.BEAM_RANGE,
                mods.capabilities());
        Vec3 dir = player.getLookAngle();
        Vec3 to = from.add(dir.scale(range));
        var raycast = RailgunRaycastService.traceFirst(
                level,
                player,
                from,
                to,
                0.5D,
                0.0F,
                e -> RailgunTargetRules.canAffect(player, e, pvp));
        EntityHitResult ehr = raycast.entityHit();
        Vec3 endPoint = ehr != null ? lockedTargetPoint(ehr.getEntity()) : raycast.blockEnd();
        return new BeamTrace(from, endPoint, ehr);
    }

    private static Vec3 lockedTargetPoint(Entity target) {
        return target.getBoundingBox().getCenter();
    }

    private static void broadcastTrace(ServerLevel level, ServerPlayer player, BeamTrace trace, boolean ehv) {
        var pkt = new RailgunBeamUpdatePacket(player.getUUID(), trace.from(), trace.endPoint(), true, ehv);
        NetworkHandler.sendToTrackingChunk(level, player.chunkPosition(), pkt);
    }

    /**
     * Broadcast a one-shot chain visual for the beam's throttled chain jump.
     * Each consecutive (a, b) pair in {@code chainPath} forms one arc segment;
     * the first arc starts at the direct target or beam endpoint supplied by the caller.
     *
     * <p>This was missing before — the server applied chain damage but never
     * told the client to render it, so chained enemies took silent hits with
     * no electric arcs between them. Same encoding as {@code RailgunFirePacket}
     * so the client renderer can reuse {@link com.moakiee.ae2lt.client.railgun.RailgunArcRenderer#spawnChain}.
     */
    private static void broadcastBeamChainFx(ServerLevel level, ServerPlayer player,
                                             Vec3 origin,
                                             List<RailgunChainResolver.Hit> chain,
                                             boolean soundEnabled, boolean ehv) {
        java.util.List<Vec3> path = new java.util.ArrayList<>(chain.size() * 2);
        Vec3 prev = origin;
        for (var h : chain) {
            if (h.target() == null) continue;
            Vec3 cur = h.target().position().add(0.0D, h.target().getBbHeight() / 2.0D, 0.0D);
            path.add(prev);
            path.add(cur);
            prev = cur;
        }
        if (path.isEmpty()) return;
        var pkt = new RailgunBeamChainFxPacket(player.getUUID(), origin, path, soundEnabled, ehv);
        NetworkHandler.sendToTrackingChunk(level, player.chunkPosition(), pkt);
    }

    private static DamageSource beamDamageSource(ServerLevel level, ServerPlayer player, ItemStack stack, boolean ehv) {
        Holder<net.minecraft.world.damagesource.DamageType> h = ehv
                ? ModDamageTypes.electromagneticEhvBeamHolder(level)
                : ModDamageTypes.electromagneticHolder(level);
        return new RailgunDamageSource(h, player, stack);
    }

    private static void broadcastStop(ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel sl)) return;
        var pkt = new RailgunBeamUpdatePacket(player.getUUID(), Vec3.ZERO, Vec3.ZERO, false, false);
        NetworkHandler.sendToTrackingChunk(sl, player.chunkPosition(), pkt);
    }
}
