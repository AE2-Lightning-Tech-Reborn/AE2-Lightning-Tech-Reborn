package com.moakiee.ae2lt.arc;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive automated contract tests for World Arc Processing assets, recipes,
 * bilingual en_us/zh_cn localization parity, and Dedicated Server class isolation.
 */
class ArcAssetAndServerBoundaryTest {
    private static final Path RESOURCES = Path.of("src/main/resources");
    private static final Path ASSETS = RESOURCES.resolve("assets/ae2lt");
    private static final Path DATA = RESOURCES.resolve("data/ae2lt");

    private static final List<String> ALL_BLOCKS = List.of(
            "arc_discharger", "arc_conductor", "arc_positive_electrode", "arc_negative_electrode",
            "arc_insulator", "arc_prism", "arc_high_resistance_lattice", "arc_sequencer",
            "breakdown_arc_electrode", "arc_sensor", "arc_stand", "arc_breaker", "arc_deflector", "instant_discharge_matrix",
            "ionized_alloy_blank", "phase_crystal_blank", "phase_core_blank", "firmament_arc_blank", "celestial_blank",
            "ionized_alloy_block", "phase_crystal_block", "phase_core_block", "firmament_arc_core_block", "celestial_singularity_core_block",
            "scorched_firmament_arc_blank", "scorched_celestial_blank"
    );

    @Test
    void allBlocksHaveValidBlockstatesModelsItemDefinitionsTexturesAndLootTables() throws IOException {
        for (String id : ALL_BLOCKS) {
            Path bsPath = ASSETS.resolve("blockstates/" + id + ".json");
            assertTrue(Files.isRegularFile(bsPath), "Missing blockstate: " + bsPath);
            JsonObject bs = JsonParser.parseString(Files.readString(bsPath)).getAsJsonObject();

            List<String> modelRefs = new ArrayList<>();
            collectModelRefs(bs, modelRefs);
            assertFalse(modelRefs.isEmpty(), "No model references in blockstate: " + id);

            for (String ref : modelRefs) {
                if (ref.startsWith("ae2lt:")) {
                    verifyModelAndTextures(ref.substring("ae2lt:".length()));
                }
            }

            // Item model + 26.1 item definition
            Path itemModelPath = ASSETS.resolve("models/item/" + id + ".json");
            assertTrue(Files.isRegularFile(itemModelPath), "Missing item model: " + itemModelPath);
            verifyModelAndTextures("item/" + id);
            Path itemDefPath = ASSETS.resolve("items/" + id + ".json");
            assertTrue(Files.isRegularFile(itemDefPath), "Missing 26.1 item definition: " + itemDefPath);

            // Loot table
            Path lootPath = DATA.resolve("loot_table/blocks/" + id + ".json");
            assertTrue(Files.isRegularFile(lootPath), "Missing loot table: " + lootPath);
            JsonObject loot = JsonParser.parseString(Files.readString(lootPath)).getAsJsonObject();
            assertEquals("minecraft:block", loot.get("type").getAsString(), "Invalid loot table type for " + id);
        }

        // Arc Analyzer and tiered intermediate material item models & animated textures
        verifyModelAndTextures("item/arc_analyzer");
        assertTrue(Files.isRegularFile(ASSETS.resolve("items/arc_analyzer.json")),
                "Missing 26.1 item definition: arc_analyzer");
        for (String matter : List.of("ordered_matter", "programmable_matter", "hyperdimensional_matter")) {
            verifyModelAndTextures("item/" + matter);
            Path png = ASSETS.resolve("textures/item/" + matter + ".png");
            Path mcmeta = ASSETS.resolve("textures/item/" + matter + ".png.mcmeta");
            assertTrue(Files.isRegularFile(mcmeta), "Missing animation metadata: " + mcmeta);
            JsonObject meta = JsonParser.parseString(Files.readString(mcmeta)).getAsJsonObject();
            assertTrue(meta.has("animation"), "Missing animation object in " + mcmeta);
            byte[] bytes = Files.readAllBytes(png);
            int width = ((bytes[16] & 0xFF) << 24) | ((bytes[17] & 0xFF) << 16) | ((bytes[18] & 0xFF) << 8) | (bytes[19] & 0xFF);
            int height = ((bytes[20] & 0xFF) << 24) | ((bytes[21] & 0xFF) << 16) | ((bytes[22] & 0xFF) << 8) | (bytes[23] & 0xFF);
            assertEquals(16, width, "Expected 16px width for " + matter);
            assertTrue(height > 16 && height % 16 == 0, "Expected multi-frame 16px strip height for " + matter);
        }
    }

