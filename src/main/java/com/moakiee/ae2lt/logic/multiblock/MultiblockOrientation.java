package com.moakiee.ae2lt.logic.multiblock;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Rotation;

/**
 * Shared horizontal orientation and local-to-world coordinate math for AE2LT multiblocks.
 *
 * <p>Every code-defined multiblock template defines its local space around a canonical horizontal
 * controller facing ({@code EAST} for Matrix, {@code WEST} for Tianshu, {@code NORTH} for Large
 * Overload Factory). Rotating from {@code canonicalFacing} to {@code targetFacing} uses the same
 * right-handed 90-degree step table for both block positions and {@link Rotation}-aware block states.</p>
 */
public final class MultiblockOrientation {
    private MultiblockOrientation() {
    }

    public static Rotation rotation(Direction canonicalFacing, Direction targetFacing) {
        validateHorizontal(canonicalFacing, "canonicalFacing");
        validateHorizontal(targetFacing, "targetFacing");
        int steps = Math.floorMod(targetFacing.get2DDataValue() - canonicalFacing.get2DDataValue(), 4);
        return switch (steps) {
            case 0 -> Rotation.NONE;
            case 1 -> Rotation.CLOCKWISE_90;
            case 2 -> Rotation.CLOCKWISE_180;
            case 3 -> Rotation.COUNTERCLOCKWISE_90;
            default -> throw new IllegalStateException("Unexpected rotation step: " + steps);
        };
    }

    public static BlockPos worldPos(
            BlockPos controllerPos,
            BlockPos controllerLocal,
            BlockPos localPos,
            Direction canonicalFacing,
            Direction targetFacing) {
        Objects.requireNonNull(controllerPos, "controllerPos");
        Objects.requireNonNull(controllerLocal, "controllerLocal");
        Objects.requireNonNull(localPos, "localPos");
        return worldPos(controllerPos, controllerLocal, localPos, rotation(canonicalFacing, targetFacing));
    }

    public static BlockPos worldPos(
            BlockPos controllerPos,
            BlockPos controllerLocal,
            BlockPos localPos,
            Rotation rotation) {
        Objects.requireNonNull(controllerPos, "controllerPos");
        Objects.requireNonNull(controllerLocal, "controllerLocal");
        Objects.requireNonNull(localPos, "localPos");
        Objects.requireNonNull(rotation, "rotation");
        int dx = localPos.getX() - controllerLocal.getX();
        int dy = localPos.getY() - controllerLocal.getY();
        int dz = localPos.getZ() - controllerLocal.getZ();
        return switch (rotation) {
            case NONE -> controllerPos.offset(dx, dy, dz);
            case CLOCKWISE_90 -> controllerPos.offset(-dz, dy, dx);
            case CLOCKWISE_180 -> controllerPos.offset(-dx, dy, -dz);
            case COUNTERCLOCKWISE_90 -> controllerPos.offset(dz, dy, -dx);
        };
    }

    /**
     * Resolves the controller facing that makes a structure extend away from the player during
     * freehand placement or crosshair projection.
     */
    public static Direction placementFacing(Direction playerFacing, boolean controllerFacesPlayer) {
        validateHorizontal(playerFacing, "playerFacing");
        return controllerFacesPlayer ? playerFacing.getOpposite() : playerFacing;
    }

    private static void validateHorizontal(Direction direction, String name) {
        Objects.requireNonNull(direction, name);
        if (direction.getAxis() == Direction.Axis.Y) {
            throw new IllegalArgumentException(name + " must be horizontal: " + direction);
        }
    }
}
