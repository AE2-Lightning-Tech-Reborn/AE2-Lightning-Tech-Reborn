package com.moakiee.ae2lt.machine.largeoverload;

import java.util.LinkedHashMap;
import java.util.Map;
import appeng.api.config.Actionable;
import appeng.api.config.PowerUnit;
import appeng.api.networking.IGrid;
import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.crafting.runtime.api.DeferredCraftingProvider;
import com.moakiee.ae2lt.me.key.LightningKey;

/** Synchronous, server-thread transaction. Quotes do not transfer ownership; actual receipts do. */
public final class LargeFactoryExecutor {
    private LargeFactoryExecutor() { }
    public record Quote(long copies, long operations, long energy, long externalEnergy,
            LargeFactoryLightningCost.Payment lightning, LargeFactoryRecipe recipe, IGrid grid, long capabilityVersion) {
        Quote limitCopies(long limit) {
            if (limit == copies) return this;
            if (limit <= 0 || limit > copies) throw new IllegalArgumentException("Invalid reduced quote");
            long reducedOperations = Math.multiplyExact(operations / copies, limit);
            long reducedEnergy = Math.multiplyExact(energy / copies, limit);
            return new Quote(limit, reducedOperations, reducedEnergy, Math.min(externalEnergy, reducedEnergy),
                    recipe.lightning().plan(reducedOperations, lightning.highVoltage(), lightning.extremeHighVoltage()).orElseThrow(),
                    recipe, grid, capabilityVersion);
        }
    }

    static double shortfallToReach(double credit, double needed) {
        double shortfall = Math.max(0.0, needed - credit);
        if (shortfall > 0.0 && credit + shortfall < needed) {
            shortfall = Math.nextUp(shortfall);
            if (credit + shortfall < needed) {
                shortfall += Math.ulp(needed);
            }
        }
        return shortfall;
    }

    static double energyTolerance(double amount) {
        return Math.max(1e-6, Math.ulp(amount) * 4.0);
    }

    private static long affordableEnergy(LargeFactoryHatchBlockEntity hatch, IGrid grid,
            LargeFactoryControllerBlockEntity controller, double creditAE, long storedFE, long totalFE) {
        long deficit = totalFE - storedFE;
        double neededAE = PowerUnit.FE.convertTo(PowerUnit.AE, deficit);
        double availableAE = creditAE;
        if (controller.allowNetworkEnergy()) {
            availableAE += hatch.extractEnergy(grid, shortfallToReach(creditAE, neededAE), Actionable.SIMULATE);
        }
        // Use the same threshold as payment. Converting a fully funded bill back to FE
        // and flooring it can lose a whole FE at non-binary exchange rates.
        if (availableAE >= neededAE) return totalFE;
        long covered = Math.min(deficit - 1, (long) Math.max(0, PowerUnit.AE.convertTo(PowerUnit.FE, availableAE)));
        // A partial batch can sit exactly on the next whole-FE boundary as well.
        if (PowerUnit.FE.convertTo(PowerUnit.AE, covered + 1) <= availableAE) covered++;
        return storedFE + covered;
    }

