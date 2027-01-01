package com.moakiee.ae2lt.item;

import java.util.ArrayList;
import java.util.List;

import com.moakiee.ae2lt.celestweave.ArmorOverloadRules;
import com.moakiee.ae2lt.celestweave.ArmorPart;
import com.moakiee.ae2lt.celestweave.MekanismProtectionRules;
import com.moakiee.ae2lt.celestweave.module.PurificationSubmodule;
import com.moakiee.ae2lt.config.AE2LTCommonConfig;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.integration.EquipmentIntegrations;

public final class PurificationSubmoduleItem extends AbstractSingleArmorSubmoduleItem {

    public PurificationSubmoduleItem(Properties properties) {
        super(properties, ArmorPart.CHEST, PurificationSubmodule.INSTANCE, stack -> {
            var capabilities = new ArrayList<DeviceCapability>();
            capabilities.add(new DeviceCapability.PurificationTuning(
                    AE2LTCommonConfig.overloadArmorPurificationPeriodTicks(), Integer.MAX_VALUE));
            capabilities.add(new DeviceCapability.PassiveDrain(ArmorOverloadRules.PURIFICATION_PASSIVE_DRAIN_FE));
            if (EquipmentIntegrations.MEKANISM) {
                capabilities.add(new DeviceCapability.DamageTypeImmunity(MekanismProtectionRules.RADIATION));
            }
            return List.copyOf(capabilities);
        });
    }
}
