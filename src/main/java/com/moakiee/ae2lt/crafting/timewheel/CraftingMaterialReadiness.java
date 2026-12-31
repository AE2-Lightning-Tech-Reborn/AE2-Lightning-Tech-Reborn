package com.moakiee.ae2lt.crafting.timewheel;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.crafting.pattern.AECraftingPattern;
import appeng.crafting.pattern.AEProcessingPattern;
import com.moakiee.ae2lt.overload.runtime.pattern.Ae2OverloadPatternDetails;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;
import org.jetbrains.annotations.Nullable;

/**
 * Necessary physical-stock checks, never a substitute for native input matching/allocation.
 * Unknown validity predicates are treated as accepting every same-primary variant: a world-state
 * change cannot fix a shortage even under that optimistic assumption. Unknown candidate lists are
 * refreshed by the time wheel; known immutable native lists only need inventory notifications.
 */
final class CraftingMaterialReadiness {
    private final ListCraftingInventory inventory;
    // Shared by this CPU's waiting tasks. Only primary item/fluid families are cached, never
    // per-pattern component matches. A new component variant invalidates the same family.
    private final HashMap<AEKey, Long> familyStock = new HashMap<>();

    CraftingMaterialReadiness(ListCraftingInventory inventory) {
        this.inventory = inventory;
    }

    void onInventoryChange(@Nullable AEKey key) {
        if (key == null) clear();
        else familyStock.remove(key.dropSecondary());
    }

    void clear() {
        familyStock.clear();
    }

    static boolean stableInputs(IPatternDetails details) {
        if (details.getClass() == AEProcessingPattern.class || details.getClass() == AECraftingPattern.class) {
            return true;
        }
        // Overload captures discovery anchors, but delegates multipliers to its source input.
        return details instanceof Ae2OverloadPatternDetails overload
                && stableInputs(overload.wrappedPatternDetails());
    }

    Set<AEKey> missing(IPatternDetails details) {
        boolean exact = details.getClass() == AEProcessingPattern.class
                || details.getClass() == AECraftingPattern.class
                && !((AECraftingPattern) details).canSubstitute()
                && !((AECraftingPattern) details).canSubstituteFluids();
        var inputs = details.getInputs();
        if (inputs.length == 0) return Set.of();
        // Each input is read once. Modded patterns may change their choices between calls.
        var missing = new HashSet<AEKey>();
        var stock = new HashMap<AEKey, Stock>();
        ArrayList<Stock> choices = null;
        for (var input : inputs) {
            long multiplier = input.getMultiplier();
            if (multiplier <= 0) continue;
            var candidates = input.getPossibleInputs();
            if (candidates.length == 0) continue; // Cannot wait for an unindexable dependency.
            if (candidates.length == 1) {
                var candidate = candidates[0];
                if (!usable(candidate)) continue;
                var key = exact ? candidate.what() : candidate.what().dropSecondary();
                if (inputs.length == 1) {
                    return held(key, exact) / candidate.amount() < multiplier ? Set.of(key) : Set.of();
                }
                if (stockFor(stock, key, exact).shortOf(multiplier, candidate.amount())) missing.add(key);
                continue;
            }
            // Only alternatives need a list. Reuse it within this probe, never across calls.
            if (choices == null) choices = new ArrayList<>();
            checkAlternatives(candidates, multiplier, exact, stock, choices, missing);
        }
        return missing;
    }

    private static boolean usable(GenericStack candidate) {
        return candidate != null && candidate.what() != null && candidate.amount() > 0;
    }

    private void checkAlternatives(GenericStack[] candidates, long multiplier, boolean exact,
            HashMap<AEKey, Stock> stock, ArrayList<Stock> choices, Set<AEKey> missing) {
        // An unknown alternative invalidates the whole shortage proof for this slot.
        for (var candidate : candidates) if (!usable(candidate)) return;
        for (var candidate : candidates) {
            var key = exact ? candidate.what() : candidate.what().dropSecondary();
            var balance = stockFor(stock, key, exact);
            if (balance.unit == 0) {
                choices.add(balance);
                balance.unit = candidate.amount();
            } else {
                // Count a family only once, using its most optimistic conversion.
                balance.unit = Math.min(balance.unit, candidate.amount());
            }
        }
        if (choices.size() == 1) {
            var only = choices.getFirst();
            if (only.shortOf(multiplier, only.unit)) missing.add(only.key);
        } else {
            long possible = 0;
            for (var choice : choices) possible = add(possible, choice.held / choice.unit);
            if (possible < multiplier) {
                for (var choice : choices) missing.add(choice.key);
            }
        }
        for (var choice : choices) choice.unit = 0;
        choices.clear();
    }

    private long held(AEKey key, boolean exact) {
        return exact ? Math.max(0, inventory.list.get(key))
                : familyStock.computeIfAbsent(key, this::countFamilyStock);
    }

    private Stock stockFor(HashMap<AEKey, Stock> stock, AEKey key, boolean exact) {
        var balance = stock.get(key);
        if (balance == null) {
            balance = new Stock(key, held(key, exact));
            stock.put(key, balance);
        }
        return balance;
    }

    // Per probe, not per CPU. Fixed slots compete for stock, alternatives only test feasibility.
    private static final class Stock {
        final AEKey key;
        final long held;
        long fixed;
        long unit; // Smallest amount among this slot's alternatives, reset before the next slot.

        Stock(AEKey key, long held) {
            this.key = key;
            this.held = held;
        }

        boolean shortOf(long multiplier, long unit) {
            fixed = add(fixed, multiply(multiplier, unit));
            // Division still detects a single overflowing slot even when held is Long.MAX_VALUE.
            return held < fixed || held / unit < multiplier;
        }
    }

    private long countFamilyStock(AEKey anchor) {
        long total = 0;
        for (var candidate : inventory.findFuzzyTemplates(anchor)) {
            total = add(total, Math.max(0, inventory.list.get(candidate)));
        }
        return total;
    }

    private static long add(long left, long right) {
        return left > Long.MAX_VALUE - right ? Long.MAX_VALUE : left + right;
    }

    private static long multiply(long left, long right) {
        return left > Long.MAX_VALUE / right ? Long.MAX_VALUE : left * right;
    }
}
