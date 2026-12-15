package com.moakiee.ae2lt.client.multiblock;

import java.util.Objects;

import com.moakiee.ae2lt.logic.multiblock.MultiblockOrientation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DirectionProperty;

/**
 * Projection metadata linking a {@code MultiblockStructureRecipe} to its real controller block,
 * horizontal orientation convention and default projection layer mode.
 */
public record MultiblockProjectionSpec(
        ResourceLocation recipeId,
        Block controllerBlock,
        DirectionProperty facingProperty,
        Direction canonicalFacing,
        boolean controllerFacesPlayer,
        ProjectionLayerMode defaultLayerMode) {

    public MultiblockProjectionSpec {
        Objects.requireNonNull(recipeId, "recipeId");
        Objects.requireNonNull(controllerBlock, "controllerBlock");
        Objects.requireNonNull(facingProperty, "facingProperty");
        Objects.requireNonNull(canonicalFacing, "canonicalFacing");
        Objects.requireNonNull(defaultLayerMode, "defaultLayerMode");
        if (canonicalFacing.getAxis() == Direction.Axis.Y) {
            throw new IllegalArgumentException("canonicalFacing must be horizontal: " + canonicalFacing);
        }
    }

    public Rotation rotation(Direction targetFacing) {
        return MultiblockOrientation.rotation(canonicalFacing, targetFacing);
    }

    public BlockPos worldPos(BlockPos anchor, BlockPos controllerLocal, BlockPos localPos, Direction targetFacing) {
        return MultiblockOrientation.worldPos(anchor, controllerLocal, localPos, canonicalFacing, targetFacing);
    }

    public Direction placementFacing(Direction playerFacing) {
        return MultiblockOrientation.placementFacing(playerFacing, controllerFacesPlayer);
    }

    /**
     * Lifts a freehand base position by the controller's local Y offset so the structure's
     * bottom layer ({@code y = 0}) rests flush on {@code basePos}.
     */
    public BlockPos freehandAnchor(BlockPos basePos, BlockPos controllerLocal) {
        Objects.requireNonNull(basePos, "basePos");
        Objects.requireNonNull(controllerLocal, "controllerLocal");
        return basePos.above(controllerLocal.getY());
    }

    public boolean matchesController(BlockState state) {
        return state != null && state.is(controllerBlock) && state.hasProperty(facingProperty);
    }

    public Direction readFacing(BlockState state, Direction fallback) {
        if (matchesController(state)) {
            Direction value = state.getValue(facingProperty);
            if (value.getAxis() != Direction.Axis.Y) {
                return value;
            }
        }
        return fallback;
    }
}
