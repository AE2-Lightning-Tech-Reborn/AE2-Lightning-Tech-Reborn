package com.moakiee.ae2lt.crafting.timewheel;

import com.moakiee.ae2lt.logic.tianshu.CpuInternalCoreProfile;
import org.jetbrains.annotations.Nullable;
import com.moakiee.thunderbolt.api.crafting.cpu.ExtendedCraftingCpuClusterHost;

/**
 * State owner for a split time-wheel crafting CPU pool.
 *
 * <p>A host always owns a pool. Grid nodes that only publish another object's
 * pool should implement {@link TimeWheelCraftingCpuPoolProvider} instead.</p>
 */
public interface TimeWheelCraftingCpuPoolHost
         extends TimeWheelCraftingCpuHost, ExtendedCraftingCpuClusterHost,
         TimeWheelCraftingCpuPoolProvider {
    TimeWheelCraftingCpuPool getTimeWheelCraftingCpuPool();

    /**
     * Temporary limits sampled each tick. Returning null restores the configured limits.
     * When capacity shrinks, orders that no longer fit are cancelled in submission order.
     */
    @Nullable
    default CpuInternalCoreProfile temporaryCpuProfile() {
        return null;
    }

    /**
     * Opt in to a pool-owned exact service for a fixed-profile, standalone CPU.
     * Called during pool construction. The host ticks and persists the service
     * returned by BigCraftingMenus.service(pool) alongside its ordinary jobs.
     * Multiblock controllers already own their service and leave this null.
     */
    @Nullable
    default CpuInternalCoreProfile standaloneExactProfile() {
        return null;
    }

    @Override
    default TimeWheelCraftingCpuPool getExtendedCraftingCpuCluster() {
        return getTimeWheelCraftingCpuPool();
    }
}
