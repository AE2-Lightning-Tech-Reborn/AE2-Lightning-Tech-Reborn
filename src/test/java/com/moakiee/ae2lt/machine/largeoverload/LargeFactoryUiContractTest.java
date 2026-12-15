package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

class LargeFactoryUiContractTest {
    private static final Path ZH_CN = Path.of("src/main/resources/assets/ae2lt/lang/zh_cn.json");
    private static final Path EN_US = Path.of("src/main/resources/assets/ae2lt/lang/en_us.json");

    @Test
    void langFilesHaveControllerSummaryKeysAndDropLegacyDimensionsKey() throws Exception {
        for (var langPath : List.of(ZH_CN, EN_US)) {
            var json = JsonParser.parseString(Files.readString(langPath)).getAsJsonObject();
            assertFalse(json.has("ae2lt.large_factory.dimensions"),
                    "legacy dimensions key should be removed from " + langPath);
            for (var key : List.of(
                    "ae2lt.large_factory.process_cores_summary",
                    "ae2lt.large_factory.firmament_mode",
                    "jei.ae2lt.large_overload_factory.title",
                    "jei.ae2lt.large_overload_factory.lightning_mixed",
                    "jei.ae2lt.large_overload_factory.core_required",
                    "jei.ae2lt.large_overload_factory.firmament_core",
                    "jei.ae2lt.large_overload_factory.crystal_hatch_catalyst",
                    "jei.ae2lt.large_overload_factory.extra_inputs",
                    "jei.ae2lt.large_overload_factory.extra_outputs")) {
                assertTrue(json.has(key) && !json.get(key).getAsString().isBlank(),
                        "missing or blank lang key " + key + " in " + langPath);
            }
        }
    }

    @Test
    void processCoreHatchRejectsDuplicateCoreInOtherSlots() {
        var slots = new String[] {"assembly", "", "simulation"};
        assertFalse(LargeFactoryAuxBlockEntity.isUniqueInOtherSlots(slots.length, 1, i -> slots[i], "assembly"));
        assertFalse(LargeFactoryAuxBlockEntity.isUniqueInOtherSlots(slots.length, 1, i -> slots[i], "simulation"));
        assertTrue(LargeFactoryAuxBlockEntity.isUniqueInOtherSlots(slots.length, 0, i -> slots[i], "assembly"));
        assertTrue(LargeFactoryAuxBlockEntity.isUniqueInOtherSlots(slots.length, 1, i -> slots[i], "catalyzer"));
    }
}
