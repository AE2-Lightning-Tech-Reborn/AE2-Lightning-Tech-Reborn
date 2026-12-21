package com.moakiee.ae2lt.logic.railgun;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class RailgunPaymentTest {
    @Test
    void eachConfiguredIntervalStartsWithPayment() {
        for (int interval : new int[]{1, 3, 8, 64}) {
            var profile = new RailgunBeamProfile(false, 20, 400, 1, interval);
            long total = 0;
            for (int completed = 0; completed < 2 * interval + 1; completed++) {
                total += profile.lightningForSettle(completed);
                assertEquals(1 + completed / interval, total);
            }
        }
    }

    @Test
    void tierCostsSubtractWhatWasAlreadyPaidForEachResource() {
        var first = new AmmoCost(8_000, 32);
        var second = new AmmoCost(40_000, 96);
        assertEquals(new AmmoCost(32_000, 64), second.additionalAfter(first));
        assertEquals(new AmmoCost(160_000, 160), new AmmoCost(200_000, 256).additionalAfter(second));
        assertEquals(new AmmoCost(0, 16), new AmmoCost(0, 48).additionalAfter(first));
        assertEquals(new AmmoCost(2_000, 0), new AmmoCost(10_000, 0).additionalAfter(first));
    }
}
