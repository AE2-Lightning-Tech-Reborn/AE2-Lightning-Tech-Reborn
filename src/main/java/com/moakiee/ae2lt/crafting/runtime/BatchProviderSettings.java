package com.moakiee.ae2lt.crafting.runtime;

import java.util.concurrent.atomic.AtomicLong;

import org.jetbrains.annotations.Nullable;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridService;
import appeng.api.networking.IGridServiceProvider;

/**
 * Server-thread revision of batch eligibility within one ME grid. The provider list may
 * stay exactly the same when a setting changes. No grid, provider or CPU is retained here.
 */
public final class BatchProviderSettings implements IGridService, IGridServiceProvider {
    // Keep the old aggregate observation API separate from CPU invalidation. Only legacy
    // callers with no grid information need to invalidate every grid.
    private static final AtomicLong observedToggles = new AtomicLong();
    private static final AtomicLong unscopedChanges = new AtomicLong();

    private long changes;

    @Nullable
    public static BatchProviderSettings get(@Nullable IGrid grid) {
        return grid == null ? null : grid.getService(BatchProviderSettings.class);
    }

    public static void changed(@Nullable IGrid grid) {
        var settings = get(grid);
        if (settings != null) settings.changes++;
        observedToggles.incrementAndGet();
    }

    public static void changedWithoutGrid() {
        unscopedChanges.incrementAndGet();
        observedToggles.incrementAndGet();
    }

    public static long observedToggles() {
        return observedToggles.get();
    }

    public static long revision(@Nullable BatchProviderSettings settings) {
        return unscopedChanges.get() + (settings == null ? 0 : settings.changes);
    }
}
