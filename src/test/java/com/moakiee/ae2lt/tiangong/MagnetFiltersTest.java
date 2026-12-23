package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;

import com.google.gson.JsonObject;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import net.minecraft.resources.ResourceLocation;

final class MagnetFiltersTest {
    private static final ResourceLocation DIAMOND = new ResourceLocation("minecraft", "diamond");
    private static final ResourceLocation OTHER = new ResourceLocation("example", "diamond");

    @Test
    void emptyBlacklistsPreserveOldBehaviorAndModesAreIndependent() {
        var defaults = MagnetFilters.CODEC.parse(JsonOps.INSTANCE, new JsonObject()).result().orElseThrow();
        assertEquals(MagnetFilters.DEFAULT, defaults);
        assertTrue(defaults.pickup().allows(DIAMOND));
        assertTrue(defaults.insert().allows(DIAMOND));
        var filtered = defaults.edit(MagnetFilters.TOGGLE_PICKUP, MagnetFilters.EMPTY);
        assertFalse(filtered.pickup().allows(DIAMOND));
        assertTrue(filtered.insert().allows(DIAMOND));
        filtered = filtered.edit(0, DIAMOND).edit(27, DIAMOND);
        assertTrue(filtered.pickup().allows(DIAMOND));
        assertFalse(filtered.pickup().allows(OTHER));
        assertFalse(filtered.insert().allows(DIAMOND));
        assertTrue(filtered.insert().allows(OTHER));
        var whitelist = filtered.edit(MagnetFilters.TOGGLE_INSERT, MagnetFilters.EMPTY);
        assertEquals(filtered.pickup(), whitelist.pickup());
        assertTrue(whitelist.insert().allows(DIAMOND));
        assertFalse(whitelist.insert().allows(OTHER));
    }

    @Test
    void copiesAndSwapPreserveModesAndDoNotShareMutableSlots() {
        var original = MagnetFilters.DEFAULT.edit(MagnetFilters.TOGGLE_INSERT, MagnetFilters.EMPTY)
                .edit(26, DIAMOND).edit(27, OTHER);
        var down = original.edit(MagnetFilters.COPY_TO_INSERT, MagnetFilters.EMPTY);
        assertEquals(original.pickup().slots(), down.insert().slots());
        assertTrue(down.insert().whitelist());
        var up = original.edit(MagnetFilters.COPY_TO_PICKUP, MagnetFilters.EMPTY);
        assertEquals(original.insert().slots(), up.pickup().slots());
        assertFalse(up.pickup().whitelist());
        assertEquals(OTHER, up.edit(27, MagnetFilters.EMPTY).pickup().item(0));
        var swapped = original.edit(MagnetFilters.SWAP, MagnetFilters.EMPTY);
        assertEquals(OTHER, swapped.pickup().item(0));
        assertEquals(DIAMOND, swapped.insert().item(26));
        assertFalse(swapped.pickup().whitelist());
        assertTrue(swapped.insert().whitelist());
        assertEquals(original, swapped.edit(MagnetFilters.SWAP, MagnetFilters.EMPTY));
    }

    @Test
    void bothGridsRoundTripWithHolesAndCannotGrowBeyond27Slots() {
        var filters = MagnetFilters.DEFAULT.edit(26, DIAMOND).edit(53, OTHER);
        var encoded = MagnetFilters.CODEC.encodeStart(JsonOps.INSTANCE, filters).result().orElseThrow();
        var roundTrip = MagnetFilters.CODEC.parse(JsonOps.INSTANCE, encoded).result().orElseThrow();
        assertEquals(filters, roundTrip);
        assertEquals(MagnetFilters.EMPTY, roundTrip.pickup().item(25));
        assertEquals(MagnetFilters.DEFAULT, roundTrip.edit(26, MagnetFilters.EMPTY).edit(53, MagnetFilters.EMPTY));
        assertThrows(IllegalArgumentException.class, () -> filters.edit(54, DIAMOND));
        assertThrows(IllegalArgumentException.class, () -> filters.edit(-6, DIAMOND));
        assertThrows(IllegalArgumentException.class, () -> new MagnetFilters.Rule(false, Collections.nCopies(28, DIAMOND)));
        assertThrows(UnsupportedOperationException.class, () -> filters.insert().slots().clear());
    }
}
