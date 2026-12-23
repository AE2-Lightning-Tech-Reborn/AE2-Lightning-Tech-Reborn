package com.moakiee.ae2lt.arc.recipe;

import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * O(1) IdentityHashMap index of all loaded ae2lt:arc_processing recipes.
 * Automatically refreshes when the RecipeManager or its recipe collection changes (e.g. /reload).
 */
public final class ArcRecipeIndex {
    private static final Logger LOG = LoggerFactory.getLogger(ArcRecipeIndex.class);

    private static volatile @Nullable RecipeManager lastManager;
    private static volatile int lastRecipeHash;
    private static volatile Snapshot cached = Snapshot.EMPTY;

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
        List<RecipeHolder<ArcProcessingRecipe>> holders =
                manager.getAllRecipesFor(ModRecipeTypes.ARC_PROCESSING_TYPE.get());
        int hash = computeQuickSignature(holders);
        if (manager == lastManager && hash == lastRecipeHash) {
            return cached;
        }
        return rebuild(manager, holders, hash);
    }

    public static void invalidate() {
        lastManager = null;
        lastRecipeHash = 0;
        cached = Snapshot.EMPTY;
    }

    private static int computeQuickSignature(List<RecipeHolder<ArcProcessingRecipe>> holders) {
        int h = holders.size();
        for (int i = 0, n = holders.size(); i < n; i++) {
            RecipeHolder<ArcProcessingRecipe> holder = holders.get(i);
            h = 31 * h + holder.id().hashCode();
            h = 31 * h + System.identityHashCode(holder.value());
        }
        return h;
    }

    private static synchronized Snapshot rebuild(
            RecipeManager manager,
            List<RecipeHolder<ArcProcessingRecipe>> holders,
            int hash
    ) {
        if (manager == lastManager && hash == lastRecipeHash) {
            return cached;
        }

        // Deterministic sort by recipe ResourceLocation so duplicate input blocks resolve deterministically
        List<RecipeHolder<ArcProcessingRecipe>> sorted = new ArrayList<>(holders);
        sorted.sort(Comparator.comparing(RecipeHolder::id));

        Map<Block, ArcProcessingRecipe> byInput = new IdentityHashMap<>();
        Map<Block, ArcProductBehavior> byOutput = new IdentityHashMap<>();
        List<ArcProcessingRecipe> validAll = new ArrayList<>(sorted.size());

        for (RecipeHolder<ArcProcessingRecipe> holder : sorted) {
            ArcProcessingRecipe recipe = holder.value();
            Block input = recipe.resolveInputBlock();
            Block output = recipe.resolveOutputBlock();
            if (input == null || output == null) {
                LOG.warn("Skipping arc_processing recipe {} because input ({}) or output ({}) block is missing.",
                        holder.id(), recipe.inputBlockId(), recipe.outputBlockId());
                continue;
            }
            if (recipe.preheat() != null && recipe.resolveScorchedBlock() == null) {
                LOG.warn("Skipping arc_processing recipe {} because scorched_block ({}) is missing.",
                        holder.id(), recipe.preheat().scorchedBlockId());
                continue;
            }
            if (byInput.containsKey(input)) {
                LOG.warn("Duplicate arc_processing recipe for input block {} (keeping earlier recipe, skipping {}).",
                        recipe.inputBlockId(), holder.id());
                continue;
            }
            byInput.put(input, recipe);
            byOutput.putIfAbsent(output, recipe.productBehavior());
            validAll.add(recipe);
        }

        Snapshot snap = new Snapshot(byInput, byOutput, List.copyOf(validAll));
        lastManager = manager;
        lastRecipeHash = hash;
        cached = snap;
        return snap;
    }
}
