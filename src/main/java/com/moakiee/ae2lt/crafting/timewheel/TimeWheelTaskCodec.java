package com.moakiee.ae2lt.crafting.timewheel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.crafting.runtime.ExecuteLoopPattern;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelTaskQueue.TaskProgress;
import com.moakiee.ae2lt.crafting.timewheel.allocation.ExecutionTaskInputs;
import com.moakiee.thunderbolt.core.crafting.loop.CraftingTaskPersistenceDefinition;
import com.moakiee.thunderbolt.core.crafting.loop.ISeedPreservingCraftingTask;
import com.moakiee.thunderbolt.core.crafting.pattern.PlannedInputPattern;
import com.moakiee.thunderbolt.core.crafting.planner.Sat;

/** Persistent execution tasks. Scheduling links, backoff and live input choices are rebuilt. */
final class TimeWheelTaskCodec {
    private static final String NBT_CRAFTING_PROGRESS = "#craftingProgress";
    private static final String NBT_INPUT_SEED = "#inputSeed";
    private static final String NBT_INITIAL_SEED = "#initialSeed";
    private static final String NBT_OUTPUT_SEED = "#outputSeed";
    private static final String NBT_SEED_CONSUMER = "#seedConsumer";
    private static final String NBT_OUTPUT_SEED_CREDITS = "#outputSeedCredits";
    private static final String NBT_SHARED_OUTPUT_SEED_CREDITS = "#sharedOutputSeedCredits";
    private static final String NBT_CREDIT_CONSUMER = "consumer";
    private static final String NBT_CREDIT_ITEMS = "items";

    private TimeWheelTaskCodec() {}

    static void readTasks(ListTag tags, HolderLookup.Provider registries, @Nullable Level level,
            Map<IPatternDetails, TaskProgress> tasks) {
        if (level == null) return;
        for (int i = 0; i < tags.size(); i++) {
            var item = tags.getCompoundOrEmpty(i);
            long remaining = item.getLongOr(NBT_CRAFTING_PROGRESS, 0L);
            if (remaining <= 0) continue;
            var pattern = AEItemKey.fromTag(com.moakiee.ae2lt.recipe.compat.LegacyValueIo.input(item, registries));
            if (pattern == null) continue;
            var source = PatternDetailsHelper.decodePattern(pattern, level);
            if (source == null) continue;
            var details = restoreTask(source, item, registries);
            var task = tasks.computeIfAbsent(details, TaskProgress::new);
            task.value = Sat.add(task.value, remaining);
        }
    }

    static IPatternDetails restoreTask(IPatternDetails source, CompoundTag item,
            HolderLookup.Provider registries) {
        var details = source;
        // Ordinary patterns cannot own loop credits. Avoid constructing seed counters for them.
        if (source instanceof ISeedPreservingCraftingTask seeded) {
            var consumer = com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.has(item, NBT_SEED_CONSUMER)
                    ? com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(item, NBT_SEED_CONSUMER) : seeded.reusableSeedGroupId();
            var input = readCounter(item.getListOrEmpty(NBT_INPUT_SEED), registries);
            var initial = readCounter(item.getListOrEmpty(NBT_INITIAL_SEED), registries);
            var credits = readSeedCredits(item.getListOrEmpty(NBT_OUTPUT_SEED_CREDITS), registries);
            var shared = readSeedCredits(item.getListOrEmpty(NBT_SHARED_OUTPUT_SEED_CREDITS), registries);
            // Legacy saves assigned all seed returns to the producer. A present but empty
            // routing tag is authoritative: do not also restore the aggregate as a new credit.
            if (consumer != null && !com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(item, NBT_OUTPUT_SEED_CREDITS, Tag.TAG_LIST)
                    && !com.moakiee.ae2lt.recipe.compat.LegacyNbtTypes.contains(item, NBT_SHARED_OUTPUT_SEED_CREDITS, Tag.TAG_LIST)) {
                var output = readCounter(item.getListOrEmpty(NBT_OUTPUT_SEED), registries);
                if (!output.isEmpty()) credits = Map.of(consumer, output);
            }
            if (consumer != null && (!input.isEmpty() || !initial.isEmpty()
                    || !credits.isEmpty() || !shared.isEmpty())) {
                details = new ExecuteLoopPattern(source, consumer, initial, input, credits, shared);
            }
        }
        // Validate legacy slot metadata before merging its progress into the unbound task.
        return ExecutionTaskInputs.unbound(PlannedInputPattern.readFromTag(details, item, registries));
    }

