package com.moakiee.ae2lt.arc;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcRecipeRule;
import com.moakiee.ae2lt.arc.engine.ArcRecipeRuleCodec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.JsonOps;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verifies Datapack JSON codec parsing and strict validation for ae2lt:arc_processing recipes.
 */
class ArcRecipeCodecTest {
    private static final Path RECIPE_DIR = Path.of("src/main/resources/data/ae2lt/recipes/arc_processing");

    @Test
    void allFiveBuiltinDatapackRecipesDecodeAndRoundTripCleanly() throws IOException {
        List<String> files = List.of(
                "ionized_alloy.json",
                "phase_crystal.json",
                "phase_core.json",
                "firmament_arc_core.json",
                "celestial_singularity_core.json"
        );
        for (String name : files) {
            Path p = RECIPE_DIR.resolve(name);
            assertTrue(Files.isRegularFile(p), "Missing recipe file: " + p);
            JsonElement json = JsonParser.parseString(Files.readString(p));
            DataResult<ArcRecipeRule> parsed = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json);
            assertTrue(parsed.result().isPresent(), "Failed to parse " + name + ": " + parsed.error());
            ArcRecipeRule r = parsed.getOrThrow(false, msg -> { throw new AssertionError(msg); });

            JsonElement encoded = ArcRecipeRuleCodec.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, r)
                    .getOrThrow(false, msg -> { throw new AssertionError(msg); });
            ArcRecipeRule roundTripped = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, encoded)
                    .getOrThrow(false, msg -> { throw new AssertionError(msg); });
            assertEquals(r, roundTripped, "Round-trip mismatch for " + name);

            switch (name) {
                case "ionized_alloy.json" -> {
                    assertEquals(4, r.minLength());
                    assertTrue(r.coldGapExempt());
                    assertFalse(r.requireSurge());
                    assertEquals(ArcProductBehavior.CONDUCTOR_BRIDGE, r.productBehavior());
                    assertNull(r.preheat());
                }
                case "phase_crystal.json" -> {
                    assertEquals(12, r.minLength());
                    assertTrue(r.requireSurge());
                    assertFalse(r.coldGapExempt());
                    assertEquals(ArcProductBehavior.INSULATOR, r.productBehavior());
                }
                case "phase_core.json" -> {
                    assertEquals(12, r.minLength());
                    assertEquals(2, r.minAxes());
                    assertEquals(ArcProductBehavior.IONIZING_CATALYST, r.productBehavior());
                }
                case "firmament_arc_core.json" -> {
                    assertEquals(12, r.minLength());
                    assertEquals(1, r.minAxes());
                    assertFalse(r.allowSteppedAxes());
                    assertNotNull(r.preheat());
                    assertEquals(4, r.preheat().minLength());
                    assertEquals(8, r.preheat().maxLength());
                    assertEquals(2, r.preheat().ticks());
                    assertEquals(2, r.preheat().maxHold());
                    assertEquals(ArcProductBehavior.PHASE_PRISM, r.productBehavior());
                }
                case "celestial_singularity_core.json" -> {
                    assertEquals(12, r.minLength());
                    assertEquals(3, r.minAxes());
                    assertFalse(r.allowSteppedAxes());
                    assertNotNull(r.preheat());
                    assertEquals(2, r.preheat().ticks());
                    assertEquals(2, r.preheat().maxHold());
                    assertEquals(ArcProductBehavior.INSULATOR, r.productBehavior());
                }
            }
        }
    }

    @Test
    void invalidDatapackRecipesAreRejectedGracefullyByCodec() {
        List<String> invalidJsons = List.of(
                """
                {"input_block":"ae2lt:ionized_alloy_blank","output_block":"ae2lt:ionized_alloy_block","min_length":0}
                """,
                """
                {"input_block":"ae2lt:ionized_alloy_blank","output_block":"ae2lt:ionized_alloy_block","min_length":33}
                """,
                """
                {"input_block":"ae2lt:phase_core_blank","output_block":"ae2lt:phase_core_block","min_length":12,"min_axes":4}
                """,
                """
                {"input_block":"ae2lt:ionized_alloy_blank","output_block":"ae2lt:ionized_alloy_blank","min_length":4}
                """,
                """
                {"input_block":"ae2lt:firmament_arc_blank","output_block":"ae2lt:firmament_arc_core_block","min_length":12,
                 "preheat":{"min_length":4,"max_length":12,"ticks":2,"max_hold":2,"scorched_block":"ae2lt:scorched_firmament_arc_blank"}}
                """,
                """
                {"input_block":"ae2lt:firmament_arc_blank","output_block":"ae2lt:firmament_arc_core_block","min_length":12,
                 "preheat":{"min_length":9,"max_length":4,"ticks":2,"max_hold":2,"scorched_block":"ae2lt:scorched_firmament_arc_blank"}}
                """,
                """
                {"input_block":"ae2lt:firmament_arc_blank","output_block":"ae2lt:firmament_arc_core_block","min_length":12,
                 "preheat":{"min_length":4,"max_length":8,"ticks":0,"max_hold":2,"scorched_block":"ae2lt:scorched_firmament_arc_blank"}}
                """,
                """
                {"input_block":"ae2lt:firmament_arc_blank","output_block":"ae2lt:firmament_arc_core_block","min_length":12,
                 "preheat":{"min_length":4,"max_length":8,"ticks":2,"max_hold":-1,"scorched_block":"ae2lt:scorched_firmament_arc_blank"}}
                """
        );

        for (String raw : invalidJsons) {
            JsonElement json = JsonParser.parseString(raw);
            DataResult<ArcRecipeRule> parsed = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json);
            assertTrue(parsed.error().isPresent(), "Expected codec rejection for invalid JSON: " + raw);
        }
    }
}
