package com.moakiee.ae2lt.machine.largeoverload;

import com.moakiee.ae2lt.block.MultiblockStateProperties;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class LargeFactoryPartBlock extends Block implements LargeFactoryRegistration.Part {
    public static final BooleanProperty FORMED = MultiblockStateProperties.FORMED;
    private final LargeFactoryComponent component;
    public LargeFactoryPartBlock(Properties properties, LargeFactoryComponent component) {
        super(properties);
        this.component = component;
        registerDefaultState(defaultBlockState().setValue(FORMED, false));
    }
    @Override public LargeFactoryComponent component() { return component; }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) { builder.add(FORMED); }
    @Override public RenderShape getRenderShape(BlockState state) { return state.getValue(FORMED) ? RenderShape.INVISIBLE : RenderShape.MODEL; }
    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(FORMED) ? Shapes.empty() : super.getOcclusionShape(state, level, pos);
    }
    @Override public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(FORMED) || super.propagatesSkylightDown(state, level, pos);
    }
    @Override public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(FORMED) ? 0 : super.getLightBlock(state, level, pos);
    }
    @Override public float getShadeBrightness(BlockState state, BlockGetter level, BlockPos pos) {
        return state.getValue(FORMED) ? 1 : super.getShadeBrightness(state, level, pos);
    }
    @Override public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, net.minecraft.world.InteractionHand hand, BlockHitResult hit) {
        if (!state.getValue(FORMED)) return InteractionResult.PASS;
        if (!level.isClientSide && !LargeFactoryWorld.isOwned(level, pos)) {
            LargeFactoryControllerBlockEntity.clearFormedVisual(level, pos);
            return InteractionResult.PASS;
        }
        return LargeFactoryMenu.openController(level, pos, player);
    }
    @Override public void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean moved) {
        super.onPlace(state, level, pos, oldState, moved);
        if (!level.isClientSide && !oldState.is(state.getBlock()) && state.getValue(FORMED)
                && !LargeFactoryWorld.isOwned(level, pos)) {
            LargeFactoryControllerBlockEntity.clearFormedVisual(level, pos);
        }
        LargeFactoryWorld.notifyBlockStateChanged(level, pos, oldState, state);
    }
    @Override public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
        LargeFactoryWorld.notifyBlockStateChanged(level, pos, state, next);
        onBeforePartRemoved(state, level, pos, next, moved);
        super.onRemove(state, level, pos, next, moved);
    }
    protected void onBeforePartRemoved(BlockState state, Level level, BlockPos pos, BlockState next, boolean moved) {
    }
    @Override public void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, BlockPos neighborPos, boolean moved) {
        super.neighborChanged(state, level, pos, neighborBlock, neighborPos, moved);
        if (!state.getValue(FORMED)) LargeFactoryWorld.notifyUnformedNeighbor(level, neighborPos);
    }
}
