package com.moakiee.ae2lt.api.crafting.timewheel;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.level.Level;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.stacks.GenericStack;

/** Read-only view of one time-wheel crafting job. Valid only while the job is running. */
public interface TimeWheelJobContext {
    UUID craftingJobId();

    /** The owning CPU. Pass it back to {@link TimeWheelCraftingApi#claimOutput}. */
    ICraftingCPU cpu();

    @Nullable IGrid grid();

    @Nullable Level level();

    @Nullable GenericStack finalOutput();
}
