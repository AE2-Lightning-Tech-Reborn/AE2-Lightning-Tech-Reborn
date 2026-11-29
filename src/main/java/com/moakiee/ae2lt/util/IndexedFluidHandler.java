package com.moakiee.ae2lt.util;

import net.neoforged.neoforge.fluids.FluidStack;
import com.moakiee.ae2lt.util.LegacyTransferBridge.FluidTanks;

/** Per-tank operations with the same access restrictions as the exposed capability. */
public interface IndexedFluidHandler extends FluidTanks {
    int fillTank(int tank, FluidStack resource, FluidAction action);

    FluidStack drainTank(int tank, FluidStack resource, FluidAction action);
}
