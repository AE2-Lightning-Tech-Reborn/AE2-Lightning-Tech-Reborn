package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

import appeng.api.config.LockCraftingMode;
import appeng.api.config.Settings;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogic;

import com.moakiee.ae2lt.crafting.runtime.ExecuteLoopPattern;
import com.moakiee.ae2lt.logic.compat.AdvancedAECompat;
import com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor;
import com.moakiee.ae2lt.overload.runtime.pattern.OverloadedProviderOnlyPatternDetails;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.thunderbolt.core.crafting.support.CraftingPatternDelegates;

/**
 * Tianshu-scoped adaptive batch execution engine for vanilla {@link PatternProviderLogic}.
 *
 * <p>Never registered into Thunderbolt's global {@code BatchProviderAdapters}. Only invoked
 * through Tianshu's local composite adapter when the controller's adaptive-batch toggle is ON.</p>
 *
 * <p>Reuses Phase-1 {@link ProviderTarget} probing ({@code maxFitHint}, single-input direct push,
 * full-target history preservation, steady-state growth suppression, partial-overflow hard clamp
 * to 1, and {@code partialUnderOneCopy} single-copy vanilla fallback).</p>
 */
public final class NormalProviderAdaptiveBatchEngine {
    public interface EndpointHost {
        IBatchCraftingProvider ae2lt$batchEndpoint(NormalProviderAdaptiveBatchEngine engine);
    }

    public static IBatchCraftingProvider createEndpoint(PatternProviderLogic logic) {
        return new NormalProviderBatchEndpoint(new NormalProviderAdaptiveState(logic));
    }

    /**
     * Checks whether {@code provider} is an exact vanilla {@link PatternProviderLogic} eligible
     * for Tianshu-local adaptive batching. Unknown subclasses overriding {@code pushPattern} and
     * {@link OverloadedPatternProviderLogic} are strictly excluded.
     */
    public static boolean isEligibleProviderClass(@Nullable ICraftingProvider provider) {
        if (provider == null) {
            return false;
        }
        if (provider instanceof OverloadedPatternProviderLogic) {
            return false;
        }
        return provider.getClass() == PatternProviderLogic.class
                && provider instanceof PatternProviderLogicAccessor
                && provider instanceof EndpointHost;
    }

    /**
     * Checks whether {@code details} is an external-inventory processing pattern safe for
     * adaptive multi-copy batching.
     */
    public static boolean isEligiblePattern(@Nullable IPatternDetails details) {
        if (details == null || !details.supportsPushInputsToExternalInventory()) {
            return false;
        }
        if (AdvancedAECompat.isDirectional(details)) {
            return false;
        }
        var unwrapped = CraftingPatternDelegates.forProviderLookup(details);
        if (unwrapped instanceof OverloadedProviderOnlyPatternDetails) {
            return false;
        }
        return !(details instanceof ExecuteLoopPattern);
    }

    /**
     * Checks dynamic runtime settings that must force fallback to vanilla single-copy dispatch.
     * When {@code LockCraftingMode != NONE} or {@code BlockingMode == true}, returning {@code false}
     * causes adaptation to return {@code null} so the CPU transparently uses vanilla {@code pushPattern}.
     */
    public static boolean allowsAdaptiveBatchSettings(PatternProviderLogic logic) {
        if (logic.isBlocking()) {
            return false;
        }
        var config = logic.getConfigManager();
        if (config != null && config.getSetting(Settings.LOCK_CRAFTING_MODE) != LockCraftingMode.NONE) {
            return false;
        }
        return logic.getCraftingLockedReason() == LockCraftingMode.NONE;
    }

    /**
     * Adapts an eligible vanilla {@link PatternProviderLogic} into a Tianshu-local
     * {@link IBatchCraftingProvider} endpoint, or returns {@code null} to fall back cleanly to
     * single-copy dispatch.
     */
    @Nullable
    public IBatchCraftingProvider adapt(
            ICraftingProvider provider, @Nullable IPatternDetails details) {
        if (!isEligibleProviderClass(provider) || !isEligiblePattern(details)) {
            return null;
        }
        var logic = (PatternProviderLogic) provider;
        if (!allowsAdaptiveBatchSettings(logic)) {
            return null;
        }
        var accessor = (PatternProviderLogicAccessor) logic;
        var host = accessor.getHost();
        if (host == null) {
            return null;
        }
        var be = host.getBlockEntity();
        if (be == null || !(be.getLevel() instanceof ServerLevel)) {
            return null;
        }
        return ((EndpointHost) logic).ae2lt$batchEndpoint(this);
    }

