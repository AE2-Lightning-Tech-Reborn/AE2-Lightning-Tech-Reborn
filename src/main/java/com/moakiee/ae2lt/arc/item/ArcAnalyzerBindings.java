package com.moakiee.ae2lt.arc.item;

import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

import java.util.ArrayList;
import java.util.List;

/**
 * DataComponent stored on the handheld Arc Analyzer item.
 * Holds up to 4 bound discharger coordinates (assigned cyan / amber / purple / emerald colors).
 */
public record ArcAnalyzerBindings(List<GlobalPos> dischargers) {
    public static final ArcAnalyzerBindings EMPTY = new ArcAnalyzerBindings(List.of());

    public static final Codec<ArcAnalyzerBindings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            GlobalPos.CODEC.listOf().optionalFieldOf("dischargers", List.of()).forGetter(ArcAnalyzerBindings::dischargers)
    ).apply(instance, ArcAnalyzerBindings::new));

    public static final StreamCodec<ByteBuf, ArcAnalyzerBindings> STREAM_CODEC =
            GlobalPos.STREAM_CODEC.apply(ByteBufCodecs.list(ArcConstants.MAX_ANALYZER_BINDINGS))
                    .map(ArcAnalyzerBindings::new, ArcAnalyzerBindings::dischargers);

    public ArcAnalyzerBindings {
        if (dischargers == null || dischargers.isEmpty()) {
            dischargers = List.of();
        } else if (dischargers.size() > ArcConstants.MAX_ANALYZER_BINDINGS) {
            dischargers = List.copyOf(dischargers.subList(0, ArcConstants.MAX_ANALYZER_BINDINGS));
        } else {
            dischargers = List.copyOf(dischargers);
        }
    }

    public boolean isEmpty() {
        return dischargers.isEmpty();
    }

    public ArcAnalyzerBindings lockSingle(GlobalPos pos) {
        return new ArcAnalyzerBindings(List.of(pos));
    }

    /**
     * Toggles a discharger in the multi-circuit watch group (max 4).
     * Returns null if already at max capacity and the target wasn't already bound.
     */
    public ArcAnalyzerBindings toggle(GlobalPos pos) {
        List<GlobalPos> next = new ArrayList<>(dischargers);
        if (next.remove(pos)) {
            return new ArcAnalyzerBindings(next);
        }
        if (next.size() >= ArcConstants.MAX_ANALYZER_BINDINGS) {
            return null;
        }
        next.add(pos);
        return new ArcAnalyzerBindings(next);
    }

    public int indexOf(GlobalPos pos) {
        return dischargers.indexOf(pos);
    }
}
