package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class ProgressionRecipeContractTest {
    private static final Path ROOT = Path.of("src/main/resources/data/ae2lt/recipe");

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
        if (result.has("id")) {
            recipes.computeIfAbsent(result.get("id").getAsString(), k -> new ArrayList<>()).add(recipe);
        }
    }

    private static String ingredientItemId(JsonElement element) {
        if (element.isJsonPrimitive()) {
            return element.getAsString();
        }
        JsonObject obj = element.getAsJsonObject();
        return obj.has("item") ? obj.get("item").getAsString() : obj.get("items").getAsString();
    }

    @Test
    void standardComponentsUpgradeThreeAtATimeAndAllCellsHaveBothCraftingRoutes() throws IOException {
        var recipes = byOutput();
        String previous = null;
        for (String tier : List.of("i", "ii", "iii", "iv", "v")) {
            String component = "ae2lt:lightning_cell_component_" + tier;
            var routes = recipes.get(component);
            assertEquals(1, routes.size(), component);
            var recipe = routes.getFirst();
            assertEquals("minecraft:crafting_shaped", recipe.get("type").getAsString());
            if (previous != null) {
                int count = 0;
                for (var row : recipe.getAsJsonArray("pattern")) {
                    for (char symbol : row.getAsString().toCharArray()) {
                        var item = recipe.getAsJsonObject("key").get(String.valueOf(symbol));
                        if (previous.equals(ingredientItemId(item))) count++;
                    }
                }
                assertEquals(3, count, component);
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
    void assemblyOnlyAndCreativeItemsHaveNoAlternateRecipes() throws IOException {
        var recipes = byOutput();
        for (String name : List.of("large_overload_core_t4", "tianshu_multidimensional_main_core",
                "matter_warping_matrix_multidimensional_main_core", "module_multidimensional_protection",
                "railgun_module_multidimensional_execution", "infinite_storage_cell")) {
            assertTrue(recipes.getOrDefault("ae2lt:" + name, List.of()).isEmpty(), name);
        }
        for (String name : List.of("tiangong", "magnet_module", "trident_form_module", "mace_form_module",
                "enchantment_module",
                "large_overload_core_t2", "energy_module_t3")) {
            var routes = recipes.get("ae2lt:" + name);
            assertEquals(1, routes.size(), name);
            assertEquals("ae2lt:lightning_assembly", routes.getFirst().get("type").getAsString(), name);
        }
        for (String name : List.of("arc_breaker", "breakdown_arc_electrode", "instant_discharge_matrix", "arc_deflector")) {
            var routes = recipes.get("ae2lt:" + name);
            assertEquals(2, routes.size(), name);
            String type = name.equals("arc_breaker") ? "minecraft:crafting_shaped" : "ae2lt:lightning_assembly";
            assertTrue(routes.stream().allMatch(recipe -> recipe.get("type").getAsString().equals(type)), name);
        }
        for (String name : List.of("tianshu_overload_main_core", "matter_warping_matrix_overload_main_core",
                "large_overload_core_t3", "module_overload_protection", "railgun_module_overload_execution")) {
            var routes = recipes.get("ae2lt:" + name);
            assertEquals(1, routes.size(), name);
            var items = routes.getFirst().getAsJsonArray("inputs").asList().stream()
                    .map(e -> ingredientItemId(e.getAsJsonObject().get("ingredient"))).toList();
            assertTrue(items.containsAll(Set.of("ae2lt:hyperdimensional_topological_lattice",
                    "ae2lt:celestial_singularity_core_block")), name);
        }
    }

    @Test
    void quantumTargetsHaveMatchingMachineAndArcOutputs() throws IOException {
        var recipes = byOutput();
        for (String name : List.of("tianshu_quantum_main_core", "matter_warping_matrix_quantum_main_core",
                "advanced_wireless_overloaded_controller", "overloaded_frequency_card", "bulk_lightning_cell_component",
                "large_overload_casing", "large_overload_frame", "large_overload_controller", "large_overload_core_t1",
                "large_overload_pattern_hatch", "large_overload_expanded_pattern_hatch", "large_overload_crystal_hatch",
                "large_overload_process_core_hatch", "large_overload_energy_hatch", "phase_device_workbench",
                "phase_module", "module_phase_shield", "module_phase_flight", "module_phase_lock",
                "railgun_module_ehv_beam", "energy_module_t2", "railgun_form_module", "constant_mining_module")) {
            var routes = recipes.get("ae2lt:" + name);
            boolean structure = name.equals("large_overload_frame") || name.equals("large_overload_casing");
            String machine = structure ? "ae2lt:overload_processing" : "ae2lt:lightning_assembly";
            int variants = name.equals("advanced_wireless_overloaded_controller") ? 2 : 1;
            for (String type : List.of(machine, "minecraft:crafting_shaped")) {
                var matches = routes.stream().filter(r -> type.equals(r.get("type").getAsString())).toList();
                assertEquals(variants, matches.size(), name);
                for (var recipe : matches) {
                    var result = recipe.has("results") ? recipe.getAsJsonArray("results").get(0).getAsJsonObject()
                            : recipe.getAsJsonObject("result");
                    assertEquals(structure ? 2 : 1, result.get("count").getAsInt(), name);
                }
            }
        }
    }
}
