package com.moakiee.ae2lt.arc.item;

import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/**
 * NBT-backed watch group stored on the handheld Arc Analyzer item.
 * Holds up to 4 bound discharger coordinates (assigned cyan / amber / purple / emerald colors).
 */
public record ArcAnalyzerBindings(List<GlobalPos> dischargers) {
    public static final ArcAnalyzerBindings EMPTY = new ArcAnalyzerBindings(List.of());

    public static final Codec<ArcAnalyzerBindings> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            GlobalPos.CODEC.listOf().optionalFieldOf("dischargers", List.of()).forGetter(ArcAnalyzerBindings::dischargers)
    ).apply(instance, ArcAnalyzerBindings::new));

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

    public ListTag toTag() {
        ListTag list = new ListTag();
        for (GlobalPos gp : dischargers) {
            CompoundTag entry = new CompoundTag();
            entry.putString("Dim", gp.dimension().location().toString());
            entry.putLong("Pos", gp.pos().asLong());
            list.add(entry);
        }
        return list;
    }

    public static ArcAnalyzerBindings fromTag(ListTag list) {
        if (list == null || list.isEmpty()) {
            return EMPTY;
        }
        List<GlobalPos> out = new ArrayList<>(Math.min(list.size(), ArcConstants.MAX_ANALYZER_BINDINGS));
        for (int i = 0; i < list.size() && out.size() < ArcConstants.MAX_ANALYZER_BINDINGS; i++) {
            CompoundTag entry = list.getCompound(i);
            ResourceLocation dimId = ResourceLocation.tryParse(entry.getString("Dim"));
            if (dimId != null) {
                ResourceKey<Level> dim = ResourceKey.create(Registries.DIMENSION, dimId);
                out.add(GlobalPos.of(dim, BlockPos.of(entry.getLong("Pos"))));
            }
        }
        return out.isEmpty() ? EMPTY : new ArcAnalyzerBindings(out);
    }

    public static ArcAnalyzerBindings readFrom(CompoundTag tag, String key) {
        if (tag == null || !tag.contains(key, Tag.TAG_LIST)) {
            return EMPTY;
        }
        return fromTag(tag.getList(key, Tag.TAG_COMPOUND));
    }
}
