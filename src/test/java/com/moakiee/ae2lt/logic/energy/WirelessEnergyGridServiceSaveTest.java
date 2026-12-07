package com.moakiee.ae2lt.logic.energy;

import static org.junit.jupiter.api.Assertions.assertEquals;

import appeng.api.networking.IGridNode;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

class WirelessEnergyGridServiceSaveTest {
    @Test
    @SuppressWarnings("unchecked")
    void detachedNodeExportsItsClaimWithoutTransferringTheServerBudget() throws ReflectiveOperationException {
        var service = new WirelessEnergyGridService();
        var node = (IGridNode) Proxy.newProxyInstance(IGridNode.class.getClassLoader(),
                new Class<?>[] {IGridNode.class}, (proxy, method, args) -> {
                    if (method.getName().equals("getLevel")) return null;
                    throw new AssertionError("Unexpected node access: " + method.getName());
                });
        var claimId = UUID.randomUUID();
        var claims = WirelessEnergyGridService.class.getDeclaredField("claims");
        claims.setAccessible(true);
        ((Map<IGridNode, UUID>) claims.get(service)).put(node, claimId);
        var saved = new CompoundTag();

        service.saveNodeData(node, saved);

        assertEquals(Set.of("ae2ltEnergyClaim"), saved.getAllKeys());
        assertEquals(claimId, saved.getUUID("ae2ltEnergyClaim"));
    }
}
