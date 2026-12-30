package com.moakiee.ae2lt.crafting.big;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.*;

import com.moakiee.ae2lt.blockentity.*;
import com.moakiee.thunderbolt.core.crafting.big.BigCraftingPlanner;
import com.moakiee.thunderbolt.core.crafting.planner.*;
import com.moakiee.thunderbolt.core.storage.big.BigStorageOps;

import net.minecraft.world.level.Level;

import java.math.BigInteger;
import java.util.*;

/**
 * Target-rooted capture of native network patterns, with an optional exact matrix execution route.
 */
public record BigGraphExport(
        CraftGraph<AEKey> graph, Map<AEKey, BigInteger> stock, int recipeCount) {
    public static List<MatrixControllerBlockEntity> matrices(IGrid grid) {
        var result = new ArrayList<MatrixControllerBlockEntity>();
        for (var port : grid.getActiveMachines(MatrixPortBlockEntity.class)) {
            var matrix = port.getController();
            if (port.getGrid() == grid
                    && matrix != null
                    && matrix.isBigCraftingAvailable()
                    && !result.contains(matrix)) result.add(matrix);
        }
        result.sort(Comparator.comparingLong(m -> m.getBlockPos().asLong()));
        return result;
    }

    public static BigGraphExport capture(
            IGrid grid, Level level, AEKey target, IActionSource source) {
        var stock = BigStorageOps.snapshot(grid.getStorageService().getInventory(), source);
        return capture(grid.getCraftingService(), level, target, stock, matrixPatterns(grid));
    }

    private static Set<AEItemKey> matrixPatterns(IGrid grid) {
        var matrixPatterns = new HashSet<AEItemKey>();
        for (var matrix : matrices(grid)) {
            for (var details : matrix.getAvailablePatterns()) {
                PlanningCancellation.check();
                matrixPatterns.add(details.getDefinition());
            }
        }
        return matrixPatterns;
    }

    // Keep the complete stock snapshot for callers of the original export API.
    static BigGraphExport capture(appeng.api.networking.crafting.ICraftingService crafting,
            Level level, AEKey target, Map<AEKey, BigInteger> stock, Set<AEItemKey> matrixPatterns) {
        var snapshot = collect(crafting, level, target, new BigPreviewInventory(stock), matrixPatterns);
        return new Snapshot(snapshot.patterns(), stock, snapshot.truncated()).export(target);
    }

    static Snapshot preview(IGrid grid, Level level, AEKey target, IActionSource source) {
        var inventory = BigPreviewInventory.read(grid.getStorageService().getInventory(), source);
        return collect(grid.getCraftingService(), level, target, inventory, matrixPatterns(grid));
    }

    static Snapshot collect(appeng.api.networking.crafting.ICraftingService crafting, Level level,
            AEKey target, BigPreviewInventory inventory, Set<AEItemKey> matrixPatterns) {
        var craftables = crafting.getCraftables(key -> true);
        inventory.addCraftables(craftables);
        var patterns = new ArrayList<CraftPattern<AEKey>>();
        var options = new ExactRecipeChoices();
        var seen = new HashSet<AEKey>();
        var queue = new ArrayDeque<AEKey>();
        seen.add(target);
        queue.add(target);
        while (!queue.isEmpty()) {
            PlanningCancellation.check();
            var key = queue.removeFirst();
            var definitions = new HashSet<AEItemKey>();
            for (var details : crafting.getCraftingFor(key)) {
                PlanningCancellation.check();
                if (!details.getPrimaryOutput().what().equals(key)
                        || !definitions.add(details.getDefinition())) continue;
                var choices = new ArrayList<List<Map<AEKey, Long>>>();
                boolean valid = true;
                for (var input : details.getInputs()) {
                    var alternatives = new LinkedHashMap<AEKey, Long>();
                    for (var template : input.getPossibleInputs()) {
                        PlanningCancellation.check();
                        if (input.isValid(template.what(), level))
                            alternatives.putIfAbsent(template.what(), template.amount());
                        for (var candidate : inventory.variants(template.what())) {
                            PlanningCancellation.check();
                            if (!alternatives.containsKey(candidate) && input.isValid(candidate, level)
                                    && (craftables.contains(candidate) || inventory.amount(candidate).signum() > 0))
                                alternatives.put(candidate, template.amount());
                        }
                    }
                    var slot = options.slot(alternatives, Math.max(1, input.getMultiplier()), inventory::amount);
                    if (slot.isEmpty()) {
                        valid = false;
                        break;
                    }
                    choices.add(slot);
                }
                if (!valid) continue;
                for (var slots : options.combine(choices)) {
                    PlanningCancellation.check();
                    BigCraftingRecipe recipe = matrixPatterns.contains(details.getDefinition())
                            ? BigMatrixRecipe.capture(details, slots, level) : null;
                    if (recipe == null) recipe = BigProviderRecipe.capture(details, slots, level);
                    if (recipe == null || !recipe.pattern().output().equals(key)) continue;
                    patterns.add(recipe.pattern());
                    if (patterns.size() > 16384)
                        throw new IllegalArgumentException("Too many exact recipe alternatives");
                    for (var input : recipe.pattern().inputs())
                        if (seen.add(input.key())) queue.add(input.key());
                }
            }
        }
        return new Snapshot(List.copyOf(patterns), inventory.reachableStock(seen), options.truncated());
    }

    /** No inventory, grid or world calls after capture. */
    record Snapshot(List<CraftPattern<AEKey>> patterns, Map<AEKey, BigInteger> stock, boolean truncated) {
        BigGraphExport export(AEKey target) {
            var builder = CraftGraph.<AEKey>builder();
            stock.forEach((key, n) -> {
                PlanningCancellation.check();
                if (!key.equals(target)) builder.stockExact(key, n);
            });
            for (var pattern : patterns) {
                PlanningCancellation.check();
                builder.pattern(pattern);
            }
            return new BigGraphExport(builder.build(), stock, patterns.size());
        }

        BigCraftingPlanner.Result<AEKey> plan(AEKey target, BigInteger amount, boolean useV3) {
            var result = BigCraftingPlanner.plan(export(target).graph(), target, amount, stock, useV3);
            if (!truncated || result.executable() || !result.verified()) return result;
            return new BigCraftingPlanner.Result<>(result.program(), result.missing(), false, result.diagnostic());
        }
    }
}
