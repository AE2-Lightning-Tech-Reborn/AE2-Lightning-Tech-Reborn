package com.moakiee.ae2lt.arc.recipe;

import net.minecraft.core.registries.BuiltInRegistries;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Immutable index of effective arc recipes for one recipe-manager generation.
 * Automatically refreshes when a RecipeManager's recipe collection changes (e.g. /reload),
 * and isolates ServerLevel vs ClientLevel RecipeManagers cleanly via WeakHashMap so
 * singleplayer integrated servers never thrash the cache.
 */
public final class ArcRecipeIndex {
    private static final Logger LOG = LoggerFactory.getLogger(ArcRecipeIndex.class);

    private record CacheEntry(Object source, Snapshot snapshot) {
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
        var source = manager.getRecipes();
        synchronized (LOCK) {
            CacheEntry entry = CACHE.get(manager);
            if (entry != null && entry.source() == source) {
                return entry.snapshot();
            }
            Snapshot rebuilt = buildSnapshot(manager.getAllRecipesFor(ModRecipeTypes.ARC_PROCESSING_TYPE.get()));
            CACHE.put(manager, new CacheEntry(source, rebuilt));
            return rebuilt;
        }
    }

    public static void invalidate() {
        synchronized (LOCK) {
            CACHE.clear();
        }
    }

    private static Snapshot buildSnapshot(List<RecipeHolder<ArcProcessingRecipe>> holders) {
        var entries = new ArrayList<>(holders.stream().map(h -> new ArcCatalog.Entry(h.id(), h.value().program())).toList());
        entries.addAll(ArcScripts.definitions());
        var valid = ArcCatalog.resolve(entries, BuiltInRegistries.BLOCK::containsKey, BuiltInRegistries.ITEM::containsKey,
                ArcScripts::hasTick, ArcScripts::hasCommit, LOG::error);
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