    public static Quote quote(LargeFactoryHatchBlockEntity hatch, LargeFactoryHatchBlockEntity.Entry entry,
            Map<AEKey, Long> inputs, long requested) {
        if (requested <= 0) return null;
        var controller = hatch.readyController();
        if (controller == null) return null;
        return quote(hatch, entry, inputs, requested, controller, hatch.account(), hatch.getMainNode().getGrid());
    }
    private static Quote quote(LargeFactoryHatchBlockEntity hatch, LargeFactoryHatchBlockEntity.Entry entry,
            Map<AEKey, Long> inputs, long requested, LargeFactoryControllerBlockEntity controller,
            LargeFactoryLedger.Account account, IGrid grid) {
        if (requested <= 0) return null;
        var recipe = hatch.bindRecipe(entry, inputs, controller);
        if (recipe == null || account == null || grid == null || hatch.origin(grid) == null) return null;
        long operationsPerCopy = entry.operations();
        long copies = Math.min(requested, controller.budget().remainingOperations(hatch.getLevel().getGameTime()) / operationsPerCopy);
        // Binding already established positive long-valued amounts. One copy cannot overflow
        // scaling; only larger batches need per-key multiplication limits.
        if (copies > 1) {
            for (long amount : inputs.values()) copies = Math.min(copies, Long.MAX_VALUE / amount);
            long portions = hatch.passive() && entry.virtualRecipe != null
                    ? LargeFactoryConfig.crystalBatchSize(controller.core()) : 1;
            for (long amount : entry.outputs.values()) copies = Math.min(copies, Long.MAX_VALUE / amount / portions);
        }
        long energy;
        try { energy = LargeFactoryConfig.energy(recipe); }
        catch (ArithmeticException overflow) { hatch.status("cost_overflow"); return null; }
        // There is no per-tick FE ceiling. Only a single transaction's exact bill must fit in a long.
        if (energy > 0) copies = Math.min(copies, Long.MAX_VALUE / energy / operationsPerCopy);
        if (copies <= 0) return null;
        long operations = Math.multiplyExact(copies, operationsPerCopy);
        var cost = recipe.lightning();
        long extreme = cost.extremeHighVoltage() == 0 ? 0
                : hatch.extract(grid, LightningKey.EXTREME_HIGH_VOLTAGE, Long.MAX_VALUE, Actionable.SIMULATE);
        long high = cost.highVoltage() > 0 || cost.extremeHighVoltage() > 0 && extreme / cost.extremeHighVoltage() < operations
                ? hatch.extract(grid, LightningKey.HIGH_VOLTAGE, Long.MAX_VALUE, Actionable.SIMULATE) : 0;
        copies = Math.min(copies, recipe.lightning().maxPayableOperations(operations, high, extreme) / operationsPerCopy);
        if (copies <= 0) { hatch.status("missing_lightning"); return null; }
        operations = Math.multiplyExact(copies, operationsPerCopy);
        long totalEnergy = Math.multiplyExact(energy, operations);
        long storedEnergy = controller.energyStored();
        if (totalEnergy > storedEnergy) {
            long affordable = affordableEnergy(hatch, grid, controller, account.energyCreditAE, storedEnergy, totalEnergy);
            copies = Math.min(copies, affordable / energy / operationsPerCopy);
            if (copies <= 0) { hatch.status("missing_energy"); return null; }
        }
        operations = Math.multiplyExact(copies, operationsPerCopy);
        totalEnergy = Math.multiplyExact(energy, operations);
        var payment = recipe.lightning().plan(operations, high, extreme).orElseThrow();
        return new Quote(copies, operations, totalEnergy, Math.min(totalEnergy, storedEnergy), payment,
                recipe, grid, controller.capabilityVersion());
    }

    static long executeActiveSingleInput(LargeFactoryHatchBlockEntity hatch, LargeFactoryControllerBlockEntity controller,
            LargeFactoryHatchBlockEntity.Entry entry, long singleInputAmount, long requested, int portions,
            DeferredCraftingProvider.OutputSink returns) {
        return executeActiveCore(hatch, controller, entry, null, singleInputAmount, requested, portions, returns);
    }

    static long executeActive(LargeFactoryHatchBlockEntity hatch, LargeFactoryControllerBlockEntity controller,
            LargeFactoryHatchBlockEntity.Entry entry, Map<AEKey, Long> inputs, long requested, int portions,
            DeferredCraftingProvider.OutputSink returns) {
        return executeActiveCore(hatch, controller, entry, inputs, 0L, requested, portions, returns);
    }

