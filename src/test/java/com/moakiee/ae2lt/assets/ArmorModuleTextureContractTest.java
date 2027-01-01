package com.moakiee.ae2lt.assets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;

final class ArmorModuleTextureContractTest {

    private static final List<String> MODULES = List.of(
            "module_night_vision",
            "module_water_breathing",
            "railgun_module_charge",
            "module_compensation",
            "railgun_module_compute",
            "railgun_module_range",
            "railgun_module_acceleration",
            "railgun_module_overload_execution",
            "railgun_module_ehv_beam",
            "module_matrix_shield",
            "module_phase_shield",
            "module_overload_protection",
            "module_phase_lock",
            "module_creative_flight",
            "module_dig_affinity",
            "module_phase_flight",
            "module_purification");

    @Test
    void armorModulesUseDedicatedItemTextures() throws Exception {
        for (String module : MODULES) {
            Path modelPath = Path.of("src/main/resources/assets/ae2lt/models/item", module + ".json");
            String model = Files.readString(modelPath);

            assertTrue(
                    model.contains("\"layer0\": \"ae2lt:item/" + module + "\""),
                    module + " should point to its dedicated item texture");
            Path itemDef = Path.of("src/main/resources/assets/ae2lt/items", module + ".json");
            assertTrue(Files.isRegularFile(itemDef), module + " item definition should exist");
            assertTrue(Files.readString(itemDef).contains("ae2lt:item/" + module),
                    module + " item definition should point to its model");
        }
    }

    @Test
    void armorModuleTextureFilesExist() {
        for (String module : MODULES) {
            Path texturePath = Path.of("src/main/resources/assets/ae2lt/textures/item", module + ".png");

            assertTrue(Files.isRegularFile(texturePath), module + " texture should exist");
        }
    }

    @Test
    void multidimensionalVariantsKeepTheirSharedTextures() throws Exception {
        var models = Path.of("src/main/resources/assets/ae2lt/models/item");
        assertTrue(Files.readString(models.resolve("module_multidimensional_protection.json"))
                .contains("ae2lt:item/module_phase_shield"));
        assertTrue(Files.readString(models.resolve("railgun_module_multidimensional_execution.json"))
                .contains("ae2lt:item/railgun_module_overload_execution"));
    }

    @Test
    void retiredModulesHaveNoDataOrDisplayReferences() throws Exception {
        var retired = List.of("railgun_module_core", "module_saturation", "module_radiation_protection",
                "module_laser_protection", "module_reflect", "module_reach_extension", "module_movement_assist", "module_dash");
        var resources = Path.of("src/main/resources");
        for (var folder : List.of("data/ae2lt", "assets/ae2lt/lang", "assets/ae2lt/ae2guide")) {
            try (var files = Files.walk(resources.resolve(folder))) {
                for (var file : files.filter(Files::isRegularFile)
                        .filter(p -> p.toString().endsWith(".json") || p.toString().endsWith(".md")).toList()) {
                    String content = Files.readString(file);
                    for (var id : retired) {
                        assertFalse(content.contains("ae2lt:" + id) || content.contains("item.ae2lt." + id),
                                () -> "Retired module " + id + " in " + file);
                    }
                }
            }
        }
        for (var id : retired) {
            assertFalse(Files.exists(resources.resolve("assets/ae2lt/items/" + id + ".json")),
                    () -> "Retired item definition exists: " + id);
        }
        assertTrue(Files.readString(resources.resolve("data/ae2lt/advancement/main/radiation_assimilation.json"))
                .contains("ae2lt:module_purification"));
        assertTrue(Files.readString(resources.resolve("data/ae2lt/recipe/lightning_assembly/railgun_form_module.json"))
                .contains("ae2lt:railgun_module_charge"));
    }

    @Test
    void celestweaveArmorDoesNotDeclareRenderedArmorLayers() throws Exception {
        String source = Files.readString(Path.of(
                "src/main/java/com/moakiee/ae2lt/celestweave/CelestweaveArmorMaterials.java"));

        assertFalse(
                source.contains("new ArmorMaterial.Layer"),
                "Celestweave should remain equipable without rendering a worn armor model");
    }
}
