package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

/**
 * Per-dimension SavedData storing persistent World Arc state:
 * - Active (non-cold) preheating/axis-accumulating blank states (sparse Long2ObjectOpenHashMap)
 * - Registered T3 Phase Core permanent catalyst positions (sparse LongOpenHashSet)
 */
public final class WorldArcSavedData extends SavedData {
    private static final SavedDataType<WorldArcSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "world_arc_state"),
            WorldArcSavedData::new,
            CompoundTag.CODEC.xmap(WorldArcSavedData::load, data -> data.save(new CompoundTag())));

    private final Long2ObjectOpenHashMap<ArcBlankState> activeBlanks = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet catalystPositions = new LongOpenHashSet();

    public static WorldArcSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
    }

    public Long2ObjectOpenHashMap<ArcBlankState> activeBlanks() {
        return activeBlanks;
    }

    public LongOpenHashSet catalystPositions() {
        return catalystPositions;
    }

    public ArcBlankState getBlankState(long posLong) {
        ArcBlankState st = activeBlanks.get(posLong);
        return st == null ? ArcBlankState.COLD : st;
    }

    public void setBlankState(long posLong, ArcBlankState state) {
        if (state == null || state.isCold()) {
            if (activeBlanks.remove(posLong) != null) {
                setDirty();
            }
        } else {
            ArcBlankState prev = activeBlanks.put(posLong, state);
            if (!state.equals(prev)) {
                setDirty();
            }
        }
    }

    public void removeBlankState(long posLong) {
        if (activeBlanks.remove(posLong) != null) {
            setDirty();
        }
    }

    public void addCatalyst(long posLong) {
        if (catalystPositions.add(posLong)) {
            setDirty();
        }
    }

    public void removeCatalyst(long posLong) {
        if (catalystPositions.remove(posLong)) {
            setDirty();
        }
    }

    public CompoundTag save(CompoundTag tag) {
        ListTag blanksTag = new ListTag();
        activeBlanks.long2ObjectEntrySet().fastForEach(entry -> {
            ArcBlankState st = entry.getValue();
            if (!st.isCold()) {
                CompoundTag item = new CompoundTag();
                item.putLong("Pos", entry.getLongKey());
                item.putInt("Heat", st.heat());
                item.putInt("Idle", st.idleTicks());
                item.putInt("Axes", st.lockedAxesMask());
                blanksTag.add(item);
            }
        });
        tag.put("ActiveBlanks", blanksTag);
        tag.putLongArray("Catalysts", catalystPositions.toLongArray());
        return tag;
    }

    private static WorldArcSavedData load(CompoundTag tag) {
        WorldArcSavedData data = new WorldArcSavedData();
        ListTag blanksTag = tag.getListOrEmpty("ActiveBlanks");
        for (int i = 0; i < blanksTag.size(); i++) {
            CompoundTag item = blanksTag.getCompoundOrEmpty(i);
            long pos = item.getLongOr("Pos", 0L);
            ArcBlankState st = new ArcBlankState(
                    item.getIntOr("Heat", 0),
                    item.getIntOr("Idle", 0),
                    item.getIntOr("Axes", 0));
            if (!st.isCold()) {
                data.activeBlanks.put(pos, st);
            }
        }
        for (long pos : tag.getLongArray("Catalysts").orElse(new long[0])) {
            data.catalystPositions.add(pos);
        }
        return data;
    }
}
