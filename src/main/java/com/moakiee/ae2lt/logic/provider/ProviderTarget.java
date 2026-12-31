package com.moakiee.ae2lt.logic.provider;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderTarget;

import com.moakiee.thunderbolt.CoreConfig;

/**
 * One provider-owned physical target.
 *
 * <p>This object owns facts about the physical machine (resolved adapters,
 * storage facades and the last accepted pattern). Dispatch policy such as
 * cooldowns, probes, penalties and fairness remains outside this class.</p>
 */
public class ProviderTarget extends TargetAddress {
    private static final int NORMAL_GROWTH_REPROBE_INTERVAL = 60;
    private static final int NORMAL_OVERFLOW_REPROBE_COOLDOWN = 60;
    private static final int SINGLE_INPUT_DIRECT_CAP = 65_536;
    private static final int MAX_HINT_JUMPS_PER_CALL = 2;

    private final ProviderTargetRuntime runtime =
            new ProviderTargetRuntime();

    // A native start occupies a lane until a later cycle. Its two baseline proofs cannot be
    // collected in the same visit as inventory refills, but still belong to this physical target.
    private final Map<IPatternDetails, StartBatchState> startBatches = new IdentityHashMap<>();

    public ProviderTarget(
            ResourceKey<Level> dimension,
            BlockPos pos,
            Direction boundFace) {
        super(dimension, pos, boundFace);
    }

    @Nullable
    public final BlockEntity resolveBlockEntity(ServerLevel level) {
        long gameTick = level.getGameTime();
        if (runtime.blockEntityTick == gameTick && runtime.blockEntityRef != null) {
            var cached = runtime.blockEntityRef.get();
            if (cached != null && !cached.isRemoved() && cached.getLevel() == level) {
                return cached;
            }
        }
        if (!dimension().equals(level.dimension()) || !level.isLoaded(pos())) {
            invalidatePhysicalState();
            return null;
        }
        var current = level.getBlockEntity(pos());
        if (current == null) {
            invalidatePhysicalState();
            return null;
        }
        if (runtime.blockEntityRef == null) {
            // A freshly reconstructed provider target may already carry
            // persisted adaptive history. Establishing its first live block
            // entity reference must not erase that history.
            invalidateResolvedPhysicalCaches();
            runtime.blockEntityRef = new WeakReference<>(current);
        } else if (runtime.blockEntityRef.get() != current) {
            invalidatePhysicalState();
            runtime.blockEntityRef = new WeakReference<>(current);
        }
        runtime.blockEntityTick = gameTick;
        return current;
    }

    @Nullable
    public final MachineAdapter resolveAdapter(ServerLevel level) {
        var blockEntity = resolveBlockEntity(level);
        if (blockEntity == null) {
            return null;
        }
        if (!runtime.adapterResolved) {
            runtime.adapter = MachineAdapterRegistry.find(level, pos());
            runtime.adapterResolved = true;
        }
        return runtime.adapter;
    }

    private AE2NativeMachineAdapter.TargetFaceCacheEntry resolveNativeEntry(
            ServerLevel level, Direction face, BlockEntity blockEntity) {
        int faceIndex = face.get3DDataValue();
        var cached = runtime.nativeEntries[faceIndex];
        if (cached != null && cached.isValid(blockEntity)) {
            return cached;
        }
        var resolved = AE2NativeMachineAdapter.INSTANCE.resolveEntry(
                level, pos(), face, blockEntity, level.getGameTime());
        runtime.nativeEntries[faceIndex] = resolved;
        return resolved;
    }

    /** Dedicated crafting machines own their entire plan, even when they also support batching. */
    @Nullable
    final PatternProviderTarget resolveOrderedStorageTarget(ServerLevel level, IActionSource source) {
        if (resolveAdapter(level) != AE2NativeMachineAdapter.INSTANCE) return null;
        var blockEntity = resolveBlockEntity(level);
        if (blockEntity == null) return null;
        var entry = resolveNativeEntry(level, boundFace(), blockEntity);
        long now = level.getGameTime();
        if (entry.craftingMachine(level, now) != null) return null;
        return entry.patternTarget(level, blockEntity, source, now);
    }

    @Nullable
    public final PatternProviderTarget resolveStorageTarget(
            ServerLevel level,
            IActionSource source) {
        return resolveStorageTarget(level, boundFace(), source);
    }

    @Nullable
    public final PatternProviderTarget resolveStorageTarget(
            ServerLevel level,
            Direction face,
            IActionSource source) {
        var blockEntity = resolveBlockEntity(level);
        if (blockEntity == null) {
            return null;
        }
        long gameTick = level.getGameTime();
        var adapter = resolveAdapter(level);
        if (adapter == AE2NativeMachineAdapter.INSTANCE) {
            return resolveNativeEntry(level, face, blockEntity)
                    .patternTarget(level, blockEntity, source, gameTick);
        }
        int faceIndex = face.get3DDataValue();
        var cached = runtime.storageTargets[faceIndex];
        if (cached != null && cached.isValid(blockEntity, gameTick)) {
            return cached.target;
        }
        var resolved = PatternProviderTarget.get(
                level, pos(), blockEntity, face, source);
        if (resolved == null) {
            runtime.storageTargets[faceIndex] = null;
        } else {
            runtime.storageTargets[faceIndex] =
                    new CachedStorageTarget(blockEntity, resolved, gameTick);
        }
        return resolved;
    }