    private static boolean isReadyForBatch(
            PatternProviderLogic logic, PatternProviderLogicAccessor accessor, IPatternDetails pattern) {
        return accessor.getMainNode().isActive()
                && accessor.getSendList().isEmpty()
                && !logic.isBusy()
                && allowsAdaptiveBatchSettings(logic)
                && accessor.getPatterns().contains(CraftingPatternDelegates.forProviderLookup(pattern));
    }

    private static void alertGridTick(PatternProviderLogicAccessor accessor) {
        var mainNode = accessor.getMainNode();
        var grid = mainNode.getGrid();
        var node = mainNode.getNode();
        if (grid != null && node != null) {
            grid.getTickManager().alertDevice(node);
        }
    }

    private static final class NormalProviderAdaptiveState {
        private final PatternProviderLogic logic;
        private final PatternProviderLogicAccessor accessor;
        private final ProviderNormalDispatch normalDispatch = new ProviderNormalDispatch();
        private final IActionSource actionSource;
        private int lastPatternsSize = -1;
        private int lastPatternsFingerprint;

        private NormalProviderAdaptiveState(PatternProviderLogic logic) {
            this.logic = logic;
            this.accessor = (PatternProviderLogicAccessor) logic;
            var host = accessor.getHost();
            var be = host != null ? host.getBlockEntity() : null;
            if (host instanceof IActionHost actionHost) {
                this.actionSource = IActionSource.ofMachine(actionHost);
            } else if (be instanceof IActionHost beHost) {
                this.actionSource = IActionSource.ofMachine(beHost);
            } else {
                this.actionSource = IActionSource.empty();
            }
        }

        private void detectPatternChanges() {
            var patterns = accessor.getPatterns();
            int size = patterns.size();
            int fingerprint = 1;
            for (int i = 0; i < size; i++) {
                fingerprint = 31 * fingerprint + System.identityHashCode(patterns.get(i));
            }
            if (lastPatternsSize != size || lastPatternsFingerprint != fingerprint) {
                if (lastPatternsSize >= 0) {
                    normalDispatch.patternsChanged();
                }
                lastPatternsSize = size;
                lastPatternsFingerprint = fingerprint;
            }
        }
    }

    private static final class NormalProviderBatchEndpoint implements IBatchCraftingProvider {
        private final NormalProviderAdaptiveState state;

        private NormalProviderBatchEndpoint(NormalProviderAdaptiveState state) {
            this.state = state;
        }

        @Override
        public List<IPatternDetails> getAvailablePatterns() {
            return state.logic.getAvailablePatterns();
        }

        @Override
        public int getPatternPriority() {
            return state.logic.getPatternPriority();
        }

        @Override
        public boolean isBusy() {
            return state.logic.isBusy();
        }

        @Override
        public boolean pushPattern(IPatternDetails patternDetails, KeyCounter[] inputHolder) {
            return state.logic.pushPattern(patternDetails, inputHolder);
        }

        @Override
        public long getBatchCapacity(IPatternDetails details) {
            if (!isEligiblePattern(details) || !isReadyForBatch(state.logic, state.accessor, details)) {
                return 0L;
            }
            return Long.MAX_VALUE;
        }

