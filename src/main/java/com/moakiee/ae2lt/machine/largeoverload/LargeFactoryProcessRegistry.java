package com.moakiee.ae2lt.machine.largeoverload;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeAdapter;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import com.moakiee.ae2lt.registry.ModBlocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * Internal thread-safe registry backing {@link com.moakiee.ae2lt.api.largefactory.LargeFactoryApi}
 * and the built-in Large Overload Processing Factory processes.
 */
public final class LargeFactoryProcessRegistry {
    public record ProcessEntry(
            ResourceLocation id,
            boolean base,
            boolean firmament,
            boolean builtIn,
            @Nullable Predicate<ItemStack> coreMatcher,
            @Nullable Supplier<ItemStack> displayCore) {
        public boolean requiresCore() {
            return !base && !firmament && coreMatcher != null;
        }
    }

    public record AdapterBinding(
            ResourceLocation processId,
            ResourceLocation recipeTypeId,
            LargeFactoryRecipeAdapter adapter) {
    }

    private static final Map<ResourceLocation, ProcessEntry> PROCESSES = new LinkedHashMap<>();
    private static final Map<ResourceLocation, List<AdapterBinding>> ADAPTERS_BY_TYPE = new LinkedHashMap<>();
    private static final Map<ResourceLocation, Map<ResourceLocation, LargeFactoryRecipeDefinition>> CUSTOM_RECIPES =
            new LinkedHashMap<>();
    private static final Set<ResourceLocation> BUILT_IN_IDS = ConcurrentHashMap.newKeySet();

    static {
        for (var process : LargeFactoryRecipeAccess.Process.values()) {
            ResourceLocation id = process.type();
            BUILT_IN_IDS.add(id);
            if (!process.enabled()) continue;
            boolean firmament = process == LargeFactoryRecipeAccess.Process.FIRMAMENT;
            Predicate<ItemStack> matcher = null;
            Supplier<ItemStack> displayCore = null;
            if (firmament) {
                displayCore = () -> new ItemStack(ModBlocks.FIRMAMENT_CONVERSION_CORE.get());
            } else if (process.hasProcessCore()) {
                matcher = stack -> {
                    var coreItem = LargeFactoryRegistration.PROCESS_CORES.get(process);
                    return coreItem != null && !stack.isEmpty() && stack.is(coreItem.get());
                };
                displayCore = () -> {
                    var coreItem = LargeFactoryRegistration.PROCESS_CORES.get(process);
                    return coreItem == null ? ItemStack.EMPTY : new ItemStack(coreItem.get());
                };
            }
            PROCESSES.put(id, new ProcessEntry(id, process.base(), firmament, true, matcher, displayCore));
        }
    }

    private LargeFactoryProcessRegistry() {
    }

    public static synchronized void registerProcessCore(ResourceLocation processId, ResourceLocation coreItemId) {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(coreItemId, "coreItemId");
        registerProcessCore(processId,
                stack -> !stack.isEmpty() && coreItemId.equals(BuiltInRegistries.ITEM.getKey(stack.getItem())),
                () -> BuiltInRegistries.ITEM.containsKey(coreItemId)
                        ? new ItemStack(BuiltInRegistries.ITEM.get(coreItemId))
                        : ItemStack.EMPTY);
    }

    public static synchronized void registerProcessCore(ResourceLocation processId, Predicate<ItemStack> coreMatcher) {
        registerProcessCore(processId, coreMatcher, null);
    }

    public static synchronized void registerProcessCore(
            ResourceLocation processId,
            Predicate<ItemStack> coreMatcher,
            @Nullable Supplier<ItemStack> displayCore) {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(coreMatcher, "coreMatcher");
        if (BUILT_IN_IDS.contains(processId)) {
            throw new IllegalArgumentException("Cannot override built-in large factory process: " + processId);
        }
        PROCESSES.put(processId, new ProcessEntry(processId, false, false, false, coreMatcher, displayCore));
        LargeFactoryRecipes.invalidate();
    }

    public static synchronized void registerBaseProcess(ResourceLocation processId) {
        Objects.requireNonNull(processId, "processId");
        if (BUILT_IN_IDS.contains(processId)) {
            throw new IllegalArgumentException("Cannot override built-in large factory process: " + processId);
        }
        PROCESSES.put(processId, new ProcessEntry(processId, true, false, false, null, null));
        LargeFactoryRecipes.invalidate();
    }

    public static synchronized boolean unregisterProcess(ResourceLocation processId) {
        Objects.requireNonNull(processId, "processId");
        if (BUILT_IN_IDS.contains(processId)) {
            throw new IllegalArgumentException("Cannot unregister built-in large factory process: " + processId);
        }
        boolean removed = PROCESSES.remove(processId) != null;
        if (removed) {
            ADAPTERS_BY_TYPE.values().forEach(list -> list.removeIf(b -> b.processId().equals(processId)));
            ADAPTERS_BY_TYPE.entrySet().removeIf(e -> e.getValue().isEmpty());
            CUSTOM_RECIPES.remove(processId);
            LargeFactoryRecipes.invalidate();
        }
        return removed;
    }

