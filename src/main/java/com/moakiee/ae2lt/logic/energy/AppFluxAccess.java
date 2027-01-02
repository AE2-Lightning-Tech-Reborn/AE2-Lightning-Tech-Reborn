package com.moakiee.ae2lt.logic.energy;

import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.BlockCapability;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.networking.storage.IStorageService;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageCells;

import com.glodblock.github.appflux.api.IFluxCell;
import com.glodblock.github.appflux.common.me.cell.FluxCellInventory;
import com.glodblock.github.appflux.common.me.energy.EnergyCapCache;
import com.glodblock.github.appflux.common.me.key.FluxKey;
import com.glodblock.github.appflux.common.me.key.type.EnergyType;
import com.glodblock.github.appflux.config.AFConfig;

import sonar.fluxnetworks.api.energy.IFNEnergyStorage;

/**
 * Direct access to Applied Flux APIs. This class is ONLY loaded when AppFlux
 * is present at runtime — the JVM's lazy class loading ensures that importing
 * AppFlux types here never triggers a {@link NoClassDefFoundError} as long as
 * callers guard access behind the {@code LOADED} check in
 * {@link AppFluxBridge}.
 */
final class AppFluxAccess {

    static final AEKey FE_KEY = FluxKey.of(EnergyType.FE);

    static final long TRANSFER_RATE;
    private static final boolean FLUX_NETWORKS_LOADED;

    static {
        long rate = AFConfig.getFluxAccessorIO();
        TRANSFER_RATE = rate == 0L ? Long.MAX_VALUE : Math.max(0L, rate);
        FLUX_NETWORKS_LOADED = isClassPresent("sonar.fluxnetworks.api.energy.IFNEnergyStorage");
    }

    static boolean isFluxCell(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof IFluxCell;
    }

    @Nullable
    static Object createCapCache(ServerLevel level, BlockPos pos,
                                 Supplier<IGrid> gridSupplier) {
        return new EnergyCapCache(level, pos, gridSupplier);
    }

    @Nullable
    static TargetAccess resolveEnergyTarget(Object energyCapCache, Direction side) {
        if (!(energyCapCache instanceof EnergyCapCache cache)) {
            return null;
        }
        TargetAccess delegate = resolveUnmeasuredTarget(cache, side);
        if (delegate == null) return null;
        var location = (com.moakiee.ae2lt.mixin.appflux.EnergyCapCacheAccessor) cache;
        var targetLocation = new com.moakiee.ae2lt.logic.management.PowerTelemetry.Target(
                location.ae2lt$world().dimension().identifier().toString(), location.ae2lt$pos().relative(side), side.getOpposite().ordinal());
        return new TargetAccess() {
            public long simulateReceive(long max) { return delegate.simulateReceive(max); }
            public long receive(long amount) { return delegate.receive(amount); }
            public java.util.OptionalLong storedEnergyFe() { return delegate.storedEnergyFe(); }
            public com.moakiee.ae2lt.logic.management.PowerTelemetry.Target telemetryTarget() { return targetLocation; }
        };
    }

    private static TargetAccess resolveUnmeasuredTarget(EnergyCapCache cache, Direction side) {
        TargetAccess target = resolveFluxNetworkTarget(cache, side);
        if (target != null) {
            return target;
        }
        var nativeEnergy = cache.getEnergyCap(Capabilities.Energy.BLOCK, side);
        return nativeEnergy != null ? new NativeFeTarget(nativeEnergy) : null;
    }

    static long simulateTarget(@Nullable TargetAccess access, long maxFe) {
        return access != null && maxFe > 0L
                ? Math.max(0L, access.simulateReceive(maxFe))
                : 0L;
    }

    static long sendToTarget(@Nullable TargetAccess access, IStorageService storage,
                             IActionSource source, long maxFe) {
        if (access == null || maxFe <= 0L) {
            return 0L;
        }

        long requested = Math.max(0L, access.simulateReceive(maxFe));
        if (requested <= 0L) {
            return 0L;
        }

        long extracted = storage.getInventory().extract(
                FE_KEY, Math.min(requested, maxFe), Actionable.MODULATE, source);
        if (extracted <= 0L) {
            return 0L;
        }

        if (storage.getInventory() instanceof BufferedMEStorage buffered) {
            return deliverWithReceipt(access, buffered, extracted);
        }
        long accepted = Math.min(extracted, Math.max(0L, access.receive(extracted)));
        long leftover = extracted - accepted;
        if (leftover > 0L) storage.getInventory().insert(FE_KEY, leftover, Actionable.MODULATE, source);
        return accepted;
    }

