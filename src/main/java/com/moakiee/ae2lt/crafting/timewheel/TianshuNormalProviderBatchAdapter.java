package com.moakiee.ae2lt.crafting.timewheel;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.hooks.ticking.TickHandler;

import com.moakiee.ae2lt.logic.provider.NormalProviderAdaptiveBatchEngine;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapter;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderResolver;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

/**
 * Tianshu-local composite {@link BatchProviderAdapter} used exclusively when the controller's
 * adaptive-batch toggle for normal pattern providers is enabled.
 *
 * <p>Resolution order (Thunderbolt already short-circuits native {@link IBatchCraftingProvider}
 * such as {@code OverloadedPatternProviderLogic} before calling any local adapter):</p>
 * <ol>
 *   <li>Global {@link BatchProviderAdapters#entries()} in priority order (MMCR, ExtendedAE Plus,
 *       Useless, NeoEco, etc.) — preserving their exact priority and per-tick resolver caching.</li>
 *   <li>Fallback to {@link NormalProviderAdaptiveBatchEngine} for vanilla
 *       {@code PatternProviderLogic} instances that satisfy all safety boundaries.</li>
 * </ol>
 */
public final class TianshuNormalProviderBatchAdapter implements BatchProviderAdapter {
    private final NormalProviderAdaptiveBatchEngine engine;
    private final Map<ICraftingProvider, Map<BatchProviderResolver, IBatchCraftingProvider>>
            globalResolverCache = new IdentityHashMap<>();
    private final Set<IBatchCraftingProvider> startedThisTick =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private long cacheTick = Long.MIN_VALUE;
    @Nullable
    private Predicate<ICraftingProvider> activeAvailabilityFilter;

    public TianshuNormalProviderBatchAdapter() {
        this(new NormalProviderAdaptiveBatchEngine());
    }

    TianshuNormalProviderBatchAdapter(NormalProviderAdaptiveBatchEngine engine) {
        this.engine = engine;
    }

    NormalProviderAdaptiveBatchEngine engine() {
        return engine;
    }

    void beginTick(long tick) {
        if (cacheTick != tick) {
            globalResolverCache.clear();
            startedThisTick.clear();
            cacheTick = tick;
        }
    }

    void clearTickCaches() {
        globalResolverCache.clear();
        startedThisTick.clear();
        cacheTick = Long.MIN_VALUE;
    }

    /** Sets the per-job availability filter (e.g. {@code integrations::isAvailable}) for the active call. */
    @Nullable
    Predicate<ICraftingProvider> setAvailabilityFilter(@Nullable Predicate<ICraftingProvider> filter) {
        var previous = this.activeAvailabilityFilter;
        this.activeAvailabilityFilter = filter;
        return previous;
    }

    @Override
    @Nullable
    public IBatchCraftingProvider adapt(
            ICraftingProvider provider, IPatternDetails details, BatchJobView jobView) {
        return adaptWithGlobalEntries(
                provider,
                details,
                jobView,
                BatchProviderAdapters.entries(),
                TickHandler.instance().getCurrentTick());
    }

    /** Package-private entry point allowing deterministic unit tests to inject global adapters. */
    @Nullable
    IBatchCraftingProvider adaptWithGlobalEntries(
            ICraftingProvider provider,
            IPatternDetails details,
            BatchJobView jobView,
            List<BatchProviderAdapters.Entry> globalEntries,
            long tick) {
        if (provider == null) {
            return null;
        }
        var filter = this.activeAvailabilityFilter;
        if (filter != null && !filter.test(provider)) {
            return null;
        }
        beginTick(tick);

        // Native batch providers (e.g. OverloadedPatternProviderLogic) always own their own switch.
        if (provider instanceof IBatchCraftingProvider nativeBatch) {
            if (startedThisTick.add(nativeBatch)) {
                nativeBatch.beginDispatchTick(tick);
            }
            return nativeBatch;
        }

        // 1. Global third-party adapters keep highest priority.
        if (!globalEntries.isEmpty()) {
            var perProvider = globalResolverCache.computeIfAbsent(
                    provider, ignored -> new IdentityHashMap<>());
            for (int i = 0, size = globalEntries.size(); i < size; i++) {
                var adapter = globalEntries.get(i).adapter();
                IBatchCraftingProvider resolved;
                if (adapter instanceof BatchProviderResolver resolver
                        && resolver.cacheResolutionForTick()) {
                    if (perProvider.containsKey(resolver)) {
                        resolved = perProvider.get(resolver);
                    } else {
                        resolved = resolver.resolve(provider);
                        perProvider.put(resolver, resolved);
                    }
                } else {
                    resolved = adapter.adapt(provider, details, jobView);
                }
                if (resolved != null) {
                    if (startedThisTick.add(resolved)) {
                        resolved.beginDispatchTick(tick);
                    }
                    return resolved;
                }
            }
        }

        // 2. Fallback to Tianshu-scoped vanilla PatternProviderLogic adaptive batching.
        return engine.adapt(provider, details);
    }
}
