package com.moakiee.ae2lt.arc.engine;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.StringRepresentable;

/**
 * Arc sequencer program or external redstone input in the offline simulator.
 * Period is clamped to [2, 16] for CYCLE mode in MC devices (and >= 1 in offline simulation).
 * Bit i (LSB = step 0) indicates active when 1.
 */
public record ArcSchedule(Mode mode, int period, int bitMask, long pulseStartTick) {

    public static final int MIN_DEVICE_PERIOD = 2;
    public static final int MAX_DEVICE_PERIOD = 16;

    public static final Codec<ArcSchedule> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            StringRepresentable.fromEnum(Mode::values).fieldOf("mode").forGetter(ArcSchedule::mode),
            Codec.INT.fieldOf("period").forGetter(ArcSchedule::period),
            Codec.INT.fieldOf("bit_mask").forGetter(ArcSchedule::bitMask),
            Codec.LONG.optionalFieldOf("pulse_start_tick", 0L).forGetter(ArcSchedule::pulseStartTick)
    ).apply(instance, ArcSchedule::new));

    public static final StreamCodec<ByteBuf, ArcSchedule> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.idMapper(i -> Mode.values()[Math.floorMod(i, Mode.values().length)], Mode::ordinal),
            ArcSchedule::mode,
            ByteBufCodecs.VAR_INT,
            ArcSchedule::period,
            ByteBufCodecs.VAR_INT,
            ArcSchedule::bitMask,
            ByteBufCodecs.VAR_LONG,
            ArcSchedule::pulseStartTick,
            ArcSchedule::new
    );

    public enum Mode implements StringRepresentable {
        ALWAYS("always"),
        CYCLE("cycle"),
        ONCE("once"),
        PULSE("pulse"),
        CYCLE_PULSE("cycle_pulse");

        private final String serializedName;

        Mode(String serializedName) {
            this.serializedName = serializedName;
        }

        @Override
        public String getSerializedName() {
            return serializedName;
        }

        public Mode nextSequencerMode() {
            return switch (this) {
                case ALWAYS -> CYCLE;
                case CYCLE -> CYCLE_PULSE;
                default -> ALWAYS;
            };
        }

        public static Mode sequencerMode(String name) {
            if (ALWAYS.serializedName.equals(name)) return ALWAYS;
            if (CYCLE_PULSE.serializedName.equals(name)) return CYCLE_PULSE;
            return CYCLE;
        }
    }

    public ArcSchedule {
        if (mode == null) {
            mode = Mode.ALWAYS;
        }
        period = Math.max(1, Math.min(31, period));
    }

    public static ArcSchedule always() {
        return new ArcSchedule(Mode.ALWAYS, 8, 0xFF, 0L);
    }

    public static ArcSchedule cycle(int period, int bitMask) {
        int clamped = Math.max(1, Math.min(31, period));
        return new ArcSchedule(Mode.CYCLE, clamped, bitMask, 0L);
    }

    public static ArcSchedule cycleBits(int... bits) {
        int mask = 0;
        for (int i = 0; i < bits.length && i < 31; i++) {
            if (bits[i] != 0) {
                mask |= (1 << i);
            }
        }
        return cycle(Math.max(1, bits.length), mask);
    }

    public static ArcSchedule onceBits(int... bits) {
        int mask = 0;
        for (int i = 0; i < bits.length && i < 31; i++) {
            if (bits[i] != 0) {
                mask |= (1 << i);
            }
        }
        return new ArcSchedule(Mode.ONCE, Math.max(1, bits.length), mask, 0L);
    }

    public static ArcSchedule pulse(long startTick) {
        return new ArcSchedule(Mode.PULSE, ArcConstants.PULSE_TOTAL_TICKS, 0x1F, startTick);
    }

    public boolean isActive(long arcTick) {
        return switch (mode) {
            case ALWAYS -> true;
            case PULSE -> arcTick >= pulseStartTick && arcTick < pulseStartTick + ArcConstants.PULSE_TOTAL_TICKS;
            case ONCE -> arcTick >= 0 && arcTick < period && ((bitMask >>> (int) arcTick) & 1) != 0;
            case CYCLE, CYCLE_PULSE -> isStepEnabled(currentStep(arcTick));
        };
    }

    public int currentStep(long arcTick) {
        return (int) Math.floorMod(arcTick, period);
    }

    public boolean isStepEnabled(int step) {
        if (step < 0 || step >= period) {
            return false;
        }
        return ((bitMask >>> step) & 1) != 0;
    }

    public ArcSchedule withToggledStep(int step) {
        if (step < 0 || step >= period) {
            return this;
        }
        return new ArcSchedule(mode, period, bitMask ^ (1 << step), pulseStartTick);
    }

    public ArcSchedule withDevicePeriod(int newPeriod) {
        int clamped = Math.max(MIN_DEVICE_PERIOD, Math.min(MAX_DEVICE_PERIOD, newPeriod));
        int validMask = bitMask & ((1 << clamped) - 1);
        return new ArcSchedule(mode, clamped, validMask, pulseStartTick);
    }

    public ArcSchedule withMode(Mode newMode) {
        return new ArcSchedule(newMode, period, bitMask, pulseStartTick);
    }
}
