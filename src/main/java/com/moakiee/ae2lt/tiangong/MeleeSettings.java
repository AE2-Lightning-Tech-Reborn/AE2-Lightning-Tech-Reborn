package com.moakiee.ae2lt.tiangong;

import java.math.BigDecimal;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.util.Mth;

public record MeleeSettings(boolean compute, int damage, boolean acceleration, int speedTenths) {
    public static final int OVERLOAD_BASE_DAMAGE = 300;
    public static final int DAMAGE_PER_MODULE = 16;
    public static final int SPEED_PER_MODULE = 50;
    public static final MeleeSettings DEFAULT = new MeleeSettings(true, 2 * DAMAGE_PER_MODULE, true, 2 * SPEED_PER_MODULE);
    static final Codec<MeleeSettings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("compute").forGetter(MeleeSettings::compute),
            Codec.intRange(0, DEFAULT.damage()).fieldOf("damage").forGetter(MeleeSettings::damage),
            Codec.BOOL.fieldOf("acceleration").forGetter(MeleeSettings::acceleration),
            Codec.intRange(0, DEFAULT.speedTenths()).fieldOf("speed_tenths").forGetter(MeleeSettings::speedTenths)
    ).apply(instance, MeleeSettings::new));

    public int damageBonus(int count) {
        return compute ? Math.min(damage, count * DAMAGE_PER_MODULE) : 0;
    }

    public double speedBonus(int count) {
        return acceleration ? Math.min(speedTenths, count * SPEED_PER_MODULE) / 10.0 : 0;
    }

    MeleeSettings toggle(boolean speed, boolean enabled) {
        return speed ? new MeleeSettings(compute, damage, enabled, speedTenths)
                : new MeleeSettings(enabled, damage, acceleration, speedTenths);
    }

    static String format(boolean speed, int units) {
        return BigDecimal.valueOf(units, speed ? 1 : 0).toPlainString();
    }

    int selected(boolean speed, int maximum) {
        return Math.min(speed ? speedTenths : damage, maximum);
    }

    MeleeSettings adjust(boolean speed, int maximum, String input, int direction) {
        int units;
        if (direction != 0) {
            units = Mth.clamp(selected(speed, maximum) + Integer.signum(direction), 0, maximum);
            if (units == selected(speed, maximum)) return this;
        } else {
            if (!input.matches(speed ? "[0-9]{1,2}([.][0-9])?" : "[0-9]{1,2}")) return null;
            units = new BigDecimal(input).movePointRight(speed ? 1 : 0).intValueExact();
            if (units > maximum) return null;
        }
        return speed ? new MeleeSettings(compute, damage, acceleration, units)
                : new MeleeSettings(compute, units, acceleration, speedTenths);
    }
}