    static ListTag writeTasks(Map<IPatternDetails, TaskProgress> tasks, HolderLookup.Provider registries) {
        var list = new ListTag();
        for (var entry : tasks.entrySet()) {
            var definition = entry.getKey() instanceof CraftingTaskPersistenceDefinition persistent
                    ? persistent.craftingTaskPersistenceDefinition()
                    : entry.getKey().getDefinition();
            var item = new CompoundTag();
            definition.toTag(com.moakiee.ae2lt.recipe.compat.LegacyValueIo.output(item, registries));
            item.putLong(NBT_CRAFTING_PROGRESS, entry.getValue().value);
            if (entry.getKey() instanceof PlannedInputPattern planned) {
                planned.writeToTag(item, registries);
            }
            if (entry.getKey() instanceof ExecuteLoopPattern loopPattern) {
                com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(item, NBT_SEED_CONSUMER, loopPattern.seedConsumerId());
                var initialSeed = loopPattern.initialSeed();
                var inputSeed = loopPattern.inputSeed();
                var outputSeed = loopPattern.outputSeed();
                var outputCredits = loopPattern.outputSeedCredits();
                var sharedOutputCredits = loopPattern.sharedOutputSeedCredits();
                if (!initialSeed.isEmpty()) {
                    item.put(NBT_INITIAL_SEED, writeCounter(initialSeed, registries));
                }
                if (!inputSeed.isEmpty()) {
                    item.put(NBT_INPUT_SEED, writeCounter(inputSeed, registries));
                }
                if (!outputSeed.isEmpty()) {
                    item.put(NBT_OUTPUT_SEED, writeCounter(outputSeed, registries));
                }
                if (!outputCredits.isEmpty()) {
                    item.put(NBT_OUTPUT_SEED_CREDITS,
                            writeSeedCredits(outputCredits, registries));
                }
                if (!sharedOutputCredits.isEmpty()) {
                    item.put(NBT_SHARED_OUTPUT_SEED_CREDITS,
                            writeSeedCredits(sharedOutputCredits, registries));
                }
            }
            list.add(item);
        }
        return list;
    }

    static KeyCounter readCounter(
            ListTag tags, HolderLookup.Provider registries) {
        var result = new KeyCounter();
        readInto(result, tags, registries);
        return result;
    }

    static void readInto(KeyCounter result, ListTag tags, HolderLookup.Provider registries) {
        for (int i = 0; i < tags.size(); i++) {
            var stack = com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readGeneric(registries, tags.getCompoundOrEmpty(i));
            if (stack != null && stack.amount() > 0) result.add(stack.what(), stack.amount());
        }
    }

    static ListTag writeCounter(
            KeyCounter counter, HolderLookup.Provider registries) {
        var result = new ListTag();
        for (var entry : counter) {
            if (entry.getLongValue() > 0) {
                result.add(com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeGeneric(
                        registries, new GenericStack(entry.getKey(), entry.getLongValue())));
            }
        }
        return result;
    }

    private static Map<UUID, KeyCounter> readSeedCredits(
            ListTag tags, HolderLookup.Provider registries) {
        var result = new LinkedHashMap<UUID, KeyCounter>();
        for (int i = 0; i < tags.size(); i++) {
            var creditTag = tags.getCompoundOrEmpty(i);
            if (!com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.has(creditTag, NBT_CREDIT_CONSUMER)) continue;
            var items = readCounter(
                    creditTag.getListOrEmpty(NBT_CREDIT_ITEMS), registries);
            if (!items.isEmpty()) {
                result.put(com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.get(creditTag, NBT_CREDIT_CONSUMER), items);
            }
        }
        return Map.copyOf(result);
    }

    private static ListTag writeSeedCredits(
            Map<UUID, KeyCounter> credits, HolderLookup.Provider registries) {
        var result = new ListTag();
        var consumers = new ArrayList<>(credits.keySet());
        consumers.sort(UUID::compareTo);
        for (var consumer : consumers) {
            var items = credits.get(consumer);
            if (items == null || items.isEmpty()) continue;
            var creditTag = new CompoundTag();
            com.moakiee.ae2lt.recipe.compat.LegacyNbtUuid.put(creditTag, NBT_CREDIT_CONSUMER, consumer);
            creditTag.put(NBT_CREDIT_ITEMS, writeCounter(items, registries));
            result.add(creditTag);
        }
        return result;
    }
}
