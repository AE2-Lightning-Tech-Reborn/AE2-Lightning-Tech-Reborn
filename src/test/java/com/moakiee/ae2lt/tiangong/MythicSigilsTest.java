package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.NbtOps;

final class MythicSigilsTest {
    @Test
    void legacyStagesKeepExactlyTheSigilsAlreadyPaidFor() {
        assertEquals(MythicSigils.NONE, MythicSigils.CODEC.parse(NbtOps.INSTANCE, IntTag.valueOf(0)).getOrThrow());
        assertEquals(new MythicSigils(true, 0), MythicSigils.CODEC.parse(NbtOps.INSTANCE, IntTag.valueOf(1)).getOrThrow());
        assertEquals(new MythicSigils(true, 1), MythicSigils.CODEC.parse(NbtOps.INSTANCE, IntTag.valueOf(2)).getOrThrow());
        assertTrue(MythicSigils.CODEC.parse(NbtOps.INSTANCE, IntTag.valueOf(3)).isError());
    }

    @Test
    void supremacyAndMaliceRoundTripIndependently() {
        for (int count = 0; count <= 7; count++) {
            for (boolean supreme : new boolean[] {false, true}) {
                var installed = new MythicSigils(supreme, count);
                var encoded = MythicSigils.CODEC.encodeStart(NbtOps.INSTANCE, installed).getOrThrow();
                assertEquals(installed, MythicSigils.CODEC.parse(NbtOps.INSTANCE, encoded).getOrThrow());
            }
        }
    }

    @Test
    void onlyActiveMaliceUsesExtraSlotsUntilSupremacy() {
        var malice = new MythicSigils(false, 3);
        assertEquals(0, malice.extraSlots(0));
        assertEquals(3, malice.extraSlots(3));
        assertEquals(3, malice.usableMalice(5));
        assertEquals(2, malice.usableMalice(2));
        assertEquals(0, malice.usableMalice(0));
        var both = new MythicSigils(true, 3);
        assertEquals(0, both.extraSlots(3));
        assertEquals(3, both.usableMalice(0));
        assertEquals(0, new MythicSigils(true, 0).usableMalice(7));
    }
}
