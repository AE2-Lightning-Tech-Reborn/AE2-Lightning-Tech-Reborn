package com.moakiee.ae2lt.crafting.big;

import com.moakiee.thunderbolt.api.crafting.CraftingPlanningEngines;
import com.moakiee.thunderbolt.api.crafting.PlanningChoice;
import com.moakiee.thunderbolt.core.crafting.planner.CpSatPlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

/** Tianshu's configurable algorithms and dedicated menu eligibility. */
public final class BigCraftingPlanningPolicy {
    public static final ResourceLocation ECO_PLANNER = ResourceLocation.fromNamespaceAndPath("neoecoae", "planner");

    private BigCraftingPlanningPolicy() {}

    public static List<ResourceLocation> selectablePrivateEngines() {
        return CraftingPlanningEngines.isKnown(ECO_PLANNER)
                ? List.of(ThunderboltV2PlanningEngine.ID, ECO_PLANNER)
                : List.of(ThunderboltV2PlanningEngine.ID);
    }

    public static boolean enabled(boolean hasTianshu, List<PlanningChoice> choices) {
        return hasTianshu && !choices.isEmpty() && ownsEngine(choices.getFirst().engineId());
    }

    public static boolean ownsEngine(ResourceLocation selectedEngine) {
        return ThunderboltV2PlanningEngine.ID.equals(selectedEngine)
                || CpSatPlanningEngine.ID.equals(selectedEngine);
    }
}
