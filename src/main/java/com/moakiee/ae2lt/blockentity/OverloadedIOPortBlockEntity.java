package com.moakiee.ae2lt.blockentity;

import com.moakiee.ae2lt.integration.neoeco.NeoEcoIntegration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import appeng.api.config.*;
import appeng.api.inventories.ISegmentedInventory;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.GridFlags;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.*;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.StorageCells;
import appeng.api.storage.cells.CellState;
import appeng.api.storage.cells.StorageCell;
import appeng.api.upgrades.*;
import appeng.api.util.*;
import appeng.blockentity.grid.AENetworkedInvBlockEntity;
import appeng.core.definitions.AEItems;
import appeng.me.cells.BasicCellInventory;
import appeng.me.helpers.MachineSource;
import appeng.util.SettingsFrom;
import appeng.util.inv.*;
import appeng.util.inv.filter.AEItemFilters;
import com.moakiee.ae2lt.logic.transfer.OverloadedIOTransfer;
import com.moakiee.ae2lt.logic.transfer.OverloadedIOPortThroughput;
import com.moakiee.ae2lt.item.ImportFilter;
import com.moakiee.ae2lt.item.SmartFilterItem;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import com.moakiee.ae2lt.registry.ModBlockEntities;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** AE2-style cell queues with a bounded, round-robin resource-key transfer driver. */
public class OverloadedIOPortBlockEntity extends AENetworkedInvBlockEntity
        implements IUpgradeableObject, IConfigurableObject, IGridTickable,
        com.moakiee.ae2lt.ui.MachineUiHost {
    public static final int CELL_SLOTS = 6;
    public static final int UPGRADE_SLOTS = 5;
    public static final int SPEED_CARD_SLOTS = 4;
    public static final int MAX_BATCHES = OverloadedIOPortThroughput.MAX_ATTEMPTS;
    public static final int MAX_MATRICES = OverloadedIOPortThroughput.MAX_MATRICES;
    private static final String LAST_BATCH_TICK = "lastBatchTick";
    private static final String PENDING = "pendingTransfer";
    private static final String FILTER = "filterInventory";
    private static final String MATRIX = "matrix";
    private final AppEngInternalInventory input = new AppEngInternalInventory(this, CELL_SLOTS, 1);
    private final AppEngInternalInventory output = new AppEngInternalInventory(this, CELL_SLOTS, 1);
    private final AppEngInternalInventory filter = new AppEngInternalInventory(this, 1, 1);
    private final AppEngInternalInventory matrix = new AppEngInternalInventory(this, 1, MAX_MATRICES);
    private final InternalInventory inventory = new CombinedInternalInventory(input, output);
    private final InternalInventory inputExternal = new FilteredInternalInventory(input, AEItemFilters.INSERT_ONLY);
    private final InternalInventory outputExternal = new FilteredInternalInventory(output, AEItemFilters.EXTRACT_ONLY);
    private final IUpgradeInventory upgrades = UpgradeInventories.forMachine(
            ModBlocks.OVERLOADED_IO_PORT.get(), UPGRADE_SLOTS, this::settingsChanged);
    private final IConfigManager settings = IConfigManager.builder(this::settingsChanged)
            .registerSetting(Settings.OPERATION_MODE, OperationMode.EMPTY)
            .registerSetting(Settings.FULLNESS_MODE, FullnessMode.EMPTY)
            .registerSetting(Settings.REDSTONE_CONTROLLED, RedstoneMode.IGNORE).build();
    private final IActionSource source = new MachineSource(this);
    private final Scan[] scans = new Scan[CELL_SLOTS];
    private int nextSlot;
    private long lastTick = Long.MIN_VALUE;
    private GenericStack pending;
    private boolean clientActive;
    private Status status = Status.IDLE;
    private int lastBatches;
    private Rules rules = Rules.ALL;
    private int filterEpoch;
    private boolean smart;
    public enum Status { IDLE, ACTIVE, NO_NETWORK, REDSTONE, NO_POWER, BLOCKED, RECOVERING }

    public OverloadedIOPortBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.OVERLOADED_IO_PORT.get(), pos, state);
        input.setFilter(new appeng.util.inv.filter.IAEItemFilter() {
            @Override public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
                return StorageCells.isCellHandled(stack) || NeoEcoIntegration.handlesCell(stack);
            }
        });
        filter.setFilter(new appeng.util.inv.filter.IAEItemFilter() {
            @Override public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
                return stack.getItem() instanceof ImportFilter;
            }
        });
        matrix.setFilter(new appeng.util.inv.filter.IAEItemFilter() {
            @Override public boolean allowInsert(InternalInventory inv, int slot, ItemStack stack) {
                return stack.is(ModItems.LIGHTNING_COLLAPSE_MATRIX.get());
            }
        });
        getMainNode().setFlags(GridFlags.REQUIRE_CHANNEL).setIdlePowerUsage(1)
                .addService(IGridTickable.class, this);
    }

    public int getMatrixCount() {
        var stack = matrix.getStackInSlot(0);
        return stack.is(ModItems.LIGHTNING_COLLAPSE_MATRIX.get())
                ? Math.min(MAX_MATRICES, stack.getCount()) : 0;
    }
    public int getBatchLimit() { return OverloadedIOPortThroughput.attemptLimit(getMatrixCount()); }
    public long getTransferCap() {
        return OverloadedIOPortThroughput.operationCap(getMatrixCount());
    }
    public int getTransferInterval() {
        return Math.max(1, 5 - upgrades.getInstalledUpgrades(AEItems.SPEED_CARD));
    }
    public int getLastBatches() { return lastBatches; }
    public Status getStatus() { return status; }

    @Override
    public com.lowdragmc.lowdraglib2.gui.ui.ModularUI createUi(net.minecraft.world.entity.player.Player player) {
        return com.moakiee.ae2lt.ui.machine.OverloadedIOPortUi.create(this, player);
    }
    public boolean hasPendingTransfer() { return pending != null; }
    public boolean isActive() {
        return level != null && !level.isClientSide ? getMainNode().isActive() : clientActive;
    }
    @Override public IConfigManager getConfigManager() { return settings; }
    @Override public IUpgradeInventory getUpgrades() { return upgrades; }
    @Override public InternalInventory getInternalInventory() { return inventory; }
    public InternalInventory getFilterInventory() { return filter; }
    public InternalInventory getMatrixInventory() { return matrix; }
    @Override public AECableType getCableConnectionType(Direction side) { return AECableType.SMART; }
    @Override public @Nullable InternalInventory getSubInventory(ResourceLocation id) {
        if (id.equals(ISegmentedInventory.UPGRADES)) return upgrades;
        if (id.equals(ISegmentedInventory.CELLS)) return inventory;
        return super.getSubInventory(id);
    }
    @Override protected InternalInventory getExposedInventoryForSide(Direction side) {
        return side == getTop() || side == getTop().getOpposite() ? inputExternal : outputExternal;
    }
    @Override public void onChangeInventory(AppEngInternalInventory inv, int slot) {
        if (inv == filter) {
            rebuildFilter();
            settingsChanged();
            return;
        }
        // Changing throughput keeps the current scan and the shared cooldown.
        if (inv == matrix) saveChanges();
        if (inv == input && scans != null) scans[slot] = null;
        wake();
    }
    @Override public void onReady() { super.onReady(); rebuildFilter(); }
    private void rebuildFilter() {
        var stack = filter.getStackInSlot(0);
        smart = stack.getItem() instanceof SmartFilterItem;
        filterEpoch = SmartFilterItem.epoch();
        rules = ImportFilter.read(stack, level == null ? null : level.registryAccess());
        java.util.Arrays.fill(scans, null);
    }
    private void wake() {
        getMainNode().ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
    }
    private void settingsChanged() {
        if (scans != null) java.util.Arrays.fill(scans, null);
        saveChanges();
        wake();
    }
    public void updateRedstoneState() { wake(); }
    private boolean enabled() {
        if (!upgrades.isInstalled(AEItems.REDSTONE_CARD)) return true;
        var mode = settings.getSetting(Settings.REDSTONE_CONTROLLED);
        return mode == RedstoneMode.IGNORE || (level.hasNeighborSignal(worldPosition)
                == (mode == RedstoneMode.HIGH_SIGNAL));
    }
    @Override public TickingRequest getTickingRequest(IGridNode node) {
        return new TickingRequest(1, 20, input.isEmpty() && pending == null, 1);
    }
    @Override public TickRateModulation tickingRequest(IGridNode node, int elapsed) {
        if (level == null || level.isClientSide) return TickRateModulation.SLEEP;
        lastBatches = 0;
        var grid = getMainNode().getGrid();
        if (grid == null || !getMainNode().isActive()) {
            status = Status.NO_NETWORK;
            return TickRateModulation.IDLE;
        }
        if (!enabled()) { status = Status.REDSTONE; return TickRateModulation.SLEEP; }
        if (pending == null && input.isEmpty()) { status = Status.IDLE; return TickRateModulation.SLEEP; }
        long now = level.getGameTime();
        // Inventory/settings alerts cannot bypass the shared interval or accumulate catch-up batches.
        if (lastTick != Long.MIN_VALUE && now >= lastTick && now - lastTick < getTransferInterval()) {
            return TickRateModulation.URGENT;
        }
        lastTick = now;
        if (pending != null) {
            // Already paid for and extracted. Never start another batch until this is safely stored.
            long inserted = grid.getStorageService().getInventory().insert(
                    pending.what(), pending.amount(), Actionable.MODULATE, source);
            if (inserted > 0) {
                pending = inserted == pending.amount() ? null
                        : new GenericStack(pending.what(), pending.amount() - inserted);
                saveChanges();
            }
            status = Status.RECOVERING;
            return pending == null ? TickRateModulation.URGENT : TickRateModulation.SLOWER;
        }
        if (SmartFilterItem.stale(rules) || rules == Rules.INVALID && filterEpoch != SmartFilterItem.epoch()) rebuildFilter();
        if (rules == Rules.INVALID) { status = Status.BLOCKED; return TickRateModulation.IDLE; }
        var mode = settings.getSetting(Settings.OPERATION_MODE);
        var storage = grid.getStorageService();
        var network = mode == OperationMode.FILL ? new FillCandidates(storage.getCachedInventory()) : null;
        boolean progressed = false;
        boolean unfinished = false;
        boolean noPower = false;
        boolean[] done = new boolean[CELL_SLOTS];
        int doneCount = 0;
        int probes = 0;
        int batchLimit = getBatchLimit();
        int probeLimit = network == null && !smart ? batchLimit : OverloadedIOPortThroughput.scanLimit(getMatrixCount());
        long transferCap = getTransferCap();
        var energy = grid.getEnergyService();
        while (probes < probeLimit && lastBatches < batchLimit && doneCount < CELL_SLOTS) {
            int slot = nextSlot;
            nextSlot = (nextSlot + 1) % CELL_SLOTS;
            if (done[slot]) continue;
            var stack = input.getStackInSlot(slot);
            if (stack.isEmpty()) { done[slot] = true; doneCount++; continue; }
            var scan = scans[slot];
            if (scan == null || scan.stack != stack || scan.mode != mode) {
                var cell = StorageCells.getCellInventory(stack, this::saveChanges);
                if (cell == null) cell = NeoEcoIntegration.openCell(stack, this::saveChanges);
                scan = new Scan(stack, cell, mode);
                scans[slot] = scan;
            }
            if (scan.cell == null) {
                progressed |= moveCell(slot);
                done[slot] = true; doneCount++; continue;
            }
            if (scan.keys == null) {
                scan.keys = network == null ? keys(scan.cell.getAvailableStacks()) : network.forCell(scan.cell);
                scan.started = now;
            }
            if (scan.cursor < scan.keys.size()) {
                // Retry a capped transfer once next cycle, then continue the shared round-robin scan.
                boolean retry = scan.retry != null && scan.retryAfter < now && scan.cursor > scan.retryCursor;
                var key = retry ? scan.retry : scan.keys.get(scan.cursor++);
                probes++;
                if (smart && rules != Rules.ALL && !rules.matcher().test(key)) {
                    if (retry) { scan.retry = null; scan.retryCursor = scan.cursor; }
                    unfinished = true;
                    continue;
                }
                long nativeCap = OverloadedIOPortThroughput.nativeAmountCap(transferCap, key.getAmountPerOperation());
                var result = network == null
                        ? OverloadedIOTransfer.move(scan.cell, storage.getInventory(), key, source, energy, nativeCap)
                        : OverloadedIOTransfer.fill(storage.getInventory(), scan.cell, key, source, energy,
                                Math.min(nativeCap, network.inventory.get(key)));
                if (retry && !result.powerBlocked()) {
                    scan.retry = null;
                    scan.retryCursor = scan.cursor;
                }
                if (network != null && result.inserted() == nativeCap) {
                    scan.retry = key;
                    scan.retryAfter = now;
                }
                if (result.inserted() > 0 || result.remainder() > 0) {
                    progressed = true;
                    scan.moved = true;
                    lastBatches++;
                    scan.cell.persist();
                    saveChanges();
                }
                if (result.remainder() > 0) {
                    pending = new GenericStack(key, result.remainder());
                    saveChanges();
                    status = Status.RECOVERING;
                    return TickRateModulation.URGENT;
                }
                // Power loss must not be interpreted as a completed pass for the HALF eject mode.
                if (result.powerBlocked()) {
                    if (!retry) scan.cursor--;
                    noPower = true;
                    break;
                }
            }
            if (scan.cursor == scan.keys.size()) {
                boolean stalled = !scan.moved;
                // A multi-tick scan must not eject a HALF cell while newly arrived keys remain unseen.
                if (stalled && network != null && scan.started != now
                        && settings.getSetting(Settings.FULLNESS_MODE) == FullnessMode.HALF) {
                    var seen = new java.util.HashSet<>(scan.keys);
                    var fresh = new ArrayList<AEKey>();
                    for (var key : network.forCell(scan.cell)) {
                        if (!seen.contains(key)) fresh.add(key);
                    }
                    if (!fresh.isEmpty()) {
                        scan.keys = new ArrayList<>(scan.keys);
                        scan.keys.addAll(fresh);
                        scan.started = now;
                        unfinished = true;
                        continue;
                    }
                }
                scan.cell.persist();
                if (smart && rules != Rules.ALL && settings.getSetting(Settings.FULLNESS_MODE) == FullnessMode.EMPTY) {
                    // A completed transfer pass still needs a budgeted check of the remaining contents.
                    if (scan.remaining == null) scan.remaining = keys(scan.cell.getAvailableStacks());
                    while (scan.checked < scan.remaining.size() && probes < probeLimit) {
                        probes++;
                        if (rules.matcher().test(scan.remaining.get(scan.checked++))) {
                            scan.matchRemaining = true;
                            break;
                        }
                    }
                    if (!scan.matchRemaining && scan.checked < scan.remaining.size()) { unfinished = true; continue; }
                }
                boolean eject = switch (settings.getSetting(Settings.FULLNESS_MODE)) {
                    case EMPTY -> scan.remaining == null ? isEmptyForFilter(scan.cell) : !scan.matchRemaining;
                    case FULL -> scan.cell.getStatus() == CellState.FULL;
                    case HALF -> stalled;
                };
                if (eject) progressed |= moveCell(slot);
                // Continue next tick. A full no-progress pass is needed for HALF, not a budget boundary.
                scans[slot] = null;
                done[slot] = true; doneCount++;
                unfinished |= !stalled;
            } else unfinished = true;
        }
        status = noPower ? Status.NO_POWER : progressed ? Status.ACTIVE : Status.BLOCKED;
        return progressed || unfinished ? TickRateModulation.URGENT : TickRateModulation.SLOWER;
    }
    /** Share the unpartitioned candidate list across all six slots for this work cycle. */
    private final class FillCandidates {
        private final KeyCounter inventory;
        private List<AEKey> shared;

        FillCandidates(KeyCounter inventory) {
            this.inventory = inventory;
        }

        List<AEKey> forCell(StorageCell cell) {
            // Prefer an exact whitelist over a fuzzy one. Cell insertion still validates the partition.
            if (cell instanceof BasicCellInventory basic && basic.isPreformatted()
                    && basic.getPartitionListMode() == IncludeExclude.WHITELIST
                    && (!basic.isFuzzy() || rules.whitelist().isEmpty() || rules.fuzzy())) {
                return lookup(basic.getConfigInventory().keySet(), basic.isFuzzy());
            }
            if (shared == null) {
                shared = rules.whitelist().isEmpty() ? keys(inventory) : lookup(rules.whitelist(), rules.fuzzy());
            }
            return shared;
        }

        private List<AEKey> lookup(Set<AEKey> configured, boolean fuzzy) {
            var result = new LinkedHashSet<AEKey>();
            var primaries = fuzzy ? java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>()) : null;
            for (var key : configured) {
                if (fuzzy) {
                    if (!primaries.add(key.getPrimaryKey())) continue;
                    // Keep every variant of the primary key. The filter and cell enforce their own thresholds.
                    for (var entry : inventory.findFuzzy(key, FuzzyMode.IGNORE_ALL)) {
                        if (entry.getLongValue() > 0 && (smart || rules.matcher().test(entry.getKey()))) result.add(entry.getKey());
                    }
                } else if (inventory.get(key) > 0 && (smart || rules.matcher().test(key))) {
                    result.add(key);
                }
            }
            return new ArrayList<>(result);
        }
    }

    private List<AEKey> keys(KeyCounter counter) {
        var result = new ArrayList<AEKey>();
        for (var entry : counter) {
            if (entry.getLongValue() > 0 && (smart || rules.matcher().test(entry.getKey()))) result.add(entry.getKey());
        }
        return result;
    }
    private boolean isEmptyForFilter(StorageCell cell) {
        if (rules == Rules.ALL) return cell.getStatus() == CellState.EMPTY;
        // Check current contents, not the scan snapshot or whether the destination accepts them.
        for (var entry : cell.getAvailableStacks()) {
            if (entry.getLongValue() > 0 && rules.matcher().test(entry.getKey())) return false;
        }
        return true;
    }
    private boolean moveCell(int slot) {
        var stack = input.getStackInSlot(slot);
        if (output.addItems(stack).isEmpty()) {
            input.setItemDirect(slot, ItemStack.EMPTY);
            saveChanges();
            return true;
        }
        return false;
    }
    private static final class Scan {
        final ItemStack stack;
        final StorageCell cell;
        final OperationMode mode;
        List<AEKey> keys;
        int cursor;
        List<AEKey> remaining;
        int checked;
        boolean matchRemaining;
        boolean moved;
        long started;
        AEKey retry;
        long retryAfter;
        int retryCursor;
        Scan(ItemStack stack, StorageCell cell, OperationMode mode) {
            this.stack = stack; this.cell = cell; this.mode = mode;
        }
    }
    @Override public void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        for (var scan : scans) if (scan != null && scan.cell != null) scan.cell.persist();
        super.saveAdditional(tag, registries);
        settings.writeToNBT(tag, registries);
        upgrades.writeToNBT(tag, "upgrades", registries);
        filter.writeToNBT(tag, FILTER, registries);
        matrix.writeToNBT(tag, MATRIX, registries);
        if (lastTick != Long.MIN_VALUE) tag.putLong(LAST_BATCH_TICK, lastTick);
        if (pending != null) tag.put(PENDING, GenericStack.writeTag(registries, pending));
    }
    @Override public void loadTag(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadTag(tag, registries);
        settings.readFromNBT(tag, registries);
        upgrades.readFromNBT(tag, "upgrades", registries);
        // AE2 omits empty inventories and readFromNBT only overlays present slots.
        // Replace the old contents so an empty snapshot cannot retain matrix bonuses or filter rules.
        filter.clear();
        matrix.clear();
        filter.readFromNBT(tag, FILTER, registries);
        matrix.readFromNBT(tag, MATRIX, registries);
        rebuildFilter();
        pending = GenericStack.readTag(registries, tag.getCompound(PENDING));
        java.util.Arrays.fill(scans, null);
        lastTick = tag.contains(LAST_BATCH_TICK) ? tag.getLong(LAST_BATCH_TICK) : Long.MIN_VALUE;
    }
    @Override public void exportSettings(SettingsFrom mode, DataComponentMap.Builder builder, @Nullable Player player) {
        super.exportSettings(mode, builder, player);
        if (mode == SettingsFrom.DISMANTLE_ITEM && pending != null && level != null) {
            builder.set(ModDataComponents.IO_PORT_PENDING.get(),
                    CustomData.of(GenericStack.writeTag(level.registryAccess(), pending)));
        }
    }
    @Override public void importSettings(SettingsFrom mode, DataComponentMap data, @Nullable Player player) {
        super.importSettings(mode, data, player);
        if (mode == SettingsFrom.DISMANTLE_ITEM && level != null) {
            var value = data.get(ModDataComponents.IO_PORT_PENDING.get());
            if (value != null) pending = GenericStack.readTag(level.registryAccess(), value.copyTag());
            saveChanges(); wake();
        }
    }
    @Override public void addAdditionalDrops(Level level, BlockPos pos, List<ItemStack> drops) {
        super.addAdditionalDrops(level, pos, drops);
        for (var stack : upgrades) if (!stack.isEmpty()) drops.add(stack);
        for (var stack : filter) if (!stack.isEmpty()) drops.add(stack);
        for (var stack : matrix) if (!stack.isEmpty()) drops.add(stack);
    }
    @Override public void clearContent() {
        super.clearContent(); upgrades.clear(); filter.clear(); matrix.clear(); pending = null;
        java.util.Arrays.fill(scans, null);
    }
    @Override public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        if (reason != IGridNodeListener.State.GRID_BOOT) markForUpdate();
        wake();
    }
    @Override protected void writeToStream(RegistryFriendlyByteBuf data) {
        super.writeToStream(data); data.writeBoolean(isActive());
    }
    @Override protected boolean readFromStream(RegistryFriendlyByteBuf data) {
        boolean changed = super.readFromStream(data);
        boolean active = data.readBoolean();
        changed |= active != clientActive;
        clientActive = active;
        return changed;
    }
}
