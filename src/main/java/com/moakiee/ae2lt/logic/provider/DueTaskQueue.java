package com.moakiee.ae2lt.logic.provider;

import java.util.HashMap;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

/**
 * Small lazy-invalidating due-time queue.
 *
 * <p>Each key has at most one live deadline. Rescheduling appends a new entry
 * and replaces the live entry in the index. Only that exact entry can fire.
 * Stale entries are discarded at the head and the heap is compacted when
 * rescheduling churn grows materially beyond the live-key count.</p>
 */
final class DueTaskQueue<K> {
    private static final int MIN_COMPACTION_SIZE = 64;
    private static final int COMPACTION_MULTIPLIER = 4;

    private record Entry<K>(K key, long dueTick, long sequence) {
    }

    private final Map<K, Entry<K>> schedules = new HashMap<>();
    private final PriorityQueue<Entry<K>> entries = new PriorityQueue<>((left, right) -> {
        int dueComparison = Long.compare(left.dueTick(), right.dueTick());
        return dueComparison != 0
                ? dueComparison
                : Long.compare(left.sequence(), right.sequence());
    });
    private long nextSequence;

    void schedule(K key, long dueTick) {
        var entry = new Entry<>(key, dueTick, nextSequence++);
        schedules.put(key, entry);
        entries.add(entry);
        compactIfNeeded();
    }

    boolean contains(K key) {
        return schedules.containsKey(key);
    }

    void remove(K key) {
        if (schedules.remove(key) != null) compactIfNeeded();
    }

    void retainAll(Set<K> retainedKeys) {
        schedules.keySet().retainAll(retainedKeys);
        compactIfNeeded();
    }

    @Nullable
    K pollDue(long gameTick) {
        discardStaleHead();
        var entry = entries.peek();
        if (entry == null || entry.dueTick() > gameTick) {
            return null;
        }
        entries.poll();
        schedules.remove(entry.key());
        return entry.key();
    }

    long nextDueTick() {
        discardStaleHead();
        var entry = entries.peek();
        return entry != null ? entry.dueTick() : Long.MAX_VALUE;
    }

    int size() {
        return schedules.size();
    }

    void clear() {
        schedules.clear();
        entries.clear();
    }

    private void discardStaleHead() {
        while (!entries.isEmpty() && !isLive(entries.peek())) {
            entries.poll();
        }
    }

    private boolean isLive(Entry<K> entry) {
        return schedules.get(entry.key()) == entry;
    }

    private void compactIfNeeded() {
        int liveCount = schedules.size();
        int threshold = Math.max(MIN_COMPACTION_SIZE, liveCount * COMPACTION_MULTIPLIER);
        if (entries.size() <= threshold) {
            return;
        }

        // PriorityQueue bulk removal heapifies once. Keep the original sequence and key
        // instance even when an equal key was rescheduled at the same deadline.
        entries.removeIf(entry -> !isLive(entry));
    }
}