    public final boolean isBlocked(
            ServerLevel level,
            IActionSource source,
            IPatternDetails pattern,
            boolean craftingLocked,
            boolean blockingEnabled,
            boolean samePatternMode,
            Set<AEKey> patternInputs) {
        if (craftingLocked) {
            return true;
        }
        if (!blockingEnabled) {
            return false;
        }

        var blockEntity = resolveBlockEntity(level);
        if (blockEntity == null) {
            return true;
        }
        if (samePatternMode
                && BatchBlockingPolicy.samePattern(
                        runtime.lastSuccessfulPattern, pattern)) {
            return false;
        }
        var target = resolveStorageTarget(level, source);
        if (target == null) {
            return false;
        }

        long gameTick = level.getGameTime();
        if (runtime.blockedGameTick != gameTick) {
            runtime.blockedThisTick.clear();
            runtime.blockedGameTick = gameTick;
        } else if (runtime.blockedThisTick.contains(target)) {
            return true;
        }

        boolean blocked = target.containsPatternInput(patternInputs);
        if (blocked) {
            runtime.blockedThisTick.add(target);
        }
        return blocked;
    }

    public final boolean canAccept(
            ServerLevel level, IPatternDetails pattern) {
        var resolvedAdapter = resolveAdapter(level);
        if (resolvedAdapter == null) {
            return false;
        }
        if (resolvedAdapter == AE2NativeMachineAdapter.INSTANCE) {
            var blockEntity = resolveBlockEntity(level);
            if (blockEntity == null) {
                return false;
            }
            var entry = resolveNativeEntry(level, boundFace(), blockEntity);
            var machine = entry.craftingMachine(level, level.getGameTime());
            if (machine != null && machine.acceptsPlans()) {
                return true;
            }
            return pattern.supportsPushInputsToExternalInventory();
        }
        return resolvedAdapter.canAccept(
                level, pos(), boundFace(), pattern);
    }

    public final boolean canAccept(
            ServerLevel level,
            IPatternDetails pattern,
            IActionSource source) {
        var resolvedAdapter = resolveAdapter(level);
        if (resolvedAdapter == null) {
            return false;
        }
        if (resolvedAdapter == AE2NativeMachineAdapter.INSTANCE) {
            var blockEntity = resolveBlockEntity(level);
            if (blockEntity == null) {
                return false;
            }
            var entry = resolveNativeEntry(level, boundFace(), blockEntity);
            var storageTarget = entry.patternTarget(level, blockEntity, source, level.getGameTime());
            return AE2NativeMachineAdapter.INSTANCE.canAccept(level, entry, pattern, storageTarget);
        }
        return resolvedAdapter.canAccept(
                level,
                pos(),
                boundFace(),
                pattern,
                resolveStorageTarget(level, source));
    }

    public final boolean supportsBatch(
            ServerLevel level, IPatternDetails pattern) {
        var resolvedAdapter = resolveAdapter(level);
        if (resolvedAdapter == null) {
            return false;
        }
        if (resolvedAdapter == AE2NativeMachineAdapter.INSTANCE) {
            var blockEntity = resolveBlockEntity(level);
            return blockEntity != null
                    && AE2NativeMachineAdapter.INSTANCE.supportsBatch(
                            level, resolveNativeEntry(level, boundFace(), blockEntity), pattern);
        }
        return resolvedAdapter.supportsBatch(
                level, pos(), boundFace(), pattern);
    }

    public final boolean hasUnboundedInputCapacity(ServerLevel level, KeyCounter[] inputs) {
        var adapter = resolveAdapter(level);
        if (adapter == null) {
            return false;
        }
        if (adapter == AE2NativeMachineAdapter.INSTANCE) {
            var blockEntity = resolveBlockEntity(level);
            return blockEntity != null
                    && AE2NativeMachineAdapter.INSTANCE.hasUnboundedInputCapacity(
                            level, blockEntity, resolveNativeEntry(level, boundFace(), blockEntity), inputs);
        }
        return adapter.hasUnboundedInputCapacity(level, pos(), boundFace(), inputs);
    }

    /**
     * Returns the configured per-call copy limit for this physical machine.
     * The wildcard rules are evaluated only when the target block or rule version changes.
     */
    public final long batchCopyLimit(ServerLevel level) {
        var blockEntity = resolveBlockEntity(level);
        if (blockEntity == null) {
            return Long.MAX_VALUE;
        }
        var rules = CoreConfig.batchCopyLimitRules();
        if (runtime.batchLimitRulesVersion != rules.version()) {
            var blockId = BuiltInRegistries.BLOCK.getKey(blockEntity.getBlockState().getBlock());
            runtime.batchCopyLimit = blockId != null
                    ? rules.limit(blockId.toString())
                    : Long.MAX_VALUE;
            runtime.batchLimitRulesVersion = rules.version();
        }
        return runtime.batchCopyLimit;
    }

    public final PushResult pushCopies(
            ServerLevel level,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            int copies,
            Set<AEKey> patternInputs,
            IActionSource source) {
        return pushCopies(
                level,
                pattern,
                inputs,
                copies,
                PatternInputAcceptance.COMPLETE_BATCH,
                patternInputs,
                source);
    }

    public final PushResult pushCopies(
            ServerLevel level,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            int copies,
            PatternInputAcceptance inputAcceptance,
            Set<AEKey> patternInputs,
            IActionSource source) {
        return pushCopies(
                level, pattern, inputs, null, copies, inputAcceptance, patternInputs, source);
    }

    final PushResult pushCopies(
            ServerLevel level,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            @Nullable AE2NativeMachineAdapter.PlannedInputs plannedOneCopy,
            int copies,
            PatternInputAcceptance inputAcceptance,
            Set<AEKey> patternInputs,
            IActionSource source) {
        return pushCopies(
                level,
                pattern,
                inputs,
                plannedOneCopy,
                copies,
                inputAcceptance,
                false,
                patternInputs,
                source);
    }

