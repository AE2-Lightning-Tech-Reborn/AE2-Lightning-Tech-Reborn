package com.moakiee.ae2lt.celestweave.module;

import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

public enum ReachDistanceOption {
    ONE("+2 / +1", 2.0D, 1.0D),
    TWO("+4 / +2", 4.0D, 2.0D),
    FOUR("+8 / +4", 8.0D, 4.0D);

    public static final String CONFIG_KEY = "reach_range";

    private final String label;
    private final double blockBonus;
    private final double entityBonus;

    ReachDistanceOption(String label, double blockBonus, double entityBonus) {
        this.label = label;
        this.blockBonus = blockBonus;
        this.entityBonus = entityBonus;
    }

    public String id() {
        return name();
    }

    public String label() {
        return label;
    }

    public double blockBonus() {
        return blockBonus;
    }

    public double entityBonus() {
        return entityBonus;
    }

    public StringTag toTag() {
        return StringTag.valueOf(id());
    }

    public static ReachDistanceOption fromTag(Tag tag) {
        return tag instanceof StringTag stringTag
                ? fromId(stringTag.getAsString())
                : ONE;
    }

    public static ReachDistanceOption fromId(String id) {
        if (id != null) {
            for (ReachDistanceOption option : values()) {
                if (option.id().equalsIgnoreCase(id) || option.label.equalsIgnoreCase(id)) {
                    return option;
                }
            }
        }
        return ONE;
    }
}
