package com.moakiee.ae2lt.crafting.timewheel;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.ToLongFunction;

import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import com.moakiee.ae2lt.crafting.runtime.ExecuteLoopPattern;

final class LoopSeedRecovery {
    private record Account(UUID consumer, AEKey key) {}

    private record Step(ExecuteLoopPattern pattern, long remaining, Map<Account, Long> credits) {}

    static Map<ExecuteLoopPattern, Long> requiredCopies(List<ExecuteLoopPattern> patterns,
                                                       ToLongFunction<ExecuteLoopPattern> remaining,
                                                       KeyCounter startupSeeds) {
        var groups = new HashMap<UUID, List<Step>>();
        for (var pattern : patterns) {
            var credits = new HashMap<Account, Long>();
            addCredits(credits, pattern.outputSeedCredits());
            addCredits(credits, pattern.sharedOutputSeedCredits());
            for (var input : pattern.inputSeed()) {
                credits.merge(new Account(pattern.seedConsumerId(), input.getKey()),
                        -input.getLongValue(), Long::sum);
            }
            groups.computeIfAbsent(pattern.reusableSeedGroupId(), ignored -> new ArrayList<>())
                    .add(new Step(pattern, remaining.applyAsLong(pattern), credits));
        }
        var result = new HashMap<ExecuteLoopPattern, Long>();
        for (var steps : groups.values()) {
            var needed = new HashMap<Account, BigInteger>();
            for (var step : steps) adjust(needed, step, step.remaining());
            if (needed.entrySet().stream().noneMatch(entry -> entry.getValue().signum() > 0
                    && startupSeeds.get(entry.getKey().key()) > 0)) continue;

            steps.sort(Comparator.comparingInt((Step step) -> step.pattern().dispatchOrder()).reversed());
            for (var step : steps) {
                long copies = 0;
                for (var credit : step.credits().entrySet()) {
                    long units = credit.getValue();
                    var deficit = needed.get(credit.getKey());
                    if (units <= 0 || deficit.signum() <= 0) continue;
                    var count = deficit.subtract(BigInteger.ONE).divide(BigInteger.valueOf(units))
                            .add(BigInteger.ONE);
                    copies = Math.max(copies, count.min(BigInteger.valueOf(step.remaining())).longValue());
                }
                if (copies > 0) {
                    result.put(step.pattern(), copies);
                    adjust(needed, step, -copies);
                }
            }
        }
        return result;
    }

    private static void adjust(Map<Account, BigInteger> needed, Step step, long copies) {
        var scale = BigInteger.valueOf(copies);
        step.credits().forEach((account, units) ->
                needed.merge(account, scale.multiply(BigInteger.valueOf(units)), BigInteger::add));
    }

    private static void addCredits(Map<Account, Long> credits, Map<UUID, KeyCounter> outputs) {
        outputs.forEach((consumer, items) -> {
            for (var item : items) {
                credits.merge(new Account(consumer, item.getKey()), item.getLongValue(), Long::sum);
            }
        });
    }
}
