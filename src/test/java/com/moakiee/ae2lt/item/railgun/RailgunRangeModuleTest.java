package com.moakiee.ae2lt.item.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;

class RailgunRangeModuleTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {

    @Test
    void installsAtMostTwoRangeModulesOnTheRailgun() {
        assertEquals(2, RailgunModuleItem.maxInstallAmount(RailgunModuleType.DISTANCE));
        assertTrue(RailgunModuleItem.accepts(
                RailgunModuleType.DISTANCE,
                DeviceKind.RAILGUN,
                DeviceSlotType.RANGE));
        assertTrue(RailgunModuleItem.accepts(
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
                assertEquals(expected, RailgunModuleItem.limit(type, device));
                assertFalse(RailgunModuleItem.accepts(type, device, DeviceSlotType.HEAD_MODULE));
            }
        }
    }

    @Test
    void eachInstalledUnitContributesOneTwoTimesMultiplier() {
        var capabilities = RailgunModuleItem.capabilitiesFor(RailgunModuleType.DISTANCE);
        assertEquals(1, capabilities.size());
        var range = assertInstanceOf(DeviceCapability.RangeMultiplier.class, capabilities.getFirst());
        assertEquals(2.0D, range.factor());
    }
}
