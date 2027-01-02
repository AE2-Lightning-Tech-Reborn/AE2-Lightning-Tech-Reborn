package com.moakiee.ae2lt.logic.energy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.storage.MEStorage;
import com.moakiee.ae2lt.logic.management.PowerTelemetry;

/**
 * Reusable, host-agnostic NORMAL (no-disk) wireless FE distribution engine.
 *
 * <p>Originally extracted from {@code OverloadedPowerSupplyLogic} so that
 * the Overloaded ME Interface and Overloaded Pattern Provider can share the
 * same hot-path implementation:
 * <ul>
 * <li>32-slot power-of-two adaptive scheduling wheel ({@code 1..20} ticks
 *     per-target delay, halved on success / incremented on starvation)</li>
 * <li>Per-target {@link BlockEnergyTargetCache} that registers a NeoForge
 *     {@link ICapabilityInvalidationListener} on the target dimension, so
 *     cap-changes invalidate the cache instantly without per-tick polling</li>
 * <li>Single-shot {@link BufferedMEStorage#beginMemoryBatch} per tick:
 *     pre-pulls the entire NORMAL-batch demand from the ME network in one
 *     extract, then per-target {@code sendToTargetKnownDemand} consumes
 *     from the in-memory buffer; leftover returned via {@code endBatch}</li>
 * <li>O(1) cache invalidation via {@link Host#getValidTargetsVersion()}
 *     monotonic stamp — no per-tick {@code List.equals} on 64 records</li>
 * </ul>
 *
 * <p>The Overloaded Power Supply additionally drives an OVERLOAD path that
 * shares this distributor's target cache pool via
 * {@link #resolveTargetAtIndex(int, ServerLevel)} and friends, so
 * cap-invalidation listeners are registered once per target across both
 * modes.
 *
 * <p>Connection validation (BE-presence checks, periodic sweeps, removing
 * connections whose target chunk has unloaded) is intentionally
 * <b>NOT</b> handled here — each host BE owns its own validation rules and
 * passes the already-validated list via {@link Host#getValidTargets()}.
 */
public final class WirelessEnergyDistributor {

    public enum Status {
        IDLE,
        APPFLUX_UNAVAILABLE,
        NO_GRID,
        NO_CONNECTIONS,
        NO_VALID_TARGETS,
        NO_NETWORK_FE,
        TARGET_UNSUPPORTED,
        TARGET_BLOCKED,
        ACTIVE
    }

    public interface Host {
        IManagedGridNode getMainNode();

        IActionSource actionSource();

        boolean isHostRemoved();

        /**
         * Targets already filtered by the host (BE present, chunk loaded, dim
         * accessible). The distributor does <b>not</b> re-validate; it only
         * detects list changes via {@link #getValidTargetsVersion()}.
         */
        List<WirelessEnergyAPI.Target> getValidTargets();

        /**
         * Monotonic version stamp; must increment whenever the result of
         * {@link #getValidTargets()} differs from the previous tick's. The
         * distributor uses this as an O(1) cache-invalidation key — supplying
         * a stale version will cause stale caches to persist.
         */
        int getValidTargetsVersion();

        /**
         * Optional Flux-Cell-aware backing storage (see
         * {@link BufferedMEStorage}). NORMAL distribution treats the cell as
         * the buffer when present, mirroring AE2's ME Chest pattern. Hosts
         * with no cell concept return {@code null} (default).
         */
        @Nullable
        default Supplier<MEStorage> getCellStorageSupplier() {
            return null;
        }

        /**
         * Optional callback fired by {@link BufferedMEStorage#endTick} after
         * the cell's in-memory state has been written back to its ItemStack
         * data component. Hosts without cells return {@code null}.
         */
        @Nullable
        default Runnable getCellPersistCallback() {
            return null;
        }
    }

    // ---- adaptive scheduling wheel ---------------------------------------

    private static final int ENERGY_DELAY_MAX = WirelessEnergyBackoff.MAX_DELAY;
    private static final int ENERGY_DELAY_MIN = WirelessEnergyBackoff.MIN_DELAY;
    /**
     * Wheel size rounded up to the next power of two so {@code (pointer +
     * delay) & ENERGY_WHEEL_SLOTS_MASK} replaces modulo division and a single
     * 32-bit {@link #activeSlotMask} tracks every non-empty slot in O(1).
     */
    private static final int ENERGY_WHEEL_SLOTS = 32;
    private static final int ENERGY_WHEEL_SLOTS_MASK = ENERGY_WHEEL_SLOTS - 1;
    private static final int ENERGY_WHEEL_INITIAL_CAPACITY = 32;
    private static final int INITIAL_CACHE_CAPACITY = 64;

