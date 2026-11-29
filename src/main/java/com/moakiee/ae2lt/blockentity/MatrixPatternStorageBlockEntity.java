package com.moakiee.ae2lt.blockentity;

import java.util.ArrayList;
import java.util.List;

import com.moakiee.ae2lt.crafting.runtime.RecipeCandidateIndex;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockComponent;
import com.moakiee.ae2lt.logic.craft.MatrixPatternCore;
import com.moakiee.ae2lt.logic.craft.MatrixPatternStorageTier;
import com.moakiee.ae2lt.logic.craft.MatrixWarehousePatternCatalog;
import com.moakiee.ae2lt.logic.terminal.InternalPatternContainerLink;
import com.moakiee.thunderbolt.api.crafting.batch.BatchDispatchMode;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.util.NativeStackDropHelper;
import com.moakiee.ae2lt.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import com.moakiee.ae2lt.util.LegacyTransferBridge.MutableItemSlots;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.implementations.blockentities.PatternContainerGroup;
import appeng.api.inventories.BaseInternalInventory;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.KeyCounter;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import appeng.helpers.patternprovider.PatternContainer;

public class MatrixPatternStorageBlockEntity extends BlockEntity
        implements MatrixPatternCore, PatternContainer, IBatchCraftingProvider, DeferredCraftingProvider {
    private static final String TAG_ITEMS = "Items";
    private static final String TAG_SLOT = "Slot";
    private static final String TAG_STACK = "Stack";
    private static final int T1_CAPACITY = 36;
    private static final int T2_CAPACITY = 72;
    private static final int T3_CAPACITY = 288;

    private final NonNullList<ItemStack> items = NonNullList.withSize(T3_CAPACITY, ItemStack.EMPTY);
    private final PatternInventory inventory = new PatternInventory();
    private final InternalInventory terminalPatternInventory = new TerminalPatternInventory();
    private final InternalPatternContainerLink terminalLink;
    private List<IPatternDetails> cachedPatterns = List.of();
    private RecipeCandidateIndex<AEItemKey, IPatternDetails> patternIndex =
            new RecipeCandidateIndex<>(List.of(), IPatternDetails::getDefinition);
    private final MatrixWarehousePatternCatalog patternCatalog = new MatrixWarehousePatternCatalog();
    private BlockPos controllerPos;
    private boolean patternsDirty = true;
    private long patternContentRevision;
    private int patternBatchDepth;
    private boolean patternBatchChanged;
    private int usedSlots;

    public MatrixPatternStorageBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.MATRIX_PATTERN_STORAGE.get(), pos, blockState);
        terminalLink = new InternalPatternContainerLink(this, blockState.getBlock());
    }

    public MatrixPatternStorageTier tier() {
        return component().patternStorageTier();
    }

    public int capacity() {
        return switch (tier()) {
            case T1 -> T1_CAPACITY;
            case T2 -> T2_CAPACITY;
            case T3 -> T3_CAPACITY;
            case CUSTOM -> throw new IllegalStateException("A physical storage has no tier");
        };
    }

    public PatternInventory getInventory() {
        return inventory;
    }

    public long getPatternContentRevision() {
        return patternContentRevision;
    }

    public void beginPatternBatch() {
        patternBatchDepth++;
    }

    public void endPatternBatch() {
        if (patternBatchDepth <= 0) throw new IllegalStateException("Unbalanced pattern mutation batch");
        if (--patternBatchDepth == 0 && patternBatchChanged) {
            patternBatchChanged = false;
            notifyPortPatternsChanged();
        }
    }

    /** Migration already decoded this exact physical pattern; avoid decoding it again for both probe and commit. */
    public ItemStack insertMigrationPattern(int slot, ItemStack stack, IPatternDetails prepared, boolean simulate) {
        if (slot < 0 || slot >= capacity() || stack.isEmpty() || !items.get(slot).isEmpty()
                || !(prepared instanceof IMolecularAssemblerSupportedPattern)
                || !PatternDetailsHelper.isEncodedPattern(stack)
                || !java.util.Objects.equals(prepared.getDefinition(), AEItemKey.of(stack))) return stack;
        if (!simulate) inventory.setStackInSlotInternal(slot, stack.copyWithCount(1), false);
        return stack.getCount() == 1 ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - 1);
    }

    public boolean isEmpty() {
        return usedSlots == 0;
    }

    public boolean hasFreeSlot() {
        return usedSlots < capacity();
    }

    public List<ItemStack> copyContents() {
        var result = new ArrayList<ItemStack>(capacity());
        for (int slot = 0; slot < capacity(); slot++) {
            result.add(inventory.getStackInSlot(slot).copy());
        }
        return result;
    }

    public void dropStoredPatterns(Level level, BlockPos pos) {
        var drops = copyContents();
        inventory.clear();
        patternsDirty = true;
        setChangedAndUpdate();
        for (var stack : drops) {
            if (!stack.isEmpty()) {
                NativeStackDropHelper.popResource(level, pos, stack);
            }
        }
    }

    public void loadContents(List<ItemStack> stacks) {
        for (int slot = 0; slot < capacity(); slot++) {
            ItemStack stack = slot < stacks.size() ? stacks.get(slot) : ItemStack.EMPTY;
            inventory.setStackInSlotInternal(slot, stack, false);
        }
        patternsDirty = true;
        setChangedAndUpdate();
    }

    public BlockPos getControllerPos() {
        return controllerPos;
    }

    public void setControllerPos(BlockPos controllerPos) {
        this.controllerPos = controllerPos == null ? null : controllerPos.immutable();
        if (controllerPos == null) {
            terminalLink.disconnect();
        }
    }

    public void bindToController(BlockPos controllerPos, MatrixPortBlockEntity port) {
        setControllerPos(controllerPos);
        if (controllerPos != null && port != null) {
            terminalLink.bind(port.getMainNode());
        } else {
            terminalLink.disconnect();
        }
    }

    public boolean requestCraftingUpdate() {
        return terminalLink.requestCraftingUpdate();
    }

    @Override
    public IGrid getGrid() {
        return terminalLink.getGrid();
    }

    @Override
    public boolean isVisibleInTerminal() {
        return controllerPos != null && terminalLink.isActive();
    }

    @Override
    public InternalInventory getTerminalPatternInventory() {
        return terminalPatternInventory;
    }

    @Override
    public long getTerminalSortOrder() {
        var pos = getBlockPos();
        return (long) pos.getZ() << 24 ^ (long) pos.getX() << 8 ^ pos.getY();
    }

    @Override
    public PatternContainerGroup getTerminalGroup() {
        return new PatternContainerGroup(
                AEItemKey.of(ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.get()),
                ModBlocks.MATTER_WARPING_MATRIX_CONTROLLER.get().getName(),
                List.of(Component.translatable(
                        "ae2lt.matrix.terminal.tooltip", 1, capacity())));
    }

    public boolean isT1() {
        return tier() == MatrixPatternStorageTier.T1;
    }

    public boolean isValidPatternStack(ItemStack stack) {
        if (stack.isEmpty()) {
            return true;
        }
        if (!PatternDetailsHelper.isEncodedPattern(stack)) {
            return false;
        }
        if (level == null) {
            return true;
        }
        var details = PatternDetailsHelper.decodePattern(stack, level);
        return details instanceof IMolecularAssemblerSupportedPattern;
    }

    @Override
    public List<IPatternDetails> getAvailablePatterns() {
        if (patternsDirty) {
            rebuildPatternCache();
        }
        return patternCatalog.patterns();
    }

    /** Definition is only a coarse key; exact execution must still validate the returned patterns. */
    public List<IPatternDetails> getPatternsByDefinition(AEItemKey definition) {
        if (patternsDirty) rebuildPatternCache();
        return patternIndex.candidates(definition);
    }

    @Override
    public boolean hasPattern(IPatternDetails details) {
        if (patternsDirty) {
            rebuildPatternCache();
        }
        return patternCatalog.contains(details);
    }

    public IPatternDetails patternByDefinition(AEItemKey definition) {
        if (patternsDirty) rebuildPatternCache();
        return patternCatalog.byDefinition(definition);
    }

    @Override
    public boolean isBusy() {
        var controller = linkedController();
        return controller == null || controller.isMatrixBusy();
    }

    @Override
    public long getBatchCapacity(IPatternDetails details) {
        var controller = linkedController();
        return controller != null && hasPattern(details) ? controller.getBatchCapacity(details) : 0L;
    }

    @Override
    public BatchDispatchMode getBatchDispatchMode(IPatternDetails details) {
        var controller = linkedController();
        return controller != null && hasPattern(details)
                ? controller.getBatchDispatchMode() : BatchDispatchMode.NORMAL;
    }

    @Override
    public boolean supportsSharedBatchInputs() {
        return linkedController() != null;
    }

    @Override
    public long pushBatch(IPatternDetails details, KeyCounter[] oneCopyTemplate, long maxCraft) {
        return pushBatch(details, oneCopyTemplate, maxCraft, null);
    }

    @Override
    public long pushBatch(IPatternDetails details, KeyCounter[] oneCopyTemplate, long maxCraft,
                          BatchJobView job) {
        if (maxCraft <= 0L) return 0L;
        var controller = linkedController();
        var returns = job instanceof DeferredCraftingProvider.Job deferred
                ? deferred.deferredOutputSink() : null;
        return controller != null && oneCopyTemplate != null && hasPattern(details)
                ? controller.pushBatch(details, oneCopyTemplate, maxCraft, returns) : maxCraft;
    }

    @Override
    public boolean pushPattern(IPatternDetails details, KeyCounter[] oneCopyTemplate, OutputSink returns) {
        var controller = linkedController();
        return controller != null && oneCopyTemplate != null && hasPattern(details)
                && controller.pushPattern(details, oneCopyTemplate, returns);
    }

    @Override
    public boolean pushPattern(IPatternDetails details, KeyCounter[] oneCopyTemplate) {
        return pushPattern(details, oneCopyTemplate, null);
    }

    private MatrixControllerBlockEntity linkedController() {
        if (controllerPos == null || level == null || isRemoved() || !terminalLink.isActive()
                || !level.isLoaded(controllerPos)) return null;
        if (!(level.getBlockEntity(controllerPos) instanceof MatrixControllerBlockEntity controller)) return null;
        return controller.ownsPatternStorage(this) ? controller : null;
    }

    private void rebuildPatternCache() {
        if (level == null) {
            return;
        }
        var decoded = new ArrayList<IPatternDetails>();
        for (int slot = 0; slot < capacity(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            var details = PatternDetailsHelper.decodePattern(stack, level);
            if (details instanceof IMolecularAssemblerSupportedPattern) {
                decoded.add(details);
            }
        }
        var indexed = new RecipeCandidateIndex<>(decoded, IPatternDetails::getDefinition);
        cachedPatterns = List.copyOf(decoded);
        patternIndex = indexed;
        patternCatalog.replace(cachedPatterns);
        patternsDirty = false;
    }

    private MatrixMultiblockComponent component() {
        var block = getBlockState().getBlock();
        if (block instanceof com.moakiee.ae2lt.block.MatrixMultiblockComponentBlock componentBlock) {
            return componentBlock.matrixComponent(getBlockState());
        }
        return MatrixMultiblockComponent.PATTERN_STORAGE_T1;
    }

    private void setChangedAndUpdate() {
        patternContentRevision++;
        setChanged();
        if (level != null && !level.isClientSide()) {
            if (patternBatchDepth > 0) patternBatchChanged = true;
            else notifyPortPatternsChanged();
        }
    }

    private void notifyPortPatternsChanged() {
        if (controllerPos == null || level == null || !level.isLoaded(controllerPos)) {
            return;
        }
        if (level.getBlockEntity(controllerPos) instanceof MatrixControllerBlockEntity controller) {
            var portPos = controller.getPortPos();
            if (portPos != null && level.isLoaded(portPos)
                    && level.getBlockEntity(portPos) instanceof MatrixPortBlockEntity port) {
                port.patternsChanged(this);
            }
        }
    }

    @Override
    protected void saveAdditional(net.minecraft.world.level.storage.ValueOutput output) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.writableTag(output);
        HolderLookup.Provider registries = this.level != null ? this.level.registryAccess() : net.minecraft.core.RegistryAccess.EMPTY;
        super.saveAdditional(output);
        var items = new ListTag();
        for (int slot = 0; slot < capacity(); slot++) {
            var stack = inventory.getStackInSlot(slot);
            if (stack.isEmpty()) {
                continue;
            }
            var itemTag = new CompoundTag();
            itemTag.putInt(TAG_SLOT, slot);
            itemTag.put(TAG_STACK, com.moakiee.ae2lt.recipe.compat.LegacyItemStackNbt.save(stack, registries));
            items.add(itemTag);
        }
        tag.put(TAG_ITEMS, items);
    }

    @Override
    protected void loadAdditional(net.minecraft.world.level.storage.ValueInput input) {
        CompoundTag tag = com.moakiee.ae2lt.recipe.compat.LegacyValueIo.readableTag(input);
        HolderLookup.Provider registries = input.lookup();
        super.loadAdditional(input);
        controllerPos = null;

        inventory.clear();
        patternsDirty = true;
        if (!com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(tag, TAG_ITEMS, Tag.TAG_LIST)) {
            return;
        }
        var items = tag.getListOrEmpty(TAG_ITEMS);
        for (int i = 0; i < items.size(); i++) {
            var itemTag = items.getCompoundOrEmpty(i);
            int slot = itemTag.getIntOr(TAG_SLOT, 0);
            if (slot < 0 || slot >= capacity() || !com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(itemTag, TAG_STACK, Tag.TAG_COMPOUND)) {
                continue;
            }
            var stack = com.moakiee.ae2lt.recipe.compat.LegacyItemStackNbt.parseOptional(registries, itemTag.getCompoundOrEmpty(TAG_STACK));
            inventory.setStackInSlotInternal(slot, stack, false);
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return new CompoundTag();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onChunkUnloaded() {
        terminalLink.disconnect();
        super.onChunkUnloaded();
    }

    @Override
    public void setRemoved() {
        terminalLink.disconnect();
        super.setRemoved();
    }

    private final class TerminalPatternInventory extends BaseInternalInventory {
        @Override
        public int size() {
            return capacity();
        }

        @Override
        public ItemStack getStackInSlot(int slotIndex) {
            return inventory.getStackInSlot(slotIndex);
        }

        @Override
        public void setItemDirect(int slotIndex, ItemStack stack) {
            inventory.setStackInSlot(slotIndex, stack == null ? ItemStack.EMPTY : stack);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return inventory.insertItem(slot, stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return inventory.extractItem(slot, amount, simulate);
        }

        @Override
        public int getSlotLimit(int slot) {
            return inventory.getSlotLimit(slot);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return inventory.isItemValid(slot, stack);
        }
    }

    public final class PatternInventory implements MutableItemSlots {
        @Override
        public int getSlots() {
            return capacity();
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            validateSlot(slot);
            return items.get(slot);
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            setStackInSlotInternal(slot, stack, true);
        }

        private void setStackInSlotInternal(int slot, ItemStack stack, boolean validatePattern) {
            validateSlot(slot);
            var previous = items.get(slot);
            if (stack == null || stack.isEmpty()) {
                items.set(slot, ItemStack.EMPTY);
            } else {
                var copy = stack.copyWithCount(1);
                if (validatePattern && !isValidPatternStack(copy)) {
                    throw new IllegalArgumentException("Stack is not a molecular assembler pattern: " + copy);
                }
                items.set(slot, copy);
            }
            updateUsedSlots(previous, items.get(slot));
            patternsDirty = true;
            setChangedAndUpdate();
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            validateSlot(slot);
            // Occupancy first, validation (a full pattern decode) second: a matrix in steady state is
            // mostly full and the network probes inserts every tick, so decoding the incoming stack for
            // an already-occupied slot is pure waste. Only an empty slot that could actually accept the
            // stack pays for the decode.
            if (stack.isEmpty() || !items.get(slot).isEmpty()) {
                return stack;
            }
            if (!isValidPatternStack(stack)) {
                return stack;
            }
            if (!simulate) {
                var previous = items.get(slot);
                items.set(slot, stack.copyWithCount(1));
                updateUsedSlots(previous, items.get(slot));
                patternsDirty = true;
                setChangedAndUpdate();
            }
            if (stack.getCount() == 1) {
                return ItemStack.EMPTY;
            }
            var remainder = stack.copy();
            remainder.shrink(1);
            return remainder;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            validateSlot(slot);
            if (amount <= 0) {
                return ItemStack.EMPTY;
            }
            var existing = items.get(slot);
            if (existing.isEmpty()) {
                return ItemStack.EMPTY;
            }
            var extracted = existing.copyWithCount(1);
            if (!simulate) {
                var previous = items.get(slot);
                items.set(slot, ItemStack.EMPTY);
                updateUsedSlots(previous, ItemStack.EMPTY);
                patternsDirty = true;
                setChangedAndUpdate();
            }
            return extracted;
        }

        @Override
        public int getSlotLimit(int slot) {
            validateSlot(slot);
            return 1;
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            validateSlot(slot);
            return isValidPatternStack(stack);
        }

        private void clear() {
            for (int slot = 0; slot < items.size(); slot++) {
                items.set(slot, ItemStack.EMPTY);
            }
            usedSlots = 0;
            patternsDirty = true;
        }

        private void updateUsedSlots(ItemStack previous, ItemStack current) {
            boolean wasEmpty = previous == null || previous.isEmpty();
            boolean isEmpty = current == null || current.isEmpty();
            if (wasEmpty && !isEmpty) {
                usedSlots++;
            } else if (!wasEmpty && isEmpty) {
                usedSlots--;
            }
        }

        private void validateSlot(int slot) {
            if (slot < 0 || slot >= capacity()) {
                throw new IllegalArgumentException("Slot " + slot + " not in valid range [0," + capacity() + ")");
            }
        }
    }
    @Override
    public void preRemoveSideEffects(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState oldState) {
        if (this.level != null && !(this.level.getBlockState(pos).getBlock() instanceof com.moakiee.ae2lt.block.MatrixPatternStorageBlock)) {
            dropStoredPatterns(this.level, pos);
        }
        super.preRemoveSideEffects(pos, oldState);
    }

}
