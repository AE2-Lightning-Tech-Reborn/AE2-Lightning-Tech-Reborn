package com.moakiee.ae2lt.api.largefactory;

import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryProcessRegistry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;

/**
 * Public registration API for the Large Overload Processing Factory.
 *
 * <p>Supports two extension models:
 * <ul>
 *   <li><strong>Whole {@code RecipeType} import:</strong> bind any existing or addon {@code RecipeType}
 *       to a base process or a custom process core via {@link #registerRecipeType}.</li>
 *   <li><strong>Process-bound custom recipes:</strong> register a custom process core and attach
 *       dedicated operations (with FE and HV/EHV lightning costs) via {@link #addRecipe}.</li>
 * </ul>
 *
 * <p>Process core bindings should be registered on both client and server (e.g. {@code FMLCommonSetupEvent}
 * or KubeJS {@code StartupEvents}) so the process core hatch validates slots identically on both sides.
 */
public final class LargeFactoryApi {
    private LargeFactoryApi() {
    }

    /**
     * Register a process unlocked by a specific item ID (resolved lazily, safe during KubeJS StartupEvents).
     */
    public static void registerProcessCore(ResourceLocation processId, ResourceLocation coreItemId) {
        LargeFactoryProcessRegistry.registerProcessCore(processId, coreItemId);
    }

    /** KubeJS-friendly overload accepting string resource locations. */
    public static void registerProcessCore(String processId, String coreItemId) {
        registerProcessCore(
                ResourceLocation.parse(Objects.requireNonNull(processId, "processId")),
                ResourceLocation.parse(Objects.requireNonNull(coreItemId, "coreItemId")));
    }

    /** Register a process unlocked by a specific {@link ItemLike}. */
    public static void registerProcessCore(ResourceLocation processId, ItemLike coreItem) {
        Objects.requireNonNull(coreItem, "coreItem");
        registerProcessCore(processId, BuiltInRegistries.ITEM.getKey(coreItem.asItem()));
    }

    /** Register a process unlocked by a custom {@link ItemStack} predicate (e.g. tag or data component check). */
    public static void registerProcessCore(ResourceLocation processId, Predicate<ItemStack> coreMatcher) {
        LargeFactoryProcessRegistry.registerProcessCore(processId, coreMatcher);
    }

    /** Register a base process that is always available on T1-T4 cores without installing a process core. */
    public static void registerBaseProcess(ResourceLocation processId) {
        LargeFactoryProcessRegistry.registerBaseProcess(processId);
    }

    /** KubeJS-friendly overload accepting a string resource location. */
    public static void registerBaseProcess(String processId) {
        registerBaseProcess(ResourceLocation.parse(Objects.requireNonNull(processId, "processId")));
    }

    /**
     * Unregister a previously registered external process together with its adapters and custom recipes.
     * Built-in AE2LT processes cannot be removed.
     */
    public static boolean unregisterProcess(ResourceLocation processId) {
        return LargeFactoryProcessRegistry.unregisterProcess(processId);
    }

    /**
     * Import every recipe from {@code recipeTypeId} under {@code processId} using {@code adapter}.
     * The process must already be registered (either built-in or via {@link #registerProcessCore} /
     * {@link #registerBaseProcess}).
     */
    public static void registerRecipeType(
            ResourceLocation processId,
            ResourceLocation recipeTypeId,
            LargeFactoryRecipeAdapter adapter) {
        LargeFactoryProcessRegistry.registerRecipeType(processId, recipeTypeId, adapter);
    }

    /** KubeJS-friendly overload accepting string resource locations. */
    public static void registerRecipeType(
            String processId,
            String recipeTypeId,
            LargeFactoryRecipeAdapter adapter) {
        registerRecipeType(
                ResourceLocation.parse(Objects.requireNonNull(processId, "processId")),
                ResourceLocation.parse(Objects.requireNonNull(recipeTypeId, "recipeTypeId")),
                adapter);
    }

    /** Convenience helper to import any {@code AbstractCookingRecipe} type with default 1 HV lightning. */
    public static void registerCookingRecipeType(String processId, String recipeTypeId, long baseEnergy) {
        registerRecipeType(processId, recipeTypeId, LargeFactoryRecipeAdapter.cooking(baseEnergy));
    }

