package com.moakiee.ae2lt.event;

import appeng.parts.PartPlacement;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

record FrequencyCardAutoConnectTarget(BlockPos pos, Direction side, String storageSideName) {
    static FrequencyCardAutoConnectTarget fromPartPlacement(PartPlacement.Placement placement, boolean cable) {
        // A cable occupies the centre slot even when placed against a face.
        return new FrequencyCardAutoConnectTarget(placement.pos(), placement.side(),
                cable ? "" : placement.side().getName());
    }
}
