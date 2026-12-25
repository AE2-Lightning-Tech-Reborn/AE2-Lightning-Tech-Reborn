package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRayResult;
import com.moakiee.ae2lt.arc.engine.ArcRayStep;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ArcAnalyzerTraceTest {
    @Test
    void paidTurnSurvivesRayLimitWithOriginalCornersAndCost() {
        var candidates = new ArrayList<ArcRayResult>();
        for (int z = 1; z <= ArcAnalyzerSnapshotPacket.MAX_RAYS; z++) {
            candidates.add(ArcRayResult.open(0, 0, 0, z, ArcDirection.E, 3, 0, z, ArcDirection.W, List.of(
                    ArcRayStep.deflector(1, 0, z, ArcDirection.E, null, false),
                    ArcRayStep.deflector(2, 0, z, ArcDirection.E, null, false))));
        }
        candidates.add(ArcRayResult.open(0, 0, 0, 0, ArcDirection.E, 1, 1, -1, ArcDirection.D, List.of(
                ArcRayStep.deflector(1, 0, 0, ArcDirection.E, ArcPrismKind.SLASH, true),
                ArcRayStep.deflector(1, 0, -1, ArcDirection.N, ArcPrismKind.ZD, true))));
        var selection = ArcRouteSelector.selectAndPay(false, true, true, candidates, true, 0, 1, 24, 24);
        var rays = new WorldArcTickManager.CircuitTrace(candidates, selection).snapshots();
        assertEquals(ArcAnalyzerSnapshotPacket.MAX_RAYS, rays.size());
        var first = rays.getFirst();
        assertTrue(first.fired());
        assertEquals(2, first.cost());
        assertEquals("E→N N→U", first.deflectorDirections());
        assertEquals(List.of(BlockPos.ZERO, new BlockPos(1, 0, 0), new BlockPos(1, 0, -1),
                new BlockPos(1, 1, -1)), first.points());
        assertEquals("E→E E→E", rays.get(1).deflectorDirections());
        assertTrue(rays.stream().skip(1).allMatch(ray -> !ray.fired() && ray.cost() == 0));
    }
}
