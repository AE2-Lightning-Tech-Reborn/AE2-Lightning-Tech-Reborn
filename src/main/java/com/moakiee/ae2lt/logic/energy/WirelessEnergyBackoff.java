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

    /**
     * Returns a step count in {@code [1, MAX_DELAY]} that lands {@code currentTick + steps}
     * exactly on {@code targetPhase (mod MAX_DELAY)}.
     *
     * <ul>
     *   <li>Per-BE schedulers ({@link WirelessEnergyDistributor}) pass a per-BE phase so
     *       all deep-sleeping targets of one BE coalesce into a single wakeup slot while
     *       multiple BEs stagger across the 20-tick cycle.</li>
     *   <li>Global registries ({@link WirelessEnergyEndpoints}) pass a per-endpoint phase
     *       so thousands of bulk-bound targets disperse uniformly across all 20 phases
     *       with zero thundering-herd resonance.</li>
     * </ul>
     */
    public static int alignedPhaseSteps(long currentTick, int targetPhase) {
        int normalizedTarget = Math.floorMod(targetPhase, MAX_DELAY);
        int currentPhase = Math.floorMod(currentTick, MAX_DELAY);
        int delta = normalizedTarget - currentPhase;
        return delta <= 0 ? delta + MAX_DELAY : delta;
    }
}
