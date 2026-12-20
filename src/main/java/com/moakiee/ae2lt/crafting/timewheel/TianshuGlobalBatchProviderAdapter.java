package com.moakiee.ae2lt.crafting.timewheel;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.hooks.ticking.TickHandler;

import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapter;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderResolver;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

/**
 * Tianshu-local bridge to the registered third-party batch-provider adapters.
 * Ordinary AE2 PatternProviderLogic instances receive no adaptive fallback here.
 */
public final class TianshuGlobalBatchProviderAdapter implements BatchProviderAdapter {
    private final Map<ICraftingProvider, Map<BatchProviderResolver, IBatchCraftingProvider>>
            globalResolverCache = new IdentityHashMap<>();
    private final Set<IBatchCraftingProvider> startedThisTick =
            Collections.newSetFromMap(new IdentityHashMap<>());
    private long cacheTick = Long.MIN_VALUE;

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
        beginTick(tick);

        if (provider instanceof IBatchCraftingProvider nativeBatch) {
            if (startedThisTick.add(nativeBatch)) {
                nativeBatch.beginDispatchTick(tick);
            }
            return nativeBatch;
        }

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
        return null;
    }
}
