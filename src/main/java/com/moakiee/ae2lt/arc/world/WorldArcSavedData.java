package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import com.moakiee.ae2lt.arc.engine.ArcProgress;
import com.google.gson.Gson;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Per-dimension SavedData storing persistent World Arc state:
 * - Active (non-cold) preheating/axis-accumulating blank states (sparse Long2ObjectOpenHashMap)
 * - Registered T3 Phase Core permanent catalyst positions (sparse LongOpenHashSet)
 *
 * Transient 1-tick arc ionization trails are intentionally NOT persisted so chunk unload/reload
 * always restarts cleanly from cold ignition without ghost ionized cells.
 */
public final class WorldArcSavedData extends SavedData {
    private static final Gson JSON = new Gson();
    private static final String DATA_NAME = "ae2lt_world_arc_state";

    private final Long2ObjectOpenHashMap<ArcBlankState> activeBlanks = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet waiting = new LongOpenHashSet();
    private final LongOpenHashSet catalystPositions = new LongOpenHashSet();

    public static WorldArcSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(
                new Factory<>(WorldArcSavedData::new, WorldArcSavedData::load, null),
                DATA_NAME
        );
    }

    public Long2ObjectOpenHashMap<ArcBlankState> activeBlanks() {
        return activeBlanks;
    }

    public LongOpenHashSet waiting() { return waiting; }

    public LongOpenHashSet catalystPositions() {
        return catalystPositions;
    }

    public ArcBlankState getBlankState(long posLong) {
        ArcBlankState st = activeBlanks.get(posLong);
        return st == null ? ArcBlankState.COLD : st;
    }

    private static boolean needsWaiting(ArcBlankState state) {
        return !state.pureScript() && (!state.progress().equals(ArcProgress.START) || state.last() != null);
    }

    public void setBlankState(long posLong, ArcBlankState state) {
        if (state == null || state.isCold()) {
            removeBlankState(posLong);
        } else {
            if (needsWaiting(state)) waiting.add(posLong);
            else waiting.remove(posLong);
            ArcBlankState prev = activeBlanks.put(posLong, state);
            if (!state.equals(prev)) {
                setDirty();
            }
        }
    }

    public void removeBlankState(long posLong) {
        if (activeBlanks.remove(posLong) != null) {
            waiting.remove(posLong);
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

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag blanksTag = new ListTag();
        activeBlanks.long2ObjectEntrySet().fastForEach(entry -> {
            ArcBlankState st = entry.getValue();
            if (!st.isCold()) {
                CompoundTag item = new CompoundTag();
                item.putLong("Pos", entry.getLongKey());
                item.putString("Work", JSON.toJson(st));
                blanksTag.add(item);
            }
        });
        tag.putInt("WorkVersion", 1);
        tag.put("ActiveBlanks", blanksTag);
        tag.putLongArray("Catalysts", catalystPositions.toLongArray());
        return tag;
    }

    private static WorldArcSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
        WorldArcSavedData data = new WorldArcSavedData();
        ListTag blanksTag = tag.getList("ActiveBlanks", Tag.TAG_COMPOUND);
        for (int i = 0; i < blanksTag.size(); i++) {
            CompoundTag item = blanksTag.getCompound(i);
            long pos = item.getLong("Pos");
            try {
                if (tag.getInt("WorkVersion") != 1) throw new IllegalArgumentException("old thermal format");
                var st = JSON.fromJson(item.getString("Work"), ArcBlankState.class);
                if (!st.isCold()) {
                    data.activeBlanks.put(pos, st);
                    if (needsWaiting(st)) data.waiting.add(pos);
                }
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Discarding incompatible arc work at {} ({})", pos, ex.getMessage());
            }
        }
        for (long pos : tag.getLongArray("Catalysts")) {
            data.catalystPositions.add(pos);
        }
        return data;
    }
}
