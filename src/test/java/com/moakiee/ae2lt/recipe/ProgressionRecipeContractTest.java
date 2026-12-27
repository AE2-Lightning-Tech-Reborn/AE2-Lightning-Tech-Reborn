package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class ProgressionRecipeContractTest {
    private static final Path ROOT = Path.of("src/main/resources/data/ae2lt/recipes");

    private static Map<String, List<JsonObject>> byOutput() throws IOException {
        var recipes = new HashMap<String, List<JsonObject>>();
        try (var files = Files.walk(ROOT)) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                var recipe = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
                if (recipe.has("results")) {
                    for (var result : recipe.getAsJsonArray("results")) {
                        index(recipes, recipe, result.getAsJsonObject());
                    }
                } else if (recipe.has("result") && recipe.get("result").isJsonObject()) {
                    index(recipes, recipe, recipe.getAsJsonObject("result"));
                }
            }
        }
        return recipes;
    }

    private static void index(Map<String, List<JsonObject>> recipes, JsonObject recipe, JsonObject result) {
        String id = result.has("id")
                ? result.get("id").getAsString()
                : (result.has("item") ? result.get("item").getAsString() : null);
        if (id != null) {
            recipes.computeIfAbsent(id, k -> new ArrayList<>()).add(recipe);
        }
    }

    private static Map<String, Integer> machineInputs(JsonObject recipe) {
        var result = new HashMap<String, Integer>();
        for (var element : recipe.getAsJsonArray("inputs")) {
            var entry = element.getAsJsonObject();
            var ingredient = entry.getAsJsonObject("ingredient");
            String id = ingredient.has("item") ? ingredient.get("item").getAsString()
                    : ingredient.has("tag") ? "#" + ingredient.get("tag").getAsString()
                    : ingredient.get("items").getAsString();
            result.merge(id, entry.get("count").getAsInt(), Integer::sum);
        }
        assertTrue(recipe.getAsJsonArray("inputs").size() <= 9, recipe.toString());
        return result;
    }

    private static Map<String, Integer> shapedInputs(JsonObject recipe) {
        var counts = new HashMap<String, Integer>();
        var key = recipe.getAsJsonObject("key");
        for (var row : recipe.getAsJsonArray("pattern")) {
            for (char symbol : row.getAsString().toCharArray()) {
                if (symbol == ' ') continue;
                var ingredient = key.getAsJsonObject(String.valueOf(symbol));
                String id = ingredient.has("item") ? ingredient.get("item").getAsString()
                        : "#" + ingredient.get("tag").getAsString();
                counts.merge(id, 1, Integer::sum);
            }
        }
        return counts;
    }

    private static int outputCount(JsonObject recipe) {
        var result = recipe.has("results")
                ? recipe.getAsJsonArray("results").get(0).getAsJsonObject()
                : recipe.getAsJsonObject("result");
        return result.get("count").getAsInt();
    }

    @Test
    void standardComponentsUpgradeThreeAtATimeAndAllCellsHaveBothCraftingRoutes() throws IOException {
        var recipes = byOutput();
        String previous = null;
        for (String tier : List.of("i", "ii", "iii", "iv", "v")) {
            String component = "ae2lt:lightning_cell_component_" + tier;
            var routes = recipes.get(component);
            assertEquals(1, routes.size(), component);
            var recipe = routes.get(0);
            assertEquals("minecraft:crafting_shaped", recipe.get("type").getAsString());
            if (previous != null) {
                assertEquals(3, shapedInputs(recipe).getOrDefault(previous, 0), component);
            }
            previous = component;
        }
        for (String id : List.of("lightning_storage_component_i", "lightning_storage_component_ii",
                "lightning_storage_component_iii", "lightning_storage_component_iv", "lightning_storage_component_v",
                "bulk_lightning_storage_component", "overloaded_filter_component")) {
            var types = recipes.get("ae2lt:" + id).stream().map(r -> r.get("type").getAsString()).sorted().toList();
            assertEquals(List.of("minecraft:crafting_shaped", "minecraft:crafting_shapeless"), types, id);
        }
    }

    @Test
    void tieredIntermediateMaterialsHaveIndependentLatticeAndArcRoutes() throws IOException {
        var recipes = byOutput();

        record Spec(String id, Map<String, Integer> latticeInputs, int latticeYield, int energy, int bolts, String tier,
                    Map<String, Integer> arcInputs, int arcYield) {}

        var specs = List.of(
                new Spec("ae2lt:ordered_matter",
                        Map.of("ae2lt:dense_topological_lattice", 1, "ae2:quartz_glass", 4), 8,
                        2_000_000, 8, "high_voltage",
                        Map.of("ae2lt:ionized_alloy_block", 2, "ae2lt:phase_crystal_block", 1), 8),
                new Spec("ae2lt:programmable_matter",
                        Map.of("ae2lt:entangled_topological_lattice", 2, "ae2lt:lightning_collapse_matrix", 1,
                                "ae2:spatial_pylon", 4), 2,
                        16_000_000, 64, "extreme_high_voltage",
                        Map.of("ae2lt:phase_core_block", 2, "ae2lt:firmament_arc_core_block", 1), 4),
                new Spec("ae2lt:hyperdimensional_matter",
                        Map.of("ae2lt:hyperdimensional_topological_lattice", 1), 64,
                        32_000_000, 128, "extreme_high_voltage",
                        Map.of("ae2lt:celestial_singularity_core_block", 1), 4)
        );

        for (var spec : specs) {
            var routes = recipes.get(spec.id());
            assertEquals(2, routes.size(), spec.id());
            var lattice = routes.stream()
                    .filter(r -> "ae2lt:overload_processing".equals(r.get("type").getAsString())).toList();
            var arc = routes.stream()
                    .filter(r -> "minecraft:crafting_shaped".equals(r.get("type").getAsString())).toList();
            assertEquals(1, lattice.size(), spec.id() + " lattice");
            assertEquals(1, arc.size(), spec.id() + " arc");

            var latRecipe = lattice.get(0);
            assertEquals(spec.latticeInputs(), machineInputs(latRecipe), spec.id() + " lattice inputs");
            assertEquals(spec.latticeYield(), outputCount(latRecipe), spec.id() + " lattice yield");
            assertEquals(spec.energy(), latRecipe.get("totalEnergy").getAsInt(), spec.id() + " energy");
            assertEquals(spec.bolts(), latRecipe.get("lightningCost").getAsInt(), spec.id() + " bolts");
            assertEquals(spec.tier(), latRecipe.get("lightningTier").getAsString(), spec.id() + " tier");

            var arcRecipe = arc.get(0);
            var arcInputs = shapedInputs(arcRecipe);
            assertEquals(spec.arcInputs(), arcInputs, spec.id() + " arc inputs");
            assertEquals(spec.arcYield(), outputCount(arcRecipe), spec.id() + " arc yield");
            assertTrue(arcInputs.keySet().stream().noneMatch(k -> k.endsWith("_topological_lattice")
                    || k.endsWith("_blank") || k.contains("scorched_")), spec.id() + " arc purity");
        }
    }

    @Test
    void assemblyOnlyAuxDevicesOverloadAndCreativeItemsFollowSpec() throws IOException {
        var recipes = byOutput();
        for (String name : List.of("large_overload_core_t4", "tianshu_multidimensional_main_core",
                "matter_warping_matrix_multidimensional_main_core", "module_multidimensional_protection",
                "railgun_module_multidimensional_execution", "infinite_storage_cell")) {
            assertTrue(recipes.getOrDefault("ae2lt:" + name, List.of()).isEmpty(), name);
        }
        for (String name : List.of("tiangong", "magnet_module", "trident_form_module",
                "enchantment_module", "large_overload_core_t2", "energy_module_t3")) {
            var routes = recipes.get("ae2lt:" + name);
            assertEquals(1, routes.size(), name);
            assertEquals("ae2lt:lightning_assembly", routes.get(0).get("type").getAsString(), name);
        }

        // Section 5.2: 4 auxiliary arc devices each have one unified recipe
        var breakerRoutes = recipes.get("ae2lt:arc_breaker");
        assertEquals(1, breakerRoutes.size(), "arc_breaker");
        assertEquals("minecraft:crafting_shaped", breakerRoutes.get(0).get("type").getAsString());
        assertEquals(2, outputCount(breakerRoutes.get(0)));
        assertEquals(Map.of("ae2lt:arc_insulator", 4, "minecraft:redstone", 2, "ae2lt:ordered_matter", 1),
                shapedInputs(breakerRoutes.get(0)));

        var matrixRoutes = recipes.get("ae2lt:instant_discharge_matrix");
        assertEquals(1, matrixRoutes.size(), "instant_discharge_matrix");
        assertEquals("ae2lt:lightning_assembly", matrixRoutes.get(0).get("type").getAsString());
        assertEquals(1, outputCount(matrixRoutes.get(0)));
        assertEquals(Map.of("ae2lt:arc_discharger", 2, "ae2lt:programmable_matter", 1,
                "ae2lt:ultimate_overload_core", 8, "ae2:dense_energy_cell", 16),
                machineInputs(matrixRoutes.get(0)));

        var electrodeRoutes = recipes.get("ae2lt:breakdown_arc_electrode");
        assertEquals(1, electrodeRoutes.size(), "breakdown_arc_electrode");
        assertEquals("ae2lt:lightning_assembly", electrodeRoutes.get(0).get("type").getAsString());
        assertEquals(2, outputCount(electrodeRoutes.get(0)));
        assertEquals(Map.of("ae2lt:arc_positive_electrode", 2, "ae2lt:programmable_matter", 1,
                "minecraft:repeater", 4, "ae2lt:overload_processor", 16),
                machineInputs(electrodeRoutes.get(0)));

        var deflectorRoutes = recipes.get("ae2lt:arc_deflector");
        assertEquals(1, deflectorRoutes.size(), "arc_deflector");
        assertEquals("ae2lt:lightning_assembly", deflectorRoutes.get(0).get("type").getAsString());
        assertEquals(4, outputCount(deflectorRoutes.get(0)));
        var deflectorInputs = machineInputs(deflectorRoutes.get(0));
        assertEquals(Map.of("ae2:spatial_pylon", 4, "ae2lt:hyperdimensional_matter", 1,
                "ae2:quartz_vibrant_glass", 16, "ae2lt:firmament_superconducting_wire", 8), deflectorInputs);
        assertFalse(deflectorInputs.containsKey("ae2lt:hyperdimensional_topological_lattice"));
        assertFalse(deflectorInputs.containsKey("ae2lt:celestial_singularity_core_block"));

        // Section 6.3: 5 overload endgame recipes require lattice + singularity core + programmable_matter
        var expectedEndgameProg = Map.of(
                "tianshu_overload_main_core", 8,
                "matter_warping_matrix_overload_main_core", 12,
                "large_overload_core_t3", 16,
                "module_overload_protection", 4,
                "railgun_module_overload_execution", 4
        );
        for (var entry : expectedEndgameProg.entrySet()) {
            String name = entry.getKey();
            var routes = recipes.get("ae2lt:" + name);
            assertEquals(1, routes.size(), name);
            var inputs = machineInputs(routes.get(0));
            assertTrue(inputs.keySet().containsAll(Set.of("ae2lt:hyperdimensional_topological_lattice",
                    "ae2lt:celestial_singularity_core_block", "ae2lt:programmable_matter")), name);
            assertEquals(entry.getValue(), inputs.get("ae2lt:programmable_matter"), name);
            assertFalse(inputs.containsKey("ae2lt:hyperdimensional_matter"), name);
        }
    }

    @Test
    void quantumTargetsAndFirmamentMarrowHaveUnifiedMachineRecipes() throws IOException {
        var recipes = byOutput();
        var targets = List.of("tianshu_quantum_main_core", "matter_warping_matrix_quantum_main_core",
                "advanced_wireless_overloaded_controller", "overloaded_frequency_card", "bulk_lightning_cell_component",
                "large_overload_casing", "large_overload_frame", "large_overload_controller", "large_overload_core_t1",
                "large_overload_pattern_hatch", "large_overload_expanded_pattern_hatch", "large_overload_crystal_hatch",
                "large_overload_process_core_hatch", "large_overload_energy_hatch", "phase_device_workbench",
                "phase_module", "module_phase_shield", "module_phase_flight", "module_phase_lock",
                "railgun_module_ehv_beam", "energy_module_t2", "railgun_form_module", "constant_mining_module",
                "firmament_marrow");

        for (String name : targets) {
            var routes = recipes.get("ae2lt:" + name);
            boolean structure = name.equals("large_overload_frame") || name.equals("large_overload_casing");
            String machine = structure ? "ae2lt:overload_processing" : "ae2lt:lightning_assembly";
            int variants = name.equals("advanced_wireless_overloaded_controller") ? 2 : 1;
            int expectedCount = structure ? 2 : name.equals("firmament_marrow") ? 4 : 1;

            assertEquals(variants, routes.size(), name);
            for (var recipe : routes) {
                assertEquals(machine, recipe.get("type").getAsString(), name);
                assertEquals(expectedCount, outputCount(recipe), name);
                var inputs = machineInputs(recipe);
                assertTrue(inputs.containsKey("ae2lt:ordered_matter")
                        || inputs.containsKey("ae2lt:programmable_matter"), name);
            }
        }
    }

    @Test
    void jsonMachinePoolsAndShapedPatternsHaveNoConflicts() throws IOException {
        var allRecipes = new ArrayList<Map.Entry<String, JsonObject>>();
        try (var files = Files.walk(ROOT)) {
            for (var path : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String rel = ROOT.relativize(path).toString().replace('\\', '/');
                allRecipes.add(Map.entry(rel, JsonParser.parseString(Files.readString(path)).getAsJsonObject()));
            }
        }

        for (var mods : List.of(Set.<String>of(),
                Set.of("appflux", "apotheosis", "mekanism", "ae2cs", "extendedae", "neoecoae"))) {
            for (String type : List.of("ae2lt:lightning_assembly", "ae2lt:overload_processing",
                    "ae2lt:lightning_simulation", "ae2lt:lightning_transform", "ae2lt:firmament_conversion")) {
                var pool = allRecipes.stream()
                        .filter(e -> type.equals(e.getValue().get("type").getAsString()))
                        .filter(e -> conditionsSatisfied(e.getValue(), mods))
                        .toList();
                for (int i = 0; i < pool.size(); i++) {
                    var target = pool.get(i);
                    var reqItems = rawInputs(target.getValue());
                    String reqFluid = fluidId(target.getValue());
                    long reqFluidAmt = fluidAmount(target.getValue());

                    var supItems = new HashMap<String, Long>();
                    var supFluids = new HashMap<String, Long>();
                    for (int j = 0; j < pool.size(); j++) {
                        if (i == j) continue;
                        var source = pool.get(j).getValue();
                        for (var inp : rawInputs(source).entrySet()) {
                            supItems.merge(inp.getKey(), inp.getValue() * RecipeConflictScanner.INPUT_SCALE, Long::sum);
                        }
                        String sf = fluidId(source);
                        if (sf != null) {
                            supFluids.merge(sf, fluidAmount(source) * RecipeConflictScanner.INPUT_SCALE, Long::sum);
                        }
                    }
                    boolean itemsCovered = reqItems.entrySet().stream()
                            .allMatch(req -> supItems.getOrDefault(req.getKey(), 0L) >= req.getValue());
                    boolean fluidCovered = reqFluid == null
                            || supFluids.getOrDefault(reqFluid, 0L) >= reqFluidAmt;
                    assertFalse(itemsCovered && fluidCovered,
                            "Machine recipe conflict in " + type + " (mods=" + mods + "): " + target.getKey());
                }
            }

            // Shaped crafting pattern uniqueness (including horizontal mirrors)
            var seenPatterns = new HashSet<List<String>>();
            for (var entry : allRecipes) {
                var recipe = entry.getValue();
                if (!"minecraft:crafting_shaped".equals(recipe.get("type").getAsString())
                        || !conditionsSatisfied(recipe, mods)) {
                    continue;
                }
                var grid = canonicalGrid(recipe, false);
                var mirrored = canonicalGrid(recipe, true);
                assertFalse(seenPatterns.contains(grid) || seenPatterns.contains(mirrored),
                        "Duplicate shaped pattern (mods=" + mods + "): " + entry.getKey());
                seenPatterns.add(grid);
            }
        }
    }

    private static boolean conditionsSatisfied(JsonObject recipe, Set<String> loadedMods) {
        if (!recipe.has("conditions")) return true;
        for (JsonElement elem : recipe.getAsJsonArray("conditions")) {
            var cond = elem.getAsJsonObject();
            String type = cond.get("type").getAsString();
            if ("forge:mod_loaded".equals(type) && !loadedMods.contains(cond.get("modid").getAsString())) {
                return false;
            }
            if ("forge:not".equals(type)) {
                var value = cond.getAsJsonObject("value");
                if ("forge:mod_loaded".equals(value.get("type").getAsString())
                        && loadedMods.contains(value.get("modid").getAsString())) {
                    return false;
                }
            }
        }
        return true;
    }

    private static Map<String, Long> rawInputs(JsonObject recipe) {
        var result = new HashMap<String, Long>();
        if (!recipe.has("inputs")) return result;
        for (var element : recipe.getAsJsonArray("inputs")) {
            var entry = element.getAsJsonObject();
            String key = entry.getAsJsonObject("ingredient").toString();
            result.merge(key, entry.get("count").getAsLong(), Long::sum);
        }
        return result;
    }

    private static String fluidId(JsonObject recipe) {
        return recipe.has("inputFluid") ? recipe.getAsJsonObject("inputFluid").get("id").getAsString() : null;
    }

    private static long fluidAmount(JsonObject recipe) {
        return recipe.has("inputFluid") ? recipe.getAsJsonObject("inputFluid").get("amount").getAsLong() : 0L;
    }

    private static List<String> canonicalGrid(JsonObject recipe, boolean mirror) {
        var key = recipe.getAsJsonObject("key");
        var out = new ArrayList<String>();
        for (var rowEl : recipe.getAsJsonArray("pattern")) {
            String row = rowEl.getAsString();
            var sb = new StringBuilder();
            for (int i = 0; i < row.length(); i++) {
                char c = row.charAt(mirror ? row.length() - 1 - i : i);
                sb.append(c == ' ' ? "_" : key.getAsJsonObject(String.valueOf(c)).toString()).append('|');
            }
            out.add(sb.toString());
        }
        return out;
    }
}
