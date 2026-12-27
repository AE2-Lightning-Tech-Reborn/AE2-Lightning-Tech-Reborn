package com.moakiee.ae2lt.assets;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TianshuPanelLangContractTest {
    private static final Path EN = Path.of("src/main/resources/assets/ae2lt/lang/en_us.json");
    private static final Path ZH = Path.of("src/main/resources/assets/ae2lt/lang/zh_cn.json");
    private static final Pattern PLACEHOLDER = Pattern.compile("%s");

    private static JsonObject read(Path path) throws IOException {
        return JsonParser.parseString(Files.readString(path, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static long placeholders(String value) {
        return PLACEHOLDER.matcher(value).results().count();
    }

    @Test
    void panelKeysMatchAcrossLocalesAndStayNonEmpty() throws IOException {
        JsonObject en = read(EN);
        JsonObject zh = read(ZH);

        Set<String> enKeys = new TreeSet<>();
        Set<String> zhKeys = new TreeSet<>();
        for (Map.Entry<String, JsonElement> entry : en.entrySet()) {
            if (entry.getKey().startsWith("ae2lt.panel.")) enKeys.add(entry.getKey());
        }
        for (Map.Entry<String, JsonElement> entry : zh.entrySet()) {
            if (entry.getKey().startsWith("ae2lt.panel.")) zhKeys.add(entry.getKey());
        }
        assertEquals(enKeys, zhKeys, "en_us and zh_cn must define the same ae2lt.panel.* keys");

        for (String key : enKeys) {
            String enVal = en.get(key).getAsString();
            String zhVal = zh.get(key).getAsString();
            assertFalse(enVal.isBlank(), "Blank en_us value for " + key);
            assertFalse(zhVal.isBlank(), "Blank zh_cn value for " + key);
            assertEquals(placeholders(enVal), placeholders(zhVal),
                    "Placeholder count mismatch for " + key + ": en=" + enVal + " zh=" + zhVal);
        }
    }

    @Test
    void everyPanelKeyIsReferencedInMainSources() throws IOException {
        JsonObject zh = read(ZH);
        List<String> sources = new ArrayList<>();
        try (var walk = Files.walk(Path.of("src/main/java"))) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".java")).toList()) {
                sources.add(Files.readString(p, StandardCharsets.UTF_8));
            }
        }
        String joined = String.join("\n", sources);
        List<String> unused = new ArrayList<>();
        for (String key : zh.keySet()) {
            if (!key.startsWith("ae2lt.panel.")) continue;
            String id = key.substring("ae2lt.panel.".length());
            boolean referenced = joined.contains("\"" + key + "\"")
                    || joined.contains("\"" + id + "\"")
                    || (id.startsWith("drop_") && joined.contains("\"drop_\"")
                            && joined.contains("\"" + id.substring(5) + "\""))
                    || (id.startsWith("redstone") && joined.contains("\"redstone\""))
                    || (id.endsWith("Short") && joined.contains("\"" + id.substring(0, id.length() - 5) + "\""));
            if (!referenced) unused.add(key);
        }
        assertEquals(List.of(), unused, "Unused ae2lt.panel.* keys found");
    }
}
