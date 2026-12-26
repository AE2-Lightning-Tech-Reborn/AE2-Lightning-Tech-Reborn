package com.moakiee.ae2lt.logic;

import static org.junit.jupiter.api.Assertions.*;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import org.junit.jupiter.api.Test;

class VacuumAreaTest {
    @Test
    void dimensionsAndOffsetsAreIndependentAndRoundTripAtEveryStep() {
        var initial = new VacuumArea(9, 7, 9, -50, 50, 0);
        for (int i = 0; i < VacuumArea.VALUES; ++i) {
            int min = i < 3 ? 1 : -50;
            int max = i < 3 ? 25 : 50;
            assertEquals(min, initial.adjust(i, Integer.MIN_VALUE).value(i));
            assertEquals(max, initial.adjust(i, Integer.MAX_VALUE).value(i));
            for (int n = min; n <= max; ++n) {
                var next = initial.adjust(i, n - initial.value(i));
                assertEquals(next, VacuumArea.unpack(next.pack()));
                for (int j = 0; j < VacuumArea.VALUES; ++j)
                    assertEquals(i == j ? n : initial.value(j), next.value(j));
            }
        }
    }

    @Test
    void boundingBoxAtSignedOffsetsUsesWholeBlocksAndEvenSpansExtendPositive() {
        var anchor = new BlockPos(-16, 70, 15);
        assertEquals(new AABB(anchor), new VacuumArea(1, 1, 1, 0, 0, 0).bounds(anchor));
        assertEquals(new AABB(-17, 70, 13, -13, 72, 19),
                new VacuumArea(4, 2, 6, 0, 0, 0).bounds(anchor));
        var box = new VacuumArea(25, 25, 25, 50, -50, 50).bounds(anchor);
        assertEquals(new AABB(22, 8, 53, 47, 33, 78), box);
        assertTrue(box.contains(22, 8, 53));
        assertFalse(box.contains(22, 33, 53));
    }

    @Test
    void outOfBoundsDataDoesNotWrapOntoAnotherAxis() {
        assertThrows(IllegalArgumentException.class, () -> new VacuumArea(1, 26, 1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new VacuumArea(1, 1, 1, -51, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> new VacuumArea(1, 1, 1, 0, 0, 51));
        assertThrows(IllegalArgumentException.class, () -> VacuumArea.unpack(1L << VacuumArea.BITS));
        assertThrows(IllegalArgumentException.class, () -> VacuumArea.unpack(127));
    }
}
