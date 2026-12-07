package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;

import com.moakiee.thunderbolt.api.crafting.PlanningChoice;
import com.moakiee.thunderbolt.core.crafting.planner.CpSatPlanningEngine;
import com.moakiee.thunderbolt.core.crafting.planner.ThunderboltV2PlanningEngine;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

class BigCraftingPlanningPolicyTest {
    private static final PlanningChoice TIANSHU = PlanningChoice.engine(ThunderboltV2PlanningEngine.ID);
    private static final PlanningChoice CP_SAT = PlanningChoice.engine(CpSatPlanningEngine.ID);
    private static final PlanningChoice ECO = PlanningChoice.engine(BigCraftingPlanningPolicy.ECO_PLANNER);
    private static final PlanningChoice OTHER = PlanningChoice.engine(
            ResourceLocation.fromNamespaceAndPath("other", "exact"));

    @Test
    void absentCpuCannotEnableTheDedicatedEntry() {
        assertFalse(BigCraftingPlanningPolicy.enabled(false, List.of(TIANSHU, PlanningChoice.VANILLA)));
    }

    @Test
    void onlineCpuDoesNotEnableTheDedicatedEntryWhenAnotherPlannerComesFirst() {
        assertFalse(BigCraftingPlanningPolicy.enabled(true, List.of(OTHER, TIANSHU, PlanningChoice.VANILLA)));
        assertTrue(BigCraftingPlanningPolicy.enabled(true, List.of(TIANSHU, PlanningChoice.VANILLA)));
    }

    @Test
    void explicitVanillaSelectionDisablesTheDedicatedEntry() {
        assertFalse(BigCraftingPlanningPolicy.enabled(true, List.of(PlanningChoice.VANILLA)));
    }

    @Test
    void selectedTianshuCpSatEngineEnablesTheDedicatedEntry() {
        assertTrue(BigCraftingPlanningPolicy.enabled(true, List.of(CP_SAT, PlanningChoice.VANILLA)));
    }

    @Test
    void ecoFirstDoesNotEnableTheDedicatedEntryEvenWithV2AsFallback() {
        assertFalse(BigCraftingPlanningPolicy.enabled(true, List.of(ECO, TIANSHU, PlanningChoice.VANILLA)));
    }
}
