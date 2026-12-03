package com.moakiee.ae2lt.api.crafting.timewheel;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;

/**
 * Lifecycle callbacks of time-wheel crafting jobs. Called on the server thread. Implementations must
 * not throw and must not dispatch or cancel from inside a callback.
 */
public interface TimeWheelCraftingListener {
    /** A new job was accepted, or a saved job was restored. */
    default void onJobStarted(TimeWheelJobContext job) {
    }

    /**
     * A provider accepted {@code copies} pushes of {@code pattern}. Emitted for every dispatch path,
     * after the inputs left the CPU and before any output of this dispatch can be inserted back.
     *
     * @param pattern the pattern instance handed to the provider
     */
    default void onPatternDispatched(TimeWheelJobContext job, IPatternDetails pattern,
                                     ICraftingProvider provider, long copies) {
    }

    /** The job finished or was cancelled. The context is no longer valid afterwards. */
    default void onJobFinished(TimeWheelJobContext job, boolean success) {
    }
}