    final PushResult pushCopies(
            ServerLevel level,
            IPatternDetails pattern,
            KeyCounter[] inputs,
            @Nullable AE2NativeMachineAdapter.PlannedInputs plannedOneCopy,
            int copies,
            PatternInputAcceptance inputAcceptance,
            boolean allowSingleInputPartialFit,
            Set<AEKey> patternInputs,
            IActionSource source) {
        var resolvedAdapter = resolveAdapter(level);
        if (resolvedAdapter == null) {
            return PushResult.REJECTED;
        }
        if (resolvedAdapter == AE2NativeMachineAdapter.INSTANCE) {
            var blockEntity = resolveBlockEntity(level);
            if (blockEntity == null) {
                return PushResult.REJECTED;
            }
            long now = level.getGameTime();
            var entry = resolveNativeEntry(level, boundFace(), blockEntity);
            var cachedTarget = entry.patternTarget(level, blockEntity, source, now);
            return AE2NativeMachineAdapter.INSTANCE.pushCopies(
                    level,
                    pos(),
                    boundFace(),
                    blockEntity,
                    entry,
                    pattern,
                    inputs,
                    plannedOneCopy,
                    copies,
                    inputAcceptance,
                    allowSingleInputPartialFit,
                    false,
                    patternInputs,
                    source,
                    cachedTarget,
                    now);
        }
        return resolvedAdapter.pushCopies(
                level,
                pos(),
                boundFace(),
                pattern,
                inputs,
                copies,
                inputAcceptance,
                false,
                patternInputs,
                source,
                resolveStorageTarget(level, source));
    }

    /**
     * Fused single-target push for native AE2 external-inventory targets with a single-input
     * pattern. Resolves {@link BlockEntity}, {@link AE2NativeMachineAdapter.TargetFaceCacheEntry},
     * {@code craftingMachine}, {@code patternTarget}, and {@code batchCopyLimit} exactly once
     * without allocating per-call lambdas. Returns {@code null} when the target needs the general
     * multi-adapter / multi-input / crafting-machine path.
     */
    @Nullable
    final PushResult tryPushSingleInputNativeFused(
            ServerLevel level,
            IPatternDetails pattern,
            KeyCounter[] oneCopyTemplate,
            AE2NativeMachineAdapter.PlannedInputs plannedOneCopy,
            long maxCopies,
            IActionSource source,
            long now) {
        if (maxCopies <= 0L || plannedOneCopy.keys().length != 1) {
            return null;
        }
        var blockEntity = resolveBlockEntity(level);
        if (blockEntity == null) {
            return PushResult.REJECTED;
        }
        var adapter = resolveAdapter(level);
        if (adapter != AE2NativeMachineAdapter.INSTANCE) {
            return null;
        }
        var entry = resolveNativeEntry(level, boundFace(), blockEntity);
        if (entry.craftingMachine(level, now) != null) {
            return null;
        }
        var storageTarget = entry.patternTarget(level, blockEntity, source, now);
        if (storageTarget == null) {
            return PushResult.REJECTED;
        }
        long copyLimit = batchCopyLimit(level);
        long capped = Math.min(maxCopies, copyLimit);
        boolean unbounded = AE2NativeMachineAdapter.INSTANCE.hasUnboundedInputCapacity(
                level, blockEntity, entry, oneCopyTemplate);
        int requested = (int) Math.min(capped, unbounded ? Integer.MAX_VALUE : SINGLE_INPUT_DIRECT_CAP);
        var result = AE2NativeMachineAdapter.pushPlannedCopies(
                storageTarget,
                plannedOneCopy,
                requested,
                PatternInputAcceptance.COMPLETE_BATCH,
                !unbounded);
        // All-or-nothing container (maxFitHint < 0 with 0 accepted): fall back to general halving loop.
        if (result.acceptedCopies() <= 0 && result.maxFitHint() < 0 && requested > 1) {
            return null;
        }
        return result;
    }

    public final void markPatternDispatched(
            ServerLevel level, IPatternDetails pattern) {
        if (resolveBlockEntity(level) != null) {
            runtime.lastSuccessfulPattern = pattern;
        }
    }

    public final void setDirectionalOverflow(RoutedPatternOverflow overflow) {
        runtime.directionalOverflow = overflow.isEmpty() ? null : overflow;
    }

    @Nullable
    public final RoutedPatternOverflow directionalOverflow() {
        return runtime.directionalOverflow;
    }

    public final void clearDirectionalOverflow() {
        runtime.directionalOverflow = null;
    }

    @Nullable
    protected final WirelessOverflowQueue.Bucket wirelessOverflow() {
        return runtime.wirelessOverflow;
    }

    protected final void setWirelessOverflow(
            @Nullable WirelessOverflowQueue.Bucket overflow) {
        runtime.wirelessOverflow = overflow;
    }

    /**
     * Executes the provider's bounded batch ramp for this physical target.
     * Each canonical pattern remembers its last non-tail chunk that was
     * inserted in full without overflow. A later call starts from that chunk,
     * repeats it once, and then doubles ({@code H, H, 2H, 4H, ...}). A clean
     * rejection of the initial chunk halves the candidate until one succeeds;
     * that first recovery success ends the current call.
     *
     * <p>Dispatch decides the target allowance; the target owns this physical
     * acceptance history and how that allowance is attempted.</p>
     */
    public final BatchDispatchResult pushPattern(
            IPatternDetails pattern,
            long maxCopies,
            boolean batchSupported,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        return pushPattern(pattern, maxCopies, batchSupported, false, blocked, pushChunk);
    }

    public final BatchDispatchResult pushPattern(
            IPatternDetails pattern,
            long maxCopies,
            boolean batchSupported,
            boolean unboundedInputs,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        return pushPattern(
                pattern,
                maxCopies,
                Long.MIN_VALUE,
                batchSupported,
                unboundedInputs,
                false,
                blocked,
                pushChunk);
    }