    /**
     * Inline-int wheel slot. Stores raw int target indices (into
     * {@link #cachedValidTargets} / {@link #connectionTargetCaches}),
     * eliminating per-tick record accessor indirection and per-rebuild
     * {@code ScheduleEntry} allocations.
     */
    private static final class IntWheelSlot {
        int[] data = new int[ENERGY_WHEEL_INITIAL_CAPACITY];
        int size;

        void add(int i) {
            if (size >= data.length) {
                data = Arrays.copyOf(data, data.length << 1);
            }
            data[size++] = i;
        }

        void clear() {
            size = 0;
        }
    }

    private final Host host;
    private final Map<WirelessEnergyAPI.Target, BlockEnergyTargetCache> targetCachePool = new HashMap<>();

    private final IntWheelSlot[] normalEnergyWheel = new IntWheelSlot[ENERGY_WHEEL_SLOTS];
    {
        for (int i = 0; i < ENERGY_WHEEL_SLOTS; i++) {
            normalEnergyWheel[i] = new IntWheelSlot();
        }
    }
    private IntWheelSlot spareNormalWheelSlot = new IntWheelSlot();
    private final IntWheelSlot multiStepDueSlot = new IntWheelSlot();
    private final ReusableNormalBatch reusableNormalBatch = new ReusableNormalBatch();

    private final List<WirelessEnergyAPI.Target> cachedValidTargets = new ArrayList<>();
    private final Set<WirelessEnergyAPI.Target> cachedValidTargetSet = new HashSet<>();
    private int hostVersion = Integer.MIN_VALUE;
    /** Distributor-internal version: bumps when target list actually changes. */
    private int validTargetsVersion;
    private int normalWheelTargetsVersion = -1;
    private boolean normalWheelDirty = true;
    private final int coalescePhase = (System.identityHashCode(this) & 0x7FFFFFFF) % ENERGY_DELAY_MAX;
    private int normalWheelPointer;
    private int activeSlotMask;
    private long lastWheelGameTime = Long.MIN_VALUE;
    private int networkEmptyDelay = ENERGY_DELAY_MIN;
    private long networkEmptyUntilGameTime = Long.MIN_VALUE;

    private BlockEnergyTargetCache[] connectionTargetCaches = new BlockEnergyTargetCache[0];
    private long[] normalBatchDemand = new long[0];
    /**
     * Resolved energy target reference per due slot, cached during the
     * simulate pass so the modulate pass does not have to call
     * {@link BlockEnergyTargetCache#resolve} a second time.
     */
    private TargetAccess[] normalBatchEnergyTargets = new TargetAccess[0];

    @Nullable
    private IStorageService delegateStorageService;
    @Nullable
    private BufferedMEStorage bufferedStorage;
    @Nullable
    private BufferedStorageService storageProxy;
    @Nullable
    private IGridNode telemetryNode;
    @Nullable
    private Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeters;
    @Nullable
    private PowerTelemetry.Kind telemetryKind;

    private Status lastStatus = Status.IDLE;
    private long lastTransferAmount;

    public WirelessEnergyDistributor(Host host) {
        this.host = host;
    }

    // ---- public lifecycle ------------------------------------------------

    /**
     * Run a single NORMAL-mode tick. Pulls valid targets from {@link Host},
     * advances the scheduling wheel, batches the ME-network extract, and
     * distributes FE per due target. Returns {@code true} iff at least one
     * FE was actually delivered to a target.
     */
    public boolean tickNormal(ServerLevel serverLevel) {
        if (!AppFluxBridge.canUseEnergyHandler()) {
            enterIdleState(Status.APPFLUX_UNAVAILABLE, true);
            return false;
        }

        var mainNode = host.getMainNode();
        if (!mainNode.isActive() || mainNode.getGrid() == null) {
            setStatus(Status.NO_GRID);
            return false;
        }

        refreshTargets();
        if (cachedValidTargets.isEmpty()) {
            enterIdleState(host.getValidTargets().isEmpty()
                    ? Status.NO_CONNECTIONS
                    : Status.NO_VALID_TARGETS,
                    false);
            return false;
        }

        long gameTime = serverLevel.getGameTime();
        if (normalWheelDirty || normalWheelTargetsVersion != validTargetsVersion) {
            rebuildNormalWheel(gameTime);
        }

        if (lastWheelGameTime == gameTime) {
            return false;
        }
        if (gameTime < networkEmptyUntilGameTime) {
            int skippedSteps = lastWheelGameTime == Long.MIN_VALUE || gameTime < lastWheelGameTime
                    ? 1
                    : (int) Math.min(ENERGY_WHEEL_SLOTS, gameTime - lastWheelGameTime);
            lastWheelGameTime = gameTime;
            if (bufferedStorage != null) {
                bufferedStorage.advanceHistory(skippedSteps);
            }
            return false;
        }
        int steps = lastWheelGameTime == Long.MIN_VALUE || gameTime < lastWheelGameTime
                ? 1
                : (int) Math.min(ENERGY_WHEEL_SLOTS, gameTime - lastWheelGameTime);
        lastWheelGameTime = gameTime;

        IntWheelSlot due = advanceAndPollWheel(steps);
        if (due.size == 0) {
            if (bufferedStorage != null) {
                bufferedStorage.advanceHistory(steps);
            }
            return false;
        }

        BufferedStorageService proxy = ensureStorageProxy();
        BufferedMEStorage buffer = bufferedStorage;
        if (proxy == null || buffer == null) {
            requeueUnprocessed(due);
            setStatus(Status.NO_GRID);
            return false;
        }

        buffer.advanceHistory(steps);
        buffer.setCostMultiplier(1);
        setStatus(Status.IDLE);
        lastTransferAmount = 0L;

        boolean didWork;
        try {
            didWork = runNormalDue(serverLevel, buffer, due, gameTime);
        } finally {
            var feKey = AppFluxBridge.FE_KEY;
            if (feKey != null) {
                buffer.endTick(feKey, host.actionSource());
            }
        }
        return didWork;
    }

