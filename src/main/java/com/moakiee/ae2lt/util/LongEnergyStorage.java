package com.moakiee.ae2lt.util;

import com.moakiee.ae2lt.util.LegacyTransferBridge.EnergyStore;

/** Long inventory totals, independently of the legacy API's int transfer amounts. */
public interface LongEnergyStorage extends EnergyStore {
    long getStoredEnergyLong();

    long getCapacityLong();
}