    private static void collectModelRefs(JsonElement el, List<String> out) {
        if (el.isJsonObject()) {
            JsonObject obj = el.getAsJsonObject();
            if (obj.has("model") && obj.get("model").isJsonPrimitive()) {
                out.add(obj.get("model").getAsString());
            }
            for (Map.Entry<String, JsonElement> e : obj.entrySet()) {
                collectModelRefs(e.getValue(), out);
            }
        } else if (el.isJsonArray()) {
            JsonArray arr = el.getAsJsonArray();
            for (JsonElement child : arr) {
                collectModelRefs(child, out);
            }
        }
    }

    private static void verifyModelAndTextures(String modelRelPath) throws IOException {
        Path modelPath = ASSETS.resolve("models/" + modelRelPath + ".json");
        assertTrue(Files.isRegularFile(modelPath), "Missing model file: " + modelPath);
        JsonObject model = JsonParser.parseString(Files.readString(modelPath)).getAsJsonObject();
        if (model.has("parent")) {
            String parent = model.get("parent").getAsString();
            if (parent.startsWith("ae2lt:")) {
                verifyModelAndTextures(parent.substring("ae2lt:".length()));
            }
        }
        if (model.has("textures")) {
            JsonObject texObj = model.getAsJsonObject("textures");
            for (Map.Entry<String, JsonElement> e : texObj.entrySet()) {
                String tex = e.getValue().getAsString();
                if (tex.startsWith("ae2lt:")) {
                    Path png = ASSETS.resolve("textures/" + tex.substring("ae2lt:".length()) + ".png");
                    assertTrue(Files.isRegularFile(png), "Missing texture PNG: " + png + " referenced by " + modelRelPath);
                    byte[] bytes = Files.readAllBytes(png);
                    assertTrue(bytes.length > 24, "Empty PNG: " + png);
                    assertEquals((byte) 0x89, bytes[0], "Invalid PNG signature: " + png);
                    assertEquals((byte) 'P', bytes[1], "Invalid PNG signature: " + png);
                    assertEquals((byte) 'N', bytes[2], "Invalid PNG signature: " + png);
                    assertEquals((byte) 'G', bytes[3], "Invalid PNG signature: " + png);
                }
            }
        }
    }

