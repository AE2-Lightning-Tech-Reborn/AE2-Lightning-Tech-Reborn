package com.moakiee.ae2lt.logic.provider;

/**
 * Probe spacing after a long run of rejections. With regular visits, a stride coprime
 * to a period P visits every phase in P probes. A single stride (or alternating two
 * every visit) can skip the same open window forever. Use whole runs instead.
 */
final class ColdProbeSchedule {
    private ColdProbeSchedule() {}

    static int normal(int index) {
        // 37 is coprime to every period through 100 except 37 and 74. A second run
        // of 74 probes spaced by 39 covers both. Keep the old 40-tick ceiling.
        int slot = Integer.remainderUnsigned(index, 174);
        return slot < 100 ? 37 : 39;
    }

    static int stalled(int index) {
        // Keep a previously successful machine close to its 100-tick idle rate.
        // Of periods through 100, only 97 requires the second run.
        int slot = Integer.remainderUnsigned(index, 197);
        return slot < 100 ? 97 : 95;
    }

    static int fast(int index) {
        // No period through 100 shares a factor with each of 10, 9 and 7.
        // Only multiples of 6 or 15 can be left after the first two runs.
        int slot = Integer.remainderUnsigned(index, 290);
        return slot < 100 ? 10 : slot < 200 ? 9 : 7;
    }
}