        @Override
        public long pushBatch(
                IPatternDetails pattern, KeyCounter[] oneCopyTemplate, long maxCraft) {
            if (maxCraft <= 0L || oneCopyTemplate == null) {
                return Math.max(0L, maxCraft);
            }
            var logic = state.logic;
            var accessor = state.accessor;
            if (!isEligiblePattern(pattern) || !isReadyForBatch(logic, accessor, pattern)) {
                return maxCraft;
            }

            var host = accessor.getHost();
            if (host == null) {
                return maxCraft;
            }
            var be = host.getBlockEntity();
            if (be == null || !(be.getLevel() instanceof ServerLevel serverLevel)) {
                return maxCraft;
            }

            state.detectPatternChanges();

            var activeSides = accessor.invokeGetActiveSides();
            if (activeSides == null || activeSides.isEmpty()) {
                return maxCraft;
            }

            var providerPos = be.getBlockPos();
            var patternHandle = CraftingPatternDelegates.forProviderLookup(pattern);
            long gameTick = serverLevel.getGameTime();

            // Zero-collection fast path for the dominant single-active-side case (directional providers).
            if (activeSides.size() == 1) {
                var singleDir = activeSides.iterator().next();
                var target = state.normalDispatch.target(serverLevel, providerPos, singleDir);
                var plannedOneCopy = AE2NativeMachineAdapter.planOneCopy(pattern, oneCopyTemplate);
                if (plannedOneCopy != null && plannedOneCopy.keys().length == 1) {
                    var fused = target.tryPushSingleInputNativeFused(
                            serverLevel, pattern, oneCopyTemplate, plannedOneCopy, maxCraft,
                            state.actionSource, gameTick);
                    if (fused != null) {
                        long owned = Math.min(maxCraft, Math.max(0, fused.acceptedCopies()));
                        if (owned <= 0L) {
                            if (fused.partialUnderOneCopy() && accessor.getSendList().isEmpty()) {
                                return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
                            }
                            return maxCraft;
                        }
                        if (!fused.overflow().isEmpty()) {
                            for (var stack : fused.overflow()) {
                                accessor.invokeAddToSendList(stack.what(), stack.amount());
                            }
                        }
                        accessor.invokeOnPushPatternSuccess(patternHandle);
                        accessor.setSendDirection(target.boundFace().getOpposite());
                        if (!accessor.getSendList().isEmpty()) {
                            accessor.invokeSendStacksOut();
                        }
                        alertGridTick(accessor);
                        return maxCraft - owned;
                    }
                }
                if (!target.canAccept(serverLevel, pattern, state.actionSource)) {
                    return maxCraft;
                }
                if (!target.supportsBatch(serverLevel, pattern)) {
                    return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
                }
                if (plannedOneCopy == null || plannedOneCopy.isEmpty()) {
                    return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
                }
                boolean unbounded = target.hasUnboundedInputCapacity(serverLevel, oneCopyTemplate);
                boolean singleInputDirect = !unbounded
                        && plannedOneCopy.keys().length == 1
                        && target.resolveAdapter(serverLevel) == AE2NativeMachineAdapter.INSTANCE;
                long targetMaxCraft = Math.min(maxCraft, target.batchCopyLimit(serverLevel));
                var ramp = target.pushPattern(
                        patternHandle,
                        targetMaxCraft,
                        gameTick,
                        true,
                        unbounded,
                        singleInputDirect,
                        () -> !accessor.getSendList().isEmpty(),
                        copies -> pushNormalChunk(
                                serverLevel,
                                target,
                                pattern,
                                oneCopyTemplate,
                                plannedOneCopy,
                                copies,
                                singleInputDirect));
                if (ramp.ownedCopies() <= 0L) {
                    if (ramp.partialUnderOneCopy() && accessor.getSendList().isEmpty()) {
                        return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
                    }
                    return maxCraft;
                }
                accessor.invokeOnPushPatternSuccess(patternHandle);
                accessor.setSendDirection(target.boundFace().getOpposite());
                if (!accessor.getSendList().isEmpty()) {
                    accessor.invokeSendStacksOut();
                }
                alertGridTick(accessor);
                return maxCraft - Math.min(maxCraft, ramp.ownedCopies());
            }

            var sideList = new ArrayList<Direction>(activeSides.size());
            sideList.addAll(activeSides);

            var orderedDirections = state.normalDispatch.dispatchOrder(sideList);
            var targets = new ArrayList<ProviderTarget>(orderedDirections.size());
            boolean anyBatchTarget = false;
            for (int i = 0, size = orderedDirections.size(); i < size; i++) {
                var target = state.normalDispatch.target(
                        serverLevel, providerPos, orderedDirections.get(i));
                if (target.canAccept(serverLevel, pattern, state.actionSource)) {
                    targets.add(target);
                    if (target.supportsBatch(serverLevel, pattern)) {
                        anyBatchTarget = true;
                    }
                }
            }
            if (targets.isEmpty()) {
                return maxCraft;
            }

            // Dedicated crafting machines (ICraftingMachine such as Molecular Assembler) must stay
            // strictly on vanilla single-copy pushPattern semantics.
            if (!anyBatchTarget) {
                return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
            }

            var plannedOneCopy = AE2NativeMachineAdapter.planOneCopy(pattern, oneCopyTemplate);
            if (plannedOneCopy == null || plannedOneCopy.isEmpty()) {
                return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
            }

            boolean[] sawPartialUnderOneCopy = {false};

            long remaining = state.normalDispatch.dispatchBatch(
                    targets,
                    maxCraft,
                    (target, share) -> {
                        boolean batchSupported = target.supportsBatch(serverLevel, pattern);
                        boolean unbounded = batchSupported
                                && target.hasUnboundedInputCapacity(serverLevel, oneCopyTemplate);
                        boolean singleInputDirect = batchSupported
                                && !unbounded
                                && plannedOneCopy.keys().length == 1
                                && target.resolveAdapter(serverLevel) == AE2NativeMachineAdapter.INSTANCE;
                        long targetMaxCraft = Math.min(share, target.batchCopyLimit(serverLevel));
                        var ramp = target.pushPattern(
                                patternHandle,
                                targetMaxCraft,
                                gameTick,
                                batchSupported,
                                unbounded,
                                singleInputDirect,
                                () -> !accessor.getSendList().isEmpty(),
                                copies -> pushNormalChunk(
                                        serverLevel,
                                        target,
                                        pattern,
                                        oneCopyTemplate,
                                        plannedOneCopy,
                                        copies,
                                        singleInputDirect));
                        if (ramp.ownedCopies() <= 0L) {
                            if (ramp.partialUnderOneCopy()) {
                                sawPartialUnderOneCopy[0] = true;
                            }
                            return new ProviderNormalDispatch.BatchAttemptResult(
                                    0L, ramp.globalAbort(), false);
                        }

                        accessor.invokeOnPushPatternSuccess(patternHandle);
                        accessor.setSendDirection(target.boundFace().getOpposite());
                        if (!accessor.getSendList().isEmpty()) {
                            accessor.invokeSendStacksOut();
                        }
                        alertGridTick(accessor);
                        return new ProviderNormalDispatch.BatchAttemptResult(
                                ramp.ownedCopies(),
                                ramp.globalAbort(),
                                !accessor.getSendList().isEmpty());
                    });

            // Safety floor #1 (tiny buffer smaller than 1 full copy):
            // Target was not full (0 < simulated < amount[i]), yet atomic COMPLETE_BATCH could not
            // fit even 1 complete copy. Delegate once to vanilla single-copy pushPattern (which may
            // use sendList slow-feed) so the job never stalls or blacklists this provider.
            if (remaining == maxCraft
                    && sawPartialUnderOneCopy[0]
                    && accessor.getSendList().isEmpty()) {
                return logic.pushPattern(patternHandle, oneCopyTemplate) ? maxCraft - 1L : maxCraft;
            }

            return remaining;
        }