    /**
     * Refreshes the index-aligned target/cache snapshots from {@link Host}
     * if the host's version stamp has changed. Idempotent; safe to call
     * multiple times per tick. The Overloaded Power Supply's OVERLOAD path
     * calls this before {@link #resolveTargetAtIndex} to guarantee the
     * caches are aligned with the host's current connection list even when
     * NORMAL-mode {@link #tickNormal} hasn't run.
     */
    public void refreshTargets() {
        int version = host.getValidTargetsVersion();
        if (hostVersion == version) {
            return;
        }
        hostVersion = version;

        var fresh = host.getValidTargets();
        if (cachedValidTargets.equals(fresh)) {
            return;
        }

        cachedValidTargets.clear();
        cachedValidTargets.addAll(fresh);
        cachedValidTargetSet.clear();
        cachedValidTargetSet.addAll(fresh);
        validTargetsVersion++;
        rebuildConnectionState();
    }

    /**
     * Drop all per-tick state (status, scheduling wheel, target caches) and
     * optionally flush any cached FE back to the ME network. Hosts call this
     * on lifecycle boundaries: grid detach, connection-list mutation, mode
     * toggle, BE removal.
     */
    public void onStateChanged() {
        if (bufferedStorage != null) {
            flushBufferToNetwork();
        }
        cachedValidTargets.clear();
        cachedValidTargetSet.clear();
        hostVersion = Integer.MIN_VALUE;
        telemetryNode = null;
        telemetryMeters = null;
        telemetryKind = null;
        clearTargetCaches();
        resetNormalWheel();
        if (!AppFluxBridge.canUseEnergyHandler()) {
            setStatus(Status.APPFLUX_UNAVAILABLE);
        } else if (host.getValidTargets().isEmpty()) {
            setStatus(Status.NO_CONNECTIONS);
        } else {
            setStatus(Status.IDLE);
        }
        host.getMainNode().ifPresent((grid, node) -> grid.getTickManager().alertDevice(node));
    }

    /**
     * Attempt to refund to the current source. Refused FE stays in its persistent
     * node-owned escrow even if this distributor or the grid disappears.
     */
    public void flushBufferToNetwork() {
        var feKey = AppFluxBridge.FE_KEY;
        if (bufferedStorage == null) {
            return;
        }
        if (feKey != null && host.getMainNode().getGrid() != null
                && host.getMainNode().getGrid().getStorageService() == delegateStorageService) {
            bufferedStorage.flushAll(feKey, host.actionSource());
        }

    }

    public void persistCellCache() {
        var feKey = AppFluxBridge.FE_KEY;
        if (bufferedStorage != null && feKey != null) {
            bufferedStorage.flushAll(feKey, host.actionSource());
        }
    }

    /**
     * Reset all per-tick scratch state without altering status. Used by
     * hosts that own their own status state machine (e.g. the supply BE
     * during OVERLOAD short-circuits) to drop schedule-wheel entries
     * between tick attempts.
     *
     * <p>Target caches are intentionally <b>not</b> dropped here — they
     * are persistent across ticks and get rebuilt automatically by
     * {@link #refreshTargets()} the next time the host's
     * {@link Host#getValidTargetsVersion} actually changes. Clearing them
     * unconditionally here would orphan {@link #connectionTargetCaches}
     * (all-null entries) while the distributor still believes the host
     * snapshot is fresh, leading to an NPE in {@link #runNormalTick} when
     * the wheel rebuild walks {@code cachedValidTargets.size()} indices.
     */
    public void clearTickState(boolean flushBuffer) {
        resetNormalWheel();
        if (flushBuffer) {
            flushBufferToNetwork();
        }
    }

