package com.moakiee.ae2lt.crafting.big;

import com.moakiee.thunderbolt.api.crafting.CraftingPlanningEngines;
import com.moakiee.thunderbolt.api.crafting.PlanningChoice;
import com.moakiee.thunderbolt.core.crafting.planner.CpSatPlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV3PlanningEngine;
import net.minecraft.resources.Identifier;

import java.util.List;

/** Tianshu's configurable algorithms and dedicated menu eligibility. */
public final class BigCraftingPlanningPolicy {
    public static final Identifier DEFAULT_ENGINE = ThunderboltV3PlanningEngine.ID;
    public static final Identifier ECO_PLANNER = Identifier.fromNamespaceAndPath("neoecoae", "planner");

    private BigCraftingPlanningPolicy() {}

    public static List<Identifier> selectablePrivateEngines() {
        return CraftingPlanningEngines.isKnown(ECO_PLANNER)
                ? List.of(ThunderboltV3PlanningEngine.ID, ThunderboltV2PlanningEngine.ID, ECO_PLANNER)
                : List.of(ThunderboltV3PlanningEngine.ID, ThunderboltV2PlanningEngine.ID);
    }

    public static boolean enabled(boolean hasTianshu, List<PlanningChoice> choices) {
        return hasTianshu && !choices.isEmpty() && ownsEngine(choices.getFirst().engineId());
    }

    public static boolean ownsEngine(Identifier selectedEngine) {
        return ThunderboltV3PlanningEngine.ID.equals(selectedEngine)
                || ThunderboltV2PlanningEngine.ID.equals(selectedEngine)
                || CpSatPlanningEngine.ID.equals(selectedEngine);
    }
}
