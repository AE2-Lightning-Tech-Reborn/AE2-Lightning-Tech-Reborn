package com.moakiee.ae2lt.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.UUID;

import com.moakiee.ae2lt.client.frequency.ClientFrequencyCache;
import io.netty.buffer.Unpooled;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import org.junit.jupiter.api.Test;

class FrequencyPinsTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @Test
    void twoPlayersKeepIndependentOrderAcrossSaveAndDeletion() {
        var alice = new UUID(0, 1);
        var bob = new UUID(0, 2);
        var world = new CompoundTag();
        var frequencies = new ListTag();
        for (int id : List.of(3, 7, 12)) {
            var frequency = new CompoundTag();
            frequency.putInt(WirelessFrequency.TAG_ID, id);
            com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(frequency, WirelessFrequency.TAG_OWNER, alice);
            frequencies.add(frequency);
        }
        world.put("frequencies", frequencies);
        var manager = new WirelessFrequencyManager(world, RegistryAccess.EMPTY);
        manager.togglePin(alice, 12);
        manager.togglePin(alice, 3);
        manager.togglePin(alice, 7);
        manager.togglePin(alice, 7); // Both clicks count even if no menu sync occurs between them.
        manager.togglePin(bob, 7);
        manager.togglePin(bob, 12);
        manager.togglePin(bob, 99); // A channel deleted before the click reached the server.
        assertEquals(List.of(12, 3), manager.getPins(alice).ids());
        manager.togglePin(alice, 12);
        manager.togglePin(alice, 12);
        manager.getFrequency(12).setName("Renamed");

        var reloaded = new WirelessFrequencyManager(manager.save(new CompoundTag(), RegistryAccess.EMPTY), RegistryAccess.EMPTY);
        assertEquals(List.of(3, 12), reloaded.getPins(alice).ids());
        assertEquals(List.of(7, 12), reloaded.getPins(bob).ids());
        assertTrue(reloaded.deleteFrequency(12, null));
        assertEquals(List.of(3), reloaded.getPins(alice).ids());
        assertEquals(List.of(7), reloaded.getPins(bob).ids());
    }

    @Test
    void syncedPinsOnlyReorderExistingRowsAndLeaveOrdinaryRowsInIdOrder() {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), RegistryAccess.EMPTY);
        try {
            new FrequencyPins(List.of(12, 99, 3)).writeToPacket(buffer);
            var pins = new FrequencyPins(buffer);
            for (int id : List.of(7, 12, 3, 5)) {
                ClientFrequencyCache.upsertFrequency(id, "Channel " + id, 0, new UUID(0, 1), FrequencySecurityLevel.PUBLIC);
            }
            assertEquals(List.of(12, 3, 5, 7), ClientFrequencyCache.getAllFrequenciesSorted(pins.ids()).stream()
                    .map(ClientFrequencyCache.CachedFrequency::id).toList());
            assertEquals(List.of(3, 5, 7, 12), ClientFrequencyCache.getAllFrequenciesSorted().stream()
                    .map(ClientFrequencyCache.CachedFrequency::id).toList());
        } finally {
            buffer.release();
            ClientFrequencyCache.clear();
        }
    }
}
