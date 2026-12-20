package com.moakiee.ae2lt.celestweave.module;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;

public final class NightVisionSubmodule extends AbstractCelestweaveArmorSubmodule {

    public static final NightVisionSubmodule INSTANCE = new NightVisionSubmodule();
    public static final String REMOVE_FOG_CONFIG_KEY = "remove_fog";

    // Client effects keep counting down while server ticks or refresh packets stall. Renew our
    // grant after 60 server ticks, leaving headroom above vanilla's 200-tick fade window.
    private static final int EFFECT_DURATION_TICKS = 1_200;
    private static final int REFRESH_THRESHOLD_TICKS = EFFECT_DURATION_TICKS - 60;

    private NightVisionSubmodule() {}

    @Override
    public String id() {
        return "night_vision";
    }

    @Override
    public String nameKey() {
        return "ae2lt.celestweave.feature.night_vision.name";
    }

    @Override
    public String descriptionKey() {
        return "ae2lt.celestweave.feature.night_vision.desc";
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
    public List<CelestweaveArmorSubmoduleConfig> getConfigs(ItemStack armor) {
        return List.of(config(
                REMOVE_FOG_CONFIG_KEY,
                Component.translatable("ae2lt.celestweave.config.remove_fog"),
                ByteTag.valueOf(isFogRemovalEnabled(armor)),
                booleanChoices(),
                Component.translatable("ae2lt.celestweave.config.remove_fog.hint")));
    }

    @Override
    public boolean setConfig(ItemStack armor, String key, @Nullable Tag value) {
        if (!REMOVE_FOG_CONFIG_KEY.equals(key) || !(value instanceof ByteTag)) {
            return false;
        }
        return super.setConfig(armor, key, value);
    }

    public static boolean isFogRemovalEnabled(ItemStack armor) {
        var options = INSTANCE.getOptions(armor);
        return !com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(options, REMOVE_FOG_CONFIG_KEY, Tag.TAG_BYTE)
                || options.getBooleanOr(REMOVE_FOG_CONFIG_KEY, false);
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
            player.removeEffect(MobEffects.NIGHT_VISION);
        }
    }

    @Override
    public int tickActive(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) {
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
        var currentEffect = player.getEffect(MobEffects.NIGHT_VISION);
        if (currentEffect != null && !currentEffect.endsWithin(REFRESH_THRESHOLD_TICKS)) {
            return;
        }

        // Matching the existing amplifier lets vanilla extend stronger night vision too.
        player.addEffect(new MobEffectInstance(
                MobEffects.NIGHT_VISION,
                EFFECT_DURATION_TICKS,
                currentEffect == null ? 0 : currentEffect.getAmplifier(),
                false,
                false,
                true));
    }
}
