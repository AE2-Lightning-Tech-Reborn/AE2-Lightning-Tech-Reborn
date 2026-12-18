package com.moakiee.ae2lt.crafting.timewheel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.config.Actionable;
import appeng.api.config.CpuSelectionMode;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.CraftingJobStatus;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.crafting.CraftingLink;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.me.service.CraftingService;
import appeng.hooks.ticking.TickHandler;

import com.moakiee.ae2lt.crafting.big.BigCraftingService;
import com.moakiee.ae2lt.crafting.runtime.CraftingExecutionState;
import com.moakiee.ae2lt.crafting.runtime.CraftingTickBudget;
import com.moakiee.ae2lt.integration.pigmeecraft.CreativePigmeeCrafting;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapter;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import com.moakiee.thunderbolt.api.crafting.cpu.ExtendedCraftingCpuCluster;

/**
 * Shared-capacity time-wheel CPU that creates one virtual CPU per crafting job.
 */
public final class TimeWheelCraftingCpuPool implements ExtendedCraftingCpuCluster {
    private static final int PRODUCTIVE_DISPATCH_BASE_QUANTUM = 32;
    private static final int PRODUCTIVE_DISPATCH_MAX_QUANTUM = 512;
    private static final int DATA_VERSION = 1;
    private static final String TAG_VERSION = "version";
    private static final String TAG_CPUS = "cpus";
    private static final String TAG_ID = "id";
    private static final String TAG_RESERVED_BYTES = "reservedBytes";
    private static final String TAG_STATE = "state";
    private static final String TAG_CREATIVE_BOOST = "creativeBoost";

    private final TimeWheelCraftingCpuPoolHost host;
    @Nullable private final BigCraftingService standaloneExact;
    private final Map<UUID, PoolEntry> activeCpus = new LinkedHashMap<>();

    private long totalStorage;
    private int sharedCoProcessors;
    private long maxCopiesPerTick;
    private boolean unboundedBatch;
    /** Limits without the creative pigmee, kept while it lends {@link CreativePigmeeCrafting#BOOST}. */
    private long baseStorage;
    private int baseCoProcessors;
    private long baseCopiesPerTick;
    private boolean baseUnboundedBatch;
    private boolean creativeBoost;
    private boolean fastPlanningEnabled = true;
    private long remainingStorage;
    private boolean cpuListChanged;
    private final TianshuGlobalBatchProviderAdapter globalBatchProviderAdapter =
            new TianshuGlobalBatchProviderAdapter();
    private final CraftingExecutionState execution = new CraftingExecutionState();
    private final CraftingTickBudget tickBudget = new CraftingTickBudget();
    private final TickProviderDispatchSchedule dispatchSchedule = new TickProviderDispatchSchedule();
    private final ArrayList<ScheduledCpu> scheduledCpusScratch = new ArrayList<>();
    private final ArrayList<ScheduledCpu> priorityRetries = new ArrayList<>();

    public TimeWheelCraftingCpuPool(TimeWheelCraftingCpuPoolHost host,
                                    long totalStorage,
                                    int sharedCoProcessors,
                                    long maxCopiesPerTick,
                                    boolean unboundedBatch) {
        if (totalStorage < 0L) {
            throw new IllegalArgumentException("Total crafting storage must not be negative.");
        }
        if (sharedCoProcessors < 0) {
            throw new IllegalArgumentException("Shared co-processors must not be negative.");
        }
        this.host = host;
        var profile = host == null ? null : host.standaloneExactProfile();
        this.standaloneExact = profile == null ? null : new BigCraftingService(host, () -> profile);
        this.totalStorage = totalStorage;
        this.sharedCoProcessors = sharedCoProcessors;
        this.maxCopiesPerTick = Math.max(1L, maxCopiesPerTick);
        this.unboundedBatch = unboundedBatch;
        this.remainingStorage = totalStorage;
        rememberBaseLimits();
        Ae2LtTimeWheelCraftingCpuLogic.preloadSubmitClasses();
    }

    @Nullable
    public BigCraftingService standaloneExact() {
        return standaloneExact;
    }

    public TimeWheelCraftingCpuPoolHost getHost() {
        return host;
    }

    @Override
    public boolean isFastPlanningEnabled() {
        return fastPlanningEnabled;
    }

