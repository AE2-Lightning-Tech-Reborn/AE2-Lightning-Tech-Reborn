package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

final class LargeFactoryWorkBudgetTest {
    @Test
    void idleLoadedFactoriesDoNotThrottleSingleActiveFactory() {
        var meter = new LargeFactoryWorkBudget.Meter();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            meter.register(id);
        }

        UUID busy = ids.get(73);
        for (int i = 0; i < LargeFactoryWorkBudget.FACTORY_LIMIT[LargeFactoryWorkBudget.Work.DISPATCH.ordinal()]; i++) {
            assertTrue(meter.take(10, busy, LargeFactoryWorkBudget.Work.DISPATCH), "grant #" + i);
        }
        assertFalse(meter.take(10, busy, LargeFactoryWorkBudget.Work.DISPATCH), "per-factory hard cap still applies");
        assertEquals(64, meter.used[LargeFactoryWorkBudget.Work.DISPATCH.ordinal()]);
    }

    @Test
    void concurrentActiveFactoriesSplitServerLimitFairly() {
        var meter = new LargeFactoryWorkBudget.Meter();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 16; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            meter.register(id);
        }

        // Warm tick 1 so all 16 factories are recorded as active contenders.
        for (UUID id : ids) {
            assertTrue(meter.take(1, id, LargeFactoryWorkBudget.Work.DISPATCH));
        }

        // Tick 2: 512 / 16 = 32 fair share each, totaling exactly 512.
        for (UUID id : ids) {
            int granted = 0;
            while (meter.take(2, id, LargeFactoryWorkBudget.Work.DISPATCH)) {
                granted++;
            }
            assertEquals(32, granted, "each of 16 active factories receives equal share");
        }
        assertEquals(512, meter.used[LargeFactoryWorkBudget.Work.DISPATCH.ordinal()]);
    }

    @Test
    void overloadedActiveFactoriesEnforceGlobalCapAndRotateAcrossTicks() {
        var meter = new LargeFactoryWorkBudget.Meter();
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 24; i++) {
            UUID id = UUID.randomUUID();
            ids.add(id);
            meter.register(id);
        }

        // SCAN server limit is 16; rotation across ticks must serve all 24 contenders without starving the tail.
        Set<UUID> servedAcrossTicks = new HashSet<>();
        for (long tick = 1; tick <= 4; tick++) {
            int granted = 0;
            for (UUID id : ids) {
                if (meter.take(tick, id, LargeFactoryWorkBudget.Work.SCAN)) {
                    granted++;
                    servedAcrossTicks.add(id);
                }
            }
            assertTrue(granted <= 16, "global SCAN cap never exceeded: " + granted);
        }
        assertEquals(24, servedAcrossTicks.size(), "all 24 overloaded factories should be served across ticks");
    }

    @Test
    void unboundTransientIdsDoNotLeakAcrossTicksAndRespectOverloadedRotation() {
        var meter = new LargeFactoryWorkBudget.Meter();
        for (int tick = 1; tick <= 500; tick++) {
            assertTrue(meter.take(tick, UUID.randomUUID(), LargeFactoryWorkBudget.Work.PATTERN));
        }
        assertTrue(meter.slots.isEmpty(), "unbound hatch IDs must never leak into permanent controller slots");
        assertEquals(1, meter.transientSlots.size(), "transient slots must clear on every tick rollover");

        for (int i = 0; i < 24; i++) {
            UUID id = UUID.randomUUID();
            meter.register(id);
            meter.take(600, id, LargeFactoryWorkBudget.Work.SCAN);
        }
        int transientGranted = 0;
        for (int i = 0; i < 32; i++) {
            if (meter.take(601, UUID.randomUUID(), LargeFactoryWorkBudget.Work.SCAN)) {
                transientGranted++;
            }
        }
        assertTrue(transientGranted <= LargeFactoryWorkBudget.SERVER_LIMIT[LargeFactoryWorkBudget.Work.SCAN.ordinal()],
                "unbound transient IDs must never exceed global cap during overload");
    }
}
