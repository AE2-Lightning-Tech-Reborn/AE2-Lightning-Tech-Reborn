package com.moakiee.ae2lt.crafting.timewheel;

import com.moakiee.ae2lt.integration.neoeco.NeoEcoIntegration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

import com.google.common.base.Preconditions;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.config.Actionable;
import appeng.crafting.inv.ChildCraftingSimulationState;
import com.moakiee.ae2lt.crafting.runtime.OrderPriority;
import com.moakiee.ae2lt.crafting.runtime.ProviderOrderPriorities;
import appeng.api.config.PowerMultiplier;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.features.IPlayerRegistry;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingLink;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails;
import com.moakiee.thunderbolt.api.crafting.cpu.ExtendedCraftingCpuClusterHost;
import appeng.core.AELog;
import appeng.core.network.ClientboundPacket;
import appeng.core.network.clientbound.CraftingJobStatusPacket;
import appeng.crafting.CraftingLink;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.execution.CraftingSubmitResult;
import appeng.crafting.execution.ElapsedTimeTracker;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.hooks.ticking.TickHandler;
import appeng.me.service.CraftingService;

import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapter;
import com.moakiee.thunderbolt.core.crafting.batch.BatchExecutor;
import com.moakiee.thunderbolt.core.crafting.batch.BatchCpuAccounting;
import com.moakiee.thunderbolt.api.crafting.batch.BatchTaskHandle;
import com.moakiee.ae2lt.crafting.timewheel.allocation.TimeWheelInputExtractor;
import com.moakiee.ae2lt.crafting.timewheel.allocation.ExecutionInputAllocator;
import com.moakiee.ae2lt.crafting.timewheel.allocation.TimeWheelBatchInputAllocation;
import com.moakiee.ae2lt.crafting.timewheel.allocation.ExecutionTaskInputs;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;
import com.moakiee.ae2lt.crafting.runtime.api.CraftingTaskPriorities;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.crafting.runtime.CraftingDispatch;
import com.moakiee.ae2lt.crafting.runtime.CraftingExecutionState;
import com.moakiee.ae2lt.crafting.runtime.CraftingTickBudget;
import com.moakiee.thunderbolt.core.crafting.support.CraftingPatternDelegates;
import com.moakiee.thunderbolt.core.crafting.support.CraftingProviderRevision;
import com.moakiee.thunderbolt.core.crafting.support.FinalOutputProgress;
import com.moakiee.thunderbolt.core.crafting.loop.CraftingTaskPersistenceDefinition;
import com.moakiee.thunderbolt.core.crafting.loop.IPrioritizedCraftingTask;
import com.moakiee.thunderbolt.core.crafting.loop.ISeedPreservingCraftingTask;
import com.moakiee.thunderbolt.core.crafting.loop.ReusableSeedPattern;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.ElapsedTimeTrackerAccessor;
import com.moakiee.ae2lt.overload.runtime.cpu.OverloadClaimResult;
import com.moakiee.ae2lt.overload.runtime.cpu.OverloadConsumerCredit;
import com.moakiee.ae2lt.overload.runtime.cpu.OverloadCpuStateManager;
import com.moakiee.ae2lt.overload.runtime.cpu.OverloadPatternReference;
import com.moakiee.ae2lt.overload.runtime.cpu.OverloadReusableSeedMetadata;
import com.moakiee.ae2lt.overload.runtime.model.MatchMode;
import com.moakiee.ae2lt.overload.runtime.pattern.OverloadedProviderOnlyPatternDetails;
import com.moakiee.thunderbolt.core.crafting.loop.PatternFiringExpander;
import com.moakiee.ae2lt.crafting.runtime.ExecuteLoopPattern;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import com.moakiee.thunderbolt.core.crafting.pattern.PlannedInputPattern;
import com.moakiee.thunderbolt.core.crafting.planner.Sat;
import com.moakiee.ae2lt.integration.eaep.EaepForcedCraftingPlanAccess;
import com.moakiee.ae2lt.api.crafting.IndeterminateSubmissionException;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelCraftingApi;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelFastPath;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelJobContext;
import appeng.api.networking.crafting.ICraftingCPU;

public final class Ae2LtTimeWheelCraftingCpuLogic {
    private static final int WHEEL_SIZE = 64;
    private static final int WHEEL_MASK = WHEEL_SIZE - 1;
    private static final int MAX_TASK_PROBES_PER_TICK = 262_144;
    private static final int RETRY_DELAY_TICKS = 4;
    private static final int MAX_BUSY_BACKOFF_TICKS = 8;
    private static final int INITIAL_ORDINARY_BULK_CAP = 64;
    private static final int PARKED_TASK_SAFETY_DELAY_TICKS = 32;
    private static final Comparator<PrioritizedEntry> PRIORITIZED_ENTRY_COMPARATOR = (left, right) -> {
        int compared = CraftingTaskPriorities.compare(left.details(), right.details());
        return compared != 0 ? compared : Long.compare(left.seq(), right.seq());
    };
    private static final String TAG_INVENTORY = "inventory";
    private static final String TAG_DIRECT_OUTPUTS = "deferredDeliveryRemainders";
    private static final String TAG_JOB = "job";
    private static final String TAG_OVERLOAD_STATE = "ae2ltOverloadState";
    private static final String TAG_AUTO_LOOP_LOANS = "autoLoopHostLoans";
    private static final String TAG_SEED_RETURN_QUOTA = "reusableSeedReturnQuota";
    private static final String TAG_SEED_RETURN_QUOTA_FINALIZED = "reusableSeedReturnQuotaFinalized";
    private static final String TAG_RETAINED_FINAL_OUTPUTS = "retainedLoopFinalOutputs";
    private static final String TAG_PENDING_REQUESTER_OUTPUTS = "pendingRequesterFinalOutputs";

    private static final String NBT_LINK = "link";
    private static final String NBT_PLAYER_ID = "playerId";
    private static final String NBT_FINAL_OUTPUT = "finalOutput";
    private static final String NBT_WAITING_FOR = "waitingFor";
    private static final String NBT_TIME_TRACKER = "timeTracker";
    private static final String NBT_REMAINING_AMOUNT = "remainingAmount";
    private static final String NBT_TASKS = "tasks";
    private static final String NBT_SUSPENDED = "suspended";
    private static final String NBT_SOFT_CANCELLING = "softCancelling";
    private static final String NBT_CLOSED_LOOP_JOB = "closedLoopJob";
    private static final String NBT_CRAFTING_PROGRESS = "#craftingProgress";
    private static final String NBT_INPUT_SEED = "#inputSeed";
    private static final String NBT_INITIAL_SEED = "#initialSeed";
    private static final String NBT_OUTPUT_SEED = "#outputSeed";
    private static final String NBT_SEED_CONSUMER = "#seedConsumer";
    private static final String NBT_OUTPUT_SEED_CREDITS = "#outputSeedCredits";
    private static final String NBT_SHARED_OUTPUT_SEED_CREDITS = "#sharedOutputSeedCredits";
    private static final String NBT_CREDIT_CONSUMER = "consumer";
    private static final String NBT_CREDIT_ITEMS = "items";
    private static final String NBT_INTEGRATIONS = "ae2ltIntegrations";

    private final TimeWheelCraftingCPU cpu;
    private final ListCraftingInventory inventory = new ListCraftingInventory(this::onInventoryChange);
    private final CraftingMaterialReadiness materialReadiness = new CraftingMaterialReadiness(inventory);
    // Already accounted output must never become fresh job input or completion credit again.
    private final ListCraftingInventory directOutputRemainders = new ListCraftingInventory(this::postChange);
    private final CraftingExecutionState execution = new CraftingExecutionState();
    private final CraftingTickBudget tickBudget = new CraftingTickBudget();
    @Nullable private AEKey stagedDirectOutput;
    @Nullable private TimeWheelJob activeDispatchJob;
    @Nullable private CraftingDispatch dispatchTransaction;
    private final Set<Consumer<AEKey>> listeners = new HashSet<>();
    private final Map<IPatternDetails, IdentityHashMap<ICraftingProvider, Boolean>> batchedByTask = new HashMap<>();
    private final ArrayDeque<IPatternDetails>[] taskWheel = createWheel();
    private final PriorityQueue<PrioritizedEntry> duePriorityHeap = new PriorityQueue<>(PRIORITIZED_ENTRY_COMPARATOR);
    private boolean duePriorityHeapDirty = true;
    private long prioritySeq;
    private int queuedTaskCount;
    // Parked tasks are indexed by AEKey#getPrimaryKey() (item id, ignoring components/damage), not the
    // exact declared input key: providers like the matter warping matrix return container items as a
    // DIFFERENT exact key (e.g. a durability tool at damage+1), and an exact-key index would never see
    // the return and leave the task to the 32-tick safety poll alone.
    private final TimeWheelTaskWakeIndex<IPatternDetails> tasksParkedByMissingKey = new TimeWheelTaskWakeIndex<>();
    private final Set<AEKey> batchedStatusChanges = new HashSet<>();
    private final List<AEKey> statusChangeScratch = new ArrayList<>();
    private final Set<IPatternDetails> nonBatchTasks = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<IPatternDetails> batchExhaustedThisTick = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<IPatternDetails> batchSucceededThisTick = Collections.newSetFromMap(new IdentityHashMap<>());
    private long cachedProviderRevision = Long.MIN_VALUE;
    private long cachedPoolAdapterEpoch = Long.MIN_VALUE;
    private long cachedOverloadedToggleEpoch = Long.MIN_VALUE;
    private final KeyCounter scratchExpectedOutputs = new KeyCounter();
    private final KeyCounter scratchExpectedContainerItems = new KeyCounter();
    private final SingleTaskBatchJobView scratchBatchJobView = new SingleTaskBatchJobView();
    // Pattern power depends only on the (fixed) input amounts of a pattern, so it is constant across
    // every copy pushed for a given task. Caching it removes calculatePatternPower from the hot
    // per-copy dispatch loop (it was ~7% of the CPU tick in profiling). Keyed by pattern identity;
    // cleared on every job lifecycle transition below.
    private final Map<IPatternDetails, Double> patternPowerCache = new IdentityHashMap<>();
    private final TickProviderDispatchSchedule standaloneDispatchSchedule = new TickProviderDispatchSchedule();
    private final KeyCounter seedReturnQuota = new KeyCounter();
    // Null preserves the original return policy for encoded jobs and old saves.
    private @Nullable KeyCounter autoLoopHostLoans;
    private final KeyCounter retainedFinalOutputs = new KeyCounter();
    private final KeyCounter pendingRequesterOutputs = new KeyCounter();
    @Nullable
    private AEKey requesterOutputInFlight;
    private final PendingRequesterOutputWarning pendingRequesterOutputWarning =
            new PendingRequesterOutputWarning();
    private final LoopSeedLedgerBook loopSeedLedgers = new LoopSeedLedgerBook();
    private final TimeWheelJobIntegrations integrations = new TimeWheelJobIntegrations();

    @Nullable
    private TimeWheelJob job;
    @Nullable
    private CompoundTag pendingJobTag;
    @Nullable
    private CompoundTag pendingOverloadTag;
    private long lastModifiedOnTick = TickHandler.instance().getCurrentTick();
    private long waitingKeysModifiedOnTick = TickHandler.instance().getCurrentTick();
    private long schedulerTick = Long.MIN_VALUE;
    private long batchTick = Long.MIN_VALUE;
    private long physicalMaintenanceTick = Long.MIN_VALUE;
    private boolean physicalTickBatchOpen;
    private boolean suppressingRollbackWake;
    private int wheelCursor;
    @Nullable
    private IPatternDetails preferredTask;
    private boolean queueRebuildNeeded = true;
    private boolean cantStoreItems;
    private boolean batchingStatusChanges;
    private boolean seedReturnQuotaFinalized;

    private static volatile boolean submitClassesPreloaded;

    static void preloadSubmitClasses() {
        if (submitClassesPreloaded) {
            return;
        }
        submitClassesPreloaded = true;
        // Trigger one-time class loading when the CPU pool is created so the first
        // submitted crafting order does not absorb cold JVM class-loading latency.
        Class<?>[] classes = {
                TimeWheelCraftingCPU.class,
                TimeWheelJob.class,
                TaskProgress.class,
                JobContext.class,
                TimeWheelPlan.class,
                UsedItemsOverridePlan.class,
                SingleTaskBatchJobView.class,
                PrioritizedEntry.class,
                AdaptiveLoopSeedLoans.class,
                ExecutionInputAllocator.class,
                ExecutionTaskInputs.class,
                CraftingMaterialReadiness.class,
                CraftingTaskPriorities.class,
                SharedBatchSeedConsumerState.class,
                LoopSeedLedgerBook.class,
                TimeWheelJobIntegrations.class,
                TimeWheelTaskWakeIndex.class,
                PendingRequesterOutputWarning.class,
                TimeWheelBatchInputAllocation.class,
                TimeWheelInputExtractor.class,
                BatchExecutor.class,
                BatchCpuAccounting.class,
                CraftingPatternDelegates.class,
                TimeWheelCraftingApi.class,
                com.moakiee.ae2lt.crafting.big.BigCraftingMenus.class,
                com.moakiee.ae2lt.crafting.big.BigCraftingPlan.class,
                ListCraftingInventory.class,
                ElapsedTimeTracker.class,
                appeng.crafting.CraftingPlan.class,
                CraftingJobStatusPacket.class,
                CraftingCpuHelper.class,
                CraftingLink.class,
                CraftingSubmitResult.class,
                EaepForcedCraftingPlanAccess.class
        };
        for (var clazz : classes) {
            try {
                Class.forName(clazz.getName(), true, clazz.getClassLoader());
            } catch (Throwable ignored) {
            }
        }
        for (var name : new String[] {
                "com.moakiee.ae2lt.crafting.timewheel.allocation.PositiveKeyIndex",
                "com.moakiee.ae2lt.crafting.timewheel.allocation.BucketAllocationSearch",
                "com.moakiee.ae2lt.crafting.timewheel.allocation.InputCapacityBucket",
                "com.moakiee.ae2lt.crafting.timewheel.allocation.FlexibleInputChoice",
                "com.moakiee.ae2lt.logic.provider.ProviderWirelessDispatch",
                "com.moakiee.ae2lt.logic.provider.DispatchFairnessScheduler",
                "com.moakiee.ae2lt.logic.provider.WirelessBatchCadence",
                "com.moakiee.ae2lt.logic.transfer.TransferCadence"
        }) {
            try {
                Class.forName(name, true, Ae2LtTimeWheelCraftingCpuLogic.class.getClassLoader());
            } catch (Throwable ignored) {
            }
        }
        // Warm SecureRandom and one-time constructor / LambdaMetafactory bootstrap paths with a
        // zero-side-effect throwaway CPU & 2-task job so first real submission does not spike a tick.
        try {
            var warmupId = UUID.randomUUID();
            var warmupCpu = new TimeWheelCraftingCPU(null, 1L, 0, 1L, false);
            var warmupLogic = warmupCpu.getCraftingLogic();
            var warmupLink = new CraftingLink(
                    CraftingCpuHelper.generateLinkData(warmupId, true, false), warmupCpu);
            var warmupKey = AEItemKey.of(net.minecraft.world.item.Items.STONE);
            if (warmupKey != null) {
                var p1 = new WarmupPattern(warmupKey, 1L);
                var p2 = new WarmupPattern(warmupKey, 2L);
                var used = new KeyCounter();
                used.add(warmupKey, 1L);
                var warmupPlan = new appeng.crafting.CraftingPlan(
                        new GenericStack(warmupKey, 1L), 1L, false, false,
                        used, new KeyCounter(), new KeyCounter(), Map.of(p1, 1L, p2, 1L));
                EaepForcedCraftingPlanAccess.read(warmupPlan);
                warmupLogic.inventory.insert(warmupKey, 1L, Actionable.MODULATE);
                var warmupJob = new TimeWheelJob(warmupPlan, warmupLogic::postChange, warmupLink, null);
                warmupLogic.loopSeedLedgers.initialize(warmupJob.loopPatterns());
                warmupLogic.borrowOptionalLoopSeeds(warmupPlan, warmupJob, new KeyCounter());
                warmupLogic.job = warmupJob;
                warmupLogic.rebuildTaskWheel();
                warmupLogic.job = null;
            }
        } catch (Throwable ignored) {
        }
    }

    private static final class WarmupPattern implements IPatternDetails {
        private final AEItemKey key;
        private final IInput[] inputs;
        private final List<GenericStack> outputs;

        private WarmupPattern(AEItemKey key, long inputMultiplier) {
            this.key = key;
            var stack = new GenericStack[] { new GenericStack(key, 1L) };
            this.outputs = List.of(stack[0]);
            this.inputs = new IInput[] { new IInput() {
                @Override
                public GenericStack[] getPossibleInputs() {
                    return stack;
                }

                @Override
                public long getMultiplier() {
                    return inputMultiplier;
                }

                @Override
                public boolean isValid(AEKey input, Level level) {
                    return key.equals(input);
                }

                @Override
                public @Nullable AEKey getRemainingKey(AEKey template) {
                    return null;
                }
            } };
        }

        @Override
        public AEItemKey getDefinition() {
            return key;
        }

        @Override
        public IInput[] getInputs() {
            return inputs;
        }

        @Override
        public List<GenericStack> getOutputs() {
            return outputs;
        }
    }

    public Ae2LtTimeWheelCraftingCpuLogic(TimeWheelCraftingCPU cpu) {
        this.cpu = cpu;
    }

    public ICraftingSubmitResult trySubmitJob(IGrid grid, ICraftingPlan plan, IActionSource src,
                                              @Nullable ICraftingRequester requester) {
        if (!NeoEcoIntegration.supportsPlan(plan)) return CraftingSubmitResult.NO_CPU_FOUND;
        var forced = EaepForcedCraftingPlanAccess.read(plan);
        if (forced == null) {
            return CraftingSubmitResult.INCOMPLETE_PLAN;
        }
        resolvePendingLoad();
        if (this.job != null || this.pendingJobTag != null) {
            return CraftingSubmitResult.CPU_BUSY;
        }
        if (!cpu.isActive()) {
            return CraftingSubmitResult.CPU_OFFLINE;
        }
        if (cpu.getAvailableStorage() < plan.bytes()) {
            return CraftingSubmitResult.CPU_TOO_SMALL;
        }

        if (!inventory.list.isEmpty()) {
            AELog.warn("Time wheel crafting CPU inventory is not empty yet a job was submitted.");
        }

        var loopPlan = forced.original() instanceof LoopCraftingPlan loop ? loop : null;
        boolean automatic = loopPlan != null && loopPlan.patternTimes().keySet().stream()
                .anyMatch(pattern -> pattern instanceof Ae2ClosedLoopPatternDetails loop && loop.automatic());
        if (automatic && (loopPlan.simulation() || !(cpu.getHost() instanceof ExtendedCraftingCpuClusterHost host)
                || !loopPlan.canRunOn(host))) return CraftingSubmitResult.INCOMPLETE_PLAN;
        var seedRequirements = loopPlan != null
                ? copyToCounter(loopPlan.totalReusableSeeds()) : new KeyCounter();
        var hostSeedAllocations = loopPlan != null
                ? loopPlan.hostReusableSeedAllocations() : List.<LoopCraftingPlan.HostReusableSeedAllocation>of();
        var playerId = src.player()
                .map(p -> p instanceof ServerPlayer serverPlayer ? IPlayerRegistry.getPlayerId(serverPlayer) : null)
                .orElse(null);
        var craftId = UUID.randomUUID();
        var linkCpu = new CraftingLink(
                CraftingCpuHelper.generateLinkData(craftId, requester == null, false), cpu);
        var candidateJob = new TimeWheelJob(forced.original(), this::postChange, linkCpu, playerId);
        candidateJob.orderPriority = OrderPriority.resolve(src, requester);
        candidateJob.addManualWaiting(forced.manualMissing());
        loopSeedLedgers.initialize(candidateJob.loopPatterns());

        var adjustedUsedItems = copyCounter(plan.usedItems());
        var hostSeeds = new KeyCounter();
        boolean hostShortfall = false;
        for (var allocation : hostSeedAllocations) {
            long requested = allocation.amount();
            AEKey extractionKey = allocation.bootstrap()
                    ? allocation.actualKey() : allocation.plannedKey();
            var extractedVariants = cpu.getHost().extractReusableSeedVariants(
                    extractionKey,
                    requested,
                    actual -> allocation.bootstrap()
                            ? allocation.actualKey().equals(actual)
                            : loopPlan != null
                                    && loopPlan.acceptsReusableSeedVariant(allocation, actual),
                    Actionable.MODULATE);
            var offered = new KeyCounter();
            long offeredAmount = 0L;
            for (var actual : extractedVariants) {
                long amount = Math.min(actual.getLongValue(), requested - offeredAmount);
                if (amount > 0) {
                    offered.add(actual.getKey(), amount);
                    offeredAmount = addSaturated(offeredAmount, amount);
                }
                // A conforming host never returns more than requested. Preserve the surplus even
                // if a third-party implementation violates that contract or its capacity changes
                // between extraction and rollback.
                long surplus = actual.getLongValue() - Math.max(0L, amount);
                if (surplus > 0) {
                    long returned = cpu.getHost().insertReusableSeed(
                            actual.getKey(), surplus, Actionable.MODULATE);
                    long held = surplus - Math.max(0L, returned);
                    if (held > 0) {
                        inventory.insert(actual.getKey(), held, Actionable.MODULATE);
                        hostSeeds.add(actual.getKey(), held);
                    }
                }
            }
            var acceptedVariants = allocation.bootstrap()
                    ? offered
                    : loopSeedLedgers.assignHostVariantsForGroup(
                            allocation.reusableSeedGroupId(), allocation.sharedPool(),
                            allocation.plannedKey(), offered);
            long extracted = 0L;
            for (var actual : offered) {
                long accepted = Math.min(
                        actual.getLongValue(), acceptedVariants.get(actual.getKey()));
                if (accepted > 0) {
                    inventory.insert(actual.getKey(), accepted, Actionable.MODULATE);
                    hostSeeds.add(actual.getKey(), accepted);
                    extracted = addSaturated(extracted, accepted);
                }
                long rejected = actual.getLongValue() - accepted;
                if (rejected > 0) {
                    long returned = cpu.getHost().insertReusableSeed(
                            actual.getKey(), rejected, Actionable.MODULATE);
                    if (returned < rejected) {
                        // Preserve items even if a host concurrently lost capacity. They remain
                        // ordinary CPU inventory and are not counted as a reusable assignment.
                        long held = rejected - Math.max(0L, returned);
                        inventory.insert(actual.getKey(), held, Actionable.MODULATE);
                        hostSeeds.add(actual.getKey(), held);
                    }
                }
            }
            if (extracted < requested) {
                adjustedUsedItems.add(
                        allocation.bootstrap() ? allocation.actualKey() : allocation.plannedKey(),
                        requested - extracted);
                hostShortfall = true;
            }
        }

        ICraftingPlan extractionPlan = hostShortfall
                ? new UsedItemsOverridePlan(plan, adjustedUsedItems) : plan;
        var missingIngredient = CraftingCpuHelper.tryExtractInitialItems(extractionPlan, grid, inventory, src);
        if (missingIngredient != null) {
            rollbackHostSeeds(hostSeeds);
            loopSeedLedgers.clear();
            return CraftingSubmitResult.missingIngredient(missingIngredient);
        }

        autoLoopHostLoans = automatic ? hostSeeds : null;
        borrowOptionalLoopSeeds(forced.original(), candidateJob, seedRequirements);
        this.job = candidateJob;
        ProviderOrderPriorities.ordersChanged(grid);
        // Restored jobs may have recovery references in unloaded chunks. Only new submissions qualify.
        NeoEcoIntegration.started(cpu.getLevel(), craftId);
        seedReturnQuota.clear();
        retainedFinalOutputs.clear();
        pendingRequesterOutputs.clear();
        pendingRequesterOutputWarning.reset();
        for (var entry : seedRequirements) {
            seedReturnQuota.add(entry.getKey(), entry.getLongValue());
        }
        seedReturnQuotaFinalized = false;
        patternPowerCache.clear();
        invalidateNonBatchCache();
        markWaitingKeysChanged();
        cpu.updateOutput(plan.finalOutput());
        cpu.markDirty();
        rebuildTaskWheel();
        integrations.start(new JobContext(candidateJob), null, cpu.getLevel() != null
                ? cpu.getLevel().registryAccess() : net.minecraft.core.RegistryAccess.EMPTY);

        notifyJobOwner(job, CraftingJobStatusPacket.Status.STARTED);

        if (requester != null) {
            var linkReq = new CraftingLink(CraftingCpuHelper.generateLinkData(craftId, false, true), requester);
            var craftingService = (CraftingService) grid.getCraftingService();
            craftingService.addLink(linkCpu);
            craftingService.addLink(linkReq);
            return CraftingSubmitResult.successful(linkReq);
        }

        return CraftingSubmitResult.successful(null);
    }