    /**
     * Bootstrap the per-tick BufferedMEStorage cycle: ensure the storage
     * proxy is current, advance the consumption history, and resync target
     * caches with the host. Used by the supply's OVERLOAD path which runs
     * its own dispatch loop on top of the distributor's caches.
     *
     * <p>Returns the live {@link BufferedMEStorage} or {@code null} if the
     * grid has gone away. Callers <b>must</b> call
     * {@link BufferedMEStorage#endTick} before returning from their tick.
     */
    @Nullable
    public BufferedMEStorage prepareTick() {
        BufferedStorageService proxy = ensureStorageProxy();
        BufferedMEStorage buffer = bufferedStorage;
        if (proxy == null || buffer == null) {
            return null;
        }
        buffer.advanceHistory();
        refreshTargets();
        return buffer;
    }

    // ---- public query API ------------------------------------------------

    public Status getStatus() {
        return lastStatus;
    }

    public long getLastTransferAmount() {
        return lastTransferAmount;
    }

    public long getBufferedEnergy() {
        return bufferedStorage != null ? bufferedStorage.getBufferedEnergy() : 0L;
    }

    @Nullable
    public BufferedMEStorage getBufferedStorage() {
        return bufferedStorage;
    }

    @Nullable
    public BufferedStorageService getStorageProxy() {
        return storageProxy;
    }

    /**
     * Distributor-internal version stamp; bumped whenever
     * {@link #cachedValidTargets} actually changes (after diffing the host's
     * snapshot). External index-aligned arrays (e.g. the supply's OVERLOAD
     * ticket-expiry array) should compare against this value to know when
     * to reset.
     */
    public int getValidTargetsVersion() {
        return validTargetsVersion;
    }

    public int getValidTargetCount() {
        return cachedValidTargets.size();
    }

    /**
     * O(1) estimate of ticks until the next scheduled wheel slot has targets.
     * Lets {@code IGridTickable} hosts modulate down to {@code SLOWER} while all
     * targets are backed off without missing active 1-tick consumers.
     */
    public int ticksUntilNextDue() {
        if (normalWheelDirty || normalWheelTargetsVersion != validTargetsVersion) {
            return ENERGY_DELAY_MIN;
        }
        int wheelDue;
        int mask = activeSlotMask;
        if (mask == 0) {
            wheelDue = ENERGY_DELAY_MAX;
        } else {
            int rotated = Integer.rotateRight(mask, (normalWheelPointer + 1) & ENERGY_WHEEL_SLOTS_MASK);
            wheelDue = Integer.numberOfTrailingZeros(rotated) + 1;
        }
        if (lastWheelGameTime != Long.MIN_VALUE && networkEmptyUntilGameTime > lastWheelGameTime) {
            long netWait = networkEmptyUntilGameTime - lastWheelGameTime;
            int clampedNet = netWait >= ENERGY_DELAY_MAX ? ENERGY_DELAY_MAX : (int) netWait;
            return Math.max(wheelDue, clampedNet);
        }
        return wheelDue;
    }

    public WirelessEnergyAPI.Target getValidTarget(int index) {
        return cachedValidTargets.get(index);
    }

    /**
     * Resolve the AppFlux energy handle at a given valid-target index, using
     * the distributor's listener-backed cache. Returns {@code null} if the
     * target BE is missing or doesn't expose an FE-compatible capability.
     */
    @Nullable
    public TargetAccess resolveTargetAtIndex(int index, ServerLevel serverLevel) {
        if (index < 0 || index >= cachedValidTargets.size()) {
            return null;
        }
        BlockEnergyTargetCache cache = connectionTargetCaches[index];
        return cache != null ? cache.resolve(serverLevel) : null;
    }

    /**
     * Mutator for hosts whose cost model differs from NORMAL (currently
     * only the supply's OVERLOAD mode, which doubles consumption to
     * {@code costMultiplier=2}). NORMAL ticks always reset to {@code 1}.
     */
    public void setCostMultiplier(int multiplier) {
        if (bufferedStorage != null) {
            bufferedStorage.setCostMultiplier(multiplier);
        }
    }

    public void setStatus(Status status) {
        lastStatus = status;
        if (status != Status.ACTIVE) {
            lastTransferAmount = 0L;
        }
    }

    /**
     * Record an active transfer originated outside the NORMAL pipeline (e.g.
     * the supply's OVERLOAD path). Sets status to {@link Status#ACTIVE} and
     * accumulates {@code amount} into the per-tick transfer total exposed
     * via {@link #getLastTransferAmount}.
     */
    public void recordActiveTransfer(long amount) {
        lastStatus = Status.ACTIVE;
        lastTransferAmount += amount;
    }

    /**
     * Record a verified FE receipt using the per-target cached telemetry meter,
     * avoiding per-call {@code DeviceLocation} / registry / {@code WeakHashMap}
     * lookups on the hot path.
     */
    public void recordTelemetryAtIndex(int index, long delivered, long serverTick) {
        if (delivered <= 0L || index < 0 || index >= cachedValidTargets.size()) {
            return;
        }
        BlockEnergyTargetCache cache = connectionTargetCaches[index];
        if (cache != null) {
            recordTelemetry(cache, delivered, serverTick);
        }
    }

