package com.moakiee.ae2lt.arc.engine;

import net.minecraft.core.Direction;

/**
 * Six cardinal 3D directions matching arc-lab.html (E, S, W, N, U, D) and Minecraft Direction.
 */
public enum ArcDirection {
    E(1, 0, 0, ArcAxis.X, Direction.EAST, "E"),
    S(0, 0, 1, ArcAxis.Z, Direction.SOUTH, "S"),
    W(-1, 0, 0, ArcAxis.X, Direction.WEST, "W"),
    N(0, 0, -1, ArcAxis.Z, Direction.NORTH, "N"),
    U(0, 1, 0, ArcAxis.Y, Direction.UP, "U"),
    D(0, -1, 0, ArcAxis.Y, Direction.DOWN, "D");

    public static final ArcDirection[] VALUES = values();

    private final int dx;
    private final int dy;
    private final int dz;
    private final ArcAxis axis;
    private final Direction mcDirection;
    private final String code;

    ArcDirection(int dx, int dy, int dz, ArcAxis axis, Direction mcDirection, String code) {
        this.dx = dx;
        this.dy = dy;
        this.dz = dz;
        this.axis = axis;
        this.mcDirection = mcDirection;
        this.code = code;
    }

    public int dx() {
        return dx;
    }

    public int dy() {
        return dy;
    }

    public int dz() {
        return dz;
    }

    public ArcAxis axis() {
        return axis;
    }

    public Direction toMcDirection() {
        return mcDirection;
    }

    public String code() {
        return code;
    }

    public ArcDirection opposite() {
        return switch (this) {
            case E -> W;
            case W -> E;
            case S -> N;
            case N -> S;
            case U -> D;
            case D -> U;
        };
    }

    public static ArcDirection fromMcDirection(Direction direction) {
        return switch (direction) {
            case EAST -> E;
            case SOUTH -> S;
            case WEST -> W;
            case NORTH -> N;
            case UP -> U;
            case DOWN -> D;
        };
    }
}