    public final BatchDispatchResult pushPattern(
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean batchSupported,
            boolean unboundedInputs,
            boolean singleInputDirect,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        if (maxCopies <= 0L) {
            return BatchDispatchResult.EMPTY;
        }
        if (!batchSupported) {
            if (blocked.getAsBoolean()) {
                return BatchDispatchResult.EMPTY;
            }
            var single = pushChunk.apply(1);
            return new BatchDispatchResult(
                    single.ownedCopies(), single.globalAbort(), single.partialUnderOneCopy());
        }

        if (unboundedInputs) {
            if (blocked.getAsBoolean()) {
                return BatchDispatchResult.EMPTY;
            }
            var chunk = pushChunk.apply((int) Math.min(maxCopies, Integer.MAX_VALUE));
            return new BatchDispatchResult(
                    chunk.ownedCopies(), chunk.globalAbort(), chunk.partialUnderOneCopy());
        }

        var state = runtime.normalBatches.computeIfAbsent(
                pattern, ignored -> new NormalBatchState());
        long now = gameTick != Long.MIN_VALUE ? gameTick : ++state.syntheticCallClock;

        int fallbackStartChunk = 0;
        if (singleInputDirect) {
            long directOwned = 0L;
            boolean fallbackAllOrNothing = false;
            while (directOwned < maxCopies) {
                if (blocked.getAsBoolean()) {
                    return new BatchDispatchResult(directOwned, false, false);
                }
                long remaining = maxCopies - directOwned;
                int cappedCopies = (int) Math.min(remaining, SINGLE_INPUT_DIRECT_CAP);
                var chunk = pushChunk.apply(cappedCopies);
                if (chunk.globalAbort()) {
                    directOwned += chunk.ownedCopies();
                    if (chunk.ownedCopies() > 0L && !chunk.fullyInserted()) {
                        clampNormalStateAfterOverflow(pattern, state, now);
                    }
                    return new BatchDispatchResult(directOwned, true, false);
                }
                if (chunk.ownedCopies() <= 0L) {
                    int hint = chunk.maxFitHint();
                    if (hint == 0) {
                        return new BatchDispatchResult(
                                directOwned,
                                false,
                                directOwned == 0L && chunk.partialUnderOneCopy());
                    }
                    if (hint > 0 && hint < cappedCopies) {
                        var retry = pushChunk.apply(hint);
                        if (retry.globalAbort()) {
                            directOwned += retry.ownedCopies();
                            if (retry.ownedCopies() > 0L && !retry.fullyInserted()) {
                                clampNormalStateAfterOverflow(pattern, state, now);
                            }
                            return new BatchDispatchResult(directOwned, true, false);
                        }
                        if (retry.ownedCopies() > 0L) {
                            directOwned += retry.ownedCopies();
                            if (!retry.fullyInserted()) {
                                clampNormalStateAfterOverflow(pattern, state, now);
                            }
                        }
                        return new BatchDispatchResult(
                                directOwned,
                                false,
                                directOwned == 0L && retry.partialUnderOneCopy());
                    }
                    if (cappedCopies > 1 && directOwned == 0L) {
                        fallbackAllOrNothing = true;
                        fallbackStartChunk = Math.max(1, cappedCopies / 2);
                        break;
                    }
                    return new BatchDispatchResult(directOwned, false, false);
                }
                directOwned += chunk.ownedCopies();
                if (!chunk.fullyInserted()) {
                    clampNormalStateAfterOverflow(pattern, state, now);
                    return new BatchDispatchResult(directOwned, false, false);
                }
                if (chunk.ownedCopies() < cappedCopies) {
                    return new BatchDispatchResult(directOwned, false, false);
                }
            }
            if (!fallbackAllOrNothing) {
                return new BatchDispatchResult(directOwned, false, false);
            }
        }

        int rememberedChunk = state.rememberedChunk;
        int nextChunk = fallbackStartChunk > 0 ? fallbackStartChunk : rememberedChunk;
        boolean growthSuppressed = fallbackStartChunk == 0 && state.isGrowthSuppressed(now);
        long ownedCopies = 0L;
        boolean fullChunkAccepted = false;
        boolean backingOff = fallbackStartChunk > 0;
        boolean hintJumping = false;
        int hintJumps = 0;

        while (ownedCopies < maxCopies) {
            if (blocked.getAsBoolean()) {
                break;
            }

            long remaining = maxCopies - ownedCopies;
            int chunkCopies = (int) Math.min(
                    Math.min((long) nextChunk, remaining),
                    Integer.MAX_VALUE);
            boolean requestLimited = chunkCopies < nextChunk;
            var chunk = pushChunk.apply(chunkCopies);
            if (chunk.globalAbort()) {
                ownedCopies += chunk.ownedCopies();
                if (chunk.ownedCopies() > 0L && !chunk.fullyInserted()) {
                    clampNormalStateAfterOverflow(pattern, state, now);
                }
                return new BatchDispatchResult(ownedCopies, true, false);
            }
            if (chunk.ownedCopies() <= 0L) {
                int hint = chunk.maxFitHint();
                if (hint == 0) {
                    if (fullChunkAccepted) {
                        if (!backingOff && ownedCopies > state.rememberedChunk) {
                            rememberBatchChunk(
                                    pattern, (int) Math.min(ownedCopies, Integer.MAX_VALUE));
                            state.clearGrowthCap();
                        } else {
                            state.capGrowth(now, NORMAL_GROWTH_REPROBE_INTERVAL);
                        }
                    }
                    return new BatchDispatchResult(
                            ownedCopies,
                            false,
                            ownedCopies == 0L && chunk.partialUnderOneCopy());
                }
                if (hint > 0 && hint < chunkCopies && hintJumps < MAX_HINT_JUMPS_PER_CALL) {
                    hintJumps++;
                    nextChunk = hint;
                    hintJumping = true;
                    continue;
                }
                if (!fullChunkAccepted) {
                    if (chunkCopies <= 1) {
                        rememberBatchChunk(pattern, 1);
                        break;
                    }
                    nextChunk = Math.max(1, chunkCopies / 2);
                    rememberBatchChunk(pattern, nextChunk);
                    backingOff = true;
                    hintJumping = false;
                    continue;
                }
                break;
            }

            ownedCopies += chunk.ownedCopies();
            if (chunk.ownedCopies() != chunkCopies
                    || !chunk.fullyInserted()) {
                clampNormalStateAfterOverflow(pattern, state, now);
                break;
            }

            fullChunkAccepted = true;
            if (hintJumping) {
                if (ownedCopies > state.rememberedChunk) {
                    rememberBatchChunk(
                            pattern, (int) Math.min(ownedCopies, Integer.MAX_VALUE));
                    state.clearGrowthCap();
                } else if (ownedCopies == chunkCopies) {
                    rememberBatchChunk(pattern, chunkCopies);
                    state.clearGrowthCap();
                }
                break;
            }
            if (!requestLimited) {
                if (chunkCopies > state.rememberedChunk || backingOff) {
                    rememberBatchChunk(pattern, chunkCopies);
                    state.clearGrowthCap();
                }
            }
            if (backingOff) {
                break;
            }
            if (growthSuppressed && !requestLimited && chunkCopies == state.rememberedChunk) {
                break;
            }
            if (chunkCopies == Integer.MAX_VALUE) {
                break;
            }
            nextChunk = (int) Math.min(ownedCopies, Integer.MAX_VALUE);
        }
        return new BatchDispatchResult(ownedCopies, false, false);
    }