    private void recordTelemetry(BlockEnergyTargetCache cache, long delivered, long serverTick) {
        if (delivered <= 0L) {
            return;
        }
        var meters = ensureTelemetryMeters();
        var kind = telemetryKind;
        if (meters == null || kind == null) {
            return;
        }
        var meter = cache.telemetryMeter;
        if (!PowerTelemetry.live(meter, serverTick) || cache.telemetryMeterOwner != meters) {
            var key = cache.telemetryKey(kind);
            cache.telemetryMeter = meter = PowerTelemetry.meterFor(meters, key, serverTick);
            cache.telemetryMeterOwner = meters;
        }
        PowerTelemetry.record(meter, delivered, serverTick);
    }

    @Nullable
    private Map<PowerTelemetry.Key, PowerTelemetry.Meter> ensureTelemetryMeters() {
        IGridNode currentNode = host.getMainNode().getNode();
        if (currentNode == null) {
            telemetryNode = null;
            telemetryMeters = null;
            telemetryKind = null;
            return null;
        }
        if (telemetryNode != currentNode || telemetryMeters == null || telemetryKind == null) {
            telemetryNode = currentNode;
            telemetryKind = PowerTelemetry.kindForNode(currentNode, false);
            telemetryMeters = telemetryKind != null ? PowerTelemetry.sourceMeters(currentNode) : null;
        }
        return telemetryMeters;
    }

    // ---- NORMAL tick implementation -------------------------------------

    /** Prepared NORMAL work; hosts supply lifecycle checks and scheduling, not another FE sender. */
    interface NormalBatch {
        int size();
        long demand(int index);
        @Nullable TargetAccess target(int index);
        void transferred(int index, long amount);
        void noEnergy(int index);
        default boolean canContinue() { return true; }
        default void failed(int index, RuntimeException failure) { throw failure; }
    }

    static long simulateNormalDemand(TargetAccess target) {
        long limit = Math.max(0L, AppFluxBridge.TRANSFER_RATE);
        return Math.min(limit, AppFluxBridge.simulateTarget(target, limit));
    }

    /**
     * Shared by NORMAL power supplies, interfaces and controller endpoints.
     * Callers finish/refund the batch in finally, using their current-grid guard.
     */
    static long dispatchNormalBatch(BufferedMEStorage buffer, IActionSource source, long requested,
                                    NormalBatch batch) {
        long remaining = requested > 0 ? buffer.beginMemoryBatch(AppFluxBridge.FE_KEY, requested, source) : 0;
        long total = 0;
        for (int i = 0; i < batch.size() && batch.canContinue(); i++) {
            long demand = batch.demand(i);
            if (demand <= 0) { batch.transferred(i, 0); continue; }
            if (remaining <= 0) { batch.noEnergy(i); continue; }
            try {
                var target = batch.target(i);
                long delivered = target == null ? 0 : AppFluxBridge.sendToTargetKnownDemandUnmeasured(
                        target, buffer, source, Math.min(demand, remaining));
                remaining -= delivered;
                total += delivered;
                batch.transferred(i, delivered);
            } catch (RuntimeException failure) {
                batch.failed(i, failure);
                // A throwing receiver may have moved part of the batch into quarantine.
                remaining = Math.min(remaining, buffer.getBufferedEnergy());
            }
        }
        return total;
    }

    private final class ReusableNormalBatch implements NormalBatch {
        int dueSize;
        int[] dueData;
        long[] demands;
        TargetAccess[] resolvedTargets;
        BlockEnergyTargetCache[] caches;
        long serverTick;
        long gameTime;
        boolean sawNoEnergy;

        @Override public int size() { return dueSize; }
        @Override public long demand(int i) { return demands[i]; }
        @Override public TargetAccess target(int i) { return resolvedTargets[i]; }
        @Override public void noEnergy(int i) {
            sawNoEnergy = true;
            adjustAndScheduleNormalEntry(dueData[i], 0L, gameTime);
            updateIdleFailureStatus(false, false);
        }
        @Override public void transferred(int i, long pushed) {
            int targetIdx = dueData[i];
            if (pushed > 0L) {
                lastStatus = Status.ACTIVE;
                lastTransferAmount += pushed;
                recordTelemetry(caches[targetIdx], pushed, serverTick);
            }
            adjustAndScheduleNormalEntry(targetIdx, pushed, gameTime);
        }
    }

