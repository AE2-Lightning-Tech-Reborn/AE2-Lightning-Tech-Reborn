package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

class DueTaskQueueTest {
    @Test
    void returnsOnlyDueEntriesInDeadlineOrder() {
        var queue = new DueTaskQueue<String>();
        queue.schedule("late", 20);
        queue.schedule("first", 5);
        queue.schedule("second", 5);

        assertNull(queue.pollDue(4));
        assertEquals("first", queue.pollDue(5));
        assertEquals("second", queue.pollDue(5));
        assertEquals(20, queue.nextDueTick());
        assertEquals("late", queue.pollDue(20));
        assertEquals(Long.MAX_VALUE, queue.nextDueTick());
    }

    @Test
    void compactionPreservesFifoAndTheLatestEqualKeyInstance() {
        var queue = new DueTaskQueue<Integer>();
        queue.schedule(7, 10);
        queue.schedule(1, 10);
        // Cross the 64-entry compaction threshold. Hash order differs from arrival order.
        for (int tick = 0; tick < 63; tick++) queue.schedule(2, 100 + tick);
        assertEquals(7, queue.pollDue(10));
        assertEquals(1, queue.pollDue(10));
        assertNull(queue.pollDue(161));
        assertEquals(2, queue.pollDue(162));

        var targets = new DueTaskQueue<String>();
        var latest = new String("target");
        targets.schedule("target", 4);
        targets.schedule(latest, 4);
        for (int i = 0; i < 63; i++) targets.schedule("other", 5);
        assertSame(latest, targets.pollDue(4));
        assertNull(targets.pollDue(4));
    }

    @Test
    void rescheduleInvalidatesThePreviousDeadline() {
        var queue = new DueTaskQueue<String>();
        queue.schedule("target", 5);
        queue.schedule("target", 40);

        assertNull(queue.pollDue(5));
        assertEquals(40, queue.nextDueTick());
        assertEquals("target", queue.pollDue(40));
    }

    @Test
    void retainAndRemoveDiscardQueuedEntriesLazily() {
        var queue = new DueTaskQueue<String>();
        queue.schedule("keep", 3);
        queue.schedule("drop", 1);
        queue.schedule("remove", 2);

        queue.retainAll(Set.of("keep", "remove"));
        queue.remove("remove");

        assertFalse(queue.contains("drop"));
        assertFalse(queue.contains("remove"));
        assertTrue(queue.contains("keep"));
        assertEquals("keep", queue.pollDue(3));
        assertEquals(0, queue.size());
    }

}
