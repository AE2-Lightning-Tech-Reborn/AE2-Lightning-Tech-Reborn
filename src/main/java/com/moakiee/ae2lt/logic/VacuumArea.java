package com.moakiee.ae2lt.logic;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;

/** Block-aligned dimensions. An even span extends one more block on the positive side. */
public record VacuumArea(int sizeX, int sizeY, int sizeZ, int offsetX, int offsetY, int offsetZ) {
    public static final VacuumArea DEFAULT = new VacuumArea(9, 7, 9, 0, 0, 0);
    public static final int MAX_SIZE = 25;
    public static final int MAX_OFFSET = 50;
    public static final int VALUES = 6;
    // Six unsigned fields share one long with the device flags during AE2 menu sync.
    private static final int WIDTH = 7;
    private static final long MASK = (1L << WIDTH) - 1;
    public static final int BITS = VALUES * WIDTH;

    public VacuumArea {
        if (sizeX < 1 || sizeX > MAX_SIZE || sizeY < 1 || sizeY > MAX_SIZE || sizeZ < 1 || sizeZ > MAX_SIZE
                || offsetX < -MAX_OFFSET || offsetX > MAX_OFFSET || offsetY < -MAX_OFFSET
                || offsetY > MAX_OFFSET || offsetZ < -MAX_OFFSET || offsetZ > MAX_OFFSET)
            throw new IllegalArgumentException("Invalid vacuum dimensions or offset");
    }

    public AABB bounds(BlockPos anchor) {
        var min = anchor.offset(offsetX - (sizeX-1)/2, offsetY - (sizeY-1)/2, offsetZ - (sizeZ-1)/2);
        return new AABB(min.getX(), min.getY(), min.getZ(),
                min.getX()+sizeX, min.getY()+sizeY, min.getZ()+sizeZ);
    }

    public int value(int field) {
        return switch (field) {
            case 0 -> sizeX;
            case 1 -> sizeY;
            case 2 -> sizeZ;
            case 3 -> offsetX;
            case 4 -> offsetY;
            case 5 -> offsetZ;
            default -> throw new IllegalArgumentException("Unknown vacuum parameter");
        };
    }

    public static int min(int field) { return field < 3 ? 1 : -MAX_OFFSET; }
    public static int max(int field) { return field < 3 ? MAX_SIZE : MAX_OFFSET; }

    public VacuumArea adjust(int field, int delta) {
        long next = Math.max(min(field), Math.min(max(field), (long) value(field) + delta));
        int shift = field * WIDTH;
        return unpack((pack() & ~(MASK << shift)) | ((next - min(field)) << shift));
    }

    public long pack() {
        long packed = 0;
        for (int i = 0; i < VALUES; i++) packed |= (long) (value(i) - min(i)) << (WIDTH * i);
        return packed;
    }

    private static int decode(long bits, int field) {
        return (int) ((bits >>> (WIDTH * field)) & MASK) + min(field);
    }

    public static VacuumArea unpack(long bits) {
        if (bits >>> BITS != 0) throw new IllegalArgumentException("Invalid vacuum area");
        return new VacuumArea(decode(bits, 0), decode(bits, 1), decode(bits, 2),
                decode(bits, 3), decode(bits, 4), decode(bits, 5));
    }
}
