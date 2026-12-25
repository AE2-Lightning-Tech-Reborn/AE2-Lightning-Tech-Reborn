package com.moakiee.ae2lt.blockentity;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import appeng.api.config.Actionable;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.orientation.BlockOrientation;
import appeng.api.orientation.RelativeSide;
import appeng.api.util.AECableType;
import appeng.blockentity.grid.AENetworkBlockEntity;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocator;
import appeng.util.SettingsFrom;

import com.moakiee.ae2lt.api.AE2LTCapabilities;
import com.moakiee.ae2lt.block.TeslaCoilBlock;
import com.moakiee.ae2lt.grid.FrequencyBindingHelper;
import com.moakiee.ae2lt.grid.FrequencyBindingHost;
import com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport;
import com.moakiee.ae2lt.machine.common.LightningCollapseMatrixHost;
import com.moakiee.ae2lt.machine.common.MachineRedstoneControl;
import com.moakiee.ae2lt.machine.common.RedstoneControlledMachine;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilAutomationInventory;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilBatch;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilEnergyStorage;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilInventory;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilLogic;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilMode;
import com.moakiee.ae2lt.machine.teslacoil.TeslaCoilStatus;
import com.moakiee.ae2lt.me.GridLightningEnergyHandler;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.menu.TeslaCoilMenu;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.util.NativeStackDropHelper;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.energy.IEnergyStorage;
import net.minecraftforge.items.IItemHandlerModifiable;

import org.jetbrains.annotations.Nullable;

