package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcDirection;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRayResult;
import com.moakiee.ae2lt.arc.engine.ArcRayStep;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ArcAnalyzerTraceTest {
    @Test
    void snapshotKeepsCurrentAxesAndFirstDisqualification() {
        var hint = new ArcAnalyzerSnapshotPacket.TargetBlockHint(new BlockPos(4, 3, 5),
                "block.ae2lt.celestial_blank", 2, 2, 1, 2, 6, false, 3, 12, false, false,
                "hud.ae2lt.arc.diag.missing_orthogonal_axis", 2, 3, "matrix", 0, new BlockPos(6, 1, 4),
                "excited", "12–31", "#1 P1", "item.minecraft.diamond", new BlockPos(7, 1, 4));
        var snapshot = new ArcAnalyzerSnapshotPacket(3, false, List.of(), hint,
                new ArcAnalyzerSnapshotPacket.StandHint("item.minecraft.diamond", true, "X8 / Z12"));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            ArcAnalyzerSnapshotPacket.STREAM_CODEC.encode(buffer, snapshot);
            assertEquals(snapshot, ArcAnalyzerSnapshotPacket.STREAM_CODEC.decode(buffer));
            assertEquals(0, buffer.readableBytes());
        } finally {
            buffer.release();
        }
    }

    @Test
    void foreignObstructionSurvivesTheHudLimitAndStopsPayment() {
        var rays = new ArrayList<ArcRayResult>();
        for (int z = 0; z < ArcAnalyzerSnapshotPacket.MAX_RAYS; z++) {
            rays.add(ArcRayResult.open(0, 0, 0, z, ArcDirection.E, 2, 0, z, ArcDirection.W,
                    List.of(ArcRayStep.deflector(1, 0, z, ArcDirection.E, null, false))));
        }
        rays.add(ArcRayResult.blocked(0, 0, 0, 100, ArcDirection.E, List.of(), 1, 0, 100,
                ArcBlockReason.FOREIGN_OBSTRUCTION));
        var selection = ArcRouteSelector.selectAndPay(false, true, true, rays, true, 0, 1, 24, 24);
        assertEquals(ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION, selection.status());
        assertFalse(selection.nextActive());
        assertEquals(0, selection.totalCost());
        var first = new WorldArcTickManager.CircuitTrace(rays, selection).snapshots().getFirst();
        assertEquals(ArcBlockReason.FOREIGN_OBSTRUCTION, first.blockReason());
        assertEquals(new BlockPos(1, 0, 100), first.blockedAt());
    }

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
