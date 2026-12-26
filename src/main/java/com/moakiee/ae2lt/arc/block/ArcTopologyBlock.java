package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

/**
 * Base block class for World Arc Processing blocks that notify the dimension topology cache on change.
 */
public class ArcTopologyBlock extends Block {
    public ArcTopologyBlock(Properties properties) {
        this(properties, PushReaction.BLOCK);
    }

    protected ArcTopologyBlock(Properties properties, PushReaction reaction) {
        super(properties.pushReaction(reaction));
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!oldState.is(state.getBlock()) || affectsArcTopology(oldState, state)) {
            ArcTopologyHooks.notifyBlockChanged(level, pos);
        }
    }

    /**
     * Subclasses override when a BlockState property change alters physical arc topology
     * (e.g. electrode facing or prism orientation). Pure visual properties (POWERED, ACTIVE,
     * SURGE, SHORTED, HEAT) return false so steady-state ticks trigger ZERO topology rebuilds.
     */
    protected boolean affectsArcTopology(BlockState oldState, BlockState newState) {
        return false;
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock())) {
            ArcTopologyHooks.notifyBlockChanged(level, pos);
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }
}
