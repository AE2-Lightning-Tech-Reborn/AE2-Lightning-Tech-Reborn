package com.moakiee.ae2lt.celestweave.module;

import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.common.EffectCure;

/** The cure travels with the effect instance, including through saves and respawns. */
public final class HelmetEffects {
    private static final EffectCure HELMET = EffectCure.get("ae2lt:helmet");

    private HelmetEffects() {}

    public static void yieldToExternalEffect(LivingEntity wearer, MobEffectInstance incoming) {
        if (incoming == null || incoming.getCures().contains(HELMET)) return;
        var effect = incoming.getEffect();
        if (effect.is(MobEffects.NIGHT_VISION) || effect.is(MobEffects.WATER_BREATHING)) {
            clear(wearer, effect);
        }
    }

    public static void clear(LivingEntity wearer, Holder<MobEffect> effect) {
        var current = wearer.getEffect(effect);
        if (current != null && current.getCures().contains(HELMET)) wearer.removeEffect(effect);
    }

    static void update(LivingEntity wearer, Holder<MobEffect> effect, boolean enabled, int duration) {
        if (!enabled) {
            clear(wearer, effect);
            return;
        }
        var current = wearer.getEffect(effect);
        if (current != null && (!current.getCures().contains(HELMET) || !current.endsWithin(duration - 60))) return;
        var grant = new MobEffectInstance(effect, duration, 0, false, false, true);
        grant.getCures().add(HELMET);
        wearer.addEffect(grant);
    }
}
