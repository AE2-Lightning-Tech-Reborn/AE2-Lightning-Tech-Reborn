package com.moakiee.ae2lt.api.crafting.timewheel;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;

/**
 * Per-job state owned by an integration and persisted with the job. One instance is created for each
 * registered factory when a job starts or is restored; {@link #load} follows creation on restore.
 */
public interface TimeWheelJobAttachment {
    CompoundTag save(HolderLookup.Provider registries);

    void load(CompoundTag tag, HolderLookup.Provider registries);

    /** The job ended. Release all state tied to it. */
    void clear(boolean success);
}
