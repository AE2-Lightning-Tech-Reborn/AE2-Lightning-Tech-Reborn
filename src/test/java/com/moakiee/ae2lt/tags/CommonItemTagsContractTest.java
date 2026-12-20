package com.moakiee.ae2lt.tags;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

class CommonItemTagsContractTest {
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Path ITEM_TAGS = RESOURCES.resolve("data/c/tags/item");
    private static final Path BLOCK_TAGS = RESOURCES.resolve("data/c/tags/block");
    private static final Path RECIPES = RESOURCES.resolve("data/ae2lt/recipe");

    @Test
    void commonItemTagsAreValidAndTheirAe2LtEntriesHaveModels() throws IOException {
        try (var paths = Files.walk(ITEM_TAGS)) {
            for (var path : paths.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json")).toList()) {
                String relativePath = ITEM_TAGS.relativize(path).toString();
                JsonObject tag = readJson(path);
                assertFalse(tag.get("replace").getAsBoolean(), relativePath);
                for (var value : tag.getAsJsonArray("values")) {
                    if (!value.isJsonPrimitive()) {
                        var optional = value.getAsJsonObject();
                        assertTrue(optional.has("required") && !optional.get("required").getAsBoolean(),
                                "external compatibility entries must stay optional");
                        continue;
                    }
                    String entry = value.getAsString();
                    if (entry.startsWith("#c:")) {
                        Path nestedTag = ITEM_TAGS.resolve(entry.substring("#c:".length()) + ".json");
                        assertTrue(Files.isRegularFile(nestedTag), relativePath + " -> " + entry);
                    } else if (entry.startsWith("ae2lt:")) {
                        String item = entry.substring("ae2lt:".length());
                        assertTrue(Files.isRegularFile(RESOURCES.resolve(
                                "assets/ae2lt/models/item/" + item + ".json")), entry);
                        assertTrue(Files.isRegularFile(RESOURCES.resolve(
                                "assets/ae2lt/items/" + item + ".json")), "missing 26.3 item definition: " + entry);
                    }
                }
            }
        }
    }

    @Test
    void materialsHaveReusableCommonTags() throws IOException {
        assertMembers("dusts/firmament", "ae2lt:firmament_dust");
        assertMembers("dusts/overload_crystal", "ae2lt:overload_crystal_dust");
        assertMembers("gems/overload_crystal", "ae2lt:overload_crystal");
        assertMembers("ingots/firmament", "ae2lt:firmament_alloy_ingot");
        assertMembers("ingots/overload_alloy", "ae2lt:overload_alloy");
        assertMembers("nuggets/firmament", "ae2lt:firmament_alloy_nugget");
        assertMembers("nuggets/overload_alloy", "ae2lt:overload_alloy_nugget");
        assertMembers("plates/overload_alloy", "ae2lt:overload_alloy_plate");
        assertMembers("wires/firmament", "ae2lt:firmament_superconducting_wire");
        assertMembers("storage_blocks/overload_crystal", "ae2lt:overload_crystal_block");
        assertBlockMembers("storage_blocks/firmament", "ae2lt:firmament_alloy_block");
        assertBlockMembers("storage_blocks/overload_alloy", "ae2lt:overload_alloy_block");
    }

    @Test
    void alloyBlockAndNuggetRecipesPreserveNineToOneConversions() throws IOException {
        assertRecipeResult("firmament_alloy_block", "ae2lt:firmament_alloy_block", 1);
        assertRecipeKeyTag("firmament_alloy_block", "I", "c:ingots/firmament");
        assertRecipeResult("firmament_alloy_from_block", "ae2lt:firmament_alloy_ingot", 9);
        assertRecipeIngredientItem("firmament_alloy_from_block", "ae2lt:firmament_alloy_block");
        assertRecipeResult("firmament_alloy_from_nuggets", "ae2lt:firmament_alloy_ingot", 1);
        assertRecipeKeyTag("firmament_alloy_from_nuggets", "N", "c:nuggets/firmament");
        assertRecipeResult("firmament_alloy_nugget", "ae2lt:firmament_alloy_nugget", 9);
        assertRecipeIngredientTag("firmament_alloy_nugget", "c:ingots/firmament");

        assertRecipeResult("overload_alloy_block", "ae2lt:overload_alloy_block", 1);
        assertRecipeKeyTag("overload_alloy_block", "I", "c:ingots/overload_alloy");
        assertRecipeResult("overload_alloy_from_block", "ae2lt:overload_alloy", 9);
        assertRecipeIngredientItem("overload_alloy_from_block", "ae2lt:overload_alloy_block");
        assertRecipeResult("overload_alloy_from_nuggets", "ae2lt:overload_alloy", 1);
        assertRecipeKeyTag("overload_alloy_from_nuggets", "N", "c:nuggets/overload_alloy");
        assertRecipeResult("overload_alloy_nugget", "ae2lt:overload_alloy_nugget", 9);
        assertRecipeIngredientTag("overload_alloy_nugget", "c:ingots/overload_alloy");
    }

