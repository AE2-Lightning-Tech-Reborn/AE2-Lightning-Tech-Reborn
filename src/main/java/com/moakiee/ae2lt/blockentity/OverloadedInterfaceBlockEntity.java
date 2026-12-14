package com.moakiee.ae2lt.blockentity;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;

import org.jetbrains.annotations.Nullable;

import com.google.common.util.concurrent.Runnables;
import com.moakiee.ae2lt.grid.FrequencyBindingHelper;
import com.moakiee.ae2lt.grid.FrequencyBindingHost;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem;
import com.moakiee.ae2lt.logic.energy.AppFluxHelper;
import com.moakiee.ae2lt.logic.wireless.ConnectionEndpoints;
import com.moakiee.ae2lt.logic.provider.EjectModeRegistry;
import com.moakiee.ae2lt.debug.WirelessIoPerformanceProbe;
import com.moakiee.ae2lt.logic.provider.FilteredInsertGenericInv;
import com.moakiee.ae2lt.logic.interfaces.BufferedInterfaceInput;
import com.moakiee.ae2lt.logic.interfaces.OverloadedInterfaceLogic;
import com.moakiee.ae2lt.logic.interfaces.OverloadedInterfaceTickDecider;
import com.moakiee.ae2lt.logic.interfaces.NormalInterfaceTargetPolicy;
import com.moakiee.ae2lt.logic.WirelessConnectionLists;
import com.moakiee.ae2lt.logic.wireless.WirelessConnectionRange;
import com.moakiee.ae2lt.logic.WirelessConnectionRef;
import com.moakiee.ae2lt.logic.wireless.WirelessConnectionValidator;
import com.moakiee.ae2lt.logic.energy.AppFluxBridge;
import com.moakiee.ae2lt.logic.energy.PowerCostUtil;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyAPI;
import com.moakiee.ae2lt.logic.energy.WirelessEnergyDistributor;
import com.moakiee.ae2lt.menu.OverloadedInterfaceMenu;
import com.moakiee.ae2lt.registry.ModBlockEntities;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapabilityCache;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import appeng.api.behaviors.ExternalStorageStrategy;
import appeng.api.behaviors.GenericInternalInventory;
import appeng.api.config.Actionable;
import appeng.api.config.FuzzyMode;
import appeng.api.networking.IGridNodeListener;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.me.storage.ExternalStorageFacade;
import appeng.api.storage.MEStorage;
import appeng.api.storage.cells.ICellWorkbenchItem;
import appeng.api.util.AECableType;
import appeng.blockentity.misc.InterfaceBlockEntity;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.grid.AENetworkedBlockEntity;
import appeng.core.definitions.AEItems;
import appeng.helpers.InterfaceLogic;
import appeng.util.inv.AppEngInternalInventory;
import appeng.util.inv.InternalInventoryHost;

import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuHostLocator;
import appeng.parts.automation.StackWorldBehaviors;

