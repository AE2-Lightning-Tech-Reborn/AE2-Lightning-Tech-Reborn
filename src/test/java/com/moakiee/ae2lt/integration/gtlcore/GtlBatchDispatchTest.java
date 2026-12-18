package com.moakiee.ae2lt.integration.gtlcore;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;

class GtlBatchDispatchTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void nativeReceiptUsesTheExactExtractionNotTheLatestQuote() {
        var scaled = new KeyCounter[] { new KeyCounter() };
        var ordinary = new KeyCounter[] { new KeyCounter() };
        var extraction = new GtlNativePatternDispatch.Extraction(scaled, 8);
        assertEquals(8, GtlNativePatternDispatch.Extraction.pushedCopies(extraction, scaled));
        assertEquals(1, GtlNativePatternDispatch.Extraction.pushedCopies(extraction, ordinary));
        assertEquals(1, GtlNativePatternDispatch.Extraction.pushedCopies(null, ordinary));
    }

    @Test
    void legacyLoopCannotReuseBulkInputsForAnOrdinaryProvider() {
        var pattern = new Pattern(new IPatternDetails.IInput[0]);
        var ordinary = new Endpoint(false);
        var assembly = new Endpoint(false);
        var busy = new Endpoint(true);
        var providers = List.<ICraftingProvider>of(busy, ordinary, assembly);
        var groups = new GtlNativePatternDispatch.LegacyProviders();
        var first = groups.forExtraction(pattern, providers, provider -> provider == assembly).iterator();
        var next = groups.forExtraction(pattern, providers, provider -> provider == assembly).iterator();
        assertSame(assembly, first.next());
        assertSame(ordinary, next.next());
        assertFalse(first.hasNext());
        assertFalse(next.hasNext());
    }

    @Test
    void nativeCircuitRemainsSingleAndDuplicateMaterialsShareStock() {
        var circuit = AEItemKey.of(Items.REPEATER);
        var ore = AEItemKey.of(Items.IRON_ORE);
        var pattern = new Pattern(new IPatternDetails.IInput[] {
                new Slot(ore, 2), new Slot(circuit, 1), new Slot(ore, 1)
        });
        assertEquals(5, GtlNativePatternDispatch.inputLimit(pattern, 8, circuit::equals,
                key -> key.equals(circuit) ? 1 : 17));
        assertEquals(0, GtlNativePatternDispatch.inputLimit(pattern, 8, circuit::equals,
                key -> key.equals(circuit) ? 0 : 17));
        assertEquals(1, GtlNativePatternDispatch.inputLimit(pattern, 8, key -> false,
                key -> key.equals(circuit) ? 1 : 17));
    }

    @Test
    void capacityShrinkAndPartialReceiptReturnOnlyUnacceptedCopies() {
        var liveCapacity = new AtomicLong(5);
        var offer = new AtomicLong();
        var prepared = GtlBatchDispatch.bounded(8, liveCapacity::get, offered -> {
            offer.set(offered);
            return offered - 3;
        });
        assertEquals(8, prepared.capacity());
        assertEquals(5, prepared.push(8));
        assertEquals(5, offer.get());
        liveCapacity.set(0);
        offer.set(0);
        assertEquals(5, prepared.push(5));
        assertEquals(0, offer.get());
    }

    @Test
    void rejectionAndUnknownOwnershipAreDifferent() {
        assertEquals(8, GtlBatchDispatch.bounded(8, () -> 5, offer -> offer).push(8));
        assertThrows(IllegalStateException.class, () -> GtlBatchDispatch.bounded(8, () -> 5, offer -> 6).push(8));
        var exception = new IllegalStateException("ownership unknown");
        var prepared = GtlBatchDispatch.bounded(8, () -> 5, offer -> { throw exception; });
        assertSame(exception, assertThrows(IllegalStateException.class, () -> prepared.push(8)));
    }

    @Test
    void targetPreflightCannotTreatDifferentKeysAsIndependentCapacity() {
        var key = AEItemKey.of(Items.IRON_ORE);
        var first = new KeyCounter();
        first.add(key, 2);
        var second = new KeyCounter();
        second.add(key, 1);
        assertEquals(new GenericStack(key, 3), GtlBatchDispatch.singleInput(new KeyCounter[] { first, second }));
        second.add(AEItemKey.of(Items.GOLD_ORE), 1);
        assertNull(GtlBatchDispatch.singleInput(new KeyCounter[] { first, second }));
    }

    private record Pattern(IInput[] inputs) implements IPatternDetails {
        @Override public AEItemKey getDefinition() { return AEItemKey.of(Items.STICK); }
        @Override public IInput[] getInputs() { return inputs; }
        @Override public GenericStack[] getOutputs() { return new GenericStack[0]; }
    }

    private record Slot(AEKey key, long multiplier) implements IPatternDetails.IInput {
        @Override public GenericStack[] getPossibleInputs() { return new GenericStack[] { new GenericStack(key, 1) }; }
        @Override public long getMultiplier() { return multiplier; }
        @Override public boolean isValid(AEKey candidate, Level level) { return key.equals(candidate); }
        @Override public AEKey getRemainingKey(AEKey candidate) { return null; }
    }

    private record Endpoint(boolean busy) implements ICraftingProvider {
        @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
        @Override public boolean isBusy() { return busy; }
        @Override public boolean pushPattern(IPatternDetails pattern, KeyCounter[] inputs) { return false; }
    }
}
