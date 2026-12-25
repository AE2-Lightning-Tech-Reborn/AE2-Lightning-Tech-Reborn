package com.moakiee.ae2lt.arc.engine;

import com.moakiee.ae2lt.AE2LightningTech;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;

/**
 * Canonical T1-T5 built-in recipe definitions matching the v4 datapack JSON files and arc-lab.html.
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

    public static final ArcRecipeRule T1_ALLOY = new ArcRecipeRule(
            rl("arc_processing/ionized_alloy"),
            ALLOY_BLANK_ID,
            ALLOY_BLOCK_ID,
            ArcConstants.WARM_ARC_MIN_LENGTH,
            false,
            1,
            false,
            true,
            null,
            ArcProductBehavior.CONDUCTOR_BRIDGE
    );

    public static final ArcRecipeRule T2_CRYSTAL = new ArcRecipeRule(
            rl("arc_processing/phase_crystal"),
            CRYSTAL_BLANK_ID,
            CRYSTAL_BLOCK_ID,
            ArcConstants.LONG_ARC_MIN_LENGTH,
            true,
            1,
            false,
            false,
            null,
            ArcProductBehavior.INSULATOR
    );

    public static final ArcRecipeRule T3_CORE = new ArcRecipeRule(
            rl("arc_processing/phase_core"),
            CORE_BLANK_ID,
            CORE_BLOCK_ID,
            ArcConstants.LONG_ARC_MIN_LENGTH,
            false,
            2,
            false,
            false,
            null,
            ArcProductBehavior.IONIZING_CATALYST
    );

    public static final ArcRecipeRule T4_FIRMAMENT_ARC = new ArcRecipeRule(
            rl("arc_processing/firmament_arc_core"),
            FIRMAMENT_ARC_BLANK_ID,
            FIRMAMENT_ARC_CORE_BLOCK_ID,
            ArcConstants.LONG_ARC_MIN_LENGTH,
            false,
            1,
            false,
            false,
            new ArcPreheatSpec(
                    ArcConstants.WARM_ARC_MIN_LENGTH,
                    ArcConstants.WARM_ARC_MAX_LENGTH,
                    ArcConstants.DEFAULT_PREHEAT_TICKS,
                    ArcConstants.DEFAULT_MAX_HOLD,
                    SCORCHED_FIRMAMENT_ARC_ID
            ),
            ArcProductBehavior.PHASE_PRISM
    );

    public static final ArcRecipeRule T5_CELESTIAL = new ArcRecipeRule(
            rl("arc_processing/celestial_singularity_core"),
            CELESTIAL_BLANK_ID,
            CELESTIAL_BLOCK_ID,
            ArcConstants.LONG_ARC_MIN_LENGTH,
            false,
            3,
            true,
            false,
            new ArcPreheatSpec(
                    ArcConstants.WARM_ARC_MIN_LENGTH,
                    ArcConstants.WARM_ARC_MAX_LENGTH,
                    ArcConstants.DEFAULT_PREHEAT_TICKS,
                    ArcConstants.DEFAULT_MAX_HOLD,
                    SCORCHED_CELESTIAL_ID
            ),
            ArcProductBehavior.INSULATOR
    );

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
        return ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, path);
    }

    private ArcBuiltinRules() {
    }
}
