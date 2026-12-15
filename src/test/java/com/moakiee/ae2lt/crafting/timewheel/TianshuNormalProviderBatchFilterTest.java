package com.moakiee.ae2lt.crafting.timewheel;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

import org.junit.jupiter.api.Test;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderLogic;

import com.moakiee.ae2lt.logic.provider.NormalProviderAdaptiveBatchEngine;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapters;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderResolver;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;

/**
 * Layer-1 unit tests for {@link TianshuNormalProviderBatchAdapter},
 * {@link NormalProviderAdaptiveBatchEngine} eligibility filters, and
 * {@link TimeWheelCraftingCpuPool} toggle / epoch isolation.
 */
class TianshuNormalProviderBatchFilterTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {

    @Test
    void poolDefaultsToDisabledAndBumpsEpochOnlyOnStateChange() {
        var host = proxy(TimeWheelCraftingCpuPoolHost.class, Map.of("isCpuActive", true));
        var pool = new TimeWheelCraftingCpuPool(host, 1024L, 16, 64L, false);

        assertFalse(pool.isNormalProviderAdaptiveBatchEnabled(),
                "normal provider adaptive batch must default to OFF");
        assertNull(pool.localBatchAdapter(),
                "disabled pool must pass null localAdapter for zero overhead");
        long epoch0 = pool.adapterEpoch();

        pool.setNormalProviderAdaptiveBatchEnabled(false);
        assertEquals(epoch0, pool.adapterEpoch(), "no-op toggle must not bump epoch");

        pool.setNormalProviderAdaptiveBatchEnabled(true);
        assertTrue(pool.isNormalProviderAdaptiveBatchEnabled());
        assertNotNull(pool.localBatchAdapter());
        assertEquals(epoch0 + 1L, pool.adapterEpoch());

        pool.setNormalProviderAdaptiveBatchEnabled(false);
        assertNull(pool.localBatchAdapter());
        assertEquals(epoch0 + 2L, pool.adapterEpoch());
    }

    @Test
    void compositeAdapterGivesGlobalAdaptersStrictPriorityOverNormalFallback() {
        var adapter = new TianshuNormalProviderBatchAdapter();
        var provider = dummyProvider();
        var pattern = processingPattern(true);
        var globalEndpoint = new DummyBatchProvider();

        var globalEntry = new BatchProviderAdapters.Entry(
                Identifier.fromNamespaceAndPath("ae2lt_test", "mock_global"),
                100,
                (BatchProviderResolver) p -> p == provider ? globalEndpoint : null);

        var resolved = adapter.adaptWithGlobalEntries(
                provider, pattern, null, List.of(globalEntry), 1L);
        assertSame(globalEndpoint, resolved,
                "global adapters (MMCR/EAEP/Useless/NeoEco) must always win priority");
    }

    @Test
    void nativeBatchProviderAlwaysBypassesFallbackAndKeepsOwnInstance() {
        var adapter = new TianshuNormalProviderBatchAdapter();
        var nativeBatch = new DummyBatchProvider();
        var pattern = processingPattern(true);

        var resolved = adapter.adaptWithGlobalEntries(
                nativeBatch, pattern, null, List.of(), 1L);
        assertSame(nativeBatch, resolved,
                "native IBatchCraftingProvider (e.g. OverloadedPatternProviderLogic) must never be overridden");
    }

    @Test
    void availabilityFilterBlocksDisallowedProviderBeforeGlobalOrFallback() {
        var adapter = new TianshuNormalProviderBatchAdapter();
        var provider = dummyProvider();
        var pattern = processingPattern(true);
        var globalEndpoint = new DummyBatchProvider();
        var globalEntry = new BatchProviderAdapters.Entry(
                Identifier.fromNamespaceAndPath("ae2lt_test", "mock_global"),
                100,
                (BatchProviderResolver) p -> globalEndpoint);

        adapter.setAvailabilityFilter(p -> false);
        try {
            assertNull(adapter.adaptWithGlobalEntries(
                    provider, pattern, null, List.of(globalEntry), 1L));
        } finally {
            adapter.setAvailabilityFilter(null);
        }
    }