public class OverloadedInterfaceBlockEntity extends InterfaceBlockEntity
        implements FrequencyBindingHost {

    public static final int SLOT_COUNT = 36;
    public static final int MAX_WIRELESS_CONNECTIONS = 1024;

    // ── Idle power (recomputed on mode/connection changes) ───────────────
    // Base interface upkeep is already heavier than vanilla because the
    // overloaded variant proxies an unbounded ME view; wireless mode and
    // FAST IO add further multiplicative cost.
    private static final double IDLE_BASE = 5.0;
    private static final double IDLE_WIRELESS_BONUS = 5.0;
    private static final double IDLE_PER_CONNECTION = 1.0;
    private static final double IDLE_FAST_MULTIPLIER = 1.5;

    // ── NBT tags ─────────────────────────────────────────────────────────

    private static final String TAG_INTERFACE_MODE = "InterfaceMode";
    private static final String TAG_EXPORT_MODE   = "ExportMode";
    private static final String TAG_IMPORT_MODE   = "ImportMode";
    private static final String TAG_IO_SPEED_MODE  = "IOSpeedMode";
    private static final String TAG_CONNECTIONS    = "WirelessConnections";
    private static final String TAG_UNLIMITED_SLOTS = "UnlimitedSlots";
    private static final String TAG_FILTER_INV     = "FilterInv";
    private static final String TAG_IMPORT_BUFFER  = "ae2ltImportBuffer";
    private static final String TAG_IMPORT_FLUSH_TICK = "ae2ltImportFlushTick";

    public enum InterfaceMode { NORMAL, WIRELESS }
    public enum IOSpeedMode   { NORMAL, FAST }
    public enum ExportMode    { OFF, AUTO }
    public enum ImportMode    { OFF, AUTO, EJECT }

    private static final List<Direction> ALL_NORMAL_IO_DIRECTIONS =
            List.of(Direction.values());

    // ══════════════════════════════════════════════════════════════════════
    //  Transfer budget
    //  Reference: ExtAE extended bus — 96 base (4 speed cards) × 8 busSpeed
    //  = 768 items per activation.
    // ══════════════════════════════════════════════════════════════════════

    /** ExternalStorageStrategy wrapper cache staleness guard (both directions). */
    private static final int WRAPPER_REFRESH_TICKS = 20;

    // ══════════════════════════════════════════════════════════════════════
    //  Cooldown — per-mode parameters
    // ══════════════════════════════════════════════════════════════════════

    private static final int NORMAL_CD_MAX = 80;
    private static final int FAST_CD_MAX = 20;
    private static final int IMPORT_FLUSH_INTERVAL = 5;
    private static final int IMPORT_FLUSH_MAX_KEYS = 16_384;
    private static final int STOP_IMPORT_TTL = 20;
    private static final int IO_WHEEL_SLOTS = 128;
    private static final int EXPORT_TRANSFER_MAX_KEYS = 128;
    private static final long IMPORT_TRANSFER_LIMIT = Long.MAX_VALUE;

    private final ImportScanBuffer scanBuffer = new ImportScanBuffer();
    private final PowerCostUtil.EnergyAccess passEnergyAccess = new PowerCostUtil.EnergyAccess();
    private final it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap<net.minecraft.world.item.Item, AEItemKey> plainItemKeyCache =
            new it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap<>();
    /** Persistent ownership buffer for imported stacks and export overflow. */
    private final it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap<AEKey> importBuffer =
            new it.unimi.dsi.fastutil.objects.Object2LongLinkedOpenHashMap<>();
    private static final String TAG_PASSIVE_INPUT = "ae2ltPassiveInput";
    private final BufferedInterfaceInput passiveInput = new BufferedInterfaceInput();
    private final ImportBufferFlushState importBufferFlushState = new ImportBufferFlushState();
    private final Map<AEKeyType, Long> keyTypeLockUntil = new IdentityHashMap<>();
    private final Map<AEKeyType, List<ExportConfigEntry>> exportConfigCache = new IdentityHashMap<>();
    private long importBufferLastFlushTick = Long.MIN_VALUE;
    private long importBufferLastSaveTick = Long.MIN_VALUE;
    private boolean importBufferFlushLimited;
    private int importBufferRemainingKeys;
    private boolean exportConfigCacheValid;
    private boolean exportItemBatchEligible;

    // ── WirelessConnection ───────────────────────────────────────────────

    public record WirelessConnection(
            ResourceKey<Level> dimension, BlockPos pos, Direction boundFace
    ) implements WirelessConnectionRef {
        private static final String TAG_DIM  = "Dim";
        private static final String TAG_POS  = "Pos";
        private static final String TAG_FACE = "Face";

        public CompoundTag toTag() {
            var tag = new CompoundTag();
            tag.putString(TAG_DIM, dimension.location().toString());
            tag.putLong(TAG_POS, pos.asLong());
            tag.putInt(TAG_FACE, boundFace.get3DDataValue());
            return tag;
        }

        public static WirelessConnection fromTag(CompoundTag tag) {
            var dim = ResourceKey.create(
                    net.minecraft.core.registries.Registries.DIMENSION,
                    ResourceLocation.parse(tag.getString(TAG_DIM)));
            return new WirelessConnection(
                    dim, BlockPos.of(tag.getLong(TAG_POS)),
                    Direction.from3DDataValue(tag.getInt(TAG_FACE)));
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Wireless IO model — per key type and direction
    // ══════════════════════════════════════════════════════════════════════

    enum IoDirection { IMPORT, EXPORT }

    /**
     * Pull polling observes drain times, not a producer's clock. A single long
     * gap can be a pause, so it must not by itself become the next wait. The
     * median of three gaps is the smallest history that rejects one outlier.
     * This is a prediction, not a guaranteed production period; continuous
     * successful drains always take precedence over it.
     */
    static final class CooldownTracker {
        private static final int ACTIVE_LEARNING_TICKS = 100;
        private static final int FAST_COLD_STAGGER_EVERY = 5;
        private IOSpeedMode mode = IOSpeedMode.NORMAL;
        private long cooldownUntil = -1;
        private long lastSuccess = Long.MIN_VALUE;
        private int previousGap = 1;
        private int latestGap = 1;
        private int predictedGap = 1;
        private int idleDelay = 1;
        private int coldProbes;
        private int stableSlowCycles;
        private int failedSlowAudits;
        private boolean auditedThisCycle;
        private boolean emptySinceSuccess;

        long cooldownUntil() { return cooldownUntil; }

        void reset(IOSpeedMode newMode) {
            mode = newMode;
            cooldownUntil = -1;
            lastSuccess = Long.MIN_VALUE;
            previousGap = latestGap = predictedGap = idleDelay = 1;
            coldProbes = 0;
            stableSlowCycles = 0;
            failedSlowAudits = 0;
            auditedThisCycle = false;
            emptySinceSuccess = false;
        }

        void onSuccess(long now, IOSpeedMode newMode) {
            if (mode != newMode) reset(newMode);
            long elapsed = lastSuccess == Long.MIN_VALUE ? 0 : now - lastSuccess;
            int gap = emptySinceSuccess && elapsed > 0 && elapsed < ACTIVE_LEARNING_TICKS
                    ? (int) elapsed : 1;
            int oldPredicted = predictedGap;
            predictedGap = gap == 1 ? 1
                    : Math.max(Math.min(previousGap, latestGap),
                            Math.min(Math.max(previousGap, latestGap), gap));
            previousGap = latestGap;
            latestGap = gap;
            lastSuccess = now;
            emptySinceSuccess = false;
            idleDelay = 1;
            coldProbes = 0;
            if (predictedGap >= 4 && predictedGap == oldPredicted) {
                if (gap < predictedGap) {
                    // Halfway audit succeeded early: audit immediately on the next cycle so
                    // the 3-sample median and upstream provider cadence both halve together.
                    stableSlowCycles = 2;
                    failedSlowAudits = 0;
                } else {
                    if (auditedThisCycle && failedSlowAudits < 8) {
                        failedSlowAudits++;
                    }
                    stableSlowCycles++;
                }
            } else {
                stableSlowCycles = 0;
                failedSlowAudits = 0;
            }
            auditedThisCycle = false;
            // A drained output may immediately refill, regardless of the estimate.
            cooldownUntil = now + 1;
        }

        void onFail(long now, IOSpeedMode newMode) {
            if (mode != newMode) reset(newMode);
            emptySinceSuccess = true;
            long elapsed = lastSuccess == Long.MIN_VALUE ? ACTIVE_LEARNING_TICKS : now - lastSuccess;
            if (elapsed >= 0 && elapsed < ACTIVE_LEARNING_TICKS) {
                int remaining = predictedGap - (int) elapsed;
                if (!auditedThisCycle && predictedGap >= 4 && remaining >= 3 && failedSlowAudits < 2) {
                    int auditInterval = 2 << failedSlowAudits;
                    if (stableSlowCycles >= auditInterval) {
                        auditedThisCycle = true;
                        stableSlowCycles = 0;
                        cooldownUntil = now + Math.max(1, remaining / 2);
                        return;
                    }
                }
                cooldownUntil = now + Math.max(1, remaining);
            } else {
                // Cold inventories retain bounded polling without reacting to unrelated
                // block-entity dirty marks. Once at the cap, stagger by 1 tick so
                // 20-tick periodic windows do not phase-lock on a single remainder.
                int maximum = mode == IOSpeedMode.FAST ? FAST_CD_MAX : NORMAL_CD_MAX;
                int delay;
                if (idleDelay < maximum) {
                    idleDelay = Math.min(maximum, idleDelay + Math.max(1, maximum / 10));
                    delay = idleDelay;
                } else {
                    int staggerEvery = mode == IOSpeedMode.FAST ? FAST_COLD_STAGGER_EVERY : 1;
                    if (++coldProbes >= staggerEvery) {
                        coldProbes = 0;
                        delay = maximum - 1;
                    } else {
                        delay = maximum;
                    }
                }
                cooldownUntil = now + delay;
            }
        }

        void onUnavailable(long now, IOSpeedMode newMode) {
            if (mode != newMode) reset(newMode);
            int maximum = mode == IOSpeedMode.FAST ? FAST_CD_MAX : NORMAL_CD_MAX;
            int delay = lastSuccess != Long.MIN_VALUE ? 1
                    : Math.min(maximum, idleDelay + Math.max(1, maximum / 10));
            reset(newMode);
            idleDelay = delay;
            cooldownUntil = now + delay;
        }
    }

    static final class ImportScanBuffer {
        private static final int MAX_RETAINED_KEYS = 256;
        private KeyCounter counter = new KeyCounter();
        private boolean borrowed;

        KeyCounter acquire() {
            // A third-party storage callback may re-enter I/O. Its temporary
            // scan must not clear or mutate the outer pass's snapshot.
            if (borrowed) return new KeyCounter();
            borrowed = true;
            counter.clear();
            return counter;
        }

        void release(KeyCounter scanned) {
            if (scanned != counter) return;
            // clear() preserves AE2's per-primary maps. Remove primary types
            // absent from this target, otherwise unrelated machines slowly
            // enlarge every following clear/iteration.
            scanned.removeEmptySubmaps();
            if (scanned.size() > MAX_RETAINED_KEYS) {
                counter = new KeyCounter();
            }
            borrowed = false;
        }
    }

    /** Immutable item keys only; every transfer reads live slot contents. */
    static final class ImportSlotKeyCache {
        private static final int MAX_CACHED_SLOTS = 4096;
        private AEItemKey[] slotKeys;
        private net.minecraft.world.item.Item[] slotItems;
        private boolean[] slotPlainItem;
        private StockBudget[] drainBudgets;

        void prepareBudgets(int slots) {
            int retained = Math.min(slots, MAX_CACHED_SLOTS);
            if (drainBudgets == null || drainBudgets.length != retained) {
                drainBudgets = new StockBudget[retained];
            }
        }

        int drained(int slot, long now, long amount, long extracted, long capacity) {
            if (drainBudgets == null || slot >= drainBudgets.length) return 1;
            var budget = drainBudgets[slot];
            if (budget == null) drainBudgets[slot] = budget = new StockBudget();
            return budget.transferred(now, amount, capacity, extracted != amount);
        }

        void forgetDrain(int slot) {
            if (drainBudgets != null && slot < drainBudgets.length && drainBudgets[slot] != null) {
                drainBudgets[slot].reset();
            }
        }

        void prepareSlots(int slots) {
            int retained = Math.min(slots, MAX_CACHED_SLOTS);
            if (slotKeys == null || slotKeys.length != retained) {
                slotKeys = new AEItemKey[retained];
                slotItems = new net.minecraft.world.item.Item[retained];
                slotPlainItem = new boolean[retained];
            }
        }

        @Nullable
        AEItemKey keyForSlot(int slot, ItemStack stack) {
            return keyForSlot(slot, stack, null);
        }

        @Nullable
        AEItemKey keyForSlot(
                int slot,
                ItemStack stack,
                @Nullable it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap<net.minecraft.world.item.Item, AEItemKey> plainKeyPool) {
            if (stack.isEmpty()) return null;
            if (slotKeys == null || slot >= slotKeys.length) {
                return resolveItemKey(stack, plainKeyPool);
            }
            if (slotPlainItem[slot] && stack.getItem() == slotItems[slot] && stack.isComponentsPatchEmpty()) {
                return slotKeys[slot];
            }
            var key = slotKeys[slot];
            // Handlers may mutate a returned stack in place. Compare against
            // the key's immutable snapshot, never the live stack's identity.
            if (key == null || !key.matches(stack)) {
                forgetDrain(slot);
                key = resolveItemKey(stack, plainKeyPool);
                slotKeys[slot] = key;
                slotItems[slot] = stack.getItem();
                slotPlainItem[slot] = key != null
                        && stack.isComponentsPatchEmpty()
                        && key.getReadOnlyStack().isComponentsPatchEmpty();
            }
            return key;
        }

        @Nullable
        private static AEItemKey resolveItemKey(
                ItemStack stack,
                @Nullable it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap<net.minecraft.world.item.Item, AEItemKey> plainKeyPool) {
            if (plainKeyPool != null && stack.isComponentsPatchEmpty()) {
                var item = stack.getItem();
                var canonical = plainKeyPool.get(item);
                if (canonical != null) {
                    return canonical;
                }
                canonical = AEItemKey.of(stack);
                if (canonical != null && canonical.getReadOnlyStack().isComponentsPatchEmpty()
                        && plainKeyPool.size() < 4096) {
                    plainKeyPool.put(item, canonical);
                }
                return canonical;
            }
            return AEItemKey.of(stack);
        }

        void clear() {
            slotKeys = null;
            slotItems = null;
            slotPlainItem = null;
            drainBudgets = null;
        }
    }

    /**
     * A successful full refill/drain measures flow over the preceding interval.
     * Spend at most half the observed buffer before returning. Keep the faster
     * of two rate samples so one quiet interval cannot immediately spend the
     * safety reserve. Caller limits and a completely exhausted buffer require
     * a next-tick observation instead of extrapolating a censored rate.
     */
    static final class StockBudget {
        private long lastTick = Long.MIN_VALUE;
        private double previousRate;

        int transferred(long now, long amount, long capacity, boolean limited) {
            long elapsed = lastTick == Long.MIN_VALUE ? 0 : now - lastTick;
            if (limited || amount <= 0) {
                reset();
                return 1;
            }
            lastTick = now;
            if (elapsed <= 0 || elapsed >= 100) {
                previousRate = 0;
                return 1;
            }
            double rate = (double) amount / elapsed;
            double safeRate = Math.max(rate, previousRate);
            previousRate = rate;
            if (amount >= capacity) return 1;
            return (int) Math.clamp(Math.floor(capacity / (2.0 * safeRate)), 1, NORMAL_CD_MAX);
        }

        void reset() {
            lastTick = Long.MIN_VALUE;
            previousRate = 0;
        }
    }

    static final class ExactImportPlan {
        private final Map<AEKeyType, List<AEKey>> keysByType = new IdentityHashMap<>();

        ExactImportPlan(Set<AEKey> filterKeys, Set<AEKey> exportKeys) {
            for (var key : filterKeys) {
                if (!isWirelessIoKeyType(key.getType()) || exportKeys.contains(key)) continue;
                keysByType.computeIfAbsent(key.getType(), ignored -> new ArrayList<>()).add(key);
            }
            // Keep the original order when the energy budget covers only a prefix.
            keysByType.replaceAll((ignored, keys) -> List.copyOf(keys));
        }

        boolean hasKeys() {
            return !keysByType.isEmpty();
        }

        boolean allowsType(AEKeyType type) {
            return keysByType.containsKey(type);
        }

        List<AEKey> keysFor(AEKeyType type) {
            return keysByType.getOrDefault(type, List.of());
        }
    }

    static final class ExportTransferState {
        long untilTick;
        int preferredSlot = -1;
        boolean waitingForSpace;
        private final CooldownTracker poller = new CooldownTracker();
        private StockBudget budget;
        private long capacity;

        void accepted(long now, long amount, boolean requestLimited, IOSpeedMode mode) {
            accepted(now, amount, requestLimited, mode, -1);
        }

        void accepted(long now, long amount, boolean requestLimited, IOSpeedMode mode, long stockBefore) {
            waitingForSpace = false;
            poller.onSuccess(now, mode);
            untilTick = poller.cooldownUntil();
            if (mode == IOSpeedMode.NORMAL) {
                if (budget == null) budget = new StockBudget();
                capacity = stockBefore >= 0 ? saturatedAdd(stockBefore, amount) : Math.max(capacity, amount);
                untilTick = now + budget.transferred(now, amount, capacity, requestLimited);
            }
        }

        void rejected(long now, IOSpeedMode mode) {
            rejected(now, mode, -1);
        }

        void rejected(long now, IOSpeedMode mode, long stock) {
            waitingForSpace = true;
            if (stock >= 0) capacity = stock;
            poller.onFail(now, mode);
            untilTick = poller.cooldownUntil();
        }

        void unavailable(long now, IOSpeedMode mode) {
            waitingForSpace = false;
            // Shortage is not evidence that the target is full or consuming slowly.
            if (budget != null) budget.reset();
            capacity = 0;
            poller.onUnavailable(now, mode);
            untilTick = poller.cooldownUntil();
        }
    }

    private static long saturatedAdd(long a, long b) {
        return a > Long.MAX_VALUE - b ? Long.MAX_VALUE : a + b;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  ConnectionState — AE2 storage bus caches + energy cache
    // ══════════════════════════════════════════════════════════════════════

    static final class ConnectionState {
        final Map<AEKeyType, CooldownTracker> importCDs = new IdentityHashMap<>();
        final Map<AEKeyType, CooldownTracker> exportCDs = new IdentityHashMap<>();
        final Map<AEKeyType, IoScheduledEntry> importEntries = new IdentityHashMap<>(2);
        final Map<AEKeyType, IoScheduledEntry> exportEntries = new IdentityHashMap<>(2);
        final Map<AEKey, ExportTransferState> exportTransfers = new HashMap<>();
        final Map<AEKeyType, InterfaceExportPlan> exportPlans = new IdentityHashMap<>();
        final ImportSlotKeyCache importSlotKeys = new ImportSlotKeyCache();

        @Nullable WeakReference<BlockEntity> storageBERef;
        @Nullable Map<AEKeyType, ExternalStorageStrategy> storageStrategies;
        @Nullable Map<AEKeyType, MEStorage> storageWrappers;
        @Nullable BlockCapabilityCache<IItemHandler, Direction> itemHandlerCache;
        long storageWrapperTick = -1;
        long exportStockTick = Long.MIN_VALUE;

        CooldownTracker cdFor(AEKeyType type, IoDirection direction) {
            var cds = direction == IoDirection.IMPORT ? importCDs : exportCDs;
            return cds.computeIfAbsent(type, ignored -> new CooldownTracker());
        }

        void resetWirelessIo(IOSpeedMode mode) {
            importCDs.values().forEach(cd -> cd.reset(mode));
            exportCDs.values().forEach(cd -> cd.reset(mode));
            exportTransfers.clear();
            exportPlans.clear();
            importSlotKeys.clear();
            storageWrapperTick = -1;
            exportStockTick = Long.MIN_VALUE;
        }

        InterfaceExportPlan exportPlan(AEKeyType type, List<ExportConfigEntry> entries) {
            var existing = exportPlans.get(type);
            if (existing != null && existing.entries() == entries) return existing;
            // Evict once before building the whole indexed plan. Eviction in
            // exportState halfway through could split duplicate keys into two
            // cooldown states and detach earlier entries from the live cache.
            var keys = new HashSet<AEKey>();
            for (var entry : entries) keys.add(entry.key());
            int missing = 0;
            for (var key : keys) if (!exportTransfers.containsKey(key)) missing++;
            if (missing > EXPORT_TRANSFER_MAX_KEYS - exportTransfers.size()) {
                exportTransfers.clear();
                exportPlans.clear();
            }
            var transfers = new ExportTransferState[entries.size()];
            for (int i = 0; i < entries.size(); i++) {
                transfers[i] = exportTransfers.computeIfAbsent(entries.get(i).key(), ignored -> new ExportTransferState());
            }
            var plan = new InterfaceExportPlan(entries, transfers);
            exportPlans.put(type, plan);
            return plan;
        }

        /**
         * Resolve cached storage wrappers (MEStorage facades from ExternalStorageStrategy).
         * Supports both insert (export) and extract (import) on the same wrappers.
         * Strategy objects are stable (they hold internal BlockCapabilityCache);
         * wrappers are rebuilt every {@link #WRAPPER_REFRESH_TICKS}.
         */
        @Nullable
        Map<AEKeyType, MEStorage> resolveWrappers(
                ServerLevel level, WirelessConnection conn) {
            return resolveWrappers(level, conn, true, null);
        }

        @Nullable
        Map<AEKeyType, MEStorage> resolveWrappers(
                ServerLevel level, WirelessConnection conn,
                boolean forceBlockEntityCheck,
                @Nullable java.util.function.Predicate<AEKeyType> keyTypeFilter) {
            long gt = level.getGameTime();
            if (!forceBlockEntityCheck && storageBERef != null
                    && storageStrategies != null && storageWrappers != null
                    && gt >= storageWrapperTick && gt - storageWrapperTick < WRAPPER_REFRESH_TICKS) {
                var cachedBe = storageBERef.get();
                if (cachedBe != null && !cachedBe.isRemoved()) {
                    return storageWrappers;
                }
            }
            BlockEntity be = level.getBlockEntity(conn.pos());
            if (be == null) {
                storageBERef = null; storageStrategies = null;
                storageWrappers = null; itemHandlerCache = null;
                storageWrapperTick = -1;
                importSlotKeys.clear();
                exportTransfers.clear();
                exportPlans.clear();
                exportStockTick = Long.MIN_VALUE;
                return null;
            }
            if (storageBERef == null || storageBERef.get() != be
                    || storageStrategies == null) {
                storageStrategies = StackWorldBehaviors.createExternalStorageStrategies(
                        level, conn.pos(), conn.boundFace());
                storageBERef = new WeakReference<>(be);
                storageWrappers = null; storageWrapperTick = -1;
                importSlotKeys.clear();
                exportTransfers.clear();
                exportPlans.clear();
                exportStockTick = Long.MIN_VALUE;
                itemHandlerCache = BlockCapabilityCache.create(
                        Capabilities.ItemHandler.BLOCK, level, conn.pos(), conn.boundFace());
            }
            return refreshWrappers(gt, keyTypeFilter);
        }

        @Nullable
        IItemHandler resolveItemHandler() {
            var cache = itemHandlerCache;
            return cache != null ? cache.getCapability() : null;
        }

        @Nullable
        Map<AEKeyType, MEStorage> refreshWrappers(long gt) {
            return refreshWrappers(gt, null);
        }

        @Nullable
        Map<AEKeyType, MEStorage> refreshWrappers(
                long gt, @Nullable java.util.function.Predicate<AEKeyType> keyTypeFilter) {
            if (storageStrategies.isEmpty()) return null;
            if (storageWrappers == null
                    || gt < storageWrapperTick || gt - storageWrapperTick >= WRAPPER_REFRESH_TICKS) {
                Map<AEKeyType, MEStorage> map;
                if (storageWrappers != null && storageWrappers.getClass() == IdentityHashMap.class) {
                    map = storageWrappers;
                    map.clear();
                } else {
                    map = new IdentityHashMap<>(storageStrategies.size());
                }
                for (var e : storageStrategies.entrySet()) {
                    var type = e.getKey();
                    if (keyTypeFilter != null && !keyTypeFilter.test(type)) continue;
                    var w = e.getValue().createWrapper(false, Runnables.doNothing());
                    if (w != null) map.put(type, w);
                }
                storageWrappers = map;
                storageWrapperTick = gt;
            }
            return storageWrappers;
        }
    }

    // ── Energy timing wheel ──────────────────────────────────────────────

    record ExportConfigEntry(AEKey key, long maxAmount) {}

    record ImportBufferFlushResult(
            long lastFlushTick,
            boolean flushLimited,
            int remainingKeys,
            boolean changed,
            int visitedKeys) {}

    static final class ImportBufferFlushState {
        private static final class TypeState {
            int pendingKeys;
            int untestedKeys;
            boolean progressed;
            boolean rejectionPassComplete;
            boolean passStarted;
            Set<AEKey> lateKeys;
        }

        private final Map<AEKeyType, TypeState> types = new IdentityHashMap<>();
        private boolean initialized;
        private boolean previousFlushHadRejection;

        void ensureInitialized(Map<AEKey, Long> importBuffer) {
            if (!initialized) {
                rebuildFrom(importBuffer);
            }
        }

        void rebuildFrom(Map<AEKey, Long> importBuffer) {
            types.clear();
            for (var entry : importBuffer.entrySet()) {
                if (entry.getValue() <= 0) continue;
                var type = entry.getKey().getType();
                types.computeIfAbsent(type, ignored -> new TypeState()).pendingKeys++;
            }
            for (var state : types.values()) {
                state.untestedKeys = state.pendingKeys;
                state.rejectionPassComplete = false;
                state.passStarted = false;
                state.lateKeys = null;
            }
            initialized = true;
            previousFlushHadRejection = false;
        }

        void onBuffered(AEKey key, boolean newKey) {
            initialized = true;
            var type = key.getType();
            var state = types.get(type);
            if (state == null) {
                state = new TypeState();
                state.pendingKeys = 1;
                state.untestedKeys = 1;
                types.put(type, state);
                return;
            }

            if (newKey) {
                state.pendingKeys++;
                if (state.passStarted || state.rejectionPassComplete) {
                    if (state.lateKeys == null) {
                        state.lateKeys = new HashSet<>();
                    }
                    state.lateKeys.add(key);
                } else {
                    state.untestedKeys++;
                }
            }
        }

        void onAttempt(AEKeyType type, AEKey key, boolean progressed, boolean removed) {
            var state = types.computeIfAbsent(type, ignored -> new TypeState());
            state.passStarted = true;
            boolean late = state.lateKeys != null && state.lateKeys.remove(key);
            if (!late && state.untestedKeys > 0) {
                state.untestedKeys--;
            }
            if (removed && state.pendingKeys > 0) {
                state.pendingKeys--;
            }
            if (progressed) {
                state.progressed = true;
            }
        }

        TypeFlushDecision finishType(AEKeyType type) {
            var state = types.get(type);
            if (state == null) {
                return new TypeFlushDecision(false, false);
            }

            boolean progressed = state.progressed;
            boolean rejectionPassComplete = !progressed
                    && state.pendingKeys > 0
                    && state.untestedKeys == 0
                    && (state.lateKeys == null || state.lateKeys.isEmpty());
            if (progressed) {
                if (state.pendingKeys == 0) {
                    types.remove(type);
                } else {
                    state.progressed = false;
                    state.untestedKeys = state.pendingKeys;
                    state.rejectionPassComplete = false;
                    state.passStarted = false;
                    state.lateKeys = null;
                }
            } else if (state.pendingKeys == 0) {
                types.remove(type);
            } else if (rejectionPassComplete) {
                // The current rejection pass has consumed all conservative
                // observation debt. New keys are tracked sparsely, while
                // merged updates to an existing key do not restart the pass
                // or scan the untouched tail. Release the sparse set after
                // the pass has accounted for it.
                state.rejectionPassComplete = true;
                state.lateKeys = null;
            }
            return new TypeFlushDecision(progressed, rejectionPassComplete);
        }

        int untestedKeys() {
            long total = 0;
            for (var state : types.values()) {
                total = Math.min(Integer.MAX_VALUE, total + state.untestedKeys);
            }
            return (int) total;
        }

        boolean previousFlushHadRejection() {
            return previousFlushHadRejection;
        }

        void recordFlush(boolean hadRejection) {
            previousFlushHadRejection = hadRejection;
        }

        void resetPasses() {
            for (var state : types.values()) {
                state.progressed = false;
                state.untestedKeys = state.pendingKeys;
                state.rejectionPassComplete = false;
                state.passStarted = false;
                state.lateKeys = null;
            }
            previousFlushHadRejection = false;
        }

        void clear() {
            types.clear();
            initialized = true;
            previousFlushHadRejection = false;
        }

        record TypeFlushDecision(boolean progressed, boolean rejectionPassComplete) {}
    }

    static final class ImportBackpressureWaiters {
        private final Map<AEKeyType, List<IoScheduledEntry>> byType = new IdentityHashMap<>();

        void park(IoScheduledEntry entry) {
            byType.computeIfAbsent(entry.keyType, ignored -> new ArrayList<>()).add(entry);
        }

        void resumeReady(Map<AEKeyType, Long> locks, long now, List<IoScheduledEntry> due) {
            if (byType.isEmpty()) return;
            var it = byType.entrySet().iterator();
            while (it.hasNext()) {
                var waiting = it.next();
                if (locks.getOrDefault(waiting.getKey(), 0L) > now) continue;
                for (var entry : waiting.getValue()) {
                    due.add(entry);
                }
                it.remove();
            }
        }

        void clear() {
            byType.clear();
        }
    }

    static final class IoScheduledEntry {
        final WirelessConnection conn;
        final ConnectionState state;
        final AEKeyType keyType;
        final IoDirection direction;
        final int generation;
        long scheduledFor;

        IoScheduledEntry(WirelessConnection conn, ConnectionState state,
                         AEKeyType keyType, IoDirection direction, int generation) {
            this.conn = conn;
            this.state = state;
            this.keyType = keyType;
            this.direction = direction;
            this.generation = generation;
        }
    }

    private long lastEnergyTickGameTime = -1;

    // ── Connection validation cache ──────────────────────────────────────

    private static final int VALIDATE_INTERVAL = 20;

    private final Map<WirelessConnection, ConnectionState> connectionStates =
            new HashMap<>();
    private final Map<Direction, ConnectionState> normalConnectionStates =
            new EnumMap<>(Direction.class);
    private List<WirelessConnection> validConnectionsCache = List.of();
    private long    validConnectionsCacheTick = -1;
    private boolean connectionsDirty = true;
    private int invalidConnectionScanCursor;

    /**
     * Snapshot of the current valid wireless connections projected as
     * {@link WirelessEnergyAPI.Target} records. Rebuilt in lockstep with
     * {@link #validConnectionsCache} so the shared NORMAL-mode distributor
     * sees the exact same set the IO wheel uses.
     */
    private List<WirelessEnergyAPI.Target> validEnergyTargetsCache = List.of();
    /**
     * Monotonic stamp; bumped whenever {@link #validEnergyTargetsCache}
     * actually changes. The distributor uses this as an O(1)
     * cache-invalidation key (see {@link WirelessEnergyDistributor.Host}).
     */
    private int validEnergyTargetsVersion;

    @SuppressWarnings("unchecked")
    private final List<IoScheduledEntry>[] ioWheel = new ArrayList[IO_WHEEL_SLOTS];
    { for (int i = 0; i < IO_WHEEL_SLOTS; i++) ioWheel[i] = new ArrayList<>(); }
    private int ioEntryCount;
    private final List<IoScheduledEntry> dueIoEntries = new ArrayList<>();
    private final ImportBackpressureWaiters importBackpressureWaiters = new ImportBackpressureWaiters();
    private long lastIOWheelTick = -1;
    private long lastIOEntryRefreshTick = Long.MIN_VALUE;
    private int ioScheduleGeneration = 1;
    private boolean ioWheelDirty = true;
    private final DirectedEnergyCache directedEnergyCache = new DirectedEnergyCache();
    private final List<BatchedBarrelExport> batchedBarrelExports = new ArrayList<>();
    private final long[] batchKeyDemand = new long[SLOT_COUNT];
    private final long[] batchKeyExtracted = new long[SLOT_COUNT];
    private final boolean[] batchKeyNeedsStockCheck = new boolean[SLOT_COUNT];
    private final boolean[] batchKeyHasStock = new boolean[SLOT_COUNT];
    private int[] batchWant = new int[0];
    private int[] batchSlot = new int[0];
    private final int[] importBatchSlot = new int[32];
    private final AEItemKey[] importBatchKey = new AEItemKey[32];
    private final int[] importBatchCount = new int[32];
    private final int[] importBatchTake = new int[32];
    private final int[] importBatchCap = new int[32];

    private static final class BatchedBarrelExport {
        IoScheduledEntry entry;
        MEStorage wrapper;
        BarrelBlockEntity barrel;
        net.minecraft.core.NonNullList<ItemStack> items;
        int maxStack;
        InterfaceExportPlan plan;

        void reset() {
            entry = null;
            wrapper = null;
            barrel = null;
            items = null;
            plan = null;
        }
    }

    // ── Instance fields ──────────────────────────────────────────────────

    private InterfaceMode interfaceMode = InterfaceMode.NORMAL;
    private IOSpeedMode   ioSpeedMode   = IOSpeedMode.NORMAL;
    private ExportMode    exportMode    = ExportMode.OFF;
    private ImportMode    importMode    = ImportMode.OFF;
    private final boolean[] unlimitedSlots = new boolean[SLOT_COUNT];
    private final List<WirelessConnection> connections = new ArrayList<>();
    private final FrequencyBindingHelper frequencyBinding = new FrequencyBindingHelper(this);
    private final IActionSource machineSource = IActionSource.ofMachine(this);
    private final InternalInventoryHost filterInvHost = new InternalInventoryHost() {
        @Override
        public void saveChangedInventory(AppEngInternalInventory inv) {
            saveChanges(); markForUpdate();
        }

        @Override
        public void onChangeInventory(AppEngInternalInventory inv, int slot) {
            rebuildFilter();
        }

        @Override
        public boolean isClientSide() {
            return level != null && level.isClientSide();
        }
    };
    private final AppEngInternalInventory filterInv = new AppEngInternalInventory(filterInvHost, 1) {
        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return !stack.isEmpty() && stack.getItem() instanceof OverloadedFilterComponentItem;
        }
    };
    private @Nullable GenericInternalInventory exposedGenericInv;
    /** Shared NORMAL-mode distributor (32-slot adaptive wheel + cap listeners). */
    private final WirelessEnergyDistributor wirelessDistributor =
            new WirelessEnergyDistributor(new DistributorHost());
    private @Nullable Set<AEKey> importFilterKeys;
    private @Nullable FuzzyMode importFilterFuzzyMode;
    private boolean importFilterInverted;
    private java.util.function.Predicate<AEKey> importFilterMatcher = key -> true;
    private @Nullable ExactImportPlan exactImportPlan;
    private boolean inductionCardCacheDirty = true;
    private boolean inductionCardInstalledCache = false;
    private boolean unloadingChunk = false;
    private transient int lastViewedPage = 0;

    public int getLastViewedPage() { return lastViewedPage; }
    public void setLastViewedPage(int p) { lastViewedPage = p; }

    // ── Constructors + basic overrides ────────────────────────────────────

    public OverloadedInterfaceBlockEntity(BlockEntityType<?> betype,
                                          BlockPos pos, BlockState state) {
        super(betype, pos, state);
    }

    public OverloadedInterfaceBlockEntity(BlockPos pos, BlockState state) {
        this(ModBlockEntities.OVERLOADED_INTERFACE.get(), pos, state);
    }

    @Override
    public FrequencyBindingHelper getFrequencyBinding() {
        return frequencyBinding;
    }

    @Override
    public AENetworkedBlockEntity getFrequencyBindingBlockEntity() {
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
    public void onLoad() {
        super.onLoad();
        unloadingChunk = false;
        recomputeIdlePower();
        if (level != null && !level.isClientSide() && importMode == ImportMode.EJECT) {
            refreshEjectRegistrations();
        }
    }

    @Override
    public void onReady() {
        super.onReady();
        frequencyBinding.onReady();
    }

    @Override
    public void onMainNodeStateChanged(IGridNodeListener.State reason) {
        super.onMainNodeStateChanged(reason);
        frequencyBinding.onMainNodeStateChanged(reason);
    }

    @Override
    protected InterfaceLogic createLogic() {
        return new OverloadedInterfaceLogic(getMainNode(), this,
                getItemFromBlockEntity().asItem(), SLOT_COUNT);
    }

    @Override
    public void openMenu(Player player, MenuHostLocator locator) {
        if (level instanceof ServerLevel) {
            clearInvalidConnections();
        }
        MenuOpener.open(OverloadedInterfaceMenu.TYPE, player, locator);
    }

    @Override
    public void returnToMainMenu(net.minecraft.world.entity.player.Player player,
                                  appeng.menu.ISubMenu subMenu) {
        MenuOpener.returnTo(OverloadedInterfaceMenu.TYPE, player, subMenu.getLocator());
    }

    @Override
    public AECableType getCableConnectionType(Direction dir) {
        return AECableType.DENSE_SMART;
    }

    // ── Exposed generic inventory (pipes / eject forwarding) ─────────────

    /**
     * Capability-facing view of the proxied storage. Passive insertions
     * (pipes, eject-mode forwarding) go through the filter component;
     * internal paths (crafting returns, GUI) use the proxy directly.
     */
    public @Nullable GenericInternalInventory getExposedGenericInv() {
        if (exposedGenericInv == null
                && getInterfaceLogic() instanceof OverloadedInterfaceLogic ol) {
            exposedGenericInv = new FilteredInsertGenericInv(
                    ol.getProxiedStorage(), this::isInsertAllowedByFilter, this::insertPassiveInput);
        }
        return exposedGenericInv;
    }

    private long insertPassiveInput(int slot, AEKey key, long amount, Actionable mode) {
        if (slot < 0 || slot >= SLOT_COUNT || !(level instanceof ServerLevel)
                || !getMainNode().isActive() || key == null || amount <= 0
                || !getInterfaceLogic().getStorage().isSupportedType(key.getType())) return 0;
        if (!(getInterfaceLogic() instanceof OverloadedInterfaceLogic logic)
                || logic.getProxiedStorage().isNetworkOperationInProgress()) return 0;
        long space = passiveInput.insert(key, amount, Actionable.SIMULATE);
        if (space <= 0) return 0;
        var grid = getMainNode().getGrid();
        long accepted = PowerCostUtil.maxAffordable(grid, key, space);
        if (accepted <= 0 || mode == Actionable.SIMULATE) return accepted;
        boolean wasEmpty = passiveInput.isEmpty();
        accepted = passiveInput.insert(key, accepted, Actionable.MODULATE);
        if (accepted > 0) {
            // Like active imports, pay once when ownership transfers to the buffer.
            PowerCostUtil.consume(grid, key, accepted);
            saveImportBufferChanges(level.getGameTime());
            if (wasEmpty) alertGridTicker();
        }
        return accepted;
    }

    private void flushPassiveInput(long now) {
        int phase = Math.floorMod(getBlockPos().hashCode(), BufferedInterfaceInput.FLUSH_INTERVAL);
        if (!passiveInput.isFlushDue(now, phase)) return;
        var grid = getMainNode().getGrid();
        if (grid == null || !(getInterfaceLogic() instanceof OverloadedInterfaceLogic logic)) return;
        logic.getProxiedStorage().runWithNetworkGuard(() -> passiveInput.flush(
                grid.getStorageService().getInventory(), machineSource, now, phase,
                () -> saveImportBufferChanges(now)));
    }

    public AppEngInternalInventory getFilterInv() {
        return filterInv;
    }

    public void rebuildFilter() {
        exactImportPlan = null;
        importFilterMatcher = key -> true;
        // 过滤器变动(无论是清空还是重填)都唤醒 IO:避免过滤器刚改完还卡在空转退避
        wakeWirelessIo();
        ItemStack filterStack = filterInv.getStackInSlot(0);
        if (filterStack.isEmpty()
                || !(filterStack.getItem() instanceof ICellWorkbenchItem cwi)) {
            importFilterKeys = null;
            importFilterFuzzyMode = null;
            importFilterInverted = false;
            return;
        }
        var config = cwi.getConfigInventory(filterStack);
        var keys = new HashSet<AEKey>();
        for (int i = 0; i < config.size(); i++) {
            var k = config.getKey(i); if (k != null) keys.add(k);
        }
        if (keys.isEmpty()) {
            importFilterKeys = null;
            importFilterFuzzyMode = null;
            importFilterInverted = false;
            return;
        }

        var upgrades = cwi.getUpgrades(filterStack);
        boolean hasFuzzy = upgrades.getInstalledUpgrades(AEItems.FUZZY_CARD) > 0;
        boolean hasInverter = upgrades.getInstalledUpgrades(AEItems.INVERTER_CARD) > 0;
        importFilterKeys = Set.copyOf(keys);
        importFilterFuzzyMode = hasFuzzy ? cwi.getFuzzyMode(filterStack) : null;
        importFilterInverted = hasInverter;
        importFilterMatcher = OverloadedFilterComponentItem.createMatcher(
                importFilterKeys, importFilterFuzzyMode, importFilterInverted);
    }

    // ── Mode accessors ───────────────────────────────────────────────────

    public InterfaceMode getInterfaceMode() { return interfaceMode; }
    public void setInterfaceMode(InterfaceMode m) {
        if (interfaceMode == m) return; interfaceMode = m;
        invalidateConnectionCache(); refreshEjectRegistrations();
        recomputeIdlePower();
        saveChanges(); markForUpdate();
    }

    public IOSpeedMode getIOSpeedMode() { return ioSpeedMode; }
    public void setIOSpeedMode(IOSpeedMode m) {
        if (ioSpeedMode == m) return; ioSpeedMode = m;
        wakeWirelessIo();
        recomputeIdlePower();
        saveChanges(); markForUpdate();
    }

    public ExportMode getExportMode() { return exportMode; }
    public void setExportMode(ExportMode m) {
        if (exportMode == m) return; exportMode = m;
        wakeWirelessIo(); saveChanges(); markForUpdate();
    }

    public ImportMode getImportMode() { return importMode; }
    public void setImportMode(ImportMode m) {
        if (importMode == m) return;
        var old = importMode; importMode = m;
        if ((old == ImportMode.EJECT) != (m == ImportMode.EJECT)) refreshEjectRegistrations();
        wakeWirelessIo();
        saveChanges(); markForUpdate();
    }

    public boolean isSlotUnlimited(int slot) {
        return slot >= 0 && slot < SLOT_COUNT && unlimitedSlots[slot];
    }
    public void setSlotUnlimited(int slot, boolean unlimited) {
        if (slot < 0 || slot >= SLOT_COUNT) return;
        if (unlimitedSlots[slot] == unlimited) return;
        unlimitedSlots[slot] = unlimited;
        invalidateExportConfigCache();
        saveChanges(); markForUpdate();
    }

    public void onGridIoConfigChanged() {
        invalidateExportConfigCache();
        wakeWirelessIo();
    }

    /** The native AE2 wrench direction controls normal item, fluid and energy I/O. */
    public @Nullable Direction getTargetDirection() {
        return getBlockState().getOptionalValue(PatternProviderBlock.PUSH_DIRECTION)
                .orElse(PushDirection.ALL).getDirection();
    }

    @Override
    public void setBlockState(BlockState state) {
        var oldDirection = getTargetDirection();
        super.setBlockState(state);
        if (oldDirection != getTargetDirection() && normalConnectionStates != null) {
            normalConnectionStates.clear();
            if (directedEnergyCache != null) directedEnergyCache.clear();
            if (level instanceof ServerLevel) wakeWirelessIo();
        }
    }

    /** Shared by item/fluid transfers and Applied Flux's adjacent energy ticker. */
    public boolean allowsNormalInteraction(Direction direction) {
        if (interfaceMode != InterfaceMode.NORMAL) return false;
        var targetDirection = getTargetDirection();
        if (targetDirection != null) return direction == targetDirection;
        var grid = getMainNode().getGrid();
        return grid != null && level instanceof ServerLevel sl
                && !NormalInterfaceTargetPolicy.isProtectedTarget(
                        sl, getBlockPos().relative(direction), direction.getOpposite(), grid);
    }

    public void invalidateInductionCardCache() {
        inductionCardCacheDirty = true;
        directedEnergyCache.clear();
        wakeWirelessIo();
    }

    void recomputeIdlePower() {
        double idle = IDLE_BASE;
        if (interfaceMode == InterfaceMode.WIRELESS) {
            idle += IDLE_WIRELESS_BONUS;
            idle += connections.size() * IDLE_PER_CONNECTION;
        }
        if (ioSpeedMode == IOSpeedMode.FAST) {
            idle *= IDLE_FAST_MULTIPLIER;
        }
        getMainNode().setIdlePowerUsage(idle);
    }

    // ── Wireless connections ─────────────────────────────────────────────

    public List<WirelessConnection> getConnections() { return Collections.unmodifiableList(connections); }

    public boolean addOrUpdateConnection(WirelessConnection conn) {
        if (!isLocalDimension(conn.dimension())) {
            return false;
        }
        int index = indexOfConnectionEndpoint(conn.dimension(), conn.pos(), conn.boundFace());
        if (index >= 0) {
            if (connections.get(index).equals(conn)) {
                return true;
            }
            connections.set(index, conn);
            invalidConnectionScanCursor = 0;
            invalidateConnectionCache(); refreshEjectRegistrations();
            recomputeIdlePower();
            saveChanges(); markForUpdate();
            return true;
        }
        if (connections.size() >= MAX_WIRELESS_CONNECTIONS) {
            return false;
        }
        connections.add(conn);
        invalidConnectionScanCursor = 0;
        invalidateConnectionCache(); refreshEjectRegistrations();
        recomputeIdlePower();
        saveChanges(); markForUpdate();
        return true;
    }

    public boolean removeConnection(ResourceKey<Level> dim, BlockPos pos, Direction face) {
        int index = indexOfConnectionEndpoint(dim, pos, face);
        if (index < 0) {
            return false;
        }
        connections.remove(index);
        invalidConnectionScanCursor = 0;
        invalidateConnectionCache(); refreshEjectRegistrations();
        recomputeIdlePower();
        saveChanges(); markForUpdate();
        return true;
    }

    public boolean removeConnection(ResourceKey<Level> dim, BlockPos pos) {
        int index = WirelessConnectionLists.indexOf(connections, dim, pos);
        if (index < 0) {
            return false;
        }
        connections.remove(index);
        invalidConnectionScanCursor = 0;
        invalidateConnectionCache(); refreshEjectRegistrations();
        recomputeIdlePower();
        saveChanges(); markForUpdate();
        return true;
    }

    private int indexOfConnectionEndpoint(ResourceKey<Level> dimension, BlockPos pos, Direction face) {
        return ConnectionEndpoints.indexOfEndpoint(
                connections,
                dimension,
                pos,
                face,
                WirelessConnection::dimension,
                WirelessConnection::pos,
                WirelessConnection::boundFace);
    }

    public int clearInvalidConnections() {
        return pruneInvalidConnections(Integer.MAX_VALUE);
    }

    public int pruneInvalidConnections(int maxChecks) {
        if (!(level instanceof ServerLevel serverLevel) || maxChecks <= 0 || connections.isEmpty()) {
            return 0;
        }

        var result = WirelessConnectionLists.pruneInvalid(
                connections, invalidConnectionScanCursor, maxChecks,
                serverLevel, getBlockPos());
        invalidConnectionScanCursor = result.nextCursor();
        if (result.removed() > 0) onConnectionsPruned();
        return result.removed();
    }

    private void onConnectionsPruned() {
        invalidateConnectionCache();
        refreshEjectRegistrations();
        recomputeIdlePower();
        saveChanges();
        markForUpdate();
    }

    private void tickWirelessConnectionCleanup(ServerLevel level) {
        if (connections.isEmpty()
                || !WirelessConnectionValidator.shouldRunPeriodicPrune(level, getBlockPos())) {
            return;
        }
        pruneInvalidConnections(WirelessConnectionValidator.PERIODIC_PRUNE_MAX_CHECKS);
    }

    private boolean isLocalDimension(ResourceKey<Level> dimension) {
        return WirelessConnectionLists.isLocalDimension(level, dimension);
    }

    // ── Connection state management ──────────────────────────────────────

    private ConnectionState getOrCreateState(WirelessConnection conn) {
        return connectionStates.computeIfAbsent(conn, k -> new ConnectionState());
    }

    private void invalidateConnectionCache() {
        connectionsDirty = true;
        validConnectionsCache = List.of(); validConnectionsCacheTick = -1;
        if (!validEnergyTargetsCache.isEmpty()) {
            validEnergyTargetsCache = List.of();
        }
        validEnergyTargetsVersion++;
        connectionStates.clear();
        normalConnectionStates.clear();
        directedEnergyCache.clear();
        resetIOWheel();
        wirelessDistributor.clearTickState(true);
        alertGridTicker();
    }

    private void resetIOWheel() {
        for (var slot : ioWheel) {
            slot.clear();
        }
        dueIoEntries.clear();
        ioEntryCount = 0;
        importBackpressureWaiters.clear();
        lastIOWheelTick = -1;
        lastIOEntryRefreshTick = Long.MIN_VALUE;
        ioScheduleGeneration++;
        ioWheelDirty = true;
    }

    private void wakeWirelessIo() {
        for (var state : connectionStates.values()) {
            state.resetWirelessIo(ioSpeedMode);
        }
        for (var state : normalConnectionStates.values()) {
            state.resetWirelessIo(ioSpeedMode);
        }
        keyTypeLockUntil.clear();
        importBufferFlushState.resetPasses();
        resetIOWheel();
        alertGridTicker();
    }

    private void alertGridTicker() {
        getMainNode().ifPresent((grid, node) ->
                grid.getTickManager().alertDevice(node));
    }

    private void invalidateExportConfigCache() {
        exactImportPlan = null;
        exportConfigCache.clear();
        exportConfigCacheValid = false;
        exportItemBatchEligible = false;
        exportBlacklistCache = Set.of();
        exportBlacklistTick = -1;
        alertGridTicker();
    }

    private List<WirelessConnection> getOrRefreshValidConnections(
            ServerLevel sl, long gameTick) {
        if (!connectionsDirty
                && gameTick - validConnectionsCacheTick < VALIDATE_INTERVAL)
            return validConnectionsCache;
        var valid = new ArrayList<WirelessConnection>();
        boolean removed = connections.removeIf(connection -> {
            var status = WirelessConnectionValidator.validate(sl, getBlockPos(), connection);
            if (status == WirelessConnectionValidator.Status.VALID) valid.add(connection);
            return status == WirelessConnectionValidator.Status.REMOVE;
        });
        if (removed) {
            invalidConnectionScanCursor = 0;
            onConnectionsPruned();
        }
        var newCache = List.copyOf(valid);
        if (!newCache.equals(validConnectionsCache)) {
            validConnectionsCache = newCache;
            rebuildEnergyTargets();
        }
        validConnectionsCacheTick = gameTick; connectionsDirty = false;
        return validConnectionsCache;
    }

    /**
     * Project the current valid wireless connections into a list of
     * {@link WirelessEnergyAPI.Target} records and bump the version stamp so
     * the shared distributor refreshes its per-target caches on the next
     * tick.
     */
    private void rebuildEnergyTargets() {
        if (validConnectionsCache.isEmpty()) {
            validEnergyTargetsCache = List.of();
        } else {
            var snapshot = new ArrayList<WirelessEnergyAPI.Target>(validConnectionsCache.size());
            for (var conn : validConnectionsCache) {
                snapshot.add(new WirelessEnergyAPI.Target(
                        conn.dimension(), conn.pos(), conn.boundFace()));
            }
            validEnergyTargetsCache = List.copyOf(snapshot);
        }
        validEnergyTargetsVersion++;
    }

    @Nullable
    private ServerLevel resolveTargetLevel(
            ServerLevel origin, WirelessConnection conn) {
        if (!conn.dimension().equals(origin.dimension())) return null;
        if (!WirelessConnectionRange.isConnectorLinkInRange(
                origin.dimension(), getBlockPos(), conn.dimension(), conn.pos())) {
            return null;
        }
        return origin.isLoaded(conn.pos()) ? origin : null;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Server tick
    // ══════════════════════════════════════════════════════════════════════

    public static void serverTick(Level level, BlockPos pos, BlockState state,
                                   OverloadedInterfaceBlockEntity be) {
        if (level == null || level.isClientSide()) return;
        if (!(level instanceof ServerLevel sl)) return;
        be.frequencyBinding.serverTick();
        be.tickWirelessConnectionCleanup(sl);
        if (!be.hasServerEnergyWork()) return;

        // Energy stays on the block-entity ticker. Item I/O is driven by the
        // existing AE2 IGridTickable service so it follows node/channel activity.
        be.tickEnergyTransfer(sl);
    }

    private boolean hasServerEnergyWork() {
        boolean wirelessMode = interfaceMode == InterfaceMode.WIRELESS;
        boolean hasConnections = !connections.isEmpty();
        boolean hasEnergyOutput = getTargetDirection() != null;
        boolean hasFeKey = AppFluxHelper.FE_KEY != null;
        boolean mayTransferEnergy = wirelessMode ? hasConnections : hasEnergyOutput;
        boolean hasInduction = mayTransferEnergy && hasFeKey && hasInductionCard();

        return OverloadedInterfaceTickDecider.hasServerEnergyWork(
                wirelessMode,
                hasConnections,
                hasEnergyOutput,
                hasFeKey,
                hasInduction);
    }

    public boolean hasGridItemIoWork() {
        return OverloadedInterfaceTickDecider.hasGridItemIoWork(
                interfaceMode == InterfaceMode.WIRELESS,
                !importBuffer.isEmpty() || !passiveInput.isEmpty(),
                !connections.isEmpty(),
                hasAutoImportWork(),
                hasActiveExportWork());
    }

    private boolean hasActiveExportWork() {
        if (exportMode != ExportMode.AUTO) return false;
        refreshExportConfigCache();
        return !exportConfigCache.isEmpty();
    }

    private boolean hasExportEntriesForType(AEKeyType keyType) {
        if (exportMode != ExportMode.AUTO) return false;
        refreshExportConfigCache();
        return exportConfigCache.containsKey(keyType);
    }

    private boolean isKeyTypeNeeded(AEKeyType keyType, boolean activeImport, boolean activeExport) {
        if (!isWirelessIoKeyType(keyType)) return false;
        return (activeImport && isImportKeyTypeAllowed(keyType))
                || (activeExport && hasExportEntriesForType(keyType));
    }

    public void tickGridItemIo() {
        if (!(level instanceof ServerLevel sl) || !getMainNode().isActive()) {
            return;
        }
        flushPassiveInput(sl.getGameTime());
        if (interfaceMode == InterfaceMode.WIRELESS) {
            if (WirelessIoPerformanceProbe.shouldMeasureIoBody()) {
                long started = System.nanoTime();
                try {
                    tickWirelessIO(sl);
                } finally {
                    WirelessIoPerformanceProbe.recordWirelessInterfaceIo(
                            System.nanoTime() - started,
                            connections.size(),
                            ioSpeedMode == IOSpeedMode.FAST);
                }
            } else {
                tickWirelessIO(sl);
            }
        } else {
            tickNormalIO(sl);
        }
    }

    private void tickNormalIO(ServerLevel sl) {
        if (interfaceMode != InterfaceMode.NORMAL) return;
        var grid = getMainNode().getGrid();
        if (grid == null) return;

        long now = sl.getGameTime();
        var meStorage = grid.getStorageService().getInventory();
        var source = machineSource;

        flushImportBuffer(meStorage, source, now);

        boolean activeImport = hasAutoImportWork();
        boolean activeExport = hasActiveExportWork();
        if (!activeImport && !activeExport) return;

        for (var direction : normalIoDirections()) {
            if (!allowsNormalInteraction(direction)) continue;
            var conn = new WirelessConnection(
                    sl.dimension(),
                    getBlockPos().relative(direction),
                    direction.getOpposite());
            var state = normalConnectionStates.computeIfAbsent(
                    direction, ignored -> new ConnectionState());
            var wrappers = state.resolveWrappers(sl, conn, true,
                    type -> isKeyTypeNeeded(type, activeImport, activeExport));
            if (wrappers == null) continue;

            for (var wrapperEntry : wrappers.entrySet()) {
                var keyType = wrapperEntry.getKey();
                if (!isWirelessIoKeyType(keyType)) continue;
                var wrapper = wrapperEntry.getValue();
                if (activeImport && isImportKeyTypeAllowed(keyType)) {
                    runNormalImportIfDue(state, keyType, wrapper, source, now);
                }
                if (activeExport && hasExportEntriesForType(keyType)) {
                    runNormalExportIfDue(state, keyType, wrapper, meStorage, source, now);
                }
            }
        }
    }

    private List<Direction> normalIoDirections() {
        var direction = getTargetDirection();
        if (OverloadedInterfaceTickDecider.normalIoDirectionCount(direction != null) == 1
                && direction != null) {
            return List.of(direction);
        }
        return ALL_NORMAL_IO_DIRECTIONS;
    }

    private void runNormalImportIfDue(ConnectionState state, AEKeyType keyType,
                                      MEStorage wrapper, IActionSource source, long now) {
        var cd = state.cdFor(keyType, IoDirection.IMPORT);
        if (cd.cooldownUntil() > now) return;

        long locked = lockedUntil(keyType, now);
        if (locked > now) {
            // Keep the due deadline so a successful flush resumes immediately.
            return;
        }

        runExtract(state, keyType, wrapper, source, now, IMPORT_TRANSFER_LIMIT);
    }

    private void runNormalExportIfDue(ConnectionState state, AEKeyType keyType,
                                      MEStorage wrapper, MEStorage meStorage,
                                      IActionSource source, long now) {
        var cd = state.cdFor(keyType, IoDirection.EXPORT);
        if (cd.cooldownUntil() > now) return;

        runExport(state, keyType, wrapper, meStorage, source, now);
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Wireless I/O — timing wheel, per-keytype cooldown, persistent buffer
    // ══════════════════════════════════════════════════════════════════════

    private void tickWirelessIO(ServerLevel sl) {
        if (interfaceMode != InterfaceMode.WIRELESS) return;
        var grid = getMainNode().getGrid();
        if (grid == null) return;

        long now = sl.getGameTime();
        var meStorage = grid.getStorageService().getInventory();
        var source = machineSource;

        flushImportBuffer(meStorage, source, now);

        boolean activeImport = hasAutoImportWork();
        boolean activeExport = hasActiveExportWork();
        if (!activeImport && !activeExport) return;

        var valid = getOrRefreshValidConnections(sl, now);
        if (valid.isEmpty()) return;

        refreshIOWheel(sl, valid, now, activeImport, activeExport);
        pollIOWheel(now);
        importBackpressureWaiters.resumeReady(keyTypeLockUntil, now, dueIoEntries);

        java.util.function.Predicate<AEKeyType> neededFilter =
                type -> isKeyTypeNeeded(type, activeImport, activeExport);
        List<ExportConfigEntry> batchableItemEntries = null;
        if (activeExport && ioSpeedMode == IOSpeedMode.FAST) {
            refreshExportConfigCache();
            if (exportItemBatchEligible) {
                batchableItemEntries = exportConfigCache.get(AEKeyType.items());
            }
        }
        int batchedCount = 0;
        for (var entry : dueIoEntries) {
            if (!isEntryStillValid(entry)) continue;

            if (entry.direction == IoDirection.IMPORT && lockedUntil(entry.keyType, now) > now) {
                importBackpressureWaiters.park(entry);
                continue;
            }

            var targetLevel = resolveTargetLevel(sl, entry.conn);
            if (targetLevel == null) {
                entry.state.cdFor(entry.keyType, entry.direction).onFail(now, ioSpeedMode);
                rescheduleEntry(entry, now);
                continue;
            }

            var wrappers = entry.state.resolveWrappers(targetLevel, entry.conn, false, neededFilter);
            var wrapper = wrappers != null ? wrappers.get(entry.keyType) : null;
            if (wrapper == null) {
                entry.state.cdFor(entry.keyType, entry.direction).onFail(now, ioSpeedMode);
                rescheduleEntry(entry, now);
                continue;
            }

            if (entry.direction == IoDirection.IMPORT) {
                runExtract(entry.state, entry.keyType, wrapper, source, now, IMPORT_TRANSFER_LIMIT);
                rescheduleEntry(entry, now);
            } else if (batchableItemEntries != null && entry.keyType == AEKeyType.items()
                    && wrapper instanceof ExternalStorageFacade) {
                var handler = entry.state.resolveItemHandler();
                var target = entry.state.storageBERef != null ? entry.state.storageBERef.get() : null;
                var directBarrel = handler != null ? asDirectVanillaBarrel(target, handler) : null;
                if (directBarrel != null) {
                    var items = ((com.moakiee.ae2lt.mixin.BarrelBlockEntityAccessor) directBarrel).ae2lt$getItems();
                    if (items.size() <= 32) {
                        BatchedBarrelExport slotObj;
                        if (batchedCount < batchedBarrelExports.size()) {
                            slotObj = batchedBarrelExports.get(batchedCount);
                        } else {
                            slotObj = new BatchedBarrelExport();
                            batchedBarrelExports.add(slotObj);
                        }
                        slotObj.entry = entry;
                        slotObj.wrapper = wrapper;
                        slotObj.barrel = directBarrel;
                        slotObj.items = items;
                        slotObj.maxStack = directBarrel.getMaxStackSize();
                        slotObj.plan = entry.state.exportPlan(AEKeyType.items(), batchableItemEntries);
                        batchedCount++;
                        continue;
                    }
                }
                runExport(entry.state, entry.keyType, wrapper, meStorage, source, now);
                rescheduleEntry(entry, now);
            } else {
                runExport(entry.state, entry.keyType, wrapper, meStorage, source, now);
                rescheduleEntry(entry, now);
            }
        }
        if (batchedCount == 1) {
            var single = batchedBarrelExports.get(0);
            runExport(single.entry.state, single.entry.keyType, single.wrapper, meStorage, source, now);
            rescheduleEntry(single.entry, now);
            single.reset();
        } else if (batchedCount > 1) {
            flushBatchedBarrelExports(batchedCount, batchableItemEntries, grid, meStorage, source, now);
        }
        dueIoEntries.clear();
    }

    private void flushBatchedBarrelExports(int count, List<ExportConfigEntry> entries,
                                           appeng.api.networking.IGrid grid, MEStorage me,
                                           IActionSource src, long now) {
        int keyCount = entries.size();
        int totalCells = count * keyCount;
        if (batchWant.length < totalCells) {
            batchWant = new int[totalCells];
            batchSlot = new int[totalCells];
        }
        java.util.Arrays.fill(batchKeyDemand, 0, keyCount, 0L);
        java.util.Arrays.fill(batchKeyExtracted, 0, keyCount, 0L);
        java.util.Arrays.fill(batchKeyNeedsStockCheck, 0, keyCount, false);
        java.util.Arrays.fill(batchKeyHasStock, 0, keyCount, false);

        double totalAeCost = 0.0;
        for (int b = 0; b < count; b++) {
            totalAeCost += planBatchedBarrel(batchedBarrelExports.get(b), entries, b * keyCount, now);
        }

        // Preserve exact sequential cutoff order under scarce AE power.
        if (totalAeCost > 0.0 && !PowerCostUtil.canAfford(grid, totalAeCost)) {
            for (int b = 0; b < count; b++) {
                var target = batchedBarrelExports.get(b);
                runExport(target.entry.state, target.entry.keyType, target.wrapper, me, src, now);
                rescheduleEntry(target.entry, now);
                target.reset();
            }
            return;
        }

        for (int k = 0; k < keyCount; k++) {
            var key = entries.get(k).key();
            long demand = batchKeyDemand[k];
            if (demand > 0L) {
                long extracted = me.extract(key, demand, Actionable.MODULATE, src);
                batchKeyExtracted[k] = extracted;
                if (batchKeyNeedsStockCheck[k]) {
                    batchKeyHasStock[k] = extracted >= demand
                            ? me.extract(key, 1, Actionable.SIMULATE, src) > 0
                            : extracted > 0;
                }
            } else if (batchKeyNeedsStockCheck[k]) {
                batchKeyHasStock[k] = me.extract(key, entries.get(k).maxAmount(), Actionable.SIMULATE, src) > 0;
            }
        }

        double actualAeCost = 0.0;
        for (int b = 0; b < count; b++) {
            actualAeCost += applyBatchedBarrel(batchedBarrelExports.get(b), entries, b * keyCount, now);
        }
        if (actualAeCost > 0.0) {
            PowerCostUtil.consumeRaw(grid, actualAeCost);
        }
        for (int k = 0; k < keyCount; k++) {
            long leftover = batchKeyExtracted[k];
            if (leftover > 0L) {
                addToImportBuffer(entries.get(k).key(), leftover);
                saveImportBufferChanges(now);
            }
        }
    }

    private double planBatchedBarrel(BatchedBarrelExport target, List<ExportConfigEntry> entries,
                                     int base, long now) {
        var items = target.items;
        int slots = items.size();
        int barrelMaxStack = target.maxStack;
        var transfers = target.plan.transfers();
        int keyCount = entries.size();

        int fullSlotMask = 0;
        boolean hasAnyRoom = false;
        for (int slot = 0; slot < slots; slot++) {
            var stack = items.get(slot);
            if (stack.isEmpty()) {
                hasAnyRoom = true;
            } else if (stack.getCount() < Math.min(barrelMaxStack, stack.getMaxStackSize())) {
                hasAnyRoom = true;
            } else {
                fullSlotMask |= (1 << slot);
            }
        }
        if (!hasAnyRoom) {
            for (int k = 0; k < keyCount; k++) {
                if (now < transfers[k].untilTick) {
                    batchWant[base + k] = 0;
                } else {
                    batchWant[base + k] = -1;
                    batchKeyNeedsStockCheck[k] = true;
                }
                batchSlot[base + k] = -1;
            }
            return 0.0;
        }

        double aeCost = 0.0;
        int unavailableMask = fullSlotMask;
        for (int k = 0; k < keyCount; k++) {
            var transfer = transfers[k];
            if (now < transfer.untilTick) {
                batchWant[base + k] = 0;
                batchSlot[base + k] = -1;
                continue;
            }
            var entry = entries.get(k);
            var itemKey = (AEItemKey) entry.key();
            int requested = (int) entry.maxAmount();
            var requestedStack = itemKey.getReadOnlyStack();
            int baseLimit = Math.min(requestedStack.getMaxStackSize(), barrelMaxStack);
            int preferred = transfer.preferredSlot;
            if (preferred < 0 || preferred >= slots) preferred = -1;

            if (preferred >= 0 && (unavailableMask & (1 << preferred)) == 0) {
                var prefStack = items.get(preferred);
                if (prefStack.isEmpty()) {
                    int take = Math.min(requested, Math.max(0, baseLimit));
                    if (take > 0) {
                        unavailableMask |= (1 << preferred);
                        batchWant[base + k] = take;
                        batchSlot[base + k] = preferred;
                        batchKeyDemand[k] += take;
                        aeCost += PowerCostUtil.cost(itemKey, take);
                        continue;
                    }
                } else if (ItemStack.isSameItemSameComponents(requestedStack, prefStack)) {
                    int limit = Math.min(baseLimit, prefStack.getMaxStackSize());
                    int room = Math.max(0, limit - prefStack.getCount());
                    if (room >= requested) {
                        batchWant[base + k] = requested;
                        batchSlot[base + k] = preferred;
                        batchKeyDemand[k] += requested;
                        aeCost += PowerCostUtil.cost(itemKey, requested);
                        continue;
                    }
                }
            }

            int accepted = 0;
            int singleSlot = -1;
            int tempEmptyMask = 0;
            if (preferred >= 0 && (unavailableMask & (1 << preferred)) == 0) {
                var stack = items.get(preferred);
                if (stack.isEmpty()) {
                    int room = Math.min(requested, Math.max(0, baseLimit));
                    if (room > 0) {
                        accepted = room;
                        singleSlot = preferred;
                        tempEmptyMask |= (1 << preferred);
                    }
                } else if (ItemStack.isSameItemSameComponents(requestedStack, stack)) {
                    int limit = Math.min(baseLimit, stack.getMaxStackSize());
                    int room = Math.min(requested, Math.max(0, limit - stack.getCount()));
                    if (room > 0) {
                        accepted = room;
                        singleSlot = preferred;
                    }
                }
            }
            for (int slot = 0; slot < slots && accepted < requested; slot++) {
                if (slot == preferred || ((unavailableMask | tempEmptyMask) & (1 << slot)) != 0) continue;
                var stack = items.get(slot);
                if (stack.isEmpty()) {
                    int room = Math.min(requested - accepted, Math.max(0, baseLimit));
                    if (room > 0) {
                        singleSlot = accepted == 0 ? slot : -1;
                        if (accepted == 0) transfer.preferredSlot = slot;
                        accepted += room;
                        tempEmptyMask |= (1 << slot);
                    }
                } else if (ItemStack.isSameItemSameComponents(requestedStack, stack)) {
                    int limit = Math.min(baseLimit, stack.getMaxStackSize());
                    int room = Math.min(requested - accepted, Math.max(0, limit - stack.getCount()));
                    if (room > 0) {
                        singleSlot = accepted == 0 ? slot : -1;
                        if (accepted == 0) transfer.preferredSlot = slot;
                        accepted += room;
                    }
                }
            }
            if (accepted > 0) {
                unavailableMask |= tempEmptyMask;
                batchWant[base + k] = accepted;
                batchSlot[base + k] = singleSlot;
                batchKeyDemand[k] += accepted;
                aeCost += PowerCostUtil.cost(itemKey, accepted);
            } else {
                batchWant[base + k] = -1;
                batchSlot[base + k] = -1;
                batchKeyNeedsStockCheck[k] = true;
            }
        }
        return aeCost;
    }

    private double applyBatchedBarrel(BatchedBarrelExport target, List<ExportConfigEntry> entries,
                                      int base, long now) {
        var items = target.items;
        int barrelMaxStack = target.maxStack;
        var transfers = target.plan.transfers();
        int keyCount = entries.size();
        long next = Long.MAX_VALUE;
        boolean barrelDirty = false;
        double actualAeCost = 0.0;
        try {
            for (int k = 0; k < keyCount; k++) {
                var transfer = transfers[k];
                int want = batchWant[base + k];
                if (want > 0) {
                    long avail = batchKeyExtracted[k];
                    if (avail <= 0L) {
                        transfer.unavailable(now, ioSpeedMode);
                    } else {
                        var entry = entries.get(k);
                        var itemKey = (AEItemKey) entry.key();
                        int give = (int) Math.min(want, avail);
                        batchKeyExtracted[k] = avail - give;
                        int fastSlot = batchSlot[base + k];
                        int inserted;
                        if (fastSlot >= 0) {
                            var existing = items.get(fastSlot);
                            if (existing.isEmpty()) {
                                items.set(fastSlot, itemKey.toStack(give));
                            } else {
                                existing.grow(give);
                            }
                            inserted = give;
                            transfer.preferredSlot = fastSlot;
                        } else {
                            inserted = (int) insertIntoDirectBarrel(transfer, items, barrelMaxStack, itemKey, give);
                        }
                        if (inserted > 0) {
                            actualAeCost += PowerCostUtil.cost(itemKey, inserted);
                            boolean requestLimited = want >= entry.maxAmount() || give < want || inserted < give;
                            transfer.accepted(now, inserted, requestLimited, ioSpeedMode, -1);
                            barrelDirty = true;
                        } else {
                            transfer.rejected(now, ioSpeedMode);
                        }
                        int overflow = give - inserted;
                        if (overflow > 0) {
                            addToImportBuffer(itemKey, overflow);
                            saveImportBufferChanges(now);
                        }
                    }
                } else if (want == -1) {
                    if (batchKeyHasStock[k]) {
                        transfer.rejected(now, ioSpeedMode, -1);
                    } else {
                        transfer.unavailable(now, ioSpeedMode);
                    }
                }
                next = Math.min(next, transfer.untilTick);
            }
        } finally {
            if (barrelDirty) {
                target.barrel.setChanged();
            }
            var cd = target.entry.state.cdFor(AEKeyType.items(), IoDirection.EXPORT);
            cd.cooldownUntil = Math.max(now + 1, next);
            rescheduleEntry(target.entry, now);
            target.reset();
        }
        return actualAeCost;
    }

    private void refreshIOWheel(ServerLevel sl, List<WirelessConnection> valid,
                                long now, boolean activeImport, boolean activeExport) {
        if (!ioWheelDirty && lastIOEntryRefreshTick == now) return;
        if (ioWheelDirty || lastIOEntryRefreshTick == Long.MIN_VALUE
                || now < lastIOEntryRefreshTick
                || now - lastIOEntryRefreshTick >= WRAPPER_REFRESH_TICKS) {
            refreshIOEntries(sl, valid, 0, valid.size(), now, activeImport, activeExport);
        } else {
            // Discovery has the same 20-tick bound; ordinary due transfers below
            // still execute every tick. Catch up only the slices actually missed.
            for (long tick = lastIOEntryRefreshTick + 1; tick <= now; tick++) {
                int phase = (int) Math.floorMod(tick, WRAPPER_REFRESH_TICKS);
                int start = (int) ((long) phase * valid.size() / WRAPPER_REFRESH_TICKS);
                int end = (int) ((long) (phase + 1) * valid.size() / WRAPPER_REFRESH_TICKS);
                refreshIOEntries(sl, valid, start, end, now, activeImport, activeExport);
            }
        }
        lastIOEntryRefreshTick = now;
        ioWheelDirty = false;
    }

    private void refreshIOEntries(ServerLevel sl, List<WirelessConnection> valid,
                                   int start, int end, long now,
                                   boolean activeImport, boolean activeExport) {
        java.util.function.Predicate<AEKeyType> neededFilter =
                type -> isKeyTypeNeeded(type, activeImport, activeExport);
        for (int index = start; index < end; index++) {
            var conn = valid.get(index);
            var state = getOrCreateState(conn);
            var targetLevel = resolveTargetLevel(sl, conn);
            if (targetLevel == null) continue;
            var wrappers = state.resolveWrappers(targetLevel, conn, true, neededFilter);
            if (wrappers == null || wrappers.isEmpty()) continue;
            for (var keyType : wrappers.keySet()) {
                if (!isWirelessIoKeyType(keyType)) continue;
                if (activeImport && isImportKeyTypeAllowed(keyType)) {
                    ensureIOEntry(conn, state, keyType, IoDirection.IMPORT, now);
                }
                if (activeExport && hasExportEntriesForType(keyType)) {
                    ensureIOEntry(conn, state, keyType, IoDirection.EXPORT, now);
                }
            }
        }
    }

    private void ensureIOEntry(WirelessConnection conn, ConnectionState state,
                               AEKeyType keyType, IoDirection direction, long now) {
        var entries = direction == IoDirection.IMPORT ? state.importEntries : state.exportEntries;
        var existing = entries.get(keyType);
        if (existing != null && existing.generation == ioScheduleGeneration) {
            return;
        }
        var entry = new IoScheduledEntry(conn, state, keyType, direction, ioScheduleGeneration);
        entry.state.cdFor(keyType, direction).reset(ioSpeedMode);
        entries.put(keyType, entry);
        ioEntryCount++;
        scheduleEntryAt(entry, now + 1);
    }

    private static boolean isWirelessIoKeyType(AEKeyType keyType) {
        if (AppFluxHelper.FE_KEY != null && keyType == AppFluxHelper.FE_KEY.getType()) {
            return false;
        }
        return true;
    }

    private void pollIOWheel(long now) {
        dueIoEntries.clear();
        long start;
        if (lastIOWheelTick < 0) {
            start = now;
        } else if (now - lastIOWheelTick >= IO_WHEEL_SLOTS) {
            start = now - IO_WHEEL_SLOTS + 1;
        } else {
            start = lastIOWheelTick + 1;
        }
        for (long tick = start; tick <= now; tick++) {
            var slot = ioWheel[(int) (tick % IO_WHEEL_SLOTS)];
            if (slot.isEmpty()) continue;
            dueIoEntries.addAll(slot);
            slot.clear();
        }
        lastIOWheelTick = now;
    }

    private boolean isEntryStillValid(IoScheduledEntry entry) {
        if (entry.generation != ioScheduleGeneration) return false;
        if (!isWirelessIoKeyType(entry.keyType)) return false;
        if (entry.direction == IoDirection.IMPORT) return hasAutoImportWork() && isImportKeyTypeAllowed(entry.keyType);
        return hasExportEntriesForType(entry.keyType);
    }

    private void scheduleEntryAt(IoScheduledEntry entry, long dueTick) {
        long target = Math.max(1, dueTick);
        entry.scheduledFor = target;
        ioWheel[(int) (target % IO_WHEEL_SLOTS)].add(entry);
    }

    private void rescheduleEntry(IoScheduledEntry entry, long now) {
        var cd = entry.state.cdFor(entry.keyType, entry.direction);
        scheduleEntryAt(entry, Math.max(now + 1, cd.cooldownUntil()));
    }

    // ── Import: remote wrapper.extract → persistent import buffer ────────

    private long runExtract(ConnectionState state, AEKeyType keyType, MEStorage wrapper,
                            IActionSource src, long now, long transferLimit) {
        var exactFilterKeys = getExactImportFilterKeys(keyType);
        var cd = state.cdFor(keyType, IoDirection.IMPORT);
        var handler = keyType == AEKeyType.items() && wrapper instanceof ExternalStorageFacade
                && (exactFilterKeys == null || ioSpeedMode == IOSpeedMode.NORMAL)
                ? state.resolveItemHandler() : null;
        long moved;
        if (handler != null) {
            // NORMAL observes each occupied output slot in the existing drain
            // pass. Empty unrelated slots are never counted as output capacity.
            var target = state.storageBERef != null ? state.storageBERef.get() : null;
            var directBarrel = asDirectVanillaBarrel(target, handler);
            moved = directBarrel != null
                    ? scanDirectBarrelSlots(directBarrel, state.importSlotKeys, transferLimit, cd, now)
                    : scanItemHandlerSlots(handler, state.importSlotKeys, transferLimit, cd, now);
            return moved;
        } else if (exactFilterKeys != null) {
            moved = extractExactImportKeys(keyType, wrapper, src, transferLimit, exactFilterKeys);
        } else {
            // Custom MEStorage wrappers keep their own transfer contract.
            moved = scanImportKeys(keyType, wrapper, src, transferLimit);
        }

        if (moved > 0) {
            saveImportBufferChanges(now);
            cd.onSuccess(now, ioSpeedMode);
        } else {
            cd.onFail(now, ioSpeedMode);
        }
        return moved;
    }

    private long extractExactImportKeys(AEKeyType keyType, MEStorage wrapper,
                                                IActionSource src, long transferLimit,
                                                List<AEKey> exactFilterKeys) {
        long budget = transferLimit;
        long moved = 0;
        for (var key : exactFilterKeys) {
            if (budget <= 0) break;
            if (key.getType() != keyType || !isImportAllowed(key)) continue;
            long available = wrapper.extract(key, budget,
                    Actionable.SIMULATE, src);
            if (available <= 0) continue;
            long extracted = importExtractToBuffer(key, Math.min(available, budget), wrapper, src);
            moved += extracted;
            budget -= extracted;
        }
        return moved;
    }

    private long scanImportKeys(AEKeyType keyType, MEStorage wrapper, IActionSource src,
                                long transferLimit) {
        var buffer = scanBuffer.acquire();
        try {
            wrapper.getAvailableStacks(buffer);
            long budget = transferLimit;
            long moved = 0;
            for (var available : buffer) {
                if (budget <= 0) break;
                var key = available.getKey();
                if (key.getType() != keyType || !isImportAllowed(key)) continue;
                long amount = available.getLongValue();
                if (amount <= 0) continue;
                long extracted = importExtractToBuffer(key, Math.min(amount, budget), wrapper, src);
                moved += extracted;
                budget -= extracted;
            }
            return moved;
        } finally {
            scanBuffer.release(buffer);
        }
    }

    private long importExtractToBuffer(AEKey key, long amount, MEStorage wrapper, IActionSource src) {
        if (amount <= 0) return 0;
        var grid = getMainNode().getGrid();
        long affordable = PowerCostUtil.maxAffordable(grid, key, amount);
        if (affordable <= 0) return 0;
        long extracted = wrapper.extract(key, affordable, Actionable.MODULATE, src);
        if (extracted > 0) {
            PowerCostUtil.consume(grid, key, extracted);
            addToImportBuffer(key, extracted);
        }
        return extracted;
    }

    @Nullable
    private ExactImportPlan getExactImportPlan() {
        if (importFilterKeys == null || importFilterInverted || importFilterFuzzyMode != null) return null;
        if (exactImportPlan == null) {
            exactImportPlan = new ExactImportPlan(importFilterKeys, getExportBlacklist());
        }
        return exactImportPlan;
    }

    @Nullable
    private List<AEKey> getExactImportFilterKeys(AEKeyType keyType) {
        var plan = getExactImportPlan();
        return plan != null ? plan.keysFor(keyType) : null;
    }

    private boolean hasAutoImportWork() {
        if (importMode != ImportMode.AUTO) return false;
        var plan = getExactImportPlan();
        return plan == null || plan.hasKeys();
    }

    private boolean isImportKeyTypeAllowed(AEKeyType keyType) {
        var plan = getExactImportPlan();
        return plan == null || plan.allowsType(keyType);
    }

    @Nullable
    private static BarrelBlockEntity asDirectVanillaBarrel(@Nullable BlockEntity target, IItemHandler handler) {
        if (target != null
                && target.getClass() == BarrelBlockEntity.class
                && handler.getClass() == net.neoforged.neoforge.items.wrapper.InvWrapper.class
                && ((net.neoforged.neoforge.items.wrapper.InvWrapper) handler).getInv() == target
                && target instanceof com.moakiee.ae2lt.mixin.BarrelBlockEntityAccessor) {
            var barrel = (BarrelBlockEntity) target;
            if (barrel.getLootTable() == null) {
                return barrel;
            }
        }
        return null;
    }

    /** Batched single-setChanged drain for exact vanilla BarrelBlockEntity + InvWrapper targets. */
    private long scanDirectBarrelSlots(BarrelBlockEntity barrel, ImportSlotKeyCache cache, long transferLimit,
                                       CooldownTracker cd, long now) {
        var items = ((com.moakiee.ae2lt.mixin.BarrelBlockEntityAccessor) barrel).ae2lt$getItems();
        int slots = items.size();
        int barrelMaxStack = barrel.getMaxStackSize();
        long budget = transferLimit;
        long moved = 0;
        cache.prepareSlots(slots);
        boolean batching = ioSpeedMode == IOSpeedMode.NORMAL;
        if (batching) cache.prepareBudgets(slots);
        int nextDrain = NORMAL_CD_MAX;
        var grid = getMainNode().getGrid();
        var blacklist = getExportBlacklist();
        boolean hasBlacklist = !blacklist.isEmpty();
        boolean hasFilter = importFilterKeys != null;

        if (slots <= 32) {
            int eligible = 0;
            long plannedBudget = budget;
            double totalAeCost = 0.0;
            for (int slot = 0; slot < slots && plannedBudget > 0; slot++) {
                var stack = items.get(slot);
                if (stack.isEmpty()) {
                    if (batching) cache.forgetDrain(slot);
                    continue;
                }
                var key = cache.keyForSlot(slot, stack, plainItemKeyCache);
                if (key == null || (hasBlacklist && blacklist.contains(key))
                        || (hasFilter && !importFilterMatcher.test(key))) {
                    if (batching) cache.forgetDrain(slot);
                    continue;
                }
                int count = stack.getCount();
                int request = (int) Math.min(count, plannedBudget);
                importBatchSlot[eligible] = slot;
                importBatchKey[eligible] = key;
                importBatchCount[eligible] = count;
                importBatchTake[eligible] = request;
                importBatchCap[eligible] = batching ? Math.min(barrelMaxStack, stack.getMaxStackSize()) : 0;
                totalAeCost += PowerCostUtil.cost(key, request);
                plannedBudget -= request;
                eligible++;
            }
            if (eligible == 0) {
                cd.onFail(now, ioSpeedMode);
                return 0;
            }
            if (totalAeCost <= 0.0 || PowerCostUtil.canAfford(grid, totalAeCost)) {
                boolean barrelDirty = false;
                try {
                    for (int i = 0; i < eligible; i++) {
                        int slot = importBatchSlot[i];
                        var key = importBatchKey[i];
                        int count = importBatchCount[i];
                        int take = importBatchTake[i];
                        if (take >= count) {
                            items.set(slot, ItemStack.EMPTY);
                        } else {
                            items.get(slot).shrink(take);
                        }
                        addToImportBuffer(key, take);
                        barrelDirty = true;
                        if (batching) {
                            nextDrain = Math.min(nextDrain,
                                    cache.drained(slot, now, count, take, importBatchCap[i]));
                        }
                        moved += take;
                        budget -= take;
                        importBatchKey[i] = null;
                    }
                    if (totalAeCost > 0.0) {
                        PowerCostUtil.consumeRaw(grid, totalAeCost);
                    }
                } finally {
                    if (barrelDirty) {
                        barrel.setChanged();
                    }
                }
                if (moved > 0) {
                    saveImportBufferChanges(now);
                    cd.onSuccess(now, ioSpeedMode);
                    if (batching && budget > 0) cd.cooldownUntil = now + nextDrain;
                } else {
                    cd.onFail(now, ioSpeedMode);
                }
                return moved;
            }
            java.util.Arrays.fill(importBatchKey, 0, eligible, null);
        }

        var energyAccess = passEnergyAccess;
        boolean barrelDirty = false;
        try {
            for (int slot = 0; slot < slots && budget > 0; slot++) {
                var stack = items.get(slot);
                if (stack.isEmpty()) {
                    if (batching) cache.forgetDrain(slot);
                    continue;
                }
                var key = cache.keyForSlot(slot, stack, plainItemKeyCache);
                if (key == null || (hasBlacklist && blacklist.contains(key))
                        || (hasFilter && !importFilterMatcher.test(key))) {
                    if (batching) cache.forgetDrain(slot);
                    continue;
                }
                int count = stack.getCount();
                int capacity = batching ? Math.min(barrelMaxStack, stack.getMaxStackSize()) : 0;
                long request = Math.min(count, budget);
                long affordable = energyAccess.maxAffordable(grid, key, request);
                long extracted = 0;
                if (affordable > 0) {
                    int take = (int) Math.min(count, affordable);
                    if (take >= count) {
                        items.set(slot, ItemStack.EMPTY);
                    } else {
                        stack.shrink(take);
                    }
                    addToImportBuffer(key, take);
                    energyAccess.consume(grid, key, take);
                    extracted = take;
                    barrelDirty = true;
                }
                if (batching) nextDrain = Math.min(nextDrain, cache.drained(slot, now, count, extracted, capacity));
                moved += extracted;
                budget -= extracted;
            }
        } finally {
            if (barrelDirty) {
                barrel.setChanged();
            }
        }
        if (moved > 0) {
            saveImportBufferChanges(now);
            cd.onSuccess(now, ioSpeedMode);
            if (batching && budget > 0) cd.cooldownUntil = now + nextDrain;
        } else {
            cd.onFail(now, ioSpeedMode);
        }
        return moved;
    }

    /** Walk each live item slot once instead of rescanning all slots per key. */
    private long scanItemHandlerSlots(IItemHandler handler, ImportSlotKeyCache cache, long transferLimit,
                                     CooldownTracker cd, long now) {
        long budget = transferLimit;
        long moved = 0;
        int slots = handler.getSlots();
        cache.prepareSlots(slots);
        boolean batching = ioSpeedMode == IOSpeedMode.NORMAL;
        var energyAccess = passEnergyAccess;
        if (batching) cache.prepareBudgets(slots);
        int nextDrain = NORMAL_CD_MAX;
        for (int slot = 0; slot < slots && budget > 0; slot++) {
            var stack = handler.getStackInSlot(slot);
            if (stack.isEmpty()) {
                if (batching) cache.forgetDrain(slot);
                continue;
            }
            var key = cache.keyForSlot(slot, stack);
            if (key == null || !isImportAllowed(key)) {
                if (batching) cache.forgetDrain(slot);
                continue;
            }
            int count = stack.getCount();
            int capacity = batching ? Math.min(handler.getSlotLimit(slot), stack.getMaxStackSize()) : 0;
            long extracted = importExtractSlotToBuffer(handler, slot, key, Math.min(count, budget), energyAccess);
            if (batching) nextDrain = Math.min(nextDrain, cache.drained(slot, now, count, extracted, capacity));
            moved += extracted;
            budget -= extracted;
        }
        if (moved > 0) {
            saveImportBufferChanges(now);
            cd.onSuccess(now, ioSpeedMode);
            if (batching && budget > 0) cd.cooldownUntil = now + nextDrain;
        } else {
            cd.onFail(now, ioSpeedMode);
        }
        return moved;
    }

    private long importExtractSlotToBuffer(IItemHandler handler, int slot, AEItemKey key, long amount,
                                          PowerCostUtil.EnergyAccess energyAccess) {
        var grid = getMainNode().getGrid();
        long affordable = energyAccess.maxAffordable(grid, key, amount);
        if (affordable <= 0) return 0;
        long extracted = extractSlotForKey(handler, slot, key, affordable, this::addToImportBuffer);
        if (extracted > 0) {
            energyAccess.consume(getMainNode().getGrid(), key, extracted);
        }
        return extracted;
    }

    static long extractSlotForKey(IItemHandler handler, int slot, AEItemKey key, long amount,
                                  BiConsumer<AEKey, Long> sink) {
        long extracted = 0;
        while (extracted < amount) {
            int request = (int) Math.min(Integer.MAX_VALUE, amount - extracted);
            var taken = handler.extractItem(slot, request, false);
            if (taken.isEmpty()) break;
            int count = Math.min(taken.getCount(), request);
            var takenKey = key.matches(taken) ? key : AEItemKey.of(taken);
            sink.accept(takenKey, (long) count);
            extracted += count;
            // A legitimate handler may cap each call below max stack size.
            // Re-read only for a continuation: do not mistake that cap for an
            // empty slot, or keep draining a replacement key under the old
            // filter decision after a container callback changed the slot.
            if (extracted < amount && !key.matches(handler.getStackInSlot(slot))) break;
        }
        return extracted;
    }

    private Set<AEKey> exportBlacklistCache = Set.of();
    private long exportBlacklistTick = -1;

    private Set<AEKey> getExportBlacklist() {
        if (level != null && level.getGameTime() == exportBlacklistTick) {
            return exportBlacklistCache;
        }
        var config = getInterfaceLogic().getConfig();
        var set = new HashSet<AEKey>();
        for (int i = 0; i < config.size(); i++) {
            var key = config.getKey(i);
            if (key != null) set.add(key);
        }
        exportBlacklistCache = set;
        if (level != null) {
            exportBlacklistTick = level.getGameTime();
        }
        return set;
    }

    private boolean isImportAllowed(AEKey key) {
        if (getExportBlacklist().contains(key)) return false;
        return isInsertAllowedByFilter(key);
    }

    /**
     * Filter-component check alone (no export blacklist — eject may legally
     * return items that are also configured for stocking).
     */
    public boolean isInsertAllowedByFilter(AEKey key) {
        return importFilterMatcher.test(key);
    }

    // ── Export: ME.extract → remote wrapper.insert, overflow → buffer ────

    private long runExport(ConnectionState state, AEKeyType keyType, MEStorage wrapper,
                           MEStorage me, IActionSource src, long now) {
        var entries = exportEntriesForType(keyType);
        KeyCounter stock = null;
        IItemHandler directItemHandler = null;
        BarrelBlockEntity directBarrel = null;
        net.minecraft.core.NonNullList<ItemStack> directBarrelItems = null;
        int directBarrelMaxStack = 0;
        boolean barrelDirty = false;
        IItemHandler itemHandler = null;
        long moved = 0;
        long next = Long.MAX_VALUE;
        // References are scoped to this target pass. Power balances and external
        // acceptance are still checked for each key, after preceding mutations.
        var energyAccess = passEnergyAccess;
        var plan = state.exportPlan(keyType, entries);
        try {
            if (!entries.isEmpty() && keyType == AEKeyType.items()
                    && wrapper instanceof ExternalStorageFacade) {
                var handler = state.resolveItemHandler();
                if (handler != null) {
                    itemHandler = handler;
                    var target = state.storageBERef != null ? state.storageBERef.get() : null;
                    if (ioSpeedMode == IOSpeedMode.FAST && target != null
                            && target.getClass() == BarrelBlockEntity.class
                            && handler.getClass() == net.neoforged.neoforge.items.wrapper.InvWrapper.class
                            && ((net.neoforged.neoforge.items.wrapper.InvWrapper) handler).getInv() == target) {
                        directItemHandler = handler;
                        directBarrel = asDirectVanillaBarrel(target, handler);
                        if (directBarrel != null) {
                            directBarrelItems = ((com.moakiee.ae2lt.mixin.BarrelBlockEntityAccessor) directBarrel).ae2lt$getItems();
                            directBarrelMaxStack = directBarrel.getMaxStackSize();
                        }
                    }
                    if (ioSpeedMode == IOSpeedMode.NORMAL
                            && (state.exportStockTick == Long.MIN_VALUE || now < state.exportStockTick
                            || now - state.exportStockTick >= 100)) {
                        stock = scanBuffer.acquire();
                        observeInsertableStock(handler, state.importSlotKeys, stock);
                        state.exportStockTick = now;
                    }
                }
            }
            plan.prepare(itemHandler, me, src, now);
            for (int offset = 0; offset < entries.size(); offset++) {
                int index = plan.indexAt(offset);
                var entry = entries.get(index);
                var transfer = plan.transfers()[index];
                if (plan.shouldYield(index)) {
                    transfer.untilTick = now + 1;
                } else if (now >= transfer.untilTick) {
                    long inserted;
                    if (directBarrelItems != null && entry.key() instanceof AEItemKey itemKey
                            && entry.maxAmount() <= itemKey.getMaxStackSize()) {
                        inserted = exportDirectBarrelKey(transfer, entry, directBarrelItems, directBarrelMaxStack,
                                me, src, energyAccess, now, stock != null ? stock.get(entry.key()) : -1);
                        if (inserted > 0) barrelDirty = true;
                    } else if (directItemHandler != null && entry.key() instanceof AEItemKey itemKey
                            && entry.maxAmount() <= itemKey.getMaxStackSize()) {
                        inserted = exportItemKey(transfer, entry, directItemHandler, me, src, energyAccess, now,
                                stock != null ? stock.get(entry.key()) : -1);
                    } else {
                        inserted = exportKey(transfer, entry, wrapper, me, src, energyAccess, now,
                                stock != null ? stock.get(entry.key()) : -1);
                    }
                    moved += inserted;
                    if (inserted > 0) plan.transferred(index, itemHandler, inserted, now);
                }
                next = Math.min(next, transfer.untilTick);
            }
        } finally {
            if (barrelDirty) directBarrel.setChanged();
            if (stock != null) scanBuffer.release(stock);
        }
        var cd = state.cdFor(keyType, IoDirection.EXPORT);
        if (entries.isEmpty()) {
            cd.onFail(now, ioSpeedMode);
        } else {
            cd.cooldownUntil = Math.max(now + 1, next);
        }
        return moved;
    }

    private long exportDirectBarrelKey(ExportTransferState transfer, ExportConfigEntry entry,
                                       net.minecraft.core.NonNullList<ItemStack> items, int barrelMaxStack,
                                       MEStorage me, IActionSource src,
                                       PowerCostUtil.EnergyAccess energyAccess, long now, long stockBefore) {
        var key = entry.key();
        long requested = entry.maxAmount();
        long target = Math.min(requested, Integer.MAX_VALUE);
        if (target <= 0 || !(key instanceof AEItemKey itemKey)) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long canAccept = simulateDirectBarrelInsertion(transfer, items, barrelMaxStack, itemKey, (int) target);
        if (canAccept <= 0) {
            if (me.extract(key, requested, Actionable.SIMULATE, src) <= 0) {
                transfer.unavailable(now, ioSpeedMode);
            } else {
                transfer.rejected(now, ioSpeedMode, stockBefore);
            }
            return 0;
        }

        var grid = getMainNode().getGrid();
        long affordable = energyAccess.maxAffordable(grid, key, canAccept);
        if (affordable <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long extracted = me.extract(key, affordable, Actionable.MODULATE, src);
        if (extracted <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long inserted = insertIntoDirectBarrel(transfer, items, barrelMaxStack, itemKey, (int) extracted);
        if (inserted > 0) {
            energyAccess.consume(grid, key, inserted);
            boolean requestLimited = canAccept >= requested || affordable < canAccept || extracted < affordable
                    || inserted < extracted;
            transfer.accepted(now, inserted, requestLimited, ioSpeedMode, stockBefore);
        } else {
            transfer.rejected(now, ioSpeedMode);
        }

        long overflow = extracted - inserted;
        if (overflow > 0) {
            addToImportBuffer(key, overflow);
            saveImportBufferChanges(now);
        }
        return inserted;
    }

    private static long simulateDirectBarrelInsertion(ExportTransferState transfer,
                                                      net.minecraft.core.NonNullList<ItemStack> items,
                                                      int barrelMaxStack, AEItemKey key, int amount) {
        if (amount <= 0) return 0;
        var requestedStack = key.getReadOnlyStack();
        int baseLimit = Math.min(requestedStack.getMaxStackSize(), barrelMaxStack);
        int slots = items.size();
        int preferred = transfer.preferredSlot;
        if (preferred < 0 || preferred >= slots) preferred = -1;
        long accepted = 0;
        if (preferred >= 0) {
            accepted = directBarrelSlotRoom(items.get(preferred), requestedStack, baseLimit, amount);
            if (accepted >= amount) return amount;
        }
        for (int slot = 0; slot < slots && accepted < amount; slot++) {
            if (slot == preferred) continue;
            long room = directBarrelSlotRoom(items.get(slot), requestedStack, baseLimit, amount - accepted);
            if (room > 0) {
                if (accepted == 0) transfer.preferredSlot = slot;
                accepted += room;
            }
        }
        return accepted;
    }

    private static long directBarrelSlotRoom(ItemStack stack, ItemStack requestedStack, int baseLimit, long requested) {
        if (stack.isEmpty()) return Math.min(requested, Math.max(0, baseLimit));
        if (!ItemStack.isSameItemSameComponents(requestedStack, stack)) return 0;
        int limit = Math.min(baseLimit, stack.getMaxStackSize());
        return Math.min(requested, Math.max(0, limit - stack.getCount()));
    }

    private static long insertIntoDirectBarrel(ExportTransferState transfer,
                                               net.minecraft.core.NonNullList<ItemStack> items,
                                               int barrelMaxStack, AEItemKey key, int amount) {
        if (amount <= 0) return 0;
        var requestedStack = key.getReadOnlyStack();
        int baseLimit = Math.min(requestedStack.getMaxStackSize(), barrelMaxStack);
        int slots = items.size();
        int preferred = transfer.preferredSlot;
        if (preferred < 0 || preferred >= slots) preferred = -1;
        int remaining = amount;
        if (preferred >= 0) {
            int added = insertIntoDirectBarrelSlot(items, preferred, key, requestedStack, baseLimit, remaining);
            remaining -= added;
            if (remaining <= 0) return amount;
        }
        for (int slot = 0; slot < slots && remaining > 0; slot++) {
            if (slot == preferred) continue;
            int added = insertIntoDirectBarrelSlot(items, slot, key, requestedStack, baseLimit, remaining);
            if (added > 0) {
                transfer.preferredSlot = slot;
                remaining -= added;
            }
        }
        return amount - remaining;
    }

    private static int insertIntoDirectBarrelSlot(net.minecraft.core.NonNullList<ItemStack> items, int slot,
                                                  AEItemKey key, ItemStack requestedStack,
                                                  int baseLimit, int remaining) {
        var existing = items.get(slot);
        if (existing.isEmpty()) {
            int take = Math.min(remaining, Math.max(0, baseLimit));
            if (take <= 0) return 0;
            items.set(slot, key.toStack(take));
            return take;
        }
        if (!ItemStack.isSameItemSameComponents(requestedStack, existing)) return 0;
        int limit = Math.min(baseLimit, existing.getMaxStackSize());
        int room = Math.max(0, limit - existing.getCount());
        int take = Math.min(remaining, room);
        if (take <= 0) return 0;
        existing.grow(take);
        return take;
    }

    private long exportItemKey(ExportTransferState transfer, ExportConfigEntry entry,
                               IItemHandler handler, MEStorage me, IActionSource src,
                               PowerCostUtil.EnergyAccess energyAccess, long now, long stockBefore) {
        var key = entry.key();
        long requested = entry.maxAmount();
        long target = Math.min(requested, Integer.MAX_VALUE);
        if (target <= 0 || !(key instanceof AEItemKey itemKey)) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long canAccept = insertIntoItemHandler(transfer, handler, itemKey, (int) target, true);
        if (canAccept <= 0) {
            if (me.extract(key, requested, Actionable.SIMULATE, src) <= 0) {
                transfer.unavailable(now, ioSpeedMode);
            } else {
                transfer.rejected(now, ioSpeedMode, stockBefore);
            }
            return 0;
        }

        long affordable = energyAccess.maxAffordable(getMainNode().getGrid(), key, canAccept);
        if (affordable <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long extracted = me.extract(key, affordable, Actionable.MODULATE, src);
        if (extracted <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long inserted = insertIntoItemHandler(transfer, handler, itemKey, (int) extracted, false);
        if (inserted > 0) {
            energyAccess.consume(getMainNode().getGrid(), key, inserted);
            boolean requestLimited = canAccept >= requested || affordable < canAccept || extracted < affordable
                    || inserted < extracted;
            transfer.accepted(now, inserted, requestLimited, ioSpeedMode, stockBefore);
        } else {
            transfer.rejected(now, ioSpeedMode);
        }

        long overflow = extracted - inserted;
        if (overflow > 0) {
            addToImportBuffer(key, overflow);
            saveImportBufferChanges(now);
        }
        return inserted;
    }

    static long exportBoundedItemKey(ExportTransferState transfer, ExportConfigEntry entry,
                                    IItemHandler handler, MEStorage me, IActionSource src,
                                    PowerCostUtil.EnergyAccess energyAccess,
                                    java.util.function.Supplier<appeng.api.networking.IGrid> grid,
                                    BiConsumer<AEKey, Long> overflowSink, IOSpeedMode ioSpeedMode,
                                    long now, long stockBefore) {
        var key = entry.key();
        // Only the exact vanilla-barrel, bounded-stack path reaches here.
        // Its capacity simulation is monotonic, so actual ME extraction can
        // cap supply without a redundant network SIMULATE on every success.
        long requested = entry.maxAmount();
        long target = Math.min(requested, Integer.MAX_VALUE);
        if (target <= 0 || !(key instanceof AEItemKey itemKey)) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long canAccept = insertIntoItemHandler(transfer, handler, itemKey, (int) target, true);
        if (canAccept <= 0) {
            if (me.extract(key, requested, Actionable.SIMULATE, src) <= 0) {
                transfer.unavailable(now, ioSpeedMode);
            } else {
                transfer.rejected(now, ioSpeedMode, stockBefore);
            }
            return 0;
        }

        long affordable = energyAccess.maxAffordable(grid.get(), key, canAccept);
        if (affordable <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long extracted = me.extract(key, affordable, Actionable.MODULATE, src);
        if (extracted <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }

        long inserted = insertIntoItemHandler(transfer, handler, itemKey, (int) extracted, false);
        if (inserted > 0) {
            energyAccess.consume(grid.get(), key, inserted);
            boolean requestLimited = canAccept >= requested || affordable < canAccept || extracted < affordable
                    || inserted < extracted;
            transfer.accepted(now, inserted, requestLimited, ioSpeedMode, stockBefore);
        } else {
            transfer.rejected(now, ioSpeedMode);
        }

        long overflow = extracted - inserted;
        if (overflow > 0) {
            overflowSink.accept(key, overflow);
        }
        return inserted;
    }

    static long insertIntoItemHandler(ExportTransferState transfer, IItemHandler handler, AEItemKey key,
                                              int amount, boolean simulate) {
        // InvWrapper's public contract is checked against the exact vanilla
        // barrel only. Do not infer capacity for custom/sided handlers: their
        // simulation callbacks may enforce limits not visible in slot contents.
        if (simulate && handler.getClass() == net.neoforged.neoforge.items.wrapper.InvWrapper.class
                && ((net.neoforged.neoforge.items.wrapper.InvWrapper) handler).getInv().getClass() == BarrelBlockEntity.class) {
            return simulateBarrelInsertion(transfer, handler, key, amount);
        }
        ItemStack remainder = key.toStack(amount);
        long inserted = 0;
        int slots = handler.getSlots();
        int preferred = transfer.preferredSlot;
        if (preferred < 0 || preferred >= slots) preferred = -1;
        if (preferred >= 0 && preferred < slots) {
            ItemStack before = remainder;
            remainder = handler.insertItem(preferred, before, simulate);
            inserted += before.getCount() - remainder.getCount();
        }
        for (int slot = 0; slot < slots && !remainder.isEmpty(); slot++) {
            if (slot == preferred) continue;
            ItemStack before = remainder;
            remainder = handler.insertItem(slot, before, simulate);
            int accepted = before.getCount() - remainder.getCount();
            inserted += accepted;
            if (accepted > 0 && !simulate) {
                transfer.preferredSlot = slot;
            }
        }
        return inserted;
    }

    static long simulateBarrelInsertion(ExportTransferState transfer, IItemHandler handler, AEItemKey key, int amount) {
        if (amount <= 0) return 0;
        long accepted = 0;
        int slots = handler.getSlots();
        int preferred = transfer.preferredSlot;
        if (preferred < 0 || preferred >= slots) preferred = -1;
        if (preferred >= 0) {
            accepted = barrelSlotRoom(handler, preferred, key, amount);
        }
        for (int slot = 0; slot < slots && accepted < amount; slot++) {
            if (slot != preferred) accepted += barrelSlotRoom(handler, slot, key, amount - accepted);
        }
        return accepted;
    }

    private static long barrelSlotRoom(IItemHandler handler, int slot, AEItemKey key, long requested) {
        var stack = handler.getStackInSlot(slot);
        var requestedStack = key.getReadOnlyStack();
        // Follow the public InvWrapper component and stack compatibility contract.
        if (!stack.isEmpty() && !ItemStack.isSameItemSameComponents(requestedStack, stack)) return 0;
        int limit = Math.min(requestedStack.getMaxStackSize(), handler.getSlotLimit(slot));
        if (!stack.isEmpty()) limit = Math.min(limit, stack.getMaxStackSize());
        return Math.min(requested, Math.max(0, limit - (stack.isEmpty() ? 0 : stack.getCount())));
    }

    /** One bounded-frequency scan for every configured item, using only public capabilities. */
    static void observeInsertableStock(IItemHandler handler, ImportSlotKeyCache cache, KeyCounter stock) {
        int slots = handler.getSlots();
        cache.prepareSlots(slots);
        for (int slot = 0; slot < slots; slot++) {
            var stack = handler.getStackInSlot(slot);
            if (stack.isEmpty() || !handler.isItemValid(slot, stack)) continue;
            var key = cache.keyForSlot(slot, stack);
            if (key != null) stock.add(key, stack.getCount());
        }
    }

    private long exportKey(ExportTransferState transfer, ExportConfigEntry entry,
                           MEStorage wrapper, MEStorage me, IActionSource src,
                           PowerCostUtil.EnergyAccess energyAccess, long now, long stockBefore) {
        var key = entry.key();
        long available = me.extract(key, entry.maxAmount(), Actionable.SIMULATE, src);
        if (available <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }
        long requested = Math.min(entry.maxAmount(), available);
        long canAccept = wrapper.insert(key, requested, Actionable.SIMULATE, src);
        if (canAccept <= 0) {
            transfer.rejected(now, ioSpeedMode, stockBefore);
            return 0;
        }
        long target = Math.min(requested, canAccept);
        long affordable = energyAccess.maxAffordable(getMainNode().getGrid(), key, target);
        if (affordable <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }
        long extracted = me.extract(key, affordable, Actionable.MODULATE, src);
        if (extracted <= 0) {
            transfer.unavailable(now, ioSpeedMode);
            return 0;
        }
        long inserted = wrapper.insert(key, extracted, Actionable.MODULATE, src);
        if (inserted > 0) {
            energyAccess.consume(getMainNode().getGrid(), key, inserted);
            // Equal acceptance of a bounded request does not establish fullness.
            // Only target-limited samples may infer a longer refill horizon.
            boolean requestLimited = canAccept >= requested || affordable < target || extracted < affordable
                    || inserted < extracted;
            transfer.accepted(now, inserted, requestLimited, ioSpeedMode, stockBefore);
        } else {
            transfer.rejected(now, ioSpeedMode);
        }
        long overflow = extracted - inserted;
        if (overflow > 0) {
            addToImportBuffer(key, overflow);
            saveImportBufferChanges(now);
        }
        return inserted;
    }

    private List<ExportConfigEntry> exportEntriesForType(AEKeyType keyType) {
        refreshExportConfigCache();
        var entries = exportConfigCache.get(keyType);
        return entries != null ? entries : List.of();
    }

    private void refreshExportConfigCache() {
        if (exportConfigCacheValid) {
            return;
        }
        exportConfigCacheValid = true;
        exportConfigCache.clear();

        var config = getInterfaceLogic().getConfig();
        for (int ci = 0; ci < config.size(); ci++) {
            var key = config.getKey(ci);
            if (key == null || !isWirelessIoKeyType(key.getType())) continue;

            long maxAmount = unlimitedSlots[ci] ? Long.MAX_VALUE : config.getAmount(ci);
            if (maxAmount <= 0) maxAmount = Long.MAX_VALUE;
            exportConfigCache
                    .computeIfAbsent(key.getType(), ignored -> new ArrayList<>())
                    .add(new ExportConfigEntry(key, maxAmount));
        }
        exportConfigCache.replaceAll((ignored, entries) -> List.copyOf(entries));
        var itemEntries = exportConfigCache.get(AEKeyType.items());
        boolean batchEligible = itemEntries != null && !itemEntries.isEmpty();
        if (batchEligible) {
            Set<AEKey> seen = itemEntries.size() > 1 ? new HashSet<>(itemEntries.size() * 2) : null;
            for (var entry : itemEntries) {
                if (!(entry.key() instanceof AEItemKey itemKey)
                        || entry.maxAmount() <= 0
                        || entry.maxAmount() > itemKey.getMaxStackSize()) {
                    batchEligible = false;
                    break;
                }
                if (seen != null && !seen.add(itemKey)) {
                    batchEligible = false;
                    break;
                }
            }
        }
        exportItemBatchEligible = batchEligible;
    }

    // ── Persistent import buffer ─────────────────────────────────────────

    private void addToImportBuffer(AEKey key, long amount) {
        if (amount <= 0) return;
        importBufferFlushState.ensureInitialized(importBuffer);
        long prev = importBuffer.addTo(key, amount);
        if (prev > Long.MAX_VALUE - amount) {
            importBuffer.put(key, Long.MAX_VALUE);
        }
        if (prev <= 0L) {
            importBufferFlushState.onBuffered(key, true);
            // A newly observed key is not covered by an earlier type-wide
            // rejection. Do not leave it behind the lock until the next TTL
            // merely because it arrived after the rejection pass closed.
            keyTypeLockUntil.remove(key.getType());
        }
        // All additions originate in the active grid import/export pass.
        // ProxyTicker returns URGENT for that work; AE2 ignores alerts for
        // the currently ticking node, so there is no per-key wakeup to send.
    }

    private void saveImportBufferChanges(long now) {
        if (importBufferLastSaveTick != now) {
            importBufferLastSaveTick = now;
            // AE2 queues setChanged for the end of the tick, but still looks
            // up the chunk on every saveChanges call. One call covers all
            // buffer mutations in this tick, including subsequent targets.
            saveChanges();
        }
    }

    /** Read-only observation used by the self-contained development GameTest fixture. */
    long benchmarkBufferedImportAmount() {
        long total = 0;
        var it = importBuffer.values().iterator();
        while (it.hasNext()) {
            long amount = it.nextLong();
            total = total > Long.MAX_VALUE - amount ? Long.MAX_VALUE : total + amount;
        }
        return total;
    }

    /** Read-only observation used by the self-contained development GameTest fixture. */
    int benchmarkBufferedImportKeys() {
        return importBuffer.size();
    }

    /** Read-only scheduler observation used by the development GameTest fixture. */
    String benchmarkWirelessIoState() {
        return "mode=" + interfaceMode + "/" + ioSpeedMode + "/" + importMode
                + ", connections=" + connections.size()
                + ", valid=" + validConnectionsCache.size()
                + ", states=" + connectionStates.size()
                + ", entries=" + ioEntryCount
                + ", wheelDirty=" + ioWheelDirty
                + ", bufferedKeys=" + importBuffer.size()
                + ", bufferedAmount=" + benchmarkBufferedImportAmount();
    }

    static ImportBufferFlushResult flushImportBufferEntries(
            Map<AEKey, Long> importBuffer,
            Map<AEKeyType, Long> keyTypeLockUntil,
            long importBufferLastFlushTick,
            boolean importBufferFlushLimited,
            int importBufferRemainingKeys,
            ImportBufferFlushState flushState,
            MEStorage me,
            IActionSource src,
            long now,
            Runnable saveChanges) {
        if (importBuffer.isEmpty()) {
            return new ImportBufferFlushResult(
                    importBufferLastFlushTick,
                    importBufferFlushLimited,
                    importBufferRemainingKeys,
                    false,
                    0);
        }
        boolean continueLimitedFlush = importBufferFlushLimited && !importBuffer.isEmpty();
        if (!continueLimitedFlush && importBufferLastFlushTick != Long.MIN_VALUE
                && now - importBufferLastFlushTick < IMPORT_FLUSH_INTERVAL) {
            return new ImportBufferFlushResult(
                    importBufferLastFlushTick,
                    importBufferFlushLimited,
                    importBufferRemainingKeys,
                    false,
                    0);
        }
        flushState.ensureInitialized(importBuffer);
        importBufferLastFlushTick = now;

        var touchedTypes = new IdentityHashMap<AEKeyType, Boolean>();
        boolean changed = false;
        boolean hadRejection = false;

        int flushLimit = IMPORT_FLUSH_MAX_KEYS;
        if (importBufferFlushLimited) {
            int newKeys = Math.max(0, importBuffer.size() - importBufferRemainingKeys);
            int candidateLimit = newKeys > 0
                    ? Math.max(IMPORT_FLUSH_MAX_KEYS, newKeys)
                    : importBuffer.size();
            if (flushState.previousFlushHadRejection()) {
                // Once a slice has rejected anything, keep every following
                // slice bounded as well.  The cross-slice counters decide
                // when a type is fully rejected; they must not turn a small
                // untested count into a one-key-per-flush fairness penalty.
                flushLimit = Math.min(candidateLimit, IMPORT_FLUSH_MAX_KEYS);
            } else {
                flushLimit = candidateLimit;
            }
        }

        var it = importBuffer.entrySet().iterator();
        int attemptedKeys = 0;
        int visitedKeys = 0;
        // A full traversal already leaves survivors in their original order.
        // Only a sliced traversal needs to move survivors behind an untouched tail.
        ArrayList<AEKey> rotated = null;
        boolean mayHaveUntouchedTail = importBuffer.size() > flushLimit;
        while (it.hasNext() && attemptedKeys < flushLimit) {
            attemptedKeys++;
            visitedKeys++;
            var buffered = it.next();
            var key = buffered.getKey();
            var type = key.getType();
            touchedTypes.put(type, true);
            long amount = buffered.getValue();
            if (amount <= 0) {
                it.remove();
                flushState.onAttempt(type, key, true, true);
                changed = true;
                continue;
            }

            long inserted = me.insert(key, amount, Actionable.MODULATE, src);
            if (inserted >= amount) {
                it.remove();
                flushState.onAttempt(type, key, true, true);
                changed = true;
            } else if (inserted > 0) {
                buffered.setValue(amount - inserted);
                flushState.onAttempt(type, key, true, false);
                changed = true;
            } else {
                flushState.onAttempt(type, key, false, false);
                hadRejection = true;
            }

            if (inserted < amount && mayHaveUntouchedTail) {
                if (rotated == null) rotated = new ArrayList<>();
                rotated.add(key);
            }
        }

        // Move unfinished entries behind the untouched tail so a single
        // rejected key cannot monopolize every bounded flush slice.
        boolean hasUntouchedEntries = it.hasNext();
        if (hasUntouchedEntries && rotated != null) {
            for (var key : rotated) {
                var remaining = importBuffer.remove(key);
                if (remaining != null) {
                    importBuffer.put(key, remaining);
                }
            }
        }

        importBufferFlushLimited = changed && hasUntouchedEntries;
        importBufferRemainingKeys = importBufferFlushLimited ? importBuffer.size() : 0;

        for (var type : touchedTypes.keySet()) {
            var decision = flushState.finishType(type);
            if (decision.progressed()) {
                if (keyTypeLockUntil.remove(type) != null) {
                    changed = true;
                }
            } else if (decision.rejectionPassComplete()) {
                keyTypeLockUntil.put(type, now + STOP_IMPORT_TTL);
            }
        }

        flushState.recordFlush(hadRejection);
        if (changed) {
            saveChanges.run();
        }
        return new ImportBufferFlushResult(
                importBufferLastFlushTick,
                importBufferFlushLimited,
                importBufferRemainingKeys,
                changed,
                visitedKeys);
    }

    private void flushImportBuffer(MEStorage me, IActionSource src, long now) {
        var result = flushImportBufferEntries(
                importBuffer,
                keyTypeLockUntil,
                importBufferLastFlushTick,
                importBufferFlushLimited,
                importBufferRemainingKeys,
                importBufferFlushState,
                me,
                src,
                now,
                () -> saveImportBufferChanges(now));
        importBufferLastFlushTick = result.lastFlushTick();
        importBufferFlushLimited = result.flushLimited();
        importBufferRemainingKeys = result.remainingKeys();
    }

    private long lockedUntil(AEKeyType type, long now) {
        long until = keyTypeLockUntil.getOrDefault(type, 0L);
        if (until <= 0) return 0;
        if (now >= until) {
            keyTypeLockUntil.remove(type);
            return 0;
        }
        return until;
    }

    public void addImportBufferDrops(List<ItemStack> drops) {
        // Passive inputs travel with the dismantled block item. AEKey.addDrops
        // truncates large item counts and does not preserve fluids.
        if (importBuffer.isEmpty()) {
            importBufferFlushState.clear();
            return;
        }
        for (var buffered : importBuffer.entrySet()) {
            buffered.getKey().addDrops(buffered.getValue(), drops, getLevel(), getBlockPos());
        }
        importBuffer.clear();
        importBufferFlushState.clear();
        importBufferFlushLimited = false;
        importBufferRemainingKeys = 0;
    }

    public void clearImportBuffer() {
        passiveInput.clear();
        importBuffer.clear();
        importBufferFlushState.clear();
        keyTypeLockUntil.clear();
        importBufferLastFlushTick = Long.MIN_VALUE;
        importBufferLastSaveTick = Long.MIN_VALUE;
        importBufferFlushLimited = false;
        importBufferRemainingKeys = 0;
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Energy transfer
    // ══════════════════════════════════════════════════════════════════════

    private boolean hasInductionCard() {
        if (!AppFluxHelper.isAvailable()) return false;
        if (!inductionCardCacheDirty) return inductionCardInstalledCache;
        var u = getInterfaceLogic().getUpgrades();
        boolean installed = false;
        for (int i = 0; i < u.size(); i++) {
            if (AppFluxHelper.isInductionCard(u.getStackInSlot(i).getItem())) {
                installed = true;
                break;
            }
        }
        inductionCardInstalledCache = installed;
        inductionCardCacheDirty = false;
        return installed;
    }

    private void tickEnergyTransfer(ServerLevel sl) {
        if (!hasInductionCard()) return;
        var feKey = AppFluxHelper.FE_KEY; if (feKey == null) return;
        var mainNode = getMainNode();
        if (!mainNode.isActive() || mainNode.getGrid() == null) return;
        if (interfaceMode == InterfaceMode.WIRELESS) tickWirelessEnergy(sl);
        else if (getTargetDirection() != null)            tickNormalEnergy(sl);
    }

    private void tickNormalEnergy(ServerLevel sl) {
        if (!AppFluxBridge.canUseEnergyHandler()) return;
        var mainNode = getMainNode();
        var grid = mainNode.getGrid();
        if (!mainNode.isActive() || grid == null) return;
        var targetDir = getTargetDirection();
        if (targetDir == null) return;
        // This path only runs for an explicit direction. The automatic
        // same-grid check in AppFlux would otherwise veto the player's choice.
        var target = directedEnergyCache.resolve(sl, getBlockPos(), targetDir);
        if (target == null) return;
        var storage = grid.getStorageService();
        WirelessEnergyAPI.sendToTarget(target, storage, machineSource, AppFluxBridge.TRANSFER_RATE);
    }

    private final class DirectedEnergyCache implements net.neoforged.neoforge.capabilities.ICapabilityInvalidationListener {
        @Nullable private ServerLevel cachedLevel;
        @Nullable private Direction cachedDirection;
        @Nullable private BlockPos cachedHostPos;
        @Nullable private Object capCache;
        @Nullable private WeakReference<BlockEntity> targetBeRef;
        @Nullable private com.moakiee.ae2lt.logic.energy.TargetAccess cachedTarget;
        private boolean invalidated = true;

        @Override
        public boolean onInvalidate() {
            if (isRemoved()) {
                clear();
                return false;
            }
            invalidated = true;
            cachedTarget = null;
            targetBeRef = null;
            return true;
        }

        @Nullable
        com.moakiee.ae2lt.logic.energy.TargetAccess resolve(ServerLevel sl, BlockPos hostPos, Direction targetDir) {
            if (capCache == null || cachedLevel != sl || cachedDirection != targetDir
                    || !hostPos.equals(cachedHostPos)) {
                clear();
                cachedLevel = sl;
                cachedDirection = targetDir;
                cachedHostPos = hostPos;
                capCache = AppFluxBridge.createCapCache(sl, hostPos, () -> null);
                sl.registerCapabilityListener(hostPos.relative(targetDir), this);
                invalidated = true;
            }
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

        void clear() {
            cachedLevel = null;
            cachedDirection = null;
            cachedHostPos = null;
            capCache = null;
            targetBeRef = null;
            cachedTarget = null;
            invalidated = true;
        }
    }

    // ── Wireless energy: timing-wheel scheduler ──────────────────────────

    private void tickWirelessEnergy(ServerLevel sl) {
        long gt = sl.getGameTime();
        if (gt == lastEnergyTickGameTime) return;
        lastEnergyTickGameTime = gt;
        distributeWirelessEnergy(sl, gt);
    }

    private void distributeWirelessEnergy(ServerLevel sl, long tick) {
        // Refresh the validated connection list (host-owned: 20-tick sweep
        // + automatic stale-connection removal). rebuildEnergyTargets()
        // inside this call publishes the snapshot the distributor reads
        // through DistributorHost and bumps the version stamp.
        getOrRefreshValidConnections(sl, tick);
        wirelessDistributor.tickNormal(sl);
    }

    private final class DistributorHost implements WirelessEnergyDistributor.Host {
        @Override
        public appeng.api.networking.IManagedGridNode getMainNode() {
            return OverloadedInterfaceBlockEntity.this.getMainNode();
        }

        @Override
        public IActionSource actionSource() {
            return machineSource;
        }

        @Override
        public boolean isHostRemoved() {
            return OverloadedInterfaceBlockEntity.this.isRemoved();
        }

        @Override
        public List<WirelessEnergyAPI.Target> getValidTargets() {
            return validEnergyTargetsCache;
        }

        @Override
        public int getValidTargetsVersion() {
            return validEnergyTargetsVersion;
        }
    }

    // ══════════════════════════════════════════════════════════════════════
    //  Eject mode
    // ══════════════════════════════════════════════════════════════════════

    public void refreshEjectRegistrations() {
        // The registry is shared by both logical sides in an integrated server.
        if (level != null && level.isClientSide()) return;
        unregisterEject();
        if (!OverloadedInterfaceTickDecider.shouldRegisterEjectPorts(
                interfaceMode == InterfaceMode.WIRELESS,
                importMode == ImportMode.EJECT)
                || level==null) return;
        var srv = level.getServer(); if (srv==null) return;
        for (var c : connections) {
            if (!c.dimension().equals(level.dimension())) continue;
            registerEjectAt(srv, c.dimension(),
                    c.pos().relative(c.boundFace()), c.boundFace().getOpposite());
        }
    }

    private void registerEjectAt(net.minecraft.server.MinecraftServer srv,
                                  ResourceKey<Level> dim, BlockPos ip, Direction iface) {
        var tl = srv.getLevel(dim); if (tl==null) return;
        var ghost = new GhostOutputBlockEntity(ip); ghost.setLevel(tl);
        EjectModeRegistry.register(dim, ip.asLong(), iface,
                new EjectModeRegistry.EjectEntry(
                        new java.lang.ref.WeakReference<>(this), ghost,
                        level.dimension(), getBlockPos()));
        if (tl instanceof ServerLevel s) s.invalidateCapabilities(ip);
    }

    private void unregisterEject() {
        if (level==null || level.isClientSide()) return;
        var removed = EjectModeRegistry.unregisterAll(this, true);
        if (level instanceof ServerLevel sl) {
            var srv = sl.getServer();
            for (var dp : removed) {
                var t = srv.getLevel(dp.dimension());
                if (t!=null) t.invalidateCapabilities(dp.pos());
            }
        }
    }

    @Override
    public void setRemoved() {
        frequencyBinding.setRemoved();
        if (!unloadingChunk) {
            unregisterEject();
        }
        // Flush any FE the wireless distributor still has buffered back to
        // the ME network — there is no persistent storage on this side and
        // BufferedMEStorage discards on GC.
        wirelessDistributor.flushBufferToNetwork();
        directedEnergyCache.clear();
        super.setRemoved();
    }

    @Override
    public void clearRemoved() {
        super.clearRemoved();
        frequencyBinding.clearRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        frequencyBinding.onChunkUnloaded();
        unloadingChunk = true;
        wirelessDistributor.flushBufferToNetwork();
        directedEnergyCache.clear();
        super.onChunkUnloaded();
    }

    // ══════════════════════════════════════════════════════════════════════
    //  NBT
    // ══════════════════════════════════════════════════════════════════════

    @Override
    protected void writeToStream(RegistryFriendlyByteBuf data) {
        super.writeToStream(data);
        data.writeByte(interfaceMode.ordinal());
        data.writeByte(ioSpeedMode.ordinal());
        data.writeByte(exportMode.ordinal());
        data.writeByte(importMode.ordinal());

        long bits = 0;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (unlimitedSlots[i]) {
                bits |= (1L << i);
            }
        }
        data.writeLong(bits);

        data.writeVarInt(connections.size());
        for (var c : connections) {
            data.writeResourceLocation(c.dimension().location());
            data.writeBlockPos(c.pos());
            data.writeByte(c.boundFace().get3DDataValue());
        }
    }

    @Override
    protected boolean readFromStream(RegistryFriendlyByteBuf data) {
        boolean changed = super.readFromStream(data);

        int interfaceOrd = data.readByte();
        var newInterfaceMode = interfaceOrd >= 0 && interfaceOrd < InterfaceMode.values().length
                ? InterfaceMode.values()[interfaceOrd] : InterfaceMode.NORMAL;

        int speedOrd = data.readByte();
        var newIoSpeedMode = speedOrd >= 0 && speedOrd < IOSpeedMode.values().length
                ? IOSpeedMode.values()[speedOrd] : IOSpeedMode.NORMAL;

        int exportOrd = data.readByte();
        var newExportMode = exportOrd >= 0 && exportOrd < ExportMode.values().length
                ? ExportMode.values()[exportOrd] : ExportMode.OFF;

        int importOrd = data.readByte();
        var newImportMode = importOrd >= 0 && importOrd < ImportMode.values().length
                ? ImportMode.values()[importOrd] : ImportMode.OFF;

        long newBits = data.readLong();
        boolean[] newUnlimitedSlots = new boolean[SLOT_COUNT];
        for (int i = 0; i < SLOT_COUNT; i++) {
            newUnlimitedSlots[i] = (newBits & (1L << i)) != 0;
        }

        int count = data.readVarInt();
        var newConnections = new ArrayList<WirelessConnection>(Math.min(count, MAX_WIRELESS_CONNECTIONS));
        for (int i = 0; i < count; i++) {
            var dim = ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION,
                    data.readResourceLocation());
            var pos = data.readBlockPos();
            var face = Direction.from3DDataValue(data.readByte());
            var connection = new WirelessConnection(dim, pos, face);
            if (ConnectionEndpoints.indexOfEndpoint(
                    newConnections,
                    connection.dimension(),
                    connection.pos(),
                    connection.boundFace(),
                    WirelessConnection::dimension,
                    WirelessConnection::pos,
                    WirelessConnection::boundFace) < 0
                    && newConnections.size() < MAX_WIRELESS_CONNECTIONS) {
                newConnections.add(connection);
            }
        }

        boolean unlimitedChanged = false;
        for (int i = 0; i < SLOT_COUNT; i++) {
            if (unlimitedSlots[i] != newUnlimitedSlots[i]) {
                unlimitedChanged = true;
                break;
            }
        }

        if (newInterfaceMode != interfaceMode
                || newIoSpeedMode != ioSpeedMode
                || newExportMode != exportMode
                || newImportMode != importMode
                || unlimitedChanged
                || !newConnections.equals(connections)) {
            interfaceMode = newInterfaceMode;
            ioSpeedMode = newIoSpeedMode;
            exportMode = newExportMode;
            importMode = newImportMode;
            System.arraycopy(newUnlimitedSlots, 0, unlimitedSlots, 0, SLOT_COUNT);
            invalidateExportConfigCache();
            connections.clear();
            connections.addAll(newConnections);
            invalidConnectionScanCursor = 0;
            changed = true;
        }

        return changed;
    }

    @Override
    public void saveAdditional(CompoundTag d, HolderLookup.Provider r) {
        super.saveAdditional(d, r);
        d.putString(TAG_INTERFACE_MODE, interfaceMode.name());
        d.putString(TAG_IO_SPEED_MODE, ioSpeedMode.name());
        d.putString(TAG_EXPORT_MODE, exportMode.name());
        d.putString(TAG_IMPORT_MODE, importMode.name());
        long bits = 0;
        for (int i = 0; i < SLOT_COUNT; i++) if (unlimitedSlots[i]) bits |= (1L << i);
        d.putLong(TAG_UNLIMITED_SLOTS, bits);
        d.put(TAG_CONNECTIONS, WirelessConnectionLists.writeTagList(connections));
        filterInv.writeToNBT(d, TAG_FILTER_INV, r);
        d.put(TAG_PASSIVE_INPUT, passiveInput.write(r));
        if (!importBuffer.isEmpty()) {
            var buffered = new ListTag();
            for (var entry : importBuffer.entrySet()) {
                buffered.add(GenericStack.writeTag(r, new GenericStack(entry.getKey(), entry.getValue())));
            }
            d.put(TAG_IMPORT_BUFFER, buffered);
        }
        d.putLong(TAG_IMPORT_FLUSH_TICK, importBufferLastFlushTick);
        frequencyBinding.save(d);
    }

    @Override
    public void loadTag(CompoundTag d, HolderLookup.Provider r) {
        super.loadTag(d, r);
        if (d.contains(TAG_INTERFACE_MODE)) {
            try { interfaceMode = InterfaceMode.valueOf(d.getString(TAG_INTERFACE_MODE)); }
            catch (IllegalArgumentException e) { interfaceMode = InterfaceMode.NORMAL; }
        }
        if (d.contains(TAG_IO_SPEED_MODE)) {
            try { ioSpeedMode = IOSpeedMode.valueOf(d.getString(TAG_IO_SPEED_MODE)); }
            catch (IllegalArgumentException e) { ioSpeedMode = IOSpeedMode.NORMAL; }
        }
        if (d.contains(TAG_EXPORT_MODE)) {
            try { exportMode = ExportMode.valueOf(d.getString(TAG_EXPORT_MODE)); }
            catch (IllegalArgumentException e) { exportMode = ExportMode.OFF; }
        }
        if (d.contains(TAG_IMPORT_MODE)) {
            try { importMode = ImportMode.valueOf(d.getString(TAG_IMPORT_MODE)); }
            catch (IllegalArgumentException e) { importMode = ImportMode.OFF; }
        }
        long bits = d.getLong(TAG_UNLIMITED_SLOTS);
        for (int i = 0; i < SLOT_COUNT; i++) unlimitedSlots[i] = (bits & (1L << i)) != 0;
        WirelessConnectionLists.readTagList(
                d, TAG_CONNECTIONS, connections, MAX_WIRELESS_CONNECTIONS, WirelessConnection::fromTag);
        invalidConnectionScanCursor = 0;
        filterInv.readFromNBT(d, TAG_FILTER_INV, r);
        rebuildFilter();
        importBuffer.clear();
        importBufferLastSaveTick = Long.MIN_VALUE;
        passiveInput.read(d.getList(TAG_PASSIVE_INPUT, Tag.TAG_COMPOUND), r);
        importBufferFlushLimited = false;
        importBufferRemainingKeys = 0;
        if (d.contains(TAG_IMPORT_BUFFER, Tag.TAG_LIST)) {
            var buffered = d.getList(TAG_IMPORT_BUFFER, Tag.TAG_COMPOUND);
            for (int i = 0; i < buffered.size(); i++) {
                var stack = GenericStack.readTag(r, buffered.getCompound(i));
                if (stack != null && stack.amount() > 0) {
                    importBuffer.merge(stack.what(), stack.amount(), (oldAmount, added) ->
                            oldAmount > Long.MAX_VALUE - added ? Long.MAX_VALUE : oldAmount + added);
                }
            }
        }
        importBufferLastFlushTick = d.contains(TAG_IMPORT_FLUSH_TICK)
                ? d.getLong(TAG_IMPORT_FLUSH_TICK)
                : Long.MIN_VALUE;
        importBufferFlushState.rebuildFrom(importBuffer);
        keyTypeLockUntil.clear();
        invalidateExportConfigCache();
        invalidateConnectionCache();
        refreshEjectRegistrations();
        frequencyBinding.load(d);
        recomputeIdlePower();
    }

    // ── Memory card copy/paste (machine-specific fields only) ───────────────
    // AE2's generic export only walks IUpgradeable / IConfigurableObject /
    // IPriorityHost / IConfigInvHost — none of our custom mode enums, the
    // energy output direction, or the unlimited-slot bitset live there.

    @Override
    public void exportSettings(appeng.util.SettingsFrom mode,
                               net.minecraft.core.component.DataComponentMap.Builder builder,
                               @Nullable Player player) {
        super.exportSettings(mode, builder, player);
        if (mode == appeng.util.SettingsFrom.DISMANTLE_ITEM && level != null && !passiveInput.isEmpty()) {
            var tag = new CompoundTag();
            tag.put(TAG_PASSIVE_INPUT, passiveInput.write(level.registryAccess()));
            builder.set(com.moakiee.ae2lt.registry.ModDataComponents.INTERFACE_INPUT_BUFFER.get(),
                    net.minecraft.world.item.component.CustomData.of(tag));
        }
        com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.exportMemoryCardSettings(mode, builder, tag -> {
            com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.writeEnum(tag, TAG_INTERFACE_MODE, interfaceMode);
            com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.writeEnum(tag, TAG_IO_SPEED_MODE, ioSpeedMode);
            com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.writeEnum(tag, TAG_EXPORT_MODE, exportMode);
            com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.writeEnum(tag, TAG_IMPORT_MODE, importMode);
            long bits = 0;
            for (int i = 0; i < SLOT_COUNT; i++) {
                if (unlimitedSlots[i]) bits |= (1L << i);
            }
            tag.putLong(TAG_UNLIMITED_SLOTS, bits);
            FrequencyBindingHelper.writeMemoryFrequency(tag, getFrequencyId());
        });
    }

    @Override
    public void importSettings(appeng.util.SettingsFrom mode,
                               net.minecraft.core.component.DataComponentMap input,
                               @Nullable Player player) {
        super.importSettings(mode, input, player);
        if (mode == appeng.util.SettingsFrom.DISMANTLE_ITEM && level != null) {
            var data = input.get(com.moakiee.ae2lt.registry.ModDataComponents.INTERFACE_INPUT_BUFFER.get());
            if (data != null) {
                passiveInput.read(data.copyTag().getList(TAG_PASSIVE_INPUT, Tag.TAG_COMPOUND), level.registryAccess());
                saveChanges();
                alertGridTicker();
            }
        }
        com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.importMemoryCardSettings(mode, input, tag -> {
            this.interfaceMode = com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.readEnum(
                    tag, TAG_INTERFACE_MODE, InterfaceMode.class, this.interfaceMode);
            this.ioSpeedMode = com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.readEnum(
                    tag, TAG_IO_SPEED_MODE, IOSpeedMode.class, this.ioSpeedMode);
            this.exportMode = com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.readEnum(
                    tag, TAG_EXPORT_MODE, ExportMode.class, this.exportMode);
            this.importMode = com.moakiee.ae2lt.logic.config.MemoryCardConfigSupport.readEnum(
                    tag, TAG_IMPORT_MODE, ImportMode.class, this.importMode);
            if (tag.contains(TAG_UNLIMITED_SLOTS)) {
                long bits = tag.getLong(TAG_UNLIMITED_SLOTS);
                for (int i = 0; i < SLOT_COUNT; i++) {
                    unlimitedSlots[i] = (bits & (1L << i)) != 0;
                }
            }
            FrequencyBindingHelper.importMemoryFrequency(tag, this::setFrequency, player, this);
            invalidateConnectionCache();
            // Unconditional: eject registration depends on interfaceMode AND
            // importMode, both possibly changed above (idempotent re-register)
            refreshEjectRegistrations();
            recomputeIdlePower();
            saveChanges();
            markForUpdate();
        });
    }

}
