package com.moakiee.ae2lt.integration.gtlcore;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.networking.energy.IEnergyService;
import appeng.crafting.CraftingLink;
import appeng.crafting.execution.CraftingCpuLogic;
import appeng.crafting.inv.ListCraftingInventory;
import appeng.hooks.ticking.TickHandler;
import appeng.me.service.CraftingService;

import com.moakiee.ae2lt.compat.BatchProviderAdapterContext;
import com.moakiee.ae2lt.compat.OptionalBatchProviders;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.CraftingCpuLogicAccessor;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.ElapsedTimeTrackerAccessor;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.ExecutingCraftingJobAccessor;
import com.moakiee.ae2lt.mixin.thunderbolt.accessor.TaskProgressAccessor;
import com.moakiee.ae2lt.overload.runtime.cpu.OverloadCpuInsertSupport;
import com.moakiee.thunderbolt.api.crafting.batch.BatchJobView;
import com.moakiee.thunderbolt.core.crafting.batch.BatchCpuAccounting;
import com.moakiee.thunderbolt.core.crafting.batch.BatchExecutor;
import com.moakiee.thunderbolt.core.crafting.batch.DefaultBatchJobView;
import com.moakiee.thunderbolt.core.crafting.batch.TickProviderDispatchSchedule;

public final class GtlCpuBatchDispatch {
    private final BatchProviderAdapterContext adapters = new BatchProviderAdapterContext();
    private final TickProviderDispatchSchedule schedule = new TickProviderDispatchSchedule();
    private final Map<IPatternDetails, IdentityHashMap<ICraftingProvider, Boolean>> batched = new HashMap<>();
    private long tick = Long.MIN_VALUE;
    private boolean exhausted;

    public int runOrdinary(CraftingCpuLogic logic, int budget, CraftingService service, IEnergyService energy,
            Level level, Runnable markDirty) {
        var running = ((CraftingCpuLogicAccessor) logic).ae2lt$getJob();
        if (running == null || budget <= 0) return 0;
        var job = (ExecutingCraftingJobAccessor) running;
        var view = new DefaultBatchJobView(level, job.ae2lt$getLink().getCraftingID(),
                job.ae2lt$getTasks(), job.ae2lt$getWaitingFor(),
                task -> ((TaskProgressAccessor) task).ae2lt$getValue(),
                (task, count) -> ((TaskProgressAccessor) task).ae2lt$setValue(count),
                job.ae2lt$getTimeTracker(),
                (tracker, count, type) -> ((ElapsedTimeTrackerAccessor) tracker).ae2lt$addMaxItems(count, type))
                .onDispatchFailure(() -> {
                    job.ae2lt$getLink().cancel();
                    markDirty.run();
                });
        return (int) run(budget, service, energy, view, job.ae2lt$getLink(), logic.getInventory(), markDirty,
                pattern -> !OverloadCpuInsertSupport.hasPendingCollisionWithOrdinaryPattern(logic, pattern));
    }

    public long run(long budget, CraftingService service, IEnergyService energy, BatchJobView view,
            CraftingLink link, ListCraftingInventory inventory, Runnable markDirty, Predicate<IPatternDetails> allow) {
        if (budget <= 0) return 0;
        if (link.isCanceled()) return budget;
        long now = TickHandler.instance().getCurrentTick();
        if (tick != now) {
            schedule.beginTick(now);
            adapters.beginTick(service, now, OptionalBatchProviders.createAdapter());
            batched.clear();
            exhausted = false;
            tick = now;
        }
        if (exhausted) return 0;

        int ops = (int) Math.min(budget, Integer.MAX_VALUE);
        var result = BatchExecutor.runBatchOnly(ops, BatchCpuAccounting.Mode.SUCCESSFUL_DISPATCH,
                service, energy, view, inventory, batched, markDirty, Map.of(),
                ops, Long.MAX_VALUE, false, schedule,
                (GtlBatchDispatch.Adapter) (provider, pattern, liveJob) ->
                        allow.test(pattern) ? adapters.adaptForGtl(provider, pattern, liveJob) : null);
        exhausted = result.consumedCpuOps() == 0;
        return link.isCanceled() ? budget : result.consumedCpuOps();
    }
}
