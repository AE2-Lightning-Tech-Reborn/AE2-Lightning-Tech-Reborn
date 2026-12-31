package com.moakiee.ae2lt.celestweave.module;

import java.util.List;
import java.util.function.Consumer;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;

/** One item may expose different controls on different pieces of armor. */
public interface ArmorFunctions extends OverloadDeviceModuleItem {
    void collectSubmodules(ArmorPart part, ItemStack stack, Consumer<CelestweaveArmorSubmodule> output);

    /** Gameplay and passive billing both query just the enabled function. */
    default List<DeviceCapability> armorCapabilities(LivingEntity wearer, ItemStack armor, ItemStack module,
            CelestweaveArmorSubmodule function) {
        return capabilities(module);
    }
}