    private boolean runNormalDue(ServerLevel serverLevel, BufferedMEStorage buffer, IntWheelSlot due, long gameTime) {
        int dueSize = due.size;
        int[] dueData = due.data;
        BlockEnergyTargetCache[] caches = connectionTargetCaches;

        var feKey = AppFluxBridge.FE_KEY;
        if (feKey == null || storageProxy == null) {
            requeueUnprocessed(due);
            return false;
        }

        ensureNormalBatchCapacity(dueSize);
        long[] demands = normalBatchDemand;
        TargetAccess[] resolvedTargets = normalBatchEnergyTargets;
        long totalDemand = 0L;
        for (int i = 0; i < dueSize; i++) {
            BlockEnergyTargetCache cache = caches[dueData[i]];
            TargetAccess energyTarget = cache.resolve(serverLevel);
            resolvedTargets[i] = energyTarget;
            long demand = 0L;
            if (energyTarget != null) {
                demand = simulateNormalDemand(energyTarget);
            }
            demands[i] = demand;
            totalDemand = demand > Long.MAX_VALUE - totalDemand ? Long.MAX_VALUE : totalDemand + demand;
        }

        if (totalDemand <= 0L) {
            for (int i = 0; i < dueSize; i++) {
                adjustAndScheduleNormalEntry(dueData[i], 0L, gameTime);
                resolvedTargets[i] = null;
            }
            due.size = 0;
            // No simulate demand: targets full / wrong face / no cap — not an ME extract failure.
            updateIdleFailureStatus(false, true);
            return false;
        }

        IActionSource src = host.actionSource();
        var batch = reusableNormalBatch;
        batch.dueSize = dueSize;
        batch.dueData = dueData;
        batch.demands = demands;
        batch.resolvedTargets = resolvedTargets;
        batch.caches = caches;
        batch.serverTick = serverLevel.getServer().getTickCount();
        batch.gameTime = gameTime;
        batch.sawNoEnergy = false;
        boolean didWork;
        try {
            didWork = dispatchNormalBatch(buffer, src, totalDemand, batch) > 0;
        } finally {
            buffer.endBatch(feKey, src);
            Arrays.fill(resolvedTargets, 0, dueSize, null);
            batch.dueData = null;
            batch.demands = null;
            batch.resolvedTargets = null;
            batch.caches = null;
            due.size = 0;
        }

        if (didWork) {
            networkEmptyDelay = ENERGY_DELAY_MIN;
            networkEmptyUntilGameTime = Long.MIN_VALUE;
        } else if (batch.sawNoEnergy) {
            networkEmptyDelay = WirelessEnergyBackoff.nextDelay(networkEmptyDelay, false);
            networkEmptyUntilGameTime = gameTime + networkEmptyDelay;
        }

        if (!didWork && lastStatus == Status.IDLE) {
            setStatus(Status.TARGET_BLOCKED);
        }
        return didWork;
    }

    private void enterIdleState(Status status, boolean flushBuffer) {
        // Target caches and the per-target cap listeners are deliberately
        // kept across idle transitions so that AppFlux availability /
        // empty-target cycles don't churn the listener registrations and
        // (more importantly) don't strand connectionTargetCaches[] in an
        // all-null state while refreshTargets() believes the host
        // snapshot is fresh — see clearTickState() rationale.
        resetNormalWheel();
        if (flushBuffer) {
            flushBufferToNetwork();
        }
        setStatus(status);
    }

    // ---- target cache pool ----------------------------------------------

    /**
     * Per-target lazy cache of the resolved AppFlux energy handle plus a
     * {@link ICapabilityInvalidationListener} hook. The listener is
     * registered once with each {@link ServerLevel} this target lives in
     * (NeoForge holds it weakly), so when this cache is dropped from
     * {@link #targetCachePool} it gets GC'd and silently unregisters.
     */
    public final class BlockEnergyTargetCache implements ICapabilityInvalidationListener {
        private final WirelessEnergyAPI.Target target;
        /** Per-target NORMAL-mode adaptive schedule delay (1..20 ticks). */
        int scheduleDelay = ENERGY_DELAY_MIN;
        @Nullable
        private BlockEntity blockEntity;
        @Nullable
        private TargetAccess energyTarget;
        @Nullable
        private ServerLevel registeredLevel;
        @Nullable
        private PowerTelemetry.Key telemetryKey;
        @Nullable
        private PowerTelemetry.Kind telemetryKeyKind;
        @Nullable
        private PowerTelemetry.Meter telemetryMeter;
        @Nullable
        private Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeterOwner;

        private BlockEnergyTargetCache(WirelessEnergyAPI.Target target) {
            this.target = target;
        }

        private PowerTelemetry.Key telemetryKey(PowerTelemetry.Kind kind) {
            var key = telemetryKey;
            if (key == null || telemetryKeyKind != kind) {
                key = new PowerTelemetry.Key(kind,
                        new PowerTelemetry.Target(target.dimension().identifier().toString(),
                                target.pos(), target.face().ordinal()),
                        null);
                telemetryKey = key;
                telemetryKeyKind = kind;
            }
            return key;
        }

