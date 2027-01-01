package com.moakiee.ae2lt.item;

import java.util.List;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.celestweave.module.CelestweaveArmorSubmodule;
import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.celestweave.module.WaterBreathingSubmodule;


public final class WaterBreathingSubmoduleItem extends AbstractSingleArmorSubmoduleItem {

    public WaterBreathingSubmoduleItem(Properties properties) {
        super(
                properties,
                ArmorPart.HEAD,
                WaterBreathingSubmodule.INSTANCE,
                stack -> List.of());
    }

    @Override
    public List<DeviceCapability> armorCapabilities(LivingEntity wearer, ItemStack armor, ItemStack module,
            CelestweaveArmorSubmodule function) {
        return WaterBreathingSubmodule.INSTANCE.capabilities(wearer, armor);
    }
}
