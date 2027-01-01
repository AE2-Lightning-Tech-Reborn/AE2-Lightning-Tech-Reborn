package com.moakiee.ae2lt.logic.railgun;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.config.RailgunDefaults;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.item.railgun.RailgunChargeTier;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.network.NetworkHandler;
import com.moakiee.ae2lt.network.railgun.RailgunFirePacket;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModDamageTypes;
import com.moakiee.ae2lt.registry.ModMobEffects;

/** Resolves a charged shot after the server has paid for its tier. */
public final class RailgunFireService {

    private RailgunFireService() {}

    public static RailgunChargeTier tierForCharge(long ticks, RailgunModuleEntries mods) {
        // Tier thresholds are fixed in "charge units" — ACCEL modules no longer
        // shrink the thresholds. Instead, they speed up accumulation in the
        // item's onUseTick (+N charge units per real tick). This way the thresholds
        // stay readable and the HUD progress maps 1:1 to the real charge counter.
        return RailgunChargeTier.fromTicks(
                ticks,
                RailgunDefaults.CHARGE_TICKS_TIER1,
                RailgunDefaults.CHARGE_TICKS_TIER2,
                RailgunDefaults.CHARGE_TICKS_TIER3);
    }

    /** Number of ACCEL modules installed; exposed for {@code onUseTick} step-up. */
    public static int countAccelerationModules(RailgunModuleEntries mods) {
        return countAccelerationFactor(mods);
    }

    public static boolean releaseCharged(ServerLevel level, ServerPlayer player, ItemStack stack) {
        RailgunChargeTier tier = RailgunChargeService.finish(player, stack);
        if (tier == RailgunChargeTier.HV) return false;
        fireCharged(level, player, stack, tier, true);
        return true;
    }