    public static synchronized void registerRecipeType(
            ResourceLocation processId,
            ResourceLocation recipeTypeId,
            LargeFactoryRecipeAdapter adapter) {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(recipeTypeId, "recipeTypeId");
        Objects.requireNonNull(adapter, "adapter");
        if (!PROCESSES.containsKey(processId)) {
            throw new IllegalArgumentException(
                    "Unknown large factory process " + processId + ". Register the process or core first.");
        }
        var list = ADAPTERS_BY_TYPE.computeIfAbsent(recipeTypeId, ignored -> new ArrayList<>());
        list.removeIf(b -> b.processId().equals(processId));
        list.add(new AdapterBinding(processId, recipeTypeId, adapter));
        LargeFactoryRecipes.invalidate();
    }

    public static synchronized boolean unregisterRecipeType(
            ResourceLocation processId,
            ResourceLocation recipeTypeId) {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(recipeTypeId, "recipeTypeId");
        var list = ADAPTERS_BY_TYPE.get(recipeTypeId);
        if (list == null) return false;
        boolean removed = list.removeIf(b -> b.processId().equals(processId));
        if (list.isEmpty()) ADAPTERS_BY_TYPE.remove(recipeTypeId);
        if (removed) LargeFactoryRecipes.invalidate();
        return removed;
    }

    public static synchronized void addCustomRecipe(
            ResourceLocation processId,
            LargeFactoryRecipeDefinition recipe) {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(recipe, "recipe");
        if (!PROCESSES.containsKey(processId)) {
            throw new IllegalArgumentException(
                    "Unknown large factory process " + processId + ". Register the process or core first.");
        }
        CUSTOM_RECIPES.computeIfAbsent(processId, ignored -> new LinkedHashMap<>())
                .put(recipe.id(), recipe);
        LargeFactoryRecipes.invalidate();
    }

    public static synchronized boolean removeCustomRecipe(
            ResourceLocation processId,
            ResourceLocation recipeId) {
        Objects.requireNonNull(processId, "processId");
        Objects.requireNonNull(recipeId, "recipeId");
        var map = CUSTOM_RECIPES.get(processId);
        if (map == null) return false;
        boolean removed = map.remove(recipeId) != null;
        if (map.isEmpty()) CUSTOM_RECIPES.remove(processId);
        if (removed) LargeFactoryRecipes.invalidate();
        return removed;
    }

    public static synchronized void clearCustomRecipes(ResourceLocation processId) {
        Objects.requireNonNull(processId, "processId");
        if (CUSTOM_RECIPES.remove(processId) != null) {
            LargeFactoryRecipes.invalidate();
        }
    }

    public static synchronized boolean isRegistered(ResourceLocation processId) {
        return processId != null && PROCESSES.containsKey(processId);
    }

    public static synchronized boolean isBaseProcess(ResourceLocation processId) {
        var entry = PROCESSES.get(processId);
        return entry != null && entry.base();
    }

    public static synchronized boolean isFirmamentProcess(ResourceLocation processId) {
        var entry = PROCESSES.get(processId);
        return entry != null && entry.firmament();
    }

    @Nullable
    public static synchronized ResourceLocation matchProcess(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        for (var entry : PROCESSES.values()) {
            if (entry.requiresCore() && entry.coreMatcher().test(stack)) {
                return entry.id();
            }
        }
        return null;
    }

    public static synchronized int processCoreCount() {
        int count = 0;
        for (var entry : PROCESSES.values()) {
            if (entry.requiresCore()) count++;
        }
        return count;
    }

    public static synchronized ItemStack displayCoreStack(ResourceLocation processId) {
        var entry = PROCESSES.get(processId);
        if (entry == null || entry.displayCore() == null) return ItemStack.EMPTY;
        var stack = entry.displayCore().get();
        return stack == null ? ItemStack.EMPTY : stack;
    }

    public static synchronized Set<ResourceLocation> allProcessIds() {
        return Set.copyOf(PROCESSES.keySet());
    }

    public static synchronized Map<ResourceLocation, List<AdapterBinding>> adapterBindingsSnapshot() {
        var copy = new LinkedHashMap<ResourceLocation, List<AdapterBinding>>();
        for (var entry : ADAPTERS_BY_TYPE.entrySet()) {
            copy.put(entry.getKey(), List.copyOf(entry.getValue()));
        }
        return copy;
    }

    public static synchronized List<Map.Entry<ResourceLocation, LargeFactoryRecipeDefinition>> customRecipesSnapshot() {
        var list = new ArrayList<Map.Entry<ResourceLocation, LargeFactoryRecipeDefinition>>();
        for (var entry : CUSTOM_RECIPES.entrySet()) {
            for (var recipe : entry.getValue().values()) {
                list.add(Map.entry(entry.getKey(), recipe));
            }
        }
        return list;
    }
}