    @Test
    void bilingualLangKeysAreCompleteAndMatched() throws IOException {
        JsonObject en = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject();
        JsonObject zh = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/zh_cn.json"))).getAsJsonObject();

        List<String> required = new ArrayList<>();
        for (String id : ALL_BLOCKS) {
            required.add("block.ae2lt." + id);
        }
        required.add("item.ae2lt.arc_analyzer");
        required.addAll(List.of("item.ae2lt.ordered_matter", "item.ae2lt.programmable_matter", "item.ae2lt.hyperdimensional_matter"));
        for (ArcBlockReason r : ArcBlockReason.values()) {
            required.add("hud.ae2lt.arc.block_reason." + r.name().toLowerCase(Locale.ROOT));
        }
        for (ArcRouteSelector.CircuitStatus s : ArcRouteSelector.CircuitStatus.values()) {
            required.add("hud.ae2lt.arc.status." + s.name().toLowerCase(Locale.ROOT));
        }
        for (ArcTransitionOutcome.DiagnosticCode d : ArcTransitionOutcome.DiagnosticCode.values()) {
            if (d != ArcTransitionOutcome.DiagnosticCode.NONE) {
                required.add("hud.ae2lt.arc.diag." + d.name().toLowerCase(Locale.ROOT));
            }
        }
        for (String reason : List.of("eligible", "timing", "matrix", "breakdown", "control", "edited", "interrupted")) {
            required.add("hud.ae2lt.arc.challenge." + reason);
        }
        required.add("hud.ae2lt.arc.delta.deflected");
        for (ArcProductBehavior b : ArcProductBehavior.values()) {
            required.add("jei.ae2lt.arc_processing.behavior." + b.getSerializedName());
        }
        required.addAll(List.of(
                "jei.ae2lt.arc_processing.title",
                "jei.ae2lt.arc_processing.length_single",
                "jei.ae2lt.arc_processing.length_multi",
                "jei.ae2lt.arc_processing.simultaneous",
                "advancements.ae2lt.static_arc.title",
                "advancements.ae2lt.static_arc.description",
                "jei.ae2lt.arc_processing.scorched_tip",
                "gui.ae2lt.arc.discharger.energy",
                "gui.ae2lt.arc.discharger.energy_matrix",
                "gui.ae2lt.arc.discharger.power",
                "gui.ae2lt.arc.discharger.recharge",
                "gui.ae2lt.arc.discharger.credit",
                "gui.ae2lt.arc.discharger.online",
                "gui.ae2lt.arc.discharger.offline",
                "gui.ae2lt.arc.discharger.missing_fe",
                "gui.ae2lt.arc.discharger.missing_lightning",
                "gui.ae2lt.arc.discharger.missing_both",
                "gui.ae2lt.arc.discharger.fe_buffer",
                "hud.ae2lt.arc.analyzer.tick_axes",
                "hud.ae2lt.arc.analyzer.tick_count",
                "hud.ae2lt.arc.higher_resistance",
                "message.ae2lt.arc.deflector_rotated",
                "hud.ae2lt.arc.fired",
                "hud.ae2lt.arc.unselected",
                "hud.ae2lt.arc.latched",
                "gui.ae2lt.arc.schedule.mode_always",
                "gui.ae2lt.arc.schedule.mode_cycle",
                "gui.ae2lt.arc.schedule.mode_cycle_pulse",
                "gui.ae2lt.arc.schedule.cycle_pulse_hint",
                "gui.ae2lt.arc.schedule.period_dec",
                "gui.ae2lt.arc.schedule.period_inc",
                "gui.ae2lt.arc.face.on",
                "gui.ae2lt.arc.face.off",
                "death.attack.ae2lt.arc_shock",
                "subtitles.ae2lt.arc.ignite",
                "subtitles.ae2lt.arc.surge",
                "subtitles.ae2lt.arc.steady",
                "subtitles.ae2lt.arc.alloy_weld",
                "subtitles.ae2lt.arc.crystal_form",
                "subtitles.ae2lt.arc.preheat",
                "subtitles.ae2lt.arc.scorch",
                "subtitles.ae2lt.arc.short_alarm"
        ));

        for (String guiPng : List.of("arc_discharger.png", "arc_sequencer.png", "arc_hud_panel.png")) {
            Path png = ASSETS.resolve("textures/guis/" + guiPng);
            assertTrue(Files.isRegularFile(png), "Missing GUI texture atlas: " + png);
            byte[] bytes = Files.readAllBytes(png);
            assertTrue(bytes.length > 24 && bytes[0] == (byte) 0x89 && bytes[1] == (byte) 'P', "Invalid GUI PNG: " + png);
        }

        for (String key : required) {
            assertTrue(en.has(key) && !en.get(key).getAsString().isBlank(), "Missing en_us key: " + key);
            assertTrue(zh.has(key) && !zh.get(key).getAsString().isBlank(), "Missing zh_cn key: " + key);
        }

        // Multi-page GuideME chapter exists in both EN and ZH and binds all arc items across sub-pages
        List<String> guidePages = List.of(
                "arc-processing/arc-index.md",
                "arc-processing/getting-started.md",
                "arc-processing/physics-and-routing.md",
                "arc-processing/materials-and-optics.md",
                "arc-processing/advanced-and-automation.md",
                "arc-processing/analyzer-and-troubleshooting.md"
        );
        StringBuilder enAll = new StringBuilder();
        StringBuilder zhAll = new StringBuilder();
        for (String rel : guidePages) {
            Path enPage = ASSETS.resolve("ae2guide/" + rel);
            Path zhPage = ASSETS.resolve("ae2guide/_zh_cn/" + rel);
            assertTrue(Files.isRegularFile(enPage), "Missing EN GuideME page: " + enPage);
            assertTrue(Files.isRegularFile(zhPage), "Missing ZH GuideME page: " + zhPage);
            enAll.append(Files.readString(enPage)).append('\n');
            zhAll.append(Files.readString(zhPage)).append('\n');
        }
        Path basicCircuitSnbt = ASSETS.resolve("ae2guide/assets/assemblies/arc_basic_circuit.snbt");
        assertTrue(Files.isRegularFile(basicCircuitSnbt), "Missing GuideME basic circuit SNBT: " + basicCircuitSnbt);
        String enGuideText = enAll.toString();
        String zhGuideText = zhAll.toString();
        for (String id : ALL_BLOCKS) {
            assertTrue(enGuideText.contains("  - ae2lt:" + id), "EN GuideME missing item_ids binding: " + id);
            assertTrue(zhGuideText.contains("  - ae2lt:" + id), "ZH GuideME missing item_ids binding: " + id);
        }
        assertTrue(enGuideText.contains("  - ae2lt:arc_analyzer"), "EN GuideME missing item_ids binding: arc_analyzer");
        assertTrue(zhGuideText.contains("  - ae2lt:arc_analyzer"), "ZH GuideME missing item_ids binding: arc_analyzer");

        String enMaterialsGuide = Files.readString(ASSETS.resolve("ae2guide/materials/matter.md"));
        String zhMaterialsGuide = Files.readString(ASSETS.resolve("ae2guide/_zh_cn/materials/matter.md"));
        for (String matter : List.of("ordered_matter", "programmable_matter", "hyperdimensional_matter")) {
            assertTrue(enMaterialsGuide.contains("  - ae2lt:" + matter), "EN GuideME missing item_ids binding: " + matter);
            assertTrue(zhMaterialsGuide.contains("  - ae2lt:" + matter), "ZH GuideME missing item_ids binding: " + matter);
        }
    }

