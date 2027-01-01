package com.moakiee.ae2lt.celestweave.module;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.api.distmarker.Dist;

import com.moakiee.ae2lt.celestweave.ArmorOverloadRules;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.service.ArmorEnergyService;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.integration.EquipmentIntegrations;

public final class WaterBreathingSubmodule extends AbstractCelestweaveArmorSubmodule {

    public static final WaterBreathingSubmodule INSTANCE = new WaterBreathingSubmodule();

    public static final String OXYGEN = "oxygen";
    public static final String TEMPERATURE = "temperature";
    private static final String WATER = "water_breathing";
    private static final String FOOD = "food";
    private static final String SATURATION = "saturation";
    private static final String HEALING = "healing";

    private static final String TAG_READY_AT_TICK = "SaturationCheckReadyAtTick";

    public static int getCooldown(ItemStack armor, @Nullable Player player) {
        if (player == null) {
            return 0;
        }
        var data = CelestweaveArmorState.getSubmoduleData(armor, INSTANCE);
        if (!data.contains(TAG_READY_AT_TICK, CompoundTag.TAG_LONG)) {
            return 0;
        }
        long remaining = data.getLong(TAG_READY_AT_TICK) - player.level().getGameTime();
        return (int) Math.min(Integer.MAX_VALUE, Math.max(0L, remaining));
    }

    public static void setCooldown(ItemStack armor, @Nullable Player player, int ticks) {
        var data = CelestweaveArmorState.getSubmoduleData(armor, INSTANCE);
        if (ticks <= 0 || player == null) {
            data.remove(TAG_READY_AT_TICK);
        } else {
            data.putLong(TAG_READY_AT_TICK, player.level().getGameTime() + ticks);
        }
        CelestweaveArmorState.setSubmoduleData(armor, INSTANCE, data);
    }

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
    public List<CelestweaveArmorSubmoduleConfig> getConfigs(ItemStack armor) {
        var controls = new ArrayList<CelestweaveArmorSubmoduleConfig>();
        for (var key : List.of(WATER, FOOD, SATURATION, HEALING)) controls.add(toggle(armor, key));
        if (EquipmentIntegrations.AD_ASTRA) {
            controls.add(toggle(armor, OXYGEN));
            controls.add(toggle(armor, TEMPERATURE));
        }
        return List.copyOf(controls);
    }

    public boolean supplies(ItemStack armor, String key) {
        return enabled(armor, key);
    }

    @Override
    public boolean supportsOption(@Nullable LivingEntity wearer, String key) {
        return wearer instanceof Player || !FOOD.equals(key) && !SATURATION.equals(key);
    }

    public List<DeviceCapability> capabilities(LivingEntity wearer, ItemStack armor) {
        var result = new ArrayList<DeviceCapability>();
        if (enabled(armor, WATER)) {
            result.add(new DeviceCapability.StatusEffectGrant(
                    BuiltInRegistries.MOB_EFFECT.wrapAsHolder(MobEffects.WATER_BREATHING), 0));
            result.add(new DeviceCapability.PassiveDrain(ArmorOverloadRules.WATER_BREATHING_PASSIVE_DRAIN_FE));
        }
        boolean food = enabled(armor, FOOD);
        boolean saturation = enabled(armor, SATURATION);
        if (wearer instanceof Player player && !player.isCreative() && !player.isSpectator() && (food || saturation)) {
            result.add(new DeviceCapability.FoodSustain(food ? 20 : 0, saturation ? 20 : 0,
                    AE2LTCommonConfig.overloadArmorSaturationCheckIntervalTicks()));
            result.add(new DeviceCapability.PassiveDrain(ArmorOverloadRules.SATURATION_PASSIVE_DRAIN_FE));
        }
        if (EquipmentIntegrations.AD_ASTRA) {
            if (enabled(armor, OXYGEN)) result.add(new DeviceCapability.PassiveDrain(1_000L));
            if (enabled(armor, TEMPERATURE)) result.add(new DeviceCapability.PassiveDrain(1_000L));
        }
        return List.copyOf(result);
    }

    @Override
    public void onDeactivated(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player != null && dist == Dist.DEDICATED_SERVER) HelmetEffects.clear(player, MobEffects.WATER_BREATHING);
    }

    @Override
    public int tickActive(@Nullable LivingEntity player, Dist dist, ItemStack armor) {
        if (player == null || dist != Dist.DEDICATED_SERVER) return 0;
        HelmetEffects.update(player, MobEffects.WATER_BREATHING, enabled(armor, WATER), 300);
        int interval = AE2LTCommonConfig.lifeSupportHealingIntervalTicks();
        if (interval > 0 && player.tickCount % interval == 0 && enabled(armor, HEALING)
                && player.isAlive() && player.getHealth() < player.getMaxHealth()) {
            var payment = ArmorEnergyService.consumeActiveCostPayment(player, armor, 5_000L);
            if (payment.paid()) {
                float before = player.getHealth();
                player.heal(1);
                if (player.getHealth() <= before) payment.refund();
            }
        }
        return 0;
    }
}
