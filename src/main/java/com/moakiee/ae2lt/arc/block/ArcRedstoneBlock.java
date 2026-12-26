package com.moakiee.ae2lt.arc.block;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** The indicator follows redstone immediately. Ray tracing samples the actual input at settlement. */
public class ArcRedstoneBlock extends ArcTopologyBlock {
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");

    public ArcRedstoneBlock(Properties properties) {
        super(properties.noOcclusion());
        registerDefaultState(defaultBlockState().setValue(ACTIVE, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ACTIVE);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!oldState.is(this)) updateIndicator(level, pos, state);
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, net.minecraft.world.level.redstone.Orientation orientation, boolean moved) {
        updateIndicator(level, pos, state);
    }

    private void updateIndicator(Level level, BlockPos pos, BlockState state) {
        if (level.isClientSide()) return;
        boolean powered = level.hasNeighborSignal(pos);
        if (state.getValue(ACTIVE) != powered) {
            level.setBlock(pos, state.setValue(ACTIVE, powered), Block.UPDATE_CLIENTS);
        }
    }
}
