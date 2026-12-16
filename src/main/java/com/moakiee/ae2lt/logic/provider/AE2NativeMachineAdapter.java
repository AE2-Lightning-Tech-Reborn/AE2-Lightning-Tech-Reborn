package com.moakiee.ae2lt.logic.provider;

import com.moakiee.ae2lt.integration.neoeco.NeoEcoIntegration;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;

import appeng.api.behaviors.ExternalStorageStrategy;
import appeng.api.behaviors.GenericInternalInventory;
import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.implementations.blockentities.ICraftingMachine;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.capabilities.Capabilities;
import appeng.helpers.patternprovider.PatternProviderTarget;
import appeng.me.storage.CompositeStorage;
import appeng.me.storage.ExternalStorageFacade;
import appeng.parts.automation.StackWorldBehaviors;

import com.google.common.util.concurrent.Runnables;

import com.moakiee.ae2lt.integration.mekanism.MekanismOutputChemicalStorage;
import com.moakiee.ae2lt.integration.mekanism.MekanismOutputFluidHandler;
import com.moakiee.ae2lt.integration.mekanism.MekanismOutputItemHandler;
import com.moakiee.ae2lt.integration.industrialforegoing.IndustrialForegoingOutputFluidHandler;
import com.moakiee.ae2lt.integration.industrialforegoing.IndustrialForegoingOutputItemHandler;

/**
 * Built-in fallback {@link MachineAdapter} that handles any target reachable
 * through AE2's native APIs:
 * <ol>
 *   <li>{@link ICraftingMachine} — dedicated crafting machines (all-or-nothing plans).</li>
 *   <li>{@link PatternProviderTarget} — generic inventories via ME-storage or
 *       platform external-storage capabilities.</li>
 * </ol>
 * <p>
 * Registered as the lowest-priority (last) adapter in {@link MachineAdapterRegistry}.
 * Cached target faces are scoped to the current block entity and its live capabilities.
 */
final class AE2NativeMachineAdapter implements MachineAdapter {

    static final AE2NativeMachineAdapter INSTANCE = new AE2NativeMachineAdapter();

    /** Applied Mekanistics chemical key type; compared by id so appmek stays optional. */
    private static final ResourceLocation MEKANISM_CHEMICAL_KEY_TYPE =
            new ResourceLocation("appmek", "chemical");

    private final Map<TargetFaceKey, TargetFaceCacheEntry> targetCache = new HashMap<>();

    /** Sweep interval for dropping cache entries whose block entity is gone. */
    private static final int SWEEP_INTERVAL_TICKS = 600;
    /** Negative init so the first call sweeps immediately without long overflow. */
    private long lastSweepTick = -SWEEP_INTERVAL_TICKS;

    @Nullable
    private static Boolean mekanismLoaded;
    @Nullable
    private static Boolean industrialForegoingLoaded;

    private AE2NativeMachineAdapter() {}

    private record TargetFaceKey(ResourceKey<Level> dimension, long posLong, Direction face) {}

    /** Pre-extracted one-copy external inputs, scaled on the stack per target visit. */
    record PlannedInputs(AEKey[] keys, long[] amounts) {
        static final PlannedInputs EMPTY = new PlannedInputs(new AEKey[0], new long[0]);

        boolean isEmpty() {
            return keys.length == 0;
        }
    }

    @Nullable
    static PlannedInputs planOneCopy(IPatternDetails pattern, KeyCounter[] oneCopyTemplate) {
        if (!pattern.supportsPushInputsToExternalInventory()) {
            return null;
        }
        var collector = new PlannedInputsCollector(Math.max(1, oneCopyTemplate.length));
        pattern.pushInputsToExternalInventory(oneCopyTemplate, collector);
        return collector.build();
    }

    private static final class PlannedInputsCollector implements IPatternDetails.PatternInputSink {
        private AEKey[] keys;
        private long[] amounts;
        private int size;

        private PlannedInputsCollector(int initialCapacity) {
            this.keys = new AEKey[initialCapacity];
            this.amounts = new long[initialCapacity];
        }

        @Override
        public void pushInput(AEKey what, long amount) {
            if (amount <= 0L) {
                return;
            }
            if (size == keys.length) {
                int nextCap = Math.max(2, keys.length * 2);
                keys = java.util.Arrays.copyOf(keys, nextCap);
                amounts = java.util.Arrays.copyOf(amounts, nextCap);
            }
            keys[size] = what;
            amounts[size] = amount;
            size++;
        }

        private PlannedInputs build() {
            if (size == 0) {
                return PlannedInputs.EMPTY;
            }
            if (size == keys.length) {
                return new PlannedInputs(keys, amounts);
            }
            return new PlannedInputs(
                    java.util.Arrays.copyOf(keys, size),
                    java.util.Arrays.copyOf(amounts, size));
        }
    }

    private static boolean isMekanismLoaded() {
        var cached = mekanismLoaded;
        if (cached != null) {
            return cached;
        }
        var modList = net.minecraftforge.fml.ModList.get();
        if (modList == null) {
            return false;
        }
        boolean loaded = modList.isLoaded("mekanism");
        mekanismLoaded = loaded;
        return loaded;
    }

    private static boolean isIndustrialForegoingLoaded() {
        var cached = industrialForegoingLoaded;
        if (cached != null) {
            return cached;
        }
        var modList = net.minecraftforge.fml.ModList.get();
        if (modList == null) {
            return false;
        }
        boolean loaded = modList.isLoaded("industrialforegoing") && modList.isLoaded("titanium");
        industrialForegoingLoaded = loaded;
        return loaded;
    }