    /** Convenience helper to import any {@code AbstractCookingRecipe} type with explicit HV/EHV lightning. */
    public static void registerCookingRecipeType(
            String processId, String recipeTypeId, long baseEnergy, long highVoltage, long extremeHighVoltage) {
        registerRecipeType(processId, recipeTypeId,
                LargeFactoryRecipeAdapter.cooking(baseEnergy, highVoltage, extremeHighVoltage));
    }

    /** Convenience helper to import any {@code SingleItemRecipe} type with default 1 HV lightning. */
    public static void registerSingleItemRecipeType(String processId, String recipeTypeId, long baseEnergy) {
        registerRecipeType(processId, recipeTypeId, LargeFactoryRecipeAdapter.singleItem(baseEnergy));
    }

    /** Convenience helper to import any {@code SingleItemRecipe} type with explicit HV/EHV lightning. */
    public static void registerSingleItemRecipeType(
            String processId, String recipeTypeId, long baseEnergy, long highVoltage, long extremeHighVoltage) {
        registerRecipeType(processId, recipeTypeId,
                LargeFactoryRecipeAdapter.singleItem(baseEnergy, highVoltage, extremeHighVoltage));
    }

    /** Remove a previously registered {@code RecipeType} adapter binding. */
    public static boolean unregisterRecipeType(ResourceLocation processId, ResourceLocation recipeTypeId) {
        return LargeFactoryProcessRegistry.unregisterRecipeType(processId, recipeTypeId);
    }

    /**
     * Add a dedicated recipe bound to {@code processId}. Replaces any previous custom recipe with the
     * same {@link LargeFactoryRecipeDefinition#id()} under that process.
     */
    public static void addRecipe(ResourceLocation processId, LargeFactoryRecipeDefinition recipe) {
        LargeFactoryProcessRegistry.addCustomRecipe(processId, recipe);
    }

    /** Builder overload for registering a process-bound custom recipe. */
    public static void addRecipe(
            ResourceLocation processId,
            ResourceLocation recipeId,
            Consumer<LargeFactoryRecipeDefinition.Builder> configurator) {
        Objects.requireNonNull(configurator, "configurator");
        var builder = LargeFactoryRecipeDefinition.builder(recipeId);
        configurator.accept(builder);
        addRecipe(processId, builder.build());
    }

    /** KubeJS-friendly builder overload accepting string resource locations. */
    public static void addRecipe(
            String processId,
            String recipeId,
            Consumer<LargeFactoryRecipeDefinition.Builder> configurator) {
        addRecipe(
                ResourceLocation.parse(Objects.requireNonNull(processId, "processId")),
                ResourceLocation.parse(Objects.requireNonNull(recipeId, "recipeId")),
                configurator);
    }

    /** Remove a single process-bound custom recipe. */
    public static boolean removeRecipe(ResourceLocation processId, ResourceLocation recipeId) {
        return LargeFactoryProcessRegistry.removeCustomRecipe(processId, recipeId);
    }

    /** Remove all process-bound custom recipes under {@code processId} (useful on KubeJS recipe reloads). */
    public static void clearCustomRecipes(ResourceLocation processId) {
        LargeFactoryProcessRegistry.clearCustomRecipes(processId);
    }

    /** KubeJS-friendly overload accepting a string resource location. */
    public static void clearCustomRecipes(String processId) {
        clearCustomRecipes(ResourceLocation.parse(Objects.requireNonNull(processId, "processId")));
    }

    public static boolean isRegisteredProcess(ResourceLocation processId) {
        return LargeFactoryProcessRegistry.isRegistered(processId);
    }

    public static boolean isProcessCore(ItemStack stack) {
        return LargeFactoryProcessRegistry.matchProcess(stack) != null;
    }

    public static int registeredProcessCoreCount() {
        return LargeFactoryProcessRegistry.processCoreCount();
    }

    public static Set<ResourceLocation> registeredProcesses() {
        return LargeFactoryProcessRegistry.allProcessIds();
    }
}
