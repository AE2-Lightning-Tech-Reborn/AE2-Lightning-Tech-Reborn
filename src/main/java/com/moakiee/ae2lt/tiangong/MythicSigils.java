package com.moakiee.ae2lt.tiangong;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

public record MythicSigils(boolean supremacy, int malice) {
    public static final MythicSigils NONE = new MythicSigils(false, 0);
    private static final Codec<MythicSigils> CURRENT = RecordCodecBuilder.create(instance -> instance.group(
            Codec.BOOL.fieldOf("supremacy").forGetter(MythicSigils::supremacy),
            Codec.intRange(0, Integer.MAX_VALUE).fieldOf("malice").forGetter(MythicSigils::malice)
    ).apply(instance, MythicSigils::new));
    public static final Codec<MythicSigils> CODEC = Codec.withAlternative(CURRENT, Codec.intRange(0, 2),
            stage -> new MythicSigils(stage > 0, stage == 2 ? 1 : 0));

    int extraSlots(int active) {
        return supremacy ? 0 : active;
    }

    int usableMalice(int spareSlots) {
        return supremacy ? malice : Math.min(malice, Math.max(0, spareSlots));
    }
}
