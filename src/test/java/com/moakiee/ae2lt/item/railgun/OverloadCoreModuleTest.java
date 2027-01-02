package com.moakiee.ae2lt.item.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.energy.LightningCompensationPolicy;

class OverloadCoreModuleTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @Test
    void chargeIsExclusiveToTheGunAndIndependentOfCompensation() {
        for (var kind : DeviceKind.values()) {
            assertEquals(kind == DeviceKind.RAILGUN ? 1 : 0, RailgunModuleItem.limit(RailgunModuleType.CHARGE, kind));
            assertEquals(1, RailgunModuleItem.limit(RailgunModuleType.LIGHTNING_COMPENSATION, kind));
            assertFalse(RailgunModuleItem.accepts(RailgunModuleType.CHARGE, kind, DeviceSlotType.CORE));
        }
        assertEquals(0, LightningCompensationPolicy.bestRatio(RailgunModuleItem.capabilitiesFor(RailgunModuleType.CHARGE)));
        var capabilities = RailgunModuleItem.capabilitiesFor(RailgunModuleType.LIGHTNING_COMPENSATION);
        int ratio = LightningCompensationPolicy.bestRatio(java.util.Collections.nCopies(4, capabilities.getFirst()));
        assertEquals(16, ratio);
        var payment = LightningCompensationPolicy.plan(0, 5, 32, 3, ratio);
        assertTrue(payment.canPay());
        assertEquals(3, payment.extremeHighVoltageToConsume());
        assertEquals(32, payment.highVoltageToConsume());
        assertFalse(LightningCompensationPolicy.plan(0, 5, 31, 3, ratio).canPay());
    }
}