    private void borrowOptionalLoopSeeds(
            ICraftingPlan plan, TimeWheelJob candidateJob, KeyCounter seedRequirements) {
        var requests = new LinkedHashMap<UUID, AdaptiveLoopSeedLoans.Request>();
        for (var entry : plan.patternTimes().entrySet()) {
            if (!(ExecutionTaskInputs.unbound(entry.getKey()) instanceof Ae2ClosedLoopPatternDetails loop)) continue;
            int limit = loop.smartSeeds()
                    ? AdaptiveLoopSeedLoans.smartLimit(entry.getValue(), cpu.getSuccessfulDispatchesPerTick(),
                            cpu.getMaxCopiesPerTick())
                    : loop.closedLoopPayload().executionSeedMultiplier();
            if (limit <= 1) continue;
            requests.putIfAbsent(loop.reusableSeedGroupId(), new AdaptiveLoopSeedLoans.Request(
                    loop.reusableSeedGroupId(), loop.hasSingleSeedInputPerMember(),
                    loop.totalReusableSeedRequirements(), limit, loop.smartSeeds()));
        }
        if (requests.isEmpty()) return;
        var ordered = new ArrayList<>(requests.values());
        ordered.sort(java.util.Comparator.comparing(AdaptiveLoopSeedLoans.Request::group));
        var loans = AdaptiveLoopSeedLoans.borrow(ordered,
                key -> loopSeedLedgers.balance(ExecuteLoopPattern.SHARED_SEED_ACCOUNT_ID, key),
                new AdaptiveLoopSeedLoans.Stock() {
                    @Override
                    public long extract(AEKey key, long amount, Actionable mode) {
                        // Optional parallelism uses spare seed-drive stock only. The planner has
                        // already reserved normal ME inputs (or seed-producing recipes) for the
                        // minimum cycle; extra loans must not manufacture more seeds or consume
                        // unrelated network stock reservations.
                        return cpu.getHost().extractReusableSeed(key, amount, mode);
                    }

                    @Override
                    public void refund(AEKey key, long amount) {
                        long returned = cpu.getHost().insertReusableSeed(key, amount, Actionable.MODULATE);
                        if (returned < amount) {
                            // Storage may have changed during the extraction callback. Preserve
                            // the remainder as ordinary CPU stock, without an unbacked seed claim.
                            inventory.insert(key, amount - Math.max(0L, returned), Actionable.MODULATE);
                        }
                    }
                });
        var previous = candidateJob.loopPatterns();
        candidateJob.increaseInitialSeedLoans(loans.multipliers());
        loopSeedLedgers.increaseInitialSeedLoans(previous, candidateJob.loopPatterns());
        for (var seed : loans.borrowed()) {
            inventory.insert(seed.getKey(), seed.getLongValue(), Actionable.MODULATE);
            seedRequirements.add(seed.getKey(), seed.getLongValue());
            if (autoLoopHostLoans != null) autoLoopHostLoans.add(seed.getKey(), seed.getLongValue());
        }
    }

    public void tickCraftingLogic(IEnergyService energyService, CraftingService craftingService) {
        if (execution.busy()) return;
        standaloneDispatchSchedule.beginTick(TickHandler.instance().getCurrentTick());
        try {
            tickCraftingLogic(
                    energyService,
                    craftingService,
                    cpu.getSuccessfulDispatchesPerTick(),
                    cpu.hasUnboundedBatch() ? Long.MAX_VALUE : cpu.getMaxCopiesPerTick(),
                    standaloneDispatchSchedule);
        } finally {
            finishPhysicalSchedulingTick();
        }
    }

    public TickUsage tickCraftingLogic(IEnergyService energyService,
                                       CraftingService craftingService,
                                       int maxOps,
                                       long maxCopies) {
        if (execution.busy()) return TickUsage.EMPTY;
        standaloneDispatchSchedule.beginTick(TickHandler.instance().getCurrentTick());
        try {
            return tickCraftingLogic(
                    energyService,
                    craftingService,
                    maxOps,
                    maxCopies,
                    standaloneDispatchSchedule);
        } finally {
            finishPhysicalSchedulingTick();
        }
    }

    public TickUsage tickCraftingLogic(IEnergyService energyService,
                                       CraftingService craftingService,
                                       int maxOps,
                                       long maxCopies,
                                       TickProviderDispatchSchedule dispatchSchedule) {
        return tickCraftingLogic(
                energyService,
                craftingService,
                maxOps,
                maxCopies,
                dispatchSchedule,
                TickHandler.instance().getCurrentTick(),
                null,
                0L);
    }

    TickUsage tickCraftingLogic(IEnergyService energyService,
                                CraftingService craftingService,
                                int maxOps,
                                long maxCopies,
                                TickProviderDispatchSchedule dispatchSchedule,
                                long now,
                                @Nullable BatchProviderAdapter localAdapter,
                                long adapterEpoch) {
        if (!execution.tryEnter()) return TickUsage.EMPTY;
        try {
            return dispatchPhysicalQuantum(
                    energyService,
                    craftingService,
                    maxOps,
                    maxCopies,
                    dispatchSchedule,
                    now,
                    localAdapter,
                    adapterEpoch);
        } finally {
            execution.leave();
        }
    }

    private boolean beginPhysicalSchedulingTick(long now) {
        if (physicalMaintenanceTick == now) {
            return this.job != null && this.pendingJobTag == null && cpu.isActive();
        }
        resolvePendingLoad();
        if (this.pendingJobTag != null) {
            return false;
        }
        if (!cpu.isActive()) {
            return false;
        }

        if (now != batchTick) {
            batchTick = now;
            batchedByTask.clear();
            batchExhaustedThisTick.clear();
            batchSucceededThisTick.clear();
            if (cachedProviderRevision == Long.MIN_VALUE) {
                nonBatchTasks.clear();
            }
        }

        cantStoreItems = false;
        if (!directOutputRemainders.list.isEmpty()) {
            flushDirectOutputRemainders();
        }
        if (this.job == null) {
            storeItems();
            if (!this.inventory.list.isEmpty() || !directOutputRemainders.list.isEmpty()) {
                cantStoreItems = true;
            }
            physicalMaintenanceTick = now;
            return false;
        }

        var activeJob = this.job;
        if (activeJob.softCancelling) {
            finishSoftCancelIfReady(activeJob);
            physicalMaintenanceTick = now;
            if (job != activeJob || activeJob.tasks.isEmpty()) return false;
            prepareScheduler(activeJob, now);
            if (!hasDueTasksAtCursor(activeJob)) {
                return false;
            }
            openPhysicalStatusChangeBatch();
            return true;
        }

        if (activeJob.link.isCanceled()) {
            cancel();
            physicalMaintenanceTick = now;
            return false;
        }

        if (!pendingRequesterOutputs.isEmpty()) {
            flushPendingRequesterOutputs(activeJob);
            // Requester callbacks are synchronous and may cancel or otherwise finish the current link.
            // Do not continue dispatching against the stale job object after such a callback.
            if (this.job != activeJob || activeJob.softCancelling) {
                physicalMaintenanceTick = now;
                return false;
            }
            if (activeJob.link.isCanceled()) {
                cancel();
                physicalMaintenanceTick = now;
                return false;
            }
        }
        if (!retainedFinalOutputs.isEmpty()) {
            flushUnusedRetainedFinalOutputs(activeJob);
            if (this.job != activeJob || activeJob.link.isCanceled()) {
                physicalMaintenanceTick = now;
                return false;
            }
        }
        if (activeJob.tasks.isEmpty()) {
            recoverTerminalFinalOutputFromInventory(activeJob);
            if (this.job != activeJob || activeJob.link.isCanceled()) {
                physicalMaintenanceTick = now;
                return false;
            }
        }
        if (activeJob.remainingAmount <= 0) {
            finishSuccessfulIfReady(activeJob);
            // A closed-loop job can deliver its final output before the last recycling members
            // finish regenerating and returning the startup seed; keep dispatching until tasks empty.
            if (this.job != activeJob || !activeJob.closedLoopJob || activeJob.tasks.isEmpty()) {
                physicalMaintenanceTick = now;
                return false;
            }
        }

        prepareScheduler(activeJob, now);
        physicalMaintenanceTick = now;
        if (!hasDueTasksAtCursor(activeJob)) {
            return false;
        }
        openPhysicalStatusChangeBatch();
        return true;
    }

    private boolean hasDueTasksAtCursor(TimeWheelJob activeJob) {
        if (!taskWheel[wheelCursor].isEmpty()) {
            return true;
        }
        return activeJob.hasPrioritizedTasks && !duePriorityHeapDirty && !duePriorityHeap.isEmpty();
    }

    private void openPhysicalStatusChangeBatch() {
        if (!physicalTickBatchOpen) {
            physicalTickBatchOpen = true;
            beginStatusChangeBatch();
        }
    }

    private TickUsage dispatchPhysicalQuantum(IEnergyService energyService,
                                              CraftingService craftingService,
                                              int maxOps, long maxCopies,
                                              TickProviderDispatchSchedule dispatchSchedule,
                                              long now,
                                              @Nullable BatchProviderAdapter localAdapter,
                                              long adapterEpoch) {
        if (!beginPhysicalSchedulingTick(now)) {
            return TickUsage.EMPTY;
        }
        var activeJob = this.job;
        if (activeJob == null || activeJob.suspended) {
            return TickUsage.EMPTY;
        }
        if (activeJob.softCancelling) {
            if (activeJob.tasks.isEmpty()) {
                finishSoftCancelIfReady(activeJob);
                return TickUsage.EMPTY;
            }
        } else if (activeJob.link.isCanceled()) {
            cancel();
            return TickUsage.EMPTY;
        }

        var level = cpu.getLevel();
        if (level == null) {
            return TickUsage.EMPTY;
        }

        int remainingOperations = Math.min(
                Math.max(0, maxOps),
                cpu.getSuccessfulDispatchesPerTick());
        long remainingCopies = Math.min(
                Math.max(0L, maxCopies),
                cpu.hasUnboundedBatch() ? Long.MAX_VALUE : cpu.getMaxCopiesPerTick());
        return executeCraftingBudgeted(
                remainingOperations,
                remainingCopies,
                craftingService,
                energyService,
                level,
                dispatchSchedule,
                now,
                localAdapter,
                adapterEpoch);
    }

    public int executeCrafting(int maxOps, CraftingService craftingService, IEnergyService energyService,
                               Level level) {
        if (!execution.tryEnter()) return 0;
        try {
            long now = TickHandler.instance().getCurrentTick();
            standaloneDispatchSchedule.beginTick(now);
            return executeCraftingBudgeted(
                    maxOps,
                    cpu.hasUnboundedBatch() ? Long.MAX_VALUE : cpu.getMaxCopiesPerTick(),
                    craftingService,
                    energyService,
                    level,
                    standaloneDispatchSchedule,
                    now,
                    null,
                    0L).successfulDispatches();
        } finally {
            execution.leave();
            finishPhysicalSchedulingTick();
        }
    }

    private TickUsage executeCraftingBudgeted(int maxOps,
                                              long requestedCopyLimit,
                                              CraftingService craftingService,
                                              IEnergyService energyService,
                                              Level level,
                                              TickProviderDispatchSchedule dispatchSchedule,
                                              long now,
                                              @Nullable BatchProviderAdapter localAdapter,
                                              long adapterEpoch) {
        var activeJob = this.job;
        if (activeJob == null || maxOps <= 0 || requestedCopyLimit <= 0L) {
            return TickUsage.EMPTY;
        }

        if (physicalMaintenanceTick != now) {
            prepareScheduler(activeJob, now);
        }

        lastDispatchSchedule = dispatchSchedule;
        var priorities = ProviderOrderPriorities.find(cpu.getGrid(), craftingService, activeJob.orderPriority);
        int usedOps = 0;
        long usedCopies = 0L;
        long cpuCopyLimit = cpu.hasUnboundedBatch() ? Long.MAX_VALUE : cpu.getMaxCopiesPerTick();
        tickBudget.begin(now, cpu.getSuccessfulDispatchesPerTick(), cpuCopyLimit);
        maxOps = Math.min(maxOps, tickBudget.remainingOperations());
        long copyLimit = Math.min(tickBudget.remainingCopies(), requestedCopyLimit);
        int probes = 0;
        int dueCount = activeJob.hasPrioritizedTasks && !duePriorityHeapDirty
                ? duePriorityHeap.size()
                : taskWheel[wheelCursor].size();
        int probeBudget = maxOps == 1
                ? Math.min(Math.max(dueCount, 64), 256)
                : (int) Math.min(Math.max(1024L, (long) maxOps * 2L), MAX_TASK_PROBES_PER_TICK);

        boolean ownsStatusBatch = !physicalTickBatchOpen;
        if (ownsStatusBatch) {
            beginStatusChangeBatch();
        }
        try {
            while (job == activeJob && (activeJob.softCancelling || !activeJob.link.isCanceled())
                    && usedOps < maxOps && usedCopies < copyLimit && probes < probeBudget) {
                var details = pollDueTask(activeJob);
                if (details == null) {
                    break;
                }

                var task = activeJob.tasks.get(details);
                if (task == null || task.value <= 0) {
                    removeTask(activeJob, details);
                    postPatternOutputsChange(details);
                    continue;
                }

                probes++;
                boolean recheckMaterials = tasksParkedByMissingKey.isParked(details);
                unparkTask(details);
                if (recheckMaterials && parkTaskForMissingInputs(activeJob, details)) {
                    // Unknown inputs may change their candidate list. Refresh only the physical
                    // shortage proof at their safety deadline, without provider lookup/extraction.
                    scheduleParkedTask(activeJob, details);
                    continue;
                }
                activeDispatchJob = activeJob;
                dispatchTransaction = null;
                try {
                    if (priorities != null && yieldProviders(priorities, activeJob.orderPriority,
                            details, craftingService, dispatchSchedule)) {
                        priorityWaits.add(details);
                        rescheduleIfStillPending(activeJob, details, 1);
                        continue;
                    }
                    int remainingOps = maxOps - usedOps;
                    long remainingCopies = copyLimit == Long.MAX_VALUE
                            ? Long.MAX_VALUE : copyLimit - usedCopies;
                    var fast = pushFastPathForTask(
                            activeJob, task, details, remainingOps, remainingCopies,
                            craftingService, energyService, level, dispatchSchedule);
                    if (fast != null) {
                        resetBusyBackoff(task);
                        tickBudget.consume(fast.operations(), fast.copies());
                        usedOps += fast.operations();
                        usedCopies = saturatingAdd(usedCopies, fast.copies());
                        preferTaskWhilePending(activeJob, details);
                        rescheduleIfStillPending(activeJob, details, 0);
                        markDispatchAccounted();
                        continue;
                    }
                    var batchResult = runBatchForTask(
                            details,
                            remainingOps,
                            remainingCopies,
                            craftingService,
                            energyService,
                            dispatchSchedule,
                            localAdapter,
                            adapterEpoch);
                    if (batchResult.consumedCpuOps() > 0) {
                        resetBusyBackoff(task);
                        tickBudget.consume(batchResult.consumedCpuOps(), batchResult.dispatchedCopies());
                        usedOps += batchResult.consumedCpuOps();
                        usedCopies = saturatingAdd(usedCopies, batchResult.dispatchedCopies());
                        preferTaskWhilePending(activeJob, details);
                        rescheduleIfStillPending(activeJob, details, 0);
                        markDispatchAccounted();
                        continue;
                    }

                    int ordinaryBudget = (int) Math.min(remainingOps, remainingCopies);
                    var bulk = pushBulkForTask(
                            activeJob,
                            task,
                            details,
                            ordinaryBudget,
                            craftingService,
                            energyService,
                            level,
                            dispatchSchedule);
                    if (bulk != null) {
                        tickBudget.consume(bulk.dispatched(), bulk.dispatched());
                        usedOps += bulk.dispatched();
                        usedCopies = saturatingAdd(usedCopies, bulk.dispatched());
                        if (bulk.dispatched() > 0) {
                            resetBusyBackoff(task);
                            preferTaskWhilePending(activeJob, details);
                        }
                        rescheduleIfStillPending(activeJob, details, bulk.retryDelayTicks());
                        markDispatchAccounted();
                        continue;
                    }

                    var outcome = pushOnePattern(
                            activeJob,
                            details,
                            craftingService,
                            energyService,
                            level,
                            dispatchSchedule);
                    if (outcome == DispatchOutcome.PUSHED) {
                        resetBusyBackoff(task);
                        tickBudget.consume(1, 1);
                        usedOps++;
                        usedCopies = saturatingAdd(usedCopies, 1L);
                        unparkTask(details);
                        preferTaskWhilePending(activeJob, details);
                        rescheduleIfStillPending(activeJob, details, 0);
                    } else {
                        rescheduleFailedTask(activeJob, details, task, outcome);
                    }
                    markDispatchAccounted();
                } finally {
                    if (!priorityExclusions.isEmpty()) clearPriorityExclusions(details);
                    var tx = dispatchTransaction;
                    dispatchTransaction = null;
                    activeDispatchJob = null;
                    if (tx != null) {
                        try {
                            tx.close();
                        } finally {
                            flushDirectOutputRemainders();
                        }
                    } else if (!directOutputRemainders.list.isEmpty()) {
                        flushDirectOutputRemainders();
                    }
                }
            }
        } finally {
            if (ownsStatusBatch) {
                endStatusChangeBatch();
            }
        }

        if (ownsStatusBatch && job == activeJob && !activeJob.softCancelling && !retainedFinalOutputs.isEmpty()) {
            flushUnusedRetainedFinalOutputs(activeJob);
        }

        return new TickUsage(usedOps, usedCopies);
    }

    private final List<IPatternDetails> priorityWaits = new ArrayList<>();
    @Nullable private TickProviderDispatchSchedule lastDispatchSchedule;

    // The pool may spend leftover operations after the competing order exhausted its copy limit.
    boolean retryPriorityWaits() {
        if (priorityWaits.isEmpty() || job == null) return false;
        for (var details : priorityWaits) {
            var task = job.tasks.get(details);
            if (task == null || task.queueSlot != ((wheelCursor + 1) & WHEEL_MASK)) continue;
            unscheduleTask(details);
            scheduleTask(details, 0);
        }
        priorityWaits.clear();
        return true;
    }

    private final Set<ICraftingProvider> priorityExclusions = Collections.newSetFromMap(new IdentityHashMap<>());

    private boolean yieldProviders(ProviderOrderPriorities priorities, int priority, IPatternDetails details,
                                   CraftingService crafting, TickProviderDispatchSchedule schedule) {
        var pattern = CraftingPatternDelegates.forProviderLookup(details);
        boolean alternative = false;
        for (var candidate : schedule.candidates(crafting, pattern, pattern)) {
            if (priorities.yieldToHigher(candidate, priority)) priorityExclusions.add(candidate);
            else alternative = true;
        }
        if (priorityExclusions.isEmpty()) return false;
        if (!alternative) return true;
        // BatchExecutor and the bulk single-copy path both skip keys in this per-task map.
        // FALSE marks temporary exclusions. TRUE belongs to a real batch and must survive cleanup.
        var skipped = batchedByTask.computeIfAbsent(details, ignored -> new IdentityHashMap<>());
        for (var provider : priorityExclusions) skipped.putIfAbsent(provider, Boolean.FALSE);
        return false;
    }

    private void clearPriorityExclusions(IPatternDetails details) {
        var skipped = batchedByTask.get(details);
        if (skipped != null) {
            for (var provider : priorityExclusions) skipped.remove(provider, Boolean.FALSE);
            if (skipped.isEmpty()) batchedByTask.remove(details);
        }
        priorityExclusions.clear();
    }

    public record TickUsage(int successfulDispatches, long dispatchedCopies) {
        public static final TickUsage EMPTY = new TickUsage(0, 0L);
    }

    int successfulDispatchesInTick(long now) {
        return tickBudget.usedOperations(now);
    }

    private void markDispatchAccounted() {
        var tx = dispatchTransaction;
        if (tx != null) {
            tx.accounted();
        }
    }

    @Nullable
    private DeferredCraftingProvider.OutputSink deferredOutputSink() {
        var owner = this.activeDispatchJob;
        if (owner == null) {
            return null;
        }
        var tx = this.dispatchTransaction;
        if (tx == null) {
            tx = new CraftingDispatch(
                    (key, amount) -> receiveDeferredOutput(owner, key, amount),
                    this::retainDirectOutput);
            this.dispatchTransaction = tx;
        }
        return tx.outputSink();
    }

    private void retainDirectOutput(AEKey key, long amount) {
        directOutputRemainders.insert(key, amount, Actionable.MODULATE);
        cpu.markDirty();
    }

    private void receiveDeferredOutput(TimeWheelJob owner, AEKey key, long amount) {
        // Stage physical ownership before callbacks, including cancellation/completion callbacks.
        retainDirectOutput(key, amount);
        if (job == owner) {
            var previousOutput = stagedDirectOutput;
            stagedDirectOutput = key;
            try {
                long accepted = insert(key, amount, Actionable.MODULATE);
                directOutputRemainders.extract(key, accepted, Actionable.MODULATE);
            } finally {
                stagedDirectOutput = previousOutput;
            }
        }
    }

    private void flushDirectOutputRemainders() {
        if (directOutputRemainders.list.isEmpty() || cpu.getGrid() == null || !execution.tryEnterDelivery()) return;
        try {
            var storage = cpu.getGrid().getStorageService().getInventory();
            for (var entry : directOutputRemainders.list) {
                if (entry.getLongValue() <= 0) continue;
                var previousOutput = requesterOutputInFlight;
                requesterOutputInFlight = entry.getKey();
                try {
                    long inserted = storage.insert(entry.getKey(), entry.getLongValue(),
                            Actionable.MODULATE, cpu.getSrc());
                    if (inserted > 0) {
                        entry.setValue(entry.getLongValue() - inserted);
                        postChange(entry.getKey());
                    }
                } finally {
                    requesterOutputInFlight = previousOutput;
                }
            }
            directOutputRemainders.list.removeZeros();
            cpu.markDirty();
        } finally {
            execution.leaveDelivery();
        }
    }

