package com.moakiee.ae2lt.crafting.timewheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.resources.ResourceLocation;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;

import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderResolver;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

class TianshuGlobalBatchProviderAdapterTest {
    @Test
    void ordinaryProviderHasNoTianshuFallbackWithoutRegisteredAdapter() {
        var adapter = new TianshuGlobalBatchProviderAdapter();
        assertNull(adapter.adaptWithGlobalEntries(
                dummyProvider(), pattern(), null, List.of(), 1L));
    }

    @Test
    void registeredGlobalAdapterResolvesAndCachesWithinTick() {
        var adapter = new TianshuGlobalBatchProviderAdapter();
        var provider = dummyProvider();
        var endpoint = new DummyBatchProvider();
        int[] resolveCalls = {0};
        var entry = new BatchProviderAdapters.Entry(
                ResourceLocation.fromNamespaceAndPath("ae2lt_test", "global_adapter"),
                10,
                (BatchProviderResolver) candidate -> {
                    resolveCalls[0]++;
                    return candidate == provider ? endpoint : null;
                });

        assertSame(endpoint, adapter.adaptWithGlobalEntries(provider, pattern(), null, List.of(entry), 7L));
        assertSame(endpoint, adapter.adaptWithGlobalEntries(provider, pattern(), null, List.of(entry), 7L));
        assertEquals(1, resolveCalls[0]);
        assertEquals(1, endpoint.dispatchStarts);

        assertSame(endpoint, adapter.adaptWithGlobalEntries(provider, pattern(), null, List.of(entry), 8L));
        assertEquals(2, resolveCalls[0]);
        assertEquals(2, endpoint.dispatchStarts);
    }

    @Test
    void adapterDoesNotOverrideNativeBatchProviders() {
        var adapter = new TianshuGlobalBatchProviderAdapter();
        var nativeProvider = new DummyBatchProvider();
        assertSame(nativeProvider, adapter.adaptWithGlobalEntries(
                nativeProvider, pattern(), null, List.of(), 1L));
        assertEquals(1, nativeProvider.dispatchStarts);
    }

    @Test
    void localAdapterIsNotRegisteredInGlobalRegistry() {
        for (var entry : BatchProviderAdapters.entries()) {
            assertFalse(entry.adapter() instanceof TianshuGlobalBatchProviderAdapter);
        }
    }

    private static ICraftingProvider dummyProvider() {
        return new ICraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
            @Override public boolean pushPattern(IPatternDetails details, KeyCounter[] inputs) { return false; }
            @Override public boolean isBusy() { return false; }
        };
    }

    private static IPatternDetails pattern() {
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return null; }
            @Override public IInput[] getInputs() { return new IInput[0]; }
            @Override public List<GenericStack> getOutputs() { return List.of(); }
            @Override public boolean supportsPushInputsToExternalInventory() { return true; }
        };
    }

    private static final class DummyBatchProvider implements IBatchCraftingProvider {
        private int dispatchStarts;

        @Override public void beginDispatchTick(long tick) { dispatchStarts++; }
        @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
        @Override public boolean isBusy() { return false; }
        @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long maxCraft) {
            return maxCraft;
        }
    }
}
