package com.moakiee.ae2lt.machine.largeoverload;

import java.util.UUID;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.ItemStackHandler;

/** Process cores and FE ports deliberately have no ME node or channel. */
public final class LargeFactoryAuxBlockEntity extends BlockEntity {
    private BlockPos controllerPos;
    private UUID machine;
    private final ItemStackHandler items;
    private final IEnergyStorage energy = new IEnergyStorage() {
        @Override public int receiveEnergy(int amount, boolean simulate) {
            var controller = controller();
            return controller == null ? 0 : controller.receiveEnergy(Math.max(0, amount), simulate);
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { var c = controller(); return c == null ? 0 : (int) Math.min(Integer.MAX_VALUE, c.energyStored()); }
        @Override public int getMaxEnergyStored() { var c = controller(); return c == null ? 0 : (int) Math.min(Integer.MAX_VALUE, c.energyCapacity()); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() {
            var c = controller();
            return c != null && c.core() != LargeFactoryComponent.FIRMAMENT_CORE;
        }
    };
    public LargeFactoryAuxBlockEntity(BlockPos pos, BlockState state) {
        super(LargeFactoryRegistration.AUX.get(), pos, state);
        items = new ItemStackHandler(LargeFactoryRegistration.component(state) == LargeFactoryComponent.PROCESS_CORE_HATCH ? LargeFactoryConfig.processSlots() : 0) {
            @Override public int getSlotLimit(int slot) { return 1; }
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                var processId = LargeFactoryProcessRegistry.matchProcess(stack);
                if (processId == null) {
                    return false;
                }
                return isUniqueInOtherSlots(getSlots(), slot,
                        i -> LargeFactoryProcessRegistry.matchProcess(getStackInSlot(i)), processId);
            }
            @Override protected void onContentsChanged(int slot) {
                setChanged();
                var controller = controller();
                if (controller != null) controller.permissionsChanged();
            }
        };
    }
    static <T> boolean isUniqueInOtherSlots(int slots, int targetSlot, java.util.function.IntFunction<T> slotItem, T candidate) {
        for (int i = 0; i < slots; i++) {
            if (i != targetSlot && candidate.equals(slotItem.apply(i))) {
                return false;
            }
        }
        return true;
    }

    public void bind(BlockPos pos, UUID id) { controllerPos = pos; machine = id; }
    public LargeFactoryControllerBlockEntity controller() {
        if (isRemoved() || level == null || level.getBlockEntity(worldPosition) != this
                || controllerPos == null || !level.isLoaded(controllerPos)) return null;
        return level.getBlockEntity(controllerPos) instanceof LargeFactoryControllerBlockEntity c && c.owns(worldPosition, machine) ? c : null;
    }
    public ItemStackHandler inventory() { return items; }
    public IEnergyStorage energy() { return LargeFactoryRegistration.component(getBlockState()) == LargeFactoryComponent.ENERGY_HATCH ? energy : null; }
    public void dropContents() {
        for (int i = 0; i < items.getSlots(); i++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(i));
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
    }
    @Override protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.put("ProcessCores", items.serializeNBT());
    }
    @Override public void load(CompoundTag tag) {
        super.load(tag);
        var saved = tag.getCompound("ProcessCores").copy();
        // ItemStackHandler otherwise restores the old size and would keep a nine-slot hatch.
        if (LargeFactoryRegistration.component(getBlockState()) == LargeFactoryComponent.PROCESS_CORE_HATCH) {
            saved.putInt("Size", LargeFactoryConfig.processSlots());
        }
        items.deserializeNBT(saved);
        controllerPos = null; machine = null;
    }

    @Override
    public <T> LazyOptional<T> getCapability(
            Capability<T> capability, Direction side) {
        if (!isRemoved() && capability == ForgeCapabilities.ITEM_HANDLER) return itemHandlerCap.cast();
        if (!isRemoved() && capability == ForgeCapabilities.ENERGY && energy() != null) return energyCap.cast();
        return super.getCapability(capability, side);
    }
    private LazyOptional<?> itemHandlerCap = LazyOptional.of(this::inventory);
    private LazyOptional<?> energyCap = LazyOptional.of(this::energy);

    @Override public void invalidateCaps() {
        super.invalidateCaps();
        itemHandlerCap.invalidate();
        energyCap.invalidate();
    }

    @Override public void reviveCaps() {
        super.reviveCaps();
        itemHandlerCap = LazyOptional.of(() -> items);
        energyCap = LazyOptional.of(this::energy);
    }
}
