package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

import com.mojang.serialization.MapCodec;
import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.helpers.patternprovider.PatternProviderTarget;
import appeng.helpers.externalstorage.GenericStackInv;

class AE2NativeMachineAdapterTest {
    private static final TestKey STICK = new TestKey("stick");
    private static final TestKey COBBLESTONE = new TestKey("cobblestone");

    @Test
    void successfulReceiptsPreserveCountAndLeaveNoTargetState() {
        for (int copies : new int[]{1, 16, 63, 64, 65, 1024, Integer.MAX_VALUE}) {
            var result = PushResult.accepted(copies);
            assertEquals(new PushResult(copies, List.of()), result);
            assertThrows(UnsupportedOperationException.class,
                    () -> result.overflow().add(new GenericStack(STICK, 1L)));
        }
        assertSame(PushResult.accepted(16), PushResult.accepted(16));
    }

    @Test
    void unlimitedDeclarationMustCoverEveryInputWithoutInsertionProbes() {
        var inventory = new GenericStackInv(Set.of(STICK.getType()), () -> {}, GenericStackInv.Mode.STORAGE, 2) {
            @Override public long getMaxAmount(AEKey key) {
                return key == STICK ? Long.MAX_VALUE : 64L;
            }
            @Override public boolean isAllowedIn(int slot, AEKey key) { return true; }
            @Override public long insert(AEKey key, long amount, Actionable mode, IActionSource source) {
                throw new AssertionError("Capacity declarations must not perform insertion probes");
            }
        };
        var inputs = new KeyCounter();
        inputs.add(STICK, 1);
        assertTrue(AE2NativeMachineAdapter.hasUnboundedInputCapacity(inventory, new KeyCounter[]{inputs}));
        inputs.add(COBBLESTONE, 1);
        assertFalse(AE2NativeMachineAdapter.hasUnboundedInputCapacity(inventory, new KeyCounter[]{inputs}));
        assertFalse(AE2NativeMachineAdapter.hasUnboundedInputCapacity(
                storage("unknown"), new KeyCounter[]{inputs}));
    }

    @Test
    void unlimitedSlotsCannotBeCountedTwiceForDifferentInputs() {
        var inventory = new GenericStackInv(Set.of(STICK.getType()), () -> {}, GenericStackInv.Mode.STORAGE, 1) {
            @Override public long getMaxAmount(AEKey key) { return Long.MAX_VALUE; }
            @Override public boolean isAllowedIn(int slot, AEKey key) { return true; }
        };
        var inputs = new KeyCounter();
        inputs.add(STICK, 1);
        inputs.add(COBBLESTONE, 1);
        assertFalse(AE2NativeMachineAdapter.hasUnboundedInputCapacity(inventory, new KeyCounter[]{inputs}));
    }

    @Test
    void vanillaSingleCopyDispatchesTheAcceptedPrefixAndOwnsTheRemainder() {
        var target = new CapacityTarget(Map.of(STICK, 16L));

        var result = AE2NativeMachineAdapter.pushPlannedInputs(
                target,
                List.of(new GenericStack(STICK, 64L)),
                1,
                PatternInputAcceptance.VANILLA_SINGLE_COPY);

        assertEquals(1, result.acceptedCopies());
        assertEquals(16L, target.inserted(STICK));
        assertEquals(List.of(new GenericStack(STICK, 48L)), result.overflow());
    }

    @Test
    void vanillaSingleCopyStillPushesLaterInputsAfterAnEarlierPartialInsert() {
        var target = new CapacityTarget(Map.of(
                STICK, 16L,
                COBBLESTONE, 64L));

        var result = AE2NativeMachineAdapter.pushPlannedInputs(
                target,
                List.of(
                        new GenericStack(STICK, 64L),
                        new GenericStack(COBBLESTONE, 64L)),
                1,
                PatternInputAcceptance.VANILLA_SINGLE_COPY);

        assertEquals(1, result.acceptedCopies());
        assertEquals(16L, target.inserted(STICK));
        assertEquals(64L, target.inserted(COBBLESTONE));
        assertEquals(List.of(new GenericStack(STICK, 48L)), result.overflow());
    }

    @Test
    void vanillaSingleCopyRejectsBeforeMutationWhenAnyInputAcceptsNothing() {
        var target = new CapacityTarget(Map.of(
                STICK, 16L,
                COBBLESTONE, 0L));

        var result = AE2NativeMachineAdapter.pushPlannedInputs(
                target,
                List.of(
                        new GenericStack(STICK, 64L),
                        new GenericStack(COBBLESTONE, 64L)),
                1,
                PatternInputAcceptance.VANILLA_SINGLE_COPY);

        assertEquals(PushResult.REJECTED, result);
        assertEquals(0L, target.inserted(STICK));
        assertEquals(0L, target.inserted(COBBLESTONE));
    }