    @Test
    void allArcCraftingAndAnnealingRecipesAreValidJson() throws IOException {
        List<String> expectedRecipes = List.of(
                "arc_anneal_firmament_arc_smelting.json",
                "arc_anneal_firmament_arc_blasting.json",
                "arc_anneal_celestial_smelting.json",
                "arc_anneal_celestial_blasting.json",
                "arc_analyzer.json",
                "arc_discharger.json",
                "arc_conductor.json",
                "arc_positive_electrode.json",
                "arc_negative_electrode.json",
                "arc_insulator.json",
                "arc_sequencer.json",
                "arc_high_resistance_lattice.json",
                "arc_prism.json",
                "ionized_alloy_blank.json",
                "phase_crystal_blank.json",
                "phase_core_blank.json",
                "firmament_arc_blank.json",
                "celestial_blank.json",
                "arc_sensor.json",
                "arc_breaker.json",
                "ordered_matter_from_arc.json",
                "programmable_matter_from_arc.json",
                "hyperdimensional_matter_from_arc.json",
                "lightning_assembly/breakdown_arc_electrode.json",
                "lightning_assembly/instant_discharge_matrix.json",
                "lightning_assembly/arc_deflector.json"
        );
        for (String f : expectedRecipes) {
            Path p = DATA.resolve("recipe/" + f);
            assertTrue(Files.isRegularFile(p), "Missing recipe: " + p);
            JsonObject obj = JsonParser.parseString(Files.readString(p)).getAsJsonObject();
            assertTrue(obj.has("type") && obj.has("result"), "Malformed recipe JSON: " + f);
        }
    }

    @Test
    void dedicatedServerSafety_noClientImportsOutsideClientPackage() throws IOException {
        Path arcRoot = Path.of("src/main/java/com/moakiee/ae2lt/arc");
        try (Stream<Path> walk = Files.walk(arcRoot)) {
            List<Path> commonFiles = walk
                    .filter(p -> p.toString().endsWith(".java"))
                    .filter(p -> !p.toString().replace('\\', '/').contains("/arc/client/"))
                    .toList();
            assertFalse(commonFiles.isEmpty());
            for (Path file : commonFiles) {
                String src = Files.readString(file);
                assertFalse(src.contains("net.minecraft.client."),
                        "Dedicated server hazard: client class referenced in common file " + file);
                assertFalse(src.contains("com.mojang.blaze3d."),
                        "Dedicated server hazard: blaze3d referenced in common file " + file);
                assertFalse(src.contains("net.neoforged.neoforge.client."),
                        "Dedicated server hazard: neoforge client event referenced in common file " + file);
            }
        }
    }
}