    private void invalidateNonBatchCache() {
        nonBatchTasks.clear();
        batchExhaustedThisTick.clear();
        cachedProviderRevision = Long.MIN_VALUE;
        cachedPoolAdapterEpoch = Long.MIN_VALUE;
        cachedOverloadedToggleEpoch = Long.MIN_VALUE;
    }

    private BatchExecutor.BatchRunResult runBatchForTask(IPatternDetails details,
                                                         int remainingOps,
                                                         long remainingCopies,
                                                         CraftingService craftingService,
                                                         IEnergyService energyService,
                                                         TickProviderDispatchSchedule dispatchSchedule,
                                                         @Nullable BatchProviderAdapter localAdapter,
                                                         long adapterEpoch) {
        var activeJob = this.job;
        if (activeJob == null) {
            return BatchExecutor.BatchRunResult.EMPTY;
        }
        long currentRevision = craftingService instanceof CraftingProviderRevision tracked
                ? tracked.thunderbolt$getCraftingProviderRevision()
                : Long.MIN_VALUE;
        long currentOverloadedEpoch =
                com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic.adaptiveBatchToggleEpoch();
        if (currentRevision != cachedProviderRevision
                || adapterEpoch != cachedPoolAdapterEpoch
                || currentOverloadedEpoch != cachedOverloadedToggleEpoch) {
            nonBatchTasks.clear();
            batchExhaustedThisTick.clear();
            batchSucceededThisTick.clear();
            cachedProviderRevision = currentRevision;
            cachedPoolAdapterEpoch = adapterEpoch;
            cachedOverloadedToggleEpoch = currentOverloadedEpoch;
        }
        // Overload outputs must be registered per dispatched pattern so returned variants can be
        // split between the requester and the CPU seed pool. BatchExecutor bypasses that
        // registration path, therefore overload patterns intentionally stay on pushOnePattern.
        if (CraftingPatternDelegates.forProviderLookup(details)
                instanceof OverloadedProviderOnlyPatternDetails) {
            nonBatchTasks.add(details);
            return BatchExecutor.BatchRunResult.EMPTY;
        }
        if (details instanceof ExecuteLoopPattern loop
                && loop.requiresActualSeedKeyTracking()) {
            nonBatchTasks.add(details);
            return BatchExecutor.BatchRunResult.EMPTY;
        }
        if (nonBatchTasks.contains(details) || batchExhaustedThisTick.contains(details)) {
            return BatchExecutor.BatchRunResult.EMPTY;
        }

        var tianshuAdapter = localAdapter instanceof TianshuNormalProviderBatchAdapter adapter ? adapter : null;
        var previousFilter = tianshuAdapter != null
                ? tianshuAdapter.setAvailabilityFilter(integrations::isAvailable) : null;
        boolean previousSuppress = suppressingRollbackWake;
        suppressingRollbackWake = true;
        final BatchExecutor.BatchRunResult result;
        try {
            result = TimeWheelBatchInputAllocation.withAllocator(
                    details, inventory, activeJob.inputAllocator, () -> BatchExecutor.runBatchOnly(
                            remainingOps,
                            BatchCpuAccounting.Mode.SUCCESSFUL_DISPATCH,
                            craftingService,
                            energyService,
                            scratchBatchJobView.bind(activeJob, details),
                            inventory,
                            batchedByTask,
                            () -> {
                                cpu.markDirty();
                                postPatternOutputsChange(details);
                            },
                            reservedSeedStock(details),
                            1,
                            remainingCopies,
                            cpu.hasUnboundedBatch(),
                            dispatchSchedule,
                            localAdapter));
        } finally {
            suppressingRollbackWake = previousSuppress;
            if (tianshuAdapter != null) {
                tianshuAdapter.setAvailabilityFilter(previousFilter);
            }
        }
        if (result.dispatchedCopies() > 0) {
            // T is a per-virtual-CPU tick budget, not a per-call width. Let the time wheel revisit
            // the task while its private T and the physical CPU's shared successful-dispatch
            // budget remain. Reusable seeds naturally stop until their concrete key returns.
            batchSucceededThisTick.add(details);
            if (result.shouldRetryBatchThisTick()) {
                batchedByTask.remove(details);
            }
            boolean sharedSeedBatch = (details instanceof ExecuteLoopPattern loop
                            ? loop.delegate() : details)
                    instanceof com.moakiee.thunderbolt.core.crafting.batch.SharedBatchInputPattern;
            recordLoopPatternDispatch(
                    details, result.dispatchedCopies(), sharedSeedBatch);
        }
        if (!result.sawBatchProvider() && tianshuAdapter == null) {
            nonBatchTasks.add(details);
        } else if (!result.sawBatchProvider() || !result.shouldRetryBatchThisTick()) {
            batchExhaustedThisTick.add(details);
        }
        return result;
    }

    private DispatchOutcome pushOnePattern(TimeWheelJob activeJob,
                                           IPatternDetails details,
                                           CraftingService craftingService,
                                           IEnergyService energyService,
                                           Level level,
                                           TickProviderDispatchSchedule dispatchSchedule) {
        if (hasAmbiguousOverloadOutput(details)) {
            return DispatchOutcome.RETRY_LATER;
        }

        var expectedOutputs = scratchExpectedOutputs;
        var expectedContainerItems = scratchExpectedContainerItems;
        // Scratch counters are always emptied on exit (both branches below), so they are clean on
        // entry and need no leading clear. This halves the per-copy KeyCounter clearing that showed
        // up as ~7% of the CPU tick in profiling.
        var extractionInventory = reservedCraftingInventory(details);
        KeyCounter[] craftingContainer = extractPatternInputsSuppressed(
                details, extractionInventory, level, expectedOutputs, expectedContainerItems,
                activeJob.inputAllocator.allocate(details, extractionInventory, level, 1));
        if (craftingContainer == null) {
            clearScratchCounter(expectedOutputs);
            clearScratchCounter(expectedContainerItems);
            return DispatchOutcome.RETRY_MISSING_INPUT;
        }

        boolean pushed = false;
        try {
            // Overload output routing must also know unchanged container/tool remainders. They
            // may already satisfy a P2 credit and must not be assigned again to an ID_ONLY output
            // slot, even when the reusable input itself is strict and has only one candidate.
            var actualLoopSeedResolution = details instanceof ExecuteLoopPattern loop
                    ? loop.resolveActualInputSeedUses(craftingContainer) : null;
            if (actualLoopSeedResolution != null && !actualLoopSeedResolution.complete()) {
                return DispatchOutcome.RETRY_MISSING_INPUT;
            }
            var actualLoopSeedInput = actualLoopSeedResolution != null
                    ? actualLoopSeedResolution.uses() : null;
            if (details instanceof ExecuteLoopPattern loop
                    && !loopSeedLedgers.canRouteActualSeedUses(loop, actualLoopSeedInput)) {
                return DispatchOutcome.RETRY_MISSING_INPUT;
            }
            if (details instanceof ExecuteLoopPattern loop) {
                var remainderCredits = loopSeedLedgers.previewRemainderCredits(
                        loop, 1L, false, actualLoopSeedInput);
                if (hasAmbiguousOverloadOutput(details, remainderCredits)) {
                    return DispatchOutcome.RETRY_LATER;
                }
            }
            var patternPower = patternPowerFor(details, craftingContainer);
            for (var resolvedProvider : providersForSinglePush(
                    craftingService, details, dispatchSchedule)) {
                var provider = resolvedProvider.provider();
                if (provider.isBusy()) {
                    continue;
                }

                if (energyService.extractAEPower(patternPower, Actionable.SIMULATE,
                        PowerMultiplier.CONFIG) < patternPower - 0.01D) {
                    return DispatchOutcome.RETRY_NO_POWER;
                }

                if (!tryPushPattern(resolvedProvider, craftingContainer, dispatchSchedule)) {
                    continue;
                }

                pushed = true;
                craftingContainer = null;
                integrations.dispatched(resolvedProvider.pattern(), provider, 1L);
                energyService.extractAEPower(patternPower, Actionable.MODULATE, PowerMultiplier.CONFIG);
                var remainderLoopCredits = recordLoopPatternDispatch(
                        details, 1L, false, actualLoopSeedInput);
                recordPushedPattern(
                        activeJob, details, expectedOutputs, expectedContainerItems, 1L,
                        remainderLoopCredits);

                consumeTaskCopies(activeJob, details, 1L);
                return DispatchOutcome.PUSHED;
            }
                return DispatchOutcome.RETRY_SOON;
        } finally {
            if (!pushed && craftingContainer != null) {
                var toReturn = craftingContainer;
                runSuppressingRollbackWake(() ->
                        CraftingCpuHelper.reinjectPatternInputs(extractionInventory, toReturn));
            }
            clearScratchCounter(expectedOutputs);
            clearScratchCounter(expectedContainerItems);
        }
    }

    /**
     * Fast path for non-overload patterns. Instead of paying AE2's full per-copy
     * extraction (template resolution via {@code getValidItemTemplates}, input extraction and
     * pattern-power computation) once per copy, this extracts every copy it intends to push this
     * visit in a single {@link TimeWheelInputExtractor#bulkExtract} call. Substitutions are first
     * resolved through AE2's native rules, then only that concrete input set is scaled and handed
     * to the (non-batch) providers one {@code pushPattern} at a time.
     *
     * @return the visit result, or {@code null} when the pattern needs the one-copy path.
     */
    @Nullable
    private BulkPush pushBulkForTask(TimeWheelJob activeJob,
                                     TaskProgress task,
                                     IPatternDetails details,
                                     int maxCopies,
                                     CraftingService craftingService,
                                     IEnergyService energyService,
                                     Level level,
                                     TickProviderDispatchSchedule dispatchSchedule) {
        if (CraftingPatternDelegates.forProviderLookup(details)
                instanceof OverloadedProviderOnlyPatternDetails) {
            return null;
        }
        if (task.value <= 0 || maxCopies <= 0) {
            return new BulkPush(0, 1);
        }
        if (details instanceof ExecuteLoopPattern loop
                && loop.requiresActualSeedKeyTracking()) {
            return null;
        }
        // Skip the (SIMULATE + MODULATE) extraction entirely if nothing can accept a push right
        // now. Busy providers back off smoothly (1 -> 2 -> 4 -> 8) and wake early on output return.
        var providerPattern = CraftingPatternDelegates.forProviderLookup(details);
        var skipped = batchedByTask.get(details);
        var rawProviders = dispatchSchedule
                .candidates(craftingService, providerPattern, providerPattern)
                .iterator();
        var firstProvider = nextFreeRawProvider(rawProviders, skipped);
        if (firstProvider == null) {
            int providerDelay = earliestBatchedWirelessDelay(
                    dispatchSchedule.candidates(craftingService, providerPattern, providerPattern),
                    providerPattern);
            if (providerDelay > 0) {
                int delay = Math.min(MAX_BUSY_BACKOFF_TICKS, providerDelay);
                if (batchSucceededThisTick.contains(details)) {
                    return new BulkPush(0, delay);
                }
                resetBusyBackoff(task);
                return new BulkPush(0, delay);
            }
            if (batchSucceededThisTick.contains(details)) {
                return new BulkPush(0, 1);
            }
            return new BulkPush(0, nextBusyBackoff(task));
        }

        int prefetchCap = Math.max(1, task.ordinaryBulkCap);
        int budget = (int) Math.min(Math.min(task.value, (long) maxCopies), (long) prefetchCap);
        var result = bulkExtractSuppressed(
                details, budget, false, level, activeJob);
        if (result == null) {
            return null;
        }

        // This non-batch path is explicitly bounded by the int maxCopies argument above.
        int actual = (int) result.actualCopies;
        // The first clone doubles as the power probe and the first container handed to a provider.
        KeyCounter[] pending = TimeWheelInputExtractor.cloneSingleCopy(result);
        double powerOne = patternPowerFor(details, pending);

        // One SIMULATE for the whole visit caps how many copies we can afford; MODULATE is
        // batched once in finally for the exact count of successfully pushed copies.
        int affordable = actual;
        double wanted = powerOne * actual;
        if (wanted > 0) {
            double avail = energyService.extractAEPower(wanted, Actionable.SIMULATE, PowerMultiplier.CONFIG);
            if (avail < wanted - 0.01D) {
                affordable = (int) Math.min((long) actual, (long) Math.floor(avail / powerOne));
            }
        }
        if (affordable <= 0) {
            runSuppressingRollbackWake(() -> TimeWheelInputExtractor.reinject(result, actual, inventory));
            return new BulkPush(0, RETRY_DELAY_TICKS);
        }

        int dispatched = 0;
        boolean outputsAccounted = false;
        try {
            var provider = firstProvider;
            while (provider != null && dispatched < affordable) {
                while (dispatched < affordable && !provider.isBusy()) {
                    if (pending == null) {
                        pending = TimeWheelInputExtractor.cloneSingleCopy(result);
                    }
                    if (!tryPushPattern(provider, providerPattern, pending, dispatchSchedule)) {
                        // A rejecting provider must not consume the container, so the clone stays
                        // valid and is reused for the next provider instead of re-cloning.
                        break;
                    }
                    pending = null; // ownership transferred to the provider
                    dispatched++;
                    integrations.dispatched(providerPattern, provider, 1L);
                }
                provider = nextFreeRawProvider(rawProviders, skipped);
            }
        } finally {
            if (dispatched > 0) {
                if (powerOne > 0.0D) {
                    energyService.extractAEPower(
                            powerOne * dispatched, Actionable.MODULATE, PowerMultiplier.CONFIG);
                }
                TimeWheelInputExtractor.markDispatched(result, dispatched);
            }
            int leftover = actual - dispatched;
            if (leftover > 0) {
                runSuppressingRollbackWake(() -> TimeWheelInputExtractor.reinject(result, leftover, inventory));
            }
            if (dispatched > 0) {
                var jobView = scratchBatchJobView.bind(activeJob, details);
                TimeWheelInputExtractor.registerExpectedOutputs(jobView, details, result, dispatched);
                recordLoopPatternDispatch(details, dispatched, false);
                consumeTaskCopies(activeJob, details, dispatched);
                cpu.markDirty();
                outputsAccounted = true;
            }
        }

        if (dispatched == actual) {
            if (actual == prefetchCap && task.value > 0) {
                task.ordinaryBulkCap = (int) Math.min(Integer.MAX_VALUE / 2, (long) prefetchCap * 2L);
            }
        } else {
            task.ordinaryBulkCap = (int) Math.min(Integer.MAX_VALUE / 2, Math.max(1L, (long) dispatched * 2L));
        }

        if (outputsAccounted) {
            // Energy-capped visits back off on the energy cadence; otherwise re-poll immediately
            // (delay 0) so the remaining copies keep filling providers this tick.
            return new BulkPush(dispatched, affordable < actual ? RETRY_DELAY_TICKS : 0);
        }

        // Every provider rejected or turned busy: back off with bounded exponential delay (1->2->4->8).
        return new BulkPush(0, nextBusyBackoff(task));
    }

    /**
     * Whole-batch handover through {@link TimeWheelCraftingApi#registerFastPath}. Providers with a
     * registered fast path never go through Thunderbolt's generic batch adapters from this CPU: those
     * bypass {@link TimeWheelJobIntegrations#dispatched}, and integrations rely on seeing every
     * dispatch. When no fast path takes the task this tick, the task falls back to the ordinary
     * per-push paths, which do report.
     *
     * @return the visit result, or {@code null} to continue with the other dispatch paths
     */
    @Nullable
    private FastPush pushFastPathForTask(TimeWheelJob activeJob,
                                         TaskProgress task,
                                         IPatternDetails details,
                                         int maxOps,
                                         long maxCopies,
                                         CraftingService craftingService,
                                         IEnergyService energyService,
                                         Level level,
                                         TickProviderDispatchSchedule dispatchSchedule) {
        if (!TimeWheelCraftingApi.hasFastPaths() || task.value <= 0 || maxOps <= 0 || maxCopies <= 0) {
            return null;
        }
        if (CraftingPatternDelegates.forProviderLookup(details) instanceof OverloadedProviderOnlyPatternDetails
                || details instanceof ExecuteLoopPattern) {
            return null;
        }
        var context = integrations.job();
        if (context == null) return null;

        TimeWheelInputExtractor.BulkResult result = null;
        long dispatchedCopies = 0L;
        int operations = 0;
        try {
            for (var resolved : providersForSinglePush(craftingService, details, dispatchSchedule)) {
                if (operations >= maxOps || dispatchedCopies >= maxCopies) break;
                var provider = resolved.provider();
                if (!TimeWheelCraftingApi.hasFastPathType(provider)) continue;
                // Skip Thunderbolt's generic adapter for this task even if this visit dispatches nothing.
                nonBatchTasks.add(details);
                if (provider.isBusy()) continue;
                TimeWheelFastPath fastPath;
                try {
                    fastPath = TimeWheelCraftingApi.fastPath(provider);
                } catch (RuntimeException failure) {
                    AELog.warn("[ae2lt] Time-wheel fast path for %s failed to resolve: %s", provider, failure);
                    continue;
                }
                if (fastPath == null) continue;

                if (result == null) {
                    long budget = Math.min(task.value, maxCopies);
                    result = bulkExtractSuppressed(details, budget, false, level, activeJob);
                    if (result == null) return null;
                    if (result.hasRemainders() || result.hasSharedInputs()) {
                        var toReturn = result;
                        runSuppressingRollbackWake(() ->
                                TimeWheelInputExtractor.reinject(toReturn, toReturn.actualCopies, inventory));
                        result = null;
                        return null;
                    }
                }
                long available = Math.min(result.actualCopies - dispatchedCopies, maxCopies - dispatchedCopies);
                if (available <= 0) break;

                var oneCopy = TimeWheelInputExtractor.cloneSingleCopy(result);
                long capacity;
                try {
                    capacity = fastPath.capacity(context, resolved.pattern(), oneCopy);
                } catch (RuntimeException failure) {
                    AELog.warn("[ae2lt] Time-wheel fast path %s failed to report capacity: %s", fastPath, failure);
                    continue;
                }
                long copies = Math.min(available, capacity);
                if (copies <= 0) continue;

                double powerOne = patternPowerFor(details, oneCopy);
                double wanted = powerOne * copies;
                if (wanted > 0) {
                    double avail = energyService.extractAEPower(wanted, Actionable.SIMULATE, PowerMultiplier.CONFIG);
                    if (avail < wanted - 0.01D) {
                        copies = Math.min(copies, (long) Math.floor(avail / powerOne));
                    }
                }
                if (copies <= 0) break;

                boolean accepted;
                try {
                    accepted = fastPath.dispatch(context, resolved.pattern(), oneCopy, copies);
                } catch (IndeterminateSubmissionException uncertain) {
                    AELog.warn("[ae2lt] Time-wheel fast path %s reported an uncertain handover of %s copies; "
                            + "treating them as dispatched. %s", fastPath, copies, uncertain);
                    accepted = true;
                } catch (RuntimeException uncertain) {
                    // Ownership may already have moved. Never refund, or the batch could exist twice.
                    AELog.warn("[ae2lt] Time-wheel fast path %s threw during dispatch of %s copies; "
                            + "treating them as dispatched. %s", fastPath, copies, uncertain);
                    accepted = true;
                }
                if (!accepted) {
                    dispatchSchedule.recordFailure(resolved.pattern(), provider);
                    continue;
                }
                dispatchSchedule.recordSuccess(resolved.pattern(), provider);
                if (wanted > 0) {
                    energyService.extractAEPower(powerOne * copies, Actionable.MODULATE, PowerMultiplier.CONFIG);
                }
                TimeWheelInputExtractor.markDispatched(result, copies);
                var jobView = scratchBatchJobView.bind(activeJob, details);
                TimeWheelInputExtractor.registerExpectedOutputs(jobView, details, result, copies);
                consumeTaskCopies(activeJob, details, copies);
                integrations.dispatched(resolved.pattern(), provider, copies);
                cpu.markDirty();
                dispatchedCopies += copies;
                operations++;
            }
        } finally {
            if (result != null) {
                long leftover = result.actualCopies - dispatchedCopies;
                if (leftover > 0) {
                    var toReturn = result;
                    runSuppressingRollbackWake(() ->
                            TimeWheelInputExtractor.reinject(toReturn, leftover, inventory));
                }
            }
        }
        return operations > 0 ? new FastPush(operations, dispatchedCopies) : null;
    }

    private record FastPush(int operations, long copies) { }

    /** See {@link TimeWheelCraftingApi#claimOutput}. */
    public long claimOutput(UUID craftingId, AEKey expected, AEKey actual, long amount, Actionable mode) {
        boolean ownsGuard = execution.tryEnter();
        try {
            var activeJob = this.job;
            if (activeJob == null || amount <= 0 || !craftingId.equals(activeJob.link.getCraftingID())) {
                return 0L;
            }
            long take = Math.min(amount, activeJob.waitingFor.list.get(expected));
            if (take <= 0 || mode == Actionable.SIMULATE) return Math.max(0L, take);

            // The ledger is keyed by the planned key; the physical stack is the delivered key.
            decrementItems(activeJob.timeTracker, take, expected.getType());
            extractWaitingFor(activeJob, expected, take);
            wakeBusyBackedOffTasksForOutput(activeJob, expected);
            cpu.markDirty();
            if (activeJob.softCancelling) {
                acceptCancellationReturn(activeJob, actual, take);
                return take;
            }
            if (expected.matches(activeJob.finalOutput)) {
                acceptFinalOutputWithReusableSeed(activeJob, actual, take, Actionable.MODULATE);
            } else {
                inventory.insert(actual, take, Actionable.MODULATE);
                wakeSchedulerForReturnedInput(actual);
            }
            if (job == activeJob) finishSuccessfulIfReady(activeJob);
            return take;
        } finally {
            if (ownsGuard) execution.leave();
        }
    }

