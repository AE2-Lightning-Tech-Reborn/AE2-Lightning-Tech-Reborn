package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * O(1) IdentityHashMap index of all loaded ae2lt:arc_processing recipes.
 */
public final class ArcRecipeIndex {
    private static final Logger LOG = LoggerFactory.getLogger(ArcRecipeIndex.class);

    private record CacheEntry(int signature, Snapshot snapshot) {
    }

    private static final Object LOCK = new Object();
    private static final Map<RecipeManager, CacheEntry> CACHE = new WeakHashMap<>();

    public record Snapshot(
            Map<Block, ArcProcessingRecipe> byInputBlock,
            Map<Block, ArcProductBehavior> productBehaviors,
            List<ArcProcessingRecipe> all
    ) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), List.of());
    }

    private ArcRecipeIndex() {
    }

    public static Snapshot get(Level level) {
        return get(level.getRecipeManager());
    }

    public static Snapshot get(RecipeManager manager) {
        List<ArcProcessingRecipe> recipes =
                manager.getAllRecipesFor(ModRecipeTypes.ARC_PROCESSING_TYPE.get());
        int hash = computeQuickSignature(recipes);
        synchronized (LOCK) {
            CacheEntry entry = CACHE.get(manager);
            if (entry != null && entry.signature() == hash) {
                return entry.snapshot();
            }
            Snapshot rebuilt = buildSnapshot(recipes);
            CACHE.put(manager, new CacheEntry(hash, rebuilt));
            return rebuilt;
        }
    }

    public static void invalidate() {
        synchronized (LOCK) {
            CACHE.clear();
        }
    }

    private static int computeQuickSignature(List<ArcProcessingRecipe> recipes) {
        int h = recipes.size();
        for (int i = 0, n = recipes.size(); i < n; i++) {
            ArcProcessingRecipe recipe = recipes.get(i);
            h = 31 * h + recipe.getId().hashCode();
            h = 31 * h + System.identityHashCode(recipe);
        }
        return h;
    }

    private static Snapshot buildSnapshot(List<ArcProcessingRecipe> recipes) {
        List<ArcProcessingRecipe> sorted = new ArrayList<>(recipes);
        sorted.sort(Comparator.comparing(ArcProcessingRecipe::getId));

        Map<Block, ArcProcessingRecipe> byInput = new IdentityHashMap<>();
        Map<Block, ArcProductBehavior> byOutput = new IdentityHashMap<>();
        List<ArcProcessingRecipe> validAll = new ArrayList<>(sorted.size());

        for (ArcProcessingRecipe recipe : sorted) {
            Block input = recipe.resolveInputBlock();
            Block output = recipe.resolveOutputBlock();
            if (input == null || output == null) {
                LOG.warn("Skipping arc_processing recipe {} because input ({}) or output ({}) block is missing.",
                        recipe.getId(), recipe.inputBlockId(), recipe.outputBlockId());
                continue;
            }
            if (recipe.preheat() != null && recipe.resolveScorchedBlock() == null) {
                LOG.warn("Skipping arc_processing recipe {} because scorched_block ({}) is missing.",
                        recipe.getId(), recipe.preheat().scorchedBlockId());
                continue;
            }
            if (byInput.containsKey(input)) {
                LOG.warn("Duplicate arc_processing recipe for input block {} (keeping earlier recipe, skipping {}).",
                        recipe.inputBlockId(), recipe.getId());
                continue;
            }
            byInput.put(input, recipe);
            byOutput.putIfAbsent(output, recipe.productBehavior());
            validAll.add(recipe);
        }

        return new Snapshot(byInput, byOutput, List.copyOf(validAll));
    }
}
