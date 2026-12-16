package com.moakiee.ae2lt.crafting.timewheel;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;

import com.moakiee.ae2lt.crafting.timewheel.TimeWheelTaskQueue.TaskProgress;
import com.moakiee.thunderbolt.core.crafting.loop.IPrioritizedCraftingTask;
import com.moakiee.thunderbolt.core.crafting.loop.ISeedPreservingCraftingTask;

class TimeWheelTaskQueueTest {
    @Test
    void manySameTickSuccessesKeepExactlyOneEntryPerTask() {
        for (boolean prioritized : List.of(false, true)) {
            var queue = new TimeWheelTaskQueue();
            var hot = task(new Pattern());
            var sibling = task(new Pattern());
            queue.schedule(hot, 0);
            queue.schedule(sibling, 0);
            for (int i = 0; i < 16_384; i++) {
                assertEquals(2, queue.dueCount());
                assertSame(hot.details, queue.poll(prioritized));
                queue.prefer(hot);
                queue.schedule(hot, 0);
            }
            queue.forget(hot);
            assertEquals(1, queue.dueCount());
            assertSame(sibling.details, queue.poll(prioritized));
            assertTrue(queue.isEmpty());
        }
    }

    @Test
    void priorityPreemptsPreferenceAndEqualLoopSplitsRotate() {
        var queue = new TimeWheelTaskQueue();
        var ordinary = task(new Pattern());
        var left = task(new Loop());
        var right = task(new Loop());
        queue.schedule(ordinary, 0);
        assertSame(ordinary.details, queue.poll(true));
        queue.prefer(ordinary);
        queue.schedule(ordinary, 0);
        queue.schedule(left, 0);
        queue.schedule(right, 0);
        assertSame(left.details, queue.poll(true));
        queue.forget(ordinary);
        queue.prefer(left);
        queue.schedule(left, 0);
        assertSame(right.details, queue.poll(true));
        queue.carryOver();
        assertEquals(0, queue.dueCount());
        queue.advance(0);
        queue.advance(1);
        assertSame(left.details, queue.poll(true));
        assertTrue(queue.isEmpty());
    }

    @Test
    void wakesAndTickGapsPreserveEveryDeadlineExactlyOnce() {
        var queue = new TimeWheelTaskQueue();
        queue.advance(0);
        var a = task(new Pattern());
        var b = task(new Pattern());
        var c = task(new Pattern());
        queue.schedule(a, 32);
        queue.schedule(b, 32);
        queue.schedule(c, 32);
        queue.wakeIfDelayed(b);
        queue.wakeIfDelayed(b);
        queue.unschedule(c);
        queue.schedule(c, 4);
        queue.advance(6);
        assertEquals(2, queue.dueCount());
        assertSame(b.details, queue.poll(false));
        assertSame(c.details, queue.poll(false));
        queue.schedule(c, 0);
        queue.advance(134);
        assertEquals(2, queue.dueCount());
        assertSame(c.details, queue.poll(false));
        assertSame(a.details, queue.poll(false));
        assertTrue(queue.isEmpty());
        queue.schedule(a, 4);
        queue.schedule(b, 0);
        queue.schedule(c, 0);
        queue.poll(true);
        queue.clear();
        queue.schedule(a, 0);
        queue.schedule(c, 0);
        assertEquals(2, queue.dueCount());
    }

    private static TaskProgress task(IPatternDetails details) {
        var task = new TaskProgress(details);
        task.value = Long.MAX_VALUE;
        return task;
    }

    private static class Pattern implements IPatternDetails {
        public AEItemKey getDefinition() { return null; }
        public IInput[] getInputs() { return new IInput[0]; }
        public GenericStack[] getOutputs() { return new GenericStack[0]; }
    }

    private static final class Loop extends Pattern implements IPrioritizedCraftingTask, ISeedPreservingCraftingTask {
        public int dispatchPriority() { return 1; }
        public int dispatchOrder() { return 0; }
        public UUID reusableSeedGroupId() { return new UUID(1L, 0L); }
        public Set<AEKey> reusableSeedCycleKeys() { return Set.of(); }
        public boolean hasSingleSeedInputPerMember() { return true; }
    }
}
