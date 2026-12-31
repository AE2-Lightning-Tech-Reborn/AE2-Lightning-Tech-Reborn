package com.moakiee.ae2lt.arc.block;

import com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

public final class ArcStandBlock extends ArcTopologyBlock implements EntityBlock {
    private static final VoxelShape SHAPE = Shapes.or(box(2, 0, 2, 14, 2, 14), box(5, 2, 5, 11, 5, 11),
            box(1, 5, 1, 15, 7, 15));

    public ArcStandBlock(Properties properties) { super(properties.noOcclusion()); }

    @Override public ArcStandBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArcStandBlockEntity(pos, state);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand,
                                 BlockHitResult hit) {
        if (!level.isClientSide && level.getBlockEntity(pos) instanceof ArcStandBlockEntity stand) {
            var held = player.getItemInHand(hand);
            if (held.isEmpty()) {
                player.getInventory().placeItemBackInInventory(stand.take());
            } else {
                int count = held.getCount();
                var left = stand.insertItem(0, held, false);
                if (!player.isCreative()) held.shrink(count - left.getCount());
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moved) {
        if (!level.isClientSide && !replacement.is(this) && level.getBlockEntity(pos) instanceof ArcStandBlockEntity stand) {
            var item = stand.take();
            if (!item.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), item);
        }
        super.onRemove(state, level, pos, replacement, moved);
    }
}
