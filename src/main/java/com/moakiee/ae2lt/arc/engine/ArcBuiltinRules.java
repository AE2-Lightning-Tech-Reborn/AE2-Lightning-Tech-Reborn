package com.moakiee.ae2lt.arc.engine;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * Canonical T1-T5 built-in recipe definitions matching the bundled data pack.
 */
public final class ArcBuiltinRules {
    public static final ResourceLocation ALLOY_BLANK_ID = rl("ionized_alloy_blank");
    public static final ResourceLocation ALLOY_BLOCK_ID = rl("ionized_alloy_block");

    public static final ResourceLocation CRYSTAL_BLANK_ID = rl("phase_crystal_blank");
    public static final ResourceLocation CRYSTAL_BLOCK_ID = rl("phase_crystal_block");

    public static final ResourceLocation CORE_BLANK_ID = rl("phase_core_blank");
    public static final ResourceLocation CORE_BLOCK_ID = rl("phase_core_block");

    public static final ResourceLocation FIRMAMENT_ARC_BLANK_ID = rl("firmament_arc_blank");
    public static final ResourceLocation FIRMAMENT_ARC_CORE_BLOCK_ID = rl("firmament_arc_core_block");
    public static final ResourceLocation SCORCHED_FIRMAMENT_ARC_ID = rl("scorched_firmament_arc_blank");

    public static final ResourceLocation CELESTIAL_BLANK_ID = rl("celestial_blank");
    public static final ResourceLocation CELESTIAL_BLOCK_ID = rl("celestial_singularity_core_block");
    public static final ResourceLocation SCORCHED_CELESTIAL_ID = rl("scorched_celestial_blank");

    public static final ArcRecipeRule T1_ALLOY = load("ionized_alloy", ArcProductBehavior.CONDUCTOR_BRIDGE, true);
    public static final ArcRecipeRule T2_CRYSTAL = load("phase_crystal", ArcProductBehavior.INSULATOR, false);
    public static final ArcRecipeRule T3_CORE = load("phase_core", ArcProductBehavior.IONIZING_CATALYST, false);
    public static final ArcRecipeRule T4_FIRMAMENT_ARC = load("firmament_arc_core", ArcProductBehavior.PHASE_PRISM, false);
    public static final ArcRecipeRule T5_CELESTIAL = load("celestial_singularity_core", ArcProductBehavior.INSULATOR, false);

    private static ArcRecipeRule load(String name, ArcProductBehavior behavior, boolean exempt) {
        String path = "arc_processing/" + name;
        try (var stream = ArcBuiltinRules.class.getResourceAsStream("/data/ae2lt/recipes/" + path + ".json")) {
            var json = com.google.gson.JsonParser.parseString(new String(java.util.Objects.requireNonNull(stream, path)
                    .readAllBytes(), java.nio.charset.StandardCharsets.UTF_8));
            var program = ArcRecipeRuleCodec.MAP_CODEC.codec().parse(com.mojang.serialization.JsonOps.INSTANCE, json).getOrThrow(false, message -> { throw new IllegalArgumentException(message); });
            return new ArcRecipeRule(rl(path), program, behavior, exempt);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    public static final List<ArcRecipeRule> ALL = List.of(
            T1_ALLOY, T2_CRYSTAL, T3_CORE, T4_FIRMAMENT_ARC, T5_CELESTIAL
    );

    public static final Map<ResourceLocation, ArcRecipeRule> BY_BLANK = Map.of(
            ALLOY_BLANK_ID, T1_ALLOY,
            CRYSTAL_BLANK_ID, T2_CRYSTAL,
            CORE_BLANK_ID, T3_CORE,
            FIRMAMENT_ARC_BLANK_ID, T4_FIRMAMENT_ARC,
            CELESTIAL_BLANK_ID, T5_CELESTIAL
    );

    private static ResourceLocation rl(String path) {
        return new ResourceLocation(AE2LightningTech.MODID, path);
    }

    private ArcBuiltinRules() {
    }
}
