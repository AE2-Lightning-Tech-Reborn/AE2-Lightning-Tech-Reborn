package com.moakiee.ae2lt.integration.jei.category;

import static org.junit.jupiter.api.Assertions.*;

import com.moakiee.ae2lt.test.MinecraftComponentsTestBase;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import org.junit.jupiter.api.Test;

class LightningSimulationCountTest extends MinecraftComponentsTestBase {
    @Test
    void oversizedSingularityRetainsRecipeCountInJeiCandidates() throws Exception {
        var path = Path.of("src/main/resources/data/ae2lt/recipe/lightning_simulation/perfect_electro_chime_crystal.json");
        var recipe = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        for (var entry : recipe.getAsJsonArray("inputs")) {
            var input = entry.getAsJsonObject();
            if (!"ae2lt:overload_singularity".equals(input.get("ingredient").getAsString())) continue;
            int count = input.get("count").getAsInt();
            var candidates = LightningSimulationCategory.expandIngredient(Ingredient.of(Items.DIAMOND, Items.EMERALD), count);
            assertEquals(2, candidates.size());
            for (var stack : candidates) {
                assertTrue(count > stack.getMaxStackSize());
                assertEquals(count, stack.getCount());
            }
            return;
        }
        fail("Missing overload singularity input");
    }
}
