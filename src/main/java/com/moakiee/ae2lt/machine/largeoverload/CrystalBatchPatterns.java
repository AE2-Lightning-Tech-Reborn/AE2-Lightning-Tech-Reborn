package com.moakiee.ae2lt.machine.largeoverload;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingService;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.crafting.CraftingPlan;
import appeng.crafting.pattern.AEProcessingPattern;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.component.CustomData;

/** One encoded CPU task represents one fluid payment. Its output survives AE2 task serialization. */
public final class CrystalBatchPatterns {
    private CrystalBatchPatterns() { }

    static final String LIMIT = "CrystalLimit";
    static final String PORTIONS = "CrystalPortions";
    static final String STOCK = "CrystalStock";

    static CompoundTag metadata(IPatternDetails pattern) {
        if (!(pattern instanceof AEProcessingPattern processing)) return null;
        var data = processing.getDefinition().get(DataComponents.CUSTOM_DATA);
        if (data == null || !data.contains(LIMIT)) return null;
        var tag = data.copyTag();
        int limit = tag.getInt(LIMIT);
        return tag.hasUUID("FactoryHatch") && tag.contains("FactoryRecipe")
                && (limit == 32 || limit == 64 || limit == 128 || limit == 256) ? tag : null;
    }

    public static boolean useStock(ICraftingService service, AEKey key) {
        for (var pattern : service.getCraftingFor(key)) {
            if (metadata(pattern) != null) return true;
        }
        return false;
    }

    /** The graph prices whole batches, including when a fluid is itself craftable. */
    public static Collection<IPatternDetails> planning(Collection<IPatternDetails> patterns) {
        List<IPatternDetails> result = null;
        int index = 0;
        for (var pattern : patterns) {
            var tag = metadata(pattern);
            if (tag != null) {
                if (result == null) result = new ArrayList<>(patterns);
                result.set(index, task(pattern, tag.getInt(LIMIT), 0));
            }
            index++;
        }
        return result == null ? patterns : result;
    }

    static IPatternDetails task(IPatternDetails source, int portions, long stock) {
        var pattern = (AEProcessingPattern) source;
        var stack = pattern.getDefinition().toStack();
        var output = pattern.getPrimaryOutput();
        var tag = metadata(pattern);
        long base = output.amount() / Math.max(1, tag.getInt(PORTIONS));
        var product = new GenericStack(output.what(), stock > 0 ? stock : Math.multiplyExact(base, portions));
        AEProcessingPattern.encode(stack, stock > 0 ? List.of(product) : pattern.getSparseInputs(), List.of(product));
        tag.putInt(PORTIONS, portions);
        if (stock > 0) tag.putBoolean(STOCK, true);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return new AEProcessingPattern(AEItemKey.of(stack));
    }

    // AE2 normally ignores existing stock of the root. Here the CPU must forward that stock
    // to the requester as well, including when no new batch is necessary.
    public static void finish(CraftingPlan plan, ICraftingService service) {
        if (plan == null) return;
        var root = plan.finalOutput();
        long stock = Math.min(plan.usedItems().get(root.what()), root.amount());
        var tasks = plan.patternTimes();
        List<IPatternDetails> batches = null;
        for (var task : tasks.keySet()) {
            var tag = metadata(task);
            if (tag == null || !tag.contains(PORTIONS) || tag.getBoolean(STOCK)) continue;
            if (batches == null) batches = new ArrayList<>();
            batches.add(task);
        }
        if (batches != null) trimTails(plan, batches);
        if (stock > 0) {
            for (var pattern : service.getCraftingFor(root.what())) {
                if (metadata(pattern) != null) {
                    tasks.put(task(pattern, 0, stock), 1L);
                    break;
                }
            }
        }
    }

    private static void trimTails(CraftingPlan plan, List<IPatternDetails> batches) {
        var demand = demand(plan);
        var tasks = plan.patternTimes();
        for (var pattern : batches) {
            var tag = metadata(pattern);
            var output = pattern.getPrimaryOutput();
            long needed = demand.getOrDefault(output.what(), 0L);
            int limit = tag.getInt(LIMIT);
            long base = output.amount() / limit;
            long portions = Math.min(Math.multiplyExact(tasks.get(pattern), limit),
                    Math.ceilDiv(Math.max(0L, needed), base));
            demand.put(output.what(), Math.max(0L, needed - Math.multiplyExact(portions, base)));
            tasks.remove(pattern);
            addTasks(tasks, pattern, portions, limit);
        }
    }

    static void addTasks(Map<IPatternDetails, Long> tasks, IPatternDetails source, long portions, int limit) {
        if (portions >= limit) tasks.merge(task(source, limit, 0), portions / limit, Math::addExact);
        int tail = (int) (portions % limit);
        if (tail > 0) tasks.merge(task(source, tail, 0), 1L, Math::addExact);
    }

    private static Map<AEKey, Long> demand(CraftingPlan plan) {
        var result = new HashMap<AEKey, Long>();
        result.put(plan.finalOutput().what(), plan.finalOutput().amount());
        for (var item : plan.usedItems()) result.merge(item.getKey(), -item.getLongValue(), Math::addExact);
        for (var entry : plan.patternTimes().entrySet()) {
            var pattern = entry.getKey();
            for (var input : pattern.getInputs()) {
                var stack = input.getPossibleInputs()[0];
                long amount = Math.multiplyExact(input.getMultiplier(), stack.amount());
                result.merge(stack.what(), Math.multiplyExact(amount, entry.getValue()), Math::addExact);
            }
            if (metadata(pattern) == null) {
                for (var output : pattern.getOutputs()) {
                    result.merge(output.what(), -Math.multiplyExact(output.amount(), entry.getValue()), Math::addExact);
                }
            }
        }
        return result;
    }

    public static IPatternDetails provider(ICraftingService service, IPatternDetails task) {
        var tag = metadata(task);
        if (tag == null || !tag.contains(PORTIONS)) return task;
        for (var candidate : service.getCraftingFor(task.getPrimaryOutput().what())) {
            var base = metadata(candidate);
            if (base != null && !base.contains(PORTIONS) && sameRoute(base, tag)) return candidate;
        }
        return task;
    }

    static boolean sameRoute(CompoundTag first, CompoundTag second) {
        return first.getUUID("FactoryHatch").equals(second.getUUID("FactoryHatch"))
                && first.getString("FactoryRecipe").equals(second.getString("FactoryRecipe"));
    }

    public static int dispatchOrder(IPatternDetails task) {
        var tag = metadata(task);
        if (tag == null || !tag.contains(PORTIONS)) return 0;
        return tag.getBoolean(STOCK) ? -1 : tag.getInt(PORTIONS) < tag.getInt(LIMIT) ? 1 : 0;
    }

    static int portions(IPatternDetails task) {
        var tag = metadata(task);
        return tag == null || !tag.contains(PORTIONS) ? 1 : tag.getInt(PORTIONS);
    }
}
