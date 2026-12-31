package com.moakiee.ae2lt.arc.blockentity;

import com.moakiee.ae2lt.arc.ArcRegistration;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.items.IItemHandler;

/** A stand exposes its finished item for extraction and accepts a new input when empty. */
public final class ArcStandBlockEntity extends BlockEntity implements IItemHandler {
    private net.minecraftforge.common.util.LazyOptional<IItemHandler> items =
            net.minecraftforge.common.util.LazyOptional.of(() -> this);

    @Override
    public <T> net.minecraftforge.common.util.LazyOptional<T> getCapability(
            net.minecraftforge.common.capabilities.Capability<T> cap, net.minecraft.core.Direction side) {
        if (cap == net.minecraftforge.common.capabilities.ForgeCapabilities.ITEM_HANDLER) return items.cast();
        return super.getCapability(cap, side);
    }

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        items.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        items = net.minecraftforge.common.util.LazyOptional.of(() -> this);
    }

    private ItemStack stack = ItemStack.EMPTY;
    private boolean finished;
    private long revision;

    public ArcStandBlockEntity(BlockPos pos, BlockState state) {
        super(ArcRegistration.ARC_STAND_BE.get(), pos, state);
    }

    public long revision() { return revision; }
    public boolean finished() { return finished; }
    @Override public int getSlots() { return 1; }
    @Override public int getSlotLimit(int slot) { return 1; }
    @Override public ItemStack getStackInSlot(int slot) { return stack.copy(); }
    @Override public boolean isItemValid(int slot, ItemStack input) { return !isRemoved() && !input.isEmpty(); }

    @Override
    public ItemStack insertItem(int slot, ItemStack input, boolean simulate) {
        if (!isItemValid(slot, input) || !stack.isEmpty()) return input;
        if (!simulate) {
            replace(input.copyWithCount(1), false);
            sync();
        }
        return input.copyWithCount(input.getCount() - 1);
    }

    @Override
    public ItemStack extractItem(int slot, int amount, boolean simulate) {
        if (isRemoved() || !finished || amount <= 0) return ItemStack.EMPTY;
        return simulate ? stack.copy() : take();
    }

    public ItemStack take() {
        var old = stack;
        if (level instanceof net.minecraft.server.level.ServerLevel server) {
            com.moakiee.ae2lt.arc.world.WorldArcTickManager.cancelWork(server, worldPosition);
        }
        replace(ItemStack.EMPTY, false);
        sync();
        return old;
    }

    public void replace(ItemStack item, boolean product) {
        stack = item;
        finished = product && !item.isEmpty();
        revision++;
    }

    public void sync() {
        setChanged();
        if (level != null && !isRemoved()) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("Item", stack.save(new CompoundTag()));
        tag.putBoolean("Finished", finished);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        replace(ItemStack.of(tag.getCompound("Item")), tag.getBoolean("Finished"));
    }

    @Override public CompoundTag getUpdateTag() { return saveWithoutMetadata(); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
