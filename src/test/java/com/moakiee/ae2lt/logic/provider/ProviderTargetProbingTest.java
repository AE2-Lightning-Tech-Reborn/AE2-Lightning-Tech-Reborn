package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.helpers.patternprovider.PatternProviderTarget;

import com.mojang.serialization.MapCodec;

/**
 * Probing baseline and Phase-1 acceptance harness for {@link ProviderTarget#pushPattern}
 * paired with {@link AE2NativeMachineAdapter#pushPlannedCopies}.
 *
 * <p>Default test runs assert correctness/conservation and print repeatable baseline probing
 * counters. Enable {@code -Dae2lt.tianshu.acceptance=true} after Phase-1 probing upgrades land
 * to enforce the strict probe-count and history-preservation gates.</p>
 */
class ProviderTargetProbingTest {
    private static final boolean ACCEPTANCE = Boolean.getBoolean("ae2lt.tianshu.acceptance");

    private static final TestKey IRON = new TestKey("iron");
    private static final TestKey GOLD = new TestKey("gold");
    private static final TestKey OUTPUT = new TestKey("output");

    @Test
    void fullTargetMeasuresProbeStormAndHistoryRetention() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(1, 64, 1), Direction.NORTH);
        var pattern = patternOf(new GenericStack(IRON, 1), new GenericStack(GOLD, 1));
        var planned = plannedOf(pattern);
        var storage = new CountingCapacityTarget(Map.of(IRON, 64L, GOLD, 64L));

        // Warm up rememberedChunk to 64 on an open target (1+1+2+4+8+16+32 = 64 -> next tick 64).
        storage.resetCapacity(Map.of(IRON, 256L, GOLD, 256L));
        var warm = pushOnce(target, pattern, planned, 256L, storage);
        assertEquals(256L, warm.ownedCopies());
        assertEquals(256L, storage.inserted(IRON));
        assertEquals(256L, storage.inserted(GOLD));

        // Now target becomes completely full (0 remaining capacity).
        storage.resetCapacity(Map.of(IRON, 0L, GOLD, 0L));
        storage.resetCounters();
        var fullVisit = pushOnce(target, pattern, planned, 256L, storage);
        assertEquals(0L, fullVisit.ownedCopies());

        int fullSimulateCalls = storage.simulateCalls;
        int fullModulateCalls = storage.modulateCalls;
        int rememberedAfterFull = rememberedChunk(target, pattern);
        System.out.printf(Locale.ROOT,
                "probing-full-target simulateCalls=%d modulateCalls=%d rememberedAfterFull=%d%n",
                fullSimulateCalls, fullModulateCalls, rememberedAfterFull);

        assertEquals(0, fullModulateCalls, "full target must never modulate");
        if (ACCEPTANCE) {
            assertTrue(fullSimulateCalls <= 2,
                    "full target should short-circuit after 1-copy fullness check, got " + fullSimulateCalls);
            assertTrue(rememberedAfterFull >= 64,
                    "full target must preserve learned chunk instead of resetting to 1, got " + rememberedAfterFull);
        }
    }

    @Test
    void nonPowerOfTwoSingleInputConservesAndTracksExactCapacity() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(2, 64, 1), Direction.NORTH);
        // 3 iron per copy into a 64-item slot -> exact maximum is 21 copies (63 items, 1 leftover space).
        var pattern = patternOf(new GenericStack(IRON, 3));
        var planned = plannedOf(pattern);
        var storage = new CountingCapacityTarget(Map.of(IRON, 64L));

        var first = pushOnce(target, pattern, planned, 100L, storage);
        long firstCopies = first.ownedCopies();
        int firstSimulates = storage.simulateCalls;
        assertEquals(firstCopies * 3L, storage.inserted(IRON));
        assertTrue(firstCopies > 0 && firstCopies <= 21);

        // Second scenario: 100-copy tank (100 items, 1/copy).
        var tankTarget = new ProviderTarget(Level.OVERWORLD, new BlockPos(3, 64, 1), Direction.NORTH);
        var onePerCopy = patternOf(new GenericStack(IRON, 1));
        var onePlanned = plannedOf(onePerCopy);
        var tank = new CountingCapacityTarget(Map.of(IRON, 100L));
        var tankVisit = pushOnce(tankTarget, onePerCopy, onePlanned, 500L, tank);
        assertEquals(tankVisit.ownedCopies(), tank.inserted(IRON));
        assertTrue(tankVisit.ownedCopies() > 0 && tankVisit.ownedCopies() <= 100);

        System.out.printf(Locale.ROOT,
                "probing-non-pow2-single slot21Accepted=%d/21 slot21Sim=%d tank100Accepted=%d/100 tank100Sim=%d%n",
                firstCopies, firstSimulates, tankVisit.ownedCopies(), tank.simulateCalls);

        if (ACCEPTANCE) {
            assertEquals(21L, firstCopies, "single-input fast path should fill exact 21 copies in one visit");
            assertEquals(1, firstSimulates, "single-input fast path needs 1 SIMULATE");
            assertEquals(100L, tankVisit.ownedCopies(), "single-input fast path should fill exact 100 copies");
            assertEquals(1, tank.simulateCalls);
        }
    }

    @Test
    void singleInputDirectKeepsOwnershipWhenActualInsertionFallsShort() {
        var planned = plannedOf(patternOf(new GenericStack(IRON, 3)));
        var storage = new PatternProviderTarget() {
            @Override
            public long insert(AEKey key, long amount, Actionable mode) {
                assertEquals(IRON, key);
                assertEquals(mode == Actionable.SIMULATE ? 300L : 63L, amount);
                return mode == Actionable.SIMULATE ? 64L : 17L;
            }

            @Override public boolean containsPatternInput(Set<AEKey> inputs) { return false; }
        };
        var result = AE2NativeMachineAdapter.pushPlannedCopies(
                storage, planned, 100, PatternInputAcceptance.COMPLETE_BATCH, true);
        assertEquals(21, result.acceptedCopies());
        assertEquals(List.of(new GenericStack(IRON, 46)), result.overflow());
    }

    @Test
    void singleInputDirectLimitsCopyCountBeforeLongOverflow() {
        long perCopy = Long.MAX_VALUE / 3;
        var storage = new CountingCapacityTarget(Map.of(IRON, Long.MAX_VALUE));
        var result = AE2NativeMachineAdapter.pushPlannedCopies(storage,
                plannedOf(patternOf(new GenericStack(IRON, perCopy))), Integer.MAX_VALUE,
                PatternInputAcceptance.COMPLETE_BATCH, true);
        assertEquals(3, result.acceptedCopies());
        assertEquals(3 * perCopy, storage.inserted(IRON));
        assertTrue(result.overflow().isEmpty());
        assertEquals(1, storage.modulateCalls);
    }

    @Test
    void multiInputSharedSlotDoesNotLoseItemsWhenSecondInputOverflows() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(4, 64, 1), Direction.NORTH);
        var pattern = patternOf(new GenericStack(IRON, 1), new GenericStack(GOLD, 1));
        var planned = plannedOf(pattern);
        // First warm rememberedChunk up to 64 on an open target, then switch to a single shared slot.
        var open = new CountingCapacityTarget(Map.of(IRON, 256L, GOLD, 256L));
        assertEquals(256L, pushOnce(target, pattern, planned, 256L, open).ownedCopies());

        // One shared 64-item slot: both IRON and GOLD independently simulate 64, but once IRON takes
        // the slot, GOLD overflows.
        var sharedSlot = new SingleSharedSlotTarget(64L);
        long[] overflowTotal = {0L};

        var result = target.pushPattern(
                pattern, 64L, 10L, true, false, false, () -> false, copies -> {
                    var push = AE2NativeMachineAdapter.pushPlannedCopies(
                            sharedSlot, planned, copies, PatternInputAcceptance.COMPLETE_BATCH);
                    for (var stack : push.overflow()) {
                        overflowTotal[0] += stack.amount();
                    }
                    return ProviderTarget.BatchChunk.fromPushResult(copies, push, false);
                });

        int rememberedAfterOverflow = rememberedChunk(target, pattern);
        assertTrue(result.ownedCopies() >= 1L);
        assertEquals(result.ownedCopies(), sharedSlot.insertedIron);
        assertEquals(result.ownedCopies(), sharedSlot.insertedGold + overflowTotal[0],
                "every committed GOLD unit must either enter the target or be captured in overflow");
        System.out.printf(Locale.ROOT,
                "probing-shared-slot ownedCopies=%d insertedIron=%d insertedGold=%d overflowGold=%d rememberedAfterOverflow=%d%n",
                result.ownedCopies(), sharedSlot.insertedIron, sharedSlot.insertedGold,
                overflowTotal[0], rememberedAfterOverflow);
        if (ACCEPTANCE) {
            assertEquals(1, rememberedAfterOverflow,
                    "partial overflow must clamp rememberedChunk straight back to 1 instead of halving");
        }
    }

    @Test
    void tinyBufferSmallerThanOneCopyRejectsAtomicallyWithoutModulating() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(7, 64, 1), Direction.NORTH);
        // One copy requires 128 iron, but the machine's single input slot holds at most 64 at once.
        var pattern = patternOf(new GenericStack(IRON, 128));
        var planned = plannedOf(pattern);
        var tinySlot = new CountingCapacityTarget(Map.of(IRON, 64L));

        var result = pushOnce(target, pattern, planned, 10L, tinySlot);
        assertEquals(0L, result.ownedCopies());
        assertEquals(0, tinySlot.modulateCalls, "atomic COMPLETE_BATCH must not mutate tiny buffer");
        assertEquals(0L, tinySlot.inserted(IRON));
        assertTrue(result.partialUnderOneCopy(),
                "0 < sim < amount0 must surface partialUnderOneCopy for vanilla single-copy fallback");
        System.out.printf(Locale.ROOT,
                "probing-tiny-buffer accepted=%d simulateCalls=%d modulateCalls=%d partialUnderOne=%s%n",
                result.ownedCopies(), tinySlot.simulateCalls, tinySlot.modulateCalls,
                result.partialUnderOneCopy());
        if (ACCEPTANCE) {
            assertEquals(1, tinySlot.simulateCalls,
                    "0 < sim < amount0 proves 1 copy cannot fit atomically in a single SIMULATE");
        }
    }

    @Test
    void singleInputFallbackOnlyOwnsOneCopyAfterRealProgress() {
        var planned = plannedOf(patternOf(new GenericStack(IRON, 128)));
        var slot = new CountingCapacityTarget(Map.of(IRON, 64L));

        var accepted = AE2NativeMachineAdapter.pushPartialSingleInput(slot, planned);
        assertEquals(1L, accepted.acceptedCopies());
        assertEquals(64L, slot.inserted(IRON));
        assertEquals(List.of(new GenericStack(IRON, 64)), accepted.overflow());

        var rejected = AE2NativeMachineAdapter.pushPartialSingleInput(slot, planned);
        assertEquals(0L, rejected.acceptedCopies());
        assertTrue(rejected.overflow().isEmpty());
        assertEquals(64L, slot.inserted(IRON));
    }

    @Test
    void wirelessPartialFitOnlyStartsACopyWhenNoWholeCopyWasAccepted() {
        var rejected = new WirelessBatchStep().push(8, 0, false, false, () -> false,
                copies -> ProviderTarget.BatchChunk.PARTIAL_UNDER_ONE_COPY);
        assertEquals(0L, rejected.ownedCopies());
        assertTrue(rejected.partialUnderOneCopy());

        int[] calls = {0};
        var partialTail = new WirelessBatchStep().push(8, 0, false, false, () -> false,
                copies -> ++calls[0] == 1 ? new ProviderTarget.BatchChunk(copies, true, false)
                        : ProviderTarget.BatchChunk.PARTIAL_UNDER_ONE_COPY);
        assertEquals(2, calls[0]);
        assertEquals(1L, partialTail.ownedCopies());
        assertFalse(partialTail.partialUnderOneCopy());
    }

    @Test
    void multiInputNonPowerOfTwoJumpsDirectlyViaHintAndAdaptsToCapacityExpansion() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(8, 64, 1), Direction.NORTH);
        var pattern = patternOf(new GenericStack(IRON, 1), new GenericStack(GOLD, 1));
        var planned = plannedOf(pattern);
        var storage = new CountingCapacityTarget(Map.of(IRON, 100L, GOLD, 100L));

        // Tick 0: ramp 1+1+2+4+8+16+32=64, probe 64 -> hint 36 -> jump 36 -> 100 total.
        var first = pushOnce(target, pattern, planned, 500L, 0L, storage);
        assertEquals(100L, first.ownedCopies());
        assertEquals(100, rememberedChunk(target, pattern));

        // Tick 1: starts at 100 -> single shot 100, trailing probe hits full -> caps growth.
        storage.resetCapacity(Map.of(IRON, 100L, GOLD, 100L));
        storage.resetCounters();
        var second = pushOnce(target, pattern, planned, 500L, 1L, storage);
        assertEquals(100L, second.ownedCopies());

        // Tick 2..59: capped, should take only 2 SIMULATE calls (1 per input) for 100 copies.
        storage.resetCapacity(Map.of(IRON, 100L, GOLD, 100L));
        storage.resetCounters();
        var steady = pushOnce(target, pattern, planned, 500L, 10L, storage);
        assertEquals(100L, steady.ownedCopies());
        assertEquals(2, storage.simulateCalls, "steady non-pow2 target should hit 100 in 2 SIMULATEs");

        // Tick 61 (after GROWTH_REPROBE_INTERVAL=60): target expanded to 200 -> re-probes and adapts.
        storage.resetCapacity(Map.of(IRON, 200L, GOLD, 200L));
        var expanded = pushOnce(target, pattern, planned, 500L, 61L, storage);
        assertEquals(200L, expanded.ownedCopies());
        assertEquals(200, rememberedChunk(target, pattern));
    }

    @Test
    void wirelessFullTargetPreservesProvenChunkAndHintAcceleratesReservoirTail() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(9, 64, 1), Direction.NORTH);
        var pattern = patternOf(new GenericStack(IRON, 1), new GenericStack(GOLD, 1));
        var planned = plannedOf(pattern);
        var storage = new CountingCapacityTarget(Map.of(IRON, 16L, GOLD, 16L));

        // Learn baseline provenChunk = 8 at tick 0.
        var t0 = target.pushPatternStep(pattern, 16L, 0L, true, () -> false, copies -> {
            var push = AE2NativeMachineAdapter.pushPlannedCopies(
                    storage, planned, copies, PatternInputAcceptance.COMPLETE_BATCH);
            return ProviderTarget.BatchChunk.fromPushResult(copies, push, false);
        });
        assertEquals(16L, t0.ownedCopies());

        // Tick 1: target completely full (0 remaining). maxFitHint == 0 must preserve provenChunk = 8.
        storage.resetCapacity(Map.of(IRON, 0L, GOLD, 0L));
        storage.resetCounters();
        var t1 = target.pushPatternStep(pattern, 100L, 1L, true, () -> false, copies -> {
            var push = AE2NativeMachineAdapter.pushPlannedCopies(
                    storage, planned, copies, PatternInputAcceptance.COMPLETE_BATCH);
            return ProviderTarget.BatchChunk.fromPushResult(copies, push, false);
        });
        assertEquals(0L, t1.ownedCopies());
        assertEquals(2, storage.simulateCalls);
        assertEquals(8, target.batchStepProvenChunk(pattern, 100L, 1L));

        // Tick 2: capacity = 21 (8 + 8 + tail 5). 16 is rejected -> enters reservoir search [0, 16).
        storage.resetCapacity(Map.of(IRON, 21L, GOLD, 21L));
        var t2 = target.pushPatternStep(pattern, 100L, 2L, true, () -> false, copies -> {
            var push = AE2NativeMachineAdapter.pushPlannedCopies(
                    storage, planned, copies, PatternInputAcceptance.COMPLETE_BATCH);
            return ProviderTarget.BatchChunk.fromPushResult(copies, push, false);
        });
        assertEquals(16L, t2.ownedCopies());

        // Tick 3: reservoir tries tail midpoint 8 -> rejected with hint=5 -> narrows directly to 5!
        storage.resetCapacity(Map.of(IRON, 21L, GOLD, 21L));
        var t3 = target.pushPatternStep(pattern, 100L, 3L, true, () -> false, copies -> {
            var push = AE2NativeMachineAdapter.pushPlannedCopies(
                    storage, planned, copies, PatternInputAcceptance.COMPLETE_BATCH);
            return ProviderTarget.BatchChunk.fromPushResult(copies, push, false);
        });
        assertEquals(16L, t3.ownedCopies());

        // Tick 4: next candidate jumps straight to hint=5 -> fills exact 21 in 1 step!
        storage.resetCapacity(Map.of(IRON, 21L, GOLD, 21L));
        var t4 = target.pushPatternStep(pattern, 100L, 4L, true, () -> false, copies -> {
            var push = AE2NativeMachineAdapter.pushPlannedCopies(
                    storage, planned, copies, PatternInputAcceptance.COMPLETE_BATCH);
            return ProviderTarget.BatchChunk.fromPushResult(copies, push, false);
        });
        assertEquals(21L, t4.ownedCopies());
    }

    @Test
    void allOrNothingTargetConvergesWithoutFalseFullness() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(5, 64, 1), Direction.NORTH);
        var pattern = patternOf(new GenericStack(IRON, 1));
        var planned = plannedOf(pattern);
        var storage = new AllOrNothingTarget(16L);

        // Warm rememberedChunk past 16 first on a wider window, then cap to atomic <= 16.
        storage.atomicLimit = 64L;
        storage.remaining = 64L;
        var warm = pushOnce(target, pattern, planned, 64L, storage);
        assertEquals(64L, warm.ownedCopies());

        storage.atomicLimit = 16L;
        storage.remaining = 16L;
        storage.resetCounters();
        var visit = pushOnce(target, pattern, planned, 64L, storage);

        assertEquals(16L, visit.ownedCopies(), "all-or-nothing target must still converge to 16 copies");
        System.out.printf(Locale.ROOT,
                "probing-all-or-nothing accepted=%d simulateCalls=%d modulateCalls=%d%n",
                visit.ownedCopies(), storage.simulateCalls, storage.modulateCalls);
    }

    @Test
    void steadyStateRefillMeasuresTrailingRejectedProbes() {
        var target = new ProviderTarget(Level.OVERWORLD, new BlockPos(6, 64, 1), Direction.NORTH);
        var pattern = patternOf(new GenericStack(IRON, 1), new GenericStack(GOLD, 1));
        var planned = plannedOf(pattern);
        var storage = new CountingCapacityTarget(Map.of(IRON, 64L, GOLD, 64L));

        int ticks = 80;
        long totalAccepted = 0L;
        int trailingRejectedSimulates = 0;
        for (int tick = 0; tick < ticks; tick++) {
            storage.resetCapacity(Map.of(IRON, 64L, GOLD, 64L));
            int simBefore = storage.simulateCalls;
            var res = pushOnce(target, pattern, planned, 512L, tick, storage);
            totalAccepted += res.ownedCopies();
            int simDelta = storage.simulateCalls - simBefore;
            // Ideal steady-state for 2 inputs is 2 SIMULATE calls when capped at 64.
            if (tick >= 5 && simDelta > 2) {
                trailingRejectedSimulates += simDelta - 2;
            }
        }

        assertEquals(64L * ticks, totalAccepted);
        System.out.printf(Locale.ROOT,
                "probing-steady-64 ticks=%d totalAccepted=%d totalSim=%d extraSteadySim=%d%n",
                ticks, totalAccepted, storage.simulateCalls, trailingRejectedSimulates);

        if (ACCEPTANCE) {
            assertTrue(trailingRejectedSimulates <= 12,
                    "steady-state growth cap should avoid per-tick trailing failure probes, extraSim="
                            + trailingRejectedSimulates);
        }
    }

    private static ProviderTarget.BatchDispatchResult pushOnce(
            ProviderTarget target,
            IPatternDetails pattern,
            AE2NativeMachineAdapter.PlannedInputs planned,
            long maxCopies,
            PatternProviderTarget storage) {
        return pushOnce(target, pattern, planned, maxCopies, Long.MIN_VALUE, storage);
    }

    private static ProviderTarget.BatchDispatchResult pushOnce(
            ProviderTarget target,
            IPatternDetails pattern,
            AE2NativeMachineAdapter.PlannedInputs planned,
            long maxCopies,
            long gameTick,
            PatternProviderTarget storage) {
        boolean singleInputDirect = planned.keys().length == 1;
        return target.pushPattern(
                pattern, maxCopies, gameTick, true, false, singleInputDirect, () -> false, copies -> {
                    var push = AE2NativeMachineAdapter.pushPlannedCopies(
                            storage,
                            planned,
                            copies,
                            PatternInputAcceptance.COMPLETE_BATCH,
                            singleInputDirect);
                    return ProviderTarget.BatchChunk.fromPushResult(
                            copies, push, singleInputDirect);
                });
    }

    private static int rememberedChunk(ProviderTarget target, IPatternDetails pattern) {
        var snap = target.adaptiveBatchSnapshots().get(pattern);
        return snap == null ? 0 : snap.rememberedChunk();
    }

    private static AE2NativeMachineAdapter.PlannedInputs plannedOf(IPatternDetails pattern) {
        var inputs = pattern.getInputs();
        var holders = new KeyCounter[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            holders[i] = new KeyCounter();
            var spec = inputs[i].getPossibleInputs()[0];
            holders[i].add(spec.what(), spec.amount() * inputs[i].getMultiplier());
        }
        return AE2NativeMachineAdapter.planOneCopy(pattern, holders);
    }

    private static IPatternDetails patternOf(GenericStack... inputs) {
        var inputSpecs = new IPatternDetails.IInput[inputs.length];
        for (int i = 0; i < inputs.length; i++) {
            var stack = inputs[i];
            inputSpecs[i] = new IPatternDetails.IInput() {
                @Override public GenericStack[] getPossibleInputs() { return new GenericStack[] {stack}; }
                @Override public long getMultiplier() { return 1L; }
                @Override public boolean isValid(AEKey key, Level level) { return stack.what().equals(key); }
                @Override public AEKey getRemainingKey(AEKey template) { return null; }
            };
        }
        return new IPatternDetails() {
            @Override public AEItemKey getDefinition() { return null; }
            @Override public IInput[] getInputs() { return inputSpecs; }
            @Override public List<GenericStack> getOutputs() { return List.of(new GenericStack(OUTPUT, 1)); }
            @Override public boolean supportsPushInputsToExternalInventory() { return true; }
            @Override
            public void pushInputsToExternalInventory(KeyCounter[] inputHolder, PatternInputSink sink) {
                for (var counter : inputHolder) {
                    for (var entry : counter) {
                        sink.pushInput(entry.getKey(), entry.getLongValue());
                    }
                }
            }
        };
    }

    private static final class CountingCapacityTarget implements PatternProviderTarget {
        private final Map<AEKey, Long> remaining = new HashMap<>();
        private final Map<AEKey, Long> inserted = new HashMap<>();
        private int simulateCalls;
        private int modulateCalls;

        private CountingCapacityTarget(Map<? extends AEKey, Long> initial) {
            remaining.putAll(initial);
        }

        private void resetCapacity(Map<? extends AEKey, Long> next) {
            remaining.clear();
            remaining.putAll(next);
        }

        private void resetCounters() {
            simulateCalls = 0;
            modulateCalls = 0;
        }

        @Override
        public long insert(AEKey what, long amount, Actionable mode) {
            if (mode == Actionable.SIMULATE) simulateCalls++;
            else modulateCalls++;
            long accepted = Math.min(Math.max(0L, remaining.getOrDefault(what, 0L)), Math.max(0L, amount));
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

        private long inserted(AEKey key) {
            return inserted.getOrDefault(key, 0L);
        }
    }

    private static final class SingleSharedSlotTarget implements PatternProviderTarget {
        private final long slotCap;
        private AEKey occupiedBy;
        private long occupiedAmount;
        private long insertedIron;
        private long insertedGold;

        private SingleSharedSlotTarget(long slotCap) {
            this.slotCap = slotCap;
        }

        @Override
        public long insert(AEKey what, long amount, Actionable mode) {
            if (occupiedBy != null && !occupiedBy.equals(what)) return 0L;
            long accepted = Math.min(Math.max(0L, slotCap - occupiedAmount), Math.max(0L, amount));
            if (mode == Actionable.MODULATE && accepted > 0L) {
                occupiedBy = what;
                occupiedAmount += accepted;
                if (IRON.equals(what)) insertedIron += accepted;
                if (GOLD.equals(what)) insertedGold += accepted;
            }
            return accepted;
        }

        @Override
        public boolean containsPatternInput(Set<AEKey> patternInputs) {
            return false;
        }
    }

    private static final class AllOrNothingTarget implements PatternProviderTarget {
        private long atomicLimit;
        private long remaining;
        private int simulateCalls;
        private int modulateCalls;

        private AllOrNothingTarget(long limit) {
            this.atomicLimit = limit;
            this.remaining = limit;
        }

        private void resetCounters() {
            simulateCalls = 0;
            modulateCalls = 0;
        }

        @Override
        public long insert(AEKey what, long amount, Actionable mode) {
            if (mode == Actionable.SIMULATE) simulateCalls++;
            else modulateCalls++;
            if (amount <= 0L || amount > atomicLimit || amount > remaining) {
                return 0L;
            }
            if (mode == Actionable.MODULATE) {
                remaining -= amount;
            }
            return amount;
        }

        @Override
        public boolean containsPatternInput(Set<AEKey> patternInputs) {
            return false;
        }
    }

    private static final class TestKey extends AEKey {
        private static final TestKeyType TYPE = new TestKeyType();
        private final String id;

        private TestKey(String id) {
            this.id = id;
        }

        @Override public AEKeyType getType() { return TYPE; }
        @Override public AEKey dropSecondary() { return this; }
        @Override public CompoundTag toTag(HolderLookup.Provider registries) {
            var tag = new CompoundTag();
            tag.putString("id", id);
            return tag;
        }
        @Override public Object getPrimaryKey() { return id; }
        @Override public ResourceLocation getId() {
            return ResourceLocation.fromNamespaceAndPath("ae2lt_test", id);
        }
        @Override public void writeToPacket(RegistryFriendlyByteBuf data) { }
        @Override protected Component computeDisplayName() { return Component.literal(id); }
        @Override public void addDrops(long amount, List<ItemStack> drops, Level level, BlockPos pos) { }
        @Override public boolean hasComponents() { return false; }
        @Override public boolean equals(Object obj) {
            return obj instanceof TestKey other && id.equals(other.id);
        }
        @Override public int hashCode() { return id.hashCode(); }
    }

    private static final class TestKeyType extends AEKeyType {
        private TestKeyType() {
            super(ResourceLocation.fromNamespaceAndPath("ae2lt_test", "probing_key"),
                    TestKey.class, Component.literal("probing key"));
        }

        @Override public MapCodec<? extends AEKey> codec() { return null; }
        @Override public AEKey readFromPacket(RegistryFriendlyByteBuf input) { return null; }
    }
}