public class TeslaCoilBlockEntity extends AENetworkBlockEntity
        implements IActionHost, FrequencyBindingHost, LightningCollapseMatrixHost, RedstoneControlledMachine {
    public static final int ENERGY_CAPACITY = 16_000_000;
    private static final String TAG_INVENTORY = "Inventory";
    private static final String TAG_ENERGY = "Energy";
    private static final String TAG_CONSUMED_ENERGY = "ConsumedEnergy";
    private static final String TAG_PROCESSING_TICKS = "ProcessingTicks";
    private static final String TAG_SELECTED_MODE = "SelectedMode";
    private static final String TAG_LOCKED_MODE = "LockedMode";
    private static final String TAG_LOCKED_BATCH_SIZE = "LockedBatchSize";
    private static final String TAG_DISMANTLE_PENDING = "ae2lt:tesla_pending";

    private final TeslaCoilInventory inventory = new TeslaCoilInventory(this::onInventoryChanged);
    private final TeslaCoilAutomationInventory automationInventory = new TeslaCoilAutomationInventory(inventory);
    private final TeslaCoilEnergyStorage energyStorage = new TeslaCoilEnergyStorage(
            ENERGY_CAPACITY,
            this::onEnergyChanged);
    private final MachineRedstoneControl redstoneControl = new MachineRedstoneControl(
            ModBlocks.TESLA_COIL.get(), 1,
            () -> level != null && (level.hasNeighborSignal(worldPosition)
                    || level.hasNeighborSignal(worldPosition.above())), this::onUpgradesChanged);
    private final TeslaCoilLogic logic;
    private final FrequencyBindingHelper frequencyBinding = new FrequencyBindingHelper(this);

    private TeslaCoilMode selectedMode = TeslaCoilMode.HIGH_VOLTAGE;
    private TeslaCoilMode lockedMode;
    private long lockedBatchSize = 0L;
    private long lockedEnergy;
    private long lockedInput;
    private long pendingAmount;
    private TeslaCoilMode pendingMode = TeslaCoilMode.HIGH_VOLTAGE;
    private boolean refund;
    private long consumedEnergy;
    private int processingTicksSpent;
    private boolean working;

    public TeslaCoilBlockEntity(BlockPos pos, BlockState blockState) {
        super(ModBlockEntities.TESLA_COIL.get(), pos, blockState);
        this.logic = new TeslaCoilLogic(this);
        getMainNode()
                .setIdlePowerUsage(0)
                .addService(IGridTickable.class, logic);
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, TeslaCoilBlockEntity be) {
        if (!level.isClientSide()) {
            be.frequencyBinding.serverTick();
        }
    }

    @Override
    public FrequencyBindingHelper getFrequencyBinding() {
        return frequencyBinding;
    }

    @Override
    public AENetworkBlockEntity getFrequencyBindingBlockEntity() {
        return this;
    }

    @Override
    public void saveFrequencyBindingChanges() {
        saveChanges();
    }

    @Override
    public void markFrequencyBindingForUpdate() {
        markForUpdate();
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        super.onMainNodeStateChanged(reason);
        frequencyBinding.onMainNodeStateChanged(reason);
    }

    public TeslaCoilInventory getInventory() {
        return inventory;
    }

    @Override
    public IItemHandlerModifiable getMatrixInventory() {
        return inventory;
    }

    @Override
    public int getMatrixSlot() {
        return TeslaCoilInventory.SLOT_MATRIX;
    }

    public IItemHandlerModifiable getAutomationInventory() {
        return automationInventory;
    }

    public IEnergyStorage getEnergyStorageCapability(Direction side) {
        return energyStorage;
    }

    public TeslaCoilEnergyStorage getEnergyStorage() {
        return energyStorage;
    }

    private void onUpgradesChanged() {
        saveChanges();
        onRedstoneStateChanged();
    }

    public TeslaCoilLogic getLogic() {
        return logic;
    }

    public TeslaCoilMode getSelectedMode() {
        return selectedMode;
    }

    public TeslaCoilBatch currentBatch() {
        if (lockedMode != null) {
            return new TeslaCoilBatch(lockedMode, lockedBatchSize, lockedInput, lockedEnergy, TeslaCoilStatus.READY);
        }
        if (pendingAmount > 0) {
            return new TeslaCoilBatch(pendingMode, pendingAmount, 0, 0, TeslaCoilStatus.DELIVERY);
        }
        var mode = selectedMode;
        return TeslaCoilBatch.preview(mode, getInstalledMatrixCount(),
                inventory.getStackInSlot(TeslaCoilInventory.SLOT_DUST).getCount(),
                mode == TeslaCoilMode.HIGH_VOLTAGE ? mode.requiredDust() : mode.requiredHighVoltage(),
                mode.totalEnergy(), ENERGY_CAPACITY, amount -> simulateExtract(LightningKey.HIGH_VOLTAGE, amount),
                amount -> simulateInsert(mode.outputKey(), amount));
    }

    public void cycleMode() {
        selectedMode = selectedMode.next();
        saveChanges();
        markForUpdate();
        logic.onStateChanged();
    }

    public boolean hasLockedMode() {
        return lockedMode != null;
    }

    public boolean lockSelectedMode(TeslaCoilBatch batch) {
        if (lockedMode != null || pendingAmount > 0 || batch.mode() != selectedMode || batch.size() <= 0
                || energyStorage.getStoredEnergyLong() < batch.firstPayment()) return false;
        lockedMode = selectedMode;
        lockedBatchSize = batch.size();
        lockedInput = batch.input();
        lockedEnergy = batch.energy();
        saveChanges();
        markForUpdate();
        return true;
    }

    public boolean hasLocalResourcesForMinimumOperation() {
        return switch (selectedMode) {
            case HIGH_VOLTAGE -> {
                int dustPerOp = selectedMode.requiredDust();
                yield dustPerOp > 0
                        && inventory.getStackInSlot(TeslaCoilInventory.SLOT_DUST).getCount() >= dustPerOp;
            }
            case EXTREME_HIGH_VOLTAGE -> inventory.hasMatrix();
        };
    }

    public boolean hasLockedModeLocalPrerequisites() {
        return lockedMode != null && (lockedMode == TeslaCoilMode.HIGH_VOLTAGE
                ? inventory.hasRequiredDust(Math.toIntExact(lockedInput))
                : TeslaCoilBatch.parallelism(getInstalledMatrixCount()) >= lockedBatchSize);
    }

    public long getConsumedEnergy() {
        return consumedEnergy;
    }

    public int getProcessingTicksSpent() {
        return processingTicksSpent;
    }

    public long getRequiredEnergyForNextTick() {
        if (lockedMode == null) {
            return 0L;
        }
        return lockedMode.requiredEnergyForTick(processingTicksSpent, consumedEnergy, lockedEnergy);
    }

    public boolean isReadyToCommit() {
        return lockedMode != null
                && lockedBatchSize > 0L
                && processingTicksSpent >= TeslaCoilMode.PROCESS_TICKS
                && consumedEnergy >= lockedEnergy;
    }

    public void advanceProgress(long amount) {
        if (lockedMode == null || amount < 0L) {
            return;
        }

        consumedEnergy = Math.min(lockedEnergy, consumedEnergy + amount);
        processingTicksSpent = Math.min(TeslaCoilMode.PROCESS_TICKS, processingTicksSpent + 1);
        saveChanges();
        markForUpdate();
    }

    public TeslaCoilStatus getStatus(TeslaCoilBatch batch) {
        if (!redstoneControl.isEnabled()) return TeslaCoilStatus.REDSTONE_PAUSED;
        if (!getMainNode().isActive()) return TeslaCoilStatus.WAITING_NETWORK;
        if (pendingAmount > 0) return refund ? TeslaCoilStatus.REFUND : TeslaCoilStatus.DELIVERY;
        if (lockedMode == null) {
            if (batch.size() == 0) return batch.status();
            return energyStorage.getStoredEnergyLong() < batch.firstPayment()
                    ? TeslaCoilStatus.WAITING_FE : TeslaCoilStatus.READY;
        }
        if (!hasLockedModeLocalPrerequisites()) {
            return lockedMode == TeslaCoilMode.HIGH_VOLTAGE ? TeslaCoilStatus.WAITING_INPUTS : TeslaCoilStatus.MATRIX;
        }
        if (isReadyToCommit()) return settlementStatus();
        return energyStorage.getStoredEnergyLong() >= getRequiredEnergyForNextTick()
                ? TeslaCoilStatus.CHARGING : TeslaCoilStatus.WAITING_FE;
    }

    private TeslaCoilStatus settlementStatus() {
        if (lockedMode == TeslaCoilMode.EXTREME_HIGH_VOLTAGE && lockedInput > 0
                && simulateExtract(LightningKey.HIGH_VOLTAGE, lockedInput) < lockedInput) {
            return TeslaCoilStatus.HIGH_VOLTAGE;
        }
        return simulateInsert(lockedMode.outputKey(), lockedBatchSize) < lockedBatchSize
                ? TeslaCoilStatus.FULL : TeslaCoilStatus.READY;
    }

    public long getAvailableHighVoltage() {
        return getAvailableLightning(LightningKey.HIGH_VOLTAGE);
    }

    public long getAvailableExtremeHighVoltage() {
        return getAvailableLightning(LightningKey.EXTREME_HIGH_VOLTAGE);
    }

    public long pendingAmount() {
        return pendingAmount;
    }

    public boolean flushPending() {
        if (pendingAmount == 0) return true;
        long accepted = insert(pendingMode.outputKey(), pendingAmount);
        if (accepted > 0) {
            pendingAmount -= accepted;
            saveChanges();
        }
        return pendingAmount == 0;
    }

    public boolean commitLockedMode() {
        if (pendingAmount > 0 || !isReadyToCommit() || !hasLockedModeLocalPrerequisites()
                || settlementStatus() != TeslaCoilStatus.READY) return false;

        if (lockedMode == TeslaCoilMode.HIGH_VOLTAGE) {
            var dust = inventory.extractItem(TeslaCoilInventory.SLOT_DUST, (int) lockedInput, false);
            if (dust.getCount() != lockedInput) {
                inventory.insertItem(TeslaCoilInventory.SLOT_DUST, dust, false);
                return false;
            }
        } else if (lockedInput > 0) {
            long extracted = extract(LightningKey.HIGH_VOLTAGE, lockedInput);
            if (extracted < lockedInput) {
                refund = true;
                pendingMode = TeslaCoilMode.HIGH_VOLTAGE;
                pendingAmount = extracted;
                flushPending();
                saveChanges();
                return false;
            }
        }

        // Once the inputs are spent, only the undelivered output belongs to the coil.
        refund = false;
        pendingMode = lockedMode;
        pendingAmount = lockedBatchSize;
        lockedInput = lockedEnergy = 0;
        lockedMode = null;
        lockedBatchSize = 0L;
        consumedEnergy = 0L;
        processingTicksSpent = 0;
        saveChanges();
        markForUpdate();
        logic.onStateChanged();
        return flushPending();
    }

    @Override
    public MachineRedstoneControl getRedstoneControl() {
        return redstoneControl;
    }

    public void onRedstoneStateChanged() {
        if (level == null || level.isClientSide()) return;
        if (!redstoneControl.isEnabled()) setWorking(false);
        logic.onStateChanged();
    }

    public void openMenu(Player player, MenuLocator locator) {
        MenuOpener.open(TeslaCoilMenu.TYPE, player, locator);
    }

    public boolean isWorking() {
        return working;
    }

    public void setWorking(boolean working) {
        boolean changed = this.working != working;
        this.working = working;
        if (level != null) {
            BlockState state = level.getBlockState(worldPosition);
            if (state.is(ModBlocks.TESLA_COIL.get())
                    && level.getBlockEntity(worldPosition) == this
                    && state.hasProperty(TeslaCoilBlock.WORKING)
                    && state.getValue(TeslaCoilBlock.WORKING) != working) {
                level.setBlock(worldPosition, state.setValue(TeslaCoilBlock.WORKING, working), Block.UPDATE_ALL);
            } else if (changed) {
                markForUpdate();
            }
        }
    }

    @Override
    public void onReady() {
        super.onReady();
        frequencyBinding.onReady();
        setWorking(hasLockedMode() && redstoneControl.isEnabled());
        if (level != null) {
            TeslaCoilUpperBlockEntity.ensurePresent(level, worldPosition);
        }
    }

    @Override
    public void setRemoved() {
        frequencyBinding.setRemoved();
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        frequencyBinding.onChunkUnloaded();
        super.onChunkUnloaded();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        frequencyBinding.clearRemoved();
    }

    @Override
    public void saveAdditional(CompoundTag data) {
        super.saveAdditional(data);
        redstoneControl.save(data);
        inventory.saveToTag(data, TAG_INVENTORY);
        data.putLong(TAG_ENERGY, energyStorage.getStoredEnergyLong());
        data.putLong(TAG_CONSUMED_ENERGY, consumedEnergy);
        data.putInt(TAG_PROCESSING_TICKS, processingTicksSpent);
        data.putString(TAG_SELECTED_MODE, selectedMode.getSerializedName());
        saveSettlement(data);
        if (lockedMode != null) {
            data.putString(TAG_LOCKED_MODE, lockedMode.getSerializedName());
        } else {
            data.remove(TAG_LOCKED_MODE);
            data.remove(TAG_LOCKED_BATCH_SIZE);
        }
        frequencyBinding.save(data);
    }

    @Override
    public void loadTag(CompoundTag data) {
        super.loadTag(data);
        redstoneControl.load(data);
        inventory.loadFromTag(data, TAG_INVENTORY);
        energyStorage.loadStoredEnergy(data.getLong(TAG_ENERGY));
        selectedMode = TeslaCoilMode.fromName(data.getString(TAG_SELECTED_MODE));
        loadSettlement(data);
        lockedMode = data.contains(TAG_LOCKED_MODE)
                ? TeslaCoilMode.fromName(data.getString(TAG_LOCKED_MODE))
                : null;
        lockedBatchSize = Math.max(0L, data.getLong(TAG_LOCKED_BATCH_SIZE));
        consumedEnergy = Math.max(0L, data.getLong(TAG_CONSUMED_ENERGY));
        processingTicksSpent = Math.max(0, data.getInt(TAG_PROCESSING_TICKS));
        frequencyBinding.load(data);

        if (lockedMode == null) {
            lockedBatchSize = 0L;
            consumedEnergy = 0L;
            processingTicksSpent = 0;
        } else {
            if (lockedBatchSize <= 0L) {
                lockedBatchSize = 1L;
            }
            if (!data.contains("LockedEnergy")) {
                lockedEnergy = lockedMode.totalEnergy() * lockedBatchSize;
                lockedInput = (lockedMode.requiredHighVoltage() + lockedMode.requiredDust()) * lockedBatchSize;
            }
            consumedEnergy = Math.min(consumedEnergy, lockedEnergy);
            processingTicksSpent = Math.min(processingTicksSpent, TeslaCoilMode.PROCESS_TICKS);
        }
        working = lockedMode != null;
    }

    @Override
    public void addAdditionalDrops(Level level, BlockPos pos, List<ItemStack> drops) {
        super.addAdditionalDrops(level, pos, drops);
        for (var upgrade : getUpgrades()) {
            if (!upgrade.isEmpty()) NativeStackDropHelper.addDrops(drops, upgrade);
        }
        for (int slot = 0; slot < inventory.getSlots(); slot++) {
            ItemStack stack = inventory.getStackInSlot(slot);
            if (!stack.isEmpty()) {
                NativeStackDropHelper.addDrops(drops, stack);
            }
        }
    }

    @Override
    public void clearContent() {
        super.clearContent();
        getUpgrades().clear();
        inventory.clear();
    }

    @Override
    public void exportSettings(SettingsFrom mode,
                               CompoundTag output,
                               @Nullable Player player) {
        super.exportSettings(mode, output, player);
        if (mode == SettingsFrom.DISMANTLE_ITEM && pendingAmount > 0) {
            var data = new CompoundTag();
            saveSettlement(data);
            output.put(TAG_DISMANTLE_PENDING, data);
        }
        MemoryCardConfigSupport.exportMemoryCardSettings(mode, output, tag -> {
            redstoneControl.writeSettings(tag);
            MemoryCardConfigSupport.writeEnum(tag, TAG_SELECTED_MODE, selectedMode);
            FrequencyBindingHelper.writeMemoryFrequency(tag, getFrequencyId());
            MemoryCardConfigSupport.writeMatrixCount(tag, this);
        });
    }

    @Override
    public void importSettings(SettingsFrom mode,
                               CompoundTag input,
                               @Nullable Player player) {
        super.importSettings(mode, input, player);
        if (mode == SettingsFrom.DISMANTLE_ITEM && input.contains(TAG_DISMANTLE_PENDING, Tag.TAG_COMPOUND)) {
            var data = input.getCompound(TAG_DISMANTLE_PENDING);
            loadSettlement(data);
            if (refund && pendingAmount > 0) {
                lockedMode = TeslaCoilMode.EXTREME_HIGH_VOLTAGE;
                lockedBatchSize = data.getLong(TAG_LOCKED_BATCH_SIZE);
                processingTicksSpent = TeslaCoilMode.PROCESS_TICKS;
                consumedEnergy = lockedEnergy;
            }
            saveChanges();
        }
        MemoryCardConfigSupport.importMemoryCardSettings(mode, input, tag -> {
            redstoneControl.readSettings(tag);
            var mode2 = MemoryCardConfigSupport.readEnum(
                    tag, TAG_SELECTED_MODE, TeslaCoilMode.class, selectedMode);
            this.selectedMode = mode2;
            FrequencyBindingHelper.importMemoryFrequency(tag, this::setFrequency, player, this);
            MemoryCardConfigSupport.restoreMatrixCount(tag, player, this);
            saveChanges();
            markForUpdate();
            logic.onStateChanged();
        });
    }

    @Override
    protected net.minecraft.world.item.Item getItemFromBlockEntity() {
        return ModBlocks.TESLA_COIL.get().asItem();
    }

    @Override
    public IGridNode getActionableNode() {
        return getMainNode().getNode();
    }

    @Override
    public Set<Direction> getGridConnectableSides(BlockOrientation orientation) {
        return EnumSet.of(orientation.getSide(RelativeSide.BOTTOM));
    }

    private void saveSettlement(CompoundTag tag) {
        if (lockedMode != null) {
            tag.putLong("LockedEnergy", lockedEnergy);
            tag.putLong("LockedInput", lockedInput);
            tag.putLong(TAG_LOCKED_BATCH_SIZE, lockedBatchSize);
        }
        if (pendingAmount > 0) {
            tag.putLong("PendingAmount", pendingAmount);
            tag.putString("PendingMode", pendingMode.getSerializedName());
            tag.putBoolean("Refund", refund);
        }
    }

    private void loadSettlement(CompoundTag tag) {
        lockedEnergy = tag.getLong("LockedEnergy");
        lockedInput = tag.getLong("LockedInput");
        pendingAmount = Math.max(0, tag.getLong("PendingAmount"));
        pendingMode = TeslaCoilMode.fromName(tag.getString("PendingMode"));
        refund = tag.getBoolean("Refund");
    }

    private long getAvailableLightning(LightningKey key) {
        return simulateExtract(key, Long.MAX_VALUE);
    }

    private long simulateInsert(LightningKey key, long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        var grid = getMainNode().getGrid();
        if (grid == null) {
            return 0L;
        }
        return grid.getStorageService().getInventory()
                .insert(key, amount, Actionable.SIMULATE, IActionSource.ofMachine(this));
    }

    private long insert(LightningKey key, long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        var grid = getMainNode().getGrid();
        if (grid == null) {
            return 0L;
        }
        return grid.getStorageService().getInventory()
                .insert(key, amount, Actionable.MODULATE, IActionSource.ofMachine(this));
    }

    private long simulateExtract(LightningKey key, long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        var grid = getMainNode().getGrid();
        if (grid == null) {
            return 0L;
        }
        return grid.getStorageService().getInventory()
                .extract(key, amount, Actionable.SIMULATE, IActionSource.ofMachine(this));
    }

    private long extract(LightningKey key, long amount) {
        if (amount <= 0L) {
            return 0L;
        }
        var grid = getMainNode().getGrid();
        if (grid == null) {
            return 0L;
        }
        return grid.getStorageService().getInventory()
                .extract(key, amount, Actionable.MODULATE, IActionSource.ofMachine(this));
    }

    private void onInventoryChanged() {
        saveChanges();
        markForUpdate();
        logic.onStateChanged();
    }

    private void onEnergyChanged() {
        saveChanges();
        markForUpdate();
        logic.onStateChanged();
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> cap, @Nullable Direction side) {
        if (cap == ForgeCapabilities.ITEM_HANDLER) {
            return LazyOptional.of(this::getAutomationInventory).cast();
        }
        if (cap == ForgeCapabilities.ENERGY) {
            return LazyOptional.of(() -> getEnergyStorageCapability(side)).cast();
        }
        if (cap == AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK) {
            return LazyOptional.of(() -> new GridLightningEnergyHandler(this)).cast();
        }
        return super.getCapability(cap, side);
    }

    @Override
    public AECableType getCableConnectionType(Direction dir) {
        return AECableType.SMART;
    }
}