    private static final AE2NativeMachineAdapter.PlannedInputs ORDERED_INPUTS =
            new AE2NativeMachineAdapter.PlannedInputs(
                    new AEKey[]{STICK, COBBLESTONE}, new long[]{2L, 3L});

    @Test
    void orderedFallbackCommitsOnlyOneCopyAndUnlocksTheSecondInput() {
        var target = new OrderedTarget();
        var batch = AE2NativeMachineAdapter.pushPlannedCopies(
                target, ORDERED_INPUTS, 64, PatternInputAcceptance.COMPLETE_BATCH);
        assertEquals(PushResult.FULL, batch);
        assertEquals(0, target.writes);

        var result = orderedFallback(target);
        assertEquals(1, result.acceptedCopies());
        assertTrue(result.overflow().isEmpty());
        assertEquals(2, target.first);
        assertEquals(3, target.second);
        assertEquals(2, target.writes);
    }

    @Test
    void orderedFallbackRetainsOnlyTheUnsentSuffixUntilTheMachineUnlocks() {
        var target = new OrderedTarget();
        target.secondLimit = 0;
        var result = orderedFallback(target);
        assertEquals(1, result.acceptedCopies());
        assertEquals(2, target.first);
        assertEquals(List.of(new GenericStack(COBBLESTONE, 3L)), result.overflow());
        assertEquals(0, orderedFallback(target).acceptedCopies(), "do not stack more A on pending inputs");
        target.secondLimit = 3;
        var pending = result.overflow().getFirst();
        assertEquals(3, target.insert(pending.what(), pending.amount(), Actionable.MODULATE));
        assertEquals(2, target.first);
        assertEquals(3, target.second);
    }

    @Test
    void orderedFallbackNeedsAFullPrefixAndAnActualTransfer() {
        var target = new OrderedTarget();
        target.firstLimit = 1;
        assertEquals(0, orderedFallback(target).acceptedCopies());
        assertEquals(0, target.writes);

        target.firstLimit = 64;
        target.rejectCommit = true;
        var result = orderedFallback(target);
        assertEquals(0, result.acceptedCopies());
        assertTrue(result.overflow().isEmpty());
        assertEquals(0, target.first);
        assertEquals(0, target.second);
    }

    private static PushResult orderedFallback(OrderedTarget target) {
        return AE2NativeMachineAdapter.pushOrderedCopy(target, ORDERED_INPUTS, Set.of(STICK, COBBLESTONE));
    }

    private static final class OrderedTarget implements PatternProviderTarget {
        long firstLimit = 128;
        long secondLimit = 3;
        long first;
        long second;
        int writes;
        boolean rejectCommit;

        @Override
        public long insert(AEKey what, long amount, Actionable mode) {
            boolean isFirst = what.equals(STICK);
            long capacity = isFirst ? firstLimit - first : first >= 2 ? secondLimit - second : 0;
            long accepted = Math.min(amount, capacity);
            if (mode == Actionable.MODULATE) {
                writes++;
                if (rejectCommit) return 0;
                if (isFirst) first += accepted;
                else second += accepted;
            }
            return accepted;
        }

        @Override
        public boolean containsPatternInput(Set<AEKey> patternInputs) {
            return first > 0 || second > 0;
        }
    }

    @Test
    void adaptiveBatchStillRejectsAnIncompleteAggregateBeforeMutation() {
        var target = new CapacityTarget(Map.of(STICK, 16L));

        var result = AE2NativeMachineAdapter.pushPlannedInputs(
                target,
                List.of(new GenericStack(STICK, 64L)),
                4,
                PatternInputAcceptance.COMPLETE_BATCH);

        assertEquals(PushResult.REJECTED, result);
        assertEquals(0L, target.inserted(STICK));
    }

    @Test
    void nativeMeStorageIsExtractedWithoutResolvingOrScanningExternalFacades() {
        var output = new TestKey("output");
        var direct = new TrackingStorage("direct", output, 4L);
        var external = new TrackingStorage("external", output, 9L);
        var fallbackResolved = new AtomicBoolean();

        var selected = AE2NativeMachineAdapter.preferredExtractionStorages(
                direct,
                () -> {
                    fallbackResolved.set(true);
                    return List.of(external);
                });
        var filter = new AllowedOutputFilter();
        filter.allowStrict(output);
        var accepted = new AtomicLong();

        var result = AE2NativeMachineAdapter.extractOutputsFromStorages(
                selected,
                filter,
                IActionSource.empty(),
                acceptingSink(accepted), false);

        assertSame(OutputReturnResult.EXTRACTED, result);
        assertEquals(1, selected.size());
        assertSame(direct, selected.getFirst());
        assertFalse(fallbackResolved.get());
        assertEquals(1, direct.scanCount);
        assertEquals(1, direct.extractCount);
        assertEquals(0L, direct.amount);
        assertEquals(0, external.scanCount);
        assertEquals(0, external.extractCount);
        assertEquals(9L, external.amount);
        assertEquals(4L, accepted.get());
    }

