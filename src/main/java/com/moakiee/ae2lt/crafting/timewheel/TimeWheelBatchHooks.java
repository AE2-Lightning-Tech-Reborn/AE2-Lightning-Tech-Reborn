package com.moakiee.ae2lt.crafting.timewheel;

import java.lang.reflect.Constructor;
import java.util.function.ObjLongConsumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.core.AELog;

import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelCraftingApi;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;
import com.moakiee.thunderbolt.core.crafting.support.CraftingPatternDelegates;

/** Older Thunderbolt builds cannot intercept native providers. Use ordinary pushes in that case. */
final class TimeWheelBatchHooks implements AutoCloseable {
    private static final Constructor<? extends AutoCloseable> CONSTRUCTOR = findConstructor();
    private static final TimeWheelBatchHooks UNFILTERED = new TimeWheelBatchHooks(null);
    private final AutoCloseable scope;

    private TimeWheelBatchHooks(AutoCloseable scope) {
        this.scope = scope;
    }

    private static Constructor<? extends AutoCloseable> findConstructor() {
        try {
            return Class.forName("com.moakiee.thunderbolt.core.crafting.batch.BatchDispatchScope")
                    .asSubclass(AutoCloseable.class).getConstructor(TickProviderDispatchSchedule.class,
                            BatchJobView.class, Predicate.class, ObjLongConsumer.class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            return null;
        }
    }

    @Nullable
    static TimeWheelBatchHooks open(TickProviderDispatchSchedule schedule, BatchJobView job,
            IPatternDetails details, TimeWheelJobIntegrations integrations) {
        if (integrations.job() == null || (TimeWheelCraftingApi.dispatchPolicies().isEmpty()
                && TimeWheelCraftingApi.listeners().isEmpty() && !TimeWheelCraftingApi.hasFastPaths())) {
            return UNFILTERED;
        }
        if (CONSTRUCTOR == null || schedule == null) return null;
        var pattern = CraftingPatternDelegates.forBatchExecution(details);
        Predicate<ICraftingProvider> filter = provider ->
                !TimeWheelCraftingApi.hasFastPathType(provider) && integrations.isAvailable(provider);
        ObjLongConsumer<ICraftingProvider> accepted = (provider, copies) ->
                integrations.dispatched(pattern, provider, copies);
        try {
            return new TimeWheelBatchHooks(CONSTRUCTOR.newInstance(schedule, job, filter, accepted));
        } catch (ReflectiveOperationException failure) {
            AELog.warn("[ae2lt] Cannot install batch hooks, using single pushes. %s", failure);
            return null;
        }
    }

    boolean filtersProviders() {
        return scope != null;
    }

    @Override
    public void close() {
        if (scope == null) return;
        try {
            scope.close();
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot restore batch hooks", failure);
        }
    }
}
