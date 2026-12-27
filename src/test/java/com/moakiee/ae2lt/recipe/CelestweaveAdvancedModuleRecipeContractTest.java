package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class CelestweaveAdvancedModuleRecipeContractTest {
    private static final Path LIGHTNING_ASSEMBLY_RECIPES =
            Path.of("src/main/resources/data/ae2lt/recipes/lightning_assembly");

    @Test
    void phaseShieldRequiresTwelveProgrammableMatterAndSixMatrices() throws Exception {
        JsonObject recipe = JsonParser.parseString(Files.readString(
                LIGHTNING_ASSEMBLY_RECIPES.resolve("module_phase_shield.json")))
                .getAsJsonObject();

        var inputs = new HashMap<String, Integer>();
        for (var entry : recipe.getAsJsonArray("inputs")) {
            var input = entry.getAsJsonObject();
            inputs.put(input.getAsJsonObject("ingredient").get("item").getAsString(), input.get("count").getAsInt());
        }

        assertEquals(12, inputs.get("ae2lt:programmable_matter"));
        assertEquals(6, inputs.get("ae2lt:lightning_collapse_matrix"));
    }

    @Test
    void tierThreeIsAHighVoltageCapacityUpgrade() throws Exception {
        var recipe = JsonParser.parseString(Files.readString(
                LIGHTNING_ASSEMBLY_RECIPES.resolve("energy_module_t3.json"))).getAsJsonObject();
        assertEquals(3, recipe.getAsJsonArray("inputs").size());
        var inputs = new HashMap<String, Integer>();
        for (var entry : recipe.getAsJsonArray("inputs")) {
            var input = entry.getAsJsonObject();
            inputs.put(input.getAsJsonObject("ingredient").get("item").getAsString(), input.get("count").getAsInt());
        }
        assertEquals(Map.of("ae2lt:overload_module_base", 1, "ae2lt:energy_module_t2", 4,
                "ae2lt:overload_processor", 256), inputs);
        assertEquals("ae2lt:energy_module_t3", recipe.getAsJsonObject("result").get("id").getAsString());
        assertEquals(1, recipe.getAsJsonObject("result").get("count").getAsInt());
        assertEquals(32_000_000, recipe.get("totalEnergy").getAsInt());
        assertEquals(128, recipe.get("lightningCost").getAsInt());
        assertEquals("high_voltage", recipe.get("lightningTier").getAsString());
    }
}