    @Override
    public int getCpuPriority() {
        return host == null ? 0 : host.getCpuPriority();
    }

    public void setFastPlanningEnabled(boolean enabled) {
        fastPlanningEnabled = enabled;
    }

    public BatchProviderAdapter batchProviderAdapter() {
        return globalBatchProviderAdapter;
    }

    public void reconfigure(long totalStorage,
                            int sharedCoProcessors,
                            long maxCopiesPerTick,
                            boolean unboundedBatch) {
        if (!activeCpus.isEmpty()) {
            throw new IllegalStateException("Cannot reconfigure a time-wheel CPU pool with retained state.");
        }
        if (totalStorage < 0L) {
            throw new IllegalArgumentException("Total crafting storage must not be negative.");
        }
        if (sharedCoProcessors < 0) {
            throw new IllegalArgumentException("Shared co-processors must not be negative.");
        }
        this.totalStorage = totalStorage;
        this.sharedCoProcessors = sharedCoProcessors;
        this.maxCopiesPerTick = Math.max(1L, maxCopiesPerTick);
        this.unboundedBatch = unboundedBatch;
        this.remainingStorage = totalStorage;
        rememberBaseLimits();
        this.creativeBoost = false;
        this.cpuListChanged = true;
        host.markCpuDirty();
    }

    private void rememberBaseLimits() {
        baseStorage = totalStorage;
        baseCoProcessors = sharedCoProcessors;
        baseCopiesPerTick = maxCopiesPerTick;
        baseUnboundedBatch = unboundedBatch;
    }

    /**
     * A creative pigmee on an ordinary pigmee unit lends it unlimited storage and multidimensional
     * parallelism. Taking the doll away cancels the orders that no longer fit.
     */
    private void refreshCreativeBoost() {
        boolean boost = CreativePigmeeCrafting.boosted(host);
        if (boost == creativeBoost) return;
        setCreativeBoost(boost);
        for (var entry : activeCpus.values()) {
            entry.cpu().setLimits(sharedCoProcessors, maxCopiesPerTick, unboundedBatch);
        }
        if (!boost) {
            long left = totalStorage;
            for (var entry : List.copyOf(activeCpus.values())) {
                if (entry.reservedBytes() <= left) {
                    left -= entry.reservedBytes();
                } else {
                    entry.cpu().cancelJob();
                }
            }
            removeDrainedCpus();
        }
        recalculateRemainingStorage();
        cpuListChanged = true;
        host.markCpuDirty();
    }

    private void setCreativeBoost(boolean boost) {
        var lent = CreativePigmeeCrafting.BOOST;
        creativeBoost = boost;
        totalStorage = boost ? lent.storageBytes() : baseStorage;
        sharedCoProcessors = boost ? lent.coProcessors() : baseCoProcessors;
        maxCopiesPerTick = boost ? Math.max(1L, lent.maxCopiesPerTick()) : baseCopiesPerTick;
        unboundedBatch = boost ? lent.unboundedBatch() : baseUnboundedBatch;
    }

    @Override
    public List<TimeWheelCraftingCPU> getActiveCpus() {
        var result = new ArrayList<TimeWheelCraftingCPU>(activeCpus.size());
        for (var entry : activeCpus.values()) {
            result.add(entry.cpu());
        }
        return List.copyOf(result);
    }

    @Override
    public java.util.Collection<? extends appeng.api.networking.crafting.ICraftingCPU> getVisibleCpus() {
        var result = new ArrayList<appeng.api.networking.crafting.ICraftingCPU>(getActiveCpus());
        var service = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
        if (service != null && service.cpu() != null) result.add(service.cpu());
        return result;
    }

    @Override
    public long tickCraftingLogic(IEnergyService energyService, ICraftingService craftingService) {
        if (!(craftingService instanceof CraftingService concreteCraftingService)) {
            throw new IllegalArgumentException(
                    "TimeWheel requires AE2's concrete CraftingService implementation");
        }
        if (!execution.tryEnter()) return Long.MIN_VALUE;
        try {
            return tickCraftingLogicGuarded(energyService, concreteCraftingService);
        } finally {
            execution.leave();
        }
    }

