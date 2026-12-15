package com.moakiee.ae2lt.crafting.report;

import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import appeng.api.networking.crafting.ICraftingPlan;
import appeng.crafting.CraftingPlan;
import com.google.common.collect.MapMaker;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;

/** Transfers worker-thread diagnostics to the server-side confirmation menu. */
public final class CraftingReportDiagnostics {
    private static final Map<ICraftingPlan, Long> CALCULATION_NANOS = new WeakHashMap<>();
    private static final Map<CraftingPlan, Boolean> LOOP_SEARCH_LIMITS = new MapMaker().weakKeys().makeMap();

    private CraftingReportDiagnostics() {
    }

    public static void markLoopSearchLimit(CraftingPlan plan) {
        LOOP_SEARCH_LIMITS.put(plan, true);
    }

    public static boolean reachedLoopSearchLimit(ICraftingPlan plan) {
        return LOOP_SEARCH_LIMITS.containsKey(plan instanceof LoopCraftingPlan loop ? loop.delegate() : plan);
    }

    public static synchronized void record(ICraftingPlan plan, long calculationNanos) {
        CALCULATION_NANOS.put(plan, Math.max(0L, calculationNanos));
    }

    public static synchronized long take(@Nullable ICraftingPlan plan, long fallbackNanos) {
        if (plan == null) {
            return Math.max(0L, fallbackNanos);
        }
        Long measured = CALCULATION_NANOS.remove(plan);
        return measured != null ? measured : Math.max(0L, fallbackNanos);
    }
}
