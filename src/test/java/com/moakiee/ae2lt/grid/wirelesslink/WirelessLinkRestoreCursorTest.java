package com.moakiee.ae2lt.grid.wirelesslink;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class WirelessLinkRestoreCursorTest {
    private static WirelessLink device(int id) {
        return WirelessLink.createDevice(new UUID(0, id), 7, "minecraft:overworld", id,
                "ae2:interface", "ae2:interface", new UUID(1, id), 0);
    }

    @Test
    void removingAndReaddingAnIdDoesNotReviveItsOldRestoreSlot() {
        var index = new WirelessLinkIndex();
        var first = device(0);
        var second = device(1);
        var third = device(2);
        index.put(first);
        index.put(second);
        index.remove(first.linkId());
        var readded = first.withState(WirelessLinkState.CONNECTED, 123);
        index.put(readded);
        index.put(third);
        assertEquals(List.of(second, readded, third), index.nextBatch(4));
        assertEquals(List.of(second), index.nextBatch(1));
    }

    @Test
    void cleanupAfterManyRemovalsContinuesAtTheNextUnvisitedLink() {
        var index = new WirelessLinkIndex();
        for (int i = 0; i < 512; i++) index.put(device(i));
        assertEquals(200, index.nextBatch(200).size());
        for (int i = 0; i < 128; i++) index.remove(device(i).linkId());
        assertEquals(List.of(device(200), device(201)), index.nextBatch(2));
    }

    @Test
    void cursorSurvivesRemovalOfBothNeighboursGrowthAndWrapAround() {
        var index = new WirelessLinkIndex();
        for (int i = 0; i < 5; ++i) index.put(device(i));
        var batch = index.nextBatch(2);
        index.remove(device(1).linkId());
        index.remove(device(2).linkId());
        var updated = device(3).withState(WirelessLinkState.CONNECTED, 100L);
        index.put(updated);
        for (int i = 5; i < 300; i++) index.put(device(i));
        assertEquals(List.of(updated, device(4)), index.nextBatch(2));
        assertEquals(List.of(device(0), device(1)), batch, "detached batch");
        for (int i = 299; i >= 3; --i) index.remove(device(i).linkId());
        assertTrue(index.nextBatch(0).isEmpty());
        assertEquals(List.of(device(0)), index.nextBatch(2));
        index.remove(device(0).linkId());
        assertTrue(index.nextBatch(1).isEmpty());
        index.put(device(7));
        index.clear();
        index.put(device(8));
        assertEquals(List.of(device(8)), index.nextBatch(1));
    }

    @Test
    void mixedUpdatesAndRestoresMatchAListWithANextPosition() {
        var random = new Random(0x4c54);
        var index = new WirelessLinkIndex();
        var order = new ArrayList<WirelessLink>();
        int next = 0;
        for (int i = 0; i < 5000; i++) {
            var link = device(random.nextInt(128));
            var previous = index.get(link.linkId());
            int position = previous == null ? -1 : order.indexOf(previous);
            switch (random.nextInt(6)) {
                case 0, 1 -> {
                    var updated = link.withState(WirelessLinkState.CONNECTED, i);
                    index.put(updated);
                    if (position < 0) order.add(updated);
                    else order.set(position, updated);
                }
                case 2, 3 -> {
                    assertEquals(previous, index.remove(link.linkId()));
                    if (position >= 0) {
                        order.remove(position);
                        if (position < next) next--;
                    }
                }
                default -> {
                    int requested = random.nextInt(96) - 2;
                    var expected = new ArrayList<WirelessLink>();
                    for (int j = 0; j < Math.min(requested, order.size()); j++) {
                        if (next == order.size()) next = 0;
                        expected.add(order.get(next++));
                    }
                    assertEquals(expected, index.nextBatch(requested), "step " + i);
                }
            }
        }
    }
}
