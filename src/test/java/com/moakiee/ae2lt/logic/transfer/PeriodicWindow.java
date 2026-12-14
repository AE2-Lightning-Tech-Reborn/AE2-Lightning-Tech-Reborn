package com.moakiee.ae2lt.logic.transfer;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.function.IntUnaryOperator;

public final class PeriodicWindow {
    public static final int START = 500;
    public static final int END = 10_000;
    private static final int PERIOD = 20;

    private PeriodicWindow() {}

    public static boolean open(int tick, int phase) {
        return tick >= START && (phase == -1 || tick % PERIOD == phase);
    }

    public static void verify(String scenario, int maxWait, boolean requireAllPhases, IntUnaryOperator firstTransfer) {
        int continuous = firstTransfer.applyAsInt(-1);
        assertTrue(continuous >= START && continuous <= START + maxWait,
                scenario + " continuous recovery at " + continuous);
        var missed = new ArrayList<Integer>();
        int longestWait = 0;
        for (int phase = 0; phase < PERIOD; phase++) {
            int first = firstTransfer.applyAsInt(phase);
            if (first == -1) {
                missed.add(phase);
            } else {
                assertTrue(first < END && open(first, phase), scenario + " transferred outside phase " + phase);
                longestWait = Math.max(longestWait, first - START);
            }
        }
        String report = scenario + " continuousWait=" + (continuous - START) + " maxHitWait=" + longestWait
                + " missed=" + missed;
        System.out.println(report);
        assertTrue(missed.size() < PERIOD, report);
        if (requireAllPhases) assertTrue(missed.isEmpty(), report);
    }
}