    private void clampNormalStateAfterOverflow(
            IPatternDetails pattern, NormalBatchState state, long now) {
        rememberBatchChunk(pattern, 1);
        state.capGrowth(now, NORMAL_OVERFLOW_REPROBE_COOLDOWN);
    }

    private void rememberBatchChunk(
            IPatternDetails pattern, int chunkCopies) {
        int sanitized = Math.max(1, chunkCopies);
        var state = runtime.normalBatches.computeIfAbsent(
                pattern, ignored -> new NormalBatchState());
        if (!state.persisted || state.rememberedChunk != sanitized) {
            state.rememberedChunk = sanitized;
            state.persisted = true;
            runtime.batchHistoryDirty = true;
        }
    }

    /** Read-only bound for one native start; preparation must precede CPU bulk extraction. */
    public final int startBatchOffer(IPatternDetails pattern, long maxCopies) {
        if (maxCopies <= 0L) return 0;
        var state = startBatches.get(pattern);
        int candidate = state == null ? 1 : state.next;
        return (int) Math.min(Math.min(maxCopies, candidate), Integer.MAX_VALUE);
    }

    /**
     * One transaction for machines that become busy immediately after a successful start.
     * Baseline proofs survive busy cycles; a tail never replaces the larger pending probe.
     * A clean capacity rejection changes the next visit, never retries this prepared input slice.
     */
    public final BatchDispatchResult pushStartPattern(IPatternDetails pattern, long maxCopies,
            BooleanSupplier blocked, IntFunction<BatchChunk> pushChunk) {
        if (maxCopies <= 0L || blocked.getAsBoolean()) return BatchDispatchResult.EMPTY;
        var state = startBatches.computeIfAbsent(pattern, ignored -> new StartBatchState());
        int offered = startBatchOffer(pattern, maxCopies);
        var chunk = pushChunk.apply(offered);
        if (chunk.globalAbort()) return new BatchDispatchResult(chunk.ownedCopies(), true);
        if (chunk.ownedCopies() <= 0L) {
            if (!blocked.getAsBoolean() && offered == state.next) {
                state.next = state.proven > 0 && offered > state.proven
                        ? state.proven : Math.max(1, offered / 2);
                state.baselines = 0;
            }
            return BatchDispatchResult.EMPTY;
        }
        if (chunk.ownedCopies() == offered && chunk.fullyInserted() && offered == state.next) {
            state.proven = Math.max(state.proven, offered);
            rememberBatchChunk(pattern, offered);
            if (++state.baselines >= 2 || offered > 1 && state.growing) {
                state.next = (int) Math.min(Integer.MAX_VALUE, 2L * offered);
                state.baselines = 0;
                state.growing = true;
            }
        }
        return new BatchDispatchResult(chunk.ownedCopies(), false);
    }

    private static final class StartBatchState {
        int next = 1, proven, baselines;
        boolean growing;
    }

    /**
     * Attempts one regular refill chunk, or a complete same-tick growth ramp.
     * Growth physically dispatches {@code H, H, 2H, 4H, 8H, ...} in this
     * visit; proofs from earlier ticks never satisfy either of the two prefix
     * chunks, while later growth levels do not need to be repeated.
     */
    public final BatchStepResult pushPatternStep(
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean batchSupported,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        return pushPatternStep(
                pattern,
                maxCopies,
                gameTick,
                batchSupported,
                false,
                blocked,
                pushChunk);
    }

    /**
     * Executes one wireless batch step. An exploratory cadence probe is sent
     * one tick before the learned refill interval; its rejection describes
     * timing, not a reduction in the target's proven chunk capacity.
     */
    public final BatchStepResult pushPatternStep(
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean batchSupported,
            boolean preserveBatchHistoryOnRejection,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        return pushPatternStep(pattern, maxCopies, gameTick, batchSupported,
                preserveBatchHistoryOnRejection, false, blocked, pushChunk);
    }

