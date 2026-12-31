package com.moakiee.ae2lt.arc;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.moakiee.ae2lt.arc.engine.ArcProductBehavior;
import com.moakiee.ae2lt.arc.engine.ArcProgram;
import com.moakiee.ae2lt.arc.engine.ArcBuiltinRules;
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
    private static final Path RECIPE_DIR = Path.of("src/main/resources/data/ae2lt/recipe/arc_processing");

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
            DataResult<ArcProgram> parsed = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json);
            assertTrue(parsed.isSuccess(), "Failed to parse " + name + ": " + parsed.error());
            ArcProgram r = parsed.getOrThrow();

            // Round-trip encode -> decode equality
            JsonElement encoded = ArcRecipeRuleCodec.MAP_CODEC.codec().encodeStart(JsonOps.INSTANCE, r).getOrThrow();
            ArcProgram roundTripped = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, encoded).getOrThrow();
            assertEquals(r, roundTripped, "Round-trip mismatch for " + name);

            var fixture = ArcBuiltinRules.BY_BLANK.get(r.input());
            assertEquals(fixture.program(), r);
            var stage = r.states().getOrDefault("excited", r.states().get(r.initial()));
            var lock = stage.transitions().getFirst();
            assertEquals(name.equals("ionized_alloy.json") ? 4 : 12, lock.groups().getFirst().min());
            assertEquals(name.equals("phase_crystal.json"), lock.surge());
            assertEquals(name.equals("ionized_alloy.json"), fixture.coldGapExempt());
            assertEquals(0, lock.axisHold());
            assertEquals(switch (name) {
                case "phase_core.json" -> 2;
                case "celestial_singularity_core.json" -> 3;
                default -> 1;
            }, lock.groups().size());
            assertEquals(switch (name) {
                case "ionized_alloy.json" -> ArcProductBehavior.CONDUCTOR_BRIDGE;
                case "phase_core.json" -> ArcProductBehavior.IONIZING_CATALYST;
                case "firmament_arc_core.json" -> ArcProductBehavior.PHASE_PRISM;
                default -> ArcProductBehavior.INSULATOR;
            }, fixture.productBehavior());
            if (r.states().containsKey("excited")) {
                var warm = r.states().get("cold").transitions().getLast();
                assertEquals(4, warm.groups().getFirst().min());
                assertEquals(8, warm.groups().getFirst().max());
                assertEquals(2, warm.ticks());
                assertEquals(2, stage.maxHold());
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
            DataResult<ArcProgram> parsed = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(JsonOps.INSTANCE, json);
            assertTrue(parsed.isError(), "Expected codec rejection for invalid JSON: " + raw);
        }
    }
}
