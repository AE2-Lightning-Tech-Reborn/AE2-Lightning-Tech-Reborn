package com.moakiee.ae2lt.arc.engine;

import net.minecraft.util.StringRepresentable;

/**
 * Topological behavior of a formed world-arc product block in subsequent arc ticks.
 */
public enum ArcProductBehavior implements StringRepresentable {
    CONDUCTOR_BRIDGE("conductor_bridge"),
    INSULATOR("insulator"),
    IONIZING_CATALYST("ionizing_catalyst"),
    RESONANT_PRISM("resonant_prism");

    private final String serializedName;

    ArcProductBehavior(String serializedName) {
        this.serializedName = serializedName;
    }

    @Override
    public String getSerializedName() {
        return serializedName;
    }
}
