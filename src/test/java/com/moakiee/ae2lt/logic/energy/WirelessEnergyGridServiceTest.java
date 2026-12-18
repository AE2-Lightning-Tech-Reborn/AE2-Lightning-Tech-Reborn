package com.moakiee.ae2lt.logic.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.lang.reflect.Proxy;

import org.junit.jupiter.api.Test;

import appeng.api.networking.IGridNode;
import net.minecraft.nbt.CompoundTag;

class WirelessEnergyGridServiceTest {
    @Test
    void detachedNodeSavePreservesClaimWithoutExportingMigrationBudget() throws Exception {
        var service = new WirelessEnergyGridService();
        var node = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[] {IGridNode.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getOwner", "getLevel" -> null;
                    default -> throw new AssertionError("Unexpected node operation: " + method.getName());
                });
        var claimIdMethod = WirelessEnergyGridService.class.getDeclaredMethod("claimId", IGridNode.class);
        claimIdMethod.setAccessible(true);
        var claimId = claimIdMethod.invoke(service, node);
        var data = new CompoundTag();

        service.saveNodeData(node, data);

        assertEquals(claimId, data.getUUID("ae2ltEnergyClaim"));
        assertFalse(data.contains("ae2ltEnergyTickBudget"));
    }
}
