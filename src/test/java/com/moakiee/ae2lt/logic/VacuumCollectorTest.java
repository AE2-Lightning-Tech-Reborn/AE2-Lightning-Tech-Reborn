package com.moakiee.ae2lt.logic;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class VacuumCollectorTest {
    @Test
    void stepValidationAndAxisActions() {
        var collector = new VacuumCollector();
        assertEquals(VacuumArea.DEFAULT, VacuumCollector.area(collector.status(false, false)));
        assertFalse(VacuumCollector.showing(collector.status(false, false)));
        assertEquals(0, VacuumCollector.redstone(collector.status(false, false)));

        assertThrows(IllegalArgumentException.class, () -> VacuumCollector.step(-1, 1));
        assertThrows(IllegalArgumentException.class, () -> VacuumCollector.step(VacuumArea.VALUES, 1));
        assertThrows(IllegalArgumentException.class, () -> VacuumCollector.step(0, 0));
        assertThrows(IllegalArgumentException.class, () -> VacuumCollector.step(0, 6));
        assertThrows(IllegalArgumentException.class, () -> VacuumCollector.step(0, -6));

        assertTrue(collector.action(VacuumCollector.step(0, 5)));
        assertEquals(14, VacuumCollector.area(collector.status(false, false)).sizeX());
        assertTrue(collector.action(VacuumCollector.step(3, -5)));
        assertEquals(-5, VacuumCollector.area(collector.status(false, false)).offsetX());

        // Reaching a bound makes further steps in that direction return false.
        for (int i = 0; i < 10; i++) collector.action(VacuumCollector.step(3, -5));
        assertEquals(-VacuumArea.MAX_OFFSET, VacuumCollector.area(collector.status(false, false)).offsetX());
        assertFalse(collector.action(VacuumCollector.step(3, -1)));

        // Redstone cycles 0 -> 1 -> 2 -> 0 and SHOW toggles independently of RESET.
        assertTrue(collector.action(VacuumCollector.REDSTONE));
        assertEquals(1, VacuumCollector.redstone(collector.status(false, false)));
        assertTrue(collector.action(VacuumCollector.REDSTONE));
        assertEquals(2, VacuumCollector.redstone(collector.status(false, false)));
        assertTrue(collector.action(VacuumCollector.REDSTONE));
        assertEquals(0, VacuumCollector.redstone(collector.status(false, false)));
        assertTrue(collector.action(VacuumCollector.SHOW));
        assertTrue(VacuumCollector.showing(collector.status(false, false)));
        assertTrue(collector.action(VacuumCollector.RESET));
        assertEquals(VacuumArea.DEFAULT, VacuumCollector.area(collector.status(false, false)));
        assertTrue(VacuumCollector.showing(collector.status(false, false)));
        assertFalse(collector.action(-1));
        assertFalse(collector.action(9999));
    }

    @Test
    void nbtPersistenceAndCorruptionGuards() {
        var collector = new VacuumCollector();
        collector.action(VacuumCollector.ITEMS);
        collector.action(VacuumCollector.REDSTONE);
        collector.action(VacuumCollector.SHOW);
        collector.action(VacuumCollector.step(1, 5));
        collector.action(VacuumCollector.step(4, -5));
        long expected = collector.status(false, false);

        var tag = new CompoundTag();
        collector.save(tag);
        tag.putLong("vacuumRemainder", -99); // negative remainder must clamp to 0

        var restored = new VacuumCollector();
        restored.load(tag);
        assertEquals(expected, restored.status(false, false));
        assertFalse(restored.hasPending());

        // Legacy int format
        var legacy = new CompoundTag();
        legacy.putInt("vacuum", 3 | (4 << 2) | (3 << 6) | (2 << 10));
        restored.loadSettings(legacy);
        assertEquals(new VacuumArea(9, 7, 9, 0, 0, 0), VacuumCollector.area(restored.status(false, false)));
        assertEquals(2, VacuumCollector.redstone(restored.status(false, false)));

        // Corrupt long (bad redstone 3 or out-of-range bits) is ignored
        long before = restored.status(false, false);
        var corrupt = new CompoundTag();
        corrupt.putLong("vacuum", before | (3L << 10));
        restored.loadSettings(corrupt);
        assertEquals(before, restored.status(false, false));
        corrupt.putLong("vacuum", -1L);
        restored.loadSettings(corrupt);
        assertEquals(before, restored.status(false, false));
    }
}