    public final BatchStepResult pushPatternStep(
            IPatternDetails pattern,
            long maxCopies,
            long gameTick,
            boolean batchSupported,
            boolean preserveBatchHistoryOnRejection,
            boolean unboundedInputs,
            BooleanSupplier blocked,
            IntFunction<BatchChunk> pushChunk) {
        var pendingState = runtime.batchSteps.get(pattern);
        boolean preferSegmentedReservoirRefill =
                pendingState != null && pendingState.takeSegmentedRefillPreference();
        if (maxCopies <= 0L || blocked.getAsBoolean()) {
            return BatchStepResult.EMPTY;
        }
        if (!batchSupported) {
            var single = pushChunk.apply(1);
            return BatchStepResult.from(single, 1, false);
        }

        if (unboundedInputs) {
            int copies = (int) Math.min(maxCopies, Integer.MAX_VALUE);
            return BatchStepResult.from(pushChunk.apply(copies), copies, maxCopies > copies);
        }

        var state = runtime.batchSteps.computeIfAbsent(pattern, ignored -> new WirelessBatchStep());
        // The tick is persisted too. Only a second attempt on a clean target needs a
        // full snapshot comparison to decide whether there is anything new to save.
        var previous = !runtime.batchHistoryDirty && state.attemptedAt(gameTick) ? state.snapshot() : null;
        var result = state.push(maxCopies, gameTick, preserveBatchHistoryOnRejection,
                preferSegmentedReservoirRefill, blocked, pushChunk);
        if (previous == null || !previous.equals(state.snapshot())) {
            runtime.batchHistoryDirty = true;
        }
        return result;
    }

    /** Polling a candidate must not create a persistable target/pattern pair. */
    @Nullable
    private WirelessBatchStep activeStep(IPatternDetails pattern, long gameTick) {
        var state = runtime.batchSteps.get(pattern);
        if (state != null) {
            runtime.batchHistoryDirty |= state.expireIfIdle(gameTick, true);
        }
        return state;
    }

    /** Aggregate H,H,tail capacity; replay only as segmented insertions. */
    final int reservoirRefillCapacity(IPatternDetails pattern, long gameTick) {
        var state = activeStep(pattern, gameTick);
        return state == null ? 0 : state.refillCapacity();
    }

    final void preferSegmentedReservoirRefill(IPatternDetails pattern, boolean prefer) {
        var state = runtime.batchSteps.get(pattern);
        if (state != null) state.preferSegmentedRefill(prefer);
    }

    /** Returns the next physical chunk without advancing its adaptive state. */
    final int batchStepCandidate(IPatternDetails pattern, long maxCopies, long gameTick) {
        if (maxCopies <= 0L) return 0;
        var state = activeStep(pattern, gameTick);
        return state == null ? 1 : state.candidate(maxCopies);
    }

    /** A steady-state refill must never use the next unproven growth level. */
    final int batchStepProvenChunk(IPatternDetails pattern, long maxCopies, long gameTick) {
        if (maxCopies <= 0L) return 0;
        var state = activeStep(pattern, gameTick);
        return state == null ? 1 : state.proven(maxCopies);
    }

    final boolean hasReservoirBatchState(IPatternDetails pattern, long gameTick) {
        var state = activeStep(pattern, gameTick);
        return state != null && state.hasReservoir();
    }

    final void reopenReservoirTailAudit(IPatternDetails pattern, long gameTick) {
        var state = activeStep(pattern, gameTick);
        if (state != null) runtime.batchHistoryDirty |= state.reopenTailAudit();
    }

    /** The caller supplies an equal-share upper bound on the complete same-tick ramp. */
    final long batchStepRampAllowance(IPatternDetails pattern, long maxCopies, long gameTick) {
        if (maxCopies <= 0L) return 0L;
        var state = activeStep(pattern, gameTick);
        return state == null ? maxCopies : state.rampAllowance(maxCopies);
    }

    public record BatchDispatchResult(
            long ownedCopies, boolean globalAbort, boolean partialUnderOneCopy) {
        private static final BatchDispatchResult EMPTY =
                new BatchDispatchResult(0L, false, false);

        public BatchDispatchResult(long ownedCopies, boolean globalAbort) {
            this(ownedCopies, globalAbort, false);
        }
    }

    public record BatchStepResult(
            long ownedCopies,
            int attemptedCopies,
            boolean fullyInserted,
            boolean globalAbort,
            boolean requestLimited,
            BaselineStatus baselineStatus,
            boolean partialUnderOneCopy) {
        public BatchStepResult(long ownedCopies, int attemptedCopies, boolean fullyInserted,
                boolean globalAbort, boolean requestLimited, BaselineStatus baselineStatus) {
            this(ownedCopies, attemptedCopies, fullyInserted, globalAbort, requestLimited, baselineStatus, false);
        }

        private static final BatchStepResult EMPTY =
                new BatchStepResult(
                        0L, 0, false, false, false, BaselineStatus.NONE);

        static BatchStepResult from(
                BatchChunk chunk,
                int attemptedCopies,
                boolean requestLimited) {
            return from(
                    chunk,
                    attemptedCopies,
                    requestLimited,
                    BaselineStatus.NONE);
        }

        private static BatchStepResult from(
                BatchChunk chunk,
                int attemptedCopies,
                boolean requestLimited,
                BaselineStatus baselineStatus) {
            return new BatchStepResult(
                    chunk.ownedCopies(),
                    attemptedCopies,
                    chunk.fullyInserted(),
                    chunk.globalAbort(),
                    requestLimited,
                    baselineStatus,
                    chunk.partialUnderOneCopy());
        }

        public boolean acceptedFullChunk() {
            return ownedCopies == attemptedCopies && fullyInserted;
        }
    }

    public enum BaselineStatus {
        NONE,
        PREFIX_COMPLETE,
        RESERVOIR_PREFIX_COMPLETE,
        COMPLETE,
        GROWTH_COMPLETE
    }