    private long tickCraftingLogicGuarded(IEnergyService energyService, CraftingService craftingService) {
        resolvePendingLoad();
        refreshCreativeBoost();
        var latestChange = new long[] {Long.MIN_VALUE};
        int successfulDispatchBudget = sharedCoProcessors >= Integer.MAX_VALUE - 1
                ? Integer.MAX_VALUE : sharedCoProcessors + 1;
        long now = TickHandler.instance().getCurrentTick();
        tickBudget.begin(now, successfulDispatchBudget, Long.MAX_VALUE);
        dispatchSchedule.beginTick(now);
        globalBatchProviderAdapter.beginTick(now);

        var scheduledCpus = this.scheduledCpusScratch;
        scheduledCpus.clear();
        long perCpuCopyCap = unboundedBatch ? Long.MAX_VALUE : maxCopiesPerTick;
        for (var entry : activeCpus.values()) {
            var scheduled = entry.scheduled;
            scheduled.remainingCopies = perCpuCopyCap;
            scheduledCpus.add(scheduled);
        }

        var currentBatchProviderAdapter = batchProviderAdapter();
        try {
            ProductiveDispatchScheduler.DispatchWorker<ScheduledCpu> worker = (scheduled, allowance) -> {
                if (scheduled.remainingCopies <= 0L) return 0;
                var usage = tickScheduledCpu(scheduled, allowance, energyService, craftingService,
                        now, currentBatchProviderAdapter);
                latestChange[0] = Math.max(latestChange[0],
                        scheduled.entry.cpu().getCraftingLogic().getWaitingKeysModifiedOnTick());
                return usage.successfulDispatches();
            };
            ProductiveDispatchScheduler.runAdaptive(tickBudget.remainingOperations(),
                    PRODUCTIVE_DISPATCH_BASE_QUANTUM, PRODUCTIVE_DISPATCH_MAX_QUANTUM, scheduledCpus, worker);
            // One bounded retry for orders that yielded during discovery. Both budgets carry over.
            if (tickBudget.remainingOperations() > 0 && scheduledCpus.size() > 1) {
                for (var scheduled : scheduledCpus) {
                    if (scheduled.remainingCopies > 0 && scheduled.entry.cpu().getCraftingLogic().retryPriorityWaits()) {
                        priorityRetries.add(scheduled);
                    }
                }
                if (!priorityRetries.isEmpty()) {
                    ProductiveDispatchScheduler.runAdaptive(tickBudget.remainingOperations(),
                            PRODUCTIVE_DISPATCH_BASE_QUANTUM, PRODUCTIVE_DISPATCH_MAX_QUANTUM, priorityRetries, worker);
                }
            }
        } finally {
            // ProductiveDispatchScheduler may revisit one virtual CPU several times in this
            // physical tick. Only roll its still-due tasks forward after every visit is done.
            for (int i = 0, size = scheduledCpus.size(); i < size; i++) {
                scheduledCpus.get(i).entry.cpu().getCraftingLogic().finishPhysicalSchedulingTick();
            }
            priorityRetries.clear();
            scheduledCpus.clear();
        }
        rotateSchedulingOrder();
        removeDrainedCpus();
        var bigService = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
        if (bigService != null) latestChange[0] = Math.max(latestChange[0], bigService.waitingChangedAt());
        return latestChange[0];
    }

    private Ae2LtTimeWheelCraftingCpuLogic.TickUsage tickScheduledCpu(
            ScheduledCpu scheduled,
            int dispatchBudget,
            IEnergyService energyService,
            CraftingService craftingService,
            long now,
            @Nullable BatchProviderAdapter localAdapter) {
        var logic = scheduled.entry.cpu().getCraftingLogic();
        int before = logic.successfulDispatchesInTick(now);
        try {
            var usage = logic.tickCraftingLogic(
                    energyService,
                    craftingService,
                    dispatchBudget,
                    scheduled.remainingCopies,
                    dispatchSchedule,
                    now,
                    localAdapter);
            if (scheduled.remainingCopies != Long.MAX_VALUE) {
                scheduled.remainingCopies = Math.max(
                        0L,
                        scheduled.remainingCopies - usage.dispatchedCopies());
            }
            return usage;
        } finally {
            // A notification may throw after dispatch accounting. That work still spent CPU time.
            tickBudget.consume(logic.successfulDispatchesInTick(now) - before, 0);
        }
    }

