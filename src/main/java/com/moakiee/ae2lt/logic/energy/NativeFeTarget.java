package com.moakiee.ae2lt.logic.energy;

import java.util.OptionalLong;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** A simulated offer is rolled back; an executed offer reports only the committed amount. */
record NativeFeTarget(EnergyHandler target) implements TargetAccess {
    @Override public long simulateReceive(long amount) { return insert(target, amount, false); }
    @Override public long receive(long amount) { return insert(target, amount, true); }
    static long insert(EnergyHandler target, long offered, boolean commit) {
        if (offered <= 0) return 0;
        try (var tx = Transaction.open(null)) {
            int moved = target.insert((int) Math.min(offered, Integer.MAX_VALUE), tx);
            if (commit) tx.commit();
            return moved;
        }
    }
    @Override public OptionalLong storedEnergyFe() {
        long stored = target.getAmountAsLong(), capacity = target.getCapacityAsLong();
        return stored >= 0 && capacity > 0 && stored <= capacity ? OptionalLong.of(stored) : OptionalLong.empty();
    }
}
