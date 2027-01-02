package com.moakiee.ae2lt.logic.provider;

import com.moakiee.ae2lt.crafting.runtime.BatchProviderSettings;
import com.moakiee.ae2lt.crafting.runtime.api.ScheduledCraftingProvider;
import com.moakiee.ae2lt.logic.compat.AdvancedAECompat;
import com.moakiee.ae2lt.logic.energy.AppFluxHelper;
import com.moakiee.ae2lt.logic.wireless.WirelessConnectionRange;

import com.moakiee.ae2lt.logic.batch.SubmissionHistory;
import com.moakiee.ae2lt.logic.batch.BatchSnapshots;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.util.LazyOptional;

import appeng.api.config.Actionable;
import appeng.api.config.LockCraftingMode;
import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.ticking.IGridTickable;
import appeng.api.networking.ticking.TickRateModulation;
import appeng.api.networking.ticking.TickingRequest;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.upgrades.IUpgradeableObject;
import appeng.capabilities.Capabilities;
import appeng.helpers.patternprovider.PatternProviderLogic;
import appeng.helpers.patternprovider.PatternProviderReturnInventory;
import appeng.helpers.patternprovider.PatternProviderTarget;
import appeng.me.helpers.MachineSource;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.filter.IAEItemFilter;

import com.moakiee.ae2lt.blockentity.ExtendedPatternProviderCapacity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.BlockingMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode;
import com.moakiee.ae2lt.logic.energy.PowerCostUtil;
import com.moakiee.ae2lt.logic.ResourceIngressPolicy;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyAPI;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyDistributor;
import com.moakiee.ae2lt.logic.provider.WirelessOverflowQueue.Bucket;
import com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor;

import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.ae2lt.api.lightning.batch.LightningBatchProvider;

/**
 * Extended pattern-provider logic that adds a wireless dispatch path.
 * <p>
 * In {@link ProviderMode#NORMAL} every call delegates to the vanilla
 * {@link PatternProviderLogic} implementation (incl. ticker, sendList, etc.).
 * <p>
 * In {@link ProviderMode#WIRELESS} the {@link #pushPattern} override performs
 * either round-robin single-target dispatch or even distribution across the
 * host's wireless connection list.
 */
