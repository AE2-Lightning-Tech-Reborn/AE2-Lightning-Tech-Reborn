package com.moakiee.ae2lt.machine.largeoverload;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.inv.ListCraftingInventory;

public interface CrystalCpuJob {
    boolean ae2lt$refreshCrystalTasks(IGrid grid, IActionSource source, ListCraftingInventory inventory);
}