    static long sendToTargetKnownDemand(@Nullable TargetAccess access, IStorageService storage,
                                        IActionSource source, long requested) {
        if (access == null || requested <= 0L) {
            return 0L;
        }

        long extracted = storage.getInventory().extract(
                FE_KEY, requested, Actionable.MODULATE, source);
        if (extracted <= 0L) {
            return 0L;
        }

        if (storage.getInventory() instanceof BufferedMEStorage buffered) {
            return deliverWithReceipt(access, buffered, extracted);
        }
        long accepted = Math.min(extracted, Math.max(0L, access.receive(extracted)));
        long leftover = extracted - accepted;
        if (leftover > 0L) storage.getInventory().insert(FE_KEY, leftover, Actionable.MODULATE, source);
        return accepted;
    }

    /**
     * Direct-buffer variant of {@link #sendToTargetKnownDemand(TargetAccess, IStorageService, IActionSource, long)}
     * for callers that already hold a {@link BufferedMEStorage} reference (the
     * NORMAL-mode tickNormal hot path). Skips the {@code IStorageService.getInventory()}
     * interface dispatch — JIT cannot always devirt that across modules and
     * each NORMAL modulate-pass iteration would otherwise spend ~5 ns there.
     */
    static long sendToTargetKnownDemand(@Nullable TargetAccess access, BufferedMEStorage buffer,
                                        IActionSource source, long requested) {
        if (access == null || requested <= 0L) {
            return 0L;
        }

        long extracted = buffer.extract(FE_KEY, requested, Actionable.MODULATE, source);
        if (extracted <= 0L) {
            return 0L;
        }

        return deliverWithReceipt(access, buffer, extracted);
    }

    static long sendToTargetRepeatedOptimistic(@Nullable TargetAccess access, BufferedMEStorage buffer,
                                              IActionSource source, long maxFe, int maxCalls) {
        return sendToTargetRepeatedOptimistic(access, buffer, source, maxFe, maxCalls, 0L, null);
    }

    /**
     * Repeated optimistic push with an optional per-call acceptance hint.
     *
     * <p>When {@code initialCallHint > 0}, probes up to {@code min(maxFe, 2 * hint)}
     * on the first call to detect capacity upgrades immediately, then locks to the
     * observed per-call acceptance limit so remaining calls stay inside a single
     * cell extraction without bouncing the entire cell through escrow every iteration.
     */
    static long sendToTargetRepeatedOptimistic(@Nullable TargetAccess access, BufferedMEStorage buffer,
                                              IActionSource source, long maxFe, int maxCalls,
                                              long initialCallHint, @Nullable AppFluxBridge.DirectSendFeedback feedback) {
        if (access == null || maxFe <= 0L || maxCalls <= 0) {
            return 0L;
        }

        long callCap = initialCallHint > 0L
                ? Math.min(maxFe, saturatingAdd(initialCallHint, initialCallHint))
                : maxFe;
        long plannedPerCall = initialCallHint > 0L ? Math.min(maxFe, initialCallHint) : callCap;
        boolean lockedToLimit = false;
        long observedMaxAccepted = 0L;
        long totalAccepted = 0L;
        long remaining = 0L;
        try {
            for (int i = 0; i < maxCalls; i++) {
                if (remaining < callCap) {
                    long neededNow = i == 0 && initialCallHint > 0L
                            ? saturatingAdd(saturatingMul(plannedPerCall, maxCalls), plannedPerCall)
                            : saturatingMul(callCap, maxCalls - i);
                    long pullRequest = neededNow > remaining ? neededNow - remaining : 0L;
                    if (pullRequest > 0L) {
                        long pulled = extractRepeatedBudget(access, buffer, source, callCap, maxCalls - i,
                                pullRequest, feedback);
                        remaining = saturatingAdd(remaining, pulled);
                    }
                    if (remaining <= 0L) {
                        break;
                    }
                }

                long attempt = remaining < callCap ? remaining : callCap;
                remaining -= attempt;
                long accepted = deliverWithReceipt(access, buffer, attempt);
                if (accepted <= 0L) {
                    break;
                }
                if (accepted > attempt) {
                    accepted = attempt;
                }

                if (accepted > observedMaxAccepted) {
                    observedMaxAccepted = accepted;
                }
                totalAccepted = saturatingAdd(totalAccepted, accepted);

                if (accepted < attempt) {
                    // Target hit its per-call limit or filled up: lock callCap to avoid
                    // over-withdrawing on subsequent calls in this tick.
                    callCap = accepted;
                    lockedToLimit = true;
                } else if (!lockedToLimit && callCap < maxFe) {
                    // Target consumed the entire probe: double up to track higher-tier machines.
                    callCap = Math.min(maxFe, saturatingAdd(callCap, callCap));
                }
            }
        } finally {
            if (remaining > 0L) {
                buffer.returnFromDirectSend(remaining, source);
            }
            if (feedback != null) feedback.maxAccepted = observedMaxAccepted;
        }
        return totalAccepted;
    }