        @Override
        public boolean onInvalidate() {
            if (host.isHostRemoved()) {
                blockEntity = null;
                energyTarget = null;
                registeredLevel = null;
                return false;
            }
            blockEntity = null;
            energyTarget = null;
            scheduleDelay = ENERGY_DELAY_MIN;
            return true;
        }

        @Nullable
        TargetAccess resolve(ServerLevel providerLevel) {
            if (energyTarget != null && blockEntity != null && !blockEntity.isRemoved()) {
                return energyTarget;
            }

            ServerLevel targetLevel = WirelessEnergyAPI.resolveLevel(providerLevel.getServer(), target);
            if (targetLevel == null) {
                blockEntity = null;
                energyTarget = null;
                return null;
            }

            BlockEntity currentBlockEntity = targetLevel.getBlockEntity(target.pos());
            if (currentBlockEntity == null) {
                ensureRegistered(targetLevel);
                blockEntity = null;
                energyTarget = null;
                return null;
            }

            ensureRegistered(targetLevel);
            blockEntity = currentBlockEntity;

            Supplier<IGrid> gridSupplier = () -> host.getMainNode().getGrid();
            Object capCache = WirelessEnergyAPI.resolveCapCache(providerLevel, target, gridSupplier);
            if (capCache == null) {
                energyTarget = null;
                return null;
            }

            TargetAccess resolved = WirelessEnergyAPI.resolveEnergyTarget(capCache, target.face());
            energyTarget = resolved;
            return resolved;
        }

        private void ensureRegistered(ServerLevel targetLevel) {
            if (registeredLevel == targetLevel) {
                return;
            }
            targetLevel.registerCapabilityListener(target.pos(), this);
            registeredLevel = targetLevel;
        }
    }

    private void rebuildConnectionState() {
        int n = cachedValidTargets.size();
        targetCachePool.keySet().retainAll(cachedValidTargetSet);

        if (connectionTargetCaches.length < n) {
            connectionTargetCaches = new BlockEnergyTargetCache[Math.max(n, INITIAL_CACHE_CAPACITY)];
        }
        for (int i = 0; i < n; i++) {
            connectionTargetCaches[i] = targetCachePool.computeIfAbsent(
                    cachedValidTargets.get(i), BlockEnergyTargetCache::new);
        }
        for (int i = n; i < connectionTargetCaches.length; i++) {
            connectionTargetCaches[i] = null;
        }

        normalWheelDirty = true;
    }

    private void clearTargetCaches() {
        targetCachePool.clear();
        if (connectionTargetCaches.length > 0) {
            Arrays.fill(connectionTargetCaches, null);
        }
    }

    // ---- scheduling wheel -----------------------------------------------

    private IntWheelSlot advanceAndPollWheel(int steps) {
        if (steps <= 1) {
            normalWheelPointer = (normalWheelPointer + 1) & ENERGY_WHEEL_SLOTS_MASK;
            int bit = 1 << normalWheelPointer;
            if ((activeSlotMask & bit) == 0) {
                spareNormalWheelSlot.size = 0;
                return spareNormalWheelSlot;
            }
            activeSlotMask &= ~bit;
            IntWheelSlot slot = normalEnergyWheel[normalWheelPointer];
            IntWheelSlot spare = spareNormalWheelSlot;
            spare.size = 0;
            normalEnergyWheel[normalWheelPointer] = spare;
            spareNormalWheelSlot = slot;
            return slot;
        }

        IntWheelSlot collected = multiStepDueSlot;
        collected.size = 0;
        for (int step = 0; step < steps; step++) {
            normalWheelPointer = (normalWheelPointer + 1) & ENERGY_WHEEL_SLOTS_MASK;
            int bit = 1 << normalWheelPointer;
            if ((activeSlotMask & bit) == 0) {
                continue;
            }
            activeSlotMask &= ~bit;
            IntWheelSlot slot = normalEnergyWheel[normalWheelPointer];
            int count = slot.size;
            int[] src = slot.data;
            for (int i = 0; i < count; i++) {
                collected.add(src[i]);
            }
            slot.size = 0;
        }
        return collected;
    }

    private void addToWheelSlot(int slotIndex, int targetIndex) {
        IntWheelSlot ws = normalEnergyWheel[slotIndex];
        int[] data = ws.data;
        int size = ws.size;
        if (size >= data.length) {
            data = Arrays.copyOf(data, data.length << 1);
            ws.data = data;
        }
        data[size] = targetIndex;
        ws.size = size + 1;
        activeSlotMask |= (1 << slotIndex);
    }

    private void requeueUnprocessed(IntWheelSlot due) {
        int[] data = due.data;
        int size = due.size;
        for (int i = 0; i < size; i++) {
            scheduleNormalEntry(data[i]);
        }
        due.size = 0;
    }

