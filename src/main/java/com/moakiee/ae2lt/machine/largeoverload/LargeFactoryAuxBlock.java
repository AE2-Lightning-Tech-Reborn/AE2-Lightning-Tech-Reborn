package com.moakiee.ae2lt.machine.largeoverload;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.moakiee.ae2lt.ui.MachineUiBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public final class LargeFactoryAuxBlock extends LargeFactoryPartBlock implements EntityBlock, MachineUiBlock {
    public LargeFactoryAuxBlock(Properties properties, LargeFactoryComponent component) { super(properties, component); }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new LargeFactoryAuxBlockEntity(pos, state); }
    @Override public boolean stillValid(BlockUIMenuType.BlockUIHolder holder) {
        return !holder.player.isSpectator() && MachineUiBlock.super.stillValid(holder);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return LargeFactoryUi.open(level, pos, player);
    }
    @Override protected void onBeforePartRemoved(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof LargeFactoryAuxBlockEntity hatch && !level.isClientSide) hatch.dropContents();
    }
}