        private ProviderTarget.BatchChunk pushNormalChunk(
                ServerLevel level,
                ProviderTarget target,
                IPatternDetails pattern,
                KeyCounter[] oneCopyTemplate,
                AE2NativeMachineAdapter.PlannedInputs plannedOneCopy,
                int copies,
                boolean allowSingleInputPartialFit) {
            if (copies <= 0) {
                return ProviderTarget.BatchChunk.REJECTED;
            }
            // Note: vanilla PatternProviderLogic does NOT consume extra provider-side transfer AE;
            // the CPU's BatchExecutor accounts and deducts AE crafting power for accepted copies.
            var result = target.pushCopies(
                    level,
                    pattern,
                    oneCopyTemplate,
                    plannedOneCopy,
                    copies,
                    PatternInputAcceptance.COMPLETE_BATCH,
                    allowSingleInputPartialFit,
                    state.accessor.getPatternInputs(),
                    state.actionSource);
            long ownedCopies = Math.min(copies, Math.max(0, result.acceptedCopies()));
            if (ownedCopies <= 0L) {
                return ProviderTarget.BatchChunk.rejected(
                        result.maxFitHint(), result.partialUnderOneCopy());
            }
            if (!result.overflow().isEmpty()) {
                for (var stack : result.overflow()) {
                    state.accessor.invokeAddToSendList(stack.what(), stack.amount());
                }
            }
            return ProviderTarget.BatchChunk.fromPushResult(
                    copies, result, allowSingleInputPartialFit);
        }
    }
}