    private void scheduleNormalEntry(int targetIndex) {
        int delay = connectionTargetCaches[targetIndex].scheduleDelay;
        int slot = (normalWheelPointer + delay) & ENERGY_WHEEL_SLOTS_MASK;
        addToWheelSlot(slot, targetIndex);
    }

    private void rebuildNormalWheel(long gameTime) {
        for (var slot : normalEnergyWheel) {
            slot.clear();
        }
        spareNormalWheelSlot.clear();
        multiStepDueSlot.clear();
        normalWheelPointer = 0;
        activeSlotMask = 0;
        int size = cachedValidTargets.size();
        for (int i = 0; i < size; i++) {
            // Stagger across the 1..20 tick window so all targets are visited promptly
            // without bunching into a single tick.
            int initialSlot = (normalWheelPointer + 1 + (i % ENERGY_DELAY_MAX)) & ENERGY_WHEEL_SLOTS_MASK;
            addToWheelSlot(initialSlot, i);
        }
        normalWheelTargetsVersion = validTargetsVersion;
        normalWheelDirty = false;
        lastWheelGameTime = gameTime - 1L;
        networkEmptyDelay = ENERGY_DELAY_MIN;
        networkEmptyUntilGameTime = Long.MIN_VALUE;
    }

    private void resetNormalWheel() {
        for (var slot : normalEnergyWheel) {
            slot.clear();
        }
        normalBatchDemand = new long[0];
        normalBatchEnergyTargets = new TargetAccess[0];
        spareNormalWheelSlot.clear();
        multiStepDueSlot.clear();
        normalWheelPointer = 0;
        activeSlotMask = 0;
        lastWheelGameTime = Long.MIN_VALUE;
        networkEmptyDelay = ENERGY_DELAY_MIN;
        networkEmptyUntilGameTime = Long.MIN_VALUE;
        normalWheelTargetsVersion = -1;
        normalWheelDirty = true;
    }

    private void ensureNormalBatchCapacity(int size) {
        if (normalBatchDemand.length < size) {
            normalBatchDemand = new long[size];
            normalBatchEnergyTargets = new TargetAccess[size];
        }
    }

    private void adjustAndScheduleNormalEntry(int targetIndex, long pushed, long gameTime) {
        BlockEnergyTargetCache cache = connectionTargetCaches[targetIndex];
        int prevDelay = cache.scheduleDelay;
        int delay = WirelessEnergyBackoff.nextDelay(prevDelay, pushed > 0L);
        cache.scheduleDelay = delay;
        int scheduleSteps = delay;
        if (delay == ENERGY_DELAY_MAX && prevDelay < ENERGY_DELAY_MAX) {
            // Timer coalescing: align deep-sleeping targets of the same BE onto a
            // single per-BE staggered phase so idle IGridTickable hosts can genuinely
            // slow down instead of waking every tick for scattered full machines.
            scheduleSteps = WirelessEnergyBackoff.alignedPhaseSteps(gameTime, coalescePhase);
        }
        int slot = (normalWheelPointer + scheduleSteps) & ENERGY_WHEEL_SLOTS_MASK;
        addToWheelSlot(slot, targetIndex);
    }

    // ---- storage proxy lifecycle ----------------------------------------

    @Nullable
    private BufferedStorageService ensureStorageProxy() {
        var grid = host.getMainNode().getGrid();
        if (grid == null) {
            // Grid gone: flush whatever cache we still hold to the OLD
            // delegate before dropping references, otherwise extracted FE
            // is silently deleted.
            flushBufferToNetwork();
            delegateStorageService = null;
            bufferedStorage = null;
            storageProxy = null;
            return null;
        }

        IStorageService storageService = grid.getStorageService();
        if (storageProxy == null || bufferedStorage == null || delegateStorageService != storageService) {
            if (bufferedStorage != null) {
                flushBufferToNetwork();
            }
            bufferedStorage = new BufferedMEStorage(
                    new GuardedEnergyStorage(storageService.getInventory(),
                            () -> host.getMainNode().getGrid() == grid && !host.isHostRemoved()),
                    host.getCellStorageSupplier(),
                    host.getCellPersistCallback(),
                    grid.getService(WirelessEnergyGridService.class).escrow(host.getMainNode().getNode()));
            storageProxy = new BufferedStorageService(storageService, bufferedStorage);
            delegateStorageService = storageService;
        }

        return storageProxy;
    }

    // ---- status helpers --------------------------------------------------

    /**
     * @param targetSideFailure if {@code true}, the idle tick failed because
     *                          targets would not accept (simulate=0 or push
     *                          refused); if {@code false}, {@code beginMemoryBatch}
     *                          could not pull FE from the ME network.
     */
    private void updateIdleFailureStatus(boolean didWork, boolean targetSideFailure) {
        if (didWork || lastStatus != Status.IDLE) {
            return;
        }
        setStatus(targetSideFailure ? Status.TARGET_BLOCKED : Status.NO_NETWORK_FE);
    }
}