    /**
     * Unified per-target-face cache entry. Shares one {@link ExternalStorageStrategy}
     * map (and its internal AE2 {@code BlockApiCache}s) across pattern
     * dispatch and output return, and caches {@link ICraftingMachine}, native
     * {@link MEStorage}, {@link PatternProviderTarget}, and external wrappers on
     * staggered {@link ProviderCacheRefresh} slots.
     */
    static final class TargetFaceCacheEntry {
        private final WeakReference<BlockEntity> blockEntityRef;
        private final BlockPos pos;
        private final Direction face;

        @Nullable
        private LazyOptional<ICraftingMachine> machineCapability;
        @Nullable
        private LazyOptional<MEStorage> storageCapability;
        @Nullable
        private LazyOptional<IItemHandler> itemCapability;
        @Nullable
        private LazyOptional<?> fluidCapability;
        private long machineRefreshTick = Long.MIN_VALUE;

        @Nullable
        private MEStorage directStorage;
        @Nullable
        private List<MEStorage> directStorageList;
        private long directStorageRefreshTick = Long.MIN_VALUE;

        @Nullable
        private Map<AEKeyType, ExternalStorageStrategy> strategies;
        private boolean strategiesResolved;

        @Nullable
        private List<MEStorage> externalWrappers;
        private boolean externalAdapted;
        private long externalRefreshTick = Long.MIN_VALUE;

        @Nullable
        private PatternProviderTarget patternTarget;
        @Nullable
        private IActionSource patternTargetSource;
        private long patternTargetRefreshTick = Long.MIN_VALUE;

        TargetFaceCacheEntry(BlockEntity be, BlockPos pos, Direction face) {
            this.blockEntityRef = new WeakReference<>(be);
            this.pos = pos.immutable();
            this.face = face;
        }

        boolean isValid(BlockEntity currentBE) {
            // Forge can invalidate a side without replacing the block entity.
            return blockEntityRef.get() == currentBE
                    && (machineCapability == null || machineCapability.isPresent())
                    && (storageCapability == null || storageCapability.isPresent())
                    && (itemCapability == null || itemCapability.isPresent())
                    && (fluidCapability == null || fluidCapability.isPresent());
        }

        @Nullable
        ICraftingMachine craftingMachine(long now) {
            long reuseUntil = ProviderCacheRefresh.reuseUntilOrRefreshNow(pos, now, machineRefreshTick);
            if (reuseUntil != 0L) {
                machineRefreshTick = reuseUntil;
            } else {
                var be = blockEntityRef.get();
                if (be == null) return null;
                var capability = be.getCapability(Capabilities.CRAFTING_MACHINE, face);
                machineCapability = capability.isPresent() ? capability : null;
                machineRefreshTick = ProviderCacheRefresh.next(pos, now);
            }
            return machineCapability == null ? null : machineCapability.orElse(null);
        }

        @Nullable
        MEStorage directStorage(BlockEntity be, long now) {
            long reuseUntil = ProviderCacheRefresh.reuseUntilOrRefreshNow(pos, now, directStorageRefreshTick);
            if (reuseUntil != 0L) {
                directStorageRefreshTick = reuseUntil;
                return directStorage;
            }
            return refreshDirectStorage(be, now);
        }

        @Nullable
        private MEStorage refreshDirectStorage(BlockEntity be, long now) {
            var capability = be.getCapability(Capabilities.STORAGE, face);
            storageCapability = capability.isPresent() ? capability : null;
            var resolved = capability.orElse(null);
            if (resolved != directStorage) {
                directStorage = resolved;
                directStorageList = resolved != null ? List.of(resolved) : null;
            }
            directStorageRefreshTick = ProviderCacheRefresh.next(pos, now);
            return directStorage;
        }

        @Nullable
        List<MEStorage> directStorageList(BlockEntity be, long now) {
            directStorage(be, now);
            return directStorageList;
        }

        private void trackExternalCapability(BlockEntity be, AEKeyType type) {
            if (type == AEKeyType.items()) {
                var capability = be.getCapability(ForgeCapabilities.ITEM_HANDLER, face);
                itemCapability = capability.isPresent() ? capability : null;
            } else if (type == AEKeyType.fluids()) {
                var capability = be.getCapability(ForgeCapabilities.FLUID_HANDLER, face);
                fluidCapability = capability.isPresent() ? capability : null;
            }
        }

        private Map<AEKeyType, ExternalStorageStrategy> strategies(ServerLevel level) {
            if (!strategiesResolved) {
                strategies = StackWorldBehaviors.createExternalStorageStrategies(level, pos, face);
                strategiesResolved = true;
            }
            return strategies;
        }

        @Nullable
        PatternProviderTarget patternTarget(
                ServerLevel level, BlockEntity be, IActionSource source, long now) {
            if (patternTarget != null && patternTargetSource == source) {
                long reuseUntil = ProviderCacheRefresh.reuseUntilOrRefreshNow(
                        pos, now, patternTargetRefreshTick);
                if (reuseUntil != 0L) {
                    patternTargetRefreshTick = reuseUntil;
                    return patternTarget;
                }
            }
            var direct = patternTarget == null
                    ? refreshDirectStorage(be, now)
                    : directStorage(be, now);
            if (direct != null) {
                patternTarget = new DirectPatternProviderTarget(direct, source, null);
                patternTargetSource = source;
                patternTargetRefreshTick = ProviderCacheRefresh.next(pos, now);
                return patternTarget;
            }

            var resolvedStrategies = strategies(level);
            AEKeyType firstType = null;
            MEStorage firstWrapper = null;
            IdentityHashMap<AEKeyType, MEStorage> multi = null;
            for (var entry : resolvedStrategies.entrySet()) {
                var wrapper = entry.getValue().createWrapper(false, Runnables.doNothing());
                if (wrapper == null) {
                    continue;
                }
                trackExternalCapability(be, entry.getKey());
                if (firstWrapper == null) {
                    firstType = entry.getKey();
                    firstWrapper = wrapper;
                } else {
                    if (multi == null) {
                        multi = new IdentityHashMap<>(resolvedStrategies.size());
                        multi.put(firstType, firstWrapper);
                    }
                    multi.put(entry.getKey(), wrapper);
                }
            }
            if (firstWrapper == null) {
                patternTarget = null;
                patternTargetSource = null;
                patternTargetRefreshTick = Long.MIN_VALUE;
                return null;
            }
            patternTarget = multi != null
                    ? new DirectPatternProviderTarget(new CompositeStorage(multi), source, multi.keySet())
                    : new SingleTypePatternProviderTarget(firstType, firstWrapper, source);
            patternTargetSource = source;
            patternTargetRefreshTick = ProviderCacheRefresh.next(pos, now);
            return patternTarget;
        }

