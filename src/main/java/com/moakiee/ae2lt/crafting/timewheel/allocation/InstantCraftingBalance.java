package com.moakiee.ae2lt.crafting.timewheel.allocation;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToLongFunction;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import com.moakiee.thunderbolt.core.crafting.planner.DurabilityChain;

/** Computes the CPU contents after all remaining firings without publishing intermediate stacks. */
public final class InstantCraftingBalance {
    private record Demand(IPatternDetails.IInput input, BigInteger units) {}

    private final Map<AEKey, BigInteger> balance = new LinkedHashMap<>();
    private final Map<AEKey, List<AEKey>> variants = new HashMap<>();
    private final List<Demand> flexible = new ArrayList<>();

    private InstantCraftingBalance() {}

    /** The caller owns the real inventory. A failed allocation leaves it untouched. */
    public static <T> @Nullable KeyCounter calculate(KeyCounter inventory, KeyCounter reserve,
            Map<IPatternDetails, T> tasks, ToLongFunction<T> remaining, Level level) {
        var order = new InstantCraftingBalance();
        for (var stack : inventory) order.add(stack.getKey(), BigInteger.valueOf(stack.getLongValue()));
        // An intermediate can exceed long even when every input and every net return fits.
        tasks.forEach((pattern, progress) -> {
            var copies = BigInteger.valueOf(remaining.applyAsLong(progress));
            for (var output : pattern.getOutputs()) {
                order.add(output.what(), copies.multiply(BigInteger.valueOf(output.amount())));
            }
        });
        for (var entry : tasks.entrySet()) {
            var copies = BigInteger.valueOf(remaining.applyAsLong(entry.getValue()));
            for (var input : entry.getKey().getInputs()) {
                var units = copies.multiply(BigInteger.valueOf(input.getMultiplier()));
                var options = input.getPossibleInputs();
                if (options.length == 0 || units.signum() <= 0) return null;
                var first = options[0];
                var key = first.what();
                if (options.length == 1 && first.amount() > 0 && order.balance.containsKey(key)
                        && order.variants.get(key.dropSecondary()).size() == 1 && input.isValid(key, level)
                        && !degrades(input, key, level)) {
                    order.consume(input, key, first.amount(), units);
                } else {
                    order.flexible.add(new Demand(input, units));
                }
            }
        }
        // Alternative slots must not consume the requester's final stack or the CPU's seed principal.
        for (var stack : reserve) order.add(stack.getKey(), BigInteger.valueOf(-stack.getLongValue()));
        if (!order.allocate(level)) return null;
        if (order.balance.values().stream().anyMatch(n -> n.signum() < 0)) return null;
        for (var stack : reserve) order.add(stack.getKey(), BigInteger.valueOf(stack.getLongValue()));
        var result = new KeyCounter();
        for (var entry : order.balance.entrySet()) {
            var n = entry.getValue();
            if (n.bitLength() > 63) return null;
            if (n.signum() > 0) result.add(entry.getKey(), n.longValueExact());
        }
        return result;
    }

    private void add(AEKey key, BigInteger amount) {
        if (!balance.containsKey(key)) {
            variants.computeIfAbsent(key.dropSecondary(), ignored -> new ArrayList<>()).add(key);
        }
        balance.merge(key, amount, BigInteger::add);
    }

    private void consume(IPatternDetails.IInput input, AEKey key, long size, BigInteger units) {
        add(key, units.multiply(BigInteger.valueOf(-size)));
        var remainder = input.getRemainingKey(key);
        // AE2 returns one container per template, including when the template is a fluid stack.
        if (remainder != null) add(remainder, units);
    }

    private static boolean degrades(IPatternDetails.IInput input, AEKey key, Level level) {
        var next = input.getRemainingKey(key);
        return next != null && !next.equals(key) && key.dropSecondary().equals(next.dropSecondary())
                && input.isValid(next, level);
    }

