package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import it.unimi.dsi.fastutil.longs.LongHeapIndirectPriorityQueue;
import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;

/** One mutable deadline per machine face. Only topology changes allocate queue entries. */
final class ProviderReturnSweep {
    static final int ACTIVE_INTERVAL = 20;
    static final int MAX_INTERVAL = 128;

    private List<? extends ProviderTarget> sourceSnapshot;
    private List<ProviderTarget> targets = List.of();
    private Object2IntOpenHashMap<ProviderTarget> indices = new Object2IntOpenHashMap<>();
    private long[] deadlines = new long[0];
    private int[] intervals = new int[0];
    private LongHeapIndirectPriorityQueue due = new LongHeapIndirectPriorityQueue(deadlines);

    /** Wireless snapshots are immutable. Preserve deadlines across additions and removals. */
    void synchronize(List<? extends ProviderTarget> currentTargets, long gameTick) {
        if (currentTargets == sourceSnapshot) return;
        sourceSnapshot = currentTargets;
        if (currentTargets.equals(targets)) return;

        var nextIndices = new Object2IntOpenHashMap<ProviderTarget>(currentTargets.size());
        var nextTargets = new ArrayList<ProviderTarget>(currentTargets.size());
        for (var target : currentTargets) {
            if (nextIndices.putIfAbsent(target, nextTargets.size() + 1) == 0) {
                nextTargets.add(target);
            }
        }

        int size = nextTargets.size();
        var nextDeadlines = new long[size];
        var nextIntervals = new int[size];
        for (int i = 0; i < size; i++) {
            int old = index(nextTargets.get(i));
            if (old >= 0) {
                nextDeadlines[i] = deadlines[old];
                nextIntervals[i] = intervals[old];
            } else {
                nextDeadlines[i] = gameTick + ((long) (i + 1) * ACTIVE_INTERVAL - 1) / size;
                nextIntervals[i] = ACTIVE_INTERVAL;
            }
        }
        targets = nextTargets;
        indices = nextIndices;
        deadlines = nextDeadlines;
        intervals = nextIntervals;
        due = new LongHeapIndirectPriorityQueue(deadlines);
        for (int i = 0; i < size; i++) due.enqueue(i);
    }

    boolean initialized() {
        return sourceSnapshot != null;
    }

    private int index(ProviderTarget target) {
        return indices.getInt(target) - 1;
    }

    @Nullable
    ProviderTarget pollDue(long tick) {
        return !due.isEmpty() && deadlines[due.first()] <= tick ? targets.get(due.dequeue()) : null;
    }

    void recordScan(ProviderTarget target, long tick, OutputReturnResult result, boolean fast) {
        int i = index(target);
        if (i < 0) return;

        // An extra check before a rejected input cannot postpone an existing poll.
        if (deadlines[i] > tick && !result.keepsSweepActive()) return;
        int delay = switch (result) {
            case EXTRACTED -> fast ? 2 : 4;
            case BLOCKED -> Math.max(4, Math.min(ACTIVE_INTERVAL, intervals[i] * 2));
            case EMPTY, UNAVAILABLE -> intervals[i] < ACTIVE_INTERVAL
                    ? Math.min(ACTIVE_INTERVAL, intervals[i] * 2)
                    : Math.min(MAX_INTERVAL, intervals[i] * 2);
        };
        schedule(i, tick, delay);
    }

    void recordDispatch(ProviderTarget target, long tick, boolean fast) {
        int i = index(target);
        // The AE2 grid may tick before the machine. Leave the next tick
        // to pre-dispatch collection, or an empty periodic scan would consume
        // its claim before the machine produces and halve single-slot throughput.
        if (i >= 0) schedule(i, tick, fast ? 2 : 4);
    }

    private void schedule(int index, long tick, int interval) {
        intervals[index] = interval;
        long next = tick + interval;
        if (!due.contains(index)) {
            deadlines[index] = next;
            due.enqueue(index);
        } else if (deadlines[index] != next) {
            deadlines[index] = next;
            due.changed(index);
        }
    }

    long nextDueTick() {
        return due.isEmpty() ? Long.MAX_VALUE : deadlines[due.first()];
    }

    void clear() {
        synchronize(List.of(), 0L);
        sourceSnapshot = null;
    }
}
