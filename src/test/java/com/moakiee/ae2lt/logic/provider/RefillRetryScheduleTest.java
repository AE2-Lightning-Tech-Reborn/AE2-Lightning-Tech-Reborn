package com.moakiee.ae2lt.logic.provider;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

class RefillRetryScheduleTest {
    private static final int[] RETRIES = {
            1, 2, 3, 4, 5, 8, 10, 15, 20, 30, 40, 50, 60, 70, 80, 90, 100, 120, 140, 160
    };

    @Test
    void followsExactDeadlinesAndSkipsEveryOtherTick() {
        var schedule = new RefillRetrySchedule();
        assertTrue(schedule.isDue(40));
        schedule.progress(40);
        int previous = 0;
        for (int retry : RETRIES) {
            assertEquals(40 + retry, schedule.nextDueTick());
            for (int tick = previous; tick < retry; tick++) assertFalse(schedule.isDue(40 + tick));
            assertTrue(schedule.isDue(40 + retry));
            schedule.failure(40 + retry);
            previous = retry;
        }
        assertEquals(220, schedule.nextDueTick());
    }

    @Test
    void anyProgressRestartsAtOneTickAndContinuousRefillsStayHot() {
        var schedule = new RefillRetrySchedule();
        schedule.progress(0);
        schedule.failure(1000);
        assertEquals(1020, schedule.nextDueTick());
        schedule.progress(1020);
        for (long tick = 1021; tick < 1100; tick++) {
            assertEquals(tick, schedule.nextDueTick());
            assertTrue(schedule.isDue(tick));
            schedule.progress(tick);
        }
    }

    @Test
    void delayedBudgetDoesNotRestartTheFastWindow() {
        var schedule = new RefillRetrySchedule();
        schedule.progress(0);
        schedule.failure(7);
        assertEquals(8, schedule.nextDueTick());
        schedule.failure(29);
        assertEquals(30, schedule.nextDueTick());
        schedule.failure(119);
        assertEquals(120, schedule.nextDueTick());
        schedule.failure(120);
        assertEquals(140, schedule.nextDueTick());
    }

    @Test
    void newObservationAndClockRollbackDiscardOldDeadlines() {
        var schedule = new RefillRetrySchedule();
        schedule.failure(100);
        assertEquals(101, schedule.nextDueTick());
        assertTrue(schedule.isDue(5));
        schedule.failure(5);
        assertEquals(6, schedule.nextDueTick());
        schedule.reset();
        assertTrue(schedule.isDue(6));
        schedule.failure(6);
        assertEquals(7, schedule.nextDueTick());
    }
}
