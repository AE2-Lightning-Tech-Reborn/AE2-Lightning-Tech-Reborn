package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Collection;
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
    private static final Map<RecipeMap, CacheEntry> CACHE = new WeakHashMap<>();
    private static volatile RecipeMap clientRecipeMap = RecipeMap.EMPTY;

    public record Snapshot(
            Map<Block, ArcProcessingRecipe> byInputBlock,
            Map<Block, ArcProductBehavior> productBehaviors,
            List<ArcProcessingRecipe> all
    ) {
        static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of(), List.of());
    }

    private ArcRecipeIndex() {
    }

    public static void setClientRecipes(RecipeMap recipes) {
        clientRecipeMap = recipes != null ? recipes : RecipeMap.EMPTY;
    }

    public static Snapshot get(Level level) {
        if (level instanceof ServerLevel serverLevel) {
            return get(serverLevel.recipeAccess());
        }
        return get(clientRecipeMap);
    }

    public static Snapshot get(RecipeManager manager) {
        return get(manager.recipeMap());
    }

    public static Snapshot get(RecipeMap recipeMap) {
        Collection<RecipeHolder<ArcProcessingRecipe>> holders =
                recipeMap.byType(ModRecipeTypes.ARC_PROCESSING_TYPE.get());
        int hash = computeQuickSignature(holders);
        synchronized (LOCK) {
            CacheEntry entry = CACHE.get(recipeMap);
            if (entry != null && entry.signature() == hash) {
                return entry.snapshot();
            }
            Snapshot rebuilt = buildSnapshot(holders);
            CACHE.put(recipeMap, new CacheEntry(hash, rebuilt));
            return rebuilt;
        }
    }

    public static void invalidate() {
        synchronized (LOCK) {
            CACHE.clear();
        }
    }

    private static int computeQuickSignature(Collection<RecipeHolder<ArcProcessingRecipe>> holders) {
        int h = holders.size();
        for (RecipeHolder<ArcProcessingRecipe> holder : holders) {
            h = 31 * h + holder.id().hashCode();
            h = 31 * h + System.identityHashCode(holder.value());
        }
        return h;
    }

    private static Snapshot buildSnapshot(Collection<RecipeHolder<ArcProcessingRecipe>> holders) {
        List<RecipeHolder<ArcProcessingRecipe>> sorted = new ArrayList<>(holders);
        sorted.sort(Comparator.comparing(holder -> holder.id().identifier()));

        Map<Block, ArcProcessingRecipe> byInput = new IdentityHashMap<>();
        Map<Block, ArcProductBehavior> byOutput = new IdentityHashMap<>();
        List<ArcProcessingRecipe> validAll = new ArrayList<>(sorted.size());

        for (RecipeHolder<ArcProcessingRecipe> holder : sorted) {
            ArcProcessingRecipe recipe = holder.value();
            Block input = recipe.resolveInputBlock();
            Block output = recipe.resolveOutputBlock();
            if (input == null || output == null) {
                LOG.warn("Skipping arc_processing recipe {} because input ({}) or output ({}) block is missing.",
                        holder.id().identifier(), recipe.inputBlockId(), recipe.outputBlockId());
                continue;
            }
            if (recipe.preheat() != null && recipe.resolveScorchedBlock() == null) {
                LOG.warn("Skipping arc_processing recipe {} because scorched_block ({}) is missing.",
                        holder.id().identifier(), recipe.preheat().scorchedBlockId());
                continue;
            }
            if (byInput.containsKey(input)) {
                LOG.warn("Duplicate arc_processing recipe for input block {} (keeping earlier recipe, skipping {}).",
                        recipe.inputBlockId(), holder.id().identifier());
                continue;
            }
            byInput.put(input, recipe);
            byOutput.putIfAbsent(output, recipe.productBehavior());
            validAll.add(recipe);
        }

        return new Snapshot(byInput, byOutput, List.copyOf(validAll));
    }
}