        List<MEStorage> externalWrappers(
                ServerLevel level, BlockEntity be, long now, boolean machineAdaptationEnabled) {
            if (externalWrappers != null && !externalWrappers.isEmpty()
                    && externalAdapted == machineAdaptationEnabled) {
                long reuseUntil = ProviderCacheRefresh.reuseUntilOrRefreshNow(
                        pos, now, externalRefreshTick);
                if (reuseUntil != 0L) {
                    externalRefreshTick = reuseUntil;
                    return externalWrappers;
                }
            }
            rebuildExternalWrappers(level, be, now, machineAdaptationEnabled);
            return externalWrappers;
        }

        private void rebuildExternalWrappers(
                ServerLevel level, BlockEntity blockEntity, long gameTick, boolean machineAdaptationEnabled) {
            externalAdapted = machineAdaptationEnabled;
            var resolvedStrategies = strategies(level);
            if (resolvedStrategies.isEmpty()) {
                externalWrappers = List.of();
                externalRefreshTick = ProviderCacheRefresh.next(pos, gameTick);
                return;
            }
            boolean checkMekanism = machineAdaptationEnabled && isMekanismLoaded();
            boolean checkIf = machineAdaptationEnabled && isIndustrialForegoingLoaded();
            MEStorage single = null;
            ArrayList<MEStorage> multi = null;
            for (var entry : resolvedStrategies.entrySet()) {
                var originalWrapper = entry.getValue().createWrapper(false, Runnables.doNothing());
                var wrapper = originalWrapper;
                if (wrapper == null) {
                    continue;
                }
                var keyType = entry.getKey();
                trackExternalCapability(blockEntity, keyType);
                if (checkMekanism) {
                    if (keyType == AEKeyType.items()) {
                        wrapper = MekanismOutputItemHandler.restrict(blockEntity, face, wrapper);
                    } else if (keyType == AEKeyType.fluids()) {
                        wrapper = MekanismOutputFluidHandler.restrict(blockEntity, face, wrapper);
                    } else if (MEKANISM_CHEMICAL_KEY_TYPE.equals(keyType.getId())) {
                        // Mekanism registers secondary/extra chemical tanks (purification,
                        // injection, compressing, infusing) as OUTPUT too; keep them in.
                        wrapper = MekanismOutputChemicalStorage.restrict(blockEntity, face, wrapper);
                    }
                }
                if (checkIf && wrapper != null
                        && (keyType == AEKeyType.fluids() || keyType == AEKeyType.items())) {
                    wrapper = keyType == AEKeyType.items()
                            ? IndustrialForegoingOutputItemHandler.restrict(blockEntity, face, wrapper)
                            : IndustrialForegoingOutputFluidHandler.restrict(blockEntity, face, wrapper);
                }
                if (wrapper != null && wrapper == originalWrapper
                        && keyType == AEKeyType.items()
                        && wrapper instanceof ExternalStorageFacade facade) {
                    var handler = itemCapability == null ? null : itemCapability.orElse(null);
                    if (handler != null) {
                        wrapper = new ItemHandlerExtractionStorage(handler, facade);
                    }
                }
                if (wrapper != null) {
                    if (single == null && multi == null) {
                        single = wrapper;
                    } else {
                        if (multi == null) {
                            multi = new ArrayList<>(resolvedStrategies.size());
                            multi.add(single);
                            single = null;
                        }
                        multi.add(wrapper);
                    }
                }
            }
            if (multi != null) {
                externalWrappers = List.copyOf(multi);
            } else if (single != null) {
                externalWrappers = List.of(single);
            } else {
                externalWrappers = List.of();
            }
            externalRefreshTick = ProviderCacheRefresh.next(pos, gameTick);
        }
    }

