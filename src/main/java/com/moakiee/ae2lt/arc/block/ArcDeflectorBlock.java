package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

public final class ArcDeflectorBlock extends ArcRedstoneBlock {
    public ArcDeflectorBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.SLASH));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ArcPrismBlock.PRISM_KIND);
    }
}
