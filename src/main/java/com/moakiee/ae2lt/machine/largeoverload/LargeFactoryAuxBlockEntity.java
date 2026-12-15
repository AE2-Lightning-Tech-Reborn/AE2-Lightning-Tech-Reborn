package com.moakiee.ae2lt.machine.largeoverload;

import java.util.UUID;
import appeng.util.inv.AppEngInternalInventory;
import com.moakiee.ae2lt.util.LegacyTransferBridge.EnergyStore;
import com.moakiee.ae2lt.util.LegacyTransferBridge.MutableItemSlots;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Process cores and FE ports deliberately have no ME node or channel. */
public final class LargeFactoryAuxBlockEntity extends BlockEntity {
    private BlockPos controllerPos;
    private UUID machine;
    private final ProcessCoreInventory items;
    private final EnergyStore energy = new EnergyStore() {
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
        items = new ProcessCoreInventory(LargeFactoryRegistration.component(state) == LargeFactoryComponent.PROCESS_CORE_HATCH ? LargeFactoryConfig.processSlots() : 0);
    }
    private final class ProcessCoreInventory extends AppEngInternalInventory implements MutableItemSlots {
        private ProcessCoreInventory(int size) { super(null, size, 1); }
        @Override public int getSlots() { return size(); }
        @Override public void setStackInSlot(int slot, ItemStack stack) { setItemDirect(slot, stack); }
        @Override public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) { return super.insertItem(slot, stack, simulate); }
        @Override public boolean isItemValid(int slot, ItemStack stack) {
            var processId = LargeFactoryProcessRegistry.matchProcess(stack);
            return processId != null && isUniqueInOtherSlots(getSlots(), slot,
                    i -> LargeFactoryProcessRegistry.matchProcess(getStackInSlot(i)), processId);
        }
        @Override protected void onContentsChanged(int slot) {
            setChanged();
            var controller = controller();
            if (controller != null) controller.permissionsChanged();
        }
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
    public MutableItemSlots inventory() { return items; }
    public EnergyStore energy() { return LargeFactoryRegistration.component(getBlockState()) == LargeFactoryComponent.ENERGY_HATCH ? energy : null; }
    public void dropContents() {
        for (int i = 0; i < items.getSlots(); i++) {
            Block.popResource(level, worldPosition, items.getStackInSlot(i));
            items.setStackInSlot(i, ItemStack.EMPTY);
        }
    }
    @Override protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        super.saveAdditional(output);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = level != null ? level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        var cores = new CompoundTag();
        var coreOutput = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.output(cores, registries);
        coreOutput.putInt("Size", items.size());
        items.writeToNBT(coreOutput, "Items");
        tag.put("ProcessCores", cores);
    }
    @Override protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        super.loadAdditional(input);
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        var saved = tag.getCompoundOrEmpty("ProcessCores").copy();
        // Keep the current hatch capacity when loading inventories saved with fewer slots.
        items.clear();
        items.readFromNBT(com.moakiee.ae2lt.recipe.compat.LegacyValueIo.input(saved, registries), "Items");
        controllerPos = null; machine = null;
    }
    @Override public void preRemoveSideEffects(BlockPos pos, BlockState oldState) {
        if (level != null && !level.isClientSide()) dropContents();
        super.preRemoveSideEffects(pos, oldState);
    }
}
