package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class CelestweaveAdvancedModuleRecipeContractTest {
    private static final Path LIGHTNING_ASSEMBLY_RECIPES =
            Path.of("src/main/resources/data/ae2lt/recipes/lightning_assembly");

    @Test
    void phaseShieldRequiresTwelveProgrammableMatterAndSixMatrices() throws Exception {
        var inputs = readInputs("module_phase_shield.json");
        assertEquals(12, inputs.get("ae2lt:programmable_matter"));
        assertEquals(6, inputs.get("ae2lt:lightning_collapse_matrix"));
    }

    @Test
    void tierThreeIsAHighVoltageCapacityUpgrade() throws Exception {
        var recipe = readRecipe("energy_module_t3.json");
        assertEquals(3, recipe.getAsJsonArray("inputs").size());
        assertEquals(Map.of("ae2lt:overload_module_base", 1, "ae2lt:energy_module_t2", 4,
                "ae2lt:overload_processor", 256), readInputs(recipe));
        assertEquals("ae2lt:energy_module_t3", recipe.getAsJsonObject("result").get("id").getAsString());
        assertEquals(1, recipe.getAsJsonObject("result").get("count").getAsInt());
        assertEquals(32_000_000, recipe.get("totalEnergy").getAsInt());
        assertEquals(128, recipe.get("lightningCost").getAsInt());
        assertEquals("high_voltage", recipe.get("lightningTier").getAsString());
    }

    @Test
    void consolidatedModulesUseExpectedForgeConditionalRecipes() throws Exception {
        var shieldMek = readRecipe("module_matrix_shield.json");
        assertHasModCondition(shieldMek, false);
        assertEquals(4, readInputs(shieldMek).get("mekanism:module_laser_dissipation_unit"));
        assertEquals(128, readInputs(shieldMek).get("minecraft:cactus"));
        assertEquals(64, readInputs(shieldMek).get("minecraft:magma_cream"));
        assertEquals(20_000_000, shieldMek.get("totalEnergy").getAsInt());
        assertEquals(80, shieldMek.get("lightningCost").getAsInt());

        var shieldNoMek = readRecipe("module_matrix_shield_without_mekanism.json");
        assertHasModCondition(shieldNoMek, true);
        assertEquals(128, readInputs(shieldNoMek).get("minecraft:cactus"));
        assertEquals(64, readInputs(shieldNoMek).get("minecraft:magma_cream"));
        assertEquals(16_000_000, shieldNoMek.get("totalEnergy").getAsInt());
        assertEquals(64, shieldNoMek.get("lightningCost").getAsInt());

        var purifyMek = readRecipe("module_purification.json");
        assertHasModCondition(purifyMek, false);
        var purifyInputs = readInputs(purifyMek);
        assertEquals(32, purifyInputs.get("ae2lt:ordered_matter"));
        assertEquals(4, purifyInputs.get("mekanism:module_radiation_shielding_unit"));
        assertEquals(4, purifyInputs.get("mekanism:pellet_polonium"));
        assertEquals(16, purifyInputs.get("#forge:storage_blocks/lead"));
        assertEquals(16_000_000, purifyMek.get("totalEnergy").getAsInt());
        assertEquals(64, purifyMek.get("lightningCost").getAsInt());

        var purifyNoMek = readRecipe("module_purification_without_mekanism.json");
        assertHasModCondition(purifyNoMek, true);
        assertEquals(5_000_000, purifyNoMek.get("totalEnergy").getAsInt());
        assertEquals(20, purifyNoMek.get("lightningCost").getAsInt());

        var charge = readRecipe("railgun_module_charge.json");
        assertEquals("ae2lt:railgun_module_charge", charge.getAsJsonObject("result").get("id").getAsString());
        assertEquals(1, readInputs("railgun_form_module.json").get("ae2lt:railgun_module_charge"));
        assertEquals("ae2lt:module_compensation", readRecipe("module_compensation.json").getAsJsonObject("result").get("id").getAsString());
        assertEquals(16, readInputs("module_water_breathing.json").get("minecraft:golden_apple"));
        assertEquals(64, readInputs("railgun_module_range.json").get("minecraft:chorus_fruit"));
    }

    private static JsonObject readRecipe(String name) throws Exception {
        return JsonParser.parseString(Files.readString(LIGHTNING_ASSEMBLY_RECIPES.resolve(name))).getAsJsonObject();
    }

    private static Map<String, Integer> readInputs(String name) throws Exception {
        return readInputs(readRecipe(name));
    }

    private static Map<String, Integer> readInputs(JsonObject recipe) {
        var inputs = new HashMap<String, Integer>();
        for (var entry : recipe.getAsJsonArray("inputs")) {
            var input = entry.getAsJsonObject();
            var ingredient = input.getAsJsonObject("ingredient");
            String key = ingredient.has("item")
                    ? ingredient.get("item").getAsString()
                    : "#" + ingredient.get("tag").getAsString();
            inputs.put(key, input.get("count").getAsInt());
        }
        return inputs;
    }

    private static void assertHasModCondition(JsonObject recipe, boolean negated) {
        JsonArray conditions = recipe.getAsJsonArray("conditions");
        assertTrue(conditions != null && conditions.size() == 1);
        JsonObject condition = conditions.get(0).getAsJsonObject();
        if (negated) {
            assertEquals("forge:not", condition.get("type").getAsString());
            condition = condition.getAsJsonObject("value");
        }
        assertEquals("forge:mod_loaded", condition.get("type").getAsString());
        assertEquals("mekanism", condition.get("modid").getAsString());
    }
}