    private static long deliverWithReceipt(TargetAccess access, BufferedMEStorage buffer, long offered) {
        buffer.quarantineDelivery(offered);
        // If the callback throws, keep this amount uncertain; retrying would risk duplication.
        long accepted = Math.min(offered, Math.max(0, access.receive(offered)));
        buffer.settleDelivery(offered, accepted);
        return accepted;
    }

    private static long extractRepeatedBudget(TargetAccess access, BufferedMEStorage buffer,
                                             IActionSource source, long perCallCap,
                                             int remainingCalls, long pullRequest,
                                             @Nullable AppFluxBridge.DirectSendFeedback feedback) {
        long budget = Math.min(pullRequest, saturatingMul(perCallCap, remainingCalls));
        long extracted = buffer.extractForDirectSend(budget, source);
        if (extracted > 0L) {
            return extracted;
        }

        long simulated = access.simulateReceive(perCallCap);
        long currentDemand = simulated < perCallCap ? simulated : perCallCap;
        if (currentDemand <= 0L) {
            return 0L;
        }
        long refillDemand = buffer.refillBudgetForDirectSend(currentDemand);
        if (refillDemand <= 0L) {
            return 0L;
        }
        buffer.refillForDirectSend(refillDemand, source);
        long retry = buffer.extractForDirectSend(budget, source);
        // Only a confirmed demand followed by a failed withdrawal can stall the entire supply.
        if (retry == 0L && feedback != null) feedback.sourceEmpty = true;
        return retry;
    }

    static long getFluxCellCapacity(ItemStack stack) {
        var inventory = StorageCells.getCellInventory(stack, null);
        if (inventory instanceof FluxCellInventory fluxInv) {
            return Math.max(0L, fluxInv.getMaxEnergy());
        }
        if (stack.getItem() instanceof IFluxCell fluxCell) {
            return Math.max(0L, fluxCell.getBytes(stack));
        }
        return 0L;
    }

    static void persistCellStorage(@Nullable MEStorage storage) {
        if (storage instanceof FluxCellInventory fluxInv) {
            fluxInv.persist();
        }
    }

    private AppFluxAccess() {}

    @Nullable
    private static TargetAccess resolveFluxNetworkTarget(EnergyCapCache cache, Direction side) {
        if (!FLUX_NETWORKS_LOADED) {
            return null;
        }
        try {
            Object capability = optionalCapability("com.glodblock.github.appflux.xmod.fluxnetwork.FluxNetworkCap");
            IFNEnergyStorage target = capability instanceof BlockCapability<?, ?> cap
                    ? (IFNEnergyStorage) cache.getEnergyCap((BlockCapability<Object, Direction>) cap, side) : null;
            return target != null ? new FluxNetworkTarget(target) : null;
        } catch (LinkageError ignored) {
            return null;
        }
    }

    private record FluxNetworkTarget(IFNEnergyStorage target) implements TargetAccess {
        @Override
        public long simulateReceive(long maxFe) {
            return Math.max(0L, target.receiveEnergyL(maxFe, true));
        }

        @Override
        public long receive(long amountFe) {
            return Math.max(0L, target.receiveEnergyL(amountFe, false));
        }
    }

    private static long saturatingAdd(long a, long b) {
        long r = a + b;
        return ((a ^ r) & (b ^ r)) < 0L ? Long.MAX_VALUE : r;
    }

    private static long saturatingMul(long a, long b) {
        if (a <= 0L || b <= 0L) {
            return 0L;
        }
        return a > Long.MAX_VALUE / b ? Long.MAX_VALUE : a * b;
    }

    @Nullable
    private static Object optionalCapability(String owner) {
        try {
            return Class.forName(owner, false, AppFluxAccess.class.getClassLoader())
                    .getField("CAP").get(null);
        } catch (ReflectiveOperationException | LinkageError ignored) {
            return null;
        }
    }

    private static boolean isClassPresent(String className) {
        try {
            Class.forName(className, false, AppFluxAccess.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError ignored) {
            return false;
        }
    }
}
