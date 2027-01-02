package com.moakiee.ae2lt.item.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;

class RailgunRangeModuleTest {

    @Test
    void installsAtMostTwoRangeModulesOnTheRailgun() {
        assertEquals(2, RailgunModuleRules.maxInstallAmount(RailgunModuleType.DISTANCE));
        assertTrue(RailgunModuleRules.accepts(
                RailgunModuleType.DISTANCE,
                DeviceKind.RAILGUN,
                DeviceSlotType.RANGE));
        assertTrue(RailgunModuleRules.accepts(
                RailgunModuleType.DISTANCE,
                DeviceKind.CELESTWEAVE_CORE,
                DeviceSlotType.CHEST_MODULE));
    }

    @Test
    void tuningUsesTheActualDeviceAndSlot() {
        for (var type : java.util.List.of(RailgunModuleType.SPEED, RailgunModuleType.DISTANCE)) {
            for (var device : DeviceKind.values()) {
                int expected = switch (device) {
                    case RAILGUN, TIANGONG -> 2;
                    case CELESTWEAVE_OCULUS -> 0;
                    default -> 1;
                };
                assertEquals(expected, RailgunModuleRules.installLimit(type, device));
                assertFalse(RailgunModuleRules.accepts(type, device, DeviceSlotType.HEAD_MODULE));
            }
        }
    }

    @Test
    void eachInstalledUnitContributesOneTwoTimesMultiplier() {
        var capabilities = RailgunModuleRules.capabilitiesFor(RailgunModuleType.DISTANCE);
        assertEquals(1, capabilities.size());
        var range = assertInstanceOf(DeviceCapability.RangeMultiplier.class, capabilities.get(0));
        assertEquals(2.0D, range.factor());
    }
}
