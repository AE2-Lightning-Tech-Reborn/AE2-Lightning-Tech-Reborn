package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Simple ordered registry of {@link MachineAdapter} singletons.
 * <p>
 * On each dispatch attempt the registry is scanned front-to-back;
 * the first adapter whose {@code supports()} returns {@code true} is used.
 * Adapters registered later are checked <em>first</em> (stack order),
 * so third-party / specialised adapters naturally override the built-in fallback.
 * <p>
 * Not thread-safe — all registration must happen during mod init (common setup).
 */
public final class MachineAdapterRegistry {

    private static final List<MachineAdapter> ADAPTERS = new ArrayList<>();

    private MachineAdapterRegistry() {}

    /**
     * Register an adapter.  Newer registrations are checked before older ones,
     * so a specialised adapter added later will shadow the generic fallback.
     */
    public static void register(MachineAdapter adapter) {
        ADAPTERS.add(0, adapter);
    }

    /**
     * Find the first adapter that recognises the block at {@code (level, pos)}.
     *
     * @return the matching adapter, or {@code null} if no adapter supports this target
     */
    @Nullable
    public static MachineAdapter find(ServerLevel level, BlockPos pos) {
        for (var adapter : ADAPTERS) {
            if (adapter.supports(level, pos)) {
                return adapter;
            }
        }
        return null;
    }

    /** Read-only view for debugging / introspection. */
    public static List<MachineAdapter> getAll() {
        return Collections.unmodifiableList(ADAPTERS);
    }

    /**
     * Called once during mod common-setup to register built-in adapters.
     * The AE2-native adapter is always registered last (= lowest priority).
     */
    public static void init() {
        register(AE2NativeMachineAdapter.INSTANCE);
        preloadDispatchClasses();
    }

    /**
     * Load dispatch hot-path classes during mod setup so the server's first
     * crafting tick does not pay one-time class verification and FastUtil
     * container initialization latency on-tick.
     */
    private static void preloadDispatchClasses() {
        String[] classNames = {
                ProviderWirelessDispatch.class.getName(),
                WirelessTargetReadiness.class.getName(),
                WirelessTargetReadiness.ConnectionState.class.getName(),
                ColdProbeSchedule.class.getName(),
                ProviderWirelessDispatch.class.getName() + "$GroupProbeState",
                ProviderWirelessDispatch.class.getName() + "$BatchAttemptResult",
                DispatchFairnessScheduler.class.getName(),
                DispatchFairnessScheduler.class.getName() + "$PatternState",
                DispatchFairnessScheduler.class.getName() + "$TargetState",
                DispatchFairnessScheduler.class.getName() + "$Pass",
                DispatchFairnessScheduler.class.getName() + "$ReadyEntry",
                DispatchFairnessScheduler.class.getName() + "$CooldownEntry",
                DispatchFairnessScheduler.class.getName() + "$WindowBucket",
                WirelessBatchCadence.class.getName(),
                ProviderDispatchBudget.class.getName(),
                ProviderDispatchBudget.class.getName() + "$ServerWindow",
                ProviderCacheRefresh.class.getName(),
                ProviderTarget.class.getName(),
                WirelessBatchStep.class.getName(),
                ProviderTarget.class.getName() + "$BatchStepResult",
                ProviderTarget.class.getName() + "$BatchChunk",
                ProviderTarget.class.getName() + "$BaselineStatus",
                AE2NativeMachineAdapter.class.getName(),
                AE2NativeMachineAdapter.class.getName() + "$TargetFaceCacheEntry",
                AE2NativeMachineAdapter.class.getName() + "$PlannedInputs",
                AE2NativeMachineAdapter.class.getName() + "$DirectPatternProviderTarget",
                AE2NativeMachineAdapter.class.getName() + "$SingleTypePatternProviderTarget",
                AE2NativeMachineAdapter.class.getName() + "$ItemHandlerExtractionStorage",
                OverloadedAutoReturnController.class.getName(),
                ProviderReturnSweep.class.getName(),
                AllowedOutputFilter.class.getName(),
                "com.moakiee.ae2lt.logic.transfer.TransferCadence",
                "com.moakiee.ae2lt.logic.energy.PowerCostUtil",
                "com.moakiee.ae2lt.logic.energy.OverloadedIoCost",
                "com.moakiee.thunderbolt.CoreConfig",
                "appeng.parts.automation.StackWorldBehaviors",
                "appeng.parts.automation.ForgeExternalStorageStrategy",
                "appeng.parts.automation.HandlerStrategy",
                "appeng.me.storage.ExternalStorageFacade",
                "appeng.me.storage.ExternalStorageFacade$ItemHandlerFacade",
                "appeng.me.storage.CompositeStorage",
                "appeng.api.implementations.blockentities.ICraftingMachine",
                "appeng.api.AECapabilities",
                "net.neoforged.neoforge.items.wrapper.InvWrapper",
                "net.neoforged.neoforge.capabilities.BlockCapabilityCache",
                "it.unimi.dsi.fastutil.longs.Long2IntAVLTreeMap",
                "it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap"
        };
        var loader = MachineAdapterRegistry.class.getClassLoader();
        for (var name : classNames) {
            try {
                Class.forName(name, true, loader);
            } catch (Throwable ignored) {
                // Optional/headless test environments may omit some Minecraft/AE2 classes.
            }
        }
        // Run one tiny in-memory scheduler cycle off-tick so scheduling lambdas,
        // FastUtil maps, and heap comparators are linked before the first server tick.
        try {
            var target = new com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessConnection(
                    net.minecraft.world.level.Level.OVERWORLD,
                    net.minecraft.core.BlockPos.ZERO,
                    net.minecraft.core.Direction.UP);
            var dispatch = new ProviderWirelessDispatch(() -> {}, () -> {});
            var pattern = new appeng.api.crafting.IPatternDetails() {
                @Override
                public appeng.api.stacks.AEItemKey getDefinition() {
                    return null;
                }

                @Override
                public IInput[] getInputs() {
                    return new IInput[0];
                }

                @Override
                public List<appeng.api.stacks.GenericStack> getOutputs() {
                    return List.of();
                }
            };
            var list = List.of(target);
            dispatch.prepare(list, 0L, true);
            dispatch.dispatchBatch(
                    com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.WirelessDispatchMode.EVEN_DISTRIBUTION,
                    pattern, 64L, 0L, true, 1,
                    (conn, share, exploratory, preserve) -> {
                        var step = conn.pushPatternStep(
                                pattern, share, 0L, true, preserve, false,
                                () -> false,
                                copies -> new ProviderTarget.BatchChunk(copies, true, false));
                        return new ProviderWirelessDispatch.BatchAttemptResult(
                                step.ownedCopies(), step.attemptedCopies(),
                                step.acceptedFullChunk(), step.requestLimited(),
                                step.baselineStatus(), WirelessPushOutcome.SUCCESS);
                    },
                    ignored -> true,
                    ignored -> {},
                    ignored -> false);
            var sweep = new ProviderReturnSweep();
            sweep.synchronize(list, 0L);
            sweep.recordDispatch(target, 0L, true);
            sweep.recordScan(target, 1L, OutputReturnResult.EMPTY, true);
        } catch (Throwable ignored) {
            // Best-effort off-tick warmup; never fail mod initialization.
        }
    }
}
