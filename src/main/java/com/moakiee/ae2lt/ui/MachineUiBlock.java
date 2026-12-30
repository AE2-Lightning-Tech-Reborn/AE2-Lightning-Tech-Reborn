package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;

/** A block whose block entity opens its machine UI through LDLib's block UI menu type. */
public interface MachineUiBlock extends BlockUIMenuType.BlockUI {
    @Override
    default ModularUI createUI(BlockUIMenuType.BlockUIHolder holder) {
        var blockEntity = holder.player.level().getBlockEntity(holder.pos);
        if (blockEntity instanceof MachineUiHost host) {
            return host.createUi(holder.player);
        }
        throw new IllegalStateException("No machine UI host at " + holder.pos);
    }

    /** Same reach as the AE2 menus this replaces: the block must still be there and within 8 blocks. */
    @Override
    default boolean stillValid(BlockUIMenuType.BlockUIHolder holder) {
        return BlockUIMenuType.BlockUI.super.stillValid(holder)
                && holder.player.distanceToSqr(holder.pos.getX() + 0.5D, holder.pos.getY() + 0.5D,
                        holder.pos.getZ() + 0.5D) <= 64.0D;
    }
}
