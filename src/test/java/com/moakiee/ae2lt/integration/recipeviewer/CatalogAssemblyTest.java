package com.moakiee.ae2lt.integration.recipeviewer;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class CatalogAssemblyTest {
    @Test
    void publishesAnOutOfOrderGenerationOnce() {
        var assembly = new CatalogAssembly();
        assertNull(assembly.accept(1, 2, 3, new byte[]{5}));
        assertNull(assembly.accept(1, 0, 3, new byte[]{1, 2}));
        assertNull(assembly.accept(1, 0, 3, new byte[]{1, 2}));
        assertArrayEquals(new byte[]{1, 2, 3, 4, 5}, assembly.accept(1, 1, 3, new byte[]{3, 4}));
        assertNull(assembly.accept(1, 1, 3, new byte[]{3, 4}));
    }

    @Test
    void aNewGenerationReplacesIncompleteOldData() {
        var assembly = new CatalogAssembly();
        assertNull(assembly.accept(7, 0, 2, new byte[]{1}));
        assertNull(assembly.accept(8, 1, 2, new byte[]{4}));
        assertNull(assembly.accept(7, 1, 2, new byte[]{2}));
        assertArrayEquals(new byte[]{3, 4}, assembly.accept(8, 0, 2, new byte[]{3}));
        assertArrayEquals(new byte[0], assembly.accept(9, 0, 1, new byte[0]));
        assertNull(assembly.accept(8, 0, 1, new byte[]{9}));
    }

    @Test
    void retainsItsOwnCopyOfReceivedParts() {
        var assembly = new CatalogAssembly();
        byte[] first = {1};
        assertNull(assembly.accept(1, 0, 2, first));
        first[0] = 9;
        assertArrayEquals(new byte[]{1, 2}, assembly.accept(1, 1, 2, new byte[]{2}));
    }

    @Test
    void rejectsConflictingDuplicatesAndChangingPartCounts() {
        var assembly = new CatalogAssembly();
        assertNull(assembly.accept(1, 0, 2, new byte[]{1}));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, 0, 2, new byte[]{2}));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, 1, 3, new byte[]{3}));
        assertArrayEquals(new byte[]{1, 3}, assembly.accept(1, 1, 2, new byte[]{3}));
    }

    @Test
    void rejectsInvalidPartBoundsBeforeAllocatingAGeneration() {
        var assembly = new CatalogAssembly();
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, 0, 0, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, -1, 2, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, 2, 2, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, 0,
                LargeFactoryCatalogCodec.MAX_PARTS + 1, new byte[0]));
        assertThrows(IllegalArgumentException.class, () -> assembly.accept(1, 0, 1,
                new byte[LargeFactoryCatalogCodec.PART_BYTES + 1]));
    }

    @Test
    void logoutAllowsTheNextServerToStartAtAnEarlierGeneration() {
        var assembly = new CatalogAssembly();
        assertArrayEquals(new byte[]{1}, assembly.accept(99, 0, 1, new byte[]{1}));
        assertNull(assembly.accept(100, 0, 2, new byte[]{9}));
        assembly.clear();
        assertArrayEquals(new byte[]{2}, assembly.accept(1, 0, 1, new byte[]{2}));
    }
}