    /** Zero-allocation synchronous active path; preserves every billing, ownership and revalidation invariant. */
    private static long executeActiveCore(LargeFactoryHatchBlockEntity hatch, LargeFactoryControllerBlockEntity controller,
            LargeFactoryHatchBlockEntity.Entry entry, Map<AEKey, Long> inputs, long singleInputAmount,
            long requested, int portions, DeferredCraftingProvider.OutputSink returns) {
        if (requested <= 0 || controller == null || hatch.passive() || hatch.processing()
                || !LargeFactoryWorkBudget.take(hatch, LargeFactoryWorkBudget.Work.DISPATCH)) return 0;
        var account = hatch.account();
        if (account == null) return 0;
        long retained = entry.virtualRecipe == null ? 0 : account.resources.getOrDefault(entry.singleOutputKey, 0L);
        if (!account.resources.isEmpty() && (retained == 0 || account.resources.size() != 1)) return 0;
        if (!controller.enterExecution()) return 0;
        hatch.processing(true);
        try {
            long generation = controller.capabilityVersion();
            var grid = hatch.getMainNode().getGrid();
            if (grid == null) return 0;
            var recipe = inputs == null
                    ? hatch.verifyBoundEntry(entry, controller)
                    : hatch.bindRecipe(entry, inputs, controller);
            if (recipe == null) return 0;
            var origin = hatch.origin(grid);
            if (origin == null) return 0;
            long tick = hatch.getLevel().getGameTime();
            long operationsPerCopy = entry.operations();
            long copies = Math.min(requested, controller.budget().remainingOperations(tick) / operationsPerCopy);
            if (copies > 1) {
                if (inputs == null) {
                    copies = Math.min(copies, Long.MAX_VALUE / singleInputAmount);
                } else {
                    for (long amount : inputs.values()) copies = Math.min(copies, Long.MAX_VALUE / amount);
                }
                if (entry.singleOutputKey != null) {
                    copies = Math.min(copies, Long.MAX_VALUE / entry.singleOutputAmount / portions);
                } else {
                    for (long amount : entry.outputs.values()) copies = Math.min(copies, Long.MAX_VALUE / amount);
                }
            }
            long energy;
            try { energy = LargeFactoryConfig.energy(recipe); }
            catch (ArithmeticException overflow) { hatch.status("cost_overflow"); return 0; }
            if (energy > 0) copies = Math.min(copies, Long.MAX_VALUE / energy / operationsPerCopy);
            if (copies <= 0) return 0;
            long operations = Math.multiplyExact(copies, operationsPerCopy);
            var cost = recipe.lightning();
            long extreme = cost.extremeHighVoltage() == 0 ? 0
                    : hatch.extract(grid, LightningKey.EXTREME_HIGH_VOLTAGE, Long.MAX_VALUE, Actionable.SIMULATE);
            long high = cost.highVoltage() > 0 || cost.extremeHighVoltage() > 0 && extreme / cost.extremeHighVoltage() < operations
                    ? hatch.extract(grid, LightningKey.HIGH_VOLTAGE, Long.MAX_VALUE, Actionable.SIMULATE) : 0;
            copies = Math.min(copies, cost.maxPayableOperations(operations, high, extreme) / operationsPerCopy);
            if (copies <= 0) { hatch.status("missing_lightning"); return 0; }
            operations = Math.multiplyExact(copies, operationsPerCopy);
            long totalEnergy = Math.multiplyExact(energy, operations);
            long storedEnergy = controller.energyStored();
            if (totalEnergy > storedEnergy) {
                long affordable = affordableEnergy(hatch, grid, controller, account.energyCreditAE, storedEnergy, totalEnergy);
                copies = Math.min(copies, affordable / energy / operationsPerCopy);
                if (copies <= 0) { hatch.status("missing_energy"); return 0; }
                operations = Math.multiplyExact(copies, operationsPerCopy);
                totalEnergy = Math.multiplyExact(energy, operations);
            }
            long externalEnergy = Math.min(totalEnergy, storedEnergy);
            long useExtreme = cost.planExtreme(operations, extreme);
            long useHigh = cost.planHigh(operations, high, useExtreme);
            if (useHigh < 0) { hatch.status("missing_lightning"); return 0; }
            // Revalidate after ME simulate pricing calls.
            if (!current(hatch, controller, grid, generation)) return 0;
            long nextCommit = Math.incrementExact(account.commitSequence);
            origin = hatch.origin(grid);
            if (origin == null) return 0;
            AEKey singleOutKey = entry.singleOutputKey;
            long scaledSingleOut = 0L;
            Map<AEKey, Long> multiOutputs = null;
            if (singleOutKey != null) {
                scaledSingleOut = Math.multiplyExact(entry.singleOutputAmount, Math.multiplyExact(copies, portions));
                if (scaledSingleOut > Long.MAX_VALUE - retained) return 0;
            } else {
                multiOutputs = LargeFactoryAmounts.scale(entry.outputs, copies);
            }
            long reservedOps = controller.budget().tryReserveExact(tick, copies, operationsPerCopy);
            if (reservedOps < 0) return 0;
            String recipeId = entry.boundIdString(recipe);
            boolean committed = false;
            try {
                account.origin = origin;
                hatch.ledgerChanged();
                if (!withdraw(hatch, grid, LightningKey.EXTREME_HIGH_VOLTAGE, useExtreme)
                        || !withdraw(hatch, grid, LightningKey.HIGH_VOLTAGE, useHigh)) {
                    hatch.status("payment_changed");
                    return 0;
                }
                double neededAE = PowerUnit.FE.convertTo(PowerUnit.AE, totalEnergy - externalEnergy);
                double shortfall = shortfallToReach(account.energyCreditAE, neededAE);
                if (shortfall > 0 && controller.allowNetworkEnergy()) {
                    double actual = hatch.extractEnergy(grid, shortfall, Actionable.MODULATE);
                    if (!Double.isFinite(actual) || actual < 0 || actual > shortfall + energyTolerance(shortfall)) {
                        throw new IllegalStateException("Invalid ME energy receipt");
                    }
                    account.energyCreditAE += actual;
                    hatch.ledgerChanged();
                }
                if (account.energyCreditAE < neededAE || !current(hatch, controller, grid, generation)
                        || !hatch.isExecutableEntry(entry, recipe, controller, false)
                        || controller.energyStored() < externalEnergy) {
                    hatch.status("payment_changed");
                    return 0;
                }
                // The only commit point. Materials, lightning and energy are consumed once; products become durable here.
                controller.consumeEnergy(externalEnergy, totalEnergy);
                account.resources.clear();
                if (singleOutKey != null) {
                    account.resources.put(singleOutKey, retained + scaledSingleOut);
                } else {
                    account.resources.putAll(multiOutputs);
                }
                account.energyCreditAE -= neededAE;
                if (account.energyCreditAE < 1e-6) account.energyCreditAE = 0;
                account.commitSequence = nextCommit;
                account.lastRecipe = recipeId;
                account.lastOperations = operations;
                account.lastEnergyFE = totalEnergy;
                account.lastHigh = useHigh;
                account.lastExtreme = useExtreme;
                controller.budget().commitPrimitive(tick, reservedOps, operations);
                committed = true;
                hatch.deliverAfter(tick + 1);
                hatch.ledgerChanged();
                controller.completed();
                hatch.status("working");
                if (returns != null) {
                    if (singleOutKey != null) {
                        if (returns.enqueue(singleOutKey, scaledSingleOut)) {
                            subtractSingle(account.resources, singleOutKey, scaledSingleOut);
                            hatch.ledgerChanged();
                        }
                    } else if (enqueue(returns, multiOutputs)) {
                        subtract(account.resources, multiOutputs);
                        hatch.ledgerChanged();
                    }
                }
                return copies;
            } finally {
                if (!committed) controller.budget().releasePrimitive(tick, reservedOps);
            }
        } catch (ArithmeticException invalidAmount) {
            hatch.status("cost_overflow");
            return 0;
        } finally {
            hatch.processing(false);
            controller.leaveExecution();
        }
    }

