package com.moakiee.ae2lt.arc;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe;
import com.moakiee.ae2lt.recipe.RecipeConflictScanner;
import com.moakiee.ae2lt.registry.ModRecipeTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_arc")
@PrefixGameTestTemplate(false)
public final class ProgressionRecipeGameTests {
    private static int loaded(String mod, int count) {
        return ModList.get().isLoaded(mod) ? count : 0;
    }

    @GameTest(template = "empty")
    public static void overloadProcessorFollowsExtendedAeConfig(GameTestHelper helper) {
        var level = helper.getLevel();
        var resources = level.getServer().getResourceManager();
        var file = ResourceLocation.parse("ae2lt:recipe/assembler/overload_processor.json");
        helper.assertTrue(resources.getResource(file).isPresent() == ModList.get().isLoaded("extendedae"),
                "The assembler recipe file must only load with ExtendedAE");
        var recipes = level.getRecipeManager();
        var processor = recipes.byKey(ResourceLocation.parse("ae2lt:assembler/overload_processor"));
        var reference = recipes.byKey(ResourceLocation.parse("extendedae:assembler/logic_processor"));
        helper.assertTrue(processor.isPresent() == reference.isPresent(),
                "Overload and logic processors must follow the same assembler setting");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void loadedMachineRecipesDoNotOverlap(GameTestHelper helper) {
        var manager = helper.getLevel().getRecipeManager();
        // Use the actual decoded recipes and tags, excluding borrowed reactions and test packs.
        var bundled = new RecipeManager(helper.getLevel().registryAccess());
        bundled.replaceRecipes(manager.getRecipes().stream()
                .filter(r -> r.id().getNamespace().equals("ae2lt"))
                .filter(r -> ProgressionRecipeGameTests.class.getResource(
                        "/data/ae2lt/recipe/" + r.id().getPath() + ".json") != null)
                .toList());
        int expected = 75 + loaded("appflux", 1) + loaded("apotheosis", 2) + loaded("mekanism", 2)
                + loaded("ae2cs", 2) + loaded("extendedae", 1) + loaded("neoecoae", 1);
        var assembly = bundled.getAllRecipesFor(ModRecipeTypes.LIGHTNING_ASSEMBLY_TYPE.get());
        helper.assertTrue(assembly.size() == expected, "Expected " + expected + " assembly recipes, got " + assembly.size());
        for (var holder : assembly) {
            var inputs = holder.value().getIngredients();
            helper.assertTrue(inputs.size() <= 9 && inputs.stream().allMatch(i -> i.getItems().length > 0),
                    "Invalid assembly inputs " + holder.id());
        }
        var conflicts = RecipeConflictScanner.scan(bundled);
        helper.assertTrue(conflicts.isEmpty(), "Conflicting recipes " + conflicts);
        helper.succeed();
    }

    private static String id(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    private static boolean available(Set<String> stock, Ingredient ingredient) {
        return ingredient.isEmpty() || Arrays.stream(ingredient.getItems()).map(ItemStack::getItem)
                .map(ProgressionRecipeGameTests::id)
                .anyMatch(key -> !key.startsWith("ae2lt:") || stock.contains(key));
    }

    private static void expand(GameTestHelper helper, Set<String> stock, boolean lattice) {
        var level = helper.getLevel();
        int previous;
        do {
            previous = stock.size();
            for (var holder : level.getRecipeManager().getRecipes()) {
                if (!holder.id().getNamespace().equals("ae2lt")) continue;
                var recipe = holder.value();
                if (recipe instanceof ArcProcessingRecipe || recipe.getIngredients().isEmpty()) continue;
                String machine = switch (holder.id().getPath().split("/")[0]) {
                    case "lightning_simulation" -> "ae2lt:lightning_simulation_room";
                    case "lightning_assembly" -> "ae2lt:lightning_assembly_chamber";
                    case "overload_processing" -> "ae2lt:overload_processing_factory";
                    default -> null;
                };
                if (machine != null && !stock.contains(machine)) continue;
                var result = recipe.getResultItem(level.registryAccess());
                if (result.isEmpty()) continue;
                String key = id(result.getItem());
                if (!lattice && key.endsWith("_topological_lattice")) continue;
                if (!stock.contains(key) && recipe.getIngredients().stream().allMatch(i -> available(stock, i))) {
                    stock.add(key);
                }
            }
        } while (previous != stock.size());
    }

    @GameTest(template = "empty")
    public static void bothStartsReachTheArcChain(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager().getRecipes().stream()
                .map(r -> r.value()).filter(ArcProcessingRecipe.class::isInstance)
                .map(ArcProcessingRecipe.class::cast).toList();
        for (boolean lattice : new boolean[]{false, true}) {
            var stock = new HashSet<>(Set.of("ae2lt:overload_crystal", "ae2lt:firmament_dust",
                    "ae2lt:floating_matter", "ae2lt:overload_processor"));
            expand(helper, stock, lattice);
            for (String basic : Set.of("arc_analyzer", "arc_discharger", "arc_conductor", "arc_insulator",
                    "arc_positive_electrode", "arc_negative_electrode")) {
                helper.assertTrue(stock.contains("ae2lt:" + basic), "Unavailable before ignition " + basic);
            }
            for (String advanced : Set.of("ordered_matter", "programmable_matter", "hyperdimensional_matter",
                    "breakdown_arc_electrode", "arc_breaker", "instant_discharge_matrix", "arc_deflector")) {
                helper.assertTrue(stock.contains("ae2lt:" + advanced) == lattice, "Unexpected unlock " + advanced);
            }
            for (String tool : Set.of("tiangong", "magnet_module", "trident_form_module", "mace_form_module",
                    "enchantment_module")) {
                helper.assertTrue(stock.contains("ae2lt:" + tool), "Missing pre-quantum tool " + tool);
            }
            for (String blank : new String[]{"ionized_alloy", "phase_crystal", "phase_core", "firmament_arc", "celestial"}) {
                String input = "ae2lt:" + blank + "_blank";
                helper.assertTrue(stock.contains(input), "Unreachable " + input);
                var arc = recipes.stream().filter(r -> r.program().input().toString().equals(input)).findFirst().orElseThrow();
                helper.assertTrue(stock.add(arc.program().results().get("formed").toString()), "Bypassed " + input);
                expand(helper, stock, lattice);
                switch (blank) {
                    case "ionized_alloy" -> helper.assertTrue(stock.contains("ae2lt:arc_sensor"), "Missing arc unlock arc_sensor");
                    case "phase_crystal" -> {
                        helper.assertTrue(stock.contains("ae2lt:arc_prism"), "Missing basic prism");
                        helper.assertTrue(stock.contains("ae2lt:ordered_matter"), "Missing ordered_matter");
                        helper.assertTrue(stock.contains("ae2lt:arc_breaker"), "Missing arc unlock arc_breaker");
                    }
                    case "phase_core" -> {
                        if (!lattice) {
                            helper.assertTrue(!stock.contains("ae2lt:programmable_matter")
                                    && !stock.contains("ae2lt:instant_discharge_matrix"),
                                    "T3 alone must not unlock programmable_matter or instant_discharge_matrix");
                        }
                    }
                    case "firmament_arc" -> {
                        helper.assertTrue(stock.contains("ae2lt:programmable_matter"), "Missing programmable_matter");
                        helper.assertTrue(stock.contains("ae2lt:instant_discharge_matrix"), "Missing instant_discharge_matrix");
                        helper.assertTrue(stock.contains("ae2lt:breakdown_arc_electrode"), "Missing breakdown_arc_electrode");
                    }
                    default -> {
                        helper.assertTrue(stock.contains("ae2lt:hyperdimensional_matter"), "Missing hyperdimensional_matter");
                        helper.assertTrue(stock.contains("ae2lt:arc_deflector"), "Missing arc_deflector");
                    }
                }
            }
            for (String target : Set.of("large_overload_core_t3", "tianshu_overload_main_core",
                    "matter_warping_matrix_overload_main_core", "module_overload_protection",
                    "railgun_module_overload_execution")) {
                helper.assertTrue(stock.contains("ae2lt:" + target) == lattice, "Unexpected endgame unlock " + target);
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shapedRecipesHaveDistinctPatterns(GameTestHelper helper) {
        var recipes = helper.getLevel().getRecipeManager().getAllRecipesFor(RecipeType.CRAFTING).stream()
                .filter(r -> r.id().getNamespace().equals("ae2lt") && r.value() instanceof ShapedRecipe)
                .toList();
        int expected = 87 - loaded("extendedae", 1);
        helper.assertTrue(recipes.size() == expected, "Expected " + expected + " patterns, got " + recipes.size());
        for (int i = 0; i < recipes.size(); i++) {
            var a = (ShapedRecipe) recipes.get(i).value();
            for (int j = 0; j < i; j++) {
                var b = (ShapedRecipe) recipes.get(j).value();
                if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) continue;
                helper.assertTrue(!matches(a, b, false) && !matches(a, b, true),
                        "Matching patterns " + recipes.get(i).id() + " and " + recipes.get(j).id());
            }
        }
        helper.succeed();
    }

    private static boolean matches(ShapedRecipe a, ShapedRecipe b, boolean mirror) {
        int width = a.getWidth();
        for (int i = 0; i < a.getIngredients().size(); i++) {
            Ingredient left = a.getIngredients().get(i);
            Ingredient right = b.getIngredients().get(mirror ? i + width - 1 - 2 * (i % width) : i);
            if (left.isEmpty() || right.isEmpty()) {
                if (left.isEmpty() != right.isEmpty()) return false;
            } else if (Arrays.stream(left.getItems()).noneMatch(right::test)
                    && Arrays.stream(right.getItems()).noneMatch(left::test)) {
                return false;
            }
        }
        return true;
    }
}
