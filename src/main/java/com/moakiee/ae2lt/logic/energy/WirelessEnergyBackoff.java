package com.moakiee.ae2lt.logic.energy;

/**
 * Shared adaptive backoff policy across wireless and directed FE schedulers.
 *
 * <ul>
 *   <li>Active delivery (or deferred budget work) resets immediately to 1 tick,
 *       avoiding cold-start ramp latency when sleeping machines start drawing FE.</li>
 *   <li>Idle/blocked/no-FE ticks step gently through 1, 2, 3, 4 (covering short
 *       periodic consumers) before backing off exponentially to 20 ticks
 *       (1 -> 2 -> 3 -> 4 -> 6 -> 9 -> 14 -> 20).</li>
 * </ul>
 */
public final class WirelessEnergyBackoff {

    public static final int MIN_DELAY = 1;
    public static final int MAX_DELAY = 20;

    private WirelessEnergyBackoff() {}

    public static int nextDelay(int currentDelay, boolean active) {
        if (active) {
            return MIN_DELAY;
        }
        int delay = Math.max(MIN_DELAY, currentDelay);
        if (delay >= MAX_DELAY) {
            return MAX_DELAY;
        }
        int next = delay < 4 ? delay + 1 : delay + ((delay + 1) >> 1);
        return Math.min(MAX_DELAY, next);
    }
}
