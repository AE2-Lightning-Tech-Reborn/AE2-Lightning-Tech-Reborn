package com.moakiee.ae2lt.grid.wirelesslink;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.AbstractObject2ObjectMap.BasicEntry;
import it.unimi.dsi.fastutil.objects.Object2ObjectLinkedOpenHashMap;

final class WirelessLinkIndex {
    // The ID index is also the restore order. Removing and re-adding an ID appends it once.
    private final Object2ObjectLinkedOpenHashMap<UUID, WirelessLink> byId =
            new Object2ObjectLinkedOpenHashMap<>();
    private final Int2ObjectOpenHashMap<LinkedHashMap<UUID, WirelessLink>> byFrequency =
            new Int2ObjectOpenHashMap<>();
    private final Map<String, Long2ObjectOpenHashMap<LinkedHashMap<UUID, WirelessLink>>> byPosition =
            new HashMap<>();
    // Remember a key, never an iterator or table offset, across updates and rehashes.
    private UUID lastVisited;

    boolean isEmpty() {
        return byId.isEmpty();
    }

    boolean contains(UUID linkId) {
        return byId.containsKey(linkId);
    }

    WirelessLink get(UUID linkId) {
        return byId.get(linkId);
    }

    Collection<WirelessLink> values() {
        return byId.values();
    }

    Collection<WirelessLink> findAllForFrequency(int frequencyId) {
        var matches = byFrequency.get(frequencyId);
        return matches == null ? List.of() : matches.values();
    }

    List<WirelessLink> findAllInDimension(String dimensionId) {
        var matches = new ArrayList<WirelessLink>();
        for (var link : byId.values()) {
            if (link.dimensionId().equals(dimensionId)) {
                matches.add(link);
            }
        }
        return matches;
    }

    Collection<WirelessLink> findAllAt(String dimensionId, long posLong) {
        var dimension = byPosition.get(dimensionId);
        if (dimension == null) {
            return List.of();
        }
        var matches = dimension.get(posLong);
        return matches == null ? List.of() : matches.values();
    }

    void clear() {
        byId.clear();
        byFrequency.clear();
        byPosition.clear();
        lastVisited = null;
    }

    void put(WirelessLink link) {
        var previous = byId.put(link.linkId(), link);
        if (previous != null && previous.frequencyId() != link.frequencyId()) {
            removeFromFrequencyIndex(previous);
        }
        if (previous != null && (!previous.dimensionId().equals(link.dimensionId())
                || previous.posLong() != link.posLong())) {
            removeFromPositionIndex(previous);
        }
        byFrequency
                .computeIfAbsent(link.frequencyId(), ignored -> new LinkedHashMap<>())
                .put(link.linkId(), link);
        byPosition
                .computeIfAbsent(link.dimensionId(), ignored -> new Long2ObjectOpenHashMap<>())
                .computeIfAbsent(link.posLong(), ignored -> new LinkedHashMap<>())
                .put(link.linkId(), link);
    }

    WirelessLink remove(UUID linkId) {
        if (lastVisited != null && lastVisited.equals(linkId)) {
            // fastutil positions the iterator immediately after the supplied key.
            var cursor = byId.keySet().iterator(lastVisited);
            cursor.previous();
            lastVisited = cursor.hasPrevious() ? cursor.previous() : null;
        }
        var removed = byId.remove(linkId);
        if (removed == null) {
            return null;
        }
        removeFromFrequencyIndex(removed);
        removeFromPositionIndex(removed);
        return removed;
    }

    private void removeFromFrequencyIndex(WirelessLink link) {
        var matches = byFrequency.get(link.frequencyId());
        if (matches == null) {
            return;
        }
        matches.remove(link.linkId());
        if (matches.isEmpty()) {
            byFrequency.remove(link.frequencyId());
        }
    }

    private void removeFromPositionIndex(WirelessLink link) {
        var dimension = byPosition.get(link.dimensionId());
        if (dimension == null) {
            return;
        }
        var matches = dimension.get(link.posLong());
        if (matches == null) {
            return;
        }
        matches.remove(link.linkId());
        if (matches.isEmpty()) {
            dimension.remove(link.posLong());
        }
        if (dimension.isEmpty()) {
            byPosition.remove(link.dimensionId());
        }
    }

    List<WirelessLink> nextBatch(int requestedBatchSize) {
        if (byId.isEmpty() || requestedBatchSize <= 0) {
            return List.of();
        }

        int limit = Math.min(requestedBatchSize, byId.size());
        var batch = new ArrayList<WirelessLink>(limit);
        var entries = byId.object2ObjectEntrySet();
        var cursor = lastVisited == null ? entries.fastIterator()
                : entries.fastIterator(new BasicEntry<>(lastVisited, null));
        // Produce a detached batch. Establishing a connection can edit any of the indexes.
        for (int i = 0; i < limit; i++) {
            if (!cursor.hasNext()) cursor = entries.fastIterator();
            batch.add(cursor.next().getValue());
        }
        lastVisited = batch.get(batch.size() - 1).linkId();
        return batch;
    }
}
