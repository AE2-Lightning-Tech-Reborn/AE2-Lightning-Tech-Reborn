package com.moakiee.ae2lt.celestweave.module;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import net.neoforged.api.distmarker.Dist;

public final class VisualEnhancementSubmodule extends AbstractCelestweaveArmorSubmodule {

    public static final VisualEnhancementSubmodule INSTANCE = new VisualEnhancementSubmodule();
    public static final String REMOVE_FOG_CONFIG_KEY = "remove_fog";

    // Client effects keep counting down while server ticks or refresh packets stall. Renew our
    // grant after 60 server ticks, leaving headroom above vanilla's 200-tick fade window.
    private static final int EFFECT_DURATION_TICKS = 1_200;
    public static final String NIGHT = "night_vision";

    private VisualEnhancementSubmodule() {}

    @Override
    public String id() {
        return "visual_enhancement";
    }

    @Override
    public String nameKey() {
        return "ae2lt.celestweave.feature.visual_enhancement.name";
    }

    @Override
    public String descriptionKey() {
        return "ae2lt.celestweave.feature.visual_enhancement.desc";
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
        return List.of(toggle(armor, NIGHT), config(
                REMOVE_FOG_CONFIG_KEY,
                Component.translatable("ae2lt.celestweave.config.remove_fog"),
                ByteTag.valueOf(isFogRemovalEnabled(armor)),
                booleanChoices(),
                Component.translatable("ae2lt.celestweave.config.remove_fog.hint")));
    }

    public static boolean grantsNightVision(ItemStack armor) {
        return INSTANCE.enabled(armor, NIGHT);
    }

    public static boolean isFogRemovalEnabled(ItemStack armor) {
        var options = INSTANCE.getOptions(armor);
        return !com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(options, REMOVE_FOG_CONFIG_KEY, Tag.TAG_BYTE)
                || options.getBooleanOr(REMOVE_FOG_CONFIG_KEY, false);
    }

    @Override
    public void onActivated(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) {
            HelmetEffects.update(player, MobEffects.NIGHT_VISION, grantsNightVision(armor), EFFECT_DURATION_TICKS);
        }
    }

    @Override
    public void onDeactivated(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) {
            HelmetEffects.clear(player, MobEffects.NIGHT_VISION);
        }
    }

    @Override
    public int tickActive(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) {
            HelmetEffects.update(player, MobEffects.NIGHT_VISION, grantsNightVision(armor), EFFECT_DURATION_TICKS);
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
}
