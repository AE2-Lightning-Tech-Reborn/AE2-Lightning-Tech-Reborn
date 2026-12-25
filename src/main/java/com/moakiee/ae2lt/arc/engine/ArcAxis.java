package com.moakiee.ae2lt.arc.engine;

/**
 * Orthogonal 3D axis of an arc segment, backed by a compact 3-bit mask for zero-allocation tracking.
 */
public enum ArcAxis {
    X(1 << 0, "X"),
    Y(1 << 1, "Y"),
    Z(1 << 2, "Z");

    public static final int ALL_3D_MASK = X.bit | Y.bit | Z.bit;
    public static final int HORIZONTAL_MASK = X.bit | Z.bit;

    private final int bit;
    private final String label;

    ArcAxis(int bit, String label) {
        this.bit = bit;
        this.label = label;
    }

    public int bit() {
        return bit;
    }

    public String label() {
        return label;
    }

    public static int axisCount(int mask) {
        return Integer.bitCount(mask & ALL_3D_MASK);
    }

    public static String formatMask(int mask) {
        StringBuilder sb = new StringBuilder(5);
        if ((mask & X.bit) != 0) {
            sb.append('X');
        }
        if ((mask & Y.bit) != 0) {
            if (!sb.isEmpty()) sb.append('+');
            sb.append('Y');
        }
        if ((mask & Z.bit) != 0) {
            if (!sb.isEmpty()) sb.append('+');
            sb.append('Z');
        }
        return sb.toString();
    }
}
