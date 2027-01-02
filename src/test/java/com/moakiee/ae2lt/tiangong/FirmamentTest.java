package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import net.minecraft.resources.ResourceLocation;

final class FirmamentTest {
    @Test
    void oldRanksAndNewTenthsPreserveStrength() {
        for (int level = 0; level <= 4; level++) {
            int expected = 2 * (level + 1);
            assertEquals(expected, MythicRanks.maximumRank(level));
            assertEquals(expected, MythicRanks.selectedRank("rank:" + (level + 1), 10));
        }
        for (int rank = 1; rank <= 10; rank++) {
            assertEquals(rank / 10f, MythicRanks.strength(MythicRanks.selectedRank("tenth:" + rank, 10)));
        }
        assertEquals(1.0f, MythicRanks.strength(MythicRanks.selectedRank("max", MythicRanks.maximumRank(4))));
        assertEquals(1.0f, MythicRanks.strength(MythicRanks.selectedRank("1", 10)));
        assertEquals(10, MythicRanks.selectedRank("tenth:12", 10));
    }

    @Test
    void extendsOnlyMissingValuesAndPreservesOverrides() {
        var base = JsonParser.parseString("""
                {"values":{"mythic":{"min":4,"steps":8,"step":0.25},"custom:other":1}}
                """);
        var result = FirmamentAffixes.extend("sword/attribute/violent", base).getAsJsonObject();
        var values = result.getAsJsonObject("values");
        assertFalse(base.getAsJsonObject().getAsJsonObject("values").has(FirmamentAffixes.ID));
        assertEquals(8, values.getAsJsonObject("mythic").get("steps").getAsInt());
        assertEquals(1, values.get("custom:other").getAsInt());
        var firmament = values.getAsJsonObject(FirmamentAffixes.ID);
        assertEquals(4, firmament.get("min").getAsDouble(), 1e-6);
        assertEquals(20, stepMax(firmament), 1e-6);
        values.addProperty(FirmamentAffixes.ID, 13);
        assertSame(result, FirmamentAffixes.extend("sword/attribute/violent", result));
        var toggle = JsonParser.parseString("""
                {"rarities":["rare","mythic"]}
                """);
        var extended = FirmamentAffixes.extend("telepathic", toggle);
        assertEquals(3, extended.getAsJsonObject().getAsJsonArray("rarities").size());
        assertSame(extended, FirmamentAffixes.extend("telepathic", extended));
    }

    @Test
    void cappedRangesRemainBelowFullDamageImmunityAndExecution() {
        for (var path : new String[] {"armor/dmg_reduction/feathery", "heavy_weapon/special/executing"}) {
            var base = JsonParser.parseString("""
                    {"values":{"mythic":{"min":0.15,"steps":25,"step":0.01}}}
                    """);
            var value = FirmamentAffixes.extend(path, base).getAsJsonObject().getAsJsonObject("values")
                    .getAsJsonObject(FirmamentAffixes.ID);
            double min = value.get("min").getAsDouble();
            double max = stepMax(value);
            assertTrue(max < 1.0);
            assertTrue(2 * max - min < 1.0);
        }
    }

    @Test
    void moduleOnlyRarityHasEightSocketsAndSixteenAffixSlots() throws IOException {
        var data = resource("rarities/firmament.json");
        assertEquals(FirmamentRarities.DEFAULT_ORDINAL, data.get("ordinal").getAsInt());
        assertEquals(0, data.get("weight").getAsInt());
        assertEquals(0, data.get("quality").getAsInt());
        var counts = new HashMap<String, Integer>();
        for (var element : data.getAsJsonArray("rules")) {
            var rule = element.getAsJsonObject();
            counts.merge(rule.get("type").getAsString(), 1, Integer::sum);
        }
        assertEquals(Map.of("stat", 8, "ability", 8, "socket", 8), counts);
    }

