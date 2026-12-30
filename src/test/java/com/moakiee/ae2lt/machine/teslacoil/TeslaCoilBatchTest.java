package com.moakiee.ae2lt.machine.teslacoil;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class TeslaCoilBatchTest {
    private static final TeslaCoilMode EHV = TeslaCoilMode.EXTREME_HIGH_VOLTAGE;

    private TeslaCoilBatch preview(int matrices, long hv, long room, long energy) {
        return TeslaCoilBatch.preview(EHV, matrices, 0, 8, energy, 16_000_000,
                n -> Math.min(n, hv), n -> Math.min(n, room));
    }

    @Test
    void limitsAndCosts() {
        for (int i = 0; i <= 8; i++) assertEquals(i * i, preview(i, 512, 64, 500_000).size());
        var batch = preview(8, 300, 20, 500_000);
        assertEquals(20, batch.size());
        assertEquals(160, batch.input());
        assertEquals(10_000_000, batch.energy());
        assertEquals(0, preview(8, 7, 64, 500_000).size());
        assertEquals(0, preview(8, 512, 0, 500_000).size());
        assertEquals(40, preview(8, 512, 64, 2_000_000).size());
        assertEquals(TeslaCoilStatus.TOO_EXPENSIVE, preview(8, 512, 64, Integer.MAX_VALUE).status());
        assertEquals(64, TeslaCoilBatch.preview(EHV, 8, 0, 0, 1, 16_000_000, n -> fail(), n -> n).size());
        assertEquals(512, TeslaCoilBatch.preview(TeslaCoilMode.HIGH_VOLTAGE, 0, 1024, 2, 25_000,
                16_000_000, n -> fail(), n -> n).size());
    }

    @Test
    void cumulativePaymentIncludesZeroCostTicks() {
        for (long total : new long[]{1, 2, 7, 32_000_000}) {
            long paid = 0;
            for (int tick = 0; tick < 5; tick++) {
                paid += EHV.requiredEnergyForTick(tick, paid, total);
                assertEquals(Math.ceilDiv((tick + 1) * total, 5), paid);
            }
        }
    }
}
