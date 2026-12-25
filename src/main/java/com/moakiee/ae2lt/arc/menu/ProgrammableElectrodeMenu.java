package com.moakiee.ae2lt.arc.menu;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.blockentity.ProgrammableElectrodeBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * Lightweight zero-slot configuration menu for ProgrammableElectrodeBlockEntity.
 */
public class ProgrammableElectrodeMenu extends AbstractContainerMenu {
    private final BlockPos blockPos;
    private final @Nullable ProgrammableElectrodeBlockEntity blockEntity;

    public ProgrammableElectrodeMenu(int containerId, Inventory playerInventory, FriendlyByteBuf extraData) {
        this(containerId, playerInventory, extraData.readBlockPos());
    }

    public ProgrammableElectrodeMenu(int containerId, Inventory playerInventory, BlockPos pos) {
        super(ArcRegistration.PROGRAMMABLE_ELECTRODE_MENU.get(), containerId);
        this.blockPos = pos;
        Level level = playerInventory.player.level();
        this.blockEntity = level.getBlockEntity(pos) instanceof ProgrammableElectrodeBlockEntity be ? be : null;
    }

    public BlockPos getBlockPos() {
        return blockPos;
    }

    public @Nullable ProgrammableElectrodeBlockEntity getBlockEntity() {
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
