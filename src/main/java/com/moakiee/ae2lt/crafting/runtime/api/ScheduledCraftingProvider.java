package com.moakiee.ae2lt.crafting.runtime.api;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;

/** Optional internal scheduling hint. A non-positive delay means no known wake-up. */
public interface ScheduledCraftingProvider extends ICraftingProvider {
    int nextScheduledWirelessDelayTicks(IPatternDetails pattern);
}