public class OverloadedPatternProviderLogic extends PatternProviderLogic
        implements IBatchCraftingProvider, LightningBatchProvider, ScheduledCraftingProvider {

    private OverloadedReturnInventoryController returnInventory;

    private final OverloadedPatternProviderBlockEntity overloadedHost;
    private final OverloadedEjectController ejectController;
    private final IManagedGridNode gridNode;
    private final IActionSource wirelessSource;
    private final OverloadedProviderStorageController storage;

    /** Shared NORMAL-mode distributor (32-slot adaptive wheel + cap listeners). */
    private final WirelessEnergyDistributor wirelessDistributor;
    /**
     * Target snapshot exposed to the distributor. Rebuilt in lockstep with
     * {@link #validConnectionsCache}. {@link #validTargetsVersion} bumps on
     * every replacement so the distributor's per-target caches refresh
     * exactly when the validated connection set changes.
     */
    private List<WirelessEnergyAPI.Target> validTargetsCache = List.of();
    private int validTargetsVersion;

    private final OverloadedReturnPolicy returnPolicy =
            new OverloadedReturnPolicy();

    // ---- wireless dispatch state ------------------------------------------------

    private static final int OVERFLOW_FLUSH_BUDGET = 64;

    /** Owns wireless scheduling, target retries and overflow deadlines. */
    private final ProviderWirelessDispatch wirelessDispatch =
            new ProviderWirelessDispatch(this::alertGridTick, this::saveChanges);
    private final WirelessOverflowQueue wirelessOverflow =
            wirelessDispatch.overflow();
    private final WirelessOverflowPersistence wirelessOverflowPersistence =
            new WirelessOverflowPersistence();
    private final AdaptiveBatchStatePersistence adaptiveBatchStatePersistence =
            new AdaptiveBatchStatePersistence();

    // ---- push timing wheel + ready queue ----------------------------------------

    /** Ordinary one-copy dispatch also stays O(1) in configured target count. */
    private static final int SINGLE_PUSH_TARGET_ATTEMPTS = 2;

    @Nullable
    private ProviderTarget pendingLocalDirectionalOverflowTarget;
    @Nullable
    private PendingLocalDirectionalOverflow pendingLocalDirectionalOverflowLoad;

    private record PendingLocalDirectionalOverflow(
            Direction pushDirection, RoutedPatternOverflow overflow) {
    }

    /** Discovers and schedules stable adjacent physical targets. */
    private final ProviderNormalDispatch normalDispatch =
            new ProviderNormalDispatch();

    // ---- adaptive batch dispatch -------------------------------------------------

    private static final ProviderWirelessDispatch.BatchAttemptResult BATCH_SOFT_FAIL =
            new ProviderWirelessDispatch.BatchAttemptResult(
                    0L, 0, false, false,
                    ProviderTarget.BaselineStatus.NONE,
                    WirelessPushOutcome.SOFT_FAIL);

    private static final ProviderWirelessDispatch.BatchAttemptResult BATCH_HARD_FAIL =
            new ProviderWirelessDispatch.BatchAttemptResult(
                    0L, 0, false, false,
                    ProviderTarget.BaselineStatus.NONE,
                    WirelessPushOutcome.HARD_FAIL);

    private boolean pendingAdaptiveBatchSave;

    /** Current provider-owned decoded patterns and their stable scheduling handles. */
    private final OverloadedProviderPatternCatalog patternCatalog =
            new OverloadedProviderPatternCatalog();
    private final SubmissionHistory<BatchRequest, BatchSubmission> externalBatchSubmissions = new SubmissionHistory<>(1024);

    // ---- auto-return ------------------------------------------------------------

    private final OverloadedAutoReturnController autoReturn;

    /** AE2 grid tick range for the overloaded provider's custom scheduler. */
    private static final int GRID_TICK_MIN = 1;
    private static final int GRID_TICK_MAX = 20;

    private final RefillRetrySchedule localRefillSchedule = new RefillRetrySchedule();
    private final RefillRetrySchedule directionalRefillSchedule = new RefillRetrySchedule();

    /** Cached list of valid wireless connections (shared by energy + auto-return). */
    private List<WirelessConnection> validConnectionsCache = List.of();
    private Set<WirelessConnection> validConnectionSet = Set.of();

    /** Next periodic connection check, staggered by provider position. */
    private long nextConnectionCheck = -1;

    /** External host changes force the next wireless lookup to rebuild the cache immediately. */
    private boolean connectionsDirty = true;

    /** Prevents double execution when both BlockEntityTicker and AE2 Grid Ticker fire in the same tick. */
    private long lastEnergyTickGameTime = -1;

    // ---- eject mode state --------------------------------------------------------

    /** Cached result of induction card check; invalidated on state/upgrade change. */
    private boolean cachedInductionCardInstalled;
    private boolean inductionCardCacheDirty = true;

    // ---- construction -----------------------------------------------------------

    public OverloadedPatternProviderLogic(IManagedGridNode mainNode,
                                          OverloadedPatternProviderBlockEntity host,
                                          int patternInventorySize) {
        super(mainNode, host, Math.min(patternInventorySize, 36));
        mainNode.addService(IGridTickable.class, new Ticker());
        this.overloadedHost = host;
        this.ejectController = new OverloadedEjectController(host);
        this.gridNode = mainNode;
        this.wirelessSource = new MachineSource(mainNode::getNode);
        this.wirelessDistributor = new WirelessEnergyDistributor(new DistributorHost());
        this.storage = new OverloadedProviderStorageController(
                host, (PatternProviderLogicAccessor) this, patternInventorySize);
        initializeInventories(patternInventorySize);
        this.autoReturn = new OverloadedAutoReturnController(
                new AutoReturnEnvironment());
    }

    /** Only the client mirror can change size. Server inventories keep their contents and storage. */
    public boolean syncClientPatternPages(int pages) {
        int capacity = ExtendedPatternProviderCapacity.slotsForPages(pages);
        if (!isClientSide() || capacity == getTotalCapacity()) {
            return false;
        }
        initializeInventories(capacity);
        return true;
    }

    private void initializeInventories(int capacity) {
        var accessor = (PatternProviderLogicAccessor) this;
        IAEItemFilter patternFilter = new IAEItemFilter() {
            @Override
            public boolean allowInsert(appeng.api.inventories.InternalInventory inv, int slot, ItemStack stack) {
                return PatternDetailsHelper.isEncodedPattern(stack);
            }
        };

        if (accessor.getPatternInventory().size() != capacity) {
            accessor.setPatternInventory(new AppEngInternalInventory(this, capacity));
        }
        accessor.getPatternInventory().setFilter(patternFilter);

        ReturnSlotFilter returnFilter = (slot, key) -> {
            var filter = getOrBuildOutputFilter();
            return !filter.isEmpty() && filter.matches(key);
        };

        this.returnInventory = new OverloadedReturnInventoryController(
                capacity, this::onReturnInventoryChanged, returnFilter);
        this.returnInventory.setOnlineSupplier(() -> ResourceIngressPolicy.isOnline(overloadedHost, gridNode));
        accessor.setReturnInv(returnInventory.full());
    }

    private void onReturnInventoryChanged() {
        // The stack has already changed. Preserve the caller's receipt and still
        // try to mark the host dirty if a grid callback fails.
        try {
            gridNode.ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Cannot alert grid after return inventory change: %s", failure);
        }
        try {
            overloadedHost.saveChanges();
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Cannot mark return inventory dirty: %s", failure);
        }
    }

    protected OverloadedPatternProviderBlockEntity getOverloadedHost() {
        return overloadedHost;
    }

    protected IManagedGridNode getGridNode() {
        return gridNode;
    }

    protected IActionSource getActionSource() {
        return wirelessSource;
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability) {
        // AE2 asks the logic before Forge attachments. Let the attached insert-only
        // inventory serve both the generic capability and AE2's item/fluid adapters.
        if (capability == Capabilities.GENERIC_INTERNAL_INV) {
            return LazyOptional.empty();
        }
        return super.getCapability(capability);
    }

    @Override
    public PatternProviderReturnInventory getReturnInv() {
        return returnInventory.pageView();
    }

    public PatternProviderReturnInventory getInternalReturnInv() {
        return returnInventory.full();
    }

    /**
     * Cap {@code amount} to what the grid can afford for an external EJECT-mode
     * insert. Returns 0 when the grid is unavailable or out of power.
     */
    public long maxAffordableExternalReturn(AEKey what, long amount) {
        return PowerCostUtil.maxAffordable(gridNode.getGrid(), what, amount);
    }

    /** Drain the AE corresponding to {@code amount} of {@code what} for an external EJECT-mode insert. */
    public void consumeExternalReturnPower(AEKey what, long amount) {
        PowerCostUtil.consume(gridNode.getGrid(), what, amount);
    }

    @Override
    public void resetCraftingLock() {
        super.resetCraftingLock();
        returnPolicy.clearUnlockRule();
    }

    // ---- page management --------------------------------------------------------

    public int getCurrentPage() {
        return returnInventory.currentPage();
    }

    public int getTotalPages() {
        return returnInventory.totalPages();
    }

    public void setCurrentPage(int page) {
        returnInventory.setCurrentPage(page);
    }

    /** Refresh the visible nine-slot return page from the complete buffer. */
    public void syncReturnPageViewFromFull() {
        returnInventory.copyFullToPage();
    }

    @Override
    public void updatePatterns() {
        wirelessDispatch.patternsChanged();
        normalDispatch.patternsChanged();
        var accessor = (PatternProviderLogicAccessor) this;
        var patterns = accessor.getPatterns();
        var patternInputs = accessor.getPatternInputs();
        var inventory = accessor.getPatternInventory();

        var level = overloadedHost.getLevel();
        patternCatalog.rebuild(inventory, level, patterns, patternInputs);
        finishPendingAdaptiveBatchStateLoad();
        returnPolicy.patternsChanged();
        if (overloadedHost.vacuum != null) overloadedHost.vacuum.wake();
        refreshEjectRegistrations();

        ICraftingProvider.requestUpdate(accessor.getMainNode());
        alertGridTick();
    }

    @Override
    public List<IPatternDetails> getAvailablePatterns() {
        return ((PatternProviderLogicAccessor) this).getPatterns();
    }

    // ---- pushPattern override ---------------------------------------------------

    @Override
    public boolean pushPattern(IPatternDetails patternDetails, KeyCounter[] inputHolder) {
        // Always try to flush wireless overflow (handles mode-switching edge case)
        if (!wirelessOverflow.isEmpty()) {
            flushWirelessSends();
        }

        if (overloadedHost.getProviderMode() == ProviderMode.NORMAL) {
            if (hasLocalDirectionalOverflow()) {
                flushLocalDirectionalOverflow();
                if (hasLocalDirectionalOverflow()) {
                    return false;
                }
            }
            if (!AdvancedAECompat.isDirectional(patternDetails)
                    && overloadedHost.getBlockingMode() == BlockingMode.SAME_PATTERN) {
                return pushNormalBatch(
                        patternDetails,
                        inputHolder,
                        1L,
                        PatternInputAcceptance.VANILLA_SINGLE_COPY) == 0L;
            }
            double cost = PowerCostUtil.totalCost(inputHolder);
            var grid = gridNode.getGrid();
            if (!PowerCostUtil.canAfford(grid, cost)) {
                return false;
            }
            boolean result;
            if (AdvancedAECompat.isDirectional(patternDetails)) {
                result = pushPatternDirectionally(patternDetails, inputHolder);
            } else {
                if (overloadedHost.getLevel() instanceof ServerLevel serverLevel) {
                    prepareNormalTargetsForDispatch(serverLevel, patternDetails);
                }
                if (((PatternProviderLogicAccessor) this).getSendList().isEmpty()) localRefillSchedule.reset();
                result = super.pushPattern(patternDetails, inputHolder);
                if (!result) {
                    return tryOrderedNormal(patternDetails, inputHolder, cost);
                }
                syncPendingUnlockRule(patternDetails);
                if (overloadedHost.getReturnMode() == ReturnMode.AUTO
                        && overloadedHost.getLevel() instanceof ServerLevel level) {
                    // AE2 may clear sendDirection immediately after a complete push.
                    for (var direction : activeNormalTargetDirections()) {
                        autoReturn.dispatched(level, normalDispatch.target(
                                level, overloadedHost.getBlockPos(), direction));
                    }
                }
            }
            if (result) {
                commitAcceptedPush(
                        List.of(),
                        () -> {},
                        () -> PowerCostUtil.consumeRaw(grid, cost),
                        this::alertGridTick,
                        1L);
            }
            return result;
        }
        return wirelessPushPattern(patternDetails, inputHolder);
    }

    /**
     * Vanilla owns NORMAL-mode target selection, so clean every currently
     * eligible adjacent target before handing the actual single-copy dispatch
     * back to it. There are at most six such targets, and ProviderTarget keeps
     * the cleanup to one scan per target and server tick.
     */
    private void prepareNormalTargetsForDispatch(
            ServerLevel level, IPatternDetails pattern) {
        if (overloadedHost.getReturnMode() != ReturnMode.AUTO) {
            return;
        }
        var patternHandle = patternCatalog.resolve(pattern);
        if (patternHandle == null) {
            return;
        }
        for (var direction : activeNormalTargetDirections()) {
            var target = normalDispatch.target(
                    level, overloadedHost.getBlockPos(), direction);
            if (!target.canAccept(level, pattern, wirelessSource)
                    || isTargetBlocked(target, level, patternHandle)) {
                continue;
            }
            autoReturn.beforeDispatch(level, target);
        }
    }

    @Override
    public long getBatchCapacity(IPatternDetails details) {
        if (isBusy()) {
            return 0L;
        }
        return canUseAdaptiveBatch(details) ? Long.MAX_VALUE : 1L;
    }

    @Override
    public BatchCapability inspect(BatchRequest request) {
        var rejection = validateExternalRequest(request);
        if (rejection != RejectionReason.NONE) return BatchCapability.rejected(rejection);
        var details = patternCatalog.resolve(request.processingId());
        if (details == null || !canUseAdaptiveBatch(details)) {
            return BatchCapability.rejected(RejectionReason.UNSUPPORTED_PROCESSING);
        }
        long capacity = BatchSnapshots.safeCapacity(java.util.Arrays.asList(details.getOutputs()), getBatchCapacity(details));
        if (capacity <= 0L) return BatchCapability.rejected(RejectionReason.PROVIDER_BUSY);
        long accepted = Math.min(request.requestedAmount(), capacity);
        return new BatchCapability(API_VERSION, CAPABILITY_ID, accepted, capacity, 2, RejectionReason.NONE);
    }

    @Override
    public BatchSubmission submit(BatchRequest request) {
        var reason = validateExternalRequest(request);
        if (reason != RejectionReason.NONE) return BatchSubmission.rejected(request.requestedAmount(), reason, false);
        if (externalBatchSubmissions.conflicts(request.nonce(), request)) {
            reason = RejectionReason.INVALID_REQUEST;
            return BatchSubmission.rejected(request.requestedAmount(), reason, false);
        }
        return externalBatchSubmissions.execute(request.nonce(), request, () -> dispatchExternal(request),
                result -> result.acceptedAmount() == 0L && result.retryable());
    }

    private BatchSubmission dispatchExternal(BatchRequest request) {
        var capability = inspect(request);
        if (capability.acceptedAmount() <= 0L) {
            return BatchSubmission.rejected(request.requestedAmount(), capability.rejectionReason(),
                    capability.rejectionReason() == RejectionReason.PROVIDER_BUSY);
        }
        var pattern = patternCatalog.resolve(request.processingId());
        if (pattern == null) {
            return BatchSubmission.rejected(request.requestedAmount(), RejectionReason.UNSUPPORTED_PROCESSING, false);
        }
        var outputs = List.copyOf(java.util.Arrays.asList(pattern.getOutputs()));
        long offered = BatchSnapshots.safeCapacity(outputs, capability.acceptedAmount());
        var inputs = request.inputsPerCraft().stream().map(slot -> {
            var counter = new KeyCounter();
            for (var stack : slot) counter.add(stack.what(), stack.amount());
            return counter;
        }).toArray(KeyCounter[]::new);
        long leftover = pushBatch(pattern, inputs, offered);
        if (leftover < 0L || leftover > offered) {
            throw new IllegalStateException("Provider returned an invalid remainder");
        }
        long accepted = offered - leftover;
        long unaccepted = request.requestedAmount() - accepted;
        var status = accepted == 0L ? SubmissionStatus.REJECTED
                : unaccepted == 0L ? SubmissionStatus.ACCEPTED : SubmissionStatus.PARTIAL;
        return new BatchSubmission(status, accepted, BatchSnapshots.multiply(outputs, accepted),
                unaccepted, accepted == 0L, accepted == 0L ? RejectionReason.NO_CAPACITY : RejectionReason.NONE);
    }

    private RejectionReason validateExternalRequest(BatchRequest request) {
        if (request.apiVersion() != API_VERSION) return RejectionReason.VERSION_MISMATCH;
        if (!CAPABILITY_ID.equals(request.targetCapabilityId())) return RejectionReason.CAPABILITY_MISMATCH;
        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel serverLevel)
                || !serverLevel.getServer().isSameThread()) return RejectionReason.NOT_SERVER_THREAD;
        return RejectionReason.NONE;
    }

    @Override
    public long pushBatch(
            IPatternDetails details, KeyCounter[] oneCopyTemplate, long maxCraft) {
        if (maxCraft <= 0L) {
            return 0L;
        }
        if (oneCopyTemplate == null) {
            return maxCraft;
        }
        if (!canUseAdaptiveBatch(details)) {
            return pushPattern(details, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
        }

        // A bucket from a previous partial aggregate owns its inputs already.
        // Try it once before selecting any target for new CPU-owned work.
        if (!wirelessOverflow.isEmpty()) {
            flushWirelessSends();
        }

        return overloadedHost.getProviderMode() == ProviderMode.WIRELESS
                ? pushWirelessBatch(details, oneCopyTemplate, maxCraft)
                : pushNormalBatch(
                        details,
                        oneCopyTemplate,
                        maxCraft,
                        PatternInputAcceptance.COMPLETE_BATCH);
    }

    /** Monotonically incremented whenever any overloaded provider toggles its adaptive batch switch. */
    public static long adaptiveBatchToggleEpoch() {
        return BatchProviderSettings.observedToggles();
    }

    /** Compatibility hook for callers that cannot identify the affected grid. */
    public static void notifyAdaptiveBatchToggled() {
        BatchProviderSettings.changedWithoutGrid();
    }

    private boolean canUseAdaptiveBatch(IPatternDetails details) {
        return overloadedHost.isAdaptiveBatchEnabled()
                && details != null
                && details.supportsPushInputsToExternalInventory()
                && !AdvancedAECompat.isDirectional(details);
    }

    private long pushNormalBatch(
            IPatternDetails pattern,
            KeyCounter[] oneCopyTemplate,
            long maxCraft,
            PatternInputAcceptance inputAcceptance) {
        var accessor = (PatternProviderLogicAccessor) this;
        var patternHandle = patternCatalog.resolve(pattern);
        if (hasLocalDirectionalOverflow()
                || !accessor.getSendList().isEmpty()
                || !gridNode.isActive()
                || patternHandle == null
                || getCraftingLockedReason() != LockCraftingMode.NONE) {
            return maxCraft;
        }

        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return maxCraft;
        }

        var targetList = activeNormalTargetDirections();
        if (targetList.isEmpty()) {
            return maxCraft;
        }

        // Keep the dispatch order and remember which targets had room for part of one copy.
        var partialFits = new LinkedHashMap<ProviderTarget, Boolean>();
        for (var pushDirection : normalDispatch.dispatchOrder(targetList)) {
            var target = normalDispatch.target(serverLevel, overloadedHost.getBlockPos(), pushDirection);
            if (target.canAccept(serverLevel, pattern, wirelessSource)) {
                partialFits.put(target, false);
            }
        }
        if (partialFits.isEmpty()) {
            return maxCraft;
        }

        double oneCopyCost = PowerCostUtil.totalCost(oneCopyTemplate);
        var plannedOneCopy = AE2NativeMachineAdapter.planOneCopy(pattern, oneCopyTemplate);
        try {
            return normalDispatch.dispatchBatch(
                    partialFits.keySet(),
                    maxCraft,
                    (target, share) -> {
                        try {
                            if (isTargetBlocked(target, serverLevel, patternHandle)) {
                                return new ProviderNormalDispatch.BatchAttemptResult(
                                        0L, false, false);
                            }
                            autoReturn.beforeDispatch(serverLevel, target);
                        } catch (RuntimeException | LinkageError failure) {
                            appeng.core.AELog.warn(
                                    "[ae2lt] Normal batch pre-flight failed before touching target %s: %s",
                                    target.pos(), failure);
                            return new ProviderNormalDispatch.BatchAttemptResult(
                                    0L, true, true);
                        }
                        var ramp = dispatchNormalBatchRamp(
                                serverLevel,
                                target,
                                pattern,
                                patternHandle,
                                oneCopyTemplate,
                                plannedOneCopy,
                                share,
                                oneCopyCost,
                                inputAcceptance);
                        if (ramp.ownedCopies() <= 0L) {
                            if (ramp.partialUnderOneCopy()) partialFits.replace(target, true);
                            return new ProviderNormalDispatch.BatchAttemptResult(
                                    0L, ramp.globalAbort(), false);
                        }

                        finishNormalDispatch(serverLevel, target);
                        return new ProviderNormalDispatch.BatchAttemptResult(
                                ramp.ownedCopies(),
                                ramp.globalAbort(),
                                !accessor.getSendList().isEmpty());
                    },
                    plannedOneCopy == null ? null : target -> {
                        if (trySingleCopyFallback(serverLevel, target, pattern, patternHandle,
                                plannedOneCopy, oneCopyCost, partialFits.get(target))
                                == SingleCopyFallbackOutcome.REJECTED) {
                            return false;
                        }
                        finishNormalDispatch(serverLevel, target);
                        return true;
                    });
        } finally {
            flushPendingAdaptiveBatchSave();
        }
    }

    private void finishNormalDispatch(ServerLevel level, ProviderTarget target) {
        var accessor = (PatternProviderLogicAccessor) this;
        var pending = accessor.getSendList();
        if (!pending.isEmpty()) {
            localRefillSchedule.reset();
            accessor.setSendDirection(target.boundFace().getOpposite());
        }
        try {
            autoReturn.dispatched(level, target);
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Auto-return notification failed after normal dispatch: %s", failure);
        }
        if (!pending.isEmpty()) {
            try {
                // The first remainder was already tried. Later inputs may still be ready this tick.
                if (pending.size() > 1) accessor.invokeSendStacksOut();
                // A single remainder was already attempted by the committing adapter.
                else localRefillSchedule.progress(level.getGameTime());
            } catch (RuntimeException | LinkageError failure) {
                appeng.core.AELog.warn("[ae2lt] Overflow flush failed after normal dispatch: %s", failure);
            }
        }
        try {
            alertGridTick();
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Grid alert failed after normal dispatch: %s", failure);
        }
    }

    private boolean tryOrderedNormal(IPatternDetails pattern, KeyCounter[] inputs, double cost) {
        var accessor = (PatternProviderLogicAccessor) this;
        if (inputs.length < 2 || !pattern.supportsPushInputsToExternalInventory()
                || !accessor.getSendList().isEmpty() || !gridNode.isActive()
                || getCraftingLockedReason() != LockCraftingMode.NONE
                || !(overloadedHost.getLevel() instanceof ServerLevel level)) {
            return false;
        }
        var patternHandle = patternCatalog.resolve(pattern);
        if (patternHandle == null) return false;
        var planned = AE2NativeMachineAdapter.planOneCopy(pattern, inputs);
        for (var direction : activeNormalTargetDirections()) {
            var target = normalDispatch.target(level, overloadedHost.getBlockPos(), direction);
            if (trySingleCopyFallback(level, target, pattern, patternHandle, planned, cost, false)
                    != SingleCopyFallbackOutcome.REJECTED) {
                finishNormalDispatch(level, target);
                return true;
            }
        }
        return false;
    }

    private enum SingleCopyFallbackOutcome {
        REJECTED,
        ACCEPTED,
        ACCEPTED_DEBIT_FAILED
    }

    /** Called only after a failed dispatch, outside the adaptive capacity probes. */
    private SingleCopyFallbackOutcome trySingleCopyFallback(
            ServerLevel level, ProviderTarget target, IPatternDetails pattern, IPatternDetails patternHandle,
            @Nullable AE2NativeMachineAdapter.PlannedInputs planned, double cost, boolean partialUnderOneCopy) {
        if (planned == null || planned.isEmpty()) return SingleCopyFallbackOutcome.REJECTED;
        boolean singleInput = planned.keys().length == 1;
        if (singleInput && !partialUnderOneCopy) return SingleCopyFallbackOutcome.REJECTED;
        var storageTarget = target.resolveOrderedStorageTarget(level, wirelessSource);
        if (storageTarget == null || isTargetBlocked(target, level, patternHandle)) {
            return SingleCopyFallbackOutcome.REJECTED;
        }
        var grid = gridNode.getGrid();
        if (!PowerCostUtil.canAfford(grid, cost)) {
            return SingleCopyFallbackOutcome.REJECTED;
        }
        var result = singleInput
                ? AE2NativeMachineAdapter.pushPartialSingleInput(storageTarget, planned)
                : AE2NativeMachineAdapter.pushOrderedCopy(
                        storageTarget, planned, ((PatternProviderLogicAccessor) this).getPatternInputs());
        if (result.acceptedCopies() == 0) return SingleCopyFallbackOutcome.REJECTED;
        boolean debitOk = commitAcceptedInputs(
                level, target, pattern, patternHandle,
                result.overflow(), true, grid, cost, 1L);
        return debitOk
                ? SingleCopyFallbackOutcome.ACCEPTED
                : SingleCopyFallbackOutcome.ACCEPTED_DEBIT_FAILED;
    }

    private long pushWirelessBatch(
            IPatternDetails pattern,
            KeyCounter[] oneCopyTemplate,
            long maxCraft) {
        wirelessOverflow.refreshBackpressure();
        var patternHandle = patternCatalog.resolve(pattern);
        if (wirelessOverflow.isBackpressured()
                || !gridNode.isActive()
                || patternHandle == null
                || getCraftingLockedReason() != LockCraftingMode.NONE) {
            return maxCraft;
        }

        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel providerLevel)) {
            return maxCraft;
        }
        var server = providerLevel.getServer();
        long gameTick = providerLevel.getGameTime();
        var budget = wirelessDispatch.budget();
        budget.begin(server);
        try {
            if (budget.exhaustedBurst()) {
                return maxCraft;
            }
            var valid = getOrRefreshValidConnections(providerLevel, gameTick);
            if (valid.isEmpty()) {
                return maxCraft;
            }

            var dispatchMode = overloadedHost.getWirelessDispatchMode();
            boolean fastMode = overloadedHost.getWirelessSpeedMode()
                    == OverloadedPatternProviderBlockEntity.WirelessSpeedMode.FAST;
            wirelessDispatch.prepare(valid, gameTick, fastMode);

            var returns = returnInventory;
            returns.beginReturnBatch();
            long remaining;
            try {
                remaining = pushWirelessBatchTargets(
                        pattern, patternHandle, oneCopyTemplate, maxCraft,
                        server, gameTick, fastMode, dispatchMode);
            } finally {
                returns.endReturnBatch();
            }
            if (remaining < maxCraft) alertGridTick();
            return remaining;
        } finally {
            budget.finish();
            flushPendingAdaptiveBatchSave();
        }
    }

    private long pushWirelessBatchTargets(
            IPatternDetails pattern,
            IPatternDetails patternHandle,
            KeyCounter[] oneCopyTemplate,
            long maxCraft,
            MinecraftServer server,
            long gameTick,
            boolean fastMode,
            WirelessDispatchMode dispatchMode) {
        var attempt = new WirelessBatchAttempt(pattern, patternHandle, oneCopyTemplate, server);
        return wirelessDispatch.dispatchBatch(
                dispatchMode,
                patternHandle,
                maxCraft,
                gameTick,
                fastMode,
                overloadedHost.isAdaptiveBatchEnabled()
                        ? overloadedHost.getMachineParallelism() : 1,
                attempt,
                connection -> isConnectionAlive(connection, server),
                connection -> connectionsDirty = true,
                connection -> {
                    var targetLevel = server.getLevel(connection.dimension());
                    return targetLevel != null && connection.hasUnboundedInputCapacity(targetLevel, oneCopyTemplate);
                });
    }

    /**
     * Returns the relative ticks until the earliest sleeping wireless target for {@code pattern}
     * becomes ready, or {@code -1} when not in wireless even-distribution mode or unknown.
     */
    @Override
    public int nextScheduledWirelessDelayTicks(IPatternDetails pattern) {
        if (overloadedHost.getProviderMode() != OverloadedPatternProviderBlockEntity.ProviderMode.WIRELESS
                || overloadedHost.getWirelessDispatchMode() != WirelessDispatchMode.EVEN_DISTRIBUTION) {
            return -1;
        }
        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel providerLevel)) {
            return -1;
        }
        var patternHandle = patternCatalog.resolve(pattern);
        if (patternHandle == null) {
            return -1;
        }
        long now = providerLevel.getGameTime();
        long wakeTick = wirelessDispatch.nextFairWakeTick(patternHandle, now);
        if (wakeTick == Long.MIN_VALUE) {
            return -1;
        }
        return (int) Math.max(1L, Math.min(wakeTick - now, Integer.MAX_VALUE));
    }

    /**
     * One instance per dispatch, including reentrant dispatches. The scheduler
     * visits connections serially and pushPatternStep uses both callbacks
     * synchronously, so they can share the current target for the whole step.
     */
    private final class WirelessBatchAttempt implements ProviderWirelessDispatch.BatchAttempt,
            BooleanSupplier, IntFunction<ProviderTarget.BatchChunk> {
        private final IPatternDetails pattern;
        private final IPatternDetails patternHandle;
        private final KeyCounter[] oneCopyTemplate;
        private final MinecraftServer server;
        private final double oneCopyCost;
        @Nullable
        private final AE2NativeMachineAdapter.PlannedInputs plannedOneCopy;

        private WirelessConnection target;
        private ServerLevel level;
        private boolean unbounded;

        WirelessBatchAttempt(IPatternDetails pattern, IPatternDetails patternHandle,
                KeyCounter[] oneCopyTemplate, MinecraftServer server) {
            this.pattern = pattern;
            this.patternHandle = patternHandle;
            this.oneCopyTemplate = oneCopyTemplate;
            this.server = server;
            this.oneCopyCost = PowerCostUtil.totalCost(oneCopyTemplate);
            this.plannedOneCopy = AE2NativeMachineAdapter.planOneCopy(pattern, oneCopyTemplate);
        }

        private ProviderTarget.BatchStepResult dispatchWirelessBatchStep(
                long maxCraft, boolean batchSupported, boolean preserveBatchHistoryOnRejection) {
            try {
                return target.pushPatternStep(
                        patternHandle,
                        Math.min(maxCraft, target.batchCopyLimit(level)),
                        level.getGameTime(),
                        batchSupported,
                        preserveBatchHistoryOnRejection,
                        unbounded,
                        this,
                        this);
            } finally {
                recordAdaptiveBatchStateDirty(target);
            }
        }

        @Override
        public ProviderWirelessDispatch.BatchAttemptResult push(
                WirelessConnection conn, long maxCraft, boolean exploratoryAttempt,
                boolean preserveBatchHistoryOnRejection) {
            if (wirelessOverflow.contains(conn)) {
                return BATCH_SOFT_FAIL;
            }
            var targetLevel = server.getLevel(conn.dimension());
            boolean batchSupported;
            try {
                if (targetLevel == null || conn.resolveBlockEntity(targetLevel) == null
                        || !conn.canAccept(targetLevel, pattern, wirelessSource)) {
                    return BATCH_HARD_FAIL;
                }
                target = conn;
                level = targetLevel;
                if (getAsBoolean()) {
                    return BATCH_SOFT_FAIL;
                }
                autoReturn.beforeDispatch(targetLevel, conn);
                batchSupported = conn.supportsBatch(targetLevel, pattern);
                unbounded = conn.hasUnboundedInputCapacity(targetLevel, oneCopyTemplate);
            } catch (RuntimeException | LinkageError failure) {
                appeng.core.AELog.warn(
                        "[ae2lt] Wireless batch pre-flight failed before touching target %s: %s",
                        conn.pos(), failure);
                return new ProviderWirelessDispatch.BatchAttemptResult(
                        0L, 0, false, false,
                        ProviderTarget.BaselineStatus.NONE,
                        WirelessPushOutcome.GLOBAL_ABORT);
            }
            var step = dispatchWirelessBatchStep(maxCraft, batchSupported, preserveBatchHistoryOnRejection);
            if (step.ownedCopies() <= 0L) {
                if (!step.globalAbort() && step.attemptedCopies() > 0) {
                    var fallback = trySingleCopyFallback(targetLevel, conn, pattern, patternHandle,
                            plannedOneCopy, oneCopyCost, step.partialUnderOneCopy());
                    if (fallback != SingleCopyFallbackOutcome.REJECTED) {
                        notifyAutoReturnDispatchedSafely(targetLevel, conn);
                        return new ProviderWirelessDispatch.BatchAttemptResult(
                                1L, step.attemptedCopies(), false, step.requestLimited(),
                                ProviderTarget.BaselineStatus.NONE,
                                fallback == SingleCopyFallbackOutcome.ACCEPTED_DEBIT_FAILED
                                        ? WirelessPushOutcome.GLOBAL_ABORT
                                        : WirelessPushOutcome.SUCCESS);
                    }
                }
                return new ProviderWirelessDispatch.BatchAttemptResult(
                        0L,
                        step.attemptedCopies(),
                        false,
                        step.requestLimited(),
                        step.baselineStatus(),
                        step.globalAbort()
                                ? WirelessPushOutcome.GLOBAL_ABORT
                                : WirelessPushOutcome.SOFT_FAIL);
            }

            notifyAutoReturnDispatchedSafely(targetLevel, conn);
            return new ProviderWirelessDispatch.BatchAttemptResult(
                    step.ownedCopies(),
                    step.attemptedCopies(),
                    step.acceptedFullChunk(),
                    step.requestLimited(),
                    step.baselineStatus(),
                    step.globalAbort()
                            ? WirelessPushOutcome.GLOBAL_ABORT
                            : WirelessPushOutcome.SUCCESS);
        }

        @Override
        public boolean getAsBoolean() {
            return isTargetBlocked(target, level, patternHandle);
        }

        @Override
        public ProviderTarget.BatchChunk apply(int copies) {
            return pushBatchChunk(level, target, pattern, patternHandle, oneCopyTemplate,
                    plannedOneCopy, copies, unbounded, false, oneCopyCost,
                    PatternInputAcceptance.COMPLETE_BATCH);
        }
    }

    private boolean isTargetBlocked(
            ProviderTarget target,
            ServerLevel level,
            IPatternDetails pattern) {
        boolean craftingLocked = getCraftingLockedReason() != LockCraftingMode.NONE;
        boolean blockingEnabled = isBlocking();
        return target.isBlocked(
                level,
                wirelessSource,
                pattern,
                craftingLocked,
                blockingEnabled,
                overloadedHost.getBlockingMode() == BlockingMode.SAME_PATTERN,
                ((PatternProviderLogicAccessor) this).getPatternInputs());
    }

    private ProviderTarget.BatchDispatchResult dispatchNormalBatchRamp(
            ServerLevel level,
            ProviderTarget target,
            IPatternDetails pattern,
            IPatternDetails patternHandle,
            KeyCounter[] oneCopyTemplate,
            @Nullable AE2NativeMachineAdapter.PlannedInputs plannedOneCopy,
            long maxCraft,
            double oneCopyCost,
            PatternInputAcceptance inputAcceptance) {
        boolean batchSupported = target.supportsBatch(level, pattern);
        boolean unbounded = target.hasUnboundedInputCapacity(level, oneCopyTemplate);
        boolean singleInputDirect = batchSupported
                && !unbounded
                && inputAcceptance == PatternInputAcceptance.COMPLETE_BATCH
                && plannedOneCopy != null
                && plannedOneCopy.keys().length == 1
                && target.resolveAdapter(level) == AE2NativeMachineAdapter.INSTANCE;
        long targetMaxCraft = Math.min(maxCraft, target.batchCopyLimit(level));
        try {
            return target.pushPattern(
                    patternHandle,
                    targetMaxCraft,
                    level.getGameTime(),
                    batchSupported,
                    unbounded,
                    singleInputDirect,
                    () -> isTargetBlocked(target, level, patternHandle),
                    copies -> pushBatchChunk(
                            level,
                            target,
                            pattern,
                            patternHandle,
                            oneCopyTemplate,
                            plannedOneCopy,
                            copies,
                            unbounded,
                            singleInputDirect,
                            oneCopyCost,
                            inputAcceptance));
        } finally {
            recordAdaptiveBatchStateDirty(target);
        }
    }

    private void recordAdaptiveBatchStateDirty(ProviderTarget target) {
        if (target.consumeAdaptiveBatchHistoryDirty()) {
            pendingAdaptiveBatchSave = true;
        }
    }

    private void flushPendingAdaptiveBatchSave() {
        if (pendingAdaptiveBatchSave) {
            pendingAdaptiveBatchSave = false;
            saveChanges();
        }
    }

    private ProviderTarget.BatchChunk pushBatchChunk(
            ServerLevel level,
            ProviderTarget target,
            IPatternDetails pattern,
            IPatternDetails patternHandle,
            KeyCounter[] oneCopyTemplate,
            @Nullable AE2NativeMachineAdapter.PlannedInputs plannedOneCopy,
            int copies,
            boolean unbounded,
            boolean allowSingleInputPartialFit,
            double oneCopyCost,
            PatternInputAcceptance inputAcceptance) {
        if (copies <= 0) {
            return ProviderTarget.BatchChunk.REJECTED;
        }

        var grid = gridNode.getGrid();
        try {
            if (unbounded || allowSingleInputPartialFit) {
                copies = PowerCostUtil.maxAffordableCopies(grid, oneCopyCost, copies);
                if (copies <= 0) return ProviderTarget.BatchChunk.GLOBAL_ABORT;
            }
            double requestedCost = oneCopyCost * copies;
            if (!Double.isFinite(requestedCost)
                    || !PowerCostUtil.canAfford(grid, requestedCost)) {
                return ProviderTarget.BatchChunk.GLOBAL_ABORT;
            }
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Energy simulation failed before pushing batch chunk: %s", failure);
            return ProviderTarget.BatchChunk.GLOBAL_ABORT;
        }

        var result = target.pushCopies(
                level, pattern, oneCopyTemplate, plannedOneCopy, copies,
                inputAcceptance,
                allowSingleInputPartialFit,
                ((PatternProviderLogicAccessor) this).getPatternInputs(),
                wirelessSource);
        long ownedCopies = Math.min(copies, Math.max(0, result.acceptedCopies()));
        if (ownedCopies <= 0L) {
            return ProviderTarget.BatchChunk.rejected(
                    result.maxFitHint(), result.partialUnderOneCopy());
        }

        boolean debitOk = commitAcceptedInputs(
                level, target, pattern, patternHandle,
                result.overflow(), true, grid, oneCopyCost * ownedCopies, ownedCopies);
        if (!debitOk) {
            return new ProviderTarget.BatchChunk(
                    ownedCopies, false, true, ProviderTarget.BatchChunk.UNKNOWN_HINT, false);
        }
        return ProviderTarget.BatchChunk.fromPushResult(
                copies, result, allowSingleInputPartialFit);
    }

    private boolean commitAcceptedInputs(
            @Nullable ServerLevel level,
            ProviderTarget target,
            @Nullable IPatternDetails pattern,
            @Nullable IPatternDetails patternHandle,
            List<GenericStack> overflow,
            boolean forceWirelessFallback,
            @Nullable IGrid grid,
            double debitCost,
            long ownedCopies) {
        return commitAcceptedPush(
                overflow,
                () -> storeAcceptedOverflow(target, pattern, overflow, forceWirelessFallback),
                () -> PowerCostUtil.consumeRaw(grid, debitCost),
                () -> notifyAcceptedBatch(level, target, pattern, patternHandle, !overflow.isEmpty()),
                ownedCopies);
    }

    static boolean commitAcceptedPush(
            List<?> overflow,
            Runnable retainOverflow,
            Runnable consumeEnergy,
            Runnable notifyAccepted,
            long ownedCopies) {
        if (overflow != null && !overflow.isEmpty()) {
            retainOverflow.run();
        }
        boolean debitSucceeded = true;
        try {
            consumeEnergy.run();
        } catch (RuntimeException | LinkageError failure) {
            debitSucceeded = false;
            appeng.core.AELog.warn(
                    "[ae2lt] Energy debit failed after accepting %d copies; retaining overflow and receipt: %s",
                    ownedCopies, failure);
        }
        try {
            notifyAccepted.run();
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn(
                    "[ae2lt] Post-acceptance notification failed after accepting %d copies; retaining receipt: %s",
                    ownedCopies, failure);
        }
        return debitSucceeded;
    }

    private void storeAcceptedOverflow(
            ProviderTarget target,
            @Nullable IPatternDetails pattern,
            List<GenericStack> overflow,
            boolean forceWirelessFallback) {
        if (overflow.isEmpty()) return;
        if (target instanceof WirelessConnection connection) {
            // Aggregated amounts do not satisfy the compact bucket's
            // one-copy shape invariant, so retain the exact list.
            wirelessOverflow.store(
                    connection, pattern, overflow, forceWirelessFallback, currentGameTick());
        } else {
            var accessor = (PatternProviderLogicAccessor) this;
            for (var stack : overflow) {
                accessor.invokeAddToSendList(stack.what(), stack.amount());
            }
        }
    }

    private void notifyAcceptedBatch(
            @Nullable ServerLevel level,
            ProviderTarget target,
            @Nullable IPatternDetails pattern,
            @Nullable IPatternDetails patternHandle,
            boolean hasOverflow) {
        if (pattern != null) {
            try {
                ((PatternProviderLogicAccessor) this).invokeOnPushPatternSuccess(pattern);
            } catch (RuntimeException | LinkageError failure) {
                appeng.core.AELog.warn("[ae2lt] Push-success callback failed after acceptance: %s", failure);
            }
            if (returnPolicy != null) {
                try {
                    syncPendingUnlockRule(pattern);
                } catch (RuntimeException | LinkageError failure) {
                    appeng.core.AELog.warn("[ae2lt] Unlock rule sync failed after acceptance: %s", failure);
                }
            }
        }
        if (level != null && patternHandle != null) {
            try {
                target.markPatternDispatched(level, patternHandle);
            } catch (RuntimeException | LinkageError failure) {
                appeng.core.AELog.warn("[ae2lt] Target dispatch mark failed after acceptance: %s", failure);
            }
        }
        if (hasOverflow && target instanceof WirelessConnection) {
            try {
                alertGridTick();
            } catch (RuntimeException | LinkageError failure) {
                appeng.core.AELog.warn("[ae2lt] Grid alert failed after retaining wireless overflow: %s", failure);
            }
            try {
                saveChanges();
            } catch (RuntimeException | LinkageError failure) {
                appeng.core.AELog.warn("[ae2lt] Save changes failed after retaining wireless overflow: %s", failure);
            }
        }
    }

    private void notifyAutoReturnDispatchedSafely(ServerLevel level, ProviderTarget target) {
        try {
            autoReturn.dispatched(level, target);
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Auto-return notification failed after dispatch: %s", failure);
        }
    }

    private boolean wirelessPushPattern(IPatternDetails pattern, KeyCounter[] inputs) {
        wirelessOverflow.refreshBackpressure();
        var patternHandle = patternCatalog.resolve(pattern);
        if (wirelessOverflow.isBackpressured()) return false;
        if (!gridNode.isActive()) return false;
        if (patternHandle == null) return false;
        if (getCraftingLockedReason() != LockCraftingMode.NONE) return false;

        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel sl)) return false;
        var server = sl.getServer();
        var dispatchMode = overloadedHost.getWirelessDispatchMode();

        var valid = getOrRefreshValidConnections(sl, sl.getGameTime());
        if (valid.isEmpty()) return false;

        // Power availability is a grid-wide condition. Do not scan and penalize
        // individual machines when no target could possibly accept the job.
        double cost = PowerCostUtil.totalCost(inputs);
        var grid = gridNode.getGrid();
        if (!PowerCostUtil.canAfford(grid, cost)) return false;

        long gameTick = sl.getGameTime();
        boolean fastMode = overloadedHost.getWirelessSpeedMode()
                == OverloadedPatternProviderBlockEntity.WirelessSpeedMode.FAST;

        wirelessDispatch.prepare(valid, gameTick, fastMode);

        return wirelessDispatch.dispatchSingleCopy(
                dispatchMode,
                patternHandle,
                gameTick,
                fastMode,
                SINGLE_PUSH_TARGET_ATTEMPTS,
                connection -> tryPushToConnection(
                        pattern,
                        patternHandle,
                        inputs,
                        connection,
                        server),
                connection -> isConnectionAlive(connection, server),
                connection -> connectionsDirty = true);
    }

    private static boolean isConnectionAlive(WirelessConnection conn,
                                             net.minecraft.server.MinecraftServer server) {
        var level = server.getLevel(conn.dimension());
        return level != null && conn.isAlive(level);
    }

    private WirelessPushOutcome tryPushToConnection(
            IPatternDetails pattern,
            IPatternDetails patternHandle,
            KeyCounter[] inputs,
            WirelessConnection conn,
            net.minecraft.server.MinecraftServer server) {
        if (wirelessOverflow.contains(conn)) return WirelessPushOutcome.SOFT_FAIL;
        if (AdvancedAECompat.isDirectional(pattern)) {
            return tryPushToConnectionDirectionally(
                    pattern, patternHandle, inputs, conn, server);
        }

        var targetLevel = server.getLevel(conn.dimension());
        if (targetLevel == null) return WirelessPushOutcome.HARD_FAIL;

        if (!conn.canAccept(targetLevel, pattern, wirelessSource)) {
            return WirelessPushOutcome.HARD_FAIL;
        }

        double cost = PowerCostUtil.totalCost(inputs);
        var grid = gridNode.getGrid();
        if (!PowerCostUtil.canAfford(grid, cost)) {
            return WirelessPushOutcome.GLOBAL_ABORT;
        }

        if (isTargetBlocked(conn, targetLevel, patternHandle)) {
            return WirelessPushOutcome.SOFT_FAIL;
        }
        autoReturn.beforeDispatch(targetLevel, conn);
        var result = conn.pushCopies(
                targetLevel, pattern, inputs, 1,
                PatternInputAcceptance.VANILLA_SINGLE_COPY,
                ((PatternProviderLogicAccessor) this).getPatternInputs(),
                wirelessSource);
        if (result.acceptedCopies() == 0) {
            if (inputs.length < 2 || trySingleCopyFallback(targetLevel, conn, pattern, patternHandle,
                    AE2NativeMachineAdapter.planOneCopy(pattern, inputs), cost, false)
                    == SingleCopyFallbackOutcome.REJECTED) {
                return WirelessPushOutcome.SOFT_FAIL;
            }
        } else {
            commitAcceptedInputs(
                    targetLevel, conn, pattern, patternHandle,
                    result.overflow(), false, grid, cost, 1L);
        }
        notifyAutoReturnDispatchedSafely(targetLevel, conn);
        try {
            alertGridTick();
        } catch (RuntimeException | LinkageError failure) {
            appeng.core.AELog.warn("[ae2lt] Grid alert failed after wireless single push: %s", failure);
        }
        return WirelessPushOutcome.SUCCESS;
    }

    // ---- AdvancedAE directional push (NORMAL mode) --------------------------------

    /**
     * Push a directional AdvancedAE pattern through adjacent machines in NORMAL mode.
     * Each input key is routed to the target-machine face specified by the pattern's
     * directionMap; keys without a mapping use the default face (pushDir.getOpposite()).
     */
    private boolean pushPatternDirectionally(IPatternDetails pattern, KeyCounter[] inputs) {
        var accessor = (PatternProviderLogicAccessor) this;
        var patternHandle = patternCatalog.resolve(pattern);
        if (hasLocalDirectionalOverflow()) return false;
        if (!accessor.getSendList().isEmpty()) return false;
        if (!gridNode.isActive()) return false;
        if (patternHandle == null) return false;
        if (getCraftingLockedReason() != LockCraftingMode.NONE) return false;
        if (!pattern.supportsPushInputsToExternalInventory()) return false;

        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel sl)) return false;

        var targets = activeNormalTargetDirections();
        if (targets.isEmpty()) return false;

        EjectModeRegistry.setBypass(true);
        try {
            for (var pushDir : targets) {
                var target = normalDispatch.target(
                        sl, overloadedHost.getBlockPos(), pushDir);
                var defaultFace = target.boundFace();
                var be = target.resolveBlockEntity(sl);
                if (be == null) continue;

                var faceToTarget = buildDirectionalTargets(
                        sl, target, defaultFace, pattern, inputs, wirelessSource);
                if (faceToTarget == null) continue;

                if (isTargetBlocked(target, sl, patternHandle)) continue;

                autoReturn.beforeDispatch(sl, target);
                if (!simulateDirectionalAcceptance(faceToTarget, defaultFace, pattern, inputs)) continue;

                var overflow = commitDirectionalPush(
                        pattern, inputs, faceToTarget, defaultFace);
                if (!overflow.isEmpty()) {
                    target.setDirectionalOverflow(
                            RoutedPatternOverflow.routed(overflow));
                    pendingLocalDirectionalOverflowTarget = target;
                    directionalRefillSchedule.reset();
                    if (!flushLocalDirectionalOverflow()) {
                        saveChanges();
                    }
                }
                accessor.invokeOnPushPatternSuccess(pattern);
                syncPendingUnlockRule(pattern);
                target.markPatternDispatched(sl, patternHandle);
                autoReturn.dispatched(sl, target);
                return true;
            }
            return false;
        } finally {
            EjectModeRegistry.setBypass(false);
        }
    }

    // ---- AdvancedAE directional push (WIRELESS mode) -----------------------------

    /**
     * Push a directional AdvancedAE pattern to a wireless target.
     * Behaves as if the provider were physically placed on {@code conn.boundFace()}.
     * Each input key is routed to the target-machine face from the directionMap;
     * keys without a mapping default to {@code conn.boundFace()}.
     */
    private WirelessPushOutcome tryPushToConnectionDirectionally(
            IPatternDetails pattern,
            IPatternDetails patternHandle,
            KeyCounter[] inputs,
            WirelessConnection conn,
            net.minecraft.server.MinecraftServer server) {
        if (wirelessOverflow.contains(conn)) return WirelessPushOutcome.SOFT_FAIL;
        var targetLevel = server.getLevel(conn.dimension());
        if (targetLevel == null) return WirelessPushOutcome.HARD_FAIL;
        if (!targetLevel.isLoaded(conn.pos())) return WirelessPushOutcome.HARD_FAIL;
        if (!pattern.supportsPushInputsToExternalInventory()) return WirelessPushOutcome.SOFT_FAIL;

        var be = targetLevel.getBlockEntity(conn.pos());
        if (be == null) return WirelessPushOutcome.HARD_FAIL;

        double cost = PowerCostUtil.totalCost(inputs);
        var grid = gridNode.getGrid();
        if (!PowerCostUtil.canAfford(grid, cost)) {
            return WirelessPushOutcome.GLOBAL_ABORT;
        }

        var defaultFace = conn.boundFace();

        List<RoutedPatternOverflow.Entry> overflow;
        EjectModeRegistry.setBypass(true);
        try {
            var faceToTarget = buildDirectionalTargets(
                    targetLevel, conn, defaultFace, pattern, inputs, wirelessSource);
            if (faceToTarget == null) return WirelessPushOutcome.SOFT_FAIL;

            if (isTargetBlocked(conn, targetLevel, patternHandle)) {
                return WirelessPushOutcome.SOFT_FAIL;
            }

            autoReturn.beforeDispatch(targetLevel, conn);
            if (!simulateDirectionalAcceptance(faceToTarget, defaultFace, pattern, inputs))
                return WirelessPushOutcome.SOFT_FAIL;

            overflow = commitDirectionalPush(
                    pattern, inputs, faceToTarget, defaultFace);
            if (!overflow.isEmpty()) {
                wirelessOverflow.storeRouted(
                        conn, pattern, overflow, currentGameTick());
            }
        } finally {
            EjectModeRegistry.setBypass(false);
        }

        commitAcceptedPush(
                List.of(),
                () -> {},
                () -> PowerCostUtil.consumeRaw(grid, cost),
                () -> {
                    notifyAcceptedBatch(targetLevel, conn, pattern, patternHandle, !overflow.isEmpty());
                    notifyAutoReturnDispatchedSafely(targetLevel, conn);
                    alertGridTick();
                },
                1L);
        return WirelessPushOutcome.SUCCESS;
    }

    // ---- directional push helpers ------------------------------------------------

    /**
     * Build a map of face -> PatternProviderTarget for all unique faces
     * referenced by the directional pattern's inputs.
     *
     * @return the map, or {@code null} if any required target cannot be resolved
     */
    @Nullable
    private Map<Direction, PatternProviderTarget> buildDirectionalTargets(
            ServerLevel level, ProviderTarget providerTarget,
            Direction defaultFace, IPatternDetails pattern,
            KeyCounter[] inputs, IActionSource source) {
        var map = new HashMap<Direction, PatternProviderTarget>();
        for (var inputList : inputs) {
            for (var entry : inputList) {
                var dir = AdvancedAECompat.getDirectionForKey(pattern, entry.getKey());
                var face = dir != null ? dir : defaultFace;
                map.computeIfAbsent(
                        face,
                        f -> providerTarget.resolveStorageTarget(level, f, source));
            }
        }
        if (map.isEmpty() || map.containsValue(null)) return null;
        return map;
    }

    /**
     * Simulate whether all directional targets can accept their respective inputs.
     */
    private static boolean simulateDirectionalAcceptance(
            Map<Direction, PatternProviderTarget> faceToTarget,
            Direction defaultFace,
            IPatternDetails pattern, KeyCounter[] inputs) {
        for (var inputList : inputs) {
            for (var entry : inputList) {
                var dir = AdvancedAECompat.getDirectionForKey(pattern, entry.getKey());
                var face = dir != null ? dir : defaultFace;
                var target = faceToTarget.get(face);
                if (target == null) return false;
                if (target.insert(entry.getKey(), entry.getLongValue(), Actionable.SIMULATE) == 0) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Commits one directional push while retaining the exact target face for every
     * remainder. Both local and wireless retries consume this routed form.
     */
    private static List<RoutedPatternOverflow.Entry> commitDirectionalPush(
            IPatternDetails pattern, KeyCounter[] inputs,
            Map<Direction, PatternProviderTarget> faceToTarget, Direction defaultFace) {
        var overflow = new ArrayList<RoutedPatternOverflow.Entry>();
        pattern.pushInputsToExternalInventory(inputs, (what, amount) -> {
            var dir = AdvancedAECompat.getDirectionForKey(pattern, what);
            var face = dir != null ? dir : defaultFace;
            var target = faceToTarget.get(face);
            if (target != null) {
                var inserted = target.insert(what, amount, Actionable.MODULATE);
                if (inserted < amount) {
                    overflow.add(new RoutedPatternOverflow.Entry(
                            face, new GenericStack(what, amount - inserted)));
                }
            } else {
                overflow.add(new RoutedPatternOverflow.Entry(
                        face, new GenericStack(what, amount)));
            }
        });
        return overflow;
    }

    // ---- overflow flush ---------------------------------------------------------

    private boolean flushLocalDirectionalOverflow() {
        finishPendingLocalDirectionalOverflowLoad();
        var target = pendingLocalDirectionalOverflowTarget;
        if (target == null) {
            return false;
        }
        var overflow = target.directionalOverflow();
        if (overflow == null) {
            pendingLocalDirectionalOverflowTarget = null;
            return false;
        }

        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return false;
        }
        long gameTick = serverLevel.getGameTime();
        if (!gridNode.isActive() || !directionalRefillSchedule.isDue(gameTick)) return false;
        var targetBlockEntity = target.resolveBlockEntity(serverLevel);
        if (targetBlockEntity == null) {
            directionalRefillSchedule.failure(gameTick);
            return false;
        }

        autoReturn.beforeDispatch(serverLevel, target);
        EjectModeRegistry.setBypass(true);
        boolean progressed;
        try {
            progressed = overflow.flush(
                    target.boundFace(),
                    (face, what, amount) -> {
                        var storageTarget = target.resolveStorageTarget(
                                serverLevel, face, wirelessSource);
                        return storageTarget == null
                                ? 0L
                                : storageTarget.insert(
                                        what, amount, Actionable.MODULATE);
                    });
        } finally {
            EjectModeRegistry.setBypass(false);
        }

        if (overflow.isEmpty()) {
            target.clearDirectionalOverflow();
            pendingLocalDirectionalOverflowTarget = null;
            directionalRefillSchedule.reset();
        } else if (progressed) {
            directionalRefillSchedule.progress(gameTick);
        } else {
            directionalRefillSchedule.failure(gameTick);
        }
        if (progressed) {
            autoReturn.dispatched(serverLevel, target);
            saveChanges();
        }
        return progressed;
    }

    private void flushWirelessSends() {
        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel sl)) return;
        long gameTick = sl.getGameTime();
        if (!wirelessOverflow.beginFlush(gameTick)) return;
        var server = sl.getServer();

        int attempts = 0;
        boolean overflowStateChanged = false;
        while (attempts < OVERFLOW_FLUSH_BUDGET) {
            var conn = wirelessOverflow.pollDue(gameTick);
            if (conn == null) {
                break;
            }
            var bucket = wirelessOverflow.get(conn);
            if (bucket == null) {
                continue;
            }
            attempts++;

            var targetLevel = server.getLevel(conn.dimension());
            if (targetLevel == null || !targetLevel.isLoaded(conn.pos())) {
                wirelessOverflow.rescheduleUnavailable(conn, bucket, gameTick);
                continue;
            }

            if (conn.resolveAdapter(targetLevel) == null) {
                wirelessOverflow.rescheduleUnavailable(conn, bucket, gameTick);
                continue;
            }

            autoReturn.beforeDispatch(targetLevel, conn);
            var be = conn.resolveBlockEntity(targetLevel);

            var result = bucket.compactMode
                    ? flushCompactBucket(bucket, conn, targetLevel)
                    : flushFallbackBucket(bucket, conn, targetLevel, be);

            if (result.persistentStateChanged()) {
                autoReturn.dispatched(targetLevel, conn);
            }
            if (result.removeBucket()) {
                wirelessOverflow.remove(conn);
                wirelessDispatch.resumeTarget(conn, gameTick);
            } else if (result.reschedule()) {
                wirelessOverflow.reschedule(conn, bucket, gameTick, result);
            }
            overflowStateChanged |= result.persistentStateChanged();
        }
        if (overflowStateChanged) {
            saveChanges();
        }
    }

    /**
     * Called by the already-active block-entity ticker. Until a refill is due,
     * only constant-time deadline checks run. Wireless capability access
     * remains bounded by {@link #OVERFLOW_FLUSH_BUDGET}.
     */
    public void tickOverflowRetries() {
        if (gridNode.isActive()) {
            var accessor = (PatternProviderLogicAccessor) this;
            if (!accessor.getSendList().isEmpty() && canRetryLocalRefill()) {
                prepareParentSendListForDispatch(accessor);
                accessor.invokeSendStacksOut();
            }
            flushLocalDirectionalOverflow();
        }
        flushWirelessSends();
    }

    /** Shared guard for AE2's grid ticker, its initial push and the BE ticker. */
    public boolean canRetryLocalRefill() {
        var level = overloadedHost.getLevel();
        return !(level instanceof ServerLevel)
                || localRefillSchedule.isDue(level.getGameTime());
    }

    public void recordLocalRefillAttempt(boolean progressed) {
        if (!(overloadedHost.getLevel() instanceof ServerLevel level)) return;
        if (((PatternProviderLogicAccessor) this).getSendList().isEmpty()) localRefillSchedule.reset();
        else if (progressed) localRefillSchedule.progress(level.getGameTime());
        else localRefillSchedule.failure(level.getGameTime());
    }

    private WirelessOverflowQueue.OverflowAttemptResult flushCompactBucket(
            Bucket bucket, WirelessConnection conn,
            ServerLevel targetLevel) {
        var pattern = wirelessOverflow.pattern(
                Short.toUnsignedInt(bucket.patternId));
        if (pattern == null) return WirelessOverflowQueue.OverflowAttemptResult.CLEARED;
        var inputs = pattern.getInputs();
        boolean progressed = false;

        while (bucket.stuckIndex < inputs.length) {
            var input = inputs[bucket.stuckIndex];
            var possible = input.getPossibleInputs();
            if (possible.length != 1) {
                return WirelessOverflowQueue.OverflowAttemptResult.CLEARED;
            }
            var single = new ArrayList<GenericStack>(1);
            single.add(new GenericStack(possible[0].what(), bucket.remaining));
            conn.flushOverflow(targetLevel, single, wirelessSource);

            long left = single.isEmpty() ? 0 : single.get(0).amount();
            long inserted = bucket.remaining - left;
            if (inserted == 0) {
                return progressed
                        ? WirelessOverflowQueue.OverflowAttemptResult.PROGRESSED
                        : WirelessOverflowQueue.OverflowAttemptResult.BLOCKED;
            }
            progressed = true;
            if (left > 0) {
                bucket.remaining = left;
                return WirelessOverflowQueue.OverflowAttemptResult.PROGRESSED;
            }

            bucket.stuckIndex++;
            if (bucket.stuckIndex < inputs.length) {
                bucket.remaining = WirelessOverflowPatternTable.inputAmount(
                        inputs[bucket.stuckIndex]);
            }
        }
        return WirelessOverflowQueue.OverflowAttemptResult.CLEARED;
    }

    private WirelessOverflowQueue.OverflowAttemptResult flushFallbackBucket(
            Bucket bucket, WirelessConnection conn,
            ServerLevel targetLevel,
            @Nullable BlockEntity targetBlockEntity) {
        if (!bucket.fallback.hasExplicitFaces()) {
            boolean progressed = bucket.fallback.flushUnrouted(
                    stacks -> conn.flushOverflow(
                            targetLevel, stacks, wirelessSource));
            if (bucket.fallback.isEmpty()) {
                return WirelessOverflowQueue.OverflowAttemptResult.CLEARED;
            }
            return progressed
                    ? WirelessOverflowQueue.OverflowAttemptResult.PROGRESSED
                    : WirelessOverflowQueue.OverflowAttemptResult.BLOCKED;
        }

        if (targetBlockEntity == null) {
            return WirelessOverflowQueue.OverflowAttemptResult.BLOCKED;
        }

        EjectModeRegistry.setBypass(true);
        boolean progressed;
        try {
            progressed = bucket.fallback.flush(
                    conn.boundFace(),
                    (face, what, amount) -> {
                        var target = conn.resolveStorageTarget(
                                targetLevel, face, wirelessSource);
                        return target == null
                                ? 0L
                                : target.insert(what, amount, Actionable.MODULATE);
                    });
        } finally {
            EjectModeRegistry.setBypass(false);
        }

        if (bucket.fallback.isEmpty()) {
            return WirelessOverflowQueue.OverflowAttemptResult.CLEARED;
        }
        return progressed
                ? WirelessOverflowQueue.OverflowAttemptResult.PROGRESSED
                : WirelessOverflowQueue.OverflowAttemptResult.BLOCKED;
    }

    private long currentGameTick() {
        var level = overloadedHost.getLevel();
        return level instanceof ServerLevel serverLevel ? serverLevel.getGameTime() : 0L;
    }

    // ---- auto-return ------------------------------------------------------------

    /** Runs wireless energy transfer and the independent auto-return subsystem. */
    public void tickAutoReturn() {
        if (!hasAnyTickWork()) return;
        tickWirelessInductionEnergy();
        var returns = returnInventory;
        returns.beginReturnBatch();
        try {
            autoReturn.tick();
        } finally {
            returns.endReturnBatch();
        }
    }

    /**
     * Quick check: is there any reason to run the server tick at all?
     * Returns false when NORMAL mode + autoReturn off + no wireless overflow,
     * allowing the tick to be completely skipped.
     */
    public boolean hasAnyTickWork() {
        if (hasLocalDirectionalOverflow()) return true;
        if (!wirelessOverflow.isEmpty()) return true;
        if (storage.hasPendingRestore()) return true;
        if (overloadedHost.getProviderMode() == ProviderMode.WIRELESS
                && gridNode.isActive()
                && isInductionCardInstalled()
                && CACHED_APPFLUX_FE_KEY != null
                && !overloadedHost.getConnections().isEmpty()) return true;
        if (overloadedHost.getReturnMode() == ReturnMode.AUTO
                && !getOrBuildOutputFilter().isEmpty()) return true;
        if (!returnInventory.full().isEmpty()) return true;
        return false;
    }

    public boolean vacuumAllows(AEKey key) {
        var filter = getOrBuildOutputFilter();
        return !filter.isEmpty() && filter.matches(key);
    }

    protected AllowedOutputFilter getOrBuildOutputFilter() {
        if (!overloadedHost.isFilteredImport()) {
            return AllowedOutputFilter.unrestricted();
        }
        return returnPolicy.outputFilter(getAvailablePatterns());
    }

    public boolean handleOverloadUnlockOnReturnedStack(GenericStack returnedStack) {
        if (getCraftingLockedReason() != LockCraftingMode.LOCK_UNTIL_RESULT) {
            returnPolicy.clearUnlockRule();
            return false;
        }

        var unlockStack = getUnlockStack();
        if (unlockStack == null) {
            resetCraftingLock();
            return true;
        }

        var result = ReturnedCraftingUnlock.resolveMatchedAmount(
                returnPolicy.matchesUnlock(unlockStack, returnedStack),
                unlockStack.amount(),
                returnedStack.amount());
        if (!result.matched()) {
            return false;
        }

        if (result.shouldResetLock()) {
            resetCraftingLock();
        } else {
            ((PatternProviderLogicAccessor) this)
                    .setUnlockStack(new GenericStack(unlockStack.what(), result.remainingAmount()));
            saveChanges();
        }

        return true;
    }

    protected void syncPendingUnlockRule(IPatternDetails pattern) {
        returnPolicy.synchronizeUnlockRule(
                pattern,
                getCraftingLockedReason()
                        == LockCraftingMode.LOCK_UNTIL_RESULT);
    }

    // ---- eject mode lifecycle ----------------------------------------------------

    /**
     * Rebuild eject-mode registrations based on the current return mode
     * and wireless connections. Should be called whenever return mode,
     * connections, or patterns change.
     */
    public void refreshEjectRegistrations() {
        ejectController.refresh();
    }

    protected void tickWirelessInductionEnergy() {
        if (overloadedHost.getProviderMode() != ProviderMode.WIRELESS) return;
        if (!gridNode.isActive() || !isInductionCardInstalled()) return;

        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel sl)) return;

        if (CACHED_APPFLUX_FE_KEY == null) return;
        if (CACHED_APPFLUX_TRANSFER_RATE <= 0) return;

        long gameTick = sl.getGameTime();
        if (gameTick == lastEnergyTickGameTime) return;
        lastEnergyTickGameTime = gameTick;

        // Refresh validation (host-owned: 20-tick sweep + per-machine cleanup)
        // — rebuildValidTargets() inside this call publishes the target
        // snapshot that DistributorHost exposes to the shared distributor.
        getOrRefreshValidConnections(sl, gameTick);
        wirelessDistributor.tickNormal(sl);
    }

    /**
     * Returns a cached list of valid wireless connections.
     * Topology changes invalidate immediately. Periodic checks run within 20 ticks.
     * Both the energy-induction path and auto-return path share this cache
     * to avoid duplicate world queries within a single tick.
     */
    private List<WirelessConnection> getOrRefreshValidConnections(ServerLevel providerLevel, long gameTick) {
        if (!connectionsDirty) {
            if (gameTick < nextConnectionCheck) {
                return validConnectionsCache;
            }
            if (!validConnectionsCache.isEmpty()) {
                long reuseUntil = ProviderCacheRefresh.reuseUntilOrRefreshNow(
                        overloadedHost.getBlockPos(), gameTick, nextConnectionCheck);
                if (reuseUntil != 0L) {
                    nextConnectionCheck = reuseUntil;
                    return validConnectionsCache;
                }
            }
        }

        // The block entity already prunes at most 64 stale endpoints every
        // 100 ticks. Repeating an unbounded prune here used to validate the
        // complete connection list twice on every cache refresh.
        var server = providerLevel.getServer();
        var valid = new ArrayList<WirelessConnection>();
        for (var conn : overloadedHost.getConnections()) {
            if (!conn.dimension().equals(providerLevel.dimension())) {
                continue;
            }
            if (!WirelessConnectionRange.isConnectorLinkInRange(
                    providerLevel.dimension(), overloadedHost.getBlockPos(), conn.dimension(), conn.pos())) {
                continue;
            }
            var targetLevel = server.getLevel(conn.dimension());
            if (targetLevel == null || !targetLevel.isLoaded(conn.pos())) {
                continue;
            }
            if (targetLevel.getBlockEntity(conn.pos()) == null) {
                continue;
            }
            // Reuse an overflow-owned orphan when the same complete address is
            // re-added. This keeps one ProviderTarget runtime per endpoint.
            valid.add(wirelessOverflow.adopt(conn));
        }
        var refreshedConnections = List.copyOf(valid);
        boolean connectionsChanged = !refreshedConnections.equals(validConnectionsCache);
        if (connectionsChanged) {
            validConnectionsCache = refreshedConnections;
            validConnectionSet = Set.copyOf(refreshedConnections);

            var retainedStates = new HashSet<>(validConnectionSet);
            retainedStates.addAll(wirelessOverflow.connections());
            wirelessDispatch.retainStates(retainedStates);
            rebuildValidTargets();
        }
        nextConnectionCheck = ProviderCacheRefresh.next(overloadedHost.getBlockPos(), gameTick);
        connectionsDirty = false;
        return validConnectionsCache;
    }

    protected List<WirelessConnection> getValidConnections(ServerLevel providerLevel, long gameTick) {
        return getOrRefreshValidConnections(providerLevel, gameTick);
    }

    /**
     * Mirror {@link #validConnectionsCache} into a {@link WirelessEnergyAPI.Target}
     * snapshot for the shared {@link WirelessEnergyDistributor}. Bumps
     * {@link #validTargetsVersion} on every replacement so the distributor
     * picks up the new set on its next tick.
     */
    private void rebuildValidTargets() {
        var targets = new ArrayList<WirelessEnergyAPI.Target>(validConnectionsCache.size());
        for (var conn : validConnectionsCache) {
            targets.add(new WirelessEnergyAPI.Target(conn.dimension(), conn.pos(), conn.boundFace()));
        }
        validTargetsCache = List.copyOf(targets);
        validTargetsVersion++;
    }

    // ---- target level resolution ---------------------------------------------

    @Nullable
    private ServerLevel resolveTargetLevel(ServerLevel providerLevel, WirelessConnection conn) {
        if (!conn.dimension().equals(providerLevel.dimension())) return null;
        if (!WirelessConnectionRange.isConnectorLinkInRange(
                providerLevel.dimension(), overloadedHost.getBlockPos(), conn.dimension(), conn.pos())) {
            return null;
        }
        var targetLevel = providerLevel.getServer().getLevel(conn.dimension());
        if (targetLevel == null || !targetLevel.isLoaded(conn.pos())) return null;
        return targetLevel;
    }

    public void onHostStateChanged() {
        invalidateValidConnectionsCache();
        inductionCardCacheDirty = true;
        refreshEjectRegistrations();
        alertGridTick();
    }

    /**
     * Flush any FE the shared distributor still has buffered back to the ME
     * network. Called from BE lifecycle hooks (chunk unload, removal) so we
     * never leak FE on world-side teardown.
     */
    public void flushWirelessEnergyBuffer() {
        wirelessDistributor.flushBufferToNetwork();
    }

    public void writeDismantleEnergyToNBT(CompoundTag tag) {
        wirelessDistributor.writeDismantleEnergyToNBT(tag);
    }

    public void importDismantleEnergyFromNBT(CompoundTag tag) {
        wirelessDistributor.importDismantleEnergyFromNBT(tag);
    }

    public void consumeDismantleDropHandoff() {
        wirelessDistributor.consumeDismantleDropHandoff();
    }

    public boolean prepareInvalidConnectionRemoval(WirelessConnection conn) {
        var bucket = wirelessOverflow.get(conn);
        if (bucket == null) {
            return true;
        }
        if (!drainBucketToNetwork(bucket)) {
            return false;
        }
        wirelessOverflow.remove(conn);
        connectionsDirty = true;
        wirelessDispatch.markDirty();
        alertGridTick();
        saveChanges();
        return true;
    }

    private boolean drainBucketToNetwork(Bucket bucket) {
        if (bucket.compactMode) {
            return drainCompactBucketToNetwork(bucket);
        }

        bucket.fallback.flush(
                Direction.DOWN,
                (face, what, amount) -> {
                    long remaining = insertStackToNetwork(what, amount);
                    return amount - remaining;
                });
        return bucket.fallback.isEmpty();
    }

    private boolean drainCompactBucketToNetwork(Bucket bucket) {
        var pattern = wirelessOverflow.pattern(
                Short.toUnsignedInt(bucket.patternId));
        if (pattern == null) {
            return true;
        }
        var inputs = pattern.getInputs();

        while (bucket.stuckIndex < inputs.length) {
            var possible = inputs[bucket.stuckIndex].getPossibleInputs();
            if (possible.length != 1) {
                return true;
            }

            long remaining = insertStackToNetwork(possible[0].what(), bucket.remaining);
            if (remaining > 0) {
                bucket.remaining = remaining;
                return false;
            }

            bucket.stuckIndex++;
            if (bucket.stuckIndex < inputs.length) {
                bucket.remaining = WirelessOverflowPatternTable.inputAmount(
                        inputs[bucket.stuckIndex]);
            }
        }
        return true;
    }

    private long insertStackToNetwork(AEKey what, long amount) {
        var grid = gridNode.getGrid();
        if (grid == null || amount <= 0) {
            return amount;
        }

        var storage = grid.getStorageService().getInventory();
        long remaining = amount;
        while (remaining > 0) {
            long affordable = PowerCostUtil.maxAffordable(grid, what, remaining);
            if (affordable <= 0) {
                break;
            }
            long inserted = storage.insert(what, affordable, Actionable.MODULATE, wirelessSource);
            if (inserted <= 0) {
                break;
            }
            PowerCostUtil.consume(grid, what, inserted);
            remaining -= inserted;
        }
        return remaining;
    }

    public void onPersistentStateChanged() {
        inductionCardCacheDirty = true;
        alertGridTick();
    }

    public void onNeighborChanged() {
        alertGridTick();
    }

    private boolean hasCombinedGridTickWork() {
        var accessor = (PatternProviderLogicAccessor) this;
        return accessor.invokeHasWorkToDo() || hasAnyTickWork() || wirelessDispatch.hasMaintenanceWork();
    }

    private boolean hasActiveOverloadedTickWork(long gameTick) {
        if (wirelessOverflow.nextDueTick() <= gameTick) {
            return true;
        }
        if (shouldTickWirelessEnergyNow()) {
            return true;
        }
        return shouldPollAutoReturnNow(gameTick);
    }

    private boolean shouldTickWirelessEnergyNow() {
        if (overloadedHost.getProviderMode() != ProviderMode.WIRELESS) return false;
        if (!gridNode.isActive() || !isInductionCardInstalled()) return false;
        if (CACHED_APPFLUX_FE_KEY == null || CACHED_APPFLUX_TRANSFER_RATE <= 0) return false;
        if (overloadedHost.getConnections().isEmpty()) return false;
        return wirelessDistributor.ticksUntilNextDue() <= 1;
    }

    private boolean shouldPollAutoReturnNow(long gameTick) {
        if (overloadedHost.getReturnMode() != ReturnMode.AUTO || !gridNode.isActive()) {
            return false;
        }
        if (getOrBuildOutputFilter().isEmpty()) {
            return false;
        }
        var level = overloadedHost.getLevel();
        return level instanceof ServerLevel serverLevel
                // Stay awake through the first post-dispatch check, including
                // the last craft when there will be no further CPU requests.
                && autoReturn.nextPollTick(serverLevel) <= gameTick + 4L;
    }

    protected void alertGridTick() {
        gridNode.ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
    }

    private List<Direction> activeNormalTargetDirections() {
        return List.copyOf(
                ((PatternProviderLogicAccessor) this).invokeGetActiveSides());
    }

    private void prepareParentSendListForDispatch(
            PatternProviderLogicAccessor accessor) {
        if (overloadedHost.getProviderMode() != ProviderMode.NORMAL
                || accessor.getSendList().isEmpty()
                || !canRetryLocalRefill()
                || !(overloadedHost.getLevel() instanceof ServerLevel level)) {
            return;
        }
        var direction = accessor.getSendDirection();
        if (direction == null) {
            return;
        }
        var target = normalDispatch.target(
                level, overloadedHost.getBlockPos(), direction);
        autoReturn.beforeDispatch(level, target);
    }

    private void invalidateValidConnectionsCache() {
        normalDispatch.clearRuntimeState();
        var wirelessTargets = new HashSet<WirelessConnection>();
        wirelessTargets.addAll(validConnectionsCache);
        wirelessTargets.addAll(overloadedHost.getConnections());
        wirelessTargets.addAll(wirelessOverflow.connections());
        wirelessTargets.forEach(ProviderTarget::clearRuntimeState);

        connectionsDirty = true;
        validConnectionsCache = List.of();
        validConnectionSet = Set.of();
        nextConnectionCheck = -1;
        validTargetsCache = List.of();
        validTargetsVersion++;
        wirelessDispatch.clear();
        autoReturn.clear();
        wirelessDistributor.clearTickState(true);
    }

    private boolean isInductionCardInstalled() {
        if (inductionCardCacheDirty) {
            cachedInductionCardInstalled = computeInductionCardInstalled();
            inductionCardCacheDirty = false;
        }
        return cachedInductionCardInstalled;
    }

    private boolean computeInductionCardInstalled() {
        Item card = getAppliedFluxInductionCard();
        if (card == null) return false;
        if (this instanceof IUpgradeableObject upgradeableLogic) {
            return upgradeableLogic.getUpgrades().isInstalled(card);
        }
        return false;
    }

    private final class AutoReturnEnvironment
            implements OverloadedAutoReturnController.Environment {
        @Override
        public OverloadedPatternProviderBlockEntity provider() {
            return overloadedHost;
        }

        @Override
        public IManagedGridNode gridNode() {
            return gridNode;
        }

        @Override
        public IActionSource actionSource() {
            return wirelessSource;
        }

        @Override
        public AllowedOutputFilter outputFilter() {
            return getOrBuildOutputFilter();
        }

        @Override
        public PatternProviderReturnInventory returnInventory() {
            return returnInventory.full();
        }

        @Override
        public List<WirelessConnection> validConnections(
                ServerLevel providerLevel, long gameTick) {
            return getOrRefreshValidConnections(providerLevel, gameTick);
        }

        @Override
        @Nullable
        public ServerLevel resolveTargetLevel(
                ServerLevel providerLevel, WirelessConnection connection) {
            return OverloadedPatternProviderLogic.this.resolveTargetLevel(
                    providerLevel, connection);
        }

        @Override
        public ProviderTarget normalTarget(
                ServerLevel level, Direction pushDirection) {
            return normalDispatch.target(
                    level, overloadedHost.getBlockPos(), pushDirection);
        }

        @Override
        public List<Direction> normalTargetDirections() {
            return activeNormalTargetDirections();
        }

        @Override
        public void recoverOutput(AEKey what, long amount) {
            storage.retainOutput(what, amount);
            saveChanges();
            alertGridTick();
        }
    }

    private final class DistributorHost implements WirelessEnergyDistributor.Host {
        @Override
        public IManagedGridNode getMainNode() {
            return gridNode;
        }

        @Override
        public IActionSource actionSource() {
            return wirelessSource;
        }

        @Override
        public boolean isHostRemoved() {
            return overloadedHost.isRemoved();
        }

        @Override
        public List<WirelessEnergyAPI.Target> getValidTargets() {
            return validTargetsCache;
        }

        @Override
        public int getValidTargetsVersion() {
            return validTargetsVersion;
        }

        @Override
        public Runnable getPendingEnergyPersistCallback() {
            return OverloadedPatternProviderLogic.this::saveChanges;
        }
    }

    private static final Item APPFLUX_INDUCTION_CARD =
            AppFluxHelper.getInductionCard();

    // ---- Cached reflection results (resolved once at class-load, never per-tick) ----

    /** Cached AEKey for Applied Flux FE energy type. Null if Applied Flux is not loaded. */
    @Nullable
    private static final AEKey CACHED_APPFLUX_FE_KEY = AppFluxHelper.FE_KEY;

    /** Cached transfer rate from Applied Flux config. 0 if not available. */
    private static final long CACHED_APPFLUX_TRANSFER_RATE = AppFluxHelper.TRANSFER_RATE;

    public void removeSavedData() {
        storage.removeSavedData();
    }

    /**
     * Called from {@code OverloadedPatternProviderBlockEntity.onReady()} when
     * Level is guaranteed to be available. Completes deferred SavedData loading
     * that was skipped during readFromNBT (where Level is still null).
     */
    public void onBlockEntityReady() {
        if (storage.loadOnReady()) {
            saveChanges();
        }
        finishPendingLocalDirectionalOverflowLoad();
        finishPendingWirelessOverflowLoad();
    }

    public int getTotalCapacity() {
        return getPatternInv().size();
    }

    @Nullable
    private static Item getAppliedFluxInductionCard() {
        return APPFLUX_INDUCTION_CARD;
    }

    private class Ticker implements IGridTickable {

        @Override
        public TickingRequest getTickingRequest(IGridNode node) {
            return new TickingRequest(GRID_TICK_MIN, GRID_TICK_MAX, !hasCombinedGridTickWork(), true);
        }

        @Override
        public TickRateModulation tickingRequest(IGridNode node, int ticksSinceLastCall) {
            if (!gridNode.isActive()) {
                return TickRateModulation.SLEEP;
            }

            var accessor = (PatternProviderLogicAccessor) OverloadedPatternProviderLogic.this;
            prepareParentSendListForDispatch(accessor);
            boolean parentDidWork = accessor.invokeDoWork();
            boolean localDirectionalDidWork = flushLocalDirectionalOverflow();
            flushWirelessSends();
            storage.drainOutputs(OverloadedPatternProviderLogic.this::insertStackToNetwork,
                    OverloadedPatternProviderLogic.this::handleOverloadUnlockOnReturnedStack,
                    OverloadedPatternProviderLogic.this::saveChanges);
            storage.drainPendingRestore(
                    OverloadedPatternProviderLogic.this::insertStackToNetwork,
                    OverloadedPatternProviderLogic.this::saveChanges);
            tickAutoReturn();
            var level = overloadedHost.getLevel();
            long gameTick = level instanceof ServerLevel sl ? sl.getGameTime() : Long.MAX_VALUE;
            wirelessDispatch.maintain(gameTick);

            if (hasActiveOverloadedTickWork(gameTick)) {
                return TickRateModulation.URGENT;
            }

            boolean parentHasWork = accessor.invokeHasWorkToDo();
            if (parentHasWork) {
                return parentDidWork ? TickRateModulation.URGENT : TickRateModulation.SLOWER;
            }
            if (hasLocalDirectionalOverflow()) {
                return localDirectionalDidWork
                        ? TickRateModulation.URGENT
                        : TickRateModulation.SLOWER;
            }

            if (hasAnyTickWork() || wirelessDispatch.hasMaintenanceWork()) {
                return TickRateModulation.SLOWER;
            }

            return TickRateModulation.SLEEP;
        }
    }

    // ---- isBusy override --------------------------------------------------------

    @Override
    public boolean isBusy() {
        // In WIRELESS mode, never report busy: overflow is flushed at the start of
        // pushPattern(), so the crafting system keeps calling us each tick and we
        // get a chance to drain any leftover items.
        // Parent's sendList is always empty in wireless mode (getTargets = empty).
        if (overloadedHost.getProviderMode() == ProviderMode.WIRELESS) {
            return false;
        }
        return hasLocalDirectionalOverflow() || super.isBusy();
    }

    // ---- drops & clearing -------------------------------------------------------

    @Override
    public void addDrops(List<ItemStack> drops) {
        wirelessDistributor.consumeDismantleDropHandoff();
        super.addDrops(drops);
        for (var bucket : wirelessOverflow.buckets()) {
            addBucketDrops(bucket, drops);
        }
        var localOverflow = pendingLocalDirectionalOverflowTarget != null
                ? pendingLocalDirectionalOverflowTarget.directionalOverflow()
                : pendingLocalDirectionalOverflowLoad == null
                        ? null
                        : pendingLocalDirectionalOverflowLoad.overflow();
        if (localOverflow != null) {
            for (var entry : localOverflow.snapshot()) {
                var stack = entry.stack();
                stack.what().addDrops(stack.amount(), drops,
                        overloadedHost.getLevel(), overloadedHost.getBlockPos());
            }
        }
        storage.addDrops(drops);
    }

    @Override
    public void clearContent() {
        super.clearContent();
        storage.clear();
        if (pendingLocalDirectionalOverflowTarget != null) {
            pendingLocalDirectionalOverflowTarget.clearDirectionalOverflow();
            pendingLocalDirectionalOverflowTarget = null;
        }
        pendingLocalDirectionalOverflowLoad = null;
        clearWirelessOverflowState();
        localRefillSchedule.reset();
        directionalRefillSchedule.reset();
        normalDispatch.clear();
        wirelessDispatch.clear();
        autoReturn.clear();
        returnPolicy.patternsChanged();
        if (overloadedHost.vacuum != null) overloadedHost.vacuum.wake();
        adaptiveBatchStatePersistence.clear();
        invalidateValidConnectionsCache();
        inductionCardCacheDirty = true;
        lastEnergyTickGameTime = -1;
        ejectController.clear();
    }

    // ---- NBT persistence --------------------------------------------------------

    private static final String TAG_LOCAL_DIRECTIONAL_OVERFLOW =
            "ae2lt:local_directional_overflow";
    private static final String TAG_LOCAL_TARGET_DIRECTION = "target_direction";
    private static final String TAG_LOCAL_OVERFLOW_ENTRIES = "entries";

    @Override
    public void writeToNBT(CompoundTag tag) {
        super.writeToNBT(tag);
        wirelessDistributor.writeToNBT(tag);
        storage.writeToNBT(tag);
        returnPolicy.writeToNBT(tag);
        var localOverflow = pendingLocalDirectionalOverflowTarget != null
                ? pendingLocalDirectionalOverflowTarget.directionalOverflow()
                : pendingLocalDirectionalOverflowLoad == null
                        ? null
                        : pendingLocalDirectionalOverflowLoad.overflow();
        var localPushDirection = pendingLocalDirectionalOverflowTarget != null
                ? pendingLocalDirectionalOverflowTarget.boundFace().getOpposite()
                : pendingLocalDirectionalOverflowLoad == null
                        ? null
                        : pendingLocalDirectionalOverflowLoad.pushDirection();
        if (localOverflow != null && localPushDirection != null) {
            var localTag = new CompoundTag();
            localTag.putByte(
                    TAG_LOCAL_TARGET_DIRECTION,
                    (byte) localPushDirection.get3DDataValue());
            localTag.put(
                    TAG_LOCAL_OVERFLOW_ENTRIES,
                    WirelessOverflowPersistence.writeRoutedOverflow(
                            localOverflow));
            tag.put(TAG_LOCAL_DIRECTIONAL_OVERFLOW, localTag);
        }
        wirelessOverflowPersistence.write(tag, wirelessOverflow);
        adaptiveBatchStatePersistence.write(
                tag,
                ((PatternProviderLogicAccessor) this).getPatternInventory(),
                patternCatalog,
                normalDispatch,
                overloadedHost.getConnections());
    }

    @Override
    public void readFromNBT(CompoundTag tag) {
        super.readFromNBT(tag);
        localRefillSchedule.reset();
        directionalRefillSchedule.reset();
        wirelessDistributor.readFromNBT(tag);
        storage.readFromNBT(tag, returnInventory.full());
        returnPolicy.readFromNBT(tag);
        pendingLocalDirectionalOverflowTarget = null;
        pendingLocalDirectionalOverflowLoad = null;
        if (tag.contains(TAG_LOCAL_DIRECTIONAL_OVERFLOW, Tag.TAG_COMPOUND)) {
            var localTag = tag.getCompound(TAG_LOCAL_DIRECTIONAL_OVERFLOW);
            int directionId = localTag.getByte(TAG_LOCAL_TARGET_DIRECTION);
            var entries = WirelessOverflowPersistence.readRoutedOverflow(
                    localTag.getList(TAG_LOCAL_OVERFLOW_ENTRIES, Tag.TAG_COMPOUND));
            if (directionId >= 0 && directionId < Direction.values().length
                    && !entries.isEmpty()) {
                pendingLocalDirectionalOverflowLoad =
                        new PendingLocalDirectionalOverflow(
                                Direction.from3DDataValue(directionId),
                                RoutedPatternOverflow.routed(entries));
                finishPendingLocalDirectionalOverflowLoad();
            }
        }
        clearWirelessOverflowState();
        wirelessOverflowPersistence.read(tag);
        finishPendingWirelessOverflowLoad();
        autoReturn.clear();
        invalidateValidConnectionsCache();
        adaptiveBatchStatePersistence.read(
                tag,
                getTotalCapacity(),
                OverloadedPatternProviderBlockEntity.MAX_WIRELESS_CONNECTIONS);
        inductionCardCacheDirty = true;
        lastEnergyTickGameTime = -1;
        refreshEjectRegistrations();
    }

    private void addBucketDrops(Bucket bucket, List<ItemStack> drops) {
        if (bucket.compactMode) {
            var pattern = wirelessOverflow.pattern(
                    Short.toUnsignedInt(bucket.patternId));
            if (pattern == null) return;
            var inputs = pattern.getInputs();
            for (int i = bucket.stuckIndex; i < inputs.length; i++) {
                var possible = inputs[i].getPossibleInputs();
                if (possible.length != 1) continue;
                long amount = i == bucket.stuckIndex
                        ? bucket.remaining
                        : WirelessOverflowPatternTable.inputAmount(inputs[i]);
                if (amount > 0) {
                    possible[0].what().addDrops(amount, drops,
                            overloadedHost.getLevel(), overloadedHost.getBlockPos());
                }
            }
            return;
        }

        for (var entry : bucket.fallback.snapshot()) {
            var stack = entry.stack();
            stack.what().addDrops(stack.amount(), drops,
                    overloadedHost.getLevel(), overloadedHost.getBlockPos());
        }
    }

    private void finishPendingWirelessOverflowLoad() {
        boolean loaded = wirelessOverflowPersistence.finishLoad(
                overloadedHost.getLevel(),
                currentGameTick(),
                wirelessOverflow,
                overloadedHost::getConnections,
                wirelessDispatch::pauseTarget);
        if (!loaded) {
            return;
        }
        connectionsDirty = true;
        wirelessDispatch.markDirty();
    }

    private void finishPendingLocalDirectionalOverflowLoad() {
        var pending = pendingLocalDirectionalOverflowLoad;
        var level = overloadedHost.getLevel();
        if (pending == null || level == null) {
            return;
        }
        var target = new ProviderTarget(
                level.dimension(),
                overloadedHost.getBlockPos().relative(pending.pushDirection()),
                pending.pushDirection().getOpposite());
        target.setDirectionalOverflow(pending.overflow());
        normalDispatch.restore(pending.pushDirection(), target);
        pendingLocalDirectionalOverflowTarget = target;
        pendingLocalDirectionalOverflowLoad = null;
    }

    private void finishPendingAdaptiveBatchStateLoad() {
        var level = overloadedHost.getLevel();
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        if (adaptiveBatchStatePersistence.finishLoad(
                serverLevel,
                overloadedHost.getBlockPos(),
                ((PatternProviderLogicAccessor) this).getPatternInventory(),
                patternCatalog,
                normalDispatch,
                activeNormalTargetDirections(),
                overloadedHost.getConnections())) {
            wirelessDispatch.registerRestoredHistory(
                    overloadedHost.getConnections(), serverLevel.getGameTime());
        }
    }

    private boolean hasLocalDirectionalOverflow() {
        return pendingLocalDirectionalOverflowTarget != null
                || pendingLocalDirectionalOverflowLoad != null;
    }

    private void clearWirelessOverflowState() {
        wirelessOverflow.clear();
        wirelessOverflowPersistence.clear();
        wirelessDispatch.patternsChanged();
    }
}