    private void rotateSchedulingOrder() {
        if (activeCpus.size() <= 1) return;
        var iterator = activeCpus.entrySet().iterator();
        if (!iterator.hasNext()) return;
        var first = iterator.next();
        UUID id = first.getKey();
        PoolEntry entry = first.getValue();
        iterator.remove();
        activeCpus.put(id, entry);
    }

    @Override
    public void addWaitingKeys(Set<AEKey> waitingKeys) {
        for (var entry : activeCpus.values()) {
            entry.cpu().getCraftingLogic().getAllWaitingFor(waitingKeys);
        }
        var service = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
        if (service != null) service.addWaitingKeys(waitingKeys);
    }

    @Override
    public long insert(AEKey what, long amount, Actionable mode) {
        long inserted = 0L;
        for (var entry : activeCpus.values()) {
            if (inserted >= amount) {
                break;
            }
            inserted += entry.cpu().getCraftingLogic().insert(what, amount - inserted, mode);
        }
        var service = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
        if (service != null && inserted < amount) inserted += service.insert(what, amount - inserted, mode);
        return inserted;
    }

    @Override
    public long getRequestedAmount(AEKey what) {
        long requested = 0L;
        for (var entry : activeCpus.values()) {
            requested = saturatingAdd(requested, entry.cpu().getCraftingLogic().getWaitingFor(what));
        }
        var service = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
        if (service != null) requested = saturatingAdd(requested, service.requested(what));
        return requested;
    }

    @Override
    public void restoreCraftingLinks(Consumer<ICraftingLink> consumer) {
        for (var entry : activeCpus.values()) {
            var maybeLink = entry.cpu().getCraftingLogic().getLastLink();
            if (maybeLink instanceof CraftingLink link) {
                consumer.accept(link);
            }
        }
    }

    @Override
    public boolean consumeCpuListChanged() {
        var bigService = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
        boolean changed = cpuListChanged | (bigService != null && bigService.consumeCpuListChanged());
        cpuListChanged = false;
        return changed;
    }

    @Override
    public ICraftingSubmitResult submitJob(IGrid grid,
                                            ICraftingPlan plan,
                                            IActionSource src,
                                            @Nullable ICraftingRequester requester) {
        if (!isActive() || !canHandle(plan)) {
            return CraftingSubmitResult.CPU_OFFLINE;
        }
        // Manual selection retains a menu's CPU reference and bypasses the service's automatic
        // candidate lookup. A split/merge or port rebind can leave that reference active in a
        // different grid, or absent from this service's tick/return routing. Reject it before
        // creating a virtual CPU or extracting materials; both paths must use the owning service.
        if (host.getGrid() != grid
                || !(grid.getCraftingService() instanceof CraftingService craftingService)
                || !craftingService.hasCpu(this)) {
            return CraftingSubmitResult.CPU_OFFLINE;
        }

        if (plan instanceof com.moakiee.ae2lt.crafting.big.BigCraftingPlan big) {
            var service = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
            if (requester != null || service == null) return CraftingSubmitResult.INCOMPLETE_PLAN;
            if (service.busy()) return CraftingSubmitResult.CPU_BUSY;
            if (!service.submit(big.target(),big.amount(),big.exact(),src)) return CraftingSubmitResult.INCOMPLETE_PLAN;
            return CraftingSubmitResult.successful(service.cpu());
        }
        boolean infiniteStorage = hasInfiniteStorage();
        // A boosted unit still records the real size, so losing the boost can tell what no longer fits.
        long reservedBytes = infiniteStorage && !creativeBoost ? 0L : Math.max(0L, plan.bytes());
        if (!infiniteStorage && reservedBytes > remainingStorage) {
            return CraftingSubmitResult.CPU_TOO_SMALL;
        }

        var id = UUID.randomUUID();
        long cpuStorage = infiniteStorage ? Long.MAX_VALUE : reservedBytes;
        var cpu = new TimeWheelCraftingCPU(
                host, cpuStorage, sharedCoProcessors, maxCopiesPerTick, unboundedBatch);
        var entry = new PoolEntry(id, reservedBytes, cpu);
        activeCpus.put(id, entry);
        remainingStorage -= reservedBytes;

        var result = cpu.submitJob(grid, plan, src, requester);
        if (!result.successful()) {
            if (!cpu.hasPersistentState()) {
                activeCpus.remove(id);
                clearIdleAdapterCaches();
                recalculateRemainingStorage();
            } else {
                cpuListChanged = true;
                host.markCpuDirty();
            }
            return result;
        }

        cpuListChanged = true;
        host.markCpuDirty();
        return result;
    }

