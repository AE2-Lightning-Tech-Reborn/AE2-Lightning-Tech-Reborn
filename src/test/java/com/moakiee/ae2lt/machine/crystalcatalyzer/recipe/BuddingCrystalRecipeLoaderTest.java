package com.moakiee.ae2lt.machine.crystalcatalyzer.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import com.google.gson.JsonParser;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class BuddingCrystalRecipeLoaderTest {
    @Test
    void optInFamiliesResolveMatureClustersInTheirOwnNamespace() {
        assertCluster("geore:budding_ancient_debris", "geore:ancient_debris_cluster");
        assertCluster("create_crystal_industry:rose_quartz_budding", "create_crystal_industry:rose_quartz_cluster");
        assertCluster("ae2cs:charged_certus_quartz_budding_rock", "ae2cs:charged_certus_quartz_crystal_cluster");
        assertCluster("example:pearl_mother_rock", "example:pearl_crystal_cluster");
        assertNull(BuddingCrystalRecipeLoader.clusterId(ResourceLocation.parse("example:small_pearl_bud")));
        assertNull(BuddingCrystalRecipeLoader.clusterId(ResourceLocation.parse("ae2:damaged_budding_quartz")));
    }

    @Test
    void onlyReviewedFamiliesOptInAndIntegrationSpecificDropsStayExplicit() throws IOException {
        var root = Path.of("src/main/resources/data/ae2lt");
        var tag = JsonParser.parseString(Files.readString(root.resolve("tags/block/permanent_budding_blocks.json")))
                .getAsJsonObject();
        assertFalse(tag.get("replace").getAsBoolean());
        var ids = new HashSet<String>();
        for (var entry : tag.getAsJsonArray("values")) {
            var value = entry.getAsJsonObject();
            assertFalse(value.get("required").getAsBoolean());
            assertTrue(ids.add(value.get("id").getAsString()), value.toString());
        }
        assertTrue(ids.remove("#geore:budding_geore"));
        for (var material : Set.of("charged_certus_quartz", "ender_quartz", "fluix", "link", "meteor",
                "nether_quartz", "quantum", "resonating")) {
            assertTrue(ids.remove("ae2cs:" + material + "_budding_rock"), material);
        }
        for (var material : Set.of("ancient_debris", "arclight", "diamond", "echo", "emerald", "flammable_ice",
                "glowstone", "lapis", "quartz", "raw_copper", "raw_gold", "raw_iron", "raw_zinc", "redstone", "rose_quartz")) {
            assertTrue(ids.remove("create_crystal_industry:" + material + "_budding"), material);
        }
        assertTrue(ids.isEmpty(), ids.toString());

        var recipes = root.resolve("recipe/crystal_catalyzer");
        assertHarvest(recipes, "ae2cs:entro_budding_rock", "extendedae:entro_cluster");
        assertHarvest(recipes, "ae2cs:redstone_budding_rock", "ae2cs:redstone_crystal_cluster");
        assertHarvest(recipes, "ae2cs:energized_fluix_budding_rock", "ae2cs:energized_fluix_crystal_cluster");
        assertHarvest(recipes, "extendedae_plus:lattra_budding_fully", "extendedae_plus:lattra_crystal_cluster");
    }

    private static void assertHarvest(Path root, String mother, String cluster) throws IOException {
        var recipe = JsonParser.parseString(Files.readString(root.resolve(mother.replace(':', '/') + ".json")))
                .getAsJsonObject();
        assertEquals(mother, recipe.getAsJsonObject("catalyst").get("item").getAsString());
        assertEquals(cluster, recipe.getAsJsonObject("output").get("harvestBlock").getAsString());
        assertEquals(40, recipe.get("minProcessTicks").getAsInt());
        assertEquals(4, recipe.getAsJsonObject("output").get("harvestMultiplier").getAsInt());
        assertFalse(recipe.getAsJsonObject("output").has("count"));
    }

    private static void assertCluster(String mother, String cluster) {
        assertEquals(ResourceLocation.parse(cluster), BuddingCrystalRecipeLoader.clusterId(ResourceLocation.parse(mother)));
    }
}
