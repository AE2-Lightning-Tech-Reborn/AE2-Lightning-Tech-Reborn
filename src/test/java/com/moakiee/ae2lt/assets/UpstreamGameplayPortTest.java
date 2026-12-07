package com.moakiee.ae2lt.assets;

import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.JsonParser;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import org.junit.jupiter.api.Test;

class UpstreamGameplayPortTest {
    @Test
    void machineResourcesAndTranslationsAreComplete() throws Exception {
        for (String machine : new String[] {"mining_factory", "overloaded_io_port"}) {
            assertTrue(Files.exists(Path.of("src/main/resources/assets/ae2/screens/" + machine + ".json")));
            for (String prefix : new String[] {"assets/ae2lt/blockstates/", "assets/ae2lt/models/item/",
                    "data/ae2lt/loot_tables/blocks/"}) {
                assertTrue(Files.exists(Path.of("src/main/resources/" + prefix + machine + ".json")));
            }
            for (String language : new String[] {"en_us", "zh_cn"}) {
                var translations = JsonParser.parseString(Files.readString(Path.of(
                        "src/main/resources/assets/ae2lt/lang/" + language + ".json"))).getAsJsonObject();
                assertTrue(translations.has("block.ae2lt." + machine));
            }
        }
    }
}
