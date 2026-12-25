package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.ScheduledTickAccess;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Map;

/**
 * Lightweight zero-BE high-voltage conductor cable.
 * Uses thin 6-way connected cable hitboxes so players can navigate 3D factories comfortably.
 */
public class ArcConductorBlock extends ArcTopologyBlock {
    public static final BooleanProperty NORTH = BlockStateProperties.NORTH;
    public static final BooleanProperty SOUTH = BlockStateProperties.SOUTH;
    public static final BooleanProperty EAST = BlockStateProperties.EAST;
    public static final BooleanProperty WEST = BlockStateProperties.WEST;
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public static final Map<Direction, BooleanProperty> PROPERTY_BY_DIRECTION = Map.of(
            Direction.NORTH, NORTH,
            Direction.SOUTH, SOUTH,
            Direction.EAST, EAST,
            Direction.WEST, WEST,
            Direction.UP, UP,
            Direction.DOWN, DOWN
    );

    private static final VoxelShape CORE = Block.box(5.0, 5.0, 5.0, 11.0, 11.0, 11.0);
    private static final VoxelShape ARM_NORTH = Block.box(5.5, 5.5, 0.0, 10.5, 10.5, 5.0);
    private static final VoxelShape ARM_SOUTH = Block.box(5.5, 5.5, 11.0, 10.5, 10.5, 16.0);
    private static final VoxelShape ARM_WEST = Block.box(0.0, 5.5, 5.5, 5.0, 10.5, 10.5);
    private static final VoxelShape ARM_EAST = Block.box(11.0, 5.5, 5.5, 16.0, 10.5, 10.5);
    private static final VoxelShape ARM_DOWN = Block.box(5.5, 0.0, 5.5, 10.5, 5.0, 10.5);
    private static final VoxelShape ARM_UP = Block.box(5.5, 11.0, 5.5, 10.5, 16.0, 10.5);

    private final VoxelShape[] shapeCache;

    public ArcConductorBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any()
                .setValue(NORTH, false)
                .setValue(SOUTH, false)
                .setValue(EAST, false)
                .setValue(WEST, false)
                .setValue(UP, false)
                .setValue(DOWN, false)
                .setValue(POWERED, false));
        this.shapeCache = buildShapeCache();
    }

    private static VoxelShape[] buildShapeCache() {
        VoxelShape[] cache = new VoxelShape[64];
        for (int mask = 0; mask < 64; mask++) {
            VoxelShape s = CORE;
            if ((mask & 1) != 0) s = Shapes.or(s, ARM_NORTH);
            if ((mask & 2) != 0) s = Shapes.or(s, ARM_SOUTH);
            if ((mask & 4) != 0) s = Shapes.or(s, ARM_EAST);
            if ((mask & 8) != 0) s = Shapes.or(s, ARM_WEST);
            if ((mask & 16) != 0) s = Shapes.or(s, ARM_UP);
            if ((mask & 32) != 0) s = Shapes.or(s, ARM_DOWN);
            cache[mask] = s;
        }
        return cache;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(NORTH, SOUTH, EAST, WEST, UP, DOWN, POWERED);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int mask = 0;
        if (state.getValue(NORTH)) mask |= 1;
        if (state.getValue(SOUTH)) mask |= 2;
        if (state.getValue(EAST)) mask |= 4;
        if (state.getValue(WEST)) mask |= 8;
        if (state.getValue(UP)) mask |= 16;
        if (state.getValue(DOWN)) mask |= 32;
        return shapeCache[mask];
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = defaultBlockState();
        for (Direction dir : Direction.values()) {
            state = state.setValue(PROPERTY_BY_DIRECTION.get(dir), canConnectTo(level, pos.relative(dir)));
        }
        return state;
    }

    @Override
    protected BlockState updateShape(
            BlockState state,
            LevelReader level,
            ScheduledTickAccess scheduledTickAccess,
            BlockPos pos,
            Direction direction,
            BlockPos neighborPos,
            BlockState neighborState,
            RandomSource random) {
        boolean connected = isConductiveVisual(neighborState, level);
        return state.setValue(PROPERTY_BY_DIRECTION.get(direction), connected);
    }

    public static boolean canConnectTo(LevelReader level, BlockPos pos) {
        return isConductiveVisual(level.getBlockState(pos), level);
    }

    public static boolean isConductiveVisual(BlockState state, LevelReader level) {
        Block block = state.getBlock();
        if (block == ArcRegistration.ARC_DISCHARGER.get()
                || block == ArcRegistration.ARC_CONDUCTOR.get()
                || block == ArcRegistration.ARC_POSITIVE_ELECTRODE.get()
                || block == ArcRegistration.ARC_NEGATIVE_ELECTRODE.get()
                || block == ArcRegistration.PROGRAMMABLE_ARC_ELECTRODE.get()
                || block == ArcRegistration.INSTANT_DISCHARGE_MATRIX.get()
                || block == ArcRegistration.IONIZED_ALLOY_BLOCK.get()) {
            return true;
        }
        if (level instanceof Level lvl) {
            return ArcRecipeIndex.get(lvl).productBehaviors().get(block) == ArcProductBehavior.CONDUCTOR_BRIDGE;
        }
        return false;
    }
}
