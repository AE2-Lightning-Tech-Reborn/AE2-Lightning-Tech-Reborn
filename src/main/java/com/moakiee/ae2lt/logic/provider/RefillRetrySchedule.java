package com.moakiee.ae2lt.logic.provider;

/**
 * Retry deadlines relative to the latest input progress.
 * Successful continuous transfers stay at one tick. Blocked transfers retry
 * at 1..5, 8, 10, 15, 20, then every 10 ticks through 100, then every 20.
 */
final class RefillRetrySchedule {
    private long anchor = Long.MIN_VALUE;
    private long due = Long.MIN_VALUE;

    boolean isDue(long tick) {
        return anchor == Long.MIN_VALUE || tick < anchor || tick >= due;
    }

    void progress(long tick) {
        anchor = tick;
        due = tick + 1;
    }

    void failure(long tick) {
        if (anchor == Long.MIN_VALUE || tick < anchor) anchor = tick;
        long elapsed = tick - anchor;
        long next;
        if (elapsed < 5) next = elapsed + 1;
        else if (elapsed < 8) next = 8;
        else if (elapsed < 10) next = 10;
        else if (elapsed < 15) next = 15;
        else if (elapsed < 20) next = 20;
        else if (elapsed < 100) next = (elapsed / 10 + 1) * 10;
        else next = 100 + ((elapsed - 100) / 20 + 1) * 20;
        due = anchor + next;
    }

    long nextDueTick() {
        return due;
    }

    void reset() {
        anchor = due = Long.MIN_VALUE;
    }
}
