package com.moakiee.ae2lt.item.railgun;

import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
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
    public static final StreamCodec<ByteBuf, RailgunModuleType> STREAM_CODEC =
            ByteBufCodecs.idMapper(i -> values()[i], RailgunModuleType::ordinal);

    private final String name;

    RailgunModuleType(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
