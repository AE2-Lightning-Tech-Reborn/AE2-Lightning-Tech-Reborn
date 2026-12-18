package com.moakiee.ae2lt.mixin.thunderbolt;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;

import com.moakiee.ae2lt.integration.gtlcore.GtlBatchDispatch;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapter;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

@Mixin(targets = "com.moakiee.thunderbolt.core.crafting.batch.BatchProviderResolutionCache", remap = false)
public abstract class GtlBatchProviderResolutionMixin {
    @Inject(method = "resolve", at = @At("HEAD"), cancellable = true)
    private void ae2lt$applyGtlAdmissionBeforeDirectProvider(ICraftingProvider provider, IPatternDetails pattern,
            BatchJobView job, BatchProviderAdapter adapter, CallbackInfoReturnable<IBatchCraftingProvider> result) {
        if (adapter instanceof GtlBatchDispatch.Adapter gtl) {
            result.setReturnValue(gtl.adapt(provider, pattern, job));
        }
    }
}
