package com.moakiee.ae2lt.recipe;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class LargeFactoryRecipeContractTest {
    private static final Path RECIPE_ROOT = Path.of("src/main/resources/data/ae2lt/recipe");
    private static final Path OVERLOAD_PROCESSING_DIR = RECIPE_ROOT.resolve("overload_processing");
    private static final Path LIGHTNING_ASSEMBLY_DIR = RECIPE_ROOT.resolve("lightning_assembly");

    private static final int OVERLOAD_PROCESSING_SLOT_LIMIT = 16_384;
    private static final int LIGHTNING_ASSEMBLY_SLOT_LIMIT = 8_192;

    private static final List<String> OVERLOAD_PROCESSING_RECIPES = List.of(
            "large_overload_casing",
            "large_overload_frame");

    private static final List<String> LIGHTNING_ASSEMBLY_RECIPES = List.of(
            "large_overload_controller",
            "large_overload_pattern_hatch",
            "large_overload_expanded_pattern_hatch",
            "large_overload_crystal_hatch",
            "large_overload_process_core_hatch",
            "large_overload_energy_hatch",
            "large_overload_core_t1",
            "large_overload_core_t2",
            "large_overload_core_t3",
            "large_overload_core_t4",
            "large_factory_simulation_process_core",
            "large_factory_assembly_process_core",
            "large_factory_catalyzer_process_core",
            "large_factory_integrated_workstation_process_core",
            "large_factory_crystal_aggregator_process_core",
            "large_factory_crystal_pulverizer_process_core",
            "large_factory_circuit_etcher_process_core",
            "large_factory_crystal_assembler_process_core");

    private static final Map<String, String> OPTIONAL_MOD_PROCESS_CORES = Map.of(
            "large_factory_integrated_workstation_process_core", "neoecoae",
            "large_factory_crystal_aggregator_process_core", "ae2cs",
            "large_factory_crystal_pulverizer_process_core", "ae2cs",
            "large_factory_circuit_etcher_process_core", "ae2cs",
            "large_factory_crystal_assembler_process_core", "extendedae");

    private static final Set<String> CONDITIONAL_AE2LT_ITEMS = Set.of(
            "ae2lt:silicon_block",
            "ae2lt:overloaded_power_supply");

    @Test
    void noPlaceholderCraftingTableRecipesRemainForLargeFactory() throws Exception {
        try (var stream = Files.list(RECIPE_ROOT)) {
            List<String> remaining = stream
                    .filter(Files::isRegularFile)
                    .map(p -> p.getFileName().toString())
                    .filter(name -> name.startsWith("large_overload_") || name.startsWith("large_factory_"))
                    .toList();
            assertEquals(List.of(), remaining, "Placeholder crafting recipes should be removed");
        }
    }

    @Test
    void allTwentyLargeFactoryRecipesAreValidHighCostMachineRecipes() throws Exception {
        Set<String> declaredAe2ltIds = collectDeclaredAe2ltIds();

        for (String name : OVERLOAD_PROCESSING_RECIPES) {
            JsonObject recipe = readJson(OVERLOAD_PROCESSING_DIR.resolve(name + ".json"));
            assertEquals("ae2lt:overload_processing", recipe.get("type").getAsString(), name);
            JsonArray results = recipe.getAsJsonArray("results");
            assertEquals(1, results.size(), name);
            assertEquals("ae2lt:" + name, results.get(0).getAsJsonObject().get("id").getAsString(), name);
            assertTrue(results.get(0).getAsJsonObject().get("count").getAsInt() >= 1, name);
            validateConditions(name, recipe, null);
            validateMachineCostsAndInputs(name, recipe, OVERLOAD_PROCESSING_SLOT_LIMIT, null, declaredAe2ltIds);
        }

        for (String name : LIGHTNING_ASSEMBLY_RECIPES) {
            JsonObject recipe = readJson(LIGHTNING_ASSEMBLY_DIR.resolve(name + ".json"));
            assertEquals("ae2lt:lightning_assembly", recipe.get("type").getAsString(), name);
            JsonObject result = recipe.getAsJsonObject("result");
            assertEquals("ae2lt:" + name, result.get("id").getAsString(), name);
            assertEquals(1, result.get("count").getAsInt(), name);
            String requiredMod = OPTIONAL_MOD_PROCESS_CORES.get(name);
            validateConditions(name, recipe, requiredMod);
            validateMachineCostsAndInputs(name, recipe, LIGHTNING_ASSEMBLY_SLOT_LIMIT, requiredMod, declaredAe2ltIds);
        }
    }

    @Test
    void processingCoreTiersEscalateStrictlyWithoutLoops() throws Exception {
        String[] cores = {
                "large_overload_core_t1",
                "large_overload_core_t2",
                "large_overload_core_t3",
                "large_overload_core_t4"
        };
        long prevEnergy = 0;
        int prevLightning = 0;
        for (int i = 0; i < cores.length; i++) {
            JsonObject recipe = readJson(LIGHTNING_ASSEMBLY_DIR.resolve(cores[i] + ".json"));
            long energy = recipe.get("totalEnergy").getAsLong();
            int lightning = recipe.get("lightningCost").getAsInt();
            assertTrue(energy > prevEnergy, cores[i] + " energy must strictly exceed previous tier");
            assertTrue(lightning > prevLightning, cores[i] + " lightning must strictly exceed previous tier");
            if (i > 0) {
                String expectedPrev = "ae2lt:" + cores[i - 1];
                boolean hasPrev = recipe.getAsJsonArray("inputs").asList().stream()
                        .map(JsonElement::getAsJsonObject)
                        .anyMatch(in -> expectedPrev.equals(
                                in.getAsJsonObject("ingredient").get("item").getAsString()));
                assertTrue(hasPrev, cores[i] + " must build on " + expectedPrev);
            }
            prevEnergy = energy;
            prevLightning = lightning;
        }
    }

    @Test
    void largeFactoryRecipesHaveNoCircularDependenciesOrDuplicateInputSets() throws Exception {
        Map<String, Set<String>> deps = new HashMap<>();
        Map<String, String> overloadInputKeys = new HashMap<>();
        Map<String, String> assemblyInputKeys = new HashMap<>();

        try (var stream = Files.walk(RECIPE_ROOT)) {
            for (Path path : stream.filter(Files::isRegularFile).filter(p -> p.toString().endsWith(".json")).toList()) {
                JsonObject recipe = readJson(path);
                String type = recipe.get("type").getAsString();
                if (!type.equals("ae2lt:overload_processing")
                        && !type.equals("ae2lt:lightning_assembly")
                        && !type.equals("ae2lt:lightning_simulation")
                        && !type.equals("ae2lt:firmament_conversion")
                        && !type.equals("minecraft:crafting_shaped")
                        && !type.equals("minecraft:crafting_shapeless")) {
                    continue;
                }
                Set<String> outputs = extractOutputIds(recipe);
                Set<String> inputs = extractInputIds(recipe);
                for (String out : outputs) {
                    deps.computeIfAbsent(out, k -> new HashSet<>()).addAll(inputs);
                }

                if (type.equals("ae2lt:overload_processing") && !recipe.has("fluidInput")) {
                    String sig = canonicalInputSignature(recipe);
                    String prev = overloadInputKeys.putIfAbsent(sig, path.getFileName().toString());
                    if (prev != null && !recipe.has("neoforge:conditions")) {
                        assertEquals(prev, path.getFileName().toString(),
                                "Duplicate overload_processing input signature: " + sig);
                    }
                } else if (type.equals("ae2lt:lightning_assembly")) {
                    String sig = canonicalInputSignature(recipe);
                    String prev = assemblyInputKeys.putIfAbsent(sig, path.getFileName().toString());
                    if (prev != null && !recipe.has("neoforge:conditions")) {
                        assertEquals(prev, path.getFileName().toString(),
                                "Duplicate lightning_assembly input signature: " + sig);
                    }
                }
            }
        }

        // Verify no Large Factory item can reach itself in the recipe dependency graph.
        List<String> allLargeOutputs = new java.util.ArrayList<>();
        OVERLOAD_PROCESSING_RECIPES.forEach(n -> allLargeOutputs.add("ae2lt:" + n));
        LIGHTNING_ASSEMBLY_RECIPES.forEach(n -> allLargeOutputs.add("ae2lt:" + n));

        for (String start : allLargeOutputs) {
            Set<String> visited = new HashSet<>();
            ArrayDeque<String> queue = new ArrayDeque<>(deps.getOrDefault(start, Set.of()));
            while (!queue.isEmpty()) {
                String current = queue.poll();
                assertFalse(start.equals(current), "Circular recipe dependency detected for " + start);
                if (visited.add(current)) {
                    queue.addAll(deps.getOrDefault(current, Set.of()));
                }
            }
        }
    }

    private static void validateConditions(String name, JsonObject recipe, String requiredMod) {
        assertTrue(recipe.has("neoforge:conditions"), name + " must declare neoforge:conditions");
        JsonArray conditions = recipe.getAsJsonArray("neoforge:conditions");
        assertTrue(conditions.size() >= 1, name + " must contain neoforge:false");
        JsonObject disabled = conditions.get(0).getAsJsonObject();
        assertEquals("neoforge:false", disabled.get("type").getAsString(), name);
        if (requiredMod == null) {
            assertEquals(1, conditions.size(), name + " should not require optional mods");
            return;
        }
        assertEquals(2, conditions.size(), name);
        JsonObject cond = conditions.get(1).getAsJsonObject();
        assertEquals("neoforge:mod_loaded", cond.get("type").getAsString(), name);
        assertEquals(requiredMod, cond.get("modid").getAsString(), name);
    }

    private static void validateMachineCostsAndInputs(
            String name,
            JsonObject recipe,
            int slotLimit,
            String allowedOptionalNamespace,
            Set<String> declaredAe2ltIds) {
        JsonArray inputs = recipe.getAsJsonArray("inputs");
        assertTrue(inputs.size() >= 1 && inputs.size() <= 9, name + " input slot count out of range");
        assertTrue(recipe.get("totalEnergy").getAsLong() >= 16_000_000L, name + " energy too low");
        assertTrue(recipe.get("lightningCost").getAsInt() >= 32, name + " lightning too low");
        assertEquals("extreme_high_voltage", recipe.get("lightningTier").getAsString(), name);

        Set<String> seenItems = new HashSet<>();
        for (JsonElement element : inputs) {
            JsonObject entry = element.getAsJsonObject();
            int count = entry.get("count").getAsInt();
            assertTrue(count >= 1 && count <= slotLimit, name + " input count exceeds slot limit: " + count);
            JsonObject ingredient = entry.getAsJsonObject("ingredient");
            assertTrue(ingredient.has("item"), name + " expected concrete item ingredient");
            String itemId = ingredient.get("item").getAsString();
            assertTrue(seenItems.add(itemId), name + " duplicate input item: " + itemId);
            assertFalse(CONDITIONAL_AE2LT_ITEMS.contains(itemId),
                    name + " must not unconditionally depend on conditional item " + itemId);

            String namespace = itemId.substring(0, itemId.indexOf(':'));
            String path = itemId.substring(itemId.indexOf(':') + 1);
            if ("ae2lt".equals(namespace)) {
                assertTrue(declaredAe2ltIds.contains(path), name + " references unknown ae2lt item: " + itemId);
            } else if (!"ae2".equals(namespace) && !"minecraft".equals(namespace)) {
                assertEquals(allowedOptionalNamespace, namespace,
                        name + " references external mod item without matching mod_loaded: " + itemId);
            }
        }
    }

    private static Set<String> collectDeclaredAe2ltIds() throws Exception {
        Set<String> ids = new HashSet<>();
        Pattern stringLiteral = Pattern.compile("\"([a-z0-9_]+)\"");
        for (String source : List.of(
                "src/main/java/com/moakiee/ae2lt/registry/ModBlocks.java",
                "src/main/java/com/moakiee/ae2lt/registry/ModItems.java",
                "src/main/java/com/moakiee/ae2lt/machine/largeoverload/LargeFactoryRegistration.java")) {
            Matcher matcher = stringLiteral.matcher(Files.readString(Path.of(source)));
            while (matcher.find()) {
                ids.add(matcher.group(1));
            }
        }
        ids.addAll(OVERLOAD_PROCESSING_RECIPES);
        ids.addAll(LIGHTNING_ASSEMBLY_RECIPES);
        return ids;
    }

    private static Set<String> extractOutputIds(JsonObject recipe) {
        Set<String> out = new HashSet<>();
        if (recipe.has("result") && recipe.get("result").isJsonObject()) {
            JsonObject result = recipe.getAsJsonObject("result");
            if (result.has("id")) out.add(result.get("id").getAsString());
        }
        if (recipe.has("results") && recipe.get("results").isJsonArray()) {
            for (JsonElement e : recipe.getAsJsonArray("results")) {
                JsonObject obj = e.getAsJsonObject();
                if (obj.has("id")) out.add(obj.get("id").getAsString());
            }
        }
        return out;
    }

    private static Set<String> extractInputIds(JsonObject recipe) {
        Set<String> in = new HashSet<>();
        if (recipe.has("inputs") && recipe.get("inputs").isJsonArray()) {
            for (JsonElement e : recipe.getAsJsonArray("inputs")) {
                JsonObject ing = e.getAsJsonObject().getAsJsonObject("ingredient");
                if (ing != null && ing.has("item")) in.add(ing.get("item").getAsString());
            }
        }
        if (recipe.has("key") && recipe.get("key").isJsonObject()) {
            for (var entry : recipe.getAsJsonObject("key").entrySet()) {
                JsonElement val = entry.getValue();
                if (val.isJsonObject() && val.getAsJsonObject().has("item")) {
                    in.add(val.getAsJsonObject().get("item").getAsString());
                }
            }
        }
        if (recipe.has("ingredients") && recipe.get("ingredients").isJsonArray()) {
            for (JsonElement e : recipe.getAsJsonArray("ingredients")) {
                if (e.isJsonObject() && e.getAsJsonObject().has("item")) {
                    in.add(e.getAsJsonObject().get("item").getAsString());
                }
            }
        }
        return in;
    }

    private static String canonicalInputSignature(JsonObject recipe) {
        Map<String, Integer> bag = new TreeMap<>();
        for (JsonElement e : recipe.getAsJsonArray("inputs")) {
            JsonObject obj = e.getAsJsonObject();
            JsonObject ing = obj.getAsJsonObject("ingredient");
            String key = ing.has("item") ? "i:" + ing.get("item").getAsString()
                    : ing.has("tag") ? "t:" + ing.get("tag").getAsString() : ing.toString();
            bag.merge(key, obj.get("count").getAsInt(), Integer::sum);
        }
        return bag.toString();
    }

    private static JsonObject readJson(Path path) throws Exception {
        return JsonParser.parseString(Files.readString(path)).getAsJsonObject();
    }
}
