package com.moakiee.ae2lt.arc.engine;

/**
 * Authoritative v4 World Arc Processing constants, kept 100% aligned with arc-lab.html.
 */
public final class ArcConstants {
    public static final int MAX_RAY_STEPS = 32;
    public static final int MAX_PRISM_BOUNCES = 6;

    public static final int COLD_IGNITION_MAX_GAP = 2;

    public static final int WARM_ARC_MIN_LENGTH = 4;
    public static final int WARM_ARC_MAX_LENGTH = 8;
    public static final int LONG_ARC_MIN_LENGTH = 12;

    public static final int SURGE_MIN_AGE = 1;
    public static final int SURGE_MAX_AGE = 4;
    public static final int PULSE_TOTAL_TICKS = 5;

    public static final int RESISTANCE_COLD = 2;
    public static final int RESISTANCE_IONIZED = 1;
    public static final int RESISTANCE_BALLAST = 6;

    public static final int BASE_STEP_COST = 1;
    public static final int DEFLECTOR_EXTRA_COST = 4;
    public static final int PRIORITY_NORMAL = 0;
    public static final int PRIORITY_DEFLECTOR = 1;

    public static final int MATRIX_BONUS_POWER = 48;
    public static final int MATRIX_BONUS_ENERGY = 80;

    public static final int DEFAULT_PREHEAT_TICKS = 2;
    public static final int DEFAULT_MAX_HOLD = 2;

    public static final int DEFAULT_ARC_TICK_INTERVAL = 10;
    public static final int MIN_ARC_TICK_INTERVAL = 4;
    public static final int DEFAULT_MAX_NETWORK_NODES = 512;
    public static final int MAX_ANALYZER_BINDINGS = 4;

    private ArcConstants() {
    }
}
