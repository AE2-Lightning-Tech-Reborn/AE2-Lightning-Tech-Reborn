package com.moakiee.ae2lt.event;

import static org.junit.jupiter.api.Assertions.assertEquals;

import appeng.parts.PartPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

class FrequencyCardAutoConnectTargetTest {
    private final PartPlacement.Placement placement = new PartPlacement.Placement(new BlockPos(4, 5, 6), Direction.SOUTH);

    @Test
    void usesResolvedPlacementPositionAndSide() {
        var target = FrequencyCardAutoConnectTarget.fromPartPlacement(placement, false);
        assertEquals(placement.pos(), target.pos());
        assertEquals(Direction.SOUTH, target.side());
        assertEquals("south", target.storageSideName());
    }

    @Test
    void cablePartsAreStoredInTheCenterSlot() {
        var target = FrequencyCardAutoConnectTarget.fromPartPlacement(placement, true);
        assertEquals(Direction.SOUTH, target.side());
        assertEquals("", target.storageSideName());
    }
}
