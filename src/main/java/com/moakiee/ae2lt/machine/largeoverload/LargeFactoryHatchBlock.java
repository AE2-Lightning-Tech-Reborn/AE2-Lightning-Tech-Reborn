package com.moakiee.ae2lt.machine.largeoverload;

import appeng.block.AEBaseEntityBlock;
import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.moakiee.ae2lt.ui.MachineUiBlock;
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

public final class LargeFactoryHatchBlock extends AEBaseEntityBlock<LargeFactoryHatchBlockEntity>
        implements LargeFactoryRegistration.Part, MachineUiBlock {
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
    @Override protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? Shapes.empty() : super.getOcclusionShape(state, level, pos);
    }
    @Override protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(LargeFactoryPartBlock.FORMED) || super.propagatesSkylightDown(state, level, pos);
    }
    @Override protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? 0 : super.getLightBlock(state, level, pos);
    }
    @Override protected float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(LargeFactoryPartBlock.FORMED) ? 1 : super.getShadeBrightness(state, level, pos);
    }
    @Override public LargeFactoryComponent component() { return component; }
    @Override public boolean stillValid(BlockUIMenuType.BlockUIHolder holder) {
        return !holder.player.isSpectator() && MachineUiBlock.super.stillValid(holder);
    }
    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return LargeFactoryUi.open(level, pos, player);
    }
    @Override protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!level.isClientSide && !oldState.is(state.getBlock()) && state.getValue(LargeFactoryPartBlock.FORMED)
                && !LargeFactoryWorld.isOwned(level, pos)) {
            LargeFactoryControllerBlockEntity.clearFormedVisual(level, pos);
        }
        LargeFactoryWorld.notifyBlockStateChanged(level, pos, oldState, state);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        LargeFactoryWorld.notifyBlockStateChanged(level, pos, state, next);
        if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof LargeFactoryHatchBlockEntity hatch) hatch.releaseResources();
        super.onRemove(state, level, pos, next, moved);
    }
    @Override protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean moved) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, moved);
        if (!state.getValue(LargeFactoryPartBlock.FORMED)) LargeFactoryWorld.notifyUnformedNeighbor(level, neighborPos);
    }
}
