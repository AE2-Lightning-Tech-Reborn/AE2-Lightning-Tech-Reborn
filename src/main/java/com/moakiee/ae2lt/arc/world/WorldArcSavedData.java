package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import com.moakiee.ae2lt.arc.engine.ArcProgress;
import com.google.gson.Gson;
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
    private static final Gson JSON = new Gson();
    private static final SavedDataType<WorldArcSavedData> TYPE = new SavedDataType<>(
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "world_arc_state"),
            WorldArcSavedData::new,
            CompoundTag.CODEC.xmap(WorldArcSavedData::load, data -> data.save(new CompoundTag())));

    private final Long2ObjectOpenHashMap<ArcBlankState> activeBlanks = new Long2ObjectOpenHashMap<>();
    private final LongOpenHashSet waiting = new LongOpenHashSet();
    private final LongOpenHashSet catalystPositions = new LongOpenHashSet();

    public static WorldArcSavedData get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(TYPE);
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

    public CompoundTag save(CompoundTag tag) {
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

    private static WorldArcSavedData load(CompoundTag tag) {
        WorldArcSavedData data = new WorldArcSavedData();
        ListTag blanksTag = tag.getListOrEmpty("ActiveBlanks");
        for (int i = 0; i < blanksTag.size(); i++) {
            CompoundTag item = blanksTag.getCompoundOrEmpty(i);
            long pos = item.getLongOr("Pos", 0L);
            try {
                if (tag.getIntOr("WorkVersion", 0) != 1) throw new IllegalArgumentException("old thermal format");
                var st = JSON.fromJson(item.getStringOr("Work", ""), ArcBlankState.class);
                if (!st.isCold()) {
                    data.activeBlanks.put(pos, st);
                    if (needsWaiting(st)) data.waiting.add(pos);
                }
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().warn("Discarding incompatible arc work at {} ({})", pos, ex.getMessage());
            }
        }
        for (long pos : tag.getLongArray("Catalysts").orElse(new long[0])) {
            data.catalystPositions.add(pos);
        }
        return data;
    }
}
