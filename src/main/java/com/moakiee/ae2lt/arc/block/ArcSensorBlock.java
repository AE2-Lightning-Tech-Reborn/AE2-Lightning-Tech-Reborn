package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.blockentity.ArcSensorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;

public final class ArcSensorBlock extends ArcTopologyBlock implements EntityBlock {
    public ArcSensorBlock(Properties properties) {
        super(properties);
    }

    @Override
    public ArcSensorBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArcSensorBlockEntity(pos, state);
    }

    @Override
    protected boolean isSignalSource(BlockState state) {
        return true;
    }

    @Override
    protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
        return level.getBlockEntity(pos) instanceof ArcSensorBlockEntity sensor ? sensor.signal() : 0;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        boolean powered = !state.is(replacement.getBlock()) && getSignal(state, level, pos, Direction.UP) != 0;
        super.onRemove(state, level, pos, replacement, moved);
        if (powered) level.updateNeighborsAt(pos, this);
    }
}
