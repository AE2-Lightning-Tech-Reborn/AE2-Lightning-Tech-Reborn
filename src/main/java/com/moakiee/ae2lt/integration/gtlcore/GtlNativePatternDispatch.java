package com.moakiee.ae2lt.integration.gtlcore;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.function.ToLongFunction;

import org.jetbrains.annotations.Nullable;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.crafting.execution.CraftingCpuHelper;
import appeng.crafting.inv.ICraftingInventory;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;

public final class GtlNativePatternDispatch {
    private static final String PREFIX = "org.gtlcore.gtlcore.";

    private GtlNativePatternDispatch() {
    }

    public enum Ownership { NATIVE, NOT_NATIVE, UNKNOWN }

    public record Extraction(KeyCounter[] inputs, long copies) {
        public static long pushedCopies(@Nullable Extraction extraction, KeyCounter[] pushedInputs) {
            return extraction != null && extraction.inputs == pushedInputs ? extraction.copies : 1L;
        }
    }

    public static boolean usesLegacyProcessingLoop(IPatternDetails pattern) {
        return GTLCoreCompat.isLoaded() && pattern instanceof AEProcessingPattern && Api.INSTANCE.legacy;
    }

    public static final class LegacyProviders {
        private final Map<IPatternDetails, Boolean> lastNativeGroup = new WeakHashMap<>();

        public Iterable<ICraftingProvider> forExtraction(IPatternDetails pattern, Iterable<ICraftingProvider> providers) {
            return forExtraction(pattern, providers, provider -> Api.INSTANCE.ownership(provider) == Ownership.NATIVE);
        }

        Iterable<ICraftingProvider> forExtraction(IPatternDetails pattern, Iterable<ICraftingProvider> providers,
                Predicate<ICraftingProvider> nativeProvider) {
            var nativeGroup = new ArrayList<ICraftingProvider>();
            var ordinary = new ArrayList<ICraftingProvider>();
            for (var provider : providers) {
                if (!provider.isBusy()) (nativeProvider.test(provider) ? nativeGroup : ordinary).add(provider);
            }
            if (nativeGroup.isEmpty()) return ordinary;
            if (ordinary.isEmpty()) return nativeGroup;
            boolean useNative = !Boolean.TRUE.equals(lastNativeGroup.get(pattern));
            lastNativeGroup.put(pattern, useNative);
            return useNative ? nativeGroup : ordinary;
        }
    }

    public static Ownership ownership(ICraftingProvider provider, IPatternDetails pattern) {
        if (!GTLCoreCompat.isLoaded() || !pattern.supportsPushInputsToExternalInventory()) {
            return Ownership.NOT_NATIVE;
        }
        return Api.INSTANCE.ownership(provider);
    }

    public static boolean isSafeGenericPattern(IPatternDetails pattern) {
        if (pattern.getClass() == AECraftingPattern.class) {
            var crafting = (AECraftingPattern) pattern;
            return !crafting.canSubstitute() && !crafting.canSubstituteFluids() && GtlBatchDispatch.hasExactInputs(pattern);
        }
        if (!GtlBatchDispatch.isExactProcessingPattern(pattern)) return false;
        var api = Api.INSTANCE;
        if (api.extract == null) return false;
        try {
            for (var slot : pattern.getInputs()) {
                if (api.isCircuit(slot.getPossibleInputs()[0].what())) return false;
            }
            return true;
        } catch (IllegalStateException unavailable) {
            return false;
        }
    }

    public static long operations(ICraftingProvider provider, IPatternDetails pattern, long requested,
            ICraftingInventory inventory, ToLongFunction<AEKey> outputRoom) {
        if (requested < 2 || !GtlBatchDispatch.isExactProcessingPattern(pattern)) return 0;
        var api = Api.INSTANCE;
        if (api.extract == null || (!api.legacy && api.power == null)
                || api.ownership(provider) != Ownership.NATIVE) return 0;
        try {
            long available = inputLimit(pattern, requested, api::isCircuit,
                    key -> inventory.extract(key, Long.MAX_VALUE, Actionable.SIMULATE));
            available = GtlBatchDispatch.outputLimit(pattern, available, outputRoom);
            if (available < 2) return 0;
            long quoted = api.operations == null ? available
                    : (long) invoke(api.operations, true, provider, pattern, available);
            return Math.max(0, Math.min(available, quoted));
        } catch (ArithmeticException | IllegalStateException unavailable) {
            return 0;
        }
    }

