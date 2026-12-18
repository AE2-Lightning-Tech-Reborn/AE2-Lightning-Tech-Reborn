package com.moakiee.ae2lt.mixin.gtlcore;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.crafting.ICraftingSubmitResult;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.networking.security.IActionSource;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.me.service.CraftingService;

import net.minecraft.world.level.Level;

import com.moakiee.ae2lt.crafting.runtime.ClosedLoopCpuSubmitGuard;
import com.moakiee.ae2lt.integration.gtlcore.GtlCpuBatchDispatch;
import com.moakiee.ae2lt.integration.gtlcore.GtlTransfiniteJob;

/**
 * GTLCore's leftover submit will auto-select a Transfinite controller for any
 * {@code ICraftingPlan} that Thunderbolt did not claim. Closed-loop jobs still
 * need host-seed extraction, so Transfinite must refuse them.
 */
@Pseudo
@Mixin(
        targets = "org.gtlcore.gtlcore.integration.ae2.crafting.transfinite.TransfiniteCraftingLogic",
        remap = false)
public abstract class TransfiniteCraftingLogicMixin {
    private static final String DISPATCH_ARGS = "executeCrafting(JLappeng/me/service/CraftingService;"
            + "Lappeng/api/networking/energy/IEnergyService;Lnet/minecraft/world/level/Level;";
    private static final String GET_TASKS = "Lorg/gtlcore/gtlcore/integration/ae2/crafting/transfinite/TransfiniteCraftingJob;"
            + "getTasks()Lit/unimi/dsi/fastutil/objects/Object2LongMap;";

    @Shadow @Final private ListCraftingInventory inventory;

    @Shadow
    private void markChanged() {
        throw new AssertionError();
    }

    @Unique
    private GtlCpuBatchDispatch ae2lt$batchDispatch;

    @Inject(method = DISPATCH_ARGS + ")J", at = @At(value = "INVOKE", ordinal = 0, target = GET_TASKS),
            cancellable = true, require = 0)
    private void ae2lt$dispatchNonGraphBatch(long budget, CraftingService service, IEnergyService energy,
            Level level, CallbackInfoReturnable<Long> result) {
        ae2lt$runBatch(budget, service, energy, level, result);
    }

    @Inject(method = DISPATCH_ARGS + "Lorg/gtlcore/gtlcore/integration/ae2/crafting/CraftingDispatchPerformanceLogger$Metrics;)J",
            at = @At(value = "INVOKE", ordinal = 0, target = GET_TASKS), cancellable = true, require = 0)
    private void ae2lt$dispatchProfiledBatch(long budget, CraftingService service, IEnergyService energy,
            Level level, @Coerce Object metrics, CallbackInfoReturnable<Long> result) {
        ae2lt$runBatch(budget, service, energy, level, result);
    }

    @Unique
    private void ae2lt$runBatch(long budget, CraftingService service, IEnergyService energy,
            Level level, CallbackInfoReturnable<Long> result) {
        var view = GtlTransfiniteJob.view(this, level, this::markChanged);
        if (view == null) return;
        if (ae2lt$batchDispatch == null) ae2lt$batchDispatch = new GtlCpuBatchDispatch();
        long consumed = ae2lt$batchDispatch.run(budget, service, energy, view, view.link(), inventory,
                view.markDirty(), pattern -> true);
        if (consumed > 0) result.setReturnValue(consumed);
    }

    @Inject(method = "trySubmitJob", at = @At("HEAD"), cancellable = true)
    private void ae2lt$rejectClosedLoopPlan(
            IGrid grid,
            ICraftingPlan plan,
            IActionSource source,
            ICraftingRequester requester,
            CallbackInfoReturnable<ICraftingSubmitResult> cir) {
        ClosedLoopCpuSubmitGuard.rejectIfClosedLoop(plan, cir);
    }
}
