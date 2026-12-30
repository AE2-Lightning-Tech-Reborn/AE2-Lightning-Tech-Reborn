package com.moakiee.ae2lt.api.crafting.timewheel;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.resources.ResourceLocation;

import appeng.api.config.Actionable;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.AEKey;

import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCPU;

/**
 * Extension points of AE2LT's time-wheel crafting CPU.
 * Register during common setup. Registrations are global and never removed.
 */
public final class TimeWheelCraftingApi {
    private static volatile List<TimeWheelCraftingListener> listeners = List.of();
    private static volatile List<TimeWheelDispatchPolicy> policies = List.of();
    private static volatile Map<ResourceLocation, Function<TimeWheelJobContext, TimeWheelJobAttachment>>
            attachments = Map.of();
    private static volatile List<FastPathEntry> fastPaths = List.of();

    private TimeWheelCraftingApi() {
    }

    public static synchronized void registerListener(TimeWheelCraftingListener listener) {
        Objects.requireNonNull(listener, "listener");
        var updated = new ArrayList<>(listeners);
        updated.add(listener);
        listeners = List.copyOf(updated);
    }

    public static synchronized void registerDispatchPolicy(TimeWheelDispatchPolicy policy) {
        Objects.requireNonNull(policy, "policy");
        var updated = new ArrayList<>(policies);
        updated.add(policy);
        policies = List.copyOf(updated);
    }

    /** Duplicate ids are rejected. The id is the persistence key of the attachment. */
    public static synchronized void registerJobAttachment(
            ResourceLocation id, Function<TimeWheelJobContext, TimeWheelJobAttachment> factory) {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(factory, "factory");
        if (attachments.containsKey(id)) {
            throw new IllegalArgumentException("Duplicate time-wheel job attachment: " + id);
        }
        var updated = new LinkedHashMap<>(attachments);
        updated.put(id, factory);
        attachments = java.util.Collections.unmodifiableMap(updated);
    }

    /**
     * Routes providers that are instances of {@code providerType} through a whole-batch fast path.
     * The first matching registration wins. Such providers no longer receive Thunderbolt's generic
     * batch adapter from the time-wheel CPU, so every dispatch to them is reported to listeners.
     *
     * @param factory may return {@code null} to decline a specific provider instance
     */
    public static synchronized <T> void registerFastPath(
            Class<T> providerType, Function<? super T, @Nullable TimeWheelFastPath> factory) {
        Objects.requireNonNull(providerType, "providerType");
        Objects.requireNonNull(factory, "factory");
        var updated = new ArrayList<>(fastPaths);
        updated.add(new FastPathEntry(providerType, provider -> factory.apply(providerType.cast(provider))));
        fastPaths = List.copyOf(updated);
    }

    /**
     * Credits a delivered output to a running job when it arrived as {@code actual} but the job is
     * waiting for {@code expected}, e.g. outputs whose components are only known after execution.
     * {@code SIMULATE} never mutates state. {@code MODULATE} takes ownership of the returned amount;
     * the caller must not also insert it into storage.
     *
     * @return the amount the job accepted, at most {@code amount}
     */
    public static long claimOutput(ICraftingCPU cpu, UUID craftingJobId, AEKey expected, AEKey actual,
                                   long amount, Actionable mode) {
        Objects.requireNonNull(craftingJobId, "craftingJobId");
        Objects.requireNonNull(expected, "expected");
        Objects.requireNonNull(actual, "actual");
        Objects.requireNonNull(mode, "mode");
        if (amount <= 0L || !(cpu instanceof TimeWheelCraftingCPU timeWheel)) return 0L;
        return timeWheel.getCraftingLogic().claimOutput(craftingJobId, expected, actual, amount, mode);
    }

    public static List<TimeWheelCraftingListener> listeners() {
        return listeners;
    }

    public static List<TimeWheelDispatchPolicy> dispatchPolicies() {
        return policies;
    }

    public static Map<ResourceLocation, Function<TimeWheelJobContext, TimeWheelJobAttachment>> jobAttachments() {
        return attachments;
    }

    public static boolean hasFastPaths() {
        return !fastPaths.isEmpty();
    }

    /** @return {@code true} if a fast path is registered for this provider's type */
    public static boolean hasFastPathType(ICraftingProvider provider) {
        for (var entry : fastPaths) {
            if (entry.type().isInstance(provider)) return true;
        }
        return false;
    }

    public static @Nullable TimeWheelFastPath fastPath(ICraftingProvider provider) {
        for (var entry : fastPaths) {
            if (entry.type().isInstance(provider)) return entry.factory().apply(provider);
        }
        return null;
    }

    private record FastPathEntry(Class<?> type, Function<Object, @Nullable TimeWheelFastPath> factory) {
    }
}
