package com.moakiee.ae2lt.crafting.timewheel;

import java.util.PriorityQueue;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;

import com.moakiee.ae2lt.crafting.runtime.api.CraftingTaskPriorities;
import com.moakiee.thunderbolt.core.crafting.loop.ISeedPreservingCraftingTask;

/**
 * Per-CPU dispatch queue. Each live task owns a single reusable node, either linked into a
 * deadline bucket or in the current tick's priority heap. A successful task can run thousands
 * of times in one tick. Selecting it by preference must also remove its previous queue entry.
 */
final class TimeWheelTaskQueue {
    private static final int SIZE = 64;
    private static final int MASK = SIZE - 1;

    static final class TaskProgress {
        final IPatternDetails details;
        long value;
        int ordinaryBulkCap = 64;
        byte busyBackoffTicks;
        DispatchWait wait;
        long lastAccepted = Long.MIN_VALUE;
        long retryAt = Long.MIN_VALUE;
        int cappedRetries;

        private Bucket bucket;
        private TaskProgress previous;
        private TaskProgress next;
        private boolean inHeap;
        private long sequence;

        TaskProgress(IPatternDetails details) {
            this.details = details;
        }
    }

    /** Direct links allow output wakes and preferred dispatch to unlink in constant time. */
    private static final class Bucket {
        private TaskProgress first;
        private TaskProgress last;
        private int size;

        void append(TaskProgress task) {
            task.bucket = this;
            task.previous = last;
            if (last == null) first = task;
            else last.next = task;
            last = task;
            size++;
        }

        void unlink(TaskProgress task) {
            if (task.previous == null) first = task.next;
            else task.previous.next = task.next;
            if (task.next == null) last = task.previous;
            else task.next.previous = task.previous;
            task.previous = task.next = null;
            task.bucket = null;
            size--;
        }

        void moveTo(Bucket destination) {
            if (this == destination) return;
            while (first != null) {
                var task = first;
                unlink(task);
                destination.append(task);
            }
        }
    }

    private final Bucket[] wheel = new Bucket[SIZE];
    private final PriorityQueue<TaskProgress> heap = new PriorityQueue<>((left, right) -> {
        int byPriority = CraftingTaskPriorities.compare(left.details, right.details);
        return byPriority != 0 ? byPriority : Long.compare(left.sequence, right.sequence);
    });
    private long tick = Long.MIN_VALUE;
    private int cursor;
    private int queued;
    private long sequence;
    private TaskProgress preferred;

    TimeWheelTaskQueue() {
        for (int i = 0; i < SIZE; i++) wheel[i] = new Bucket();
    }

    boolean isEmpty() {
        return queued == 0;
    }

    long currentTick() {
        return tick;
    }

    boolean dueNextTick(TaskProgress task) {
        return task.bucket == wheel[(cursor + 1) & MASK];
    }

    int dueCount() {
        return wheel[cursor].size + heap.size();
    }

    void clear() {
        for (var bucket : wheel) {
            while (bucket.first != null) bucket.unlink(bucket.first);
        }
        for (var task : heap) task.inHeap = false;
        heap.clear();
        preferred = null;
        queued = 0;
        sequence = 0;
    }

    void advance(long now) {
        int delta = tick == Long.MIN_VALUE ? 0 : (int) Math.max(0L, Math.min(SIZE, now - tick));
        tick = now;
        if (delta == 0) return;
        int next = (cursor + delta) & MASK;
        carryHeap(wheel[next]);
        // Wakes may arrive in the old cursor after its last poll. Also drain every skipped
        // deadline after a server stall, including gaps of an entire wheel revolution.
        for (int i = 0; i < delta; i++) wheel[(cursor + i) & MASK].moveTo(wheel[next]);
        cursor = next;
    }

    void carryOver() {
        var next = wheel[(cursor + 1) & MASK];
        carryHeap(next);
        wheel[cursor].moveTo(next);
    }

    private void carryHeap(Bucket destination) {
        while (!heap.isEmpty()) {
            var task = heap.poll();
            task.inHeap = false;
            destination.append(task);
        }
    }

    void schedule(@Nullable TaskProgress task, int delay) {
        if (task == null || task.value <= 0 || task.bucket != null || task.inHeap) return;
        wheel[(cursor + Math.max(0, delay)) & MASK].append(task);
        queued++;
    }

    void unschedule(@Nullable TaskProgress task) {
        if (task == null) return;
        if (task.bucket != null) {
            task.bucket.unlink(task);
        } else if (task.inHeap) {
            heap.remove(task);
            task.inHeap = false;
        } else {
            return;
        }
        queued--;
    }

    void wakeIfDelayed(TaskProgress task) {
        if (task.bucket == null || task.bucket == wheel[cursor]) return;
        task.bucket.unlink(task);
        wheel[cursor].append(task);
    }

    void forget(@Nullable TaskProgress task) {
        if (preferred == task) preferred = null;
        unschedule(task);
    }

    void prefer(@Nullable TaskProgress task) {
        // Equal-order loop splits can route the same bootstrap seed to different consumers.
        // Pinning one split can starve the other and permanently block the cycle.
        if (preferred == null && task != null && task.value > 0
                && !(task.details instanceof ISeedPreservingCraftingTask)) {
            preferred = task;
        }
    }

    @Nullable
    IPatternDetails poll(boolean prioritized) {
        var due = wheel[cursor];
        TaskProgress selected;
        if (prioritized) {
            while (due.first != null) {
                var task = due.first;
                due.unlink(task);
                // Preference only breaks ties. Never let it preempt a higher-priority task.
                task.sequence = task == preferred ? Long.MIN_VALUE : ++sequence;
                task.inHeap = true;
                heap.add(task);
            }
            selected = heap.poll();
            if (selected == null) return null;
            selected.inHeap = false;
        } else {
            selected = preferred != null && preferred.bucket == due ? preferred : due.first;
            if (selected == null) return null;
            due.unlink(selected);
        }
        queued--;
        return selected.details;
    }
}