    /**
     * Wraps an unrestricted item {@link ExternalStorageFacade} alongside its
     * backing {@link IItemHandler} so single-item strict probes can check slot
     * presence without allocating a {@link KeyCounter} on empty/non-matching slots.
     */
    private record ItemHandlerExtractionStorage(
            IItemHandler handler, ExternalStorageFacade delegate) implements MEStorage {
        boolean containsExact(AEItemKey exact) {
            int slots = handler.getSlots();
            for (int i = 0; i < slots; i++) {
                var stack = handler.getStackInSlot(i);
                if (!stack.isEmpty() && exact.matches(stack)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public long insert(AEKey what, long amount, Actionable mode, IActionSource source) {
            return delegate.insert(what, amount, mode, source);
        }

        @Override
        public long extract(AEKey what, long amount, Actionable mode, IActionSource source) {
            return delegate.extract(what, amount, mode, source);
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            delegate.getAvailableStacks(out);
        }

        @Override
        public net.minecraft.network.chat.Component getDescription() {
            return delegate.getDescription();
        }
    }

    private interface NativePatternTarget extends PatternProviderTarget {
        boolean supportsType(AEKeyType type, AEKeyType acceptedType);
    }

    private record DirectPatternProviderTarget(
            MEStorage storage, IActionSource source, @Nullable Set<AEKeyType> supportedTypes)
            implements NativePatternTarget {
        @Override
        public boolean supportsType(AEKeyType type, AEKeyType acceptedType) {
            // Direct ME storage has no declared channels. Only trust the type already accepted.
            return supportedTypes == null ? type == acceptedType : supportedTypes.contains(type);
        }

        @Override
        public long insert(AEKey what, long amount, Actionable type) {
            return storage.insert(what, amount, type, source);
        }

        @Override
        public boolean containsPatternInput(Set<AEKey> patternInputs) {
            if (storage instanceof ExternalStorageFacade facade) {
                return facade.containsAnyFuzzy(patternInputs);
            }
            for (var stack : storage.getAvailableStacks()) {
                if (patternInputs.contains(stack.getKey().dropSecondary())) {
                    return true;
                }
            }
            return false;
        }
    }

    private record SingleTypePatternProviderTarget(
            AEKeyType keyType, MEStorage storage, IActionSource source) implements NativePatternTarget {
        @Override
        public boolean supportsType(AEKeyType type, AEKeyType acceptedType) {
            return type == keyType;
        }

        @Override
        public long insert(AEKey what, long amount, Actionable type) {
            if (what.getType() != keyType) {
                return 0L;
            }
            return storage.insert(what, amount, type, source);
        }

        @Override
        public boolean containsPatternInput(Set<AEKey> patternInputs) {
            if (storage instanceof ExternalStorageFacade facade) {
                return facade.containsAnyFuzzy(patternInputs);
            }
            for (var stack : storage.getAvailableStacks()) {
                if (patternInputs.contains(stack.getKey().dropSecondary())) {
                    return true;
                }
            }
            return false;
        }
    }

    // ---- supports ---------------------------------------------------------------

    @Override
    public boolean supports(ServerLevel level, BlockPos pos) {
        return level.isLoaded(pos) && level.getBlockEntity(pos) != null;
    }

    // ---- canAccept --------------------------------------------------------------

    @Override
    public boolean canAccept(ServerLevel level, BlockPos pos, Direction face,
                             IPatternDetails pattern) {
        var be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        var machine = resolveCraftingMachine(level, pos, face, be, level.getGameTime());
        if (machine != null && machine.acceptsPlans()) {
            return true;
        }
        return pattern.supportsPushInputsToExternalInventory();
    }

    @Override
    public boolean canAccept(
            ServerLevel level,
            BlockPos pos,
            Direction face,
            IPatternDetails pattern,
            @Nullable PatternProviderTarget cachedTarget) {
        var be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        var machine = resolveCraftingMachine(level, pos, face, be, level.getGameTime());
        if (machine != null && machine.acceptsPlans()) {
            return true;
        }
        return cachedTarget != null
                && pattern.supportsPushInputsToExternalInventory();
    }

    boolean canAccept(
            ServerLevel level,
            TargetFaceCacheEntry entry,
            IPatternDetails pattern,
            @Nullable PatternProviderTarget cachedTarget) {
        var machine = entry.craftingMachine(level.getGameTime());
        if (machine != null && machine.acceptsPlans()) {
            return true;
        }
        return cachedTarget != null
                && pattern.supportsPushInputsToExternalInventory();
    }

    @Override
    public boolean supportsBatch(
            ServerLevel level, BlockPos pos, Direction face, IPatternDetails pattern) {
        var be = level.isLoaded(pos) ? level.getBlockEntity(pos) : null;
        var machine = resolveCraftingMachine(level, pos, face, be, level.getGameTime());
        return machine == null || NeoEcoIntegration.supportsBatch(machine, pattern);
    }

    boolean supportsBatch(ServerLevel level, TargetFaceCacheEntry entry, IPatternDetails pattern) {
        var machine = entry.craftingMachine(level.getGameTime());
        return machine == null || NeoEcoIntegration.supportsBatch(machine, pattern);
    }

    @Override
    public boolean hasUnboundedInputCapacity(
            ServerLevel level, BlockPos pos, Direction face, KeyCounter[] inputs) {
        if (!level.isLoaded(pos)) return false;
        var be = level.getBlockEntity(pos);
        if (be == null) return false;
        var entry = resolveEntry(level, pos, face, be, level.getGameTime());
        return hasUnboundedInputCapacity(level, be, entry, inputs);
    }

    boolean hasUnboundedInputCapacity(
            ServerLevel level, BlockEntity be, TargetFaceCacheEntry entry, KeyCounter[] inputs) {
        long now = level.getGameTime();
        if (entry.craftingMachine(now) != null) return false;
        var storage = entry.directStorage(be, now);
        if (storage == null) return false;
        return hasUnboundedInputCapacity(storage, inputs);
    }

    static boolean hasUnboundedInputCapacity(@Nullable MEStorage storage, KeyCounter[] inputs) {
        if (!(storage instanceof GenericInternalInventory inventory) || !inventory.canInsert()) return false;
        var assigned = new java.util.HashSet<Integer>();
        var keys = new java.util.HashSet<AEKey>();
        for (var counter : inputs) for (var entry : counter) {
            if (entry.getLongValue() <= 0L || !keys.add(entry.getKey())) continue;
            var key = entry.getKey();
            if (!inventory.isAllowed(key) || inventory.getMaxAmount(key) != Long.MAX_VALUE) return false;
            int selected = -1;
            for (int slot = 0; slot < inventory.size(); slot++) {
                if (assigned.contains(slot)) continue;
                var stored = inventory.getKey(slot);
                if (key.equals(stored)) { selected = slot; break; }
                if (stored == null && selected < 0) selected = slot;
            }
            if (selected < 0) return false;
            assigned.add(selected);
        }
        return !keys.isEmpty();
    }

    // ---- pushCopies -------------------------------------------------------------

    @Override
    public PushResult pushCopies(ServerLevel level, BlockPos pos, Direction face,
                                 IPatternDetails pattern, KeyCounter[] inputs, int maxCopies,
                                 boolean blocking, Set<AEKey> patternInputs,
                                 IActionSource source,
                                 @Nullable PatternProviderTarget cachedTarget) {
        return pushCopies(
                level,
                pos,
                face,
                pattern,
                inputs,
                maxCopies,
                PatternInputAcceptance.COMPLETE_BATCH,
                blocking,
                patternInputs,
                source,
                cachedTarget);
    }

    @Override
    public PushResult pushCopies(
            ServerLevel level,
            BlockPos pos,
            Direction face,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            int maxCopies,
            PatternInputAcceptance inputAcceptance,
            boolean blocking,
            Set<AEKey> patternInputs,
            IActionSource source,
            @Nullable PatternProviderTarget cachedTarget) {
        long now = level.getGameTime();
        sweepStaleEntries(now);
        var be = level.getBlockEntity(pos);
        var entry = be != null ? resolveEntry(level, pos, face, be, now) : null;
        return pushCopies(
                level,
                pos,
                face,
                be,
                entry,
                pattern,
                inputs,
                null,
                maxCopies,
                inputAcceptance,
                blocking,
                patternInputs,
                source,
                cachedTarget,
                now);
    }

    PushResult pushCopies(
            ServerLevel level,
            BlockPos pos,
            Direction face,
            @Nullable BlockEntity be,
            @Nullable TargetFaceCacheEntry entry,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            @Nullable PlannedInputs plannedOneCopy,
            int maxCopies,
            PatternInputAcceptance inputAcceptance,
            boolean blocking,
            Set<AEKey> patternInputs,
            IActionSource source,
            @Nullable PatternProviderTarget cachedTarget,
            long now) {
        return pushCopies(
                level,
                pos,
                face,
                be,
                entry,
                pattern,
                inputs,
                plannedOneCopy,
                maxCopies,
                inputAcceptance,
                false,
                blocking,
                patternInputs,
                source,
                cachedTarget,
                now);
    }

    PushResult pushCopies(
            ServerLevel level,
            BlockPos pos,
            Direction face,
            @Nullable BlockEntity be,
            @Nullable TargetFaceCacheEntry entry,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            @Nullable PlannedInputs plannedOneCopy,
            int maxCopies,
            PatternInputAcceptance inputAcceptance,
            boolean allowSingleInputPartialFit,
            boolean blocking,
            Set<AEKey> patternInputs,
            IActionSource source,
            @Nullable PatternProviderTarget cachedTarget,
            long now) {
        // 1. ICraftingMachine path — all-or-nothing
        var machine = entry != null
                ? entry.craftingMachine(now)
                : (be != null ? resolveCraftingMachine(level, pos, face, be, now) : null);
        if (machine != null && machine.acceptsPlans()) {
            if (maxCopies > 1 && inputAcceptance == PatternInputAcceptance.COMPLETE_BATCH
                    && NeoEcoIntegration.supportsBatch(machine, pattern)) {
                if (blocking && cachedTarget != null && cachedTarget.containsPatternInput(patternInputs)) {
                    return PushResult.REJECTED;
                }
                return NeoEcoIntegration.pushCopies(machine, pattern, inputs, maxCopies, face)
                        ? new PushResult(maxCopies, List.of()) : PushResult.REJECTED;
            }
            if (machine.pushPattern(pattern, inputs, face)) {
                return new PushResult(1, List.of());
            }
            return PushResult.REJECTED;
        }

        // 2. Generic inventory path
        if (!pattern.supportsPushInputsToExternalInventory()) {
            return PushResult.REJECTED;
        }

        // 优先用调用方预取的 target，避免重复触发 BlockCapability 查询
        final PatternProviderTarget target;
        if (cachedTarget != null) {
            target = cachedTarget;
        } else if (entry != null && be != null) {
            target = entry.patternTarget(level, be, source, now);
        } else {
            target = PatternProviderTarget.get(level, pos, be, face, source);
        }
        if (target == null) {
            return PushResult.REJECTED;
        }

        if (blocking && target.containsPatternInput(patternInputs)) {
            return PushResult.REJECTED;
        }

        if (plannedOneCopy != null) {
            return pushPlannedCopies(
                    target, plannedOneCopy, maxCopies, inputAcceptance, allowSingleInputPartialFit);
        }

        var plannedInputs = planScaledInputs(pattern, inputs, maxCopies);
        if (plannedInputs == null || plannedInputs.isEmpty()) {
            return PushResult.REJECTED;
        }

        return pushPlannedInputs(
                target, plannedInputs, maxCopies, inputAcceptance);
    }

    static PushResult pushPlannedCopies(
            PatternProviderTarget target,
            PlannedInputs baseInputs,
            int maxCopies,
            PatternInputAcceptance inputAcceptance) {
        return pushPlannedCopies(target, baseInputs, maxCopies, inputAcceptance, false);
    }

    static PushResult pushPlannedCopies(
            PatternProviderTarget target,
            PlannedInputs baseInputs,
            int maxCopies,
            PatternInputAcceptance inputAcceptance,
            boolean allowSingleInputPartialFit) {
        if (maxCopies <= 0 || baseInputs.isEmpty()) {
            return PushResult.REJECTED;
        }
        var keys = baseInputs.keys();
        var amounts = baseInputs.amounts();
        int count = keys.length;
        long copies = maxCopies;

        if (allowSingleInputPartialFit
                && count == 1
                && inputAcceptance == PatternInputAcceptance.COMPLETE_BATCH) {
            return pushSingleInputDirect(target, keys[0], amounts[0], copies);
        }

        // Validate scaling and simulate acceptance without allocating per-target lists.
        for (int i = 0; i < count; i++) {
            final long scaled;
            try {
                scaled = Math.multiplyExact(amounts[i], copies);
            } catch (ArithmeticException ignored) {
                long safeCopies = amounts[i] > 0L ? Long.MAX_VALUE / amounts[i] : 0L;
                int hint = safeCopies > 0L && safeCopies < copies
                        ? (int) Math.min(Integer.MAX_VALUE, safeCopies)
                        : PushResult.UNKNOWN_HINT;
                return PushResult.rejectedWithHint(hint);
            }
            long simulated = target.insert(keys[i], scaled, Actionable.SIMULATE);
            if (inputAcceptance == PatternInputAcceptance.VANILLA_SINGLE_COPY) {
                if (simulated <= 0L) {
                    return PushResult.FULL;
                }
                continue;
            }
            if (scaled > 0L && simulated >= scaled) {
                continue;
            }
            if (simulated > 0L) {
                long fit = amounts[i] > 0L ? simulated / amounts[i] : 0L;
                if (fit <= 0L) {
                    return PushResult.PARTIAL_UNDER_ONE_COPY;
                }
                int hint = (int) Math.min(fit, copies - 1L);
                return PushResult.rejectedWithHint(hint);
            }
            if (copies <= 1L) {
                return PushResult.FULL;
            }
            // Discriminate a truly full target from an all-or-nothing container in 1 SIMULATE.
            long singleSim = target.insert(keys[i], amounts[i], Actionable.SIMULATE);
            if (singleSim <= 0L) {
                return PushResult.FULL;
            }
            if (singleSim < amounts[i]) {
                return PushResult.PARTIAL_UNDER_ONE_COPY;
            }
            return PushResult.REJECTED;
        }

        if (inputAcceptance == PatternInputAcceptance.VANILLA_SINGLE_COPY) {
            if (maxCopies != 1) {
                throw new IllegalArgumentException(
                        "Vanilla provider dispatch must contain exactly one copy");
            }
            ArrayList<GenericStack> overflow = null;
            for (int i = 0; i < count; i++) {
                long amount = amounts[i];
                long inserted = target.insert(keys[i], amount, Actionable.MODULATE);
                if (inserted < amount) {
                    if (overflow == null) {
                        overflow = new ArrayList<>(count - i);
                    }
                    overflow.add(new GenericStack(keys[i], amount - inserted));
                }
            }
            return new PushResult(1, overflow != null ? overflow : List.of());
        }

        return commitPlannedCopies(target, baseInputs, maxCopies);
    }

    /** One simulated partial fit can start one copy, but only a real insert transfers ownership. */
    static PushResult pushPartialSingleInput(PatternProviderTarget target, PlannedInputs inputs) {
        return inputs.keys().length == 1 ? commitPlannedCopies(target, inputs, 1) : PushResult.REJECTED;
    }

    /**
     * Last resort for an overloaded provider after normal dispatch was rejected.
     * Inserting A can enable B or raise its limit. Require a full prefix,
     * an idle target and a route for every input before committing one copy.
     */
    static PushResult pushOrderedCopy(
            PatternProviderTarget target, PlannedInputs inputs, Set<AEKey> patternInputs) {
        var keys = inputs.keys();
        var amounts = inputs.amounts();
        if (keys.length < 2) return PushResult.REJECTED;

        // In an item/fluid pair the two machines can need opposite orders,
        // regardless of how the processing pattern was encoded.
        long first = target.insert(keys[0], amounts[0], Actionable.SIMULATE);
        if (first == 0 && keys.length == 2 && keys[0].getType() != keys[1].getType()
                && target.insert(keys[1], amounts[1], Actionable.SIMULATE) == amounts[1]) {
            inputs = new PlannedInputs(new AEKey[]{keys[1], keys[0]}, new long[]{amounts[1], amounts[0]});
        } else {
            if (first < amounts[0]) return PushResult.REJECTED;
            int i = 1;
            while (i < keys.length && target.insert(keys[i], amounts[i], Actionable.SIMULATE) == amounts[i]) {
                i++;
            }
            if (i == keys.length) return PushResult.REJECTED;
        }

        if (target instanceof NativePatternTarget nativeTarget) {
            for (var key : keys) {
                if (!nativeTarget.supportsType(key.getType(), inputs.keys()[0].getType())) {
                    return PushResult.REJECTED;
                }
            }
        }
        if (target.containsPatternInput(patternInputs)) return PushResult.REJECTED;
        return commitPlannedCopies(target, inputs, 1);
    }

    private static PushResult commitPlannedCopies(
            PatternProviderTarget target, PlannedInputs inputs, int maxCopies) {
        var keys = inputs.keys();
        var amounts = inputs.amounts();
        int count = keys.length;
        long copies = maxCopies;
        boolean insertedAny = false;
        for (int i = 0; i < count; i++) {
            long scaled = amounts[i] * copies;
            long inserted = target.insert(keys[i], scaled, Actionable.MODULATE);
            if (inserted > 0L) {
                insertedAny = true;
            }
            if (inserted < scaled) {
                if (!insertedAny) {
                    return PushResult.REJECTED;
                }
                var overflow = new ArrayList<GenericStack>(count - i);
                overflow.add(new GenericStack(keys[i], scaled - inserted));
                for (int remaining = i + 1; remaining < count; remaining++) {
                    overflow.add(new GenericStack(keys[remaining], amounts[remaining] * copies));
                }
                return new PushResult(maxCopies, overflow);
            }
        }

        return insertedAny ? new PushResult(maxCopies, List.of()) : PushResult.REJECTED;
    }

    private static PushResult pushSingleInputDirect(
            PatternProviderTarget target,
            AEKey key,
            long amountPerCopy,
            long maxCopies) {
        if (amountPerCopy <= 0L || maxCopies <= 0L) {
            return PushResult.REJECTED;
        }
        long safeMaxCopies = Math.min(maxCopies, Long.MAX_VALUE / amountPerCopy);
        if (safeMaxCopies <= 0L) {
            return PushResult.REJECTED;
        }
        long requestedAmount = amountPerCopy * safeMaxCopies;
        long simulated = target.insert(key, requestedAmount, Actionable.SIMULATE);
        if (simulated <= 0L) {
            if (safeMaxCopies <= 1L) {
                return PushResult.FULL;
            }
            long singleSim = target.insert(key, amountPerCopy, Actionable.SIMULATE);
            if (singleSim <= 0L) {
                return PushResult.FULL;
            }
            if (singleSim < amountPerCopy) {
                return PushResult.PARTIAL_UNDER_ONE_COPY;
            }
            return PushResult.REJECTED;
        }
        long fitCopies = Math.min(safeMaxCopies, simulated / amountPerCopy);
        if (fitCopies <= 0L) {
            return PushResult.PARTIAL_UNDER_ONE_COPY;
        }
        int commitCopies = (int) Math.min(fitCopies, Integer.MAX_VALUE);
        long commitAmount = amountPerCopy * commitCopies;
        long inserted = target.insert(key, commitAmount, Actionable.MODULATE);
        if (inserted <= 0L) {
            return PushResult.REJECTED;
        }
        if (inserted < commitAmount) {
            return new PushResult(
                    commitCopies,
                    List.of(new GenericStack(key, commitAmount - inserted)));
        }
        return new PushResult(commitCopies, List.of());
    }

    static PushResult pushPlannedInputs(
            PatternProviderTarget target,
            List<GenericStack> plannedInputs,
            int maxCopies,
            PatternInputAcceptance inputAcceptance) {
        if (!adapterAcceptsInputs(target, plannedInputs, inputAcceptance)) {
            return PushResult.REJECTED;
        }

        if (inputAcceptance == PatternInputAcceptance.VANILLA_SINGLE_COPY) {
            if (maxCopies != 1) {
                throw new IllegalArgumentException(
                        "Vanilla provider dispatch must contain exactly one copy");
            }
            var overflow = new ArrayList<GenericStack>();
            for (var input : plannedInputs) {
                long inserted = target.insert(
                        input.what(), input.amount(), Actionable.MODULATE);
                if (inserted < input.amount()) {
                    overflow.add(new GenericStack(
                            input.what(), input.amount() - inserted));
                }
            }
            return new PushResult(1, overflow);
        }

        boolean insertedAny = false;
        for (int i = 0; i < plannedInputs.size(); i++) {
            var input = plannedInputs.get(i);
            long inserted = target.insert(input.what(), input.amount(), Actionable.MODULATE);
            if (inserted > 0) {
                insertedAny = true;
            }
            if (inserted < input.amount()) {
                if (!insertedAny) {
                    // No ownership moved yet. Let the CPU keep the complete
                    // candidate batch instead of parking it in overflow.
                    return PushResult.REJECTED;
                }
                var overflow = new ArrayList<GenericStack>(plannedInputs.size() - i);
                overflow.add(new GenericStack(input.what(), input.amount() - inserted));
                for (int remaining = i + 1; remaining < plannedInputs.size(); remaining++) {
                    overflow.add(plannedInputs.get(remaining));
                }
                return new PushResult(maxCopies, overflow);
            }
        }

        return insertedAny ? new PushResult(maxCopies, List.of()) : PushResult.REJECTED;
    }

    // ---- extractOutputs ---------------------------------------------------------

    @Override
    public OutputReturnResult extractOutputs(
            ServerLevel level,
            BlockPos pos,
            Direction face,
            AllowedOutputFilter allowedOutputs,
            IActionSource source,
            OutputSink sink) {
        return extractOutputs(level, pos, face, allowedOutputs, source, sink, true);
    }

    @Override
    public OutputReturnResult extractOutputs(
            ServerLevel level, BlockPos pos, Direction face,
            AllowedOutputFilter allowedOutputs, IActionSource source, OutputSink sink,
            boolean machineAdaptationEnabled) {
        long now = level.getGameTime();
        var be = level.getBlockEntity(pos);
        if (be == null) {
            targetCache.remove(new TargetFaceKey(level.dimension(), pos.asLong(), face));
            return OutputReturnResult.UNAVAILABLE;
        }
        var entry = resolveEntry(level, pos, face, be, now);
        return extractOutputs(level, be, entry, allowedOutputs, source, sink, machineAdaptationEnabled, now);
    }

    OutputReturnResult extractOutputs(
            ServerLevel level,
            BlockEntity be,
            TargetFaceCacheEntry entry,
            AllowedOutputFilter allowedOutputs,
            IActionSource source,
            OutputSink sink,
            boolean machineAdaptationEnabled,
            long now) {
        // Match PatternProviderTarget's resolution order: a native MEStorage
        // capability is the authoritative target. Only adapt platform item/fluid
        // capabilities when no native storage exists. Scanning both could extract
        // the same logical inventory twice when a block exposes both views.
        var directList = entry.directStorageList(be, now);
        var storages = preferredExtractionStorages(directList,
                () -> entry.externalWrappers(level, be, now, machineAdaptationEnabled));
        return extractOutputsFromStorages(storages, allowedOutputs, source, sink, directList == null);
    }

    static OutputReturnResult extractOutputsFromStorages(
            List<MEStorage> storages,
            AllowedOutputFilter allowedOutputs,
            IActionSource source,
            OutputSink sink,
            boolean external) {
        if (storages.isEmpty()) return OutputReturnResult.UNAVAILABLE;

        boolean extractedAny = false;
        boolean matchingOutputBlocked = false;
        var exact = external ? allowedOutputs.singleStrictItem() : null;
        for (var storage : storages) {
            // Keep the adapted, sided facade. Native ME storage can expose a
            // narrower listing than its extract operation permits.
            if (exact != null && storage instanceof ItemHandlerExtractionStorage itemStorage) {
                if (!itemStorage.containsExact(exact)) {
                    continue;
                }
                long available = itemStorage.extract(exact, Integer.MAX_VALUE, Actionable.SIMULATE, source);
                if (available > 0 && returnKey(itemStorage, exact, available, source, sink)) {
                    extractedAny = true;
                } else {
                    matchingOutputBlocked = true;
                }
                continue;
            }
            if (exact != null && storage instanceof ExternalStorageFacade facade
                    && facade.getKeyType() == AEKeyType.items()) {
                long available = storage.extract(exact, Integer.MAX_VALUE, Actionable.SIMULATE, source);
                if (available > 0) {
                    if (returnKey(storage, exact, available, source, sink)) extractedAny = true;
                    else matchingOutputBlocked = true;
                    continue;
                }
                // An unavailable visible output must still be reported as BLOCKED.
            }
            // Reusing a reset counter retains every previously seen key.
            var scanBuffer = new KeyCounter();
            storage.getAvailableStacks(scanBuffer);
            for (var entry : scanBuffer) {
                var key = entry.getKey();
                long amount = entry.getLongValue();
                if (amount <= 0 || !allowedOutputs.matches(key)) continue;
                if (returnKey(storage, key, amount, source, sink)) extractedAny = true;
                else matchingOutputBlocked = true;
            }
        }
        if (extractedAny) return OutputReturnResult.EXTRACTED;
        return matchingOutputBlocked ? OutputReturnResult.BLOCKED : OutputReturnResult.EMPTY;
    }

    private static boolean returnKey(MEStorage storage, AEKey key, long available,
            IActionSource source, OutputSink sink) {
        long cap = sink.maxAccept(key, available);
        if (cap <= 0) return false;
        long taken = storage.extract(key, Math.min(cap, available), Actionable.MODULATE, source);
        if (taken <= 0) return false;
        // If capacity changed, restore the excess or retain it for the next grid tick.
        long leftover = taken - sink.accept(key, taken);
        if (leftover > 0) {
            leftover -= storage.insert(key, leftover, Actionable.MODULATE, source);
            if (leftover > 0) sink.acceptOverflow(key, leftover);
        }
        return true;
    }

    /**
     * Select the same authoritative storage view AE2 uses for pattern dispatch.
     * The fallback is deliberately lazy so blocks exposing native ME storage do
     * not also resolve or scan their item/fluid capability facades.
     */
    static List<MEStorage> preferredExtractionStorages(
            @Nullable List<MEStorage> directStorage,
            Supplier<List<MEStorage>> externalStorageFallback) {
        return directStorage != null
                ? directStorage
                : externalStorageFallback.get();
    }

    // ---- helpers ----------------------------------------------------------------

    TargetFaceCacheEntry resolveEntry(
            ServerLevel level, BlockPos pos, Direction face, BlockEntity be, long now) {
        sweepStaleEntries(now);
        var key = new TargetFaceKey(level.dimension(), pos.asLong(), face);
        var cached = targetCache.get(key);
        if (cached != null && cached.isValid(be)) {
            return cached;
        }
        var created = new TargetFaceCacheEntry(be, pos, face);
        targetCache.put(key, created);
        return created;
    }

    @Nullable
    private ICraftingMachine resolveCraftingMachine(
            ServerLevel level, BlockPos pos, Direction face, @Nullable BlockEntity be, long now) {
        if (be == null) {
            return null;
        }
        return resolveEntry(level, pos, face, be, now).craftingMachine(now);
    }

    @Nullable
    private static List<GenericStack> planScaledInputs(
            IPatternDetails pattern, KeyCounter[] inputHolder, int copies) {
        if (copies <= 0) {
            return null;
        }

        var planned = new ArrayList<GenericStack>(inputHolder.length);
        try {
            pattern.pushInputsToExternalInventory(inputHolder, (what, amount) -> {
                long scaled = Math.multiplyExact(amount, (long) copies);
                if (scaled > 0) {
                    planned.add(new GenericStack(what, scaled));
                }
            });
        } catch (ArithmeticException ignored) {
            // Scaling must be proven safe before the first external mutation.
            return null;
        }
        return planned;
    }

    private static boolean adapterAcceptsInputs(
            PatternProviderTarget target,
            List<GenericStack> plannedInputs,
            PatternInputAcceptance inputAcceptance) {
        for (var input : plannedInputs) {
            long simulated = target.insert(
                    input.what(), input.amount(), Actionable.SIMULATE);
            boolean accepted = inputAcceptance
                            == PatternInputAcceptance.VANILLA_SINGLE_COPY
                    ? simulated > 0L
                    : input.amount() > 0L && simulated >= input.amount();
            if (!accepted) {
                return false;
            }
        }
        return true;
    }

    /**
     * Periodically drop cache entries whose target block entity was removed
     * or unloaded; otherwise stale strategies (and their capability caches)
     * for dismantled machines would be retained forever.
     */
    private void sweepStaleEntries(long gameTick) {
        // gameTick may move backwards (singleton outlives world reloads); sweep immediately then.
        if (gameTick >= lastSweepTick && gameTick - lastSweepTick < SWEEP_INTERVAL_TICKS) return;
        lastSweepTick = gameTick;
        targetCache.values().removeIf(entry -> {
            var be = entry.blockEntityRef.get();
            return be == null || be.isRemoved();
        });
    }
}
