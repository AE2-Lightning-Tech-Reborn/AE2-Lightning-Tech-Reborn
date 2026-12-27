package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

final class FirmamentTest {
    @Test
    void oldRanksAndNewTenthsPreserveStrength() {
        for (int level = 0; level <= 4; level++) {
            int expected = 2 * (level + 1);
            assertEquals(expected, MythicRanks.maximumRank(level, false));
            assertEquals(expected, MythicRanks.selectedRank("rank:" + (level + 1), 10));
        }
        for (int rank = 1; rank <= 10; rank++) {
            assertEquals(rank / 10f, MythicRanks.strength(MythicRanks.selectedRank("tenth:" + rank, 11)));
        }
        assertEquals(1.5f, MythicRanks.strength(MythicRanks.selectedRank("max", MythicRanks.maximumRank(4, true))));
        assertEquals(1.5f, MythicRanks.strength(MythicRanks.selectedRank("1", 11)));
        assertEquals(2f, MythicRanks.strength(MythicRanks.selectedRank("malice", 10)));
        assertEquals(10, MythicRanks.selectedRank("tenth:12", 10));
    }

    @Test
    void extendsOnlyMissingValuesAndPreservesOverrides() {
        var base = JsonParser.parseString("""
                {"values":{"apotheosis:mythic":{"min":5,"max":8,"step":0.25},"custom:other":1}}
                """);
        var result = FirmamentAffixes.extend("melee/attribute/violent", base).getAsJsonObject();
        var values = result.getAsJsonObject("values");
        assertFalse(base.getAsJsonObject().getAsJsonObject("values").has(FirmamentAffixes.ID));
        assertEquals(8, values.getAsJsonObject("apotheosis:mythic").get("max").getAsInt());
        assertEquals(1, values.get("custom:other").getAsInt());
        assertEquals(5, values.getAsJsonObject(FirmamentAffixes.ID).get("min").getAsInt());
        assertEquals(20, values.getAsJsonObject(FirmamentAffixes.ID).get("max").getAsInt());
        values.addProperty(FirmamentAffixes.ID, 13);
        assertSame(result, FirmamentAffixes.extend("melee/attribute/violent", result));
        var toggle = JsonParser.parseString("""
                {"rarities":["apotheosis:rare","apotheosis:mythic"]}
                """);
        var extended = FirmamentAffixes.extend("generic/telepathic", toggle);
        assertEquals(3, extended.getAsJsonObject().getAsJsonArray("rarities").size());
        assertSame(extended, FirmamentAffixes.extend("generic/telepathic", extended));
        var supermassive = JsonParser.parseString("""
                {"values":{"apotheosis:mythic":[{"x":7,"xOff":0,"y":7,"yOff":0}]}}
                """);
        var expanded = FirmamentAffixes.extend("breaker/ability/supermassive", supermassive)
                .getAsJsonObject().getAsJsonObject("values").getAsJsonArray(FirmamentAffixes.ID);
        assertEquals(9, expanded.get(0).getAsJsonObject().get("x").getAsInt());
        assertEquals(9, expanded.get(0).getAsJsonObject().get("y").getAsInt());
    }

    @Test
    void cappedRangesRemainBelowFullDamageImmunityAndExecutionAtMalice() {
        for (var path : new String[] {"armor/dmg_reduction/feathery", "melee/executing"}) {
            var base = JsonParser.parseString("""
                    {"values":{"apotheosis:mythic":{"min":0.15,"max":0.4}}}
                    """);
            var value = FirmamentAffixes.extend(path, base).getAsJsonObject().getAsJsonObject("values")
                    .getAsJsonObject(FirmamentAffixes.ID);
            assertTrue(2 * value.get("max").getAsDouble() - value.get("min").getAsDouble() < 1);
        }
    }

    @Test
    void moduleOnlyRarityHasEightSocketsAndSixteenAffixSlots() throws IOException {
        var data = resource("apotheosis/rarities/firmament.json");
        var counts = new HashMap<String, Integer>();
        for (var element : data.getAsJsonArray("rules")) {
            var rule = element.getAsJsonObject();
            if (rule.has("affix_type")) counts.merge(rule.get("affix_type").getAsString(), 1, Integer::sum);
            else {
                assertEquals("apotheosis:socket", rule.get("type").getAsString());
                assertEquals(8, rule.get("min").getAsInt());
                assertEquals(8, rule.get("max").getAsInt());
                counts.merge("sockets", 1, Integer::sum);
            }
        }
        assertEquals(Map.of("stat", 8, "basic_effect", 5, "ability", 3, "sockets", 1), counts);
        for (var tier : data.getAsJsonObject("weights").entrySet()) {
            assertEquals(0, tier.getValue().getAsJsonObject().get("weight").getAsInt());
        }
    }

    @Test
    void assemblyUsesExactlyTheRequestedMaterials() throws IOException {
        var data = resource("recipe/lightning_assembly/firmament_marrow.json");
        var totals = new HashMap<String, Integer>();
        for (var element : data.getAsJsonArray("inputs")) {
            var input = element.getAsJsonObject();
            var rawIngredient = input.get("ingredient");
            String item;
            if (rawIngredient.isJsonPrimitive()) {
                item = rawIngredient.getAsString();
            } else {
                var ingredient = rawIngredient.getAsJsonObject();
                item = ingredient.get(ingredient.has("item") ? "item" : "items").getAsString();
                if (item.equals("apotheosis:gem")) {
                    var components = ingredient.getAsJsonObject("components");
                    assertEquals("apotheosis:core/breach", components.get("apotheosis:gem").getAsString());
                    assertEquals("perfect", components.get("apotheosis:purity").getAsString());
                }
            }
            totals.merge(item, input.get("count").getAsInt() * 16, Integer::sum);
        }
        assertEquals(Map.of("ae2lt:programmable_matter", 64, "apotheosis:godforged_pearl", 64,
                "apotheosis:gem_fused_slate", 64, "apotheosis:sigil_of_enhancement", 64,
                "ae2lt:firmament_superconducting_wire", 64, "ae2lt:lightning_collapse_matrix", 32,
                "apotheosis:gem", 16), totals);
        assertEquals("ae2lt:firmament_marrow", data.getAsJsonObject("result").get("id").getAsString());
        assertEquals(4, data.getAsJsonObject("result").get("count").getAsInt());
    }

    private static JsonObject resource(String name) throws IOException {
        try (var stream = Objects.requireNonNull(FirmamentTest.class.getResourceAsStream("/data/ae2lt/" + name));
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
