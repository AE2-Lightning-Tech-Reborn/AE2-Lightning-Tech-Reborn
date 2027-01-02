package com.moakiee.ae2lt.item.railgun;

import net.minecraft.util.StringRepresentable;

import com.mojang.serialization.Codec;

public enum RailgunModuleType implements StringRepresentable {
    CHARGE("charge"),
    LIGHTNING_COMPENSATION("lightning_compensation"),
    COMPUTE("compute"),
    SPEED("speed"),
    OVERLOAD_EXECUTION("overload_execution"),
    DISTANCE("distance"),
    MULTIDIMENSIONAL_EXECUTION("multidimensional_execution"),
    EHV_BEAM("ehv_beam"),
    MAGNET("magnet");

    public static final Codec<RailgunModuleType> CODEC = StringRepresentable.fromEnum(RailgunModuleType::values);
    // 1.20.1 has no StreamCodec/ByteBufCodecs (1.21 API); module data crosses the network
    // as a serialized name inside the stack NBT, so no buffer codec is needed here.

    private final String name;

    RailgunModuleType(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
