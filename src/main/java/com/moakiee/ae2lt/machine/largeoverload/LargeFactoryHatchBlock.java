package com.moakiee.ae2lt.machine.largeoverload;

import appeng.block.AEBaseEntityBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public final class LargeFactoryHatchBlock extends AEBaseEntityBlock<LargeFactoryHatchBlockEntity> implements LargeFactoryRegistration.Part {
    private final LargeFactoryComponent component;
    public LargeFactoryHatchBlock(Properties properties, LargeFactoryComponent component) {
        super(properties);
        this.component = component;
        registerDefaultState(defaultBlockState().setValue(LargeFactoryPartBlock.FORMED, false));
    }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(LargeFactoryPartBlock.FORMED);
    }
    @Override protected RenderShape getRenderShape(BlockState state) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
    }
    @Override protected VoxelShape getOcclusionShape(BlockState state) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? Shapes.empty() : super.getOcclusionShape(state);
    }
    @Override protected boolean propagatesSkylightDown(BlockState state) {
        return state.getValue(LargeFactoryPartBlock.FORMED) || super.propagatesSkylightDown(state);
    }
    @Override protected int getLightDampening(BlockState state) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? 0 : super.getLightDampening(state);
    }
    @Override protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? 1 : super.getShadeBrightness(state, level, pos);
    }
    @Override public LargeFactoryComponent component() { return component; }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return LargeFactoryMenu.open(level, pos, player);
    }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!level.isClientSide() && !oldState.is(state.getBlock()) && state.getValue(LargeFactoryPartBlock.FORMED)
                && !LargeFactoryWorld.isOwned(level, pos)) {
            LargeFactoryControllerBlockEntity.clearFormedVisual(level, pos);
        }
        LargeFactoryWorld.notifyBlockStateChanged(level, pos, oldState, state);
    }
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, net.minecraft.server.level.ServerLevel level,
            BlockPos pos, boolean moved) {
        com.moakiee.ae2lt.machine.largeoverload.LargeFactoryWorld.notifyBlockStateChanged(
                level, pos, state, level.getBlockState(pos));
        super.affectNeighborsAfterRemoval(state, level, pos, moved);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, net.minecraft.world.level.redstone.@org.jspecify.annotations.Nullable Orientation orientation, boolean moved) {
        super.neighborChanged(state, level, pos, neighborBlock, orientation, moved);
        if (!state.getValue(LargeFactoryPartBlock.FORMED)) LargeFactoryWorld.notifyUnformedNeighbor(level, pos);
    }
}
