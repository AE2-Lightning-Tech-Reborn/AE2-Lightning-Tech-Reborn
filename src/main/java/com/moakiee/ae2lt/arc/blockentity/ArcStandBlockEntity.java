package com.moakiee.ae2lt.arc.blockentity;

import com.moakiee.ae2lt.arc.ArcRegistration;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.moakiee.ae2lt.util.LegacyTransferBridge.ItemSlots;

/** A stand exposes its finished item for extraction and accepts a new input when empty. */
public final class ArcStandBlockEntity extends BlockEntity implements ItemSlots {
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
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput tag) {
        super.saveAdditional(tag);
        tag.store("Item", ItemStack.OPTIONAL_CODEC, stack);
        tag.putBoolean("Finished", finished);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput tag) {
        super.loadAdditional(tag);
        replace(tag.read("Item", ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY), tag.getBooleanOr("Finished", false));
    }

    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState oldState) {
        if (level instanceof net.minecraft.server.level.ServerLevel server && !stack.isEmpty()) {
            net.minecraft.world.Containers.dropItemStack(server, pos.getX(), pos.getY(), pos.getZ(), take());
        }
        super.preRemoveSideEffects(pos, oldState);
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) { return saveWithoutMetadata(registries); }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