    @Test
    void unknownPatternProviderSubclassAndOverloadedClassAreRejected() throws Exception {
        if (net.neoforged.fml.loading.LoadingModList.get() == null) {
            net.neoforged.fml.loading.LoadingModList.of(
                    List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        }
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();

        var unsafe = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafe.setAccessible(true);
        var u = (sun.misc.Unsafe) unsafe.get(null);

        var customSubclass = (PatternProviderLogic) u.allocateInstance(CustomPushSubclass.class);
        assertFalse(NormalProviderAdaptiveBatchEngine.isEligibleProviderClass(customSubclass),
                "unknown subclass overriding pushPattern must fall back to vanilla single-copy");

        var overloaded = (OverloadedPatternProviderLogic) u.allocateInstance(OverloadedPatternProviderLogic.class);
        assertFalse(NormalProviderAdaptiveBatchEngine.isEligibleProviderClass(overloaded),
                "OverloadedPatternProviderLogic must remain controlled solely by its own switch");

        assertFalse(NormalProviderAdaptiveBatchEngine.isEligibleProviderClass(dummyProvider()));
        assertFalse(NormalProviderAdaptiveBatchEngine.isEligibleProviderClass(null));
    }

    @Test
    void nonExternalPatternsAreRejectedForBatching() {
        assertFalse(NormalProviderAdaptiveBatchEngine.isEligiblePattern(null));
        assertFalse(NormalProviderAdaptiveBatchEngine.isEligiblePattern(processingPattern(false)),
                "crafting / non-external-inventory patterns (e.g. molecular assembler) must fall back");
        assertTrue(NormalProviderAdaptiveBatchEngine.isEligiblePattern(processingPattern(true)));
    }

    @Test
    void disablingAdaptiveBatchClearsAdapterTickCaches() {
        assertTickCachesCleared(pool -> {
            pool.setNormalProviderAdaptiveBatchEnabled(false);
            pool.setNormalProviderAdaptiveBatchEnabled(true);
        });
    }

    @Test
    void cancellingAllClearsIdleAdapterTickCaches() {
        assertTickCachesCleared(TimeWheelCraftingCpuPool::cancelAll);
    }

    @Test
    void releasingContentsClearsIdleAdapterTickCaches() {
        assertTickCachesCleared(TimeWheelCraftingCpuPool::tryReleaseContents);
    }

    @Test
    void removingControllerClearsAdapterTickCaches() {
        assertTickCachesCleared(TimeWheelCraftingCpuPool::clearRemovedContent);
    }

    @Test
    void reloadingPoolClearsAdapterTickCaches() {
        assertTickCachesCleared(pool -> pool.readFromNBT(new CompoundTag(), net.minecraft.core.RegistryAccess.EMPTY));
    }

    private static void assertTickCachesCleared(Consumer<TimeWheelCraftingCpuPool> reset) {
        var host = proxy(TimeWheelCraftingCpuPoolHost.class, Map.of("isCpuActive", true));
        var pool = new TimeWheelCraftingCpuPool(host, 1024L, 16, 64L, false);
        var entry = new CompoundTag();
        com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(entry, "id", UUID.randomUUID());
        entry.putLong("reservedBytes", 512L);
        entry.put("state", new CompoundTag());
        var cpus = new ListTag();
        cpus.add(entry);
        var saved = new CompoundTag();
        saved.put("cpus", cpus);
        pool.readFromNBT(saved, net.minecraft.core.RegistryAccess.EMPTY);
        assertEquals(1, pool.getActiveCpus().size());
        pool.setNormalProviderAdaptiveBatchEnabled(true);
        var adapter = (TianshuNormalProviderBatchAdapter) pool.localBatchAdapter();
        assertNotNull(adapter);

        var provider = dummyProvider();
        var pattern = processingPattern(true);
        var globalEndpoint = new DummyBatchProvider();
        int[] resolveCalls = {0};
        var globalEntry = new BatchProviderAdapters.Entry(
                Identifier.fromNamespaceAndPath("ae2lt_test", "cache_clear_check"),
                100,
                (BatchProviderResolver) p -> {
                    resolveCalls[0]++;
                    return p == provider ? globalEndpoint : null;
                });

        assertSame(globalEndpoint, adapter.adaptWithGlobalEntries(provider, pattern, null, List.of(globalEntry), 42L));
        assertSame(globalEndpoint, adapter.adaptWithGlobalEntries(provider, pattern, null, List.of(globalEntry), 42L));
        assertEquals(1, resolveCalls[0], "resolver result must be cached within the same tick");
        assertEquals(1, globalEndpoint.dispatchStarts);

        reset.accept(pool);
        assertSame(globalEndpoint, adapter.adaptWithGlobalEntries(provider, pattern, null, List.of(globalEntry), 42L));
        assertEquals(2, resolveCalls[0], "the provider must be resolved again after reset");
        assertEquals(2, globalEndpoint.dispatchStarts, "the endpoint must be initialized again after reset");
    }

    @Test
    void globalBatchProviderRegistryDoesNotContainTianshuNormalAdapter() {
        for (var entry : BatchProviderAdapters.entries()) {
            assertFalse(entry.adapter() instanceof TianshuNormalProviderBatchAdapter,
                    "Tianshu normal-provider adapter must NEVER be registered globally");
        }
    }

    private static final class CustomPushSubclass extends PatternProviderLogic {
        private CustomPushSubclass() {
            super(null, null);
        }

        @Override
        public boolean pushPattern(IPatternDetails patternDetails, KeyCounter[] inputHolder) {
            return false;
        }
    }

    private static ICraftingProvider dummyProvider() {
        return new ICraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
            @Override public boolean pushPattern(IPatternDetails patternDetails, KeyCounter[] inputHolder) { return false; }
            @Override public boolean isBusy() { return false; }
        };
    }

    private static final class DummyBatchProvider implements IBatchCraftingProvider {
        private int dispatchStarts;

        @Override public void beginDispatchTick(long tick) { dispatchStarts++; }
        @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
        @Override public boolean isBusy() { return false; }
        @Override public long pushBatch(IPatternDetails details, KeyCounter[] inputs, long maxCraft) { return maxCraft; }
    }

    private static IPatternDetails processingPattern(boolean external) {
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return null; }
            @Override public IInput[] getInputs() { return new IInput[0]; }
            @Override public List<GenericStack> getOutputs() { return List.of(); }
            @Override public boolean supportsPushInputsToExternalInventory() { return external; }
        };
    }

    private static <T> T proxy(Class<T> type, Map<String, Object> values) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, (p, m, args) -> {
            if (values.containsKey(m.getName())) return values.get(m.getName());
            if (m.getReturnType() == boolean.class) return false;
            if (m.getReturnType() == long.class) return 0L;
            if (m.getReturnType() == int.class) return 0;
            if (m.getReturnType() == Optional.class) return Optional.empty();
            return null;
        }));
    }
}
