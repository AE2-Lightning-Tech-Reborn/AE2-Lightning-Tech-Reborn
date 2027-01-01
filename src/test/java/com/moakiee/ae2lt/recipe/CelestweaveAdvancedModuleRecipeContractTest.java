package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class CelestweaveAdvancedModuleRecipeContractTest {
    private static final Path LIGHTNING_ASSEMBLY_RECIPES =
            Path.of("src/main/resources/data/ae2lt/recipe/lightning_assembly");

    private static JsonObject readRecipe(String name) throws Exception {
        return JsonParser.parseString(Files.readString(LIGHTNING_ASSEMBLY_RECIPES.resolve(name)))
                .getAsJsonObject();
    }

    private static Map<String, Integer> inputsOf(JsonObject recipe) {
        var inputs = new HashMap<String, Integer>();
        for (var entry : recipe.getAsJsonArray("inputs")) {
            var input = entry.getAsJsonObject();
            var raw = input.get("ingredient");
            String key;
            if (raw.isJsonPrimitive()) {
                key = raw.getAsString();
            } else {
                var ingredient = raw.getAsJsonObject();
                key = ingredient.has("items")
                        ? ingredient.get("items").getAsString()
                        : ingredient.has("item")
                        ? ingredient.get("item").getAsString()
                        : "#" + ingredient.get("tag").getAsString();
            }
            inputs.put(key, input.get("count").getAsInt());
        }
        return inputs;
    }

    @Test
    void phaseShieldRequiresTwelveProgrammableMatterAndSixMatrices() throws Exception {
        var inputs = inputsOf(readRecipe("module_phase_shield.json"));

        assertEquals(12, inputs.get("ae2lt:programmable_matter"));
        assertEquals(6, inputs.get("ae2lt:lightning_collapse_matrix"));
    }

    @Test
    void tierThreeIsAHighVoltageCapacityUpgrade() throws Exception {
        var recipe = readRecipe("energy_module_t3.json");
        assertEquals(3, recipe.getAsJsonArray("inputs").size());
        assertEquals(Map.of("ae2lt:overload_module_base", 1, "ae2lt:energy_module_t2", 4,
                "ae2lt:overload_processor", 256), inputsOf(recipe));
        assertEquals("ae2lt:energy_module_t3", recipe.getAsJsonObject("result").get("id").getAsString());
        assertEquals(1, recipe.getAsJsonObject("result").get("count").getAsInt());
        assertEquals(32_000_000, recipe.get("totalEnergy").getAsInt());
        assertEquals(128, recipe.get("lightningCost").getAsInt());
        assertEquals("high_voltage", recipe.get("lightningTier").getAsString());
    }

    @Test
    void splitChargeAndCompensationModulesUseDualTrackOrderedMatterAndDistinctTiers() throws Exception {
        var charge = readRecipe("railgun_module_charge.json");
        assertEquals(Map.of(
                "ae2lt:overload_module_base", 1,
                "ae2lt:ultimate_overload_core", 2,
                "ae2lt:ordered_matter", 8,
                "ae2lt:firmament_alloy_ingot", 16,
                "ae2:charged_certus_quartz_crystal", 64), inputsOf(charge));
        assertEquals("ae2lt:railgun_module_charge", charge.getAsJsonObject("result").get("id").getAsString());
        assertEquals(8_000_000, charge.get("totalEnergy").getAsInt());
        assertEquals(32, charge.get("lightningCost").getAsInt());
        assertEquals("extreme_high_voltage", charge.get("lightningTier").getAsString());

        var compensation = readRecipe("module_compensation.json");
        assertEquals(Map.of(
                "ae2lt:overload_module_base", 1,
                "ae2lt:lightning_collapse_matrix", 1,
                "ae2lt:ordered_matter", 8,
                "ae2lt:firmament_alloy_ingot", 16,
                "minecraft:lightning_rod", 16), inputsOf(compensation));
        assertEquals("ae2lt:module_compensation", compensation.getAsJsonObject("result").get("id").getAsString());
        assertEquals(16_000_000, compensation.get("totalEnergy").getAsInt());
        assertEquals(256, compensation.get("lightningCost").getAsInt());
        assertEquals("high_voltage", compensation.get("lightningTier").getAsString());
    }

    @Test
    void mergedModulesAndMekanismVariantsPreserveStandaloneRoutes() throws Exception {
        var range = readRecipe("railgun_module_range.json");
        assertEquals(8, inputsOf(range).get("ae2lt:ordered_matter"));
        assertEquals(64, inputsOf(range).get("minecraft:chorus_fruit"));
        assertEquals(16, inputsOf(range).get("minecraft:rabbit_foot"));

        var lifeSupport = readRecipe("module_water_breathing.json");
        assertEquals(16, inputsOf(lifeSupport).get("minecraft:golden_apple"));
        assertEquals(64, inputsOf(lifeSupport).get("minecraft:glistering_melon_slice"));

        for (String base : new String[]{"module_purification", "module_matrix_shield"}) {
            var withMek = readRecipe(base + ".json");
            var withoutMek = readRecipe(base + "_without_mekanism.json");
            assertEquals("ae2lt:" + base, withMek.getAsJsonObject("result").get("id").getAsString());
            assertEquals("ae2lt:" + base, withoutMek.getAsJsonObject("result").get("id").getAsString());
            assertEquals("neoforge:mod_loaded",
                    withMek.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject().get("type").getAsString());
            assertEquals("neoforge:not",
                    withoutMek.getAsJsonArray("neoforge:conditions").get(0).getAsJsonObject().get("type").getAsString());
            assertTrue(inputsOf(withoutMek).keySet().stream().noneMatch(k -> k.startsWith("mekanism:")));
            assertTrue(inputsOf(withMek).keySet().stream().anyMatch(k -> k.startsWith("mekanism:")));
        }
    }
}
