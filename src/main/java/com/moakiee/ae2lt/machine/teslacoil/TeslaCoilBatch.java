package com.moakiee.ae2lt.machine.teslacoil;

import java.util.function.LongUnaryOperator;

public record TeslaCoilBatch(TeslaCoilMode mode, long size, long input, long energy, TeslaCoilStatus status) {
    public static final int MATRIX_LIMIT = 8;

    public static int parallelism(int matrices) {
        int count = Math.max(0, Math.min(MATRIX_LIMIT, matrices));
        return count * count;
    }

    public static TeslaCoilBatch preview(TeslaCoilMode mode, int matrices, int dust, long unitInput,
            long unitEnergy, long capacity, LongUnaryOperator available, LongUnaryOperator writable) {
        long count;
        if (mode == TeslaCoilMode.EXTREME_HIGH_VOLTAGE) {
            count = parallelism(matrices);
            if (count == 0) return blocked(mode, TeslaCoilStatus.MATRIX);
            count = Math.min(count, capacity * TeslaCoilMode.PROCESS_TICKS / unitEnergy);
            if (count == 0) return blocked(mode, TeslaCoilStatus.TOO_EXPENSIVE);
            if (unitInput > 0) {
                count = Math.min(count, available.applyAsLong(count * unitInput) / unitInput);
                if (count == 0) return blocked(mode, TeslaCoilStatus.HIGH_VOLTAGE);
            }
        } else {
            count = unitInput > 0 ? dust / unitInput : 0;
            if (count == 0) return blocked(mode, TeslaCoilStatus.WAITING_INPUTS);
        }
        count = Math.min(count, writable.applyAsLong(count));
        if (count == 0) return blocked(mode, TeslaCoilStatus.FULL);
        return new TeslaCoilBatch(mode, count, count * unitInput, count * unitEnergy, TeslaCoilStatus.READY);
    }

    private static TeslaCoilBatch blocked(TeslaCoilMode mode, TeslaCoilStatus status) {
        return new TeslaCoilBatch(mode, 0, 0, 0, status);
    }

    public long firstPayment() {
        return mode.requiredEnergyForTick(0, 0, energy);
    }
}