    public static long execute(LargeFactoryHatchBlockEntity hatch, LargeFactoryHatchBlockEntity.Entry entry,
            Map<AEKey, Long> inputs, long requested, DeferredCraftingProvider.OutputSink returns, boolean passive) {
        return execute(hatch, entry, inputs, requested, returns, passive, null);
    }
    static long executePrepared(LargeFactoryHatchBlockEntity hatch, LargeFactoryHatchBlockEntity.Entry entry,
            Map<AEKey, Long> inputs, Quote quote) {
        return execute(hatch, entry, inputs, quote.copies(), null, true, quote);
    }
    private static long execute(LargeFactoryHatchBlockEntity hatch, LargeFactoryHatchBlockEntity.Entry entry,
            Map<AEKey, Long> inputs, long requested, DeferredCraftingProvider.OutputSink returns, boolean passive, Quote prepared) {
        var controller = hatch.readyController();
        if (controller == null || (!passive && hatch.passive()) || hatch.processing()
                || !LargeFactoryWorkBudget.take(hatch, LargeFactoryWorkBudget.Work.DISPATCH)) return 0;
        var account = hatch.account();
        if (account == null || (!passive && !account.resources.isEmpty()) || !controller.enterExecution()) return 0;
        hatch.processing(true);
        try {
            long generation = controller.capabilityVersion();
            var grid = hatch.getMainNode().getGrid();
            // Readiness was checked at entry. Revalidate again after pricing, which can call ME.
            var quote = prepared == null ? quote(hatch, entry, inputs, requested, controller, account, grid) : prepared;
            if (quote == null || !current(hatch, controller, grid, generation)) return 0;
            if (prepared != null && (quote.grid() != grid || quote.capabilityVersion() != generation
                    || hatch.bindRecipe(entry, inputs, controller) != quote.recipe()
                    || LargeFactoryConfig.energy(quote.recipe()) != quote.energy() / quote.operations())) return 0;
            var recipe = quote.recipe();
            String recipeId = entry.boundIdString(recipe);
            long nextCommit = Math.incrementExact(account.commitSequence);
            var origin = hatch.origin(grid);
            if (origin == null) return 0;
            AEKey singleOutKey = null;
            long scaledSingleOut = 0L;
            Map<AEKey, Long> outputs = null;
            Map<AEKey, Long> after = null;
            long outputCopies = passive && entry.virtualRecipe != null
                    ? Math.multiplyExact(quote.copies(), LargeFactoryConfig.crystalBatchSize(controller.core()))
                    : quote.copies();
            // Fast path when passive account holds exactly the single scaled input and produces a single output.
            if (passive && entry.singleOutputKey != null && inputs.size() == 1 && account.resources.size() == 1) {
                var inEntry = inputs.entrySet().iterator().next();
                var ownedEntry = account.resources.entrySet().iterator().next();
                long requiredIn = Math.multiplyExact(inEntry.getValue(), quote.copies());
                if (ownedEntry.getKey().equals(inEntry.getKey()) && ownedEntry.getValue() == requiredIn) {
                    singleOutKey = entry.singleOutputKey;
                    scaledSingleOut = Math.multiplyExact(entry.singleOutputAmount, outputCopies);
                }
            }
            if (singleOutKey == null) {
                outputs = LargeFactoryAmounts.scale(entry.outputs, outputCopies);
                var consumedInputs = passive ? LargeFactoryAmounts.scale(inputs, quote.copies()) : Map.<AEKey, Long>of();
                // Check future resource amounts before making any new withdrawals.
                // Active dispatch requires an empty account. Its post-commit resources are exactly
                // the outputs, so it needs no second temporary copy of the same amounts.
                after = outputs;
                if (passive) {
                    var retained = new LinkedHashMap<>(account.resources);
                    subtract(retained, consumedInputs);
                    outputs.forEach((key, amount) -> LargeFactoryAmounts.add(retained, key, amount));
                    after = retained;
                }
            }
            long tick = hatch.getLevel().getGameTime();
            long reservedOps = controller.budget().tryReserveExact(tick, quote.copies(), entry.operations());
            if (reservedOps < 0) return 0;
            boolean committed = false;
            try {
                account.origin = origin;
                hatch.ledgerChanged();
                if (!withdraw(hatch, grid, LightningKey.EXTREME_HIGH_VOLTAGE, quote.lightning().extremeHighVoltage())
                        || !withdraw(hatch, grid, LightningKey.HIGH_VOLTAGE, quote.lightning().highVoltage())) {
                    hatch.status("payment_changed");
                    return 0;
                }
                double neededAE = PowerUnit.FE.convertTo(PowerUnit.AE, quote.energy() - quote.externalEnergy());
                double shortfall = shortfallToReach(account.energyCreditAE, neededAE);
                if (shortfall > 0 && controller.allowNetworkEnergy()) {
                    double actual = hatch.extractEnergy(grid, shortfall, Actionable.MODULATE);
                    if (!Double.isFinite(actual) || actual < 0 || actual > shortfall + energyTolerance(shortfall)) throw new IllegalStateException("Invalid ME energy receipt");
                    account.energyCreditAE += actual;
                    hatch.ledgerChanged();
                }
                if (account.energyCreditAE < neededAE || !current(hatch, controller, grid, generation)
                        || !hatch.isExecutableEntry(entry, recipe, controller, passive)
                        || controller.energyStored() < quote.externalEnergy()) {
                    hatch.status("payment_changed");
                    return 0;
                }
                // The only commit point. Materials, lightning and energy are consumed once; products become durable here.
                controller.consumeEnergy(quote.externalEnergy(), quote.energy());
                account.resources.clear();
                if (singleOutKey != null) {
                    account.resources.put(singleOutKey, scaledSingleOut);
                } else {
                    account.resources.putAll(after);
                }
                account.energyCreditAE -= neededAE;
                if (account.energyCreditAE < 1e-6) account.energyCreditAE = 0;
                account.commitSequence = nextCommit;
                account.lastRecipe = recipeId;
                account.lastOperations = quote.operations();
                account.lastEnergyFE = quote.energy();
                account.lastHigh = quote.lightning().highVoltage();
                account.lastExtreme = quote.lightning().extremeHighVoltage();
                controller.budget().commitPrimitive(tick, reservedOps, quote.operations());
                committed = true;
                hatch.deliverAfter(tick + (passive ? 0 : 1));
                hatch.ledgerChanged();
                controller.completed();
                hatch.status("working");
                if (returns != null) {
                    if (singleOutKey != null) {
                        if (returns.enqueue(singleOutKey, scaledSingleOut)) {
                            subtractSingle(account.resources, singleOutKey, scaledSingleOut);
                            hatch.ledgerChanged();
                        }
                    } else if (enqueue(returns, outputs)) {
                        subtract(account.resources, outputs);
                        hatch.ledgerChanged();
                    }
                }
                return quote.copies();
            } finally {
                if (!committed) controller.budget().releasePrimitive(tick, reservedOps);
            }
        } catch (ArithmeticException invalidAmount) {
            hatch.status("cost_overflow");
            return 0;
        } finally {
            hatch.processing(false);
            controller.leaveExecution();
        }
    }