    @Override
    public boolean canHandle(ICraftingPlan plan) {
        var forced = com.moakiee.ae2lt.integration.eaep.EaepForcedCraftingPlanAccess.read(plan);
        if (forced == null) {
            return false;
        }
        plan = forced.original();
        if (plan instanceof com.moakiee.ae2lt.crafting.big.BigCraftingPlan) {
            var service = com.moakiee.ae2lt.crafting.big.BigCraftingMenus.service(this);
            return service != null && service.available() && !service.busy();
        }
        if (plan instanceof LoopCraftingPlan loopPlan) {
            return loopPlan.canRunOn(host);
        }
        return ExtendedCraftingCpuCluster.super.canHandle(plan);
    }

    public void cancelAll() {
        for (var entry : List.copyOf(activeCpus.values())) {
            entry.cpu().cancelJob();
        }
        removeDrainedCpus();
    }

    /**
     * Best-effort release used before a host controller is removed. Ordinary
     * jobs and already-held contents are returned to host storage/the ME
     * network; a closed-loop job waiting for reusable seeds remains serialized.
     */
    public void tryReleaseContents() {
        for (var entry : List.copyOf(activeCpus.values())) {
            entry.cpu().tryReleaseContents();
        }
        removeDrainedCpus();
    }

    public boolean hasPersistentState() {
        return !activeCpus.isEmpty();
    }

    public void writeToNBT(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putInt(TAG_VERSION, DATA_VERSION);
        var cpuList = new ListTag();
        for (var entry : activeCpus.values()) {
            if (!entry.cpu().hasPersistentState()) {
                continue;
            }
            var state = new CompoundTag();
            entry.cpu().writeToNBT(state, registries);

            var entryTag = new CompoundTag();
            entryTag.putUUID(TAG_ID, entry.id());
            entryTag.putLong(TAG_RESERVED_BYTES, entry.reservedBytes());
            entryTag.put(TAG_STATE, state);
            cpuList.add(entryTag);
        }
        if (!cpuList.isEmpty()) {
            tag.put(TAG_CPUS, cpuList);
            if (creativeBoost) tag.putBoolean(TAG_CREATIVE_BOOST, true);
        }
    }

    public void readFromNBT(CompoundTag tag, HolderLookup.Provider registries) {
        // Orders saved under a boost keep it until the first tick can look for the doll.
        setCreativeBoost(tag.getBoolean(TAG_CREATIVE_BOOST));
        resetCpuPool();
        cpuListChanged = false;

        var cpuList = tag.getList(TAG_CPUS, Tag.TAG_COMPOUND);
        for (int i = 0; i < cpuList.size(); i++) {
            var entryTag = cpuList.getCompound(i);
            if (!entryTag.hasUUID(TAG_ID)
                    || !entryTag.contains(TAG_RESERVED_BYTES, Tag.TAG_LONG)
                    || !entryTag.contains(TAG_STATE, Tag.TAG_COMPOUND)) {
                continue;
            }

            var id = entryTag.getUUID(TAG_ID);
            if (activeCpus.containsKey(id)) {
                id = UUID.randomUUID();
            }
            boolean infiniteStorage = hasInfiniteStorage();
            long reservedBytes = infiniteStorage && !creativeBoost
                    ? 0L : Math.max(0L, entryTag.getLong(TAG_RESERVED_BYTES));
            long cpuStorage = infiniteStorage ? Long.MAX_VALUE : reservedBytes;
            var cpu = new TimeWheelCraftingCPU(
                    host, cpuStorage, sharedCoProcessors, maxCopiesPerTick, unboundedBatch);
            cpu.readFromNBT(entryTag.getCompound(TAG_STATE), registries);
            activeCpus.put(id, new PoolEntry(id, reservedBytes, cpu));
        }
        recalculateRemainingStorage();
        cpuListChanged = !activeCpus.isEmpty();
    }

