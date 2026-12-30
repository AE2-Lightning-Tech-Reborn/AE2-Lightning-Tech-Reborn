package com.moakiee.ae2lt.crafting.report;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.CraftingSubmitErrorCode;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.security.IActionSource;
import appeng.me.service.CraftingService;
import com.moakiee.ae2lt.crafting.timewheel.TimeWheelCraftingCpuPool;
import com.moakiee.ae2lt.integration.eaep.EaepForcedCraftingPlanAccess;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails.CpuRejection;
import com.moakiee.thunderbolt.api.crafting.cpu.ExtendedCraftingCpuCluster;
import com.moakiee.thunderbolt.api.crafting.cpu.ExtendedCraftingCpuClusterHost;
import com.moakiee.thunderbolt.core.crafting.plan.LoopCraftingPlan;
import net.minecraft.network.chat.Component;
import org.jetbrains.annotations.Nullable;

/** Adds loop-specific reasons to submission failures that AE2 reports as an offline CPU. */
public final class CraftingSubmitDiagnostics {
    private CraftingSubmitDiagnostics() {}

    public static Component describe(ICraftingSubmitResult result, ICraftingPlan plan,
            @Nullable ICraftingCPU target, IGrid grid, IActionSource source) {
        var code = result.errorCode();
        if (code != CraftingSubmitErrorCode.CPU_OFFLINE
                && code != CraftingSubmitErrorCode.NO_CPU_FOUND
                && code != CraftingSubmitErrorCode.NO_SUITABLE_CPU_FOUND) return Component.empty();
        var unwrapped = EaepForcedCraftingPlanAccess.read(plan);
        if (unwrapped == null || !(unwrapped.original() instanceof LoopCraftingPlan loop)) {
            return Component.empty();
        }
        if (target instanceof TimeWheelCraftingCpuPool pool) {
            var rejection = rejection(loop, pool.getHost());
            if (rejection != null) return text(rejection);
            if (code == CraftingSubmitErrorCode.CPU_OFFLINE && pool.isActive()
                    && (pool.getHost().getGrid() != grid
                            || !(grid.getCraftingService() instanceof CraftingService crafting)
                            || !crafting.hasCpu(pool))) {
                return text("cpu_disconnected");
            }
            return Component.empty();
        }
        if (target != null) {
            return target instanceof ExtendedCraftingCpuCluster extended && extended.canHandle(plan)
                    ? Component.empty() : text("unsupported_cpu");
        }
        String mismatch = null;
        boolean compatible = false;
        boolean selectable = false;
        boolean tooSmall = false;
        for (var cpu : grid.getCraftingService().getCpus()) {
            if (!(cpu instanceof TimeWheelCraftingCpuPool pool) || !pool.isActive()) continue;
            var rejected = rejection(loop, pool.getHost());
            if (rejected != null) {
                if (!rejected.equals("wrong_tianshu") && !rejected.equals("unsupported_cpu")) mismatch = rejected;
                continue;
            }
            compatible = true;
            if (!pool.canBeAutoSelectedFor(source)) continue;
            selectable = true;
            tooSmall |= pool.getAvailableStorage() < plan.bytes();
            if (pool.getAvailableStorage() >= plan.bytes()) {
                return text("no_matching_cpu");
            }
        }
        if (!compatible && mismatch != null) return text(mismatch);
        if (compatible && !selectable) return text("selection_excluded");
        if (tooSmall) return text("matching_cpu_too_small");
        return text("no_matching_cpu");
    }

    private static @Nullable String rejection(LoopCraftingPlan plan, ExtendedCraftingCpuClusterHost host) {
        for (var restriction : plan.restrictions()) {
            if (restriction instanceof Ae2ClosedLoopPatternDetails loop) {
                CpuRejection reason = loop.craftingCpuRejection(host);
                if (reason != null) return switch (reason) {
                    case UNSUPPORTED_HOST -> "unsupported_cpu";
                    case WRONG_HOST -> "wrong_tianshu";
                    case AUTO_LOOP_DISABLED -> "auto_loop_disabled";
                    case SETTINGS_CHANGED -> "settings_changed";
                    case MEMBERS_UNAVAILABLE -> "members_unavailable";
                };
            } else if (!restriction.acceptsCraftingCpu(host)) {
                return "unsupported_cpu";
            }
        }
        return null;
    }

    private static Component text(String reason) {
        return Component.translatable("gui.ae2lt.crafting_error." + reason);
    }
}
