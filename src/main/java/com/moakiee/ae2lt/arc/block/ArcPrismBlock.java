package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.BlockHitResult;

/**
 * 45-degree bidirectional 3D arc prism block (6 states: /, \, XU, XD, ZU, ZD).
 * Zero BE, PushReaction.NORMAL so sticky pistons can dynamically swap optical paths.
 */
public class ArcPrismBlock extends ArcTopologyBlock {
    public static final EnumProperty<ArcPrismKind> PRISM_KIND = EnumProperty.create("prism_kind", ArcPrismKind.class);

    public ArcPrismBlock(Properties properties) {
        super(properties.pushReaction(PushReaction.NORMAL).noOcclusion());
        registerDefaultState(stateDefinition.any().setValue(PRISM_KIND, ArcPrismKind.SLASH));
    }

    @Override
    protected boolean affectsArcTopology(BlockState oldState, BlockState newState) {
        return oldState.getValue(PRISM_KIND) != newState.getValue(PRISM_KIND);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PRISM_KIND);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        ArcPrismKind kind = switch (context.getHorizontalDirection()) {
            case NORTH, SOUTH -> ArcPrismKind.SLASH;
            case EAST, WEST -> ArcPrismKind.BACKSLASH;
            default -> ArcPrismKind.SLASH;
        };
        return defaultBlockState().setValue(PRISM_KIND, kind);
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hitResult) {
        if (player.isShiftKeyDown()) {
            return cycleOrientation(level, pos, state, player);
        }
        return InteractionResult.PASS;
    }

    public static InteractionResult cycleOrientation(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            ArcPrismKind next = state.getValue(PRISM_KIND).next();
            level.setBlock(pos, state.setValue(PRISM_KIND, next), Block.UPDATE_ALL);
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 0.5F, 1.3F);
            player.displayClientMessage(
                    Component.translatable("message.ae2lt.arc.prism_rotated", next.symbol(), next.plane()),
                    true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }
}
