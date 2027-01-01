package com.moakiee.ae2lt.celestweave.module;

import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;

/** Tracks helmet-granted effects via persistent flags so external effects are preserved. */
public final class HelmetEffects {
    private static final String NIGHT_TAG = "ae2lt.helmet_night_vision";
    private static final String WATER_TAG = "ae2lt.helmet_water_breathing";
    private static final ThreadLocal<Boolean> GRANTING = ThreadLocal.withInitial(() -> Boolean.FALSE);

    private HelmetEffects() {}

    private static String tagFor(MobEffect effect) {
        if (effect == MobEffects.NIGHT_VISION) return NIGHT_TAG;
        if (effect == MobEffects.WATER_BREATHING) return WATER_TAG;
        return null;
    }

    public static void yieldToExternalEffect(LivingEntity wearer, MobEffectInstance incoming) {
        if (incoming == null || GRANTING.get()) return;
        clear(wearer, incoming.getEffect());
    }

    public static void onEffectRemoved(LivingEntity wearer, MobEffect effect) {
        if (GRANTING.get()) return;
        var tag = tagFor(effect);
        if (tag != null) {
            wearer.getPersistentData().remove(tag);
        }
    }

    public static void clear(LivingEntity wearer, MobEffect effect) {
        var tag = tagFor(effect);
        if (tag == null || !wearer.getPersistentData().getBoolean(tag)) return;
        wearer.getPersistentData().remove(tag);
        boolean previous = GRANTING.get();
        GRANTING.set(Boolean.TRUE);
        try {
            wearer.removeEffect(effect);
        } finally {
            GRANTING.set(previous);
        }
    }

    static void update(LivingEntity wearer, MobEffect effect, boolean enabled, int duration) {
        if (!enabled) {
            clear(wearer, effect);
            return;
        }
        var tag = tagFor(effect);
        if (tag == null) return;
        var current = wearer.getEffect(effect);
        boolean owned = wearer.getPersistentData().getBoolean(tag);
        if (current != null && (!owned || current.getDuration() > duration - 60)) return;
        boolean previous = GRANTING.get();
        GRANTING.set(Boolean.TRUE);
        try {
            var grant = new MobEffectInstance(effect, duration, 0, false, false, true);
            wearer.addEffect(grant);
            wearer.getPersistentData().putBoolean(tag, true);
        } finally {
            GRANTING.set(previous);
        }
    }
}
