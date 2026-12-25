package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.PushReaction;

/**
 * Formed world-arc product block for T1 Ionized Alloy, T2 Phase Crystal, T3 Phase Core, and T5 Celestial Singularity Core.
 */
public class ArcProductBlock extends ArcTopologyBlock {
    private final ArcProductBehavior behavior;

    public ArcProductBlock(Properties properties, ArcProductBehavior behavior) {
        super(behavior == ArcProductBehavior.IONIZING_CATALYST || behavior == ArcProductBehavior.CONDUCTOR_BRIDGE
                ? properties.pushReaction(PushReaction.PUSH_PULL).noOcclusion()
                : properties.pushReaction(PushReaction.PUSH_PULL));
        this.behavior = behavior;
    }

    public ArcProductBehavior behavior() {
        return behavior;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (behavior == ArcProductBehavior.IONIZING_CATALYST && !oldState.is(state.getBlock())) {
            ArcTopologyHooks.notifyCatalystAdded(level, pos);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (behavior == ArcProductBehavior.IONIZING_CATALYST) {
            ArcTopologyHooks.notifyCatalystRemoved(level, pos);
        }
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
}
