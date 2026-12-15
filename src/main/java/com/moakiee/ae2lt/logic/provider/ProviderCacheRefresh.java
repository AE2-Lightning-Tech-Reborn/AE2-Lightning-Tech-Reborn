package com.moakiee.ae2lt.logic.provider;

import net.minecraft.core.BlockPos;

/** Spread periodic maintenance across machines without changing their processing phase. */
final class ProviderCacheRefresh {
    static final int PERIOD = 20;

    private ProviderCacheRefresh() {}

    static long next(BlockPos pos, long now) {
        // Each axis cycles through all slots, including rows at chunk boundaries.
        int phase = Math.floorMod(pos.getX() + 7 * pos.getZ() + 13 * pos.getY(), PERIOD);
        int delay = phase - Math.floorMod(now, PERIOD);
        return now + (delay > 0 ? delay : delay + PERIOD);
    }

    static boolean isOnSlot(BlockPos pos, long now) {
        return Math.floorMod(pos.getX() + 7 * pos.getZ() + 13 * pos.getY(), PERIOD)
                == Math.floorMod(now, PERIOD);
    }

    /**
     * Returns the tick until which an already-populated live cache entry may be
     * reused, or {@code 0L} when it must refresh now. If a target was idle for
     * at least a full {@link #PERIOD}, re-staggers its refresh onto its normal
     * phase instead of rebuilding every target simultaneously on warm restart.
     */
    static long reuseUntilOrRefreshNow(BlockPos pos, long now, long scheduledTick) {
        if (scheduledTick == Long.MIN_VALUE || scheduledTick > now + PERIOD) {
            return 0L;
        }
        if (now < scheduledTick) {
            return scheduledTick;
        }
        if (now - scheduledTick >= PERIOD && !isOnSlot(pos, now)) {
            return next(pos, now);
        }
        return 0L;
    }
}
