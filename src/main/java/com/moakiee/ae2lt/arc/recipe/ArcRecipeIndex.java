package com.moakiee.ae2lt.arc.recipe;

import net.minecraft.core.registries.BuiltInRegistries;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * O(1) IdentityHashMap index of all loaded ae2lt:arc_processing recipes.
 * Automatically refreshes when a RecipeManager's recipe collection changes (e.g. /reload),
 * and isolates ServerLevel vs ClientLevel RecipeManagers cleanly via WeakHashMap so
 * singleplayer integrated servers never thrash the cache.
 */
public final class ArcRecipeIndex {
    private static final Logger LOG = LoggerFactory.getLogger(ArcRecipeIndex.class);

    private record CacheEntry(List<RecipeHolder<ArcProcessingRecipe>> signature, Snapshot snapshot) {
    }

    private static final Object LOCK = new Object();
    private static final Map<RecipeManager, CacheEntry> CACHE = new WeakHashMap<>();

    public record Snapshot(
            Map<Block, ArcProcessingRecipe> byInputBlock,
            List<ArcProcessingRecipe> all
    ) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), List.of());
    }

    private ArcRecipeIndex() {
    }

    public static Snapshot get(Level level) {
        return get(level.getRecipeManager());
    }

    public static Snapshot get(RecipeManager manager) {
        List<RecipeHolder<ArcProcessingRecipe>> holders =
                manager.getAllRecipesFor(ModRecipeTypes.ARC_PROCESSING_TYPE.get());
        synchronized (LOCK) {
            CacheEntry entry = CACHE.get(manager);
            if (entry != null && entry.signature().equals(holders)) {
                return entry.snapshot();
            }
            Snapshot rebuilt = buildSnapshot(holders);
            CACHE.put(manager, new CacheEntry(List.copyOf(holders), rebuilt));
            return rebuilt;
        }
    }

    public static void invalidate() {
        synchronized (LOCK) {
            CACHE.clear();
        }
    }

    private static Snapshot buildSnapshot(List<RecipeHolder<ArcProcessingRecipe>> holders) {
        var entries = holders.stream().map(h -> new ArcCatalog.Entry(h.id(), h.value().program())).toList();
        var valid = ArcCatalog.resolve(entries, BuiltInRegistries.BLOCK::containsKey, BuiltInRegistries.ITEM::containsKey,
                id -> false, id -> false, LOG::error);
        Map<Block, ArcProcessingRecipe> inputs = new IdentityHashMap<>();
        List<ArcProcessingRecipe> all = new ArrayList<>();
        for (var entry : valid) {
            var recipe = new ArcProcessingRecipe(entry.id(), entry.program());
            inputs.put(recipe.resolveInputBlock(), recipe);
            all.add(recipe);
        }
        return new Snapshot(Map.copyOf(inputs), List.copyOf(all));
    }
}