    public record BatchChunk(
            long ownedCopies,
            boolean fullyInserted,
            boolean globalAbort,
            int maxFitHint,
            boolean partialUnderOneCopy) {
        public static final int UNKNOWN_HINT = PushResult.UNKNOWN_HINT;
        public static final BatchChunk REJECTED =
                new BatchChunk(0L, false, false, UNKNOWN_HINT, false);
        public static final BatchChunk FULL =
                new BatchChunk(0L, false, false, 0, false);
        public static final BatchChunk PARTIAL_UNDER_ONE_COPY =
                new BatchChunk(0L, false, false, 0, true);
        public static final BatchChunk GLOBAL_ABORT =
                new BatchChunk(0L, false, true, UNKNOWN_HINT, false);

        public BatchChunk(long ownedCopies, boolean fullyInserted, boolean globalAbort) {
            this(ownedCopies, fullyInserted, globalAbort, UNKNOWN_HINT, false);
        }

        public static BatchChunk rejected(int maxFitHint, boolean partialUnderOneCopy) {
            if (partialUnderOneCopy) {
                return PARTIAL_UNDER_ONE_COPY;
            }
            if (maxFitHint == 0) {
                return FULL;
            }
            if (maxFitHint < 0) {
                return REJECTED;
            }
            return new BatchChunk(0L, false, false, maxFitHint, false);
        }

        public static BatchChunk fromPushResult(
                int requestedCopies, PushResult result, boolean allowPartialFit) {
            long ownedCopies = Math.min(requestedCopies, Math.max(0, result.acceptedCopies()));
            if (ownedCopies <= 0L) {
                return rejected(result.maxFitHint(), result.partialUnderOneCopy());
            }
            boolean fullyInserted = allowPartialFit
                    ? result.overflow().isEmpty()
                    : ownedCopies == requestedCopies && result.overflow().isEmpty();
            return new BatchChunk(ownedCopies, fullyInserted, false, UNKNOWN_HINT, false);
        }
    }

    public final boolean isAlive(ServerLevel level) {
        return resolveBlockEntity(level) != null;
    }

    public final OutputReturnResult returnOutputs(
            ServerLevel level,
            AllowedOutputFilter allowedOutputs,
            IActionSource source,
            MachineAdapter.OutputSink sink) {
        return returnOutputs(level, allowedOutputs, source, sink, true);
    }

    public final OutputReturnResult returnOutputs(
            ServerLevel level, AllowedOutputFilter allowedOutputs, IActionSource source,
            MachineAdapter.OutputSink sink, boolean machineAdaptationEnabled) {
        var resolvedAdapter = resolveAdapter(level);
        if (resolvedAdapter == null) {
            return OutputReturnResult.UNAVAILABLE;
        }
        if (resolvedAdapter == AE2NativeMachineAdapter.INSTANCE) {
            var blockEntity = resolveBlockEntity(level);
            if (blockEntity == null) {
                return OutputReturnResult.UNAVAILABLE;
            }
            long now = level.getGameTime();
            var entry = resolveNativeEntry(level, boundFace(), blockEntity);
            return AE2NativeMachineAdapter.INSTANCE.extractOutputs(
                    level, blockEntity, entry, allowedOutputs, source, sink, machineAdaptationEnabled, now);
        }
        return resolvedAdapter.extractOutputs(
                level,
                pos(),
                boundFace(),
                allowedOutputs,
                source,
                sink,
                machineAdaptationEnabled);
    }

    /**
     * Claims this target's output-return scan for the current server tick.
     * Periodic and pre-dispatch paths share the same claim, so a target can be
     * considered by several patterns without enumerating its inventory twice.
     */
    public final boolean claimOutputReturnScan(long gameTick) {
        if (runtime.lastOutputReturnScanTick == gameTick) {
            return false;
        }
        runtime.lastOutputReturnScanTick = gameTick;
        return true;
    }

    public final boolean flushOverflow(
            ServerLevel level,
            List<GenericStack> overflow,
            IActionSource source) {
        var resolvedAdapter = resolveAdapter(level);
        return resolvedAdapter != null && resolvedAdapter.flushOverflow(
                level,
                pos(),
                boundFace(),
                overflow,
                source,
                resolveStorageTarget(level, source));
    }

    public final void clearRuntimeState() {
        invalidatePhysicalState();
    }

    final void clearBatchHistory() {
        if (!runtime.normalBatches.isEmpty()
                || !runtime.batchSteps.isEmpty()) {
            runtime.batchHistoryDirty = true;
        }
        runtime.normalBatches.clear();
        runtime.batchSteps.clear();
        startBatches.clear();
    }

    final void clearBatchHistory(IPatternDetails pattern) {
        boolean removed = runtime.normalBatches.remove(pattern) != null;
        removed |= runtime.batchSteps.remove(pattern) != null;
        runtime.batchHistoryDirty |= removed;
        startBatches.remove(pattern);
    }

    final void forEachBatchHistoryPattern(java.util.function.Consumer<IPatternDetails> consumer) {
        runtime.normalBatches.keySet().forEach(consumer);
        runtime.batchSteps.keySet().forEach(consumer);
    }

    final Map<IPatternDetails, AdaptiveBatchSnapshot>
            adaptiveBatchSnapshots() {
        if (runtime.normalBatches.isEmpty() && runtime.batchSteps.isEmpty()) return Collections.emptyMap();
        var result = new IdentityHashMap<
                IPatternDetails, AdaptiveBatchSnapshot>();
        runtime.normalBatches.forEach((pattern, state) -> {
            if (state.persisted) {
                result.put(pattern, new AdaptiveBatchSnapshot(state.rememberedChunk, null));
            }
        });
        runtime.batchSteps.forEach((pattern, state) -> result.merge(
                pattern,
                new AdaptiveBatchSnapshot(0, state.snapshot()),
                (left, right) -> new AdaptiveBatchSnapshot(
                        left.rememberedChunk(),
                        right.step())));
        return result;
    }

    final void restoreAdaptiveBatchSnapshot(
            IPatternDetails pattern,
            AdaptiveBatchSnapshot snapshot) {
        if (pattern == null || snapshot == null
                || !snapshot.isValid()) {
            return;
        }
        if (snapshot.rememberedChunk() > 0) {
            var state = new NormalBatchState();
            state.rememberedChunk = snapshot.rememberedChunk();
            state.persisted = true;
            runtime.normalBatches.put(pattern, state);
        }
        if (snapshot.step() != null) {
            runtime.batchSteps.put(
                    pattern, new WirelessBatchStep(snapshot.step()));
        }
        runtime.batchHistoryDirty = false;
    }

