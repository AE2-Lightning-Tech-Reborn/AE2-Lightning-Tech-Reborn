package com.moakiee.ae2lt.client.multiblock;

/** Layer filter mode for in-world multiblock projections. */
public enum ProjectionLayerMode {
    /** Automatically renders only the lowest incomplete layer and advances upward as layers are completed. */
    AUTO_LAYER,
    /** Renders every incomplete cell across all layers. */
    FULL,
    /** Renders incomplete cells from y = 0 up to the selected layer. */
    UP_TO,
    /** Renders only the selected layer. */
    SINGLE;

    public ProjectionLayerMode nextCycle() {
        return switch (this) {
            case AUTO_LAYER -> FULL;
            case FULL -> UP_TO;
            case UP_TO -> SINGLE;
            case SINGLE -> AUTO_LAYER;
        };
    }

    public String translationKey() {
        return switch (this) {
            case AUTO_LAYER -> "ae2lt.multiblock.projection.mode.auto_layer";
            case FULL -> "ae2lt.multiblock.projection.mode.full";
            case UP_TO -> "ae2lt.multiblock.projection.mode.up_to";
            case SINGLE -> "ae2lt.multiblock.projection.mode.single";
        };
    }
}