    @Test
    void circuitTagsSeparateIntermediateBoardsFromTheFinalProcessor() throws IOException {
        assertMembers("circuits/overload", "ae2lt:overload_circuit_board");
        assertMembers("circuits/unoverloaded", "ae2lt:unoverloaded_circuit_board");
        assertMembers("circuits/ultimate", "ae2lt:overload_processor");
        assertMembers("circuits", "#c:circuits/overload", "#c:circuits/unoverloaded", "#c:circuits/ultimate");
    }

    @Test
    void crystalGrowthItemTagsMirrorAllStages() throws IOException {
        assertMembers("budding_blocks/overload_crystal",
                "ae2lt:flawless_budding_overload_crystal",
                "ae2lt:flawed_budding_overload_crystal",
                "ae2lt:cracked_budding_overload_crystal",
                "ae2lt:damaged_budding_overload_crystal");
        assertMembers("buds/overload_crystal",
                "ae2lt:small_overload_crystal_bud",
                "ae2lt:medium_overload_crystal_bud",
                "ae2lt:large_overload_crystal_bud");
        assertMembers("clusters/overload_crystal", "ae2lt:overload_crystal_cluster");
        assertMembers("budding_blocks", "#c:budding_blocks/overload_crystal");
        assertMembers("buds", "#c:buds/overload_crystal");
        assertMembers("clusters", "#c:clusters/overload_crystal");
    }

    @Test
    void aggregateTagsPreserveExistingCompatibilityEntries() throws IOException {
        assertMembers("dusts", "#c:dusts/firmament", "#c:dusts/overload_crystal");
        assertMembers("ingots", "#c:ingots/overload_alloy", "#c:ingots/firmament");
        assertMembers("nuggets", "#c:nuggets/overload_alloy", "#c:nuggets/firmament");
        assertMembers("storage_blocks", "#c:storage_blocks/silicon", "#c:storage_blocks/overload_crystal",
                "#c:storage_blocks/overload_alloy", "#c:storage_blocks/firmament");
        assertOptionalMember("gems/overload_crystal", "ae2cs:purified_overload_crystal");
        assertOptionalMember("storage_blocks/silicon", "ae2lt:silicon_block");
    }

    private static void assertMembers(String tag, String... expected) throws IOException {
        assertEquals(Set.of(expected), values(ITEM_TAGS.resolve(tag + ".json")), tag);
    }

    private static void assertBlockMembers(String tag, String... expected) throws IOException {
        assertEquals(Set.of(expected), values(BLOCK_TAGS.resolve(tag + ".json")), tag);
    }

    private static void assertRecipeResult(String recipe, String result, int count) throws IOException {
        JsonObject json = readJson(RECIPES.resolve(recipe + ".json"));
        JsonObject output = json.getAsJsonObject("result");
        assertEquals(result, output.get("id").getAsString(), recipe);
        assertEquals(count, output.get("count").getAsInt(), recipe);
    }

    private static void assertRecipeKeyTag(String recipe, String key, String tag) throws IOException {
        JsonObject json = readJson(RECIPES.resolve(recipe + ".json"));
        assertEquals("#" + tag, json.getAsJsonObject("key").get(key).getAsString(), recipe);
    }

    private static void assertRecipeIngredientItem(String recipe, String item) throws IOException {
        JsonObject json = readJson(RECIPES.resolve(recipe + ".json"));
        assertEquals(item, json.getAsJsonArray("ingredients").get(0).getAsString(), recipe);
    }

    private static void assertRecipeIngredientTag(String recipe, String tag) throws IOException {
        JsonObject json = readJson(RECIPES.resolve(recipe + ".json"));
        assertEquals("#" + tag, json.getAsJsonArray("ingredients").get(0).getAsString(), recipe);
    }

    private static void assertOptionalMember(String tag, String item) throws IOException {
        var values = readJson(ITEM_TAGS.resolve(tag + ".json")).getAsJsonArray("values");
        assertTrue(values.asList().stream().filter(value -> value.isJsonObject())
                .map(value -> value.getAsJsonObject())
                .anyMatch(value -> item.equals(value.get("id").getAsString())
                        && value.has("required") && !value.get("required").getAsBoolean()), tag);
    }

    private static Set<String> values(Path path) throws IOException {
        return readJson(path).getAsJsonArray("values").asList().stream()
                .filter(value -> value.isJsonPrimitive())
                .map(value -> value.getAsString())
                .collect(Collectors.toCollection(TreeSet::new));
    }

    private static JsonObject readJson(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }
}
