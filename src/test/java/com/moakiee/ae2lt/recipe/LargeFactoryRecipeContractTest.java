package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class LargeFactoryRecipeContractTest {
    private static final Path ROOT = Path.of("src/main/resources/data/ae2lt/recipe");

    private static JsonObject read(String name) throws IOException {
        return JsonParser.parseString(Files.readString(ROOT.resolve(name + ".json"))).getAsJsonObject();
    }

    private static String ingredientItemId(JsonElement element) {
        return element.isJsonPrimitive() ? element.getAsString() : element.getAsJsonObject().get("item").getAsString();
    }

    private static Map<String, Integer> inputs(JsonObject recipe) {
        var result = new HashMap<String, Integer>();
        for (var element : recipe.getAsJsonArray("inputs")) {
            var entry = element.getAsJsonObject();
            String id = ingredientItemId(entry.get("ingredient"));
            assertNull(result.put(id, entry.get("count").getAsInt()), id);
        }
        assertTrue(result.size() <= 9);
        return result;
    }

    @Test
    void processingCoreCostsAndDependencies() throws IOException {
        int[] energy = {96, 128, 256};
        int[] bolts = {1024, 2048, 16384};
        int[] matrices = {10, 64, 96};
        for (int i = 0; i < 3; i++) {
            String name = "large_overload_core_t" + (i + 1);
            var recipe = read("lightning_assembly/" + name);
            assertEquals("ae2lt:" + name, recipe.getAsJsonObject("result").get("id").getAsString());
            assertEquals(energy[i] * 1_000_000, recipe.get("totalEnergy").getAsInt());
            assertEquals(bolts[i], recipe.get("lightningCost").getAsInt());
            assertEquals("extreme_high_voltage", recipe.get("lightningTier").getAsString());
            var items = inputs(recipe);
            assertEquals(matrices[i], items.get("ae2lt:lightning_collapse_matrix"));
            if (i == 0) {
                assertEquals(8, items.get("ae2lt:overload_processing_factory"));
                assertEquals(8, items.get("ae2lt:programmable_matter"));
                continue;
            }
            assertEquals(2, items.get("ae2lt:large_overload_core_t" + i));
            String tier = i == 1 ? "quantum" : "overload";
            assertEquals(1, items.get("ae2lt:tianshu_" + tier + "_main_core"));
            assertEquals(1, items.get("ae2lt:matter_warping_matrix_" + tier + "_main_core"));
            if (i == 1) {
                assertEquals(32, items.get("ae2lt:firmament_arc_core_block"));
                assertEquals(32, items.get("ae2lt:phase_core_block"));
                assertEquals(4, items.get("ae2lt:entangled_topological_lattice"));
            } else {
                assertEquals(16, items.get("ae2lt:celestial_singularity_core_block"));
                assertEquals(2, items.get("ae2lt:hyperdimensional_topological_lattice"));
                assertEquals(16, items.get("ae2lt:programmable_matter"));
            }
        }
    }

    @Test
    void processCoresRequireBothRoutesAndOnlyTheirOwnAddon() throws IOException {
        var mods = Map.of("integrated_workstation", "neoecoae", "crystal_assembler", "extendedae",
                "crystal_aggregator", "ae2cs", "crystal_pulverizer", "ae2cs",
                "crystal_infuser", "ae2cs", "pulse_centrifuge", "ae2cs", "resonating_aggregator_factory", "ae2cs");
        var versioned = Set.of("crystal_infuser", "pulse_centrifuge", "resonating_aggregator_factory");
        for (String kind : List.of("simulation", "assembly", "catalyzer", "integrated_workstation",
                "crystal_assembler", "crystal_aggregator", "crystal_pulverizer",
                "crystal_infuser", "pulse_centrifuge", "resonating_aggregator_factory")) {
            String name = "large_factory_" + kind + "_process_core";
            var recipe = read("lightning_assembly/" + name);
            var items = inputs(recipe);
            assertTrue(items.keySet().containsAll(Set.of("ae2lt:firmament_arc_core_block", "ae2lt:phase_core_block",
                    "ae2lt:lightning_collapse_matrix", "ae2lt:entangled_topological_lattice")));
            assertEquals(mods.containsKey(kind), recipe.has("neoforge:conditions"));
            if (mods.containsKey(kind)) {
                var conditions = recipe.getAsJsonArray("neoforge:conditions");
                assertEquals(versioned.contains(kind) ? 2 : 1, conditions.size());
                if (versioned.contains(kind)) {
                    var exists = conditions.get(1).getAsJsonObject();
                    assertEquals("neoforge:registered", exists.get("type").getAsString());
                    assertEquals("ae2lt:" + name, exists.get("value").getAsString());
                    assertEquals("ae2lt:" + name, recipe.getAsJsonObject("result").get("id").getAsString());
                    assertTrue(items.containsKey("ae2cs:" + kind));
                }
                var condition = conditions.get(0).getAsJsonObject();
                assertEquals("neoforge:mod_loaded", condition.get("type").getAsString());
                assertEquals(mods.get(kind), condition.get("modid").getAsString());
                assertTrue(items.keySet().stream().anyMatch(id -> id.startsWith(mods.get(kind) + ":")));
            }
        }
    }
}