    /** Inspect distinct durability states once, then debit whole tools and at most one partial tool. */
    private boolean consumeTools(Demand demand, AEKey key, Level level) {
        var input = demand.input();
        var chain = DurabilityChain.build(key,
                k -> degrades(input, k, level) ? input.getRemainingKey(k) : null,
                k -> balance.getOrDefault(k, BigInteger.ZERO).max(BigInteger.ZERO)
                        .min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact(), 8192);
        if (chain == null || chain.exactTotalUses().compareTo(demand.units()) < 0) return false;
        var left = demand.units();
        var links = chain.links();
        for (int i = links.size() - 1; i >= 0 && left.signum() > 0; i--) {
            var current = links.get(i);
            var held = balance.getOrDefault(current, BigInteger.ZERO);
            if (held.signum() <= 0) continue;
            var uses = BigInteger.valueOf(links.size() - i);
            var spent = left.divide(uses).min(held);
            var remainder = input.getRemainingKey(links.get(links.size() - 1));
            if (remainder != null && spent.signum() > 0) add(remainder, spent);
            add(current, spent.negate());
            left = left.subtract(spent.multiply(uses));
            if (left.signum() > 0 && spent.compareTo(held) < 0) {
                add(current, BigInteger.ONE.negate());
                add(links.get(i + left.intValueExact()), BigInteger.ONE);
                return true;
            }
        }
        return left.signum() == 0;
    }

    private boolean allocate(Level level) {
        if (flexible.isEmpty()) return true;
        var requests = new ArrayList<BucketAllocationSearch.Request>();
        var rows = new ArrayList<Demand>();
        var sizes = new HashMap<AEKey, Long>();
        demands:
        for (var demand : flexible) {
            var input = demand.input();
            var choices = new LinkedHashMap<AEKey, Long>();
            for (var option : input.getPossibleInputs()) {
                if (option.amount() <= 0) continue;
                for (var key : variants.getOrDefault(option.what().dropSecondary(), List.of())) {
                    if (balance.get(key).signum() > 0 && input.isValid(key, level)) {
                        choices.putIfAbsent(key, option.amount());
                    }
                }
            }
            if (choices.isEmpty()) return false;
            for (var choice : choices.entrySet()) {
                if (choice.getValue() != 1) continue;
                var key = choice.getKey();
                if (key.equals(input.getRemainingKey(key))) continue demands;
                if (degrades(input, key, level) && consumeTools(demand, key, level)) continue demands;
            }
            if (choices.size() == 1) {
                var choice = choices.entrySet().iterator().next();
                consume(input, choice.getKey(), choice.getValue(), demand.units());
                continue;
            }
            // Match in template units, so an item and a bucket's worth of fluid can compete
            // for a slot without treating a millibucket as a whole bucket.
            var options = new LinkedHashMap<AEKey, Long>();
            for (var choice : choices.entrySet()) {
                var old = sizes.putIfAbsent(choice.getKey(), choice.getValue());
                if (old != null && !old.equals(choice.getValue())) return false;
                options.put(choice.getKey(), 1L);
            }
            if (demand.units().bitLength() > 63) return false;
            requests.add(new BucketAllocationSearch.Request(options, demand.units().longValueExact(), 1, false));
            rows.add(demand);
        }
        if (requests.isEmpty()) return true;
        var stock = new HashMap<AEKey, Long>();
        sizes.forEach((key, size) -> stock.put(key, balance.get(key).max(BigInteger.ZERO)
                .divide(BigInteger.valueOf(size)).min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact()));
        var search = new BucketAllocationSearch(requests, stock, 1, 1, false);
        if (!search.advance(Long.MAX_VALUE) || search.result() == null) return false;
        search.result().forEach((row, allocation) -> allocation.forEach((key, n) ->
                consume(rows.get(row).input(), key, sizes.get(key), BigInteger.valueOf(n))));
        return true;
    }
}
