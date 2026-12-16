package com.moakiee.ae2lt.crafting.timewheel.allocation;

import java.util.ArrayList;
import java.util.List;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;

import com.moakiee.thunderbolt.core.crafting.batch.ParallelBatchCpuHelper.BulkResult;

/** Resolve once. Only older Thunderbolt builds require access to private constructors. */
@FunctionalInterface
interface NativeBatchExport {
    BulkResult convert(TimeWheelInputExtractor.BulkResult inputs) throws ReflectiveOperationException;

    static NativeBatchExport resolve() {
        try {
            var factory = BulkResult.class.getMethod("fromAllocation", KeyCounter[].class, long.class,
                    KeyCounter[].class, KeyCounter[].class, List.class, List.class);
            return inputs -> {
                var variable = new ArrayList<GenericStack>();
                var fixed = new ArrayList<GenericStack>();
                if (inputs.remainders != null) for (var item : inputs.remainders) {
                    (item.shared() ? fixed : variable).add(new GenericStack(item.key(), item.count()));
                }
                return (BulkResult) factory.invoke(null, inputs.scaledInputs, inputs.actualCopies,
                        inputs.scalablePerCopy, inputs.sharedPerBatch, variable, fixed);
            };
        } catch (NoSuchMethodException legacy) {
            return legacyConstructors();
        }
    }

    private static NativeBatchExport legacyConstructors() {
        try {
            var result = BulkResult.class.getDeclaredConstructor(KeyCounter[].class, long.class,
                    KeyCounter[].class, KeyCounter[].class, List.class);
            var remainderType = Class.forName(
                    "com.moakiee.thunderbolt.core.crafting.batch.ParallelBatchCpuHelper$RemainderSpec",
                    false, BulkResult.class.getClassLoader());
            var remainder = remainderType.getDeclaredConstructor(AEKey.class, long.class, boolean.class);
            result.setAccessible(true);
            remainder.setAccessible(true);
            return inputs -> {
                var returns = new ArrayList<>();
                if (inputs.remainders != null) for (var item : inputs.remainders) {
                    returns.add(remainder.newInstance(item.key(), item.count(), item.shared()));
                }
                return result.newInstance(inputs.scaledInputs, inputs.actualCopies,
                        inputs.scalablePerCopy, inputs.sharedPerBatch, List.copyOf(returns));
            };
        } catch (ReflectiveOperationException | RuntimeException unavailable) {
            return null;
        }
    }
}
