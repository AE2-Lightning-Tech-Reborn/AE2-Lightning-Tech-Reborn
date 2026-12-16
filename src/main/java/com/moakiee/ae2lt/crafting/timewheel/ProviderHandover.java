package com.moakiee.ae2lt.crafting.timewheel;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.KeyCounter;

import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.integration.neoeco.NeoEcoIntegration;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;

/** Only an explicit rejection leaves the borrowed inputs safe for another attempt. */
record ProviderHandover(boolean accepted, Throwable failure) {
    private static final ProviderHandover ACCEPTED = new ProviderHandover(true, null);
    private static final ProviderHandover REJECTED = new ProviderHandover(false, null);

    static ProviderHandover push(ICraftingProvider provider, IPatternDetails pattern,
            KeyCounter[] inputs, TickProviderDispatchSchedule schedule,
            @Nullable UUID craftingId, @Nullable DeferredCraftingProvider.OutputSink returns) {
        boolean accepted;
        try {
            accepted = returns != null && provider instanceof DeferredCraftingProvider deferred
                    ? deferred.pushPattern(pattern, inputs, returns)
                    : NeoEcoIntegration.push(provider, pattern, inputs, craftingId);
        } catch (Throwable failure) {
            schedule.recordFailure(pattern, provider);
            return new ProviderHandover(false, failure);
        }
        if (accepted) schedule.recordSuccess(pattern, provider);
        else schedule.recordFailure(pattern, provider);
        return accepted ? ACCEPTED : REJECTED;
    }
}