    @Test
    void externalFacadesRemainTheFallbackWhenNativeStorageIsAbsent() {
        MEStorage external = storage("external");
        var fallbackResolved = new AtomicBoolean();

        var selected = AE2NativeMachineAdapter.preferredExtractionStorages(
                null,
                () -> {
                    fallbackResolved.set(true);
                    return List.of(external);
                });

        assertTrue(fallbackResolved.get());
        assertEquals(1, selected.size());
        assertSame(external, selected.getFirst());
    }

    @Test
    void unfilteredReturnDrainsAllExposedKeysWithoutPatternOutputs() {
        var first = new TrackingStorage("first", STICK, 64L);
        var byproduct = new TrackingStorage("byproduct", COBBLESTONE, 17L);
        var accepted = new AtomicLong();
        var filter = AllowedOutputFilter.unrestricted();

        assertFalse(filter.isEmpty(), "unfiltered AUTO must remain eligible for polling");
        var result = AE2NativeMachineAdapter.extractOutputsFromStorages(
                List.of(first, byproduct), filter, IActionSource.empty(), acceptingSink(accepted), true);

        assertSame(OutputReturnResult.EXTRACTED, result);
        assertEquals(0L, first.amount);
        assertEquals(0L, byproduct.amount);
        assertEquals(81L, accepted.get());
    }

    @Test
    void filteredReturnLeavesUnlistedByproductsInTheMachine() {
        var first = new TrackingStorage("first", STICK, 64L);
        var byproduct = new TrackingStorage("byproduct", COBBLESTONE, 17L);
        var accepted = new AtomicLong();
        var filter = new AllowedOutputFilter();
        filter.allowStrict(STICK);

        var result = AE2NativeMachineAdapter.extractOutputsFromStorages(
                List.of(first, byproduct), filter, IActionSource.empty(), acceptingSink(accepted), true);

        assertSame(OutputReturnResult.EXTRACTED, result);
        assertEquals(0L, first.amount);
        assertEquals(17L, byproduct.amount);
        assertEquals(0, byproduct.extractCount);
        assertEquals(64L, accepted.get());
    }

    @Test
    void unfilteredReturnStillRespectsSinkCapacity() {
        var storage = new TrackingStorage("machine", COBBLESTONE, 17L);
        var accepted = new AtomicLong();
        var sink = new MachineAdapter.OutputSink() {
            @Override
            public long maxAccept(AEKey what, long available) {
                return Math.min(5L - accepted.get(), available);
            }

            @Override
            public long accept(AEKey what, long amount) {
                accepted.addAndGet(amount);
                return amount;
            }

            @Override
            public void acceptOverflow(AEKey what, long amount) {
                throw new AssertionError("unfiltered return over-extracted");
            }
        };

        assertSame(OutputReturnResult.EXTRACTED, AE2NativeMachineAdapter.extractOutputsFromStorages(
                List.of(storage), AllowedOutputFilter.unrestricted(), IActionSource.empty(), sink, true));
        assertEquals(12L, storage.amount);
        assertEquals(5L, accepted.get());
        assertSame(OutputReturnResult.BLOCKED, AE2NativeMachineAdapter.extractOutputsFromStorages(
                List.of(storage), AllowedOutputFilter.unrestricted(), IActionSource.empty(), sink, true));
        assertEquals(12L, storage.amount);
        assertEquals(1, storage.extractCount);
    }

    @Test
    void pushPlannedCopiesMatchesCompleteBatchAndRejectsOverflowScaling() {
        var base = new AE2NativeMachineAdapter.PlannedInputs(
                new AEKey[] {COBBLESTONE, STICK},
                new long[] {3L, 2L});

        var enough = new CapacityTarget(Map.of(COBBLESTONE, 12L, STICK, 8L));
        var ok = AE2NativeMachineAdapter.pushPlannedCopies(
                enough, base, 4, PatternInputAcceptance.COMPLETE_BATCH);
        assertEquals(4, ok.acceptedCopies());
        assertTrue(ok.overflow().isEmpty());
        assertEquals(12L, enough.inserted.getOrDefault(COBBLESTONE, 0L));
        assertEquals(8L, enough.inserted.getOrDefault(STICK, 0L));

        // Second input short: rejected cleanly without mutating the first input.
        var shortSecond = new CapacityTarget(Map.of(COBBLESTONE, 12L, STICK, 6L));
        var rejected = AE2NativeMachineAdapter.pushPlannedCopies(
                shortSecond, base, 4, PatternInputAcceptance.COMPLETE_BATCH);
        assertEquals(0, rejected.acceptedCopies());
        assertEquals(0L, shortSecond.inserted.getOrDefault(COBBLESTONE, 0L));

        // Multiplication overflow rejects before touching target.
        var huge = new AE2NativeMachineAdapter.PlannedInputs(
                new AEKey[] {COBBLESTONE},
                new long[] {Long.MAX_VALUE / 2});
        var overflow = AE2NativeMachineAdapter.pushPlannedCopies(
                enough, huge, 4, PatternInputAcceptance.COMPLETE_BATCH);
        assertEquals(0, overflow.acceptedCopies());
    }

