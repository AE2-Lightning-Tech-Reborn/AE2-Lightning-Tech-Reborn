package com.moakiee.ae2lt.api.crafting.timewheel;

import appeng.api.networking.crafting.ICraftingProvider;

/** Lets an integration hold back its own providers. Every registered policy must allow a provider. */
@FunctionalInterface
public interface TimeWheelDispatchPolicy {
    boolean isProviderAvailable(TimeWheelJobContext job, ICraftingProvider provider);
}
