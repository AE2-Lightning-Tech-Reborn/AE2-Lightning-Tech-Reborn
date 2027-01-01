package com.moakiee.ae2lt.integration.adastra;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;

import earth.terrarium.adastra.api.events.AdAstraEvents;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.WaterBreathingSubmodule;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;

public final class AdAstraLifeSupport {
    private AdAstraLifeSupport() {}

    public static void register() {
        AdAstraEvents.EntityOxygenEvent.register((entity, ambient) -> ambient || hasLifeSupport(entity, WaterBreathingSubmodule.OXYGEN));
        AdAstraEvents.HotTemperatureTickEvent.register((level, wearer) -> !hasLifeSupport(wearer, WaterBreathingSubmodule.TEMPERATURE));
        AdAstraEvents.ColdTemperatureTickEvent.register((level, wearer) -> !hasLifeSupport(wearer, WaterBreathingSubmodule.TEMPERATURE));
    }

    private static boolean hasLifeSupport(Entity entity, String key) {
        if (!(entity instanceof LivingEntity wearer)) return false;
        var helmet = CelestweaveEquipmentAccess.findArmor(wearer, EquipmentSlot.HEAD);
        var module = WaterBreathingSubmodule.INSTANCE;
        if (helmet.isEmpty() || !module.supplies(helmet, key)) return false;
        if (entity.level().isClientSide()) {
            return module.isInstalled(helmet, entity.level().registryAccess())
                    && CelestweaveArmorState.isSubmoduleActiveClient(helmet, module, entity.level().getGameTime());
        }
        return CelestweaveArmorState.isSubmoduleRuntimeActive(helmet, module.id());
    }
}
