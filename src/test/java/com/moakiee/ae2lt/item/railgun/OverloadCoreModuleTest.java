package com.moakiee.ae2lt.item.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.energy.LightningCompensationPolicy;

class OverloadCoreModuleTest {
    @Test
    void chargeAndCompensationStaySeparateAndMatchTargetDevices() {
        assertTrue(RailgunModuleRules.accepts(
                RailgunModuleType.CHARGE,
                DeviceKind.RAILGUN,
                DeviceSlotType.CHARGE));
        assertFalse(RailgunModuleRules.accepts(
                RailgunModuleType.CHARGE,
                DeviceKind.TIANGONG,
                DeviceSlotType.CHARGE));
        assertFalse(RailgunModuleRules.accepts(
                RailgunModuleType.CHARGE,
                DeviceKind.CELESTWEAVE_CORE,
                DeviceSlotType.CHEST_MODULE));
        assertEquals(1, RailgunModuleRules.maxInstallAmount(RailgunModuleType.CHARGE));
        assertTrue(RailgunModuleRules.capabilitiesFor(RailgunModuleType.CHARGE).isEmpty());

        for (var kind : DeviceKind.values()) {
            assertEquals(1, RailgunModuleRules.installLimit(RailgunModuleType.LIGHTNING_COMPENSATION, kind));
            assertTrue(RailgunModuleRules.accepts(
                    RailgunModuleType.LIGHTNING_COMPENSATION,
                    kind,
                    kind.moduleSlot(DeviceSlotType.COMPENSATION)));
        }
        assertEquals(1, RailgunModuleRules.maxInstallAmount(RailgunModuleType.LIGHTNING_COMPENSATION));
    }

    @Test
    void declaresTheSharedSixteenToOneLightningCompensationCapability() {
        assertEquals(
                16,
                LightningCompensationPolicy.bestRatio(
                        RailgunModuleRules.capabilitiesFor(RailgunModuleType.LIGHTNING_COMPENSATION)));
    }
}