    static long inputLimit(IPatternDetails pattern, long requested, Predicate<AEKey> isCircuit,
            ToLongFunction<AEKey> stock) {
        var inputs = new HashMap<AEKey, Long>();
        var circuits = new HashMap<AEKey, Long>();
        for (var slot : pattern.getInputs()) {
            var key = slot.getPossibleInputs()[0].what();
            (isCircuit.test(key) ? circuits : inputs).merge(key, slot.getMultiplier(), Math::addExact);
        }
        for (var entry : circuits.entrySet()) {
            if (stock.applyAsLong(entry.getKey()) < entry.getValue()) return 0;
        }
        return limitByAmounts(inputs, requested, stock);
    }

    private static long limitByAmounts(Map<AEKey, Long> amounts, long limit, ToLongFunction<AEKey> stock) {
        for (var entry : amounts.entrySet()) {
            limit = Math.min(limit, stock.applyAsLong(entry.getKey()) / entry.getValue());
        }
        return limit;
    }

    public static @Nullable KeyCounter[] extract(IPatternDetails pattern, ICraftingInventory inventory,
            KeyCounter outputs, long copies) {
        return (KeyCounter[]) invoke(Api.INSTANCE.extract, pattern, inventory, outputs, copies);
    }

    public static double power(KeyCounter[] inputs, long copies) {
        double power = CraftingCpuHelper.calculatePatternPower(inputs);
        var method = Api.INSTANCE.power;
        return method == null ? power : (double) invoke(method, power, true, copies);
    }

    private static Object invoke(Method method, Object... args) {
        try {
            return method.invoke(null, args);
        } catch (ReflectiveOperationException | LinkageError failure) {
            throw new IllegalStateException("GTL native dispatch call failed: " + method.getName(), failure);
        }
    }

    private static @Nullable Class<?> lookupClass(String name) {
        try {
            return Class.forName(PREFIX + name, false, GtlNativePatternDispatch.class.getClassLoader());
        } catch (ClassNotFoundException | LinkageError unavailable) {
            return null;
        }
    }

    private static @Nullable Method lookup(@Nullable Class<?> type, String name, Class<?> result, Class<?>... args) {
        if (type == null) return null;
        try {
            var method = type.getMethod(name, args);
            return Modifier.isStatic(method.getModifiers()) && method.getReturnType() == result ? method : null;
        } catch (NoSuchMethodException | LinkageError unavailable) {
            return null;
        }
    }

    private static final class Api {
        private static final Api INSTANCE = new Api();

        private final Class<?> autoExpand = lookupClass("integration.ae2.crafting.CraftingPatternAutoExpand");
        private final Method canExpand = lookup(autoExpand, "canAutoExpand", boolean.class, boolean.class, ICraftingProvider.class);
        private final Method operations = lookup(autoExpand, "getOperations", long.class,
                boolean.class, ICraftingProvider.class, IPatternDetails.class, long.class);
        private final Class<?> part = lookupClass("api.machine.trait.MEPart.IMEPatternPartMachine");
        private final Class<?> craftIo = lookupClass("api.machine.trait.AECraft.IMECraftIOPart");
        private final Class<?> utils = lookupClass("integration.ae2.AEUtils");
        private final Method legacyExtract = lookup(utils, "extractForProcessingPattern", KeyCounter[].class, AEProcessingPattern.class,
                ICraftingInventory.class, KeyCounter.class, long.class);
        private final boolean legacy = autoExpand == null && legacyExtract != null && part != null && craftIo != null;
        private final Method extract = legacy ? legacyExtract : operations == null ? null
                : lookup(utils, "extractForProcessingPattern", KeyCounter[].class, IPatternDetails.class,
                        ICraftingInventory.class, KeyCounter.class, long.class);
        private final Method circuit = lookup(utils, "isIntegratedCircuit", boolean.class, AEKey.class);
        private final Method power = lookup(lookupClass("integration.ae2.crafting.CraftingPatternPower"), "forCpu",
                double.class, double.class, boolean.class, long.class);

        private Ownership ownership(ICraftingProvider provider) {
            if (canExpand != null) {
                try {
                    return (boolean) invoke(canExpand, true, provider) ? Ownership.NATIVE : Ownership.NOT_NATIVE;
                } catch (IllegalStateException unavailable) {
                    return Ownership.UNKNOWN;
                }
            }
            if (!legacy) return Ownership.UNKNOWN;
            return part.isInstance(provider) || craftIo.isInstance(provider) ? Ownership.NATIVE : Ownership.NOT_NATIVE;
        }

        private boolean isCircuit(AEKey key) {
            if (legacy) return false;
            if (circuit == null) throw new IllegalStateException("Unknown GTL circuit extraction rules");
            return (boolean) invoke(circuit, key);
        }
    }
}
