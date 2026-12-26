package com.moakiee.ae2lt.integration.jei.category;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraftforge.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class LightningSimulationCountTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(),
                    new net.minecraftforge.fml.loading.EarlyLoadingException("test", null, List.of()));
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void oversizedSingularityRetainsRecipeCountInJeiCandidates() throws Exception {
        var path = Path.of("src/main/resources/data/ae2lt/recipes/lightning_simulation/perfect_electro_chime_crystal.json");
        var recipe = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        for (var entry : recipe.getAsJsonArray("inputs")) {
            var input = entry.getAsJsonObject();
            if (!"ae2lt:overload_singularity".equals(input.getAsJsonObject("ingredient").get("item").getAsString())) continue;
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