    private static MEStorage storage(String description) {
        return () -> Component.literal(description);
    }

    private static MachineAdapter.OutputSink acceptingSink(AtomicLong accepted) {
        return new MachineAdapter.OutputSink() {
            @Override
            public long maxAccept(AEKey what, long available) {
                return available;
            }

            @Override
            public long accept(AEKey what, long amount) {
                accepted.addAndGet(amount);
                return amount;
            }

            @Override
            public void acceptOverflow(AEKey what, long amount) {
                throw new AssertionError("unexpected overflow");
            }
        };
    }

    private static final class CapacityTarget implements PatternProviderTarget {
        private final Map<AEKey, Long> remaining;
        private final Map<AEKey, Long> inserted = new HashMap<>();

        private CapacityTarget(Map<? extends AEKey, Long> capacities) {
            this.remaining = new HashMap<>(capacities);
        }

        @Override
        public long insert(AEKey what, long amount, Actionable mode) {
            long accepted = Math.min(
                    Math.max(0L, remaining.getOrDefault(what, 0L)),
                    Math.max(0L, amount));
            if (mode == Actionable.MODULATE && accepted > 0L) {
                remaining.merge(what, -accepted, Long::sum);
                inserted.merge(what, accepted, Long::sum);
            }
            return accepted;
        }

        @Override
        public boolean containsPatternInput(Set<AEKey> patternInputs) {
            return false;
        }

        private long inserted(AEKey what) {
            return inserted.getOrDefault(what, 0L);
        }
    }

    private static final class TrackingStorage implements MEStorage {
        private final String description;
        private final AEKey key;
        private long amount;
        private int scanCount;
        private int extractCount;

        private TrackingStorage(String description, AEKey key, long amount) {
            this.description = description;
            this.key = key;
            this.amount = amount;
        }

        @Override
        public Component getDescription() {
            return Component.literal(description);
        }

        @Override
        public void getAvailableStacks(KeyCounter out) {
            scanCount++;
            if (amount > 0L) {
                out.add(key, amount);
            }
        }

        @Override
        public long extract(
                AEKey what, long requested, Actionable mode, IActionSource source) {
            extractCount++;
            if (!key.equals(what) || requested <= 0L) {
                return 0L;
            }
            long extracted = Math.min(amount, requested);
            if (mode == Actionable.MODULATE) {
                amount -= extracted;
            }
            return extracted;
        }
    }

    private static final class TestKey extends AEKey {
        private static final TestKeyType TYPE = new TestKeyType();
        private final String id;

        private TestKey(String id) {
            this.id = id;
        }

        @Override
        public AEKeyType getType() {
            return TYPE;
        }

        @Override
        public AEKey dropSecondary() {
            return this;
        }

        @Override
        public CompoundTag toTag(net.minecraft.core.HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putString("id", id);
            return tag;
        }

        @Override
        public Object getPrimaryKey() {
            return id;
        }

        @Override
        public ResourceLocation getId() {
            return ResourceLocation.fromNamespaceAndPath("ae2lt_test", id);
        }

        @Override
        public void writeToPacket(RegistryFriendlyByteBuf data) {
        }

        @Override
        protected Component computeDisplayName() {
            return Component.literal(id);
        }

        @Override
        public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) {
        }

        @Override
        public boolean hasComponents() {
            return false;
        }

        @Override
        public boolean equals(Object obj) {
            return obj instanceof TestKey other && id.equals(other.id);
        }

        @Override
        public int hashCode() {
            return id.hashCode();
        }
    }

    private static final class TestKeyType extends AEKeyType {
        private TestKeyType() {
            super(
                    ResourceLocation.fromNamespaceAndPath("ae2lt_test", "key"),
                    TestKey.class,
                    Component.literal("test key"));
        }

        @Override
        public MapCodec<? extends AEKey> codec() {
            return null;
        }

        @Override
        public AEKey readFromPacket(RegistryFriendlyByteBuf input) {
            return null;
        }
    }
}
