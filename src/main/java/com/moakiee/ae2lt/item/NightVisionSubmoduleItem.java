package com.moakiee.ae2lt.item;

import java.util.List;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.celestweave.ArmorOverloadRules;
import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.NightVisionSubmodule;

public final class NightVisionSubmoduleItem extends AbstractSingleArmorSubmoduleItem {

    public NightVisionSubmoduleItem(Properties properties) {
        super(
                properties,
                ArmorPart.HEAD,
                NightVisionSubmodule.INSTANCE,
                stack -> List.of(
                        new DeviceCapability.StatusEffectGrant(MobEffects.NIGHT_VISION, 0),
                        new DeviceCapability.PassiveDrain(ArmorOverloadRules.NIGHT_VISION_PASSIVE_DRAIN_FE)));
    }

    @Override
    public List<DeviceCapability> armorCapabilities(LivingEntity wearer, ItemStack armor, ItemStack module,
            CelestweaveArmorSubmodule function) {
        if (NightVisionSubmodule.grantsNightVision(armor)) return capabilities(module);
        return NightVisionSubmodule.isFogRemovalEnabled(armor)
                ? List.of(new DeviceCapability.PassiveDrain(ArmorOverloadRules.NIGHT_VISION_PASSIVE_DRAIN_FE))
                : List.of();
    }
}