    static double attackAttributeDamageBonus(Player player, ItemStack stack) {
        if (stack.isEmpty()) return 0;
        var amounts = new java.util.EnumMap<net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation, Double>(
                net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.class);
        var multipliedTotal = new ArrayList<Double>();
        stack.forEachModifier(net.minecraft.world.entity.EquipmentSlotGroup.HAND, (attribute, modifier, display) -> {
            if (!attribute.equals(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) return;
            switch (modifier.operation()) {
                case ADD_VALUE, ADD_MULTIPLIED_BASE -> amounts.merge(modifier.operation(), modifier.amount(), Double::sum);
                case ADD_MULTIPLIED_TOTAL -> multipliedTotal.add(modifier.amount());
            }
        });
        double base = player.getAttributeBaseValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        double value = base + amounts.getOrDefault(net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE, 0.0D);
        value += base * amounts.getOrDefault(net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_MULTIPLIED_BASE, 0.0D);
        for (double amount : multipliedTotal) value *= 1.0D + amount;
        return value - base;
    }

    static void applyWeaponKnockback(ServerLevel level, ServerPlayer player, ItemStack attackSource,
                                     LivingEntity target, DamageSource source) {
        float strength = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyKnockback(
                level, attackSource, target, source, 0.0F);
        if (strength <= 0) return;
        float yaw = player.getYRot() * ((float) Math.PI / 180F);
        target.knockback(strength * 0.5F, net.minecraft.util.Mth.sin(yaw), -net.minecraft.util.Mth.cos(yaw));
    }

    /** Immediate shots without a charging session must pay the full cost up front. */
    public static void fireCharged(ServerLevel level, ServerPlayer player, ItemStack stack, RailgunChargeTier tier) {
        fireCharged(level, player, stack, tier, false);
    }

    private static void fireCharged(ServerLevel level, ServerPlayer player, ItemStack stack,
                                    RailgunChargeTier tier, boolean prepaid) {
        if (tier == RailgunChargeTier.HV) return;
        if (!RailgunStructuralCore.hasCore(stack)) {
            sendFail(player, "ae2lt.railgun.structural_core_required");
            return;
        }
        RailgunModuleEntries mods = RailgunModuleStorage.effective(stack);
        if (!RailgunModuleStorage.canCharge(stack)) {
            if (player != null) {
                com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(
                        player, RailgunModuleStorage.missingChargeMessage(stack), true);
            }
            return;
        }
        if (!prepaid) {
            AmmoCost cost = AmmoCost.forCharged(tier, mods);
            if (!RailgunPayment.tryPay(player, stack, mods, LightningKey.EXTREME_HIGH_VOLTAGE,
                    cost.ehv(), cost.feEnergy())) return;
        }

        RailgunSettings settings = stack.getOrDefault(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT);
        boolean allowPlayerTargets = settings.allowsPlayerTargets(AE2LTCommonConfig.railgunDamagePlayers());
        // Raycast first hit.
        Vec3 from = player.getEyePosition();
        double range = RailgunRangePolicy.effectiveRange(
                RailgunDefaults.CHARGED_RANGE,
                mods.capabilities());
        Vec3 dir = player.getLookAngle();
        Vec3 to = from.add(dir.scale(range));
        var raycast = RailgunRaycastService.traceFirst(
                level,
                player,
                from,
                to,
                1.0D,
                0.3F,
                e -> RailgunTargetRules.canAffect(player, e, allowPlayerTargets));
        Vec3 endBlock = raycast.blockEnd();
        EntityHitResult ehr = raycast.entityHit();

        DamageContext ctx = DamageContext.buildCharged(player, tier, mods, level, allowPlayerTargets);
        Vec3 firstHitPos = ehr != null ? ehr.getLocation() : endBlock;
        Entity primary = ehr != null ? ehr.getEntity() : null;
        List<RailgunChainResolver.Hit> hits = new ArrayList<>();
        int primaryId = -1;
        int chainTuningCount = countChainTuning(mods);
        double effectivePulseRadius = tier.isMax()
                ? RailgunDefaults.PULSE_RADIUS + 1.5D * chainTuningCount
                : 0.0D;
        double effectivePulseRatio = switch (chainTuningCount) {
            case 0 -> RailgunDefaults.PULSE_DAMAGE_RATIO;
            case 1 -> 0.85D;
            default -> 1.0D;
        };
        if (primary != null) {
            primaryId = primary.getId();
            hits.add(new RailgunChainResolver.Hit(primary, ctx.firstDamage(), false, false));
            if (primary instanceof LivingEntity living) {
                if (settings.chainDamage()) {
                    hits.addAll(RailgunChainResolver.resolveChainForkedFrom(
                            level, player, living, ctx, Set.of(), null));
                }
                if (tier.isMax()) {
                    hits.addAll(RailgunChainResolver.resolvePenetration(level, player, living, ctx,
                            RailgunDefaults.PENETRATION_MAX_TARGETS));
                }
            }
            if (tier.isMax()) {
                hits.addAll(RailgunChainResolver.resolvePulse(level, player, primary.position(),
                        effectivePulseRadius, effectivePulseRatio, ctx, primaryId));
            }
        }
        // Impact splash AOE — fires whether or not we hit a target directly. Skips primary
        // (so direct-hit targets don't get double-dipped) and uses pulse-flag semantics.
        double impactRadius = settings.chargedSplash() ? switch (tier) {
            case EHV1 -> RailgunDefaults.IMPACT_RADIUS_TIER1;
            case EHV2 -> RailgunDefaults.IMPACT_RADIUS_TIER2;
            case EHV3 -> RailgunDefaults.IMPACT_RADIUS_TIER3;
            default -> 0.0D;
        } : 0.0D;
        double impactRatio = switch (tier) {
            case EHV1 -> RailgunDefaults.IMPACT_DAMAGE_RATIO_TIER1;
            case EHV2 -> RailgunDefaults.IMPACT_DAMAGE_RATIO_TIER2;
            case EHV3 -> RailgunDefaults.IMPACT_DAMAGE_RATIO_TIER3;
            default -> 0.0D;
        };
        if (impactRadius > 0.0D && impactRatio > 0.0D) {
            hits.addAll(RailgunChainResolver.resolveImpactSplash(
                    level, player, firstHitPos, impactRadius, impactRatio, primaryId, ctx));
        }
        // Splash-triggered chain: if the splash hit at least one enemy, pick the closest
        // splash victim and chain from there. All previously-hit IDs (primary + primary
        // chain + penetration + pulse + splash) are excluded so the splash chain only
        // jumps to fresh targets. The first arc visually starts at the impact center.
        // A direct hit on a crystal or armor stand must not start a chain via its splash either.
        LivingEntity splashAnchor = settings.chainDamage() && (primary == null || RailgunTargetRules.canChainThrough(primary))
                ? findClosestSplashAnchor(hits, firstHitPos, primaryId) : null;
        if (splashAnchor != null) {
            Set<Integer> alreadyHit = new HashSet<>();
            for (var h : hits) {
                if (h.target() != null) alreadyHit.add(h.target().getId());
            }
            hits.addAll(RailgunChainResolver.resolveChainForkedFrom(
                    level, player, splashAnchor, ctx, alreadyHit, firstHitPos));
        }
        if (!hits.isEmpty()) {
            applyAll(
                    level,
                    player,
                    hits,
                    ctx,
                    stack,
                    tier,
                    new ExecutionScope(
                            firstHitPos,
                            impactRadius * RailgunDefaults.OVERLOAD_EXECUTION_SPLASH_RADIUS_RATIO,
                            primaryId));
        }

        // Terrain
        if (AE2LTCommonConfig.railgunTerrainDestructionEnabled() && settings.terrainDestruction()) {
            // Entity hits use their world-space location. Block hits retain the raw finite
            // coordinate supplied by the level because a level implementation may expose
            // interactive storage in a coordinate space that is unsuitable for FX/raycasting
            // but still correct for its own block mutation methods.
            Vec3 terrainCenter = ehr != null ? firstHitPos : raycast.terrainEnd();
            RailgunTerrainService.queueDestroy(level, terrainCenter, tier, player, stack);
            if (tier.isMax()) {
                List<Vec3> tunnel = new ArrayList<>();
                for (var h : hits) {
                    if (h.penetration()) tunnel.add(h.target().position());
                }
                if (!tunnel.isEmpty()) {
                    RailgunTerrainService.queueDestroyAlongPath(level, tunnel, player, stack);
                }
            }
        }

        // Recoil
        RailgunRecoilService.apply(player, tier);

        // Broadcast client FX
        broadcastFire(
                level,
                player,
                from,
                firstHitPos,
                tier,
                hits,
                effectivePulseRadius,
                impactRadius,
                settings.soundEnabled());
    }

    public static void applyAll(ServerLevel level, ServerPlayer player, List<RailgunChainResolver.Hit> hits, DamageContext ctx) {
        applyAll(level, player, hits, ctx, ItemStack.EMPTY, RailgunChargeTier.HV);
    }

    public static void applyAll(ServerLevel level, ServerPlayer player, List<RailgunChainResolver.Hit> hits,
                                DamageContext ctx, ItemStack railgunStack, RailgunChargeTier tier) {
        applyAll(level, player, hits, ctx, railgunStack, tier, ExecutionScope.NONE);
    }

    private static void applyAll(
            ServerLevel level,
            ServerPlayer player,
            List<RailgunChainResolver.Hit> hits,
            DamageContext ctx,
            ItemStack railgunStack,
            RailgunChargeTier tier,
            ExecutionScope executionScope) {
        if (hits.isEmpty()) return;
        Holder<net.minecraft.world.damagesource.DamageType> damageHolder =
                ModDamageTypes.electromagneticHolder(level);
        DamageSource ds = new RailgunDamageSource(damageHolder, player, railgunStack);
        ItemStack attackSource = railgunStack.isEmpty() ? ItemStack.EMPTY
                : com.moakiee.ae2lt.tiangong.PhaseEnchantments.attackSource(railgunStack);
        boolean damagePlayers = AE2LTCommonConfig.railgunDamagePlayers();
        boolean allowPlayerTargets = damagePlayers && ctx.pvp();
        boolean paralyzePlayers = AE2LTCommonConfig.railgunParalysisOnPlayers();
        int paralysisDur = RailgunDefaults.PARALYSIS_DURATION_TICKS;
        boolean overloadEligible = tier == RailgunChargeTier.EHV3 && !railgunStack.isEmpty();

        Set<Integer> moduleTargets = new HashSet<>();
        for (var hit : hits) {
            Entity entity = hit.target();
            if (!RailgunTargetRules.canAffect(player, entity, allowPlayerTargets)) continue;
            if (hit.chainPropagation() && !RailgunTargetRules.canChainThrough(entity)) continue;
            boolean localHit = !ctx.isBeam() && tier != RailgunChargeTier.HV && !hit.chainPropagation()
                    && executionScope.includes(entity);
            if (!(entity instanceof LivingEntity target)) {
                // Let the entity handle its own shields, explosions and removal first.
                entity.hurt(ds, (float) hit.damage());
                if (overloadEligible && localHit && !entity.isRemoved() && moduleTargets.add(entity.getId())) {
                    OverloadExecutionService.onNonLivingHit(level, player, railgunStack, entity, allowPlayerTargets);
                }
                continue;
            }
            double armorReduction = DamageContext.effectiveArmorReduction(target);
            double percentageBonus = 0;
            if (localHit && moduleTargets.add(target.getId())) {
                percentageBonus = OverloadExecutionService.percentageBonus(player, railgunStack, target, tier);
            }
            boolean primary = target.getId() == executionScope.directTargetId();
            double attributeBonus = primary ? attackAttributeDamageBonus(player, railgunStack) : 0;
            float rawDamage = (float) Math.min(Float.MAX_VALUE, hit.damage() + percentageBonus + attributeBonus);
            if (primary && !attackSource.isEmpty())
                rawDamage = net.minecraft.world.item.enchantment.EnchantmentHelper.modifyDamage(
                        level, attackSource, target, ds, rawDamage);
            double finalDamage = DamageContext.finalDamage(rawDamage, ctx.bypassRatio(), armorReduction);
            target.invulnerableTime = 0; // bypass i-frames for charged shots? keep for fairness on beam, allow here.
            boolean hurt = target.hurtServer(level, ds, (float) finalDamage);
            if (primary && hurt && !attackSource.isEmpty()) {
                net.minecraft.world.item.enchantment.EnchantmentHelper.doPostAttackEffectsWithItemSource(
                        level, target, ds, attackSource);
                applyWeaponKnockback(level, player, attackSource, target, ds);
            }
            if (paralysisDur > 0 && (!(target instanceof Player) || paralyzePlayers)) {
                target.addEffect(new MobEffectInstance(
                        ModMobEffects.ELECTROMAGNETIC_PARALYSIS,
                        paralysisDur,
                        0,
                        false,
                        true,
                        true), player);
            }
            // Overload Execution belongs to the shot's direct/local impact set. Chain
            // propagation keeps its normal damage but must never carry execution onward.
            // The service itself re-checks the module + master switch.
            if (overloadEligible && localHit) {
                OverloadExecutionService.onHit(level, player, railgunStack, target, finalDamage);
            }
        }
    }

    private static void broadcastFire(ServerLevel level, ServerPlayer player, Vec3 from, Vec3 firstHit,
                                      RailgunChargeTier tier, List<RailgunChainResolver.Hit> hits,
                                      double effectivePulseRadius, double impactRadius,
                                      boolean soundEnabled) {
        List<Vec3> chainPath = new ArrayList<>();
        Vec3 prev = firstHit;
        for (var h : hits) {
            if (!h.chainPropagation()) continue;
            // A hit may carry an explicit chain-start override (used for splash-triggered
            // chains so the arc visually emanates from the impact center, not from the tail
            // of the primary chain).
            if (h.chainStartAt() != null) {
                prev = h.chainStartAt();
            }
            Vec3 cur = h.target().position().add(0.0D, h.target().getBbHeight() / 2.0D, 0.0D);
            chainPath.add(prev);
            chainPath.add(cur);
            prev = cur;
        }
        // Total radius for shockwave: impact splash + (max-tier) EMP pulse, picking the bigger.
        double impactR = impactRadius;
        if (tier.isMax()) {
            impactR = Math.max(impactR, effectivePulseRadius);
        }
        var pkt = new RailgunFirePacket(
                player.getUUID(), from, firstHit, chainPath, tier.ordinal(), tier.isMax(), soundEnabled, (float) impactR);
        NetworkHandler.sendToTrackingChunk(level, player.chunkPosition(), pkt);
    }

    /** Direct hits always qualify; local-area execution is bounded to half the splash radius. */
    private record ExecutionScope(Vec3 center, double radius, int directTargetId) {
        private static final ExecutionScope NONE = new ExecutionScope(Vec3.ZERO, 0.0D, -1);

        private boolean includes(Entity target) {
            if (target.getId() == directTargetId) {
                return true;
            }
            return radius > 0.0D
                    && target.position().distanceToSqr(center) <= radius * radius;
        }
    }

    /**
     * Pick the closest splash victim to the impact point as the anchor for a splash-triggered
     * chain. Splash victims are flagged with {@code pulse=true} via
     * {@link RailgunChainResolver#resolveImpactSplash}; the primary direct hit (if any) is
     * excluded.
     */
    @Nullable
    private static LivingEntity findClosestSplashAnchor(
            List<RailgunChainResolver.Hit> hits, Vec3 impactCenter, int primaryId) {
        LivingEntity best = null;
        double bestSq = Double.MAX_VALUE;
        for (var h : hits) {
            if (!h.pulse()) continue;
            if (!(h.target() instanceof LivingEntity t) || !RailgunTargetRules.canChainThrough(t) || !t.isAlive()) continue;
            if (t.getId() == primaryId) continue;
            double dSq = t.position().distanceToSqr(impactCenter);
            if (dSq < bestSq) {
                bestSq = dSq;
                best = t;
            }
        }
        return best;
    }

    public static void sendFail(@Nullable ServerPlayer player, String key) {
        if (player == null) return;
        com.moakiee.ae2lt.recipe.compat.LegacyPlayerMessages.display(player, Component.translatable(key), true);
    }

    private static int countAccelerationFactor(RailgunModuleEntries mods) {
        int n = 0;
        for (var cap : mods.capabilities()) {
            if (cap instanceof DeviceCapability.AccelerationFactor) n++;
        }
        return n;
    }

    private static int countChainTuning(RailgunModuleEntries mods) {
        int n = 0;
        for (var cap : mods.capabilities()) {
            if (cap instanceof DeviceCapability.ChainTuning) n++;
        }
        return n;
    }
}
