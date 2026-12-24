package com.moakiee.ae2lt.machine.largeoverload;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.function.BiFunction;
import java.util.function.ToLongFunction;

import appeng.api.config.Actionable;
import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.crafting.pattern.AEProcessingPattern;
import com.moakiee.thunderbolt.core.crafting.support.CraftingProviderRevision;

/** Only unpushed tasks own fluid reservations. Paid outputs live in the hatch ledger or CPU returns. */
public final class CrystalBatchReplan {
    private ICraftingService service;
    private long revision;
    private boolean checked;
    private boolean noCrystalTasks;

    public <T> boolean update(IGrid grid, IActionSource source, ListCraftingInventory inventory,
            Map<IPatternDetails, T> tasks, ToLongFunction<T> count, BiFunction<IPatternDetails, Long, T> create) {
        if (noCrystalTasks || grid == null || tasks.isEmpty()) return false;
        if (!checked && service == null && tasks.keySet().stream().noneMatch(p -> CrystalBatchPatterns.metadata(p) != null)) {
            noCrystalTasks = true;
            return false;
        }
        var current = grid.getCraftingService();
        long version = current instanceof CraftingProviderRevision tracked
                ? tracked.thunderbolt$getCraftingProviderRevision() : Long.MIN_VALUE;
        if (checked && current == service && revision == version && version != Long.MIN_VALUE) return false;
        revision = version;
        service = current;
        checked = true;

        var previous = new HashSet<IPatternDetails>();
        var portions = new HashMap<IPatternDetails, Long>();
        var replacements = new HashMap<IPatternDetails, Long>();
        var delta = new HashMap<AEKey, Long>();
        boolean changed = false;
        for (var entry : tasks.entrySet()) {
            var task = entry.getKey();
            var tag = CrystalBatchPatterns.metadata(task);
            if (tag == null || !tag.contains(CrystalBatchPatterns.PORTIONS)) continue;
            var target = route(current, (AEProcessingPattern) task);
            if (target == null) continue;
            var targetTag = CrystalBatchPatterns.metadata(target);
            changed |= !CrystalBatchPatterns.sameRoute(tag, targetTag)
                    || tag.getInt(CrystalBatchPatterns.LIMIT) != targetTag.getInt(CrystalBatchPatterns.LIMIT);
            previous.add(task);
            long copies = count.applyAsLong(entry.getValue());
            if (tag.getBoolean(CrystalBatchPatterns.STOCK)) {
                replacements.put(CrystalBatchPatterns.task(target, 0, task.getPrimaryOutput().amount()), copies);
                continue;
            }
            portions.merge(target, Math.multiplyExact(copies, CrystalBatchPatterns.portions(task)), Math::addExact);
            var fluid = target.getSparseInputs().getFirst();
            delta.merge(fluid.what(), -Math.multiplyExact(copies, fluid.amount()), Math::addExact);
        }
        if (!changed) return false;
        portions.forEach((target, units) -> {
            int limit = CrystalBatchPatterns.metadata(target).getInt(CrystalBatchPatterns.LIMIT);
            CrystalBatchPatterns.addTasks(replacements, target, units, limit);
            var fluid = ((AEProcessingPattern) target).getSparseInputs().getFirst();
            delta.merge(fluid.what(), Math.multiplyExact(Math.ceilDiv(units, limit), fluid.amount()), Math::addExact);
        });
        var storage = grid.getStorageService().getInventory();
        for (var cost : delta.entrySet()) {
            long extra = cost.getValue();
            if (extra <= 0) continue;
            var key = cost.getKey();
            // Count previous partial receipts already held by this CPU on a retry or reload.
            long reserved = 0;
            for (var entry : tasks.entrySet()) {
                for (var input : entry.getKey().getInputs()) {
                    var stack = input.getPossibleInputs()[0];
                    if (key.equals(stack.what())) {
                        long perCopy = Math.multiplyExact(stack.amount(), input.getMultiplier());
                        reserved = Math.addExact(reserved, Math.multiplyExact(perCopy, count.applyAsLong(entry.getValue())));
                    }
                }
            }
            long missing = extra - Math.max(0, inventory.list.get(key) - reserved);
            if (missing <= 0) continue;
            long received = storage.extract(key, missing, Actionable.MODULATE, source);
            if (received > 0) inventory.insert(key, received, Actionable.MODULATE);
            if (received < missing) {
                checked = false;
                return false;
            }
        }
        var next = new HashMap<IPatternDetails, T>();
        replacements.forEach((pattern, amount) -> next.put(pattern, create.apply(pattern, amount)));
        previous.forEach(tasks::remove);
        tasks.putAll(next);
        delta.forEach((key, amount) -> {
            if (amount >= 0) return;
            long released = inventory.extract(key, -amount, Actionable.MODULATE);
            long accepted = storage.insert(key, released, Actionable.MODULATE, source);
            if (accepted < released) inventory.insert(key, released - accepted, Actionable.MODULATE);
        });
        return true;
    }

    private static AEProcessingPattern route(ICraftingService service, AEProcessingPattern task) {
        var output = task.getPrimaryOutput();
        var tag = CrystalBatchPatterns.metadata(task);
        int portions = CrystalBatchPatterns.portions(task);
        AEProcessingPattern alternate = null;
        for (var pattern : service.getCraftingFor(output.what())) {
            var other = CrystalBatchPatterns.metadata(pattern);
            if (other == null || !other.getString("FactoryRecipe").equals(tag.getString("FactoryRecipe"))) continue;
            var base = (AEProcessingPattern) pattern;
            if (portions != 0 && (!base.getSparseInputs().equals(task.getSparseInputs())
                    || output.amount() != base.getPrimaryOutput().amount() * portions)) continue;
            if (CrystalBatchPatterns.sameRoute(tag, other)) return base;
            if (alternate == null || other.getInt(CrystalBatchPatterns.LIMIT)
                    > CrystalBatchPatterns.metadata(alternate).getInt(CrystalBatchPatterns.LIMIT)) alternate = base;
        }
        return alternate;
    }
}
