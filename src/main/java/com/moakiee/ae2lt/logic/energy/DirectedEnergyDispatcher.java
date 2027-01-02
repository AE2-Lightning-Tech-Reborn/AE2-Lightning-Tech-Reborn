package com.moakiee.ae2lt.logic.energy;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.IManagedGridNode;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import com.moakiee.ae2lt.logic.management.PowerTelemetry;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener;
import org.jetbrains.annotations.Nullable;

/**
 * Escrow-backed, adaptive-backoff single-target FE dispatcher for directed
 * normal-mode hosts (e.g. Overloaded ME Interface with an explicit target face).
 *
 * <p>Aligns directed normal-mode energy output with {@link WirelessEnergyDistributor}:
 * <ul>
 *   <li>Shared {@link WirelessEnergyBackoff} (1t immediate wake-up, gentle exponential
 *       backoff up to 20t when full/blocked/unpowered)</li>
 *   <li>Listener-backed capability cache with instant wake-up on invalidation</li>
 *   <li>{@link EnergyEscrow} + {@link GuardedEnergyStorage} + {@link BufferedMEStorage}
 *       conservation guard</li>
 *   <li>Cached {@link PowerTelemetry.Meter} handle (zero per-tick registry/location allocations)</li>
 * </ul>
 */
public final class DirectedEnergyDispatcher implements ICapabilityInvalidationListener {

    private final IManagedGridNode mainNode;
    private final IActionSource actionSource;
    private final BooleanSupplier isHostRemoved;

    @Nullable private ServerLevel cachedLevel;
    @Nullable private Direction cachedDirection;
    @Nullable private BlockPos cachedHostPos;
    @Nullable private Object capCache;
    @Nullable private WeakReference<BlockEntity> targetBeRef;
    @Nullable private TargetAccess cachedTarget;
    private boolean invalidated = true;

    private int scheduleDelay = WirelessEnergyBackoff.MIN_DELAY;
    private long nextAttemptGameTime = Long.MIN_VALUE;

    @Nullable private IStorageService delegateStorageService;
    @Nullable private BufferedMEStorage bufferedStorage;

    @Nullable private IGridNode telemetryNode;
    @Nullable private Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeters;
    @Nullable private PowerTelemetry.Kind telemetryKind;
    @Nullable private PowerTelemetry.Key telemetryKey;
    @Nullable private PowerTelemetry.Meter telemetryMeter;
    @Nullable private Map<PowerTelemetry.Key, PowerTelemetry.Meter> telemetryMeterOwner;

    public DirectedEnergyDispatcher(
            IManagedGridNode mainNode,
            IActionSource actionSource,
            BooleanSupplier isHostRemoved) {
        this.mainNode = mainNode;
        this.actionSource = actionSource;
        this.isHostRemoved = isHostRemoved;
    }

    @Override
    public boolean onInvalidate() {
        if (isHostRemoved.getAsBoolean()) {
            clearTargetCacheOnly();
            return false;
        }
        invalidated = true;
        cachedTarget = null;
        targetBeRef = null;
        wakeUp();
        return true;
    }

    public void wakeUp() {
        scheduleDelay = WirelessEnergyBackoff.MIN_DELAY;
        nextAttemptGameTime = Long.MIN_VALUE;
    }

    public void tick(ServerLevel sl, BlockPos hostPos, Direction targetDir) {
        if (!AppFluxBridge.canUseEnergyHandler() || AppFluxBridge.FE_KEY == null) {
            return;
        }
        if (!mainNode.isActive() || mainNode.getGrid() == null) {
            return;
        }

        boolean targetChanged = capCache == null || cachedLevel != sl
                || cachedDirection != targetDir || !hostPos.equals(cachedHostPos);
        if (targetChanged) {
            resetTargetLocation(sl, hostPos, targetDir);
        }

        long gameTime = sl.getGameTime();
        if (gameTime < nextAttemptGameTime) {
            return;
        }

        TargetAccess target = resolve(sl, hostPos, targetDir);
        if (target == null) {
            backoff(gameTime);
            return;
        }

        long demand = WirelessEnergyDistributor.simulateNormalDemand(target);
        if (demand <= 0L) {
            backoff(gameTime);
            return;
        }

        BufferedMEStorage buffer = ensureBufferedStorage();
        if (buffer == null) {
            backoff(gameTime);
            return;
        }

        var feKey = AppFluxBridge.FE_KEY;
        long accepted = 0L;
        try {
            long pulled = buffer.beginMemoryBatch(feKey, demand, actionSource);
            if (pulled > 0L) {
                accepted = AppFluxBridge.sendToTargetKnownDemandUnmeasured(target, buffer, actionSource, pulled);
            }
        } finally {
            var currentGrid = mainNode.getGrid();
            if (currentGrid != null && currentGrid.getStorageService() == delegateStorageService) {
                buffer.endBatch(feKey, actionSource);
            }
        }

        if (accepted > 0L) {
            recordTelemetry(mainNode.getNode(), accepted, sl.getServer().getTickCount());
            scheduleDelay = WirelessEnergyBackoff.nextDelay(scheduleDelay, true);
            nextAttemptGameTime = gameTime + scheduleDelay;
        } else {
            backoff(gameTime);
        }
    }