    @Test
    void firmamentRarityOrdinalStaysAboveAddonRaritiesAndPreservesEmptyOverrides() {
        var defaultEntries = new LinkedHashMap<ResourceLocation, JsonElement>();
        defaultEntries.put(new ResourceLocation("apotheosis", "ancient"), ordinalJson(5));
        defaultEntries.put(new ResourceLocation("apotheotic_additions", "artifact"), ordinalJson(6));
        defaultEntries.put(new ResourceLocation("beyond_reforging", "unwritten"), ordinalJson(27));
        defaultEntries.put(FirmamentRarities.ID, ordinalJson(FirmamentRarities.DEFAULT_ORDINAL));
        assertSame(defaultEntries, FirmamentRarities.ensureOrdinalAboveOthers(defaultEntries));

        var collidingFirmament = ordinalJson(6);
        var collidingEntries = new LinkedHashMap<>(defaultEntries);
        collidingEntries.put(FirmamentRarities.ID, collidingFirmament);
        var lifted = FirmamentRarities.ensureOrdinalAboveOthers(collidingEntries);
        assertEquals(FirmamentRarities.DEFAULT_ORDINAL,
                lifted.get(FirmamentRarities.ID).getAsJsonObject().get("ordinal").getAsInt());
        assertEquals(6, collidingFirmament.get("ordinal").getAsInt());

        var highAddonEntries = new LinkedHashMap<>(defaultEntries);
        highAddonEntries.put(new ResourceLocation("custom", "extreme"), ordinalJson(900));
        var liftedPastHigh = FirmamentRarities.ensureOrdinalAboveOthers(highAddonEntries);
        assertEquals(901, liftedPastHigh.get(FirmamentRarities.ID).getAsJsonObject().get("ordinal").getAsInt());

        var maxIntEntries = new LinkedHashMap<>(defaultEntries);
        maxIntEntries.put(new ResourceLocation("custom", "ceiling"), ordinalJson(Integer.MAX_VALUE));
        var clamped = FirmamentRarities.ensureOrdinalAboveOthers(maxIntEntries);
        assertEquals(Integer.MAX_VALUE, clamped.get(FirmamentRarities.ID).getAsJsonObject().get("ordinal").getAsInt());

        var disabledEntries = new LinkedHashMap<>(defaultEntries);
        disabledEntries.put(FirmamentRarities.ID, new JsonObject());
        assertSame(disabledEntries, FirmamentRarities.ensureOrdinalAboveOthers(disabledEntries));
    }

    @Test
    void firmamentRarityIsExcludedFromOrderedLadderWithoutMutatingOrder() {
        var common = new ResourceLocation("apotheosis", "common");
        var artifact = new ResourceLocation("apotheotic_additions", "artifact");
        var unwritten = new ResourceLocation("beyond_reforging", "unwritten");
        var withFirmament = List.of(common, artifact, unwritten, FirmamentRarities.ID);
        assertEquals(List.of(common, artifact, unwritten),
                FirmamentRarities.excludeFromOrdered(withFirmament, id -> id));

        var withoutFirmament = List.of(common, artifact, unwritten);
        assertSame(withoutFirmament, FirmamentRarities.excludeFromOrdered(withoutFirmament, id -> id));
    }

    private static JsonObject ordinalJson(int ordinal) {
        var obj = new JsonObject();
        obj.addProperty("ordinal", ordinal);
        return obj;
    }

    @Test
    void assemblyUsesExactlyTheRequestedMaterials() throws IOException {
        var data = resource("recipes/lightning_assembly/firmament_marrow.json");
        var totals = new HashMap<String, Integer>();
        for (var element : data.getAsJsonArray("inputs")) {
            var input = element.getAsJsonObject();
            var ingredient = input.getAsJsonObject("ingredient");
            var item = ingredient.get("item").getAsString();
            if (item.equals("apotheosis:gem")) {
                assertEquals("forge:partial_nbt", ingredient.get("type").getAsString());
                String nbt = ingredient.get("nbt").getAsString();
                assertTrue(nbt.contains("apotheosis:core/breach"));
                assertTrue(nbt.contains("apotheosis:mythic"));
            }
            totals.merge(item, input.get("count").getAsInt() * 16, Integer::sum);
        }
        assertEquals(Map.of("ae2lt:programmable_matter", 64, "apotheosis:mythic_material", 64,
                "apotheosis:gem_fused_slate", 64, "apotheosis:sigil_of_enhancement", 64,
                "ae2lt:firmament_superconducting_wire", 64, "ae2lt:lightning_collapse_matrix", 32,
                "apotheosis:gem", 16), totals);
        assertEquals("ae2lt:firmament_marrow", data.getAsJsonObject("result").get("id").getAsString());
        assertEquals(4, data.getAsJsonObject("result").get("count").getAsInt());
    }

    private static double stepMax(JsonObject value) {
        return value.get("min").getAsDouble() + value.get("steps").getAsInt() * value.get("step").getAsDouble();
    }

    private static JsonObject resource(String name) throws IOException {
        try (var stream = Objects.requireNonNull(FirmamentTest.class.getResourceAsStream("/data/ae2lt/" + name));
                var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