    private static boolean enqueue(DeferredCraftingProvider.OutputSink returns, Map<AEKey, Long> outputs) {
        if (outputs.size() == 1) {
            var output = outputs.entrySet().iterator().next();
            return returns.enqueue(output.getKey(), output.getValue());
        }
        return returns.enqueue(LargeFactoryAmounts.counter(outputs));
    }

    private static boolean current(LargeFactoryHatchBlockEntity hatch, LargeFactoryControllerBlockEntity controller,
            IGrid grid, long generation) {
        return hatch.ready(controller, grid)
                && controller.capabilityVersion() == generation;
    }
    private static boolean withdraw(LargeFactoryHatchBlockEntity hatch, IGrid grid, AEKey key, long amount) {
        if (amount == 0) return true;
        long actual = hatch.extract(grid, key, amount, Actionable.MODULATE);
        if (actual < 0 || actual > amount) throw new IllegalStateException("Invalid ME extraction receipt");
        if (actual > 0) {
            LargeFactoryAmounts.add(hatch.account().resources, key, actual);
            hatch.ledgerChanged();
        }
        return actual == amount;
    }
    private static void subtractSingle(Map<AEKey, Long> from, AEKey key, long amount) {
        long previous = from.getOrDefault(key, 0L);
        if (previous < amount) throw new IllegalStateException("Factory ownership underflow");
        if (previous == amount) from.remove(key);
        else from.put(key, previous - amount);
    }
    static void subtract(Map<AEKey, Long> from, Map<AEKey, Long> amounts) {
        for (var entry : amounts.entrySet()) {
            long previous = from.getOrDefault(entry.getKey(), 0L);
            if (previous < entry.getValue()) throw new IllegalStateException("Factory ownership underflow");
            if (previous == entry.getValue()) from.remove(entry.getKey());
            else from.put(entry.getKey(), previous - entry.getValue());
        }
    }
}
