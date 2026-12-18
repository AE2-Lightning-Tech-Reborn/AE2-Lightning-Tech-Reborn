package com.moakiee.ae2lt.crafting.algorithm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.math.BigInteger;
import java.util.List;
import java.util.Map;

import com.moakiee.thunderbolt.core.crafting.planner.CraftGraph;
import com.moakiee.thunderbolt.core.crafting.planner.CraftInput;
import com.moakiee.thunderbolt.core.crafting.planner.CraftOutput;
import com.moakiee.thunderbolt.core.crafting.planner.CraftPattern;
import com.moakiee.thunderbolt.core.crafting.planner.CraftPlannerV2;
import org.junit.jupiter.api.Test;

class CoreUpstreamArtifactContractTest {
    @Test
    void simultaneousCatalystsReserveTheirCombinedSeed() {
        var pattern = new CraftPattern<>("output", 1,
                List.of(CraftInput.returned("seed", 2), CraftInput.returned("seed", 3)), new Object());

        assertEquals(1, pattern.inputs().size());
        assertEquals(5, pattern.inputs().get(0).amount());
        assertEquals(BigInteger.valueOf(5), pattern.inputs().get(0).exactAmount());
    }

    @Test
    void jointProductionSharesOutputsAndPreservesTheStockLedger() {
        var graph = CraftGraph.<String>builder()
                .pattern("target", 1, List.of(CraftInput.of("main", 1), CraftInput.of("side", 1),
                        CraftInput.of("exact", 1), CraftInput.of("tag", 1)))
                .pattern(CraftPattern.weighted("main", 1, List.of(CraftInput.of("ore", 3)),
                        List.of(CraftOutput.of("side", 1)), new Object(), 3))
                .pattern(CraftPattern.weighted("side", 1, List.of(CraftInput.of("ore", 2)),
                        List.of(), new Object(), 4))
                .pattern(CraftPattern.tagConversion("exact", "tag", "exact"))
                .pattern(CraftPattern.tagConversion("alternate", "tag", "alternate"))
                .stock("main", 8).stock("ore", 24).stock("exact", 8).stock("alternate", 8).build();

        var result = CraftPlannerV2.planDetailed(graph, "target", 8);

        assertTrue(result.plan().feasible());
        assertEquals(BigInteger.valueOf(32), result.plan().executionCount());
        assertEquals(Map.of("ore", 24L, "exact", 8L, "alternate", 8L), result.plan().usedStock());
        assertEquals(8, graph.stock("main"));
        assertEquals(1, result.diagnostics().consumptionOptimizationProbes());
        assertEquals(1, result.diagnostics().consumptionOptimizationImprovements());
    }

    @Test
    void resolvedCoreExcludesNeoEcoAdapters() {
        var loader = CraftPattern.class.getClassLoader();
        for (String type : List.of("NeoEcoAllocatedApi", "NeoEcoFastPathBatchAdapter", "NeoEcoFastPathCompat")) {
            assertThrows(ClassNotFoundException.class,
                    () -> loader.loadClass("com.moakiee.thunderbolt.compat.neoeco." + type));
        }
    }
}
