package com.moakiee.ae2lt.celestweave.module;

import net.minecraft.world.entity.LivingEntity;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;

public final class WaterBreathingSubmodule extends AbstractCelestweaveArmorSubmodule {

    public static final WaterBreathingSubmodule INSTANCE = new WaterBreathingSubmodule();

    // Short duration with periodic refresh so effect recovers automatically after
    // death/respawn or being cleared by milk / other mods. Duration kept above
    // refresh interval with enough headroom.
    private static final int EFFECT_DURATION_TICKS = 300;
    private static final int REFRESH_INTERVAL_TICKS = 60;

    private WaterBreathingSubmodule() {}

    @Override
    public String id() {
        return "water_breathing";
    }

    @Override
    public String nameKey() {
        return "ae2lt.celestweave.feature.water_breathing.name";
    }

    @Override
    public String descriptionKey() {
        return "ae2lt.celestweave.feature.water_breathing.desc";
    }

    @Override
    public boolean defaultEnabled() {
        return true;
    }

    @Override
    public int getMaxInstallAmount() {
        return 1;
    }

    @Override
    public void onActivated(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) {
            applyEffect(player);
        }
    }

    @Override
    public void onDeactivated(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) {
            player.removeEffect(MobEffects.WATER_BREATHING);
        }
    }

    @Override
    public int tickActive(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER
                && player.tickCount % REFRESH_INTERVAL_TICKS == 0) {
            applyEffect(player);
        }
        return 0;
    }

    @Override
    public void onActivated(@Nullable Player player, Dist dist, ItemStack armor) {
        onActivated((LivingEntity) player, dist, armor);
    }

    @Override
    public void onDeactivated(@Nullable Player player, Dist dist, ItemStack armor) {
        onDeactivated((LivingEntity) player, dist, armor);
    }

    @Override
    public int tickActive(@Nullable Player player, Dist dist, ItemStack armor) {
        return tickActive((LivingEntity) player, dist, armor);
    }

    private static void applyEffect(LivingEntity player) {
        player.addEffect(new MobEffectInstance(
                MobEffects.WATER_BREATHING,
                EFFECT_DURATION_TICKS,
                0,
                false,
                false,
                true));
    }
}
