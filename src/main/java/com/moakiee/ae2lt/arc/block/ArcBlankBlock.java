package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.PushReaction;

/**
 * Arc-permeable raw blank block (T1-T5).
 * Zero BE; optional HEAT (0=cold, 1=preheating, 2=excited) drives client visual glow without per-block ticking.
 */
public class ArcBlankBlock extends ArcTopologyBlock {
    public static final IntegerProperty HEAT = IntegerProperty.create("heat", 0, 2);

    private final boolean supportsPreheatVisual;

    private final boolean coldGapExempt;

    public ArcBlankBlock(Properties properties, boolean supportsPreheatVisual) {
        this(properties, supportsPreheatVisual, false);
    }

    public boolean coldGapExempt() {
        return coldGapExempt;
    }

    public ArcBlankBlock(Properties properties, boolean supportsPreheatVisual, boolean coldGapExempt) {
        super(properties.noOcclusion(), PushReaction.PUSH_PULL);
        this.coldGapExempt = coldGapExempt;
        this.supportsPreheatVisual = supportsPreheatVisual;
        registerDefaultState(stateDefinition.any().setValue(HEAT, 0));
    }

    public boolean supportsPreheatVisual() {
        return supportsPreheatVisual;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(HEAT);
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        if (!level.isClientSide() && !oldState.is(this) && state.getValue(HEAT) != 0) {
            level.setBlock(pos, state.setValue(HEAT, 0), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level, BlockPos pos, boolean movedByPiston) {
        ArcTopologyHooks.notifyBlankRemoved(level, pos);
        super.affectNeighborsAfterRemoval(state, level, pos, movedByPiston);
    }
}
