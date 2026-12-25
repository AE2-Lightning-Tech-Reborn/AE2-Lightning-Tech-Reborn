package com.moakiee.ae2lt.arc.menu;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.blockentity.ArcDeflectorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight zero-slot configuration menu for ArcDeflectorBlockEntity.
 */
public class ArcDeflectorMenu extends AbstractContainerMenu {
    private final BlockPos blockPos;
    private final @Nullable ArcDeflectorBlockEntity blockEntity;

    public ArcDeflectorMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    public ArcDeflectorMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(ArcRegistration.ARC_DEFLECTOR_MENU.get(), containerId);
        this.blockPos = pos;
        Level level = playerInventory.player.level();
        this.blockEntity = level.getBlockEntity(pos) instanceof ArcDeflectorBlockEntity be ? be : null;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public @Nullable ArcDeflectorBlockEntity getBlockEntity() {
        return blockEntity;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return blockEntity != null
                && !blockEntity.isRemoved()
                && player.distanceToSqr(blockPos.getX() + 0.5, blockPos.getY() + 0.5, blockPos.getZ() + 0.5) <= 64.0;
    }
}
