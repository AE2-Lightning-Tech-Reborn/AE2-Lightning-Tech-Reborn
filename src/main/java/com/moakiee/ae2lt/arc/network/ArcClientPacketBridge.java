package com.moakiee.ae2lt.arc.network;

import java.util.function.Consumer;

/**
 * Dedicated-server-safe bridge for S->C arc packets.
 * Client init registers handlers here; common code never references net.minecraft.client.* classes.
 */
public final class ArcClientPacketBridge {
    private static volatile Consumer<ArcVisualSyncPacket> visualHandler = pkt -> {
    };
    private static volatile Consumer<ArcAnalyzerSnapshotPacket> snapshotHandler = pkt -> {
    };

    private ArcClientPacketBridge() {
    }

    public static void registerClientHandlers(
            Consumer<ArcVisualSyncPacket> onVisual,
            Consumer<ArcAnalyzerSnapshotPacket> onSnapshot
    ) {
        visualHandler = onVisual != null ? onVisual : pkt -> {
        };
        snapshotHandler = onSnapshot != null ? onSnapshot : pkt -> {
        };
    }

    static void onVisualSync(ArcVisualSyncPacket packet) {
        visualHandler.accept(packet);
    }

    static void onAnalyzerSnapshot(ArcAnalyzerSnapshotPacket packet) {
        snapshotHandler.accept(packet);
    }
}
