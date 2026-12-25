package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import com.moakiee.ae2lt.arc.network.ArcVisualSyncPacket;
import net.minecraft.core.BlockPos;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Client-side cache of active world arc beams, ionization/catalyst markers,
 * unified product-formation bursts, and on-demand Arc Analyzer diagnostic snapshots.
 */
public final class ArcClientState {
    public static final int[] CIRCUIT_ARGB = {
            0xFF38BDF8, // Circuit slot 0: Cyan
            0xFFF59E0B, // Circuit slot 1: Amber
            0xFFC084FC, // Circuit slot 2: Purple
            0xFF34D399  // Circuit slot 3: Emerald
    };

    private static final int MAX_ACTIVE_FORM_BURSTS = 64;
    private static final double FORM_BURST_LIFETIME_TICKS = 11.0D; // 0.55s

    public static final class FormationBurst {
        public final BlockPos pos;
        public double spawnTime;
        public final double lifetimeTicks;

        FormationBurst(BlockPos pos, double spawnTime, double lifetimeTicks) {
            this.pos = pos;
            this.spawnTime = spawnTime;
            this.lifetimeTicks = lifetimeTicks;
        }
    }

    private static List<ArcVisualSyncPacket.ArcBeamData> activeBeams = Collections.emptyList();
    private static List<BlockPos> ionizedCells = Collections.emptyList();
    private static List<BlockPos> catalystCells = Collections.emptyList();
    private static long beamsExpireGameTime = -1L;

    private static final List<FormationBurst> ACTIVE_FORM_BURSTS = new ArrayList<>();

    private static @Nullable ArcAnalyzerSnapshotPacket analyzerSnapshot;
    private static long snapshotReceivedGameTime = -1L;

    private ArcClientState() {
    }

    public static void updateVisuals(ArcVisualSyncPacket packet, long clientGameTime, double smoothTime) {
        activeBeams = packet.beams();
        ionizedCells = packet.ionizedCells();
        catalystCells = packet.catalystCells();
        beamsExpireGameTime = clientGameTime + Math.max(4, packet.durationTicks());

        List<BlockPos> formed = packet.formedCells();
        if (formed != null && !formed.isEmpty()) {
            for (BlockPos pos : formed) {
                addOrReplaceBurst(pos, smoothTime);
            }
        }
    }

    private static void addOrReplaceBurst(BlockPos pos, double smoothTime) {
        for (int i = 0; i < ACTIVE_FORM_BURSTS.size(); i++) {
            if (ACTIVE_FORM_BURSTS.get(i).pos.equals(pos)) {
                ACTIVE_FORM_BURSTS.set(i, new FormationBurst(pos, smoothTime, FORM_BURST_LIFETIME_TICKS));
                return;
            }
        }
        if (ACTIVE_FORM_BURSTS.size() >= MAX_ACTIVE_FORM_BURSTS) {
            ACTIVE_FORM_BURSTS.remove(0);
        }
        ACTIVE_FORM_BURSTS.add(new FormationBurst(pos, smoothTime, FORM_BURST_LIFETIME_TICKS));
    }

    public static List<FormationBurst> getActiveFormBursts(double smoothTime) {
        if (ACTIVE_FORM_BURSTS.isEmpty()) {
            return Collections.emptyList();
        }
        ACTIVE_FORM_BURSTS.removeIf(b -> {
            if (smoothTime < b.spawnTime) {
                b.spawnTime = smoothTime;
            }
            return (smoothTime - b.spawnTime) >= b.lifetimeTicks;
        });
        return ACTIVE_FORM_BURSTS;
    }

    public static void updateAnalyzerSnapshot(ArcAnalyzerSnapshotPacket packet, long clientGameTime) {
        analyzerSnapshot = packet;
        snapshotReceivedGameTime = clientGameTime;
    }

    public static List<ArcVisualSyncPacket.ArcBeamData> getActiveBeams(long clientGameTime) {
        if (clientGameTime > beamsExpireGameTime) {
            return Collections.emptyList();
        }
        return activeBeams;
    }

    public static List<BlockPos> getIonizedCells(long clientGameTime) {
        if (clientGameTime > beamsExpireGameTime) {
            return Collections.emptyList();
        }
        return ionizedCells;
    }

    public static List<BlockPos> getCatalystCells(long clientGameTime) {
        if (clientGameTime > beamsExpireGameTime) {
            return Collections.emptyList();
        }
        return catalystCells;
    }

    public static @Nullable ArcAnalyzerSnapshotPacket getAnalyzerSnapshot(long clientGameTime) {
        if (analyzerSnapshot == null
                || clientGameTime < snapshotReceivedGameTime
                || clientGameTime - snapshotReceivedGameTime > 40L) {
            return null;
        }
        return analyzerSnapshot;
    }

    public static void clear() {
        activeBeams = Collections.emptyList();
        ionizedCells = Collections.emptyList();
        catalystCells = Collections.emptyList();
        beamsExpireGameTime = -1L;
        ACTIVE_FORM_BURSTS.clear();
        analyzerSnapshot = null;
        snapshotReceivedGameTime = -1L;
    }

    public static int circuitColor(int index) {
        return CIRCUIT_ARGB[Math.floorMod(index, CIRCUIT_ARGB.length)];
    }
}
