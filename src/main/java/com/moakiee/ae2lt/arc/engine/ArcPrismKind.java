package com.moakiee.ae2lt.arc.engine;

import net.minecraft.util.StringRepresentable;
import org.jetbrains.annotations.Nullable;

/**
 * Six bidirectional 45-degree 3D prism orientations, matching arc-lab.html PRISMS exactly.
 */
public enum ArcPrismKind implements StringRepresentable {
    SLASH("slash", "/", "XZ"),
    BACKSLASH("backslash", "\\", "XZ"),
    XU("xu", "X↗", "XY"),
    XD("xd", "X↘", "XY"),
    ZU("zu", "Z↗", "ZY"),
    ZD("zd", "Z↘", "ZY");

    public static final ArcPrismKind[] VALUES = values();

    private final String serializedName;
    private final String symbol;
    private final String plane;

    ArcPrismKind(String serializedName, String symbol, String plane) {
        this.serializedName = serializedName;
        this.symbol = symbol;
        this.plane = plane;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }

    public String symbol() {
        return symbol;
    }

    public String plane() {
        return plane;
    }

    public ArcPrismKind next() {
        return VALUES[(ordinal() + 1) % VALUES.length];
    }

    /**
     * Reflects an incoming ray direction by 90 degrees, or returns null if the ray hits perpendicular to the mirror plane.
     */
    public @Nullable ArcDirection reflect(ArcDirection incoming) {
        return switch (this) {
            case SLASH -> switch (incoming) {
                case E -> ArcDirection.N;
                case N -> ArcDirection.E;
                case W -> ArcDirection.S;
                case S -> ArcDirection.W;
                case U, D -> null;
            };
            case BACKSLASH -> switch (incoming) {
                case E -> ArcDirection.S;
                case S -> ArcDirection.E;
                case W -> ArcDirection.N;
                case N -> ArcDirection.W;
                case U, D -> null;
            };
            case XU -> switch (incoming) {
                case E -> ArcDirection.U;
                case U -> ArcDirection.E;
                case W -> ArcDirection.D;
                case D -> ArcDirection.W;
                case N, S -> null;
            };
            case XD -> switch (incoming) {
                case E -> ArcDirection.D;
                case D -> ArcDirection.E;
                case W -> ArcDirection.U;
                case U -> ArcDirection.W;
                case N, S -> null;
            };
            case ZU -> switch (incoming) {
                case S -> ArcDirection.U;
                case U -> ArcDirection.S;
                case N -> ArcDirection.D;
                case D -> ArcDirection.N;
                case E, W -> null;
            };
            case ZD -> switch (incoming) {
                case S -> ArcDirection.D;
                case D -> ArcDirection.S;
                case N -> ArcDirection.U;
                case U -> ArcDirection.N;
                case E, W -> null;
            };
        };
    }

    /**
     * Deterministic T4 Firmament Arc Core polarization rule from lock-in axis mask (matches arc-lab.html line 1763):
     * X -> '/', else Z -> '\\', else Y -> 'XU'.
     */
    public static ArcPrismKind fromLockAxisMask(int lockAxisMask) {
        if ((lockAxisMask & ArcAxis.X.bit()) != 0) {
            return SLASH;
        }
        if ((lockAxisMask & ArcAxis.Z.bit()) != 0) {
            return BACKSLASH;
        }
        return XU;
    }
}