    final boolean consumeAdaptiveBatchHistoryDirty() {
        boolean dirty = runtime.batchHistoryDirty;
        runtime.batchHistoryDirty = false;
        return dirty;
    }

    record AdaptiveBatchSnapshot(
            int rememberedChunk,
            @Nullable BatchStepSnapshot step) {
        boolean isValid() {
            return rememberedChunk >= 0
                    && (rememberedChunk > 0 || step != null)
                    && (step == null || step.isValid());
        }
    }

    record BatchStepSnapshot(
            int nextChunk,
            int provenChunk,
            int provenSuccesses,
            boolean repeatCurrent,
            boolean growthCapped,
            boolean backingOff,
            long lastSuccessfulTick,
            long lastAttemptTick,
            boolean reservoirMode,
            int reservoirTailLower,
            int reservoirTailUpperExclusive,
            boolean reservoirTailSuppressed,
            long lastReservoirTailAttemptTick) {
        boolean isValid() {
            return nextChunk > 0
                    && provenChunk >= 0
                    && provenSuccesses >= 0
                    && (provenChunk > 0
                            || nextChunk == 1 && !backingOff)
                    && reservoirTailLower >= 0
                    && reservoirTailUpperExclusive >= 0
                    && (!reservoirMode || provenChunk > 0
                            && !backingOff
                            && reservoirTailUpperExclusive > reservoirTailLower);
        }

    }

    private void invalidatePhysicalState() {
        invalidateResolvedPhysicalCaches();
        clearBatchHistory();
    }

    private void invalidateResolvedPhysicalCaches() {
        runtime.blockEntityRef = null;
        runtime.blockEntityTick = Long.MIN_VALUE;
        runtime.adapter = null;
        runtime.adapterResolved = false;
        Arrays.fill(runtime.storageTargets, null);
        Arrays.fill(runtime.nativeEntries, null);
        runtime.blockedThisTick.clear();
        runtime.blockedGameTick = Long.MIN_VALUE;
        runtime.lastOutputReturnScanTick = Long.MIN_VALUE;
        runtime.lastSuccessfulPattern = null;
        runtime.batchLimitRulesVersion = Long.MIN_VALUE;
        runtime.batchCopyLimit = Long.MAX_VALUE;
    }

    /** Mutable state with the same lifetime as this physical target object. */
    private static final class ProviderTargetRuntime {
        @Nullable
        private WeakReference<BlockEntity> blockEntityRef;
        private long blockEntityTick = Long.MIN_VALUE;
        @Nullable
        private MachineAdapter adapter;
        private boolean adapterResolved;
        private final CachedStorageTarget[] storageTargets =
                new CachedStorageTarget[Direction.values().length];
        private final AE2NativeMachineAdapter.TargetFaceCacheEntry[] nativeEntries =
                new AE2NativeMachineAdapter.TargetFaceCacheEntry[Direction.values().length];
        private final Set<PatternProviderTarget> blockedThisTick =
                Collections.newSetFromMap(new IdentityHashMap<>());
        private long blockedGameTick = Long.MIN_VALUE;
        private long lastOutputReturnScanTick = Long.MIN_VALUE;
        private final IdentityHashMap<IPatternDetails, NormalBatchState> normalBatches =
                new IdentityHashMap<>();
        private final IdentityHashMap<IPatternDetails, WirelessBatchStep> batchSteps =
                new IdentityHashMap<>();
        private boolean batchHistoryDirty;
        private long batchLimitRulesVersion = Long.MIN_VALUE;
        private long batchCopyLimit = Long.MAX_VALUE;
        @Nullable
        private IPatternDetails lastSuccessfulPattern;
        @Nullable
        private RoutedPatternOverflow directionalOverflow;
        @Nullable
        private WirelessOverflowQueue.Bucket wirelessOverflow;
    }

    private static final class NormalBatchState {
        private int rememberedChunk = 1;
        private boolean persisted;
        private boolean growthCapped;
        private long lastGrowthCapTick = Long.MIN_VALUE;
        private long nextGrowthProbeTick = Long.MIN_VALUE;
        private long syntheticCallClock;

        private boolean isGrowthSuppressed(long now) {
            return growthCapped
                    && lastGrowthCapTick != Long.MIN_VALUE
                    && now >= lastGrowthCapTick
                    && now < nextGrowthProbeTick;
        }

        private void capGrowth(long now, int cooldownTicks) {
            growthCapped = true;
            lastGrowthCapTick = now;
            nextGrowthProbeTick = now + cooldownTicks;
        }

        private void clearGrowthCap() {
            growthCapped = false;
            lastGrowthCapTick = Long.MIN_VALUE;
            nextGrowthProbeTick = Long.MIN_VALUE;
        }
    }

    private static final class CachedStorageTarget {
        private final WeakReference<BlockEntity> blockEntity;
        private final PatternProviderTarget target;
        private long refreshTick;

        private CachedStorageTarget(
                BlockEntity blockEntity,
                PatternProviderTarget target,
                long createdTick) {
            this.blockEntity = new WeakReference<>(blockEntity);
            this.target = target;
            this.refreshTick = ProviderCacheRefresh.next(blockEntity.getBlockPos(), createdTick);
        }

        private boolean isValid(BlockEntity current, long gameTick) {
            if (blockEntity.get() != current) {
                return false;
            }
            long reuseUntil = ProviderCacheRefresh.reuseUntilOrRefreshNow(
                    current.getBlockPos(), gameTick, refreshTick);
            if (reuseUntil != 0L) {
                refreshTick = reuseUntil;
                return true;
            }
            return false;
        }
    }
}
