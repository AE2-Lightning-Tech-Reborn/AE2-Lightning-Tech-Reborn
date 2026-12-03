package com.moakiee.ae2lt.crafting.timewheel;

import java.util.LinkedHashMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.core.AELog;

import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelCraftingApi;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelJobAttachment;
import com.moakiee.ae2lt.api.crafting.timewheel.TimeWheelJobContext;

/** Per-CPU bridge to {@link TimeWheelCraftingApi}. Integration failures never stop the CPU. */
final class TimeWheelJobIntegrations {
    private final Map<ResourceLocation, TimeWheelJobAttachment> attached = new LinkedHashMap<>();
    @Nullable
    private TimeWheelJobContext job;

    /** A job started or was restored. {@code saved} is the tag written by {@link #save}. */
    void start(TimeWheelJobContext context, @Nullable CompoundTag saved, HolderLookup.Provider registries) {
        reset();
        job = context;
        for (var entry : TimeWheelCraftingApi.jobAttachments().entrySet()) {
            try {
                var attachment = entry.getValue().apply(context);
                if (attachment == null) continue;
                attached.put(entry.getKey(), attachment);
                var key = entry.getKey().toString();
                if (saved != null && saved.contains(key, Tag.TAG_COMPOUND)) {
                    attachment.load(saved.getCompound(key), registries);
                }
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel job attachment %s failed to start: %s", entry.getKey(), failure);
            }
        }
        for (var listener : TimeWheelCraftingApi.listeners()) {
            try {
                listener.onJobStarted(context);
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel listener %s failed on job start: %s", listener, failure);
            }
        }
    }

    void dispatched(IPatternDetails pattern, ICraftingProvider provider, long copies) {
        var context = job;
        if (context == null || copies <= 0L) return;
        for (var listener : TimeWheelCraftingApi.listeners()) {
            try {
                listener.onPatternDispatched(context, pattern, provider, copies);
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel listener %s failed on dispatch: %s", listener, failure);
            }
        }
    }

    boolean isAvailable(ICraftingProvider provider) {
        var context = job;
        if (context == null) return true;
        for (var policy : TimeWheelCraftingApi.dispatchPolicies()) {
            try {
                if (!policy.isProviderAvailable(context, provider)) return false;
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel dispatch policy %s failed: %s", policy, failure);
                return false;
            }
        }
        return true;
    }

    @Nullable
    TimeWheelJobContext job() {
        return job;
    }

    @Nullable
    CompoundTag save(HolderLookup.Provider registries) {
        if (attached.isEmpty()) return null;
        var result = new CompoundTag();
        for (var entry : attached.entrySet()) {
            try {
                var tag = entry.getValue().save(registries);
                if (tag != null && !tag.isEmpty()) result.put(entry.getKey().toString(), tag);
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel job attachment %s failed to save: %s", entry.getKey(), failure);
            }
        }
        return result.isEmpty() ? null : result;
    }

    void finish(boolean success) {
        var context = job;
        if (context == null) return;
        for (var entry : attached.entrySet()) {
            try {
                entry.getValue().clear(success);
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel job attachment %s failed to clear: %s", entry.getKey(), failure);
            }
        }
        for (var listener : TimeWheelCraftingApi.listeners()) {
            try {
                listener.onJobFinished(context, success);
            } catch (RuntimeException failure) {
                AELog.warn("[ae2lt] Time-wheel listener %s failed on job finish: %s", listener, failure);
            }
        }
        reset();
    }

    /** Forgets the job without callbacks; used when a save replaces the in-memory job. */
    void reset() {
        attached.clear();
        job = null;
    }
}
