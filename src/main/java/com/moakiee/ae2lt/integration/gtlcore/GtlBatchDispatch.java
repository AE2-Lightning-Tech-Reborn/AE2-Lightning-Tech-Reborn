package com.moakiee.ae2lt.integration.gtlcore;

import java.util.HashMap;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.LongUnaryOperator;
import java.util.function.ToLongFunction;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.pattern.AEProcessingPattern;
import appeng.core.AELog;

import com.moakiee.thunderbolt.api.crafting.batch.BatchDispatchMode;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.api.crafting.batch.BatchProviderAdapter;
import com.moakiee.thunderbolt.api.crafting.batch.IBatchCraftingProvider;
import com.moakiee.thunderbolt.api.crafting.batch.PreparedBatch;

public final class GtlBatchDispatch {
    private GtlBatchDispatch() {
    }

    @FunctionalInterface
    public interface Adapter extends BatchProviderAdapter {
    }

    public static boolean isExactProcessingPattern(IPatternDetails pattern) {
        return pattern.getClass() == AEProcessingPattern.class && hasExactInputs(pattern);
    }

    static boolean hasExactInputs(IPatternDetails pattern) {
        for (var slot : pattern.getInputs()) {
            var choices = slot.getPossibleInputs();
            if (choices.length != 1 || choices[0].amount() != 1 || slot.getMultiplier() <= 0
                    || slot.getRemainingKey(choices[0].what()) != null) return false;
        }
        return true;
    }

    public static IBatchCraftingProvider capacityChecked(IBatchCraftingProvider endpoint) {
        return new CapacityCheckedProvider(endpoint);
    }

    public static @Nullable GenericStack singleInput(KeyCounter[] inputs) {
        AEKey key = null;
        long amount = 0;
        for (var slot : inputs) {
            for (var entry : slot) {
                if (entry.getLongValue() == 0) continue;
                if (entry.getLongValue() < 0 || (key != null && !key.equals(entry.getKey()))
                        || entry.getLongValue() > Long.MAX_VALUE - amount) return null;
                key = entry.getKey();
                amount += entry.getLongValue();
            }
        }
        return key == null ? null : new GenericStack(key, amount);
    }

    public static KeyCounter[] copyInputs(KeyCounter[] inputs) {
        var copy = new KeyCounter[inputs.length];
        for (int slot = 0; slot < inputs.length; slot++) {
            copy[slot] = new KeyCounter();
            copy[slot].addAll(inputs[slot]);
        }
        return copy;
    }

    static long outputLimit(IPatternDetails pattern, long requested, ToLongFunction<AEKey> outputRoom) {
        var outputs = new HashMap<AEKey, Long>();
        for (var output : pattern.getOutputs()) {
            if (output.amount() <= 0) return 0;
            outputs.merge(output.what(), output.amount(), Math::addExact);
        }
        for (var entry : outputs.entrySet()) {
            requested = Math.min(requested, outputRoom.applyAsLong(entry.getKey()) / entry.getValue());
        }
        return requested;
    }

    public static PreparedBatch bounded(long capacity, LongSupplier liveCapacity, LongUnaryOperator push) {
        return new PreparedBatch() {
            @Override
            public long capacity() {
                return capacity;
            }

            @Override
            public long push(long offered) {
                long admitted;
                try {
                    admitted = Math.min(Math.min(capacity, offered), Math.max(0L, liveCapacity.getAsLong()));
                } catch (RuntimeException | LinkageError failure) {
                    AELog.warn("[ae2lt] GTL batch capacity changed before dispatch: %s", failure);
                    return offered;
                }
                if (admitted <= 0L) return offered;
                long remainder = push.applyAsLong(admitted);
                if (remainder < 0L || remainder > admitted) {
                    throw new IllegalStateException("Invalid GTL batch dispatch receipt");
                }
                return offered - admitted + remainder;
            }
        };
    }

    private record CapacityCheckedProvider(IBatchCraftingProvider endpoint) implements IBatchCraftingProvider {
        @Override
        public List<IPatternDetails> getAvailablePatterns() {
            return endpoint.getAvailablePatterns();
        }

        @Override
        public boolean isBusy() {
            return endpoint.isBusy();
        }

        @Override
        public long getBatchCapacity(IPatternDetails pattern) {
            return endpoint.isBusy() ? 0 : endpoint.getBatchCapacity(pattern);
        }

        @Override
        public BatchDispatchMode getBatchDispatchMode(IPatternDetails pattern) {
            return endpoint.getBatchDispatchMode(pattern);
        }

        @Override
        public PreparedBatch prepareBatch(IPatternDetails pattern, KeyCounter[] inputs, long requested, BatchJobView job) {
            requested = outputLimit(pattern, requested, key -> Long.MAX_VALUE - job.waitingFor().list.get(key));
            if (requested <= 0) return bounded(0, () -> 0, offer -> offer);
            var prepared = endpoint.prepareBatch(pattern, inputs, requested, job);
            LongSupplier liveOutputLimit = () -> outputLimit(pattern, Long.MAX_VALUE,
                    key -> Long.MAX_VALUE - job.waitingFor().list.get(key));
            if (prepared != null) {
                return bounded(Math.min(requested, prepared.capacity()),
                        () -> endpoint.isBusy() ? 0 : liveOutputLimit.getAsLong(), prepared::push);
            }

            long capacity = endpoint.getBatchCapacity(pattern);
            if (capacity <= 0 || capacity == Long.MAX_VALUE) return bounded(0, () -> 0, offer -> offer);
            var template = copyInputs(inputs);
            return bounded(Math.min(requested, capacity),
                    () -> endpoint.isBusy() ? 0 : Math.min(endpoint.getBatchCapacity(pattern), liveOutputLimit.getAsLong()),
                    offer -> endpoint.pushBatch(pattern, template, offer, job));
        }

        @Override
        public long pushBatch(IPatternDetails pattern, KeyCounter[] inputs, long offered) {
            throw new IllegalStateException("GTL batch dispatch requires concrete admission");
        }
    }
}
