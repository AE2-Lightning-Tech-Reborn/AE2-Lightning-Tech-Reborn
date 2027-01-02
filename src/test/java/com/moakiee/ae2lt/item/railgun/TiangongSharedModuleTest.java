package com.moakiee.ae2lt.item.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;

class TiangongSharedModuleTest {
    @Test
    void onlySharedModulesAcceptTheirMatchingTiangongSlot() {
        var slots = Map.of(
                RailgunModuleType.LIGHTNING_COMPENSATION, DeviceSlotType.COMPENSATION,
                RailgunModuleType.DISTANCE, DeviceSlotType.RANGE,
                RailgunModuleType.COMPUTE, DeviceSlotType.COMPUTE,
                RailgunModuleType.SPEED, DeviceSlotType.ACCELERATION,
                RailgunModuleType.OVERLOAD_EXECUTION, DeviceSlotType.OVERLOAD_EXECUTION,
                RailgunModuleType.MULTIDIMENSIONAL_EXECUTION, DeviceSlotType.OVERLOAD_EXECUTION,
                RailgunModuleType.MAGNET, DeviceSlotType.MAGNET);
        for (var type : RailgunModuleType.values()) {
            for (var slot : DeviceSlotType.values()) {
                assertEquals(slots.get(type) == slot, RailgunModuleRules.accepts(type, DeviceKind.TIANGONG, slot),
                        type + " in " + slot);
            }
        }
        slots.forEach((type, slot) -> {
            assertTrue(RailgunModuleRules.accepts(type, DeviceKind.RAILGUN, slot));
            int limit = type == RailgunModuleType.COMPUTE
                    || type == RailgunModuleType.SPEED
                    || type == RailgunModuleType.DISTANCE ? 2 : 1;
            assertEquals(limit, RailgunModuleRules.maxInstallAmount(type));
        });
    }
}