    @Nullable
    private ICraftingProvider nextFreeRawProvider(
            Iterator<ICraftingProvider> raw,
            @Nullable IdentityHashMap<ICraftingProvider, Boolean> skipped) {
        while (raw.hasNext()) {
            var candidate = raw.next();
            if (candidate.isBusy() || !integrations.isAvailable(candidate)) {
                continue;
            }
            if (skipped == null || !skipped.containsKey(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private boolean tryPushPattern(
            ResolvedProvider resolvedProvider,
            KeyCounter[] inputs,
            TickProviderDispatchSchedule dispatchSchedule) {
        return tryPushPattern(resolvedProvider.provider(), resolvedProvider.pattern(), inputs, dispatchSchedule);
    }

    private boolean tryPushPattern(
            ICraftingProvider provider,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            TickProviderDispatchSchedule dispatchSchedule) {
        try {
            var returns = provider instanceof DeferredCraftingProvider ? deferredOutputSink() : null;
            boolean accepted = returns != null
                    ? ((DeferredCraftingProvider) provider).pushPattern(pattern, inputs, returns)
                    : NeoEcoIntegration.push(provider, pattern, inputs,
                            activeDispatchJob == null ? null : activeDispatchJob.link.getCraftingID());
            if (!accepted) {
                dispatchSchedule.recordFailure(pattern, provider);
                return false;
            }
        } catch (Throwable t) {
            AELog.warn("[ae2lt] ICraftingProvider %s threw during pushPattern; blocking this pattern for the current tick. %s",
                    provider, t);
            dispatchSchedule.recordFailure(pattern, provider);
            return false;
        }
        dispatchSchedule.recordSuccess(pattern, provider);
        return true;
    }

    public long insert(AEKey what, long amount, Actionable type) {
        // Native asynchronous receipts also notify listeners midway through bookkeeping.
        // Nested receipts remain legal; only the outermost owner acquires/releases the run gate.
        boolean ownsGuard = execution.tryEnter();
        try {
            return insertReceived(what, amount, type);
        } finally {
            if (ownsGuard) execution.leave();
        }
    }

    private long insertReceived(AEKey what, long amount, Actionable type) {
        var activeJob = this.job;
        if (what == null || activeJob == null || amount <= 0) {
            return 0;
        }
        // A requester can deliver back into this CPU's ME network. That stack has already
        // satisfied waiting demand and must reach storage instead of being counted again.
        if (what.equals(requesterOutputInFlight)) {
            return 0;
        }

        // Fast path: waitingKeys mirrors waitingFor's positive keys exactly, and every overload
        // acceptance path requires a pending entry (hasAnyPending). A CPU that is not waiting on
        // this key accepts nothing, so skip the per-path synchronized manager probes entirely.
        if (!activeJob.waitingKeys.contains(what)
                && !OverloadCpuStateManager.INSTANCE.hasAnyPending(this)) {
            if (type == Actionable.MODULATE) {
                finishSuccessfulIfReady(activeJob);
            }
            return 0;
        }

        long returned = 0;
        long remaining = amount;
        long simulatedExactOverload = 0L;
        long simulatedStrictPrefix = 0L;
        long exactOverloadWaiting = OverloadCpuStateManager.INSTANCE
                .getRemainingForExactKey(this, what);
        if (exactOverloadWaiting > 0) {
            // Native waiting contains both real STRICT demand and the exact templates mirrored by
            // ID_ONLY pending slots. Protect the proven STRICT excess first; otherwise an exact
            // ID_ONLY return can steal an unchanged container remainder that already owns a P2
            // credit. The remaining mirrored prefix is then consumed through overload state.
            long strictPrefix = OverloadInsertAccounting.strictPrefixBeforeExactOverload(
                    remaining, activeJob.waitingFor.list.get(what), exactOverloadWaiting);
            if (strictPrefix > 0) {
                returned += acceptStrictWaitingItem(
                        activeJob, what, strictPrefix, type);
                remaining -= strictPrefix;
                if (type == Actionable.SIMULATE) simulatedStrictPrefix = strictPrefix;
                if (job != activeJob || remaining <= 0) {
                    if (type == Actionable.MODULATE && job == activeJob) {
                        finishSuccessfulIfReady(activeJob);
                    }
                    return returned;
                }
            }
        }
        if (OverloadCpuStateManager.INSTANCE.hasExactPending(this, what)) {
            var overload = acceptOverloadWaitingItem(activeJob, what, remaining, type);
            returned += overload.accepted();
            remaining -= overload.claimed();
            if (type == Actionable.SIMULATE) simulatedExactOverload = overload.claimed();
            if (job != activeJob || remaining <= 0) {
                if (type == Actionable.MODULATE && job == activeJob) {
                    finishSuccessfulIfReady(activeJob);
                }
                return returned;
            }
        }

        // In SIMULATE the overload claim above cannot mutate AE2's exact waitingFor entry. Probe
        // against the original offer, then remove the already-simulated overload prefix. Probing
        // only `remaining` before subtracting would under-count ordinary strict demand and could
        // claim the same overload entry again below.
        long simulatedOverlap = addSaturated(
                simulatedExactOverload, simulatedStrictPrefix);
        long strictProbeAmount = OverloadInsertAccounting.strictProbeAmount(
                remaining, simulatedOverlap);
        long strictMatched = activeJob.waitingFor.extract(
                what, strictProbeAmount, Actionable.SIMULATE);
        strictMatched = OverloadInsertAccounting.strictMatchAfterExactOverload(
                remaining, strictMatched, simulatedOverlap);
        long acceptedStrict = Math.min(remaining, strictMatched);
        if (acceptedStrict > 0) {
            long accepted = acceptStrictWaitingItem(
                    activeJob, what, acceptedStrict, type);
            returned += accepted;
        }
        remaining -= strictMatched;

        if (remaining <= 0
                || !OverloadInsertAccounting.mayClaimOverloadRemainder(simulatedExactOverload)
                || !OverloadCpuStateManager.INSTANCE.hasAnyPending(this)) {
            if (type == Actionable.MODULATE) finishSuccessfulIfReady(activeJob);
            return returned;
        }

        var overload = acceptOverloadWaitingItem(activeJob, what, remaining, type);
        returned += overload.accepted();
        if (type == Actionable.MODULATE && job == activeJob) finishSuccessfulIfReady(activeJob);
        return returned;
    }

    private OverloadInsert acceptOverloadWaitingItem(
            TimeWheelJob activeJob, AEKey what, long amount, Actionable type) {
        if (amount <= 0) return OverloadInsert.EMPTY;
        var preview = OverloadCpuStateManager.INSTANCE.claim(
                this, what, amount, Actionable.SIMULATE,
                (consumer, expected) -> loopSeedLedgers.acceptsReturnedVariant(
                        consumer, expected, what));
        if (!preview.claimedAnything()) {
            return OverloadInsert.EMPTY;
        }

        long retainedRequester = 0L;
        long requesterAccepted = 0L;
        long deferredRequester = 0L;
        var limited = preview;
        if (!activeJob.softCancelling && preview.claimedForRequester() > 0) {
            retainedRequester = retainableFinalOutputAmount(
                    activeJob, what, preview.claimedForRequester());
            long requesterLimit = Math.min(
                    Math.max(0L, preview.claimedForRequester() - retainedRequester),
                    activeJob.remainingAmount);
            requesterAccepted = offerToRequester(activeJob, what, requesterLimit, type);
            boolean standalone = activeJob.link.isStandalone();
            long requesterCompleted = FinalOutputProgress.completedAmount(
                    standalone, requesterLimit, requesterAccepted);
            deferredRequester = FinalOutputProgress.deferredRequesterAmount(
                    standalone, requesterLimit, requesterAccepted);
            // Deferred requester output becomes public CPU inventory and is retried from
            // pendingRequesterOutputs instead of remaining in overload state.
            limited = preview.partitionRequester(requesterCompleted, requesterCompleted);
        }
        var claims = limited;
        if (type == Actionable.MODULATE) {
            claims = OverloadCpuStateManager.INSTANCE.commitPreview(this, claims);
        }
        if (!claims.claimedAnything()) return OverloadInsert.EMPTY;

        long retainedStandaloneOutput = activeJob.softCancelling ? 0L : retainStandaloneOutput(
                activeJob, what, Math.max(0L, claims.claimedForRequester() - requesterAccepted), type);
        long accepted = 0L;
        if (type == Actionable.MODULATE) {
            deductClaimedWaitingFor(activeJob, claims);
            wakeBusyBackedOffTasksForOutput(activeJob, what);
            rekeyOverloadReusableSeeds(what, claims);
            if (activeJob.softCancelling) {
                long claimed = claims.claimedAmount();
                decrementItems(activeJob.timeTracker, claimed, what.getType());
                acceptCancellationReturn(activeJob, what, claimed);
                accepted += claimed;
            } else {
                long publicInventory = overloadPublicInventory(claims);
                retainedRequester = Math.min(retainedRequester, publicInventory);
                long inventoryAccepted = applyInventoryClaims(activeJob, what, claims);
                markRetainedRequesterClaim(what, retainedRequester);
                long deferredCommitted = Math.min(
                        deferredRequester,
                        Math.max(0L, publicInventory - retainedRequester));
                if (deferredCommitted > 0
                        && job == activeJob
                        && !activeJob.link.isCanceled()) {
                    pendingRequesterOutputs.add(what, deferredCommitted);
                }
                applyRequesterClaims(activeJob, what, claims);
                accepted += FinalOutputProgress.physicallyAcceptedAmount(
                        inventoryAccepted,
                        claims.claimedForRequester(),
                        saturatingAdd(requesterAccepted, retainedStandaloneOutput));
            }
            cpu.markDirty();
        } else {
            accepted += FinalOutputProgress.physicallyAcceptedAmount(
                    claims.claimedForInventory(),
                    claims.claimedForRequester(),
                    saturatingAdd(requesterAccepted, retainedStandaloneOutput));
        }

        return new OverloadInsert(claims.claimedAmount(), accepted);
    }

    private record OverloadInsert(long claimed, long accepted) {
        private static final OverloadInsert EMPTY = new OverloadInsert(0L, 0L);
    }

    private long acceptStrictWaitingItem(TimeWheelJob activeJob, AEKey what, long amount, Actionable type) {
        if (type == Actionable.MODULATE) {
            decrementItems(activeJob.timeTracker, amount, what.getType());
            extractWaitingFor(activeJob, what, amount);
            wakeBusyBackedOffTasksForOutput(activeJob, what);
            cpu.markDirty();
        }

        if (activeJob.softCancelling) {
            if (type == Actionable.MODULATE) {
                acceptCancellationReturn(activeJob, what, amount);
            }
            return amount;
        }

        long inserted = amount;
        if (what.matches(activeJob.finalOutput)) {
            inserted = acceptFinalOutputWithReusableSeed(activeJob, what, amount, type);
        } else if (type == Actionable.MODULATE) {
            inventory.insert(what, amount, Actionable.MODULATE);
            wakeSchedulerForReturnedInput(what);
        }

        return inserted;
    }

    private long acceptFinalOutputWithReusableSeed(
            TimeWheelJob activeJob, AEKey what, long amount, Actionable type) {
        long seedQuota = Math.max(
                seedReturnQuota.get(what), loopSeedLedgers.totalReserved(what));
        long accepted = 0L;
        long remaining = amount;
        // Seed ownership always wins when the returned key is also the requested output. Only the
        // amount left after restoring the seed quota may satisfy the final-output request.
        long reserved = reserveReturnedSeed(what, remaining, seedQuota, type);
        accepted += reserved;
        remaining -= reserved;

        // Public output remains ordinary job output. While another loop copy can consume it, keep
        // it in the CPU and borrow it only at the next successful dispatch; it is not promoted into
        // the permanent seed account. This is what turns A -> 2A into logarithmic dispatch depth.
        long retained = retainFinalOutputForLoop(activeJob, what, remaining, type);
        accepted += retained;
        remaining -= retained;

        long finalOffer = Math.min(remaining, activeJob.remainingAmount);
        long delivered = offerToRequester(activeJob, what, finalOffer, type);
        accepted += delivered;
        // A standalone link has no requester. Retain its physical output separately from inputs
        // until ME can accept it, so a completed processing job cannot disappear with full storage.
        accepted += retainStandaloneOutput(activeJob, what, finalOffer - delivered, type);
        long completedFinalOutput = FinalOutputProgress.completedAmount(
                activeJob.link.isStandalone(), finalOffer, delivered);
        long deferredRequesterOutput = FinalOutputProgress.deferredRequesterAmount(
                activeJob.link.isStandalone(), finalOffer, delivered);
        if (deferredRequesterOutput > 0) {
            // Requester callbacks can legitimately accept only part of an output. In particular,
            // a requester that writes to the same NetworkStorage is called while that storage is
            // already iterating and receives zero from AE2's recursion guard. Keep the physical
            // remainder in this CPU and retry it on a later tick instead of losing its waiting
            // state. Standalone output uses the separately retained delivery buffer instead.
            if (type == Actionable.MODULATE) {
                inventory.insert(what, deferredRequesterOutput, Actionable.MODULATE);
                // A requester may cancel the link from inside insertCraftedItems. In that case the
                // remainder is ordinary canceled-job inventory and must not create a stale retry
                // record after finishJob has already cleared the queue.
                if (job == activeJob && !activeJob.link.isCanceled()) {
                    pendingRequesterOutputs.add(what, deferredRequesterOutput);
                }
                cpu.markDirty();
            }
            accepted += deferredRequesterOutput;
        }
        // Only the physical tail beyond the final-output offer is seed/excess.
        long tail = remaining - finalOffer;

        // Any deterministic output beyond both the requested final amount and the one retained seed
        // is a normal byproduct/net surplus and belongs in CPU inventory for ordinary return to ME.
        if (tail > 0) {
            if (type == Actionable.MODULATE) {
                inventory.insert(what, tail, Actionable.MODULATE);
                // Tasks parked on this exact key can consume CPU inventory; without a wake they
                // wait out the full parked-task safety delay.
                wakeSchedulerForReturnedInput(what);
            }
            accepted += tail;
        }

        if (type == Actionable.MODULATE && completedFinalOutput > 0) {
            finishCompletedFinalOutput(activeJob, what, completedFinalOutput);
        } else if (type == Actionable.MODULATE && reserved > 0) {
            wakeSchedulerForReturnedInput(what);
        }
        return accepted;
    }

    private long retainStandaloneOutput(TimeWheelJob activeJob, AEKey what, long amount, Actionable type) {
        if (amount <= 0 || !activeJob.link.isStandalone() || what.equals(stagedDirectOutput)) {
            // Deferred provider returns already own a physical entry in this buffer. Returning
            // zero keeps that staged entry instead of storing or counting the same units twice.
            return 0L;
        }
        if (type == Actionable.MODULATE) retainDirectOutput(what, amount);
        return amount;
    }

    private long reserveReturnedSeed(
            AEKey what, long amount, long quota, Actionable type) {
        if (amount <= 0 || quota <= 0) return 0L;
        long alreadyHeld = inventory.extract(what, Long.MAX_VALUE, Actionable.SIMULATE);
        long reserved = Math.min(amount, Math.max(0L, quota - alreadyHeld));
        if (reserved > 0 && type == Actionable.MODULATE) {
            inventory.insert(what, reserved, Actionable.MODULATE);
            wakeSchedulerForReturnedInput(what);
        }
        return reserved;
    }

    private void finishCompletedFinalOutput(TimeWheelJob activeJob, AEKey what, long completed) {
        if (job != activeJob || completed <= 0) return;
        postChange(what);
        activeJob.remainingAmount = Math.max(0L, activeJob.remainingAmount - completed);
        capPendingRequesterOutputsToRemaining(activeJob.remainingAmount, what);
        if (activeJob.remainingAmount > 0) {
            cpu.updateOutput(new GenericStack(activeJob.finalOutput.what(), activeJob.remainingAmount));
        } else {
            // The requested output may arrive before an external executor returns its catalyst.
            // Keep the job/link alive until every reusable seed is physically back in this CPU.
            cpu.updateOutput(null);
        }
    }

    private void finishSuccessfulIfReady(TimeWheelJob activeJob) {
        if (job != activeJob || activeJob.softCancelling) return;
        // Also repairs persisted jobs written by versions that could leave deferred credits after
        // the final demand had already reached zero.
        capPendingRequesterOutputsToRemaining(activeJob.remainingAmount, null);
        if (activeJob.remainingAmount > 0
                || !activeJob.tasks.isEmpty()
                || !activeJob.waitingKeys.isEmpty()
                || !pendingRequesterOutputs.isEmpty()
                || OverloadCpuStateManager.INSTANCE.hasAnyPending(this)) return;
        finalizeSeedReturnQuota(activeJob);
        if (!returnReusableSeedsToHost()) return;
        finishJob(true);
        cpu.updateOutput(null);
    }

    private void acceptCancellationReturn(TimeWheelJob activeJob, AEKey key, long amount) {
        inventory.insert(key, amount, Actionable.MODULATE);
        wakeSchedulerForReturnedInput(key);
        finishSoftCancelIfReady(activeJob);
    }

    private void finishSoftCancelIfReady(TimeWheelJob activeJob) {
        if (job != activeJob || !activeJob.softCancelling
                || !activeJob.tasks.isEmpty()
                || !activeJob.waitingKeys.isEmpty()
                || OverloadCpuStateManager.INSTANCE.hasAnyPending(this)) return;
        finalizeSeedReturnQuota(activeJob);
        if (!returnReusableSeedsToHost()) return;
        finishJob(false);
        cpu.updateOutput(null);
    }

    /** Moves returned seeds into the private host drive before the link is allowed to finish. */
    private boolean returnReusableSeedsToHost() {
        if (seedReturnQuota.isEmpty()) return true;
        for (var seed : seedReturnQuota) {
            if (inventory.extract(seed.getKey(), Long.MAX_VALUE, Actionable.SIMULATE)
                    < seed.getLongValue()) return false;
        }
        // Wait for all physical returns, then let storeItems send ME and crafted seeds back to ME.
        if (autoLoopHostLoans != null) {
            for (var seed : seedReturnQuota) {
                seed.setValue(Math.min(seed.getLongValue(), autoLoopHostLoans.get(seed.getKey())));
            }
            seedReturnQuota.removeZeros();
        }
        var returnedSeeds = new ArrayList<GenericStack>();
        for (var seed : seedReturnQuota) {
            returnedSeeds.add(new GenericStack(seed.getKey(), seed.getLongValue()));
        }
        boolean changed = false;
        for (var seed : returnedSeeds) {
            long held = inventory.extract(seed.what(), Long.MAX_VALUE, Actionable.SIMULATE);
            long acceptable = cpu.getHost().insertReusableSeed(
                    seed.what(), seed.amount(), Actionable.SIMULATE);
            long transferable = ReusableSeedStorageProgress.transferable(
                    seed.amount(), held, acceptable);
            if (transferable <= 0) continue;
            long removed = inventory.extract(
                    seed.what(), transferable, Actionable.MODULATE);
            long inserted = removed > 0
                    ? cpu.getHost().insertReusableSeed(
                            seed.what(), removed, Actionable.MODULATE) : 0L;
            if (inserted < removed) {
                inventory.insert(seed.what(), removed - inserted, Actionable.MODULATE);
            }
            if (inserted > 0) {
                removeUpTo(seedReturnQuota, seed.what(), inserted);
                changed = true;
            }
        }
        if (!seedReturnQuota.isEmpty()) cantStoreItems = true;
        if (changed) cpu.markDirty();
        return seedReturnQuota.isEmpty();
    }

    private void finalizeSeedReturnQuota(TimeWheelJob activeJob) {
        if (seedReturnQuotaFinalized) return;
        seedReturnQuota.clear();
        for (var entry : loopSeedLedgers.positiveSnapshot().entrySet()) {
            long amount = activeJob.softCancelling
                    ? inventory.extract(entry.getKey(), entry.getValue(), Actionable.SIMULATE)
                    : entry.getValue();
            if (amount > 0) seedReturnQuota.add(entry.getKey(), amount);
        }
        seedReturnQuotaFinalized = true;
        cpu.markDirty();
    }

    private void finishJob(boolean success) {
        var activeJob = this.job;
        if (activeJob == null) {
            return;
        }

        NeoEcoIntegration.finished(cpu.getLevel(), activeJob.link.getCraftingID(), success,
                () -> this.job == activeJob);
        OverloadCpuStateManager.INSTANCE.clear(this);
        integrations.finish(success);

        if (success) {
            activeJob.link.markDone();
        } else {
            activeJob.link.cancel();
        }

        clearWaitingFor(activeJob);
        for (var entry : activeJob.tasks.entrySet()) {
            postPatternOutputsChange(entry.getKey());
        }

        notifyJobOwner(
                activeJob,
                success ? CraftingJobStatusPacket.Status.FINISHED : CraftingJobStatusPacket.Status.CANCELLED);

        this.job = null;
        autoLoopHostLoans = null;
        seedReturnQuotaFinalized = false;
        retainedFinalOutputs.clear();
        pendingRequesterOutputs.clear();
        pendingRequesterOutputWarning.reset();
        clearLoopSeedState();
        patternPowerCache.clear();
        invalidateNonBatchCache();
        clearTaskWheel();
        storeItems();
    }

    public void cancel() {
        if (job == null) {
            return;
        }
        if (!job.softCancelling && hasReusableSeedPattern(job)) {
            beginSoftCancel(job);
            return;
        }
        // Stop intercepting reusable seeds. Anything already held by the CPU is real returned
        // content and must fall through to ordinary ME storage after the job is closed.
        seedReturnQuota.clear();
        seedReturnQuotaFinalized = false;
        clearLoopSeedState();
        cpu.updateOutput(null);
        finishJob(false);
    }

    /**
     * Starts the normal safe-cancellation path and releases everything that can
     * be returned immediately. Closed-loop jobs that are still waiting for
     * reusable seeds remain persistent instead of discarding their ledger.
     */
    void tryReleaseContents() {
        cancel();
        if (job == null) {
            storeItems();
        }
        if (!execution.busy()) flushDirectOutputRemainders();
    }

    private boolean hasReusableSeedPattern(TimeWheelJob activeJob) {
        return !seedReturnQuota.isEmpty() || activeJob.closedLoopJob;
    }

    private void beginSoftCancel(TimeWheelJob activeJob) {
        activeJob.softCancelling = true;
        activeJob.suspended = false;
        var recovery = LoopSeedRecovery.requiredCopies(activeJob.loopPatterns(),
                pattern -> activeJob.tasks.get(pattern).value, seedReturnQuota);
        for (var details : List.copyOf(activeJob.tasks.keySet())) {
            long copies = recovery.getOrDefault(details, 0L);
            if (copies > 0) {
                setTaskValue(activeJob, details, copies);
            } else {
                removeTask(activeJob, details);
                postPatternOutputsChange(details);
            }
        }
        clearTaskWheel();
        cpu.updateOutput(null);
        cpu.markDirty();
        finishSoftCancelIfReady(activeJob);
    }

    public void prepareForRemoval() {
        if (this.job != null) {
            // A removed CPU cannot remain in the first-stage "wait for seed" state. Removal is the
            // destructive second cancellation: stop tracking late returns, cancel the link and
            // return/drop all content that is already physically in the CPU.
            seedReturnQuota.clear();
            seedReturnQuotaFinalized = false;
            clearLoopSeedState();
            finishJob(false);
        }
        this.pendingJobTag = null;
        this.pendingOverloadTag = null;
        OverloadCpuStateManager.INSTANCE.clear(this);
        integrations.reset();
        seedReturnQuota.clear();
        pendingRequesterOutputs.clear();
        pendingRequesterOutputWarning.reset();
        seedReturnQuotaFinalized = false;
        clearLoopSeedState();
        invalidateNonBatchCache();
        clearTaskWheel();
        cpu.updateOutput(null);
        cantStoreItems = false;
    }

    public void addStoredDrops(Level level, BlockPos pos, List<ItemStack> drops) {
        prepareForRemoval();
        for (var entry : this.inventory.list) {
            if (entry.getLongValue() > 0) {
                entry.getKey().addDrops(entry.getLongValue(), drops, level, pos);
            }
        }
        for (var entry : directOutputRemainders.list) {
            if (entry.getLongValue() > 0) {
                entry.getKey().addDrops(entry.getLongValue(), drops, level, pos);
            }
        }
    }

    public void clearRemovedContent() {
        prepareForRemoval();
        this.inventory.clear();
        this.inventory.list.removeEmptySubmaps();
        this.directOutputRemainders.clear();
    }

    public void storeItems() {
        Preconditions.checkState(job == null, "CPU should not have a job to prevent re-insertion when dumping items");
        if (!execution.tryEnterDelivery()) return;
        try {
            storeItemsGuarded();
        } finally {
            execution.leaveDelivery();
        }
    }

    private void storeItemsGuarded() {
        if (this.inventory.list.isEmpty()) {
            return;
        }

        var grid = cpu.getGrid();
        if (grid == null) {
            return;
        }

        var storage = grid.getStorageService().getInventory();
        for (var entry : this.inventory.list) {
            postChange(entry.getKey());
            long intercept = Math.min(entry.getLongValue(), seedReturnQuota.get(entry.getKey()));
            long seedInserted = intercept > 0
                    ? cpu.getHost().insertReusableSeed(entry.getKey(), intercept, Actionable.MODULATE)
                    : 0L;
            if (seedInserted > 0) {
                removeUpTo(seedReturnQuota, entry.getKey(), seedInserted);
                entry.setValue(entry.getLongValue() - seedInserted);
            }
            var inserted = storage.insert(entry.getKey(), entry.getLongValue(), Actionable.MODULATE, cpu.getSrc());
            entry.setValue(entry.getLongValue() - inserted);
        }
        this.inventory.list.removeZeros();
        if (this.inventory.list.isEmpty()) {
            seedReturnQuota.clear();
            pendingRequesterOutputs.clear();
            pendingRequesterOutputWarning.reset();
            clearLoopSeedState();
        }
        cpu.markDirty();
    }

    private static KeyCounter copyToCounter(Map<AEKey, Long> source) {
        var result = new KeyCounter();
        for (var entry : source.entrySet()) {
            if (entry.getKey() != null && entry.getValue() != null && entry.getValue() > 0) {
                result.add(entry.getKey(), entry.getValue());
            }
        }
        return result;
    }

    /** Positive ledger entries are hidden unless this loop task declares the key as inputSeed. */
    private Map<AEKey, Long> reservedSeedStock(IPatternDetails details) {
        if (!loopSeedLedgers.hasReservations() && retainedFinalOutputs.isEmpty() && pendingRequesterOutputs.isEmpty()) {
            return Map.of();
        }
        UUID ownConsumer = null;
        java.util.function.Predicate<AEKey> allowedSeedInput = ignored -> false;
        ExecuteLoopPattern ownLoop = null;
        if (details instanceof ExecuteLoopPattern loopPattern) {
            ownLoop = loopPattern;
            ownConsumer = loopPattern.seedConsumerId();
            allowedSeedInput = loopPattern::isInputSeedKey;
        }
        var ledgerReservations = loopSeedLedgers.reservationView(
                ownConsumer,
                allowedSeedInput,
                details instanceof ExecuteLoopPattern loop
                        && loop.hasSingleSeedInputPerMember());
        var allowedLoop = ownLoop;
        return new java.util.AbstractMap<>() {
            @Override
            public Long get(Object key) {
                if (!(key instanceof AEKey aeKey)) return null;
                long reserved = ledgerReservations.getOrDefault(aeKey, 0L);
                // Deferred requester output is already completed physical output. It must never be
                // borrowed as another recipe input while the requester is temporarily unable to
                // accept it; only retainedFinalOutputs is intentionally consumable by its loop.
                reserved = addSaturated(reserved, pendingRequesterOutputs.get(aeKey));
                if (allowedLoop == null || !allowedLoop.isInputSeedKey(aeKey)) {
                    reserved = addSaturated(reserved, retainedFinalOutputs.get(aeKey));
                }
                return reserved > 0 ? reserved : null;
            }

            @Override
            public Set<Entry<AEKey, Long>> entrySet() {
                return Set.of();
            }
        };
    }

    private appeng.crafting.inv.ICraftingInventory reservedCraftingInventory(
            IPatternDetails details) {
        return !loopSeedLedgers.hasReservations()
                && retainedFinalOutputs.isEmpty()
                && pendingRequesterOutputs.isEmpty()
                ? inventory
                : new ReservedCraftingInventory(inventory, reservedSeedStock(details));
    }

    private Map<UUID, KeyCounter> recordLoopPatternDispatch(
            IPatternDetails details,
            long copies,
            boolean sharedBatch) {
        return recordLoopPatternDispatch(details, copies, sharedBatch, null);
    }

    private Map<UUID, KeyCounter> recordLoopPatternDispatch(
            IPatternDetails details,
            long copies,
            boolean sharedBatch,
            @Nullable List<ExecuteLoopPattern.ActualSeedUse> actualInputSeed) {
        if (!(details instanceof ExecuteLoopPattern loopPattern)
                || copies <= 0) {
            return Map.of();
        }
        var changedCredits = loopSeedLedgers.recordDispatch(
                loopPattern, copies, sharedBatch, actualInputSeed);
        var activeJob = this.job;
        if (sharedBatch && activeJob != null) {
            activeJob.sharedBatchSeedConsumers.recordSuccessfulBatch(
                    loopPattern.seedConsumerId());
        }
        consumeRetainedFinalOutput(loopPattern, copies, sharedBatch, actualInputSeed);
        cpu.markDirty();
        return changedCredits;
    }

    private void consumeRetainedFinalOutput(
            ExecuteLoopPattern pattern,
            long copies,
            boolean sharedBatch,
            @Nullable List<ExecuteLoopPattern.ActualSeedUse> actualInputSeed) {
        if (retainedFinalOutputs.isEmpty()) return;
        if (actualInputSeed != null) {
            for (var use : actualInputSeed) {
                removeUpTo(retainedFinalOutputs, use.actual(), use.amount());
            }
            return;
        }
        long scale = sharedBatch ? 1L : copies;
        for (var input : pattern.inputSeed()) {
            removeUpTo(retainedFinalOutputs, input.getKey(),
                    multiplySaturated(input.getLongValue(), scale));
        }
    }

    private long pendingLoopSeedDemand(TimeWheelJob activeJob, AEKey key) {
        if (activeJob == null || key == null) return 0L;
        long demand = 0L;
        for (var task : activeJob.tasks.entrySet()) {
            if (!(task.getKey() instanceof ExecuteLoopPattern loop)
                    || task.getValue().value <= 0) continue;
            long perCopy = loop.inputSeedAmountFor(key);
            if (perCopy <= 0) continue;
            demand = addSaturated(demand,
                    activeJob.sharedBatchSeedConsumers.pendingDemand(
                            loop.seedConsumerId(), perCopy, task.getValue().value));
        }
        return demand;
    }

    private long retainFinalOutputForLoop(
            TimeWheelJob activeJob, AEKey what, long amount, Actionable type) {
        long retained = retainableFinalOutputAmount(activeJob, what, amount);
        if (retained > 0 && type == Actionable.MODULATE) {
            retainLoopFinalOutput(what, retained);
        }
        return retained;
    }

    private long retainableFinalOutputAmount(
            TimeWheelJob activeJob, AEKey what, long amount) {
        if (amount <= 0 || activeJob == null || what == null
                || activeJob.finalOutput == null
                || !what.dropSecondary().equals(activeJob.finalOutput.what().dropSecondary())) {
            return 0L;
        }
        long demand = pendingLoopSeedDemand(activeJob, what);
        long alreadyRetained = 0L;
        for (var retained : retainedFinalOutputs) {
            if (sharesPendingLoopConsumer(activeJob, what, retained.getKey())) {
                alreadyRetained = addSaturated(alreadyRetained, retained.getLongValue());
            }
        }
        return Math.min(amount, Math.max(0L, demand - alreadyRetained));
    }

    private boolean sharesPendingLoopConsumer(
            TimeWheelJob activeJob, AEKey left, AEKey right) {
        if (activeJob == null || left == null || right == null) return false;
        if (left.equals(right)) return true;
        for (var task : activeJob.tasks.entrySet()) {
            if (!(task.getKey() instanceof ExecuteLoopPattern loop)
                    || task.getValue().value <= 0) continue;
            if (loop.inputSeedAmountFor(left) > 0 && loop.inputSeedAmountFor(right) > 0) {
                return true;
            }
        }
        return false;
    }

    private void retainLoopFinalOutput(AEKey what, long amount) {
        if (what == null || amount <= 0) return;
        inventory.insert(what, amount, Actionable.MODULATE);
        retainedFinalOutputs.add(what, amount);
        wakeSchedulerForReturnedInput(what);
        cpu.markDirty();
    }

    private void flushPendingRequesterOutputs(TimeWheelJob activeJob) {
        if (activeJob == null || activeJob.link.isStandalone()
                || activeJob.softCancelling) {
            pendingRequesterOutputWarning.reset();
            return;
        }
        capPendingRequesterOutputsToRemaining(activeJob.remainingAmount, null);
        if (pendingRequesterOutputs.isEmpty()) {
            pendingRequesterOutputWarning.reset();
            return;
        }

        var pending = new ArrayList<GenericStack>();
        for (var entry : pendingRequesterOutputs) {
            if (entry.getLongValue() > 0) {
                pending.add(new GenericStack(entry.getKey(), entry.getLongValue()));
            }
        }

        for (var entry : pending) {
            if (job != activeJob || activeJob.link.isCanceled()) return;

            long held = inventory.extract(entry.what(), Long.MAX_VALUE, Actionable.SIMULATE);
            long reusableReserve = Math.max(
                    seedReturnQuota.get(entry.what()),
                    loopSeedLedgers.totalReserved(entry.what()));
            long protectedAmount = addSaturated(
                    reusableReserve, retainedFinalOutputs.get(entry.what()));
            long deliverable = Math.max(0L, held - protectedAmount);
            long offer = Math.min(
                    entry.amount(), Math.min(deliverable, activeJob.remainingAmount));
            if (offer <= 0) continue;

            long acceptable = offerToRequester(
                    activeJob, entry.what(), offer, Actionable.SIMULATE);
            if (acceptable <= 0) continue;
            if (job != activeJob || activeJob.link.isCanceled()) return;

            long removed = inventory.extract(
                    entry.what(), acceptable, Actionable.MODULATE);
            if (removed <= 0) continue;

            long delivered = offerToRequester(
                    activeJob, entry.what(), removed, Actionable.MODULATE);
            if (delivered < removed) {
                inventory.insert(entry.what(), removed - delivered, Actionable.MODULATE);
            }
            if (job != activeJob) return;
            if (delivered > 0) {
                removeUpTo(pendingRequesterOutputs, entry.what(), delivered);
                finishCompletedFinalOutput(activeJob, entry.what(), delivered);
                cpu.markDirty();
            }
        }

        if (pendingRequesterOutputWarning.update(
                TickHandler.instance().getCurrentTick(), !pendingRequesterOutputs.isEmpty())) {
            cantStoreItems = true;
        }
    }

    private void capPendingRequesterOutputsToRemaining(
            long remainingDemand, @Nullable AEKey newlyCompletedKey) {
        if (pendingRequesterOutputs.isEmpty()) return;

        var pending = new ArrayList<PendingRequesterOutputAccounting.Credit<AEKey>>();
        for (var entry : pendingRequesterOutputs) {
            pending.add(new PendingRequesterOutputAccounting.Credit<>(
                    entry.getKey(), entry.getLongValue()));
        }
        var reconciliation = PendingRequesterOutputAccounting.capToRemainingDemand(
                pending, remainingDemand, newlyCompletedKey);
        pendingRequesterOutputs.clear();
        for (var retained : reconciliation.retained()) {
            pendingRequesterOutputs.add(retained.key(), retained.amount());
        }
        if (pendingRequesterOutputs.isEmpty()) {
            pendingRequesterOutputWarning.reset();
        }
    }

    private long offerToRequester(
            TimeWheelJob activeJob, AEKey what, long amount, Actionable type) {
        if (activeJob == null || what == null || amount <= 0) return 0L;
        var previousOutput = requesterOutputInFlight;
        requesterOutputInFlight = what;
        try {
            long accepted = activeJob.link.insert(what, amount, type);
            return Math.min(amount, Math.max(0L, accepted));
        } finally {
            requesterOutputInFlight = previousOutput;
        }
    }

    private void flushUnusedRetainedFinalOutputs(TimeWheelJob activeJob) {
        if (activeJob == null || retainedFinalOutputs.isEmpty()) return;
        var retained = new ArrayList<GenericStack>();
        for (var entry : retainedFinalOutputs) {
            if (entry.getLongValue() > 0 && pendingLoopSeedDemand(activeJob, entry.getKey()) <= 0) {
                retained.add(new GenericStack(entry.getKey(), entry.getLongValue()));
            }
        }
        for (var entry : retained) {
            long held = inventory.extract(entry.what(), Long.MAX_VALUE, Actionable.SIMULATE);
            long free = Math.max(0L, held - loopSeedLedgers.totalReserved(entry.what()));
            long offer = Math.min(entry.amount(), Math.min(free, activeJob.remainingAmount));
            if (offer <= 0) continue;
            long accepted = offerToRequester(
                    activeJob, entry.what(), offer, Actionable.SIMULATE);
            if (accepted <= 0) continue;
            if (job != activeJob || activeJob.link.isCanceled()) return;
            long removed = inventory.extract(entry.what(), accepted, Actionable.MODULATE);
            if (removed <= 0) continue;
            long delivered = offerToRequester(
                    activeJob, entry.what(), removed, Actionable.MODULATE);
            if (delivered < removed) {
                inventory.insert(entry.what(), removed - delivered, Actionable.MODULATE);
            }
            if (job != activeJob) return;
            if (delivered > 0) {
                removeUpTo(retainedFinalOutputs, entry.what(), delivered);
                finishCompletedFinalOutput(activeJob, entry.what(), delivered);
                cpu.markDirty();
            }
        }
    }

    /**
     * Recovers an exact final-output stack that has lost its transient ownership record after all
     * dispatched work has returned. This can happen when an overload output re-enters the same ME
     * storage while its requester callback is guarded against recursion: the physical stack is
     * retained by the CPU, but no task, waiting entry, or overload entry remains to retry it.
     *
     * <p>The recovery is deliberately terminal-only and excludes every reusable-seed and retained
     * output reservation. It therefore cannot consume an input that a still-running pattern needs.
     */
    private void recoverTerminalFinalOutputFromInventory(TimeWheelJob activeJob) {
        if (activeJob == null
                || activeJob.softCancelling
                || activeJob.remainingAmount <= 0
                || activeJob.finalOutput == null
                || !activeJob.tasks.isEmpty()
                || !activeJob.waitingKeys.isEmpty()
                || !activeJob.pendingOutputs.isEmpty()
                || !pendingRequesterOutputs.isEmpty()
                || OverloadCpuStateManager.INSTANCE.hasAnyPending(this)) {
            return;
        }

        var finalKey = activeJob.finalOutput.what();
        long held = inventory.extract(finalKey, Long.MAX_VALUE, Actionable.SIMULATE);
        long reusableReserve = Math.max(
                seedReturnQuota.get(finalKey), loopSeedLedgers.totalReserved(finalKey));
        long recoverable = FinalOutputProgress.recoverableInventoryAmount(
                held, reusableReserve, retainedFinalOutputs.get(finalKey),
                activeJob.remainingAmount);
        if (recoverable <= 0) return;

        if (activeJob.link.isStandalone()) {
            finishCompletedFinalOutput(activeJob, finalKey, recoverable);
            cpu.markDirty();
            return;
        }

        long acceptable = offerToRequester(
                activeJob, finalKey, recoverable, Actionable.SIMULATE);
        if (acceptable <= 0 || job != activeJob || activeJob.link.isCanceled()) return;

        long removed = inventory.extract(finalKey, acceptable, Actionable.MODULATE);
        if (removed <= 0) return;

        long delivered = offerToRequester(
                activeJob, finalKey, removed, Actionable.MODULATE);
        if (delivered < removed) {
            inventory.insert(finalKey, removed - delivered, Actionable.MODULATE);
        }
        if (job != activeJob) return;
        if (delivered > 0) {
            finishCompletedFinalOutput(activeJob, finalKey, delivered);
            AELog.warn(
                    "[ae2lt] Recovered %d terminal final-output units from CPU inventory for crafting job %s.",
                    delivered, activeJob.link.getCraftingID());
            cpu.markDirty();
        }
    }

    private static void removeUpTo(KeyCounter counter, AEKey key, long amount) {
        if (counter == null || key == null || amount <= 0) return;
        long current = Math.max(0L, counter.get(key));
        if (current <= 0) {
            // KeyCounter keeps zero-valued records unless callers remove them explicitly.
            counter.remove(key);
            return;
        }
        long remaining = Math.max(0L, current - Math.max(0L, amount));
        if (remaining == current) return;
        if (remaining <= 0) {
            counter.remove(key);
        } else {
            counter.set(key, remaining);
        }
    }

    private void clearLoopSeedState() {
        loopSeedLedgers.clear();
    }

    private void readLoopSeedState(CompoundTag data, HolderLookup.Provider registries) {
        loopSeedLedgers.readFromNBT(data, registries);
    }

    private void writeLoopSeedState(CompoundTag data, HolderLookup.Provider registries) {
        loopSeedLedgers.writeToNBT(data, registries);
    }

    private static KeyCounter readCounter(
            ListTag tags, HolderLookup.Provider registries) {
        var result = new KeyCounter();
        for (int i = 0; i < tags.size(); i++) {
            var stack = GenericStack.readTag(registries, tags.getCompound(i));
            if (stack != null && stack.amount() > 0) result.add(stack.what(), stack.amount());
        }
        return result;
    }

    private static ListTag writeCounter(
            KeyCounter counter, HolderLookup.Provider registries) {
        var result = new ListTag();
        for (var entry : counter) {
            if (entry.getLongValue() > 0) {
                result.add(GenericStack.writeTag(
                        registries, new GenericStack(entry.getKey(), entry.getLongValue())));
            }
        }
        return result;
    }

    private static Map<UUID, KeyCounter> readSeedCredits(
            ListTag tags, HolderLookup.Provider registries) {
        var result = new LinkedHashMap<UUID, KeyCounter>();
        for (int i = 0; i < tags.size(); i++) {
            var creditTag = tags.getCompound(i);
            if (!creditTag.hasUUID(NBT_CREDIT_CONSUMER)) continue;
            var items = readCounter(
                    creditTag.getList(NBT_CREDIT_ITEMS, Tag.TAG_COMPOUND), registries);
            if (!items.isEmpty()) {
                result.put(creditTag.getUUID(NBT_CREDIT_CONSUMER), items);
            }
        }
        return Map.copyOf(result);
    }

    private static ListTag writeSeedCredits(
            Map<UUID, KeyCounter> credits, HolderLookup.Provider registries) {
        var result = new ListTag();
        var consumers = new ArrayList<>(credits.keySet());
        consumers.sort(UUID::compareTo);
        for (var consumer : consumers) {
            var items = credits.get(consumer);
            if (items == null || items.isEmpty()) continue;
            var creditTag = new CompoundTag();
            creditTag.putUUID(NBT_CREDIT_CONSUMER, consumer);
            creditTag.put(NBT_CREDIT_ITEMS, writeCounter(items, registries));
            result.add(creditTag);
        }
        return result;
    }

    private static KeyCounter copyCounter(KeyCounter source) {
        var copy = new KeyCounter();
        copy.addAll(source);
        return copy;
    }

    private void rollbackHostSeeds(KeyCounter hostSeeds) {
        for (var entry : hostSeeds) {
            long removed = inventory.extract(entry.getKey(), entry.getLongValue(), Actionable.MODULATE);
            if (removed > 0) {
                long returned = cpu.getHost().insertReusableSeed(
                        entry.getKey(), removed, Actionable.MODULATE);
                if (returned < removed) {
                    inventory.insert(
                            entry.getKey(), removed - Math.max(0L, returned), Actionable.MODULATE);
                }
            }
        }
    }

    public void readFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        materialReadiness.clear();
        this.inventory.readFromNBT(data.getList(TAG_INVENTORY, Tag.TAG_COMPOUND), registries);
        this.directOutputRemainders.readFromNBT(data.getList(TAG_DIRECT_OUTPUTS, Tag.TAG_COMPOUND), registries);
        this.job = null;
        this.pendingJobTag = null;
        this.pendingOverloadTag = null;
        OverloadCpuStateManager.INSTANCE.clear(this);
        integrations.reset();
        seedReturnQuota.clear();
        retainedFinalOutputs.clear();
        pendingRequesterOutputs.clear();
        pendingRequesterOutputWarning.reset();
        autoLoopHostLoans = data.contains(TAG_AUTO_LOOP_LOANS, Tag.TAG_LIST)
                ? readCounter(data.getList(TAG_AUTO_LOOP_LOANS, Tag.TAG_COMPOUND), registries) : null;
        seedReturnQuotaFinalized = data.getBoolean(TAG_SEED_RETURN_QUOTA_FINALIZED);
        clearLoopSeedState();
        if (data.contains(TAG_SEED_RETURN_QUOTA, Tag.TAG_LIST)) {
            var seeds = data.getList(TAG_SEED_RETURN_QUOTA, Tag.TAG_COMPOUND);
            for (int i = 0; i < seeds.size(); i++) {
                var stack = GenericStack.readTag(registries, seeds.getCompound(i));
                if (stack != null && stack.amount() > 0) seedReturnQuota.add(stack.what(), stack.amount());
            }
        }
        if (data.contains(TAG_RETAINED_FINAL_OUTPUTS, Tag.TAG_LIST)) {
            var retained = data.getList(TAG_RETAINED_FINAL_OUTPUTS, Tag.TAG_COMPOUND);
            for (int i = 0; i < retained.size(); i++) {
                var stack = GenericStack.readTag(registries, retained.getCompound(i));
                if (stack != null && stack.amount() > 0) {
                    retainedFinalOutputs.add(stack.what(), stack.amount());
                }
            }
        }
        if (data.contains(TAG_PENDING_REQUESTER_OUTPUTS, Tag.TAG_LIST)) {
            pendingRequesterOutputs.addAll(readCounter(
                    data.getList(TAG_PENDING_REQUESTER_OUTPUTS, Tag.TAG_COMPOUND), registries));
        }
        readLoopSeedState(data, registries);
        invalidateNonBatchCache();
        clearTaskWheel();

        if (data.contains(TAG_JOB, Tag.TAG_COMPOUND)) {
            var jobTag = data.getCompound(TAG_JOB);
            var overloadTag = data.contains(TAG_OVERLOAD_STATE, Tag.TAG_COMPOUND)
                    ? data.getCompound(TAG_OVERLOAD_STATE)
                    : null;
            if (cpu.getLevel() == null) {
                this.pendingJobTag = jobTag.copy();
                this.pendingOverloadTag = overloadTag != null ? overloadTag.copy() : null;
                updatePendingDisplayedOutput(jobTag, registries);
            } else {
                restoreJobFromNBT(jobTag, overloadTag, registries);
            }
        } else {
            cpu.updateOutput(null);
        }
    }

    public void writeToNBT(CompoundTag data, HolderLookup.Provider registries) {
        if (!directOutputRemainders.list.isEmpty()) {
            data.put(TAG_DIRECT_OUTPUTS, directOutputRemainders.writeToNBT(registries));
        } else {
            data.remove(TAG_DIRECT_OUTPUTS);
        }
        if (!this.inventory.list.isEmpty()) {
            data.put(TAG_INVENTORY, this.inventory.writeToNBT(registries));
        } else {
            data.remove(TAG_INVENTORY);
        }
        if (!seedReturnQuota.isEmpty()) {
            var seeds = new ListTag();
            for (var entry : seedReturnQuota) {
                seeds.add(GenericStack.writeTag(registries,
                        new GenericStack(entry.getKey(), entry.getLongValue())));
            }
            data.put(TAG_SEED_RETURN_QUOTA, seeds);
        } else {
            data.remove(TAG_SEED_RETURN_QUOTA);
        }
        if (autoLoopHostLoans != null) {
            data.put(TAG_AUTO_LOOP_LOANS, writeCounter(autoLoopHostLoans, registries));
        } else {
            data.remove(TAG_AUTO_LOOP_LOANS);
        }
        if (seedReturnQuotaFinalized) {
            data.putBoolean(TAG_SEED_RETURN_QUOTA_FINALIZED, true);
        } else {
            data.remove(TAG_SEED_RETURN_QUOTA_FINALIZED);
        }
        if (!retainedFinalOutputs.isEmpty()) {
            data.put(TAG_RETAINED_FINAL_OUTPUTS,
                    writeCounter(retainedFinalOutputs, registries));
        } else {
            data.remove(TAG_RETAINED_FINAL_OUTPUTS);
        }
        if (!pendingRequesterOutputs.isEmpty()) {
            data.put(TAG_PENDING_REQUESTER_OUTPUTS,
                    writeCounter(pendingRequesterOutputs, registries));
        } else {
            data.remove(TAG_PENDING_REQUESTER_OUTPUTS);
        }
        writeLoopSeedState(data, registries);
        if (this.job != null) {
            var jobTag = this.job.writeToNBT(registries);
            var integrationTag = integrations.save(registries);
            if (integrationTag != null) jobTag.put(NBT_INTEGRATIONS, integrationTag);
            data.put(TAG_JOB, jobTag);
            var overloadTag = OverloadCpuStateManager.INSTANCE.writeToTag(this, registries);
            if (overloadTag != null) {
                data.put(TAG_OVERLOAD_STATE, overloadTag);
            } else {
                data.remove(TAG_OVERLOAD_STATE);
            }
        } else if (this.pendingJobTag != null) {
            data.put(TAG_JOB, this.pendingJobTag.copy());
            if (this.pendingOverloadTag != null) {
                data.put(TAG_OVERLOAD_STATE, this.pendingOverloadTag.copy());
            } else {
                data.remove(TAG_OVERLOAD_STATE);
            }
        } else {
            data.remove(TAG_JOB);
            data.remove(TAG_OVERLOAD_STATE);
        }
    }

    public void resolvePendingLoad() {
        if (this.pendingJobTag == null) {
            return;
        }

        var level = cpu.getLevel();
        if (level == null) {
            return;
        }

        var jobTag = this.pendingJobTag;
        var overloadTag = this.pendingOverloadTag;
        this.pendingJobTag = null;
        this.pendingOverloadTag = null;
        restoreJobFromNBT(jobTag, overloadTag, level.registryAccess());
    }

    private void restoreJobFromNBT(CompoundTag jobTag,
                                   @Nullable CompoundTag overloadTag,
                                   HolderLookup.Provider registries) {
        this.job = readJobFromNBT(jobTag, registries);
        patternPowerCache.clear();
        invalidateNonBatchCache();
        if (this.job == null || this.job.finalOutput == null) {
            cpu.updateOutput(null);
            finishJob(false);
            return;
        }
        loopSeedLedgers.registerConsumers(this.job.loopPatterns());

        cpu.updateOutput(job.softCancelling ? null : new GenericStack(job.finalOutput.what(), job.remainingAmount));
        markWaitingKeysChanged();
        if (overloadTag != null) {
            OverloadCpuStateManager.INSTANCE.readFromTag(
                    this,
                    job.link.getCraftingID(),
                    overloadTag,
                    registries);
        }
        integrations.start(new JobContext(job), jobTag.contains(NBT_INTEGRATIONS, Tag.TAG_COMPOUND)
                ? jobTag.getCompound(NBT_INTEGRATIONS) : null, registries);
        rebuildTaskWheel();
    }

    private void updatePendingDisplayedOutput(CompoundTag jobTag, HolderLookup.Provider registries) {
        var finalOutput = GenericStack.readTag(registries, jobTag.getCompound(NBT_FINAL_OUTPUT));
        if (finalOutput == null || jobTag.getBoolean(NBT_SOFT_CANCELLING)) {
            cpu.updateOutput(null);
            return;
        }

        var remainingAmount = jobTag.getLong(NBT_REMAINING_AMOUNT);
        cpu.updateOutput(remainingAmount > 0 ? new GenericStack(finalOutput.what(), remainingAmount) : null);
    }

    @Nullable
    private TimeWheelJob readJobFromNBT(CompoundTag data, HolderLookup.Provider registries) {
        var loadedJob = TimeWheelJob.readFromNBT(data, registries, this::postChange, cpu);
        if (loadedJob == null) {
            return null;
        }

        var grid = cpu.getGrid();
        if (grid != null) {
            ((CraftingService) grid.getCraftingService()).addLink(loadedJob.link);
        }
        return loadedJob;
    }

    @Nullable
    public ICraftingLink getLastLink() {
        return this.job != null ? this.job.link : null;
    }

    public ListCraftingInventory getInventory() {
        return inventory;
    }

    public long getLastModifiedOnTick() {
        return lastModifiedOnTick;
    }

    public long getWaitingKeysModifiedOnTick() {
        return waitingKeysModifiedOnTick;
    }

    private long inventoryRevision;

    int orderPriority() {
        return job != null ? job.orderPriority : 0;
    }

    void indexPending(ProviderOrderPriorities index, CraftingService crafting) {
        var order = job;
        if (order == null || order.suspended || order.softCancelling || order.link.isCanceled()) return;
        for (var entry : order.tasks.entrySet()) {
            var details = entry.getKey();
            var task = entry.getValue();
            if (task.value <= 0 || tasksParkedByMissingKey.isParked(details)) continue;
            var pattern = CraftingPatternDelegates.forProviderLookup(details);
            index.add(crafting, pattern, order.orderPriority,
                    new java.util.function.Predicate<>() {
                        private long revision = Long.MIN_VALUE;
                        private double power;

                        @Override
                        public boolean test(ICraftingProvider provider) {
                            if (job != order || order.suspended || order.softCancelling || order.link.isCanceled()
                                    || task.value <= 0 || order.tasks.get(details) != task
                                    || task.retryAt > index.currentTick() || tickBudget.exhausted(index.currentTick())
                                    || !cpu.isActive() || !integrations.isAvailable(provider)) {
                                return false;
                            }
                            if (lastDispatchSchedule != null && schedulerTick == index.currentTick()
                                    && lastDispatchSchedule.isBlocked(pattern, provider)) return false;
                            if (revision != inventoryRevision) {
                                power = requiredPowerForCopy(order, details);
                                revision = inventoryRevision;
                            }
                            // Grid energy can change without touching this order's inventory.
                            var grid = cpu.getGrid();
                            return power >= 0 && grid != null && grid.getEnergyService()
                                    .extractAEPower(power, Actionable.SIMULATE, PowerMultiplier.CONFIG) >= power - 0.01D;
                        }
                    });
        }
    }

    /** Simulate one copy. A negative cost means its inputs cannot be allocated. */
    private double requiredPowerForCopy(TimeWheelJob order, IPatternDetails details) {
        if (!materialReadiness.missing(details).isEmpty() || hasAmbiguousOverloadOutput(details)) return -1;
        var level = cpu.getLevel();
        if (level == null) return -1;
        var visible = reservedCraftingInventory(details);
        var allocation = order.inputAllocator.allocate(details, visible, level, 1);
        var inputs = TimeWheelInputExtractor.extractPatternInputs(details,
                new ChildCraftingSimulationState(visible), level, new KeyCounter(), new KeyCounter(), allocation);
        if (inputs == null) return -1;
        if (details instanceof ExecuteLoopPattern loop) {
            var seeds = loop.resolveActualInputSeedUses(inputs);
            if (!seeds.complete() || !loopSeedLedgers.canRouteActualSeedUses(loop, seeds.uses())) return -1;
        }
        return patternPowerFor(details, inputs);
    }

    public boolean hasJob() {
        return this.job != null || this.pendingJobTag != null;
    }

    public boolean hasPersistentState() {
        return this.job != null
                || this.pendingJobTag != null
                || this.pendingOverloadTag != null
                || !this.inventory.list.isEmpty()
                || !this.directOutputRemainders.list.isEmpty()
                || !seedReturnQuota.isEmpty()
                || !pendingRequesterOutputs.isEmpty()
                || OverloadCpuStateManager.INSTANCE.hasAnyPending(this);
    }

    @Nullable
    public GenericStack getFinalJobOutput() {
        return this.job != null ? this.job.finalOutput : null;
    }

    public long getRemainingOutputAmount() {
        return this.job != null ? Math.max(0L, this.job.remainingAmount) : 0L;
    }

    public ElapsedTimeTracker getElapsedTimeTracker() {
        return this.job != null ? this.job.timeTracker : new ElapsedTimeTracker();
    }

    public void addListener(Consumer<AEKey> listener) {
        listeners.add(listener);
    }

    public void removeListener(Consumer<AEKey> listener) {
        listeners.remove(listener);
    }

    public long getStored(AEKey template) {
        // Direct provider returns retain physical ownership separately until ME can store them.
        // AE2's crafting status must show those items alongside the ordinary CPU inventory.
        return saturatingAdd(
                this.inventory.extract(template, Long.MAX_VALUE, Actionable.SIMULATE),
                this.directOutputRemainders.extract(template, Long.MAX_VALUE, Actionable.SIMULATE));
    }

    public long getWaitingFor(AEKey template) {
        return this.job != null
                ? this.job.waitingFor.extract(template, Long.MAX_VALUE, Actionable.SIMULATE)
                : 0L;
    }

    public void getAllWaitingFor(Set<AEKey> waitingFor) {
        if (this.job == null) {
            return;
        }
        waitingFor.addAll(this.job.waitingKeys);
    }

    public long getPendingOutputs(AEKey template) {
        return this.job != null ? this.job.pendingOutputs.get(template) : 0L;
    }

    public void getAllItems(KeyCounter out) {
        out.addAll(this.inventory.list);
        for (var entry : directOutputRemainders.list) {
            long current = out.get(entry.getKey());
            out.add(entry.getKey(), saturatingAdd(current, entry.getLongValue()) - current);
        }
        if (this.job == null) {
            return;
        }

        out.addAll(job.waitingFor.list);
        out.addAll(job.pendingOutputs);
    }

    public boolean isCantStoreItems() {
        // Completion can leave direct outputs buffered after the tick's storage check, and loaded
        // CPUs can be inspected before their first tick. Report that retained state immediately.
        return cantStoreItems || (job == null && pendingJobTag == null
                && (!inventory.list.isEmpty() || !directOutputRemainders.list.isEmpty()));
    }

    public boolean isJobSuspended() {
        return job != null && job.suspended;
    }

    public boolean isSoftCancelling() {
        return job != null && job.softCancelling;
    }

    public void setJobSuspended(boolean suspended) {
        if (job != null && job.suspended != suspended) {
            job.suspended = suspended;
            if (!suspended) ProviderOrderPriorities.pendingChanged(cpu.getGrid());
            cpu.markDirty();
        }
    }

    private Iterable<ResolvedProvider> providersForSinglePush(CraftingService craftingService,
                                                              IPatternDetails details,
                                                              TickProviderDispatchSchedule dispatchSchedule) {
        var providerPattern = CraftingPatternDelegates.forProviderLookup(details);
        var skipped = batchedByTask.get(details);
        return () -> new Iterator<>() {
            private final Iterator<ICraftingProvider> raw = dispatchSchedule
                    .candidates(craftingService, providerPattern, providerPattern)
                    .iterator();
            @Nullable
            private ResolvedProvider next;

            @Override
            public boolean hasNext() {
                while (next == null && raw.hasNext()) {
                    var candidate = raw.next();
                    if (priorityExclusions.contains(candidate) || !integrations.isAvailable(candidate)) continue;
                    if (skipped == null || !skipped.containsKey(candidate) || !candidate.isBusy()) {
                        next = new ResolvedProvider(candidate, providerPattern);
                    }
                }
                return next != null;
            }

            @Override
            public ResolvedProvider next() {
                if (!hasNext()) {
                    throw new java.util.NoSuchElementException();
                }
                var result = next;
                next = null;
                return result;
            }
        };
    }

    private record ResolvedProvider(ICraftingProvider provider, IPatternDetails pattern) { }

    private boolean hasAmbiguousOverloadOutput(IPatternDetails details) {
        return hasAmbiguousOverloadOutput(details, null);
    }

    private boolean hasAmbiguousOverloadOutput(
            IPatternDetails details,
            @Nullable Map<UUID, KeyCounter> preallocatedRemainderCredits) {
        var providerDetails = CraftingPatternDelegates.forProviderLookup(details);
        if (!(providerDetails instanceof OverloadedProviderOnlyPatternDetails overloadDetails)) {
            // STRICT outputs and remainders are partitioned from mirrored exact ID_ONLY waiting
            // in insert(). They no longer need to serialize behind unrelated overload work.
            return false;
        }

        var reference = overloadPatternReference(details, overloadDetails);
        if (details instanceof ExecuteLoopPattern && preallocatedRemainderCredits != null) {
            var seedMetadata = reusableSeedOverloadOutputs(
                    details, overloadDetails, 1L, preallocatedRemainderCredits);
            var outputs = details.getOutputs();
            for (var entry : seedMetadata.entrySet()) {
                if (entry.getKey() < 0 || entry.getKey() >= outputs.size()) return true;
                var planned = outputs.get(entry.getKey()).what();
                for (var credit : entry.getValue().consumerCredits()) {
                    if (!loopSeedLedgers.acceptsLateBoundVariantCredit(
                            credit.consumerId(), planned)) return true;
                }
            }
        }
        if (OverloadCpuStateManager.INSTANCE.hasAmbiguousOutputRegistration(
                this,
                reference,
                overloadDetails.overloadPatternDetailsView())) {
            return true;
        }
        return false;
    }

    private void recordPushedPattern(TimeWheelJob activeJob,
                                     IPatternDetails details,
                                     KeyCounter expectedOutputs,
                                     KeyCounter expectedContainerItems,
                                     long copies,
                                     Map<UUID, KeyCounter> remainderLoopCredits) {
        for (var expectedOutput : expectedOutputs) {
            insertWaitingFor(
                    activeJob,
                    expectedOutput.getKey(),
                    multiplySaturated(expectedOutput.getLongValue(), copies));
        }
        for (var expectedContainerItem : expectedContainerItems) {
            long amount = multiplySaturated(expectedContainerItem.getLongValue(), copies);
            insertWaitingFor(activeJob, expectedContainerItem.getKey(), amount);
            addMaxItems(activeJob.timeTracker, amount, expectedContainerItem.getKey().getType());
        }

        registerOverloadExpectedOutputs(activeJob, details, copies, remainderLoopCredits);
        cpu.markDirty();
    }

    private void registerOverloadExpectedOutputs(TimeWheelJob activeJob,
                                                 IPatternDetails details,
                                                 long copies,
                                                 Map<UUID, KeyCounter> remainderLoopCredits) {
        if (!(CraftingPatternDelegates.forProviderLookup(details)
                instanceof OverloadedProviderOnlyPatternDetails overloadDetails) || copies <= 0) {
            return;
        }

        var reference = overloadPatternReference(details, overloadDetails);
        var finalOutputKey = activeJob.finalOutput != null ? activeJob.finalOutput.what() : null;
        OverloadCpuStateManager.INSTANCE.registerExpectedOutputs(
                this,
                activeJob.link.getCraftingID(),
                reference,
                overloadDetails.overloadPatternDetailsView(),
                details.getOutputs(),
                finalOutputKey,
                copies,
                reusableSeedOverloadOutputs(
                        details, overloadDetails, copies, remainderLoopCredits));
    }

    private OverloadPatternReference overloadPatternReference(
            IPatternDetails details,
            OverloadedProviderOnlyPatternDetails overloadDetails) {
        var identity = overloadDetails.overloadPatternIdentity();
        if (details instanceof ExecuteLoopPattern loop) {
            identity += "#loop-seed:" + loop.reusableSeedGroupId();
        }
        return new OverloadPatternReference(
                identity, overloadDetails.overloadPatternDetailsView().sourcePattern());
    }

    private Map<Integer, OverloadReusableSeedMetadata> reusableSeedOverloadOutputs(
            IPatternDetails details,
            OverloadedProviderOnlyPatternDetails overloadDetails,
            long copies,
            Map<UUID, KeyCounter> remainderLoopCredits) {
        if (!(details instanceof ExecuteLoopPattern loop) || copies <= 0) return Map.of();
        // Keep the ownership split all the way through the fuzzy-output pending queue. The
        // producer is irrelevant after registration: each returned unit is re-keyed directly in
        // the fixed downstream consumer account that was credited when this pattern dispatched.
        var remainingCredits = new LinkedHashMap<AEKey, LinkedHashMap<UUID, Long>>();
        for (var target : loop.runtimeOutputSeedCredits().entrySet()) {
            for (var output : target.getValue()) {
                long amount = Sat.mul(output.getLongValue(), copies);
                if (amount <= 0) continue;
                remainingCredits
                        .computeIfAbsent(output.getKey(), ignored -> new LinkedHashMap<>())
                        .merge(target.getKey(), amount, Ae2LtTimeWheelCraftingCpuLogic::addSaturated);
            }
        }
        if (remainingCredits.isEmpty()) return Map.of();
        consumePreallocatedLoopCredits(remainingCredits, remainderLoopCredits);
        var actualOutputs = details.getOutputs();
        // When strict and ID_ONLY slots expose the same planned key, consume the strict physical
        // capacity first. Otherwise a strict downstream consumer could be assigned the fuzzy slot
        // merely because overload metadata is registered separately from AE2's waiting list.
        for (var output : overloadDetails.overloadPatternDetailsView().outputs()) {
            if (output.matchMode() == MatchMode.ID_ONLY) continue;
            int slot = output.slotIndex();
            if (slot < 0 || slot >= actualOutputs.size()) continue;
            var byConsumer = remainingCredits.get(actualOutputs.get(slot).what());
            if (byConsumer != null && !byConsumer.isEmpty()) {
                takeConsumerCredits(
                        byConsumer,
                        multiplySaturated(output.amountPerCraft(), copies));
            }
        }
        var result = new HashMap<Integer, OverloadReusableSeedMetadata>();
        for (var output : overloadDetails.overloadPatternDetailsView().outputs()) {
            if (output.matchMode() != MatchMode.ID_ONLY) continue;
            int slot = output.slotIndex();
            if (slot < 0 || slot >= actualOutputs.size()) continue;
            var expected = actualOutputs.get(slot).what();
            var byConsumer = remainingCredits.get(expected);
            if (byConsumer == null || byConsumer.isEmpty()) continue;
            long slotAmount = multiplySaturated(output.amountPerCraft(), copies);
            var credits = takeConsumerCredits(byConsumer, slotAmount);
            if (credits.isEmpty()) continue;
            result.put(slot, new OverloadReusableSeedMetadata(
                    credits, loop.hasSingleSeedInputPerMember()));
        }
        return result.isEmpty() ? Map.of() : Map.copyOf(result);
    }

    private static void consumePreallocatedLoopCredits(
            LinkedHashMap<AEKey, LinkedHashMap<UUID, Long>> remainingCredits,
            Map<UUID, KeyCounter> preallocatedLoopCredits) {
        if (preallocatedLoopCredits == null || preallocatedLoopCredits.isEmpty()) return;
        for (var consumer : preallocatedLoopCredits.entrySet()) {
            for (var credit : consumer.getValue()) {
                var byConsumer = remainingCredits.get(credit.getKey());
                if (byConsumer == null) {
                    throw new IllegalStateException(
                            "preallocated loop credit has no matching planned output");
                }
                long available = byConsumer.getOrDefault(consumer.getKey(), 0L);
                if (credit.getLongValue() > available) {
                    throw new IllegalStateException(
                            "preallocated loop credit exceeds its fixed consumer allocation");
                }
                long left = available - credit.getLongValue();
                if (left > 0) byConsumer.put(consumer.getKey(), left);
                else byConsumer.remove(consumer.getKey());
                if (byConsumer.isEmpty()) remainingCredits.remove(credit.getKey());
            }
        }
    }

    private static List<OverloadConsumerCredit> takeConsumerCredits(
            LinkedHashMap<UUID, Long> remainingByConsumer, long maximumAmount) {
        if (remainingByConsumer == null || maximumAmount <= 0) return List.of();
        long remaining = maximumAmount;
        var result = new ArrayList<OverloadConsumerCredit>();
        var iterator = remainingByConsumer.entrySet().iterator();
        while (iterator.hasNext() && remaining > 0) {
            var entry = iterator.next();
            long amount = Math.min(Math.max(0L, entry.getValue()), remaining);
            if (amount > 0) {
                result.add(new OverloadConsumerCredit(entry.getKey(), amount));
                remaining -= amount;
            }
            long left = entry.getValue() - amount;
            if (left <= 0) iterator.remove();
            else entry.setValue(left);
        }
        return List.copyOf(result);
    }

    private void rekeyOverloadReusableSeeds(AEKey incoming, OverloadClaimResult claims) {
        for (var claim : claims.claims()) {
            for (var credit : claim.consumerCredits()) {
                loopSeedLedgers.rekeyAvailable(
                        credit.consumerId(),
                        claim.exactExpectedKey(), incoming, credit.amount());
            }
        }
    }

    private long applyInventoryClaims(TimeWheelJob activeJob, AEKey incoming, OverloadClaimResult claims) {
        long claimed = claims.claimedForInventory();
        if (claimed <= 0) {
            return 0;
        }

        decrementItems(activeJob.timeTracker, claimed, incoming.getType());
        inventory.insert(incoming, claimed, Actionable.MODULATE);
        wakeSchedulerForReturnedInput(incoming);
        return claimed;
    }

    private static long overloadPublicInventory(OverloadClaimResult claims) {
        long result = 0L;
        for (var claim : claims.claims()) {
            if (!claim.routesToRequester()) continue;
            long amount = claim.claimedAmount()
                    - claim.reusableSeedAmount()
                    - claim.requesterAmount();
            if (amount > 0) result = addSaturated(result, amount);
        }
        return result;
    }

    private void markRetainedRequesterClaim(AEKey incoming, long retained) {
        if (retained <= 0) return;
        retainedFinalOutputs.add(incoming, retained);
        cpu.markDirty();
    }

    private long applyRequesterClaims(
            TimeWheelJob activeJob, AEKey incoming, OverloadClaimResult claims) {
        long claimed = claims.claimedForRequester();
        if (claimed <= 0) {
            return 0;
        }

        decrementItems(activeJob.timeTracker, claimed, incoming.getType());
        postChange(incoming);

        activeJob.remainingAmount = Math.max(0L, activeJob.remainingAmount - claimed);
        if (activeJob.remainingAmount > 0) {
            cpu.updateOutput(new GenericStack(activeJob.finalOutput.what(), activeJob.remainingAmount));
        } else {
            cpu.updateOutput(null);
        }
        return claimed;
    }

    private void consumeTaskCopies(TimeWheelJob activeJob, IPatternDetails details, long copies) {
        if (copies <= 0) {
            return;
        }

        var task = activeJob.tasks.get(details);
        if (task == null || task.value <= 0) {
            return;
        }

        long consumed = Math.min(task.value, copies);
        task.value -= consumed;
        activeJob.inputAllocator.onTaskChange(details);
        activeJob.removePendingOutputs(details, consumed);
        postPatternOutputsChange(details);

        if (task.value <= 0) {
            if (task.queueSlot >= 0) {
                task.queueSlot = -1;
                queuedTaskCount = Math.max(0, queuedTaskCount - 1);
            }
            activeJob.tasks.remove(details);
            clearTaskPreference(details);
        }
    }

    private void setTaskValue(TimeWheelJob activeJob, IPatternDetails details, long value) {
        var task = activeJob.tasks.get(details);
        if (task == null) {
            return;
        }

        long normalized = Math.max(0L, value);
        long oldValue = task.value;
        if (normalized == oldValue) {
            return;
        }

        task.value = normalized;
        activeJob.inputAllocator.onTaskChange(details);
        if (normalized <= 0) {
            clearTaskPreference(details);
        }
        if (normalized < oldValue) {
            activeJob.removePendingOutputs(details, oldValue - normalized);
        } else {
            activeJob.addPendingOutputs(details, normalized - oldValue);
        }
        postPatternOutputsChange(details);
    }

    private void removeTask(TimeWheelJob activeJob, IPatternDetails details) {
        unparkTask(details);
        var removed = activeJob.tasks.remove(details);
        if (removed != null && removed.queueSlot >= 0) {
            removed.queueSlot = -1;
            queuedTaskCount = Math.max(0, queuedTaskCount - 1);
        }
        activeJob.inputAllocator.onTaskChange(details);
        clearTaskPreference(details);
        if (removed != null && removed.value > 0) {
            activeJob.removePendingOutputs(details, removed.value);
        }
    }

    private void deductClaimedWaitingFor(TimeWheelJob activeJob, OverloadClaimResult claims) {
        for (var claim : claims.claims()) {
            extractWaitingFor(activeJob, claim.exactExpectedKey(), claim.claimedAmount());
        }
    }

    private void insertWaitingFor(TimeWheelJob activeJob, AEKey what, long amount) {
        if (activeJob.insertWaitingFor(what, amount)) {
            markWaitingKeysChanged();
        }
    }

    private long extractWaitingFor(TimeWheelJob activeJob, AEKey what, long amount) {
        var result = activeJob.extractWaitingFor(what, amount);
        if (result.removedKey()) {
            markWaitingKeysChanged();
        }
        return result.extracted();
    }

    private void clearWaitingFor(TimeWheelJob activeJob) {
        if (activeJob.clearWaitingFor()) {
            markWaitingKeysChanged();
        }
    }

    private void markWaitingKeysChanged() {
        waitingKeysModifiedOnTick = TickHandler.instance().getCurrentTick();
    }

    private void prepareScheduler(TimeWheelJob activeJob, long now) {
        advanceWheel(now);
        if (queueRebuildNeeded || needsSchedulerRebuild(activeJob)) {
            rebuildTaskWheel();
        }
    }

    private boolean needsSchedulerRebuild(TimeWheelJob activeJob) {
        return !activeJob.tasks.isEmpty()
                && queuedTaskCount == 0
                && tasksParkedByMissingKey.isEmpty();
    }

    private void advanceWheel(long now) {
        if (schedulerTick == Long.MIN_VALUE) {
            schedulerTick = now;
            return;
        }

        int delta = (int) Math.max(0L, Math.min(WHEEL_SIZE, now - schedulerTick));
        schedulerTick = now;
        if (delta == 0) {
            return;
        }

        int newCursor = (wheelCursor + delta) & WHEEL_MASK;
        var activeJob = this.job;
        drainDuePriorityHeapToBucket(newCursor);
        // Everything in a bucket the cursor moves off of is due by now, INCLUDING the old cursor
        // bucket itself: wakes and job (re)builds that run outside executeCrafting (e.g. a provider
        // returning outputs during the post-tick sweep) schedule with delay 0 into the bucket that
        // was already polled this tick. Without draining it, such a task would silently sleep a
        // whole wheel revolution (~64 ticks) — and a tick gap (server stall, chunk reload) would
        // likewise strand every skipped bucket's tasks.
        var dest = taskWheel[newCursor];
        for (int i = 0; i < delta; i++) {
            int skippedSlot = (wheelCursor + i) & WHEEL_MASK;
            var skipped = taskWheel[skippedSlot];
            if (skipped == dest) {
                continue;
            }
            while (!skipped.isEmpty()) {
                var details = skipped.pollFirst();
                if (activeJob == null) {
                    continue;
                }
                var task = activeJob.tasks.get(details);
                if (task == null || task.value <= 0 || task.queueSlot != skippedSlot) {
                    continue;
                }
                task.queueSlot = newCursor;
                dest.addLast(details);
            }
        }
        wheelCursor = newCursor;
        duePriorityHeapDirty = true;
    }

    private void drainDuePriorityHeapToBucket(int destSlot) {
        if (duePriorityHeap.isEmpty()) {
            duePriorityHeapDirty = true;
            return;
        }
        var activeJob = this.job;
        var dest = taskWheel[destSlot];
        while (!duePriorityHeap.isEmpty()) {
            var details = duePriorityHeap.poll().details();
            if (activeJob == null) {
                continue;
            }
            var task = activeJob.tasks.get(details);
            if (task == null || task.value <= 0 || task.queueSlot != wheelCursor) {
                continue;
            }
            task.queueSlot = destSlot;
            dest.addLast(details);
        }
        duePriorityHeapDirty = true;
    }

    private void rebuildTaskWheel() {
        clearTaskWheel();
        var activeJob = this.job;
        if (activeJob == null) {
            return;
        }

        var entries = new ArrayList<>(activeJob.tasks.entrySet());
        entries.sort((left, right) -> CraftingTaskPriorities.compare(left.getKey(), right.getKey()));
        for (var entry : entries) {
            if (entry.getValue().value > 0) {
                scheduleRebuiltTask(activeJob, entry.getKey());
            }
        }
        queueRebuildNeeded = false;
    }

    private void scheduleRebuiltTask(TimeWheelJob activeJob, IPatternDetails details) {
        var missingKeys = materialReadiness.missing(details);
        if (missingKeys.isEmpty()) {
            scheduleTask(details, 0);
            return;
        }

        if (parkTaskForMissingInputs(details, missingKeys)) {
            scheduleParkedTask(activeJob, details);
        } else {
            scheduleTask(details, 0);
        }
    }

    private void scheduleParkedTask(TimeWheelJob activeJob, IPatternDetails details) {
        // Only unknown candidate definitions need a safety refresh. Fuzzy native inputs also have
        // stable candidate families, so enabling substitution does not re-enable periodic attempts.
        if (!CraftingMaterialReadiness.stableInputs(details)) {
            boolean singleTemplates = true;
            for (var input : details.getInputs()) {
                if (input.getPossibleInputs().length != 1) {
                    singleTemplates = false;
                    break;
                }
            }
            // Keep the previous deadline: exact-shaped custom inputs used 32t, alternatives 4t.
            rescheduleIfStillPending(activeJob, details,
                    singleTemplates ? PARKED_TASK_SAFETY_DELAY_TICKS : RETRY_DELAY_TICKS);
        }
    }

    private void clearTaskWheel() {
        materialReadiness.clear();
        for (var bucket : taskWheel) {
            bucket.clear();
        }
        duePriorityHeap.clear();
        duePriorityHeapDirty = true;
        queuedTaskCount = 0;
        var activeJob = this.job;
        if (activeJob != null) {
            for (var task : activeJob.tasks.values()) {
                task.queueSlot = -1;
            }
        }
        clearParkedTasks();
        preferredTask = null;
        queueRebuildNeeded = true;
    }

    private void scheduleTask(IPatternDetails details, int delayTicks) {
        var activeJob = this.job;
        if (activeJob == null) {
            return;
        }
        var task = activeJob.tasks.get(details);
        if (task == null || task.value <= 0 || task.queueSlot >= 0) {
            return;
        }
        int clampedDelay = Math.max(0, delayTicks);
        int slot = (wheelCursor + clampedDelay) & WHEEL_MASK;
        task.queueSlot = slot;
        queuedTaskCount++;
        if (clampedDelay == 0 && !activeJob.hasPrioritizedTasks && details == preferredTask) {
            taskWheel[slot].addFirst(details);
            return;
        }
        if (slot == wheelCursor && activeJob.hasPrioritizedTasks && !duePriorityHeapDirty) {
            duePriorityHeap.add(new PrioritizedEntry(details, ++prioritySeq));
            return;
        }
        taskWheel[slot].addLast(details);
    }

    private void unscheduleTask(IPatternDetails details) {
        var activeJob = this.job;
        if (activeJob == null) return;
        var task = activeJob.tasks.get(details);
        if (task == null || task.queueSlot < 0) return;
        task.queueSlot = -1;
        queuedTaskCount = Math.max(0, queuedTaskCount - 1);
    }

    private boolean parkTaskForMissingInputs(TimeWheelJob activeJob, IPatternDetails details) {
        if (!activeJob.tasks.containsKey(details)) {
            return false;
        }

        return parkTaskForMissingInputs(details, materialReadiness.missing(details));
    }

    private boolean parkTaskForMissingInputs(IPatternDetails details, Set<AEKey> missingKeys) {
        if (missingKeys.isEmpty()) {
            return false;
        }

        unparkTask(details);
        var taskKeys = new ArrayList<Object>(missingKeys.size());
        for (var key : missingKeys) {
            taskKeys.add(key != null ? key.getPrimaryKey() : null);
        }
        return tasksParkedByMissingKey.park(details, taskKeys);
    }

    private void unparkTask(IPatternDetails details) {
        tasksParkedByMissingKey.unpark(details);
    }

    private void clearParkedTasks() {
        tasksParkedByMissingKey.clear();
    }

    @Nullable
    private IPatternDetails pollDueTask(TimeWheelJob activeJob) {
        if (!activeJob.hasPrioritizedTasks) {
            if (preferredTask != null) {
                var prefTask = activeJob.tasks.get(preferredTask);
                if (prefTask == null || prefTask.value <= 0) {
                    clearTaskPreference(preferredTask);
                } else if (prefTask.queueSlot == wheelCursor) {
                    prefTask.queueSlot = -1;
                    queuedTaskCount = Math.max(0, queuedTaskCount - 1);
                    return preferredTask;
                }
            }
            var bucket = taskWheel[wheelCursor];
            while (!bucket.isEmpty()) {
                var details = bucket.pollFirst();
                var task = activeJob.tasks.get(details);
                if (task == null || task.value <= 0) {
                    if (task != null && task.queueSlot == wheelCursor) {
                        task.queueSlot = -1;
                        queuedTaskCount = Math.max(0, queuedTaskCount - 1);
                    }
                    clearTaskPreference(details);
                    continue;
                }
                if (task.queueSlot != wheelCursor) {
                    continue;
                }
                task.queueSlot = -1;
                queuedTaskCount = Math.max(0, queuedTaskCount - 1);
                return details;
            }
            return null;
        }

        // Prioritized / closed-loop job: O(log B) selection via lazy min-heap on current slot.
        if (duePriorityHeapDirty) {
            duePriorityHeap.clear();
            var bucket = taskWheel[wheelCursor];
            while (!bucket.isEmpty()) {
                var details = bucket.pollFirst();
                var task = activeJob.tasks.get(details);
                if (task == null || task.value <= 0) {
                    if (task != null && task.queueSlot == wheelCursor) {
                        task.queueSlot = -1;
                        queuedTaskCount = Math.max(0, queuedTaskCount - 1);
                    }
                    clearTaskPreference(details);
                    continue;
                }
                if (task.queueSlot == wheelCursor) {
                    duePriorityHeap.add(new PrioritizedEntry(details, ++prioritySeq));
                }
            }
            duePriorityHeapDirty = false;
        }

        while (!duePriorityHeap.isEmpty()) {
            var top = duePriorityHeap.peek();
            var task = activeJob.tasks.get(top.details());
            if (task == null || task.value <= 0 || task.queueSlot != wheelCursor) {
                duePriorityHeap.poll();
                if (task == null || task.value <= 0) {
                    clearTaskPreference(top.details());
                }
                continue;
            }
            break;
        }

        if (preferredTask != null) {
            var prefTask = activeJob.tasks.get(preferredTask);
            if (prefTask == null || prefTask.value <= 0) {
                clearTaskPreference(preferredTask);
            } else if (prefTask.queueSlot == wheelCursor
                    && (duePriorityHeap.isEmpty()
                            || CraftingTaskPriorities.compare(
                                    preferredTask, duePriorityHeap.peek().details()) <= 0)) {
                prefTask.queueSlot = -1;
                queuedTaskCount = Math.max(0, queuedTaskCount - 1);
                return preferredTask;
            }
        }

        var selected = duePriorityHeap.poll();
        if (selected == null) {
            return null;
        }
        var task = activeJob.tasks.get(selected.details());
        if (task != null) {
            task.queueSlot = -1;
            queuedTaskCount = Math.max(0, queuedTaskCount - 1);
        }
        return selected.details();
    }

    private void rescheduleIfStillPending(TimeWheelJob activeJob, IPatternDetails details, int delayTicks) {
        var task = activeJob.tasks.get(details);
        if (task != null && task.value > 0) {
            scheduleTask(details, delayTicks);
        }
    }

    private void preferTaskWhilePending(TimeWheelJob activeJob, IPatternDetails details) {
        if (preferredTask != null) return;
        // A loop member may be split into several execution tasks with the same member order and
        // seed consumer but different downstream output-credit routes. Pinning the first successful
        // split here lets it consume the whole shared bootstrap seed before its siblings run. The
        // downstream members can then return only one side of the seed cycle and the job deadlocks
        // (large jobs expose this while a one-copy job often does not). Closed-loop tasks already
        // carry an explicit dispatch order, so leave equal-order members in queue order and let the
        // time wheel rotate them fairly. Ordinary AE2 tasks retain task-major preference.
        if (details instanceof ISeedPreservingCraftingTask) return;
        var task = activeJob.tasks.get(details);
        if (task != null && task.value > 0) {
            preferredTask = details;
        }
    }

    private void clearTaskPreference(IPatternDetails details) {
        if (preferredTask == details) {
            preferredTask = null;
        }
    }

    private void rescheduleFailedTask(
            TimeWheelJob activeJob, IPatternDetails details, TaskProgress task, DispatchOutcome outcome) {
        if (outcome == DispatchOutcome.RETRY_MISSING_INPUT && parkTaskForMissingInputs(activeJob, details)) {
            scheduleParkedTask(activeJob, details);
            return;
        }

        unparkTask(details);
        int delay = outcome == DispatchOutcome.RETRY_SOON
                ? nextBusyBackoff(task)
                : retryDelayTicks(outcome);
        rescheduleIfStillPending(activeJob, details, delay);
    }

    private static int earliestBatchedWirelessDelay(
            Iterable<ICraftingProvider> candidates,
            IPatternDetails providerPattern) {
        int earliest = Integer.MAX_VALUE;
        for (var provider : candidates) {
            if (provider instanceof com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic logic) {
                int delay = logic.nextScheduledWirelessDelayTicks(providerPattern);
                if (delay > 0 && delay < earliest) {
                    earliest = delay;
                }
            }
        }
        return earliest == Integer.MAX_VALUE ? -1 : earliest;
    }

    private int nextBusyBackoff(TaskProgress task) {
        int current = task.busyBackoffTicks & 0xFF;
        int next = current <= 0 ? 1 : Math.min(MAX_BUSY_BACKOFF_TICKS, current << 1);
        task.busyBackoffTicks = (byte) next;
        if (next == MAX_BUSY_BACKOFF_TICKS) {
            int phaseShift = Integer.bitCount(task.cappedRetries++ >>> 1) & 1;
            next -= phaseShift;
        }
        // A provider that was busy last tick should still give the order first try when it is due.
        task.retryAt = schedulerTick + next;
        return next;
    }

    private static void resetBusyBackoff(@Nullable TaskProgress task) {
        if (task != null) {
            task.busyBackoffTicks = 0;
            task.retryAt = Long.MIN_VALUE;
            task.cappedRetries = 0;
        }
    }

    private void wakeBusyBackedOffTasksForOutput(TimeWheelJob activeJob, @Nullable AEKey what) {
        if (what == null || activeJob.tasksByOutputPrimary.isEmpty()) {
            return;
        }
        var producers = activeJob.tasksByOutputPrimary.get(what.getPrimaryKey());
        if (producers == null || producers.isEmpty()) {
            return;
        }
        for (int i = 0, size = producers.size(); i < size; i++) {
            var details = producers.get(i);
            var task = activeJob.tasks.get(details);
            if (task == null || task.value <= 0 || task.busyBackoffTicks <= 0) {
                continue;
            }
            resetBusyBackoff(task);
            if (task.queueSlot >= 0 && task.queueSlot != wheelCursor) {
                unscheduleTask(details);
                scheduleTask(details, 0);
            }
        }
    }

    private void runSuppressingRollbackWake(Runnable action) {
        boolean previous = suppressingRollbackWake;
        suppressingRollbackWake = true;
        try {
            action.run();
        } finally {
            suppressingRollbackWake = previous;
        }
    }

    @Nullable
    private TimeWheelInputExtractor.BulkResult bulkExtractSuppressed(
            IPatternDetails details,
            long budget,
            boolean allowSharedInputs,
            Level level,
            TimeWheelJob activeJob) {
        boolean previous = suppressingRollbackWake;
        suppressingRollbackWake = true;
        try {
            return TimeWheelInputExtractor.bulkExtract(
                    details, inventory, budget, allowSharedInputs, reservedSeedStock(details), level,
                    (visible, copies) -> activeJob.inputAllocator.allocate(details, visible, level, copies),
                    false);
        } finally {
            suppressingRollbackWake = previous;
        }
    }

    @Nullable
    private KeyCounter[] extractPatternInputsSuppressed(
            IPatternDetails details,
            appeng.crafting.inv.ICraftingInventory extractionInventory,
            Level level,
            KeyCounter expectedOutputs,
            KeyCounter expectedContainerItems,
            com.moakiee.ae2lt.crafting.timewheel.allocation.CraftingInputAllocation allocation) {
        boolean previous = suppressingRollbackWake;
        suppressingRollbackWake = true;
        try {
            return TimeWheelInputExtractor.extractPatternInputs(
                    details, extractionInventory, level, expectedOutputs, expectedContainerItems, allocation);
        } finally {
            suppressingRollbackWake = previous;
        }
    }

    private int retryDelayTicks(DispatchOutcome outcome) {
        return switch (outcome) {
            case RETRY_SOON -> 1;
            case RETRY_MISSING_INPUT, RETRY_NO_POWER, RETRY_LATER -> RETRY_DELAY_TICKS;
            case PUSHED -> 0;
        };
    }

    /**
     * Finishes the physical CPU's scheduling tick.
     *
     * <p>A pooled time-wheel CPU can visit this virtual CPU several times in one server tick:
     * first with a one-dispatch discovery allowance, then with larger productive quanta. Due
     * tasks must remain in the current bucket between those visits, otherwise a successful
     * discovery dispatch incorrectly limits the virtual CPU to one ordinary push per tick.</p>
     */
    void finishPhysicalSchedulingTick() {
        priorityWaits.clear();
        try {
            carryOverDueTasks();
            var activeJob = this.job;
            if (activeJob != null && !activeJob.softCancelling && !retainedFinalOutputs.isEmpty()) {
                flushUnusedRetainedFinalOutputs(activeJob);
            }
        } finally {
            physicalMaintenanceTick = Long.MIN_VALUE;
            if (physicalTickBatchOpen) {
                physicalTickBatchOpen = false;
                endStatusChangeBatch();
            }
        }
    }

    private void carryOverDueTasks() {
        int nextSlot = (wheelCursor + 1) & WHEEL_MASK;
        drainDuePriorityHeapToBucket(nextSlot);
        var bucket = taskWheel[wheelCursor];
        if (bucket.isEmpty()) {
            return;
        }

        var activeJob = this.job;
        var nextBucket = taskWheel[nextSlot];
        while (!bucket.isEmpty()) {
            var details = bucket.pollFirst();
            if (activeJob == null) {
                continue;
            }
            var task = activeJob.tasks.get(details);
            if (task == null || task.value <= 0 || task.queueSlot != wheelCursor) {
                continue;
            }
            task.queueSlot = nextSlot;
            nextBucket.addLast(details);
        }
    }

    private void wakeSchedulerForReturnedInput(AEKey what) {
        if (this.job == null || what == null) {
            return;
        }

        var tasksToWake = tasksParkedByMissingKey.wake(what.getPrimaryKey());
        if (tasksToWake.isEmpty()) {
            return;
        }

        ProviderOrderPriorities.pendingChanged(cpu.getGrid());
        for (var details : tasksToWake) {
            unparkTask(details);
            unscheduleTask(details);
            // Includes alternative items, same-id component variants and fluids. Insufficient
            // partial returns only update the dependency index, without attempting extraction.
            scheduleRebuiltTask(this.job, details);
        }
    }

    private void onInventoryChange(@Nullable AEKey what) {
        inventoryRevision++;
        materialReadiness.onInventoryChange(what);
        try {
            postChange(what);
        } finally {
            if (!suppressingRollbackWake) {
                // Real external returns and restored stock wake parked tasks; internal extract/reinject
                // rollbacks leave net inventory <= before and cannot satisfy previously missing inputs.
                wakeSchedulerForReturnedInput(what);
            }
        }
    }

    private void postChange(@Nullable AEKey what) {
        if (job != null) job.inputAllocator.onInventoryChange(what);
        if (what == null) {
            return;
        }

        if (batchingStatusChanges) {
            batchedStatusChanges.add(what);
            return;
        }

        lastModifiedOnTick = TickHandler.instance().getCurrentTick();
        for (var listener : listeners) {
            listener.accept(what);
        }
    }

    private void beginStatusChangeBatch() {
        batchingStatusChanges = true;
        batchedStatusChanges.clear();
    }

    private void endStatusChangeBatch() {
        batchingStatusChanges = false;
        if (batchedStatusChanges.isEmpty()) {
            return;
        }

        lastModifiedOnTick = TickHandler.instance().getCurrentTick();
        statusChangeScratch.clear();
        statusChangeScratch.addAll(batchedStatusChanges);
        batchedStatusChanges.clear();
        for (var key : statusChangeScratch) {
            for (var listener : listeners) {
                listener.accept(key);
            }
        }
        statusChangeScratch.clear();
    }

    private void postPatternOutputsChange(IPatternDetails details) {
        for (var output : details.getOutputs()) {
            postChange(output.what());
        }
    }

    private void notifyJobOwner(TimeWheelJob activeJob, CraftingJobStatusPacket.Status status) {
        this.lastModifiedOnTick = TickHandler.instance().getCurrentTick();
        var playerId = activeJob.playerId;
        if (playerId == null || cpu.getLevel() == null || cpu.getLevel().getServer() == null) {
            return;
        }

        var connectedPlayer = IPlayerRegistry.getConnected(cpu.getLevel().getServer(), playerId);
        if (connectedPlayer != null) {
            ClientboundPacket message = new CraftingJobStatusPacket(
                    activeJob.link.getCraftingID(),
                    activeJob.finalOutput.what(),
                    activeJob.finalOutput.amount(),
                    activeJob.remainingAmount,
                    status);
            connectedPlayer.connection.send(message);
        }
    }

    @SuppressWarnings("unchecked")
    private static ArrayDeque<IPatternDetails>[] createWheel() {
        var wheel = new ArrayDeque[WHEEL_SIZE];
        for (int i = 0; i < wheel.length; i++) {
            wheel[i] = new ArrayDeque<IPatternDetails>();
        }
        return wheel;
    }

    private static void addMaxItems(ElapsedTimeTracker tracker, long count, AEKeyType type) {
        ((ElapsedTimeTrackerAccessor) tracker).ae2lt$addMaxItems(count, type);
    }

    private static void decrementItems(ElapsedTimeTracker tracker, long count, AEKeyType type) {
        ((ElapsedTimeTrackerAccessor) tracker).ae2lt$decrementItems(count, type);
    }

    private static void clearScratchCounter(KeyCounter counter) {
        // Only zero the entries; keep the per-type submaps allocated. These counters are reused every
        // dispatch, so removeEmptySubmaps() would just churn allocations for no benefit.
        counter.clear();
    }

    private double patternPowerFor(IPatternDetails details, KeyCounter[] craftingContainer) {
        var cached = patternPowerCache.get(details);
        if (cached != null) {
            return cached;
        }
        double power = CraftingCpuHelper.calculatePatternPower(craftingContainer);
        patternPowerCache.put(details, power);
        return power;
    }

    private static long multiplySaturated(long left, long right) {
        if (left <= 0 || right <= 0) {
            return 0L;
        }
        if (left > Long.MAX_VALUE / right) {
            return Long.MAX_VALUE;
        }
        return left * right;
    }

    private static long addSaturated(long left, long right) {
        if (right <= 0) {
            return left;
        }
        if (left > Long.MAX_VALUE - right) {
            return Long.MAX_VALUE;
        }
        return left + right;
    }

    private enum DispatchOutcome {
        PUSHED,
        RETRY_SOON,
        RETRY_MISSING_INPUT,
        RETRY_NO_POWER,
        RETRY_LATER
    }

    /**
     * Result of one {@link #pushBulkForTask} visit. {@code retryDelayTicks} tells the scheduler
     * when to look at the task again: 0 = re-poll this tick (more copies may still fit), 1 =
     * provider contention, {@link #RETRY_DELAY_TICKS} = out of energy.
     */
    private record BulkPush(int dispatched, int retryDelayTicks) {
    }

    private record PrioritizedEntry(IPatternDetails details, long seq) {
    }

    private static final class TaskProgress {
        private long value;
        private int queueSlot = -1;
        private int ordinaryBulkCap = INITIAL_ORDINARY_BULK_CAP;
        private byte busyBackoffTicks;
        private long retryAt = Long.MIN_VALUE;
        private int cappedRetries;
    }

    private record WaitingExtract(long extracted, boolean removedKey) {
    }

    private static final class ReservedCraftingInventory
            implements appeng.crafting.inv.ICraftingInventory {
        private final appeng.crafting.inv.ICraftingInventory delegate;
        private final Map<AEKey, Long> reserved;

        private ReservedCraftingInventory(
                appeng.crafting.inv.ICraftingInventory delegate, Map<AEKey, Long> reserved) {
            this.delegate = delegate;
            this.reserved = reserved;
        }

        @Override
        public void insert(AEKey what, long amount, Actionable mode) {
            delegate.insert(what, amount, mode);
        }

        @Override
        public long extract(AEKey what, long amount, Actionable mode) {
            long held = delegate.extract(what, Long.MAX_VALUE, Actionable.SIMULATE);
            long available = Math.max(0L, held - reserved.getOrDefault(what, 0L));
            long requested = Math.min(Math.max(0L, amount), available);
            return requested > 0 ? delegate.extract(what, requested, mode) : 0L;
        }

        @Override
        public Iterable<AEKey> findFuzzyTemplates(AEKey input) {
            return delegate.findFuzzyTemplates(input);
        }
    }

    private static final class TimeWheelJob {
        private final CraftingLink link;
        private final ListCraftingInventory waitingFor;
        private final Set<AEKey> waitingKeys = new HashSet<>();
        private final KeyCounter pendingOutputs = new KeyCounter();
        private final Map<IPatternDetails, TaskProgress> tasks = new HashMap<>();
        private final Map<Object, List<IPatternDetails>> tasksByOutputPrimary = new HashMap<>();
        private boolean hasPrioritizedTasks;
        private final ExecutionInputAllocator inputAllocator = new ExecutionInputAllocator(
                tasks, task -> task.value, true, true,
                (pattern, slot) -> pattern instanceof ExecuteLoopPattern loop && loop.isInputSeedSlot(slot));
        private final SharedBatchSeedConsumerState sharedBatchSeedConsumers =
                new SharedBatchSeedConsumerState();
        private final ElapsedTimeTracker timeTracker;
        private GenericStack finalOutput;
        private long remainingAmount;
        @Nullable
        private Integer playerId;
        private int orderPriority;
        private boolean suspended;
        private boolean softCancelling;
        private boolean closedLoopJob;

        private TimeWheelJob(ICraftingPlan plan,
                             Consumer<AEKey> postCraftingDifference,
                             CraftingLink link,
                             @Nullable Integer playerId) {
            this(plan, postCraftingDifference, link, playerId, new ElapsedTimeTracker());
        }

        private TimeWheelJob(ICraftingPlan plan,
                             Consumer<AEKey> postCraftingDifference,
                             CraftingLink link,
                             @Nullable Integer playerId,
                             ElapsedTimeTracker timeTracker) {
            this.finalOutput = plan.finalOutput();
            this.remainingAmount = this.finalOutput.amount();
            this.waitingFor = new ListCraftingInventory(postCraftingDifference::accept);
            this.timeTracker = timeTracker;

            for (var entry : plan.emittedItems()) {
                insertWaitingFor(entry.getKey(), entry.getLongValue());
                addMaxItems(timeTracker, entry.getLongValue(), entry.getKey().getType());
            }
            // Keep the plan untouched. This CPU derives live allocation from original tasks,
            // rather than turning optional planner choices into permanent execution bindings.
            for (var entry : plan.patternTimes().entrySet()) {
                var source = ExecutionTaskInputs.unbound(entry.getKey());
                if (source instanceof ReusableSeedPattern) closedLoopJob = true;
                var expanded = source instanceof PatternFiringExpander expander
                        ? expander.expandPatternFirings(entry.getValue())
                        : Map.of(source, entry.getValue());
                for (var concrete : expanded.entrySet()) {
                    var pattern = ExecutionTaskInputs.unbound(concrete.getKey());
                    var task = tasks.computeIfAbsent(pattern, ignored -> new TaskProgress());
                    task.value = com.moakiee.thunderbolt.core.crafting.planner.Sat.add(
                            task.value, concrete.getValue());
                    addPendingOutputs(pattern, concrete.getValue());
                    for (var output : concrete.getKey().getOutputs()) {
                    var amount = multiplySaturated(
                            multiplySaturated(output.amount(), concrete.getValue()),
                            output.what().getAmountPerUnit());
                    addMaxItems(timeTracker, amount, output.what().getType());
                    }
                }
            }
            this.link = link;
            this.playerId = playerId;
            rebuildTaskIndices();
        }

        @Nullable
        private static TimeWheelJob readFromNBT(CompoundTag data,
                                                HolderLookup.Provider registries,
                                                Consumer<AEKey> postCraftingDifference,
                                                TimeWheelCraftingCPU cpu) {
            var finalOutput = GenericStack.readTag(registries, data.getCompound(NBT_FINAL_OUTPUT));
            if (finalOutput == null) {
                return null;
            }

            var link = new CraftingLink(data.getCompound(NBT_LINK), cpu);
            var emptyPlan = new TimeWheelPlan(finalOutput);
            var job = new TimeWheelJob(
                    emptyPlan,
                    postCraftingDifference,
                    link,
                    data.contains(NBT_PLAYER_ID, Tag.TAG_INT) ? data.getInt(NBT_PLAYER_ID) : null,
                    new ElapsedTimeTracker(data.getCompound(NBT_TIME_TRACKER)));
            job.remainingAmount = data.getLong(NBT_REMAINING_AMOUNT);
            job.orderPriority = data.contains(OrderPriority.TAG, Tag.TAG_INT)
                    ? data.getInt(OrderPriority.TAG) : job.playerId != null ? OrderPriority.MANUAL : 0;
            job.suspended = data.getBoolean(NBT_SUSPENDED);
            job.softCancelling = data.getBoolean(NBT_SOFT_CANCELLING);
            job.closedLoopJob = data.getBoolean(NBT_CLOSED_LOOP_JOB) || job.softCancelling;
            job.sharedBatchSeedConsumers.readFromNBT(data);
            job.waitingFor.readFromNBT(data.getList(NBT_WAITING_FOR, Tag.TAG_COMPOUND), registries);
            job.rebuildWaitingKeys();
            job.tasks.clear();
            job.pendingOutputs.clear();
            job.readTasks(data.getList(NBT_TASKS, Tag.TAG_COMPOUND), registries, cpu.getLevel());
            job.rebuildPendingOutputs();
            job.rebuildTaskIndices();
            if (!job.closedLoopJob) {
                // Saves from before the closedLoopJob tag lack the flag for running loop jobs;
                // loop tasks only ever come from a closed-loop macro, so infer it from them.
                for (var details : job.tasks.keySet()) {
                    if (details instanceof ExecuteLoopPattern) {
                        job.closedLoopJob = true;
                        break;
                    }
                }
            }
            return job;
        }

        private void readTasks(ListTag tasksTag, HolderLookup.Provider registries, @Nullable Level level) {
            if (level == null) {
                return;
            }

            for (int i = 0; i < tasksTag.size(); i++) {
                var item = tasksTag.getCompound(i);
                var pattern = AEItemKey.fromTag(registries, item);
                if (pattern == null) {
                    continue;
                }
                IPatternDetails details = PatternDetailsHelper.decodePattern(pattern, level);
                var remaining = item.getLong(NBT_CRAFTING_PROGRESS);
                if (details != null && remaining > 0) {
                    var inputSeed = readCounter(
                            item.getList(NBT_INPUT_SEED, Tag.TAG_COMPOUND), registries);
                    var initialSeed = readCounter(
                            item.getList(NBT_INITIAL_SEED, Tag.TAG_COMPOUND), registries);
                    var outputSeed = readCounter(
                            item.getList(NBT_OUTPUT_SEED, Tag.TAG_COMPOUND), registries);
                    var consumerId = item.hasUUID(NBT_SEED_CONSUMER)
                            ? item.getUUID(NBT_SEED_CONSUMER) : null;
                    var outputCredits = readSeedCredits(
                            item.getList(NBT_OUTPUT_SEED_CREDITS, Tag.TAG_COMPOUND), registries);
                    var sharedOutputCredits = readSeedCredits(
                            item.getList(
                                    NBT_SHARED_OUTPUT_SEED_CREDITS, Tag.TAG_COMPOUND),
                            registries);
                    boolean hasRoutedCreditTags = item.contains(
                            NBT_OUTPUT_SEED_CREDITS, Tag.TAG_LIST)
                            || item.contains(NBT_SHARED_OUTPUT_SEED_CREDITS, Tag.TAG_LIST);
                    if (consumerId == null && details instanceof ISeedPreservingCraftingTask seeded) {
                        consumerId = seeded.reusableSeedGroupId();
                    }
                    if (!hasRoutedCreditTags && outputCredits.isEmpty()
                            && consumerId != null && !outputSeed.isEmpty()) {
                        outputCredits = Map.of(consumerId, outputSeed);
                    }
                    if (consumerId != null
                            && (!inputSeed.isEmpty() || !initialSeed.isEmpty()
                                    || !outputCredits.isEmpty()
                                    || !sharedOutputCredits.isEmpty())
                            && details instanceof ISeedPreservingCraftingTask) {
                        details = new ExecuteLoopPattern(
                                details, consumerId, initialSeed, inputSeed,
                                outputCredits, sharedOutputCredits);
                    }
                    // Validate legacy slot metadata, then merge its remaining copies back into
                    // the original task. The execution allocator is rebuilt from live quantities.
                    details = ExecutionTaskInputs.unbound(PlannedInputPattern.readFromTag(details, item, registries));
                    var task = tasks.computeIfAbsent(details, ignored -> new TaskProgress());
                    task.value = com.moakiee.thunderbolt.core.crafting.planner.Sat.add(
                            task.value, remaining);
                }
            }
        }

        private void rebuildPendingOutputs() {
            pendingOutputs.clear();
            for (var entry : tasks.entrySet()) {
                addPendingOutputs(entry.getKey(), entry.getValue().value);
            }
        }

        private void rebuildWaitingKeys() {
            waitingKeys.clear();
            for (var entry : waitingFor.list) {
                if (entry.getLongValue() > 0) {
                    waitingKeys.add(entry.getKey());
                }
            }
        }

        private void addManualWaiting(KeyCounter missing) {
            for (var entry : missing) {
                if (entry.getKey() != null && entry.getLongValue() > 0) {
                    insertWaitingFor(entry.getKey(), entry.getLongValue());
                    addMaxItems(timeTracker, entry.getLongValue(), entry.getKey().getType());
                }
            }
        }

        private boolean insertWaitingFor(AEKey what, long amount) {
            if (amount <= 0) {
                return false;
            }

            boolean wasAbsent = waitingFor.list.get(what) <= 0;
            waitingFor.insert(what, amount, Actionable.MODULATE);
            boolean added = wasAbsent && waitingFor.list.get(what) > 0;
            if (added) {
                waitingKeys.add(what);
            }
            return added;
        }

        private WaitingExtract extractWaitingFor(AEKey what, long amount) {
            if (amount <= 0) {
                return new WaitingExtract(0L, false);
            }

            long before = waitingFor.list.get(what);
            long extracted = waitingFor.extract(what, amount, Actionable.MODULATE);
            boolean removed = before > 0 && waitingFor.list.get(what) <= 0;
            if (removed) {
                waitingKeys.remove(what);
            }
            return new WaitingExtract(extracted, removed);
        }

        private boolean clearWaitingFor() {
            boolean changed = !waitingKeys.isEmpty();
            waitingFor.clear();
            waitingKeys.clear();
            return changed;
        }

        private void addPendingOutputs(IPatternDetails details, long copies) {
            if (copies <= 0) {
                return;
            }
            for (var output : details.getOutputs()) {
                pendingOutputs.add(output.what(), multiplySaturated(output.amount(), copies));
            }
        }

        private void removePendingOutputs(IPatternDetails details, long copies) {
            if (copies <= 0) {
                return;
            }
            for (var output : details.getOutputs()) {
                long amount = multiplySaturated(output.amount(), copies);
                long current = pendingOutputs.get(output.what());
                if (current <= amount) {
                    pendingOutputs.remove(output.what());
                } else {
                    pendingOutputs.remove(output.what(), amount);
                }
            }
        }

        private CompoundTag writeToNBT(HolderLookup.Provider registries) {
            var data = new CompoundTag();

            var linkData = new CompoundTag();
            link.writeToNBT(linkData);
            data.put(NBT_LINK, linkData);

            data.put(NBT_FINAL_OUTPUT, GenericStack.writeTag(registries, finalOutput));
            data.put(NBT_WAITING_FOR, waitingFor.writeToNBT(registries));
            data.put(NBT_TIME_TRACKER, timeTracker.writeToNBT());

            var list = new ListTag();
            for (var entry : tasks.entrySet()) {
                var definition = entry.getKey() instanceof CraftingTaskPersistenceDefinition persistent
                        ? persistent.craftingTaskPersistenceDefinition()
                        : entry.getKey().getDefinition();
                var item = definition.toTag(registries);
                item.putLong(NBT_CRAFTING_PROGRESS, entry.getValue().value);
                if (entry.getKey() instanceof PlannedInputPattern planned) {
                    planned.writeToTag(item, registries);
                }
                if (entry.getKey() instanceof ExecuteLoopPattern loopPattern) {
                    item.putUUID(NBT_SEED_CONSUMER, loopPattern.seedConsumerId());
                    var initialSeed = loopPattern.initialSeed();
                    var inputSeed = loopPattern.inputSeed();
                    var outputSeed = loopPattern.outputSeed();
                    var outputCredits = loopPattern.outputSeedCredits();
                    var sharedOutputCredits = loopPattern.sharedOutputSeedCredits();
                    if (!initialSeed.isEmpty()) {
                        item.put(NBT_INITIAL_SEED, writeCounter(initialSeed, registries));
                    }
                    if (!inputSeed.isEmpty()) {
                        item.put(NBT_INPUT_SEED, writeCounter(inputSeed, registries));
                    }
                    if (!outputSeed.isEmpty()) {
                        item.put(NBT_OUTPUT_SEED, writeCounter(outputSeed, registries));
                    }
                    if (!outputCredits.isEmpty()) {
                        item.put(NBT_OUTPUT_SEED_CREDITS,
                                writeSeedCredits(outputCredits, registries));
                    }
                    if (!sharedOutputCredits.isEmpty()) {
                        item.put(NBT_SHARED_OUTPUT_SEED_CREDITS,
                                writeSeedCredits(sharedOutputCredits, registries));
                    }
                }
                list.add(item);
            }
            data.put(NBT_TASKS, list);

            data.putLong(NBT_REMAINING_AMOUNT, remainingAmount);
            if (playerId != null) {
                data.putInt(NBT_PLAYER_ID, playerId);
            }
            data.putInt(OrderPriority.TAG, orderPriority);
            data.putBoolean(NBT_SUSPENDED, suspended);
            data.putBoolean(NBT_SOFT_CANCELLING, softCancelling);
            data.putBoolean(NBT_CLOSED_LOOP_JOB, closedLoopJob);
            sharedBatchSeedConsumers.writeToNBT(data);
            return data;
        }

        private void increaseInitialSeedLoans(Map<UUID, Integer> multipliers) {
            var expanded = new HashMap<IPatternDetails, TaskProgress>();
            for (var entry : tasks.entrySet()) {
                var pattern = entry.getKey();
                if (pattern instanceof ExecuteLoopPattern loop) {
                    pattern = loop.withInitialSeedMultiplier(
                            multipliers.getOrDefault(loop.reusableSeedGroupId(), 1));
                }
                var task = expanded.computeIfAbsent(pattern, ignored -> new TaskProgress());
                task.value = Sat.add(task.value, entry.getValue().value);
            }
            tasks.clear();
            tasks.putAll(expanded);
            rebuildTaskIndices();
        }

        private void rebuildTaskIndices() {
            hasPrioritizedTasks = false;
            tasksByOutputPrimary.clear();
            for (var details : tasks.keySet()) {
                if (details instanceof IPrioritizedCraftingTask) {
                    hasPrioritizedTasks = true;
                }
                for (var output : details.getOutputs()) {
                    var key = output.what();
                    if (key == null) continue;
                    var list = tasksByOutputPrimary.computeIfAbsent(
                            key.getPrimaryKey(), ignored -> new ArrayList<>(2));
                    if (!list.contains(details)) {
                        list.add(details);
                    }
                }
            }
        }

        private List<ExecuteLoopPattern> loopPatterns() {
            var result = new ArrayList<ExecuteLoopPattern>();
            for (var details : tasks.keySet()) {
                if (details instanceof ExecuteLoopPattern loop) result.add(loop);
            }
            return List.copyOf(result);
        }
    }

    private record TimeWheelPlan(GenericStack finalOutput) implements ICraftingPlan {
        @Override
        public long bytes() {
            return 0;
        }

        @Override
        public boolean simulation() {
            return false;
        }

        @Override
        public boolean multiplePaths() {
            return false;
        }

        @Override
        public KeyCounter usedItems() {
            return new KeyCounter();
        }

        @Override
        public KeyCounter emittedItems() {
            return new KeyCounter();
        }

        @Override
        public KeyCounter missingItems() {
            return new KeyCounter();
        }

        @Override
        public Map<IPatternDetails, Long> patternTimes() {
            return Map.of();
        }
    }

    private record UsedItemsOverridePlan(ICraftingPlan delegate, KeyCounter usedItems)
            implements ICraftingPlan {
        @Override public GenericStack finalOutput() { return delegate.finalOutput(); }
        @Override public long bytes() { return delegate.bytes(); }
        @Override public boolean simulation() { return delegate.simulation(); }
        @Override public boolean multiplePaths() { return delegate.multiplePaths(); }
        @Override public KeyCounter emittedItems() { return delegate.emittedItems(); }
        @Override public KeyCounter missingItems() { return delegate.missingItems(); }
        @Override public Map<IPatternDetails, Long> patternTimes() { return delegate.patternTimes(); }
    }

    private final class JobContext implements TimeWheelJobContext {
        private final TimeWheelJob owner;

        private JobContext(TimeWheelJob owner) {
            this.owner = owner;
        }

        @Override
        public UUID craftingJobId() {
            return owner.link.getCraftingID();
        }

        @Override
        public ICraftingCPU cpu() {
            return cpu;
        }

        @Override
        public @Nullable IGrid grid() {
            return cpu.getGrid();
        }

        @Override
        public @Nullable Level level() {
            return cpu.getLevel();
        }

        @Override
        public @Nullable GenericStack finalOutput() {
            return owner.finalOutput;
        }
    }

    private final class SingleTaskBatchJobView implements DeferredCraftingProvider.Job, BatchTaskHandle, Iterator<BatchTaskHandle> {
        private TimeWheelJob activeJob;
        private IPatternDetails details;
        private boolean consumed;

        @Override
        public DeferredCraftingProvider.OutputSink deferredOutputSink() {
            return Ae2LtTimeWheelCraftingCpuLogic.this.deferredOutputSink();
        }

        private SingleTaskBatchJobView bind(TimeWheelJob activeJob, IPatternDetails details) {
            this.activeJob = activeJob;
            this.details = details;
            this.consumed = false;
            return this;
        }

        @Override
        public Iterator<BatchTaskHandle> taskIterator() {
            consumed = false;
            return this;
        }

        @Override
        public Level level() {
            return cpu.getLevel();
        }

        @Override
        public boolean hasNext() {
            var task = activeJob.tasks.get(details);
            return !consumed && task != null && task.value > 0;
        }

        @Override
        public BatchTaskHandle next() {
            if (!hasNext()) {
                throw new java.util.NoSuchElementException();
            }
            consumed = true;
            return this;
        }

        @Override
        public void remove() {
            removeTask(activeJob, details);
            postPatternOutputsChange(details);
        }

        @Override
        public IPatternDetails details() {
            return details;
        }

        @Override
        public long getValue() {
            var task = activeJob.tasks.get(details);
            return task != null ? task.value : 0L;
        }

        @Override
        public void setValue(long value) {
            setTaskValue(activeJob, details, value);
        }

        @Override
        public ListCraftingInventory waitingFor() {
            return activeJob.waitingFor;
        }

        @Override
        public UUID craftingId() {
            return activeJob.link.getCraftingID();
        }

        @Override
        public void insertWaitingFor(AEKey what, long amount) {
            Ae2LtTimeWheelCraftingCpuLogic.this.insertWaitingFor(activeJob, what, amount);
        }

        @Override
        public void addContainerMaxItems(long count, AEKeyType type) {
            addMaxItems(activeJob.timeTracker, count, type);
        }
    }

    private static long saturatingAdd(long left, long right) {
        if (right <= 0L) return left;
        if (left > Long.MAX_VALUE - right) return Long.MAX_VALUE;
        return left + right;
    }
}