    @Override
    public void prepareForCraftingService() {
        resolvePendingLoad();
    }

    public void resolvePendingLoad() {
        for (var entry : activeCpus.values()) {
            entry.cpu().resolvePendingLoad();
        }
        removeDrainedCpus();
    }

    public void addRemovalDrops(Level level, BlockPos pos, List<ItemStack> drops) {
        for (var entry : activeCpus.values()) {
            entry.cpu().addRemovalDrops(level, pos, drops);
        }
    }

    public void clearRemovedContent() {
        for (var entry : activeCpus.values()) {
            entry.cpu().clearRemovedContent();
        }
        resetCpuPool();
        cpuListChanged = true;
    }

    private void resetCpuPool() {
        activeCpus.clear();
        clearIdleAdapterCaches();
        remainingStorage = totalStorage;
    }

    public void invalidate(Level level, BlockPos pos, List<ItemStack> drops) {
        addRemovalDrops(level, pos, drops);
        clearRemovedContent();
        host.markCpuDirty();
    }

    @Override
    public boolean isBusy() {
        return false;
    }

    @Nullable
    @Override
    public CraftingJobStatus getJobStatus() {
        return null;
    }

    @Override
    public void cancelJob() {
    }

    @Override
    public long getAvailableStorage() {
        return remainingStorage;
    }

    public long getTotalStorage() {
        return totalStorage;
    }

    public boolean hasInfiniteStorage() {
        return totalStorage == Long.MAX_VALUE;
    }

    @Override
    public int getCoProcessors() {
        return sharedCoProcessors;
    }

    public long getMaxCopiesPerTick() {
        return maxCopiesPerTick;
    }

    public boolean hasUnboundedBatch() {
        return unboundedBatch;
    }

    @Nullable
    @Override
    public Component getName() {
        return host.getDisplayName();
    }

    @Override
    public CpuSelectionMode getSelectionMode() {
        return host.getSelectionMode();
    }

    @Override
    public boolean isActive() {
        return host.isCpuActive();
    }

    private void removeDrainedCpus() {
        boolean changed = false;
        var iterator = activeCpus.entrySet().iterator();
        while (iterator.hasNext()) {
            var entry = iterator.next().getValue();
            if (entry.cpu().hasPersistentState()) {
                continue;
            }
            iterator.remove();
            changed = true;
        }
        clearIdleAdapterCaches();
        if (changed) {
            recalculateRemainingStorage();
            cpuListChanged = true;
            host.markCpuDirty();
        }
    }

    private void clearIdleAdapterCaches() {
        if (activeCpus.isEmpty()) {
            globalBatchProviderAdapter.clearTickCaches();
        }
    }

    private void recalculateRemainingStorage() {
        long remaining = totalStorage;
        for (var entry : activeCpus.values()) {
            long reserved = entry.reservedBytes();
            remaining = reserved >= remaining ? 0L : remaining - reserved;
            if (remaining == 0L) {
                break;
            }
        }
        remainingStorage = remaining;
    }

    private static long saturatingAdd(long left, long right) {
        if (right <= 0L) {
            return left;
        }
        return left >= Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right;
    }

    private static final class PoolEntry {
        private final UUID id;
        private final long reservedBytes;
        private final TimeWheelCraftingCPU cpu;
        private final ScheduledCpu scheduled;

        private PoolEntry(UUID id, long reservedBytes, TimeWheelCraftingCPU cpu) {
            this.id = id;
            this.reservedBytes = reservedBytes;
            this.cpu = cpu;
            this.scheduled = new ScheduledCpu(this, Long.MAX_VALUE);
        }

        private UUID id() {
            return id;
        }

        private long reservedBytes() {
            return reservedBytes;
        }

        private TimeWheelCraftingCPU cpu() {
            return cpu;
        }
    }

    private static final class ScheduledCpu {
        private final PoolEntry entry;
        private long remainingCopies;

        private ScheduledCpu(PoolEntry entry, long remainingCopies) {
            this.entry = entry;
            this.remainingCopies = remainingCopies;
        }
    }
}