    public void flushBufferToNetwork() {
        var feKey = AppFluxBridge.FE_KEY;
        if (bufferedStorage == null) {
            return;
        }
        var grid = mainNode.getGrid();
        if (feKey != null && grid != null && grid.getStorageService() == delegateStorageService) {
            bufferedStorage.flushAll(feKey, actionSource);
        }
    }

    public void clear() {
        flushBufferToNetwork();
        clearTargetCacheOnly();
        delegateStorageService = null;
        bufferedStorage = null;
        telemetryNode = null;
        telemetryMeters = null;
        telemetryKind = null;
        telemetryKey = null;
        telemetryMeter = null;
        telemetryMeterOwner = null;
        wakeUp();
    }

    private void backoff(long gameTime) {
        scheduleDelay = WirelessEnergyBackoff.nextDelay(scheduleDelay, false);
        nextAttemptGameTime = gameTime + scheduleDelay;
    }

    private void resetTargetLocation(ServerLevel sl, BlockPos hostPos, Direction targetDir) {
        clearTargetCacheOnly();
        cachedLevel = sl;
        cachedDirection = targetDir;
        cachedHostPos = hostPos.immutable();
        capCache = AppFluxBridge.createCapCache(sl, cachedHostPos, () -> null);
        sl.registerCapabilityListener(cachedHostPos.relative(targetDir), this);
        telemetryKey = null;
        telemetryMeter = null;
        telemetryMeterOwner = null;
        invalidated = true;
        wakeUp();
    }

    private void clearTargetCacheOnly() {
        cachedLevel = null;
        cachedDirection = null;
        cachedHostPos = null;
        capCache = null;
        targetBeRef = null;
        cachedTarget = null;
        invalidated = true;
    }

    @Nullable
    private TargetAccess resolve(ServerLevel sl, BlockPos hostPos, Direction targetDir) {
        if (!invalidated && cachedTarget != null) {
            var cachedBe = targetBeRef != null ? targetBeRef.get() : null;
            if (cachedBe != null && !cachedBe.isRemoved()) {
                return cachedTarget;
            }
        }
        invalidated = false;
        var target = WirelessEnergyAPI.resolveEnergyTarget(capCache, targetDir.getOpposite());
        var targetBe = sl.getBlockEntity(hostPos.relative(targetDir));
        if (targetBe != null) {
            targetBeRef = new WeakReference<>(targetBe);
            cachedTarget = target;
        } else {
            targetBeRef = null;
            cachedTarget = null;
        }
        return target;
    }

    @Nullable
    private BufferedMEStorage ensureBufferedStorage() {
        IGrid grid = mainNode.getGrid();
        IGridNode node = mainNode.getNode();
        if (grid == null || node == null) {
            flushBufferToNetwork();
            delegateStorageService = null;
            bufferedStorage = null;
            return null;
        }
        IStorageService storageService = grid.getStorageService();
        if (bufferedStorage == null || delegateStorageService != storageService) {
            if (bufferedStorage != null) {
                flushBufferToNetwork();
            }
            bufferedStorage = new BufferedMEStorage(
                    new GuardedEnergyStorage(storageService.getInventory(),
                            () -> mainNode.getGrid() == grid && !isHostRemoved.getAsBoolean()),
                    null,
                    null,
                    grid.getService(WirelessEnergyGridService.class).escrow(node));
            delegateStorageService = storageService;
        }
        return bufferedStorage;
    }

    private void recordTelemetry(@Nullable IGridNode node, long delivered, long serverTick) {
        if (node == null || delivered <= 0L || cachedLevel == null || cachedHostPos == null || cachedDirection == null) {
            return;
        }
        if (telemetryNode != node || telemetryMeters == null || telemetryKind == null) {
            telemetryNode = node;
            telemetryKind = PowerTelemetry.kindForNode(node, false);
            telemetryMeters = telemetryKind != null ? PowerTelemetry.sourceMeters(node) : null;
            telemetryKey = null;
            telemetryMeter = null;
            telemetryMeterOwner = null;
        }
        if (telemetryMeters == null || telemetryKind == null) {
            return;
        }
        var meter = telemetryMeter;
        if (!PowerTelemetry.live(meter, serverTick) || telemetryMeterOwner != telemetryMeters) {
            if (telemetryKey == null) {
                telemetryKey = new PowerTelemetry.Key(
                        telemetryKind,
                        new PowerTelemetry.Target(
                                cachedLevel.dimension().identifier().toString(),
                                cachedHostPos.relative(cachedDirection),
                                cachedDirection.getOpposite().ordinal()),
                        null);
            }
            telemetryMeter = meter = PowerTelemetry.meterFor(telemetryMeters, telemetryKey, serverTick);
            telemetryMeterOwner = telemetryMeters;
        }
        PowerTelemetry.record(meter, delivered, serverTick);
    }
}
