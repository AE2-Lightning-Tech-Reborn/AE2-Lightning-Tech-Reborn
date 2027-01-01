package com.moakiee.ae2lt.item;

import java.util.List;

import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.celestweave.ArmorOverloadRules;
import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.module.VisualEnhancementSubmodule;

public final class VisualEnhancementSubmoduleItem extends AbstractSingleArmorSubmoduleItem {

    public VisualEnhancementSubmoduleItem(Properties properties) {
        super(
                properties,
                ArmorPart.HEAD,
                VisualEnhancementSubmodule.INSTANCE,
                stack -> List.of(
                        new DeviceCapability.StatusEffectGrant(MobEffects.NIGHT_VISION, 0),
                        new DeviceCapability.PassiveDrain(ArmorOverloadRules.NIGHT_VISION_PASSIVE_DRAIN_FE)));
    }

    @Override
    public List<DeviceCapability> armorCapabilities(LivingEntity wearer, ItemStack armor, ItemStack module,
            CelestweaveArmorSubmodule function) {
        if (VisualEnhancementSubmodule.grantsNightVision(armor)) return capabilities(module);
        return VisualEnhancementSubmodule.isFogRemovalEnabled(armor)
                ? List.of(new DeviceCapability.PassiveDrain(ArmorOverloadRules.NIGHT_VISION_PASSIVE_DRAIN_FE))
                : List.of();
    }
}
