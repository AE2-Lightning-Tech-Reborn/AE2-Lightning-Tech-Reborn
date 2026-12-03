package com.moakiee.ae2lt.crafting.big;

import java.math.BigInteger;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingCPU;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import com.moakiee.thunderbolt.api.crafting.ExactCraftingBackend;
import net.minecraft.world.level.Level;

/** Tianshu execution capability supplied to Thunderbolt's selected-algorithm request gateway. */
public final class TianshuExactCraftingBackend implements ExactCraftingBackend {
    public static final TianshuExactCraftingBackend INSTANCE = new TianshuExactCraftingBackend();

    private TianshuExactCraftingBackend() {}

    @Override public boolean isAvailable(IGrid grid) {
        return BigCraftingMenus.available(grid) != null;
    }

    @Override public boolean matchesCpu(ICraftingCPU cpu) {
        var service = BigCraftingMenus.service(cpu);
        return service != null && service.available() && !service.busy();
    }

    @Override public Future<ICraftingPlan> plan(
            IGrid grid, Level level, AEKey target, BigInteger amount, IActionSource source) {
        return adapt(BigCraftingService.preview(grid, level, target, amount, source), target, amount);
    }

    static CompletableFuture<ICraftingPlan> adapt(
            CompletableFuture<com.moakiee.thunderbolt.core.crafting.big.BigCraftingPlanner.Result<AEKey>> source,
            AEKey target, BigInteger amount) {
        var mapped = new CompletableFuture<ICraftingPlan>() {
            @Override public boolean cancel(boolean interrupt) {
                // CompletableFuture.cancel returns true again for an already-cancelled future.
                // A source completion callback must not re-enter with cancel(false) and win
                // before the original cancel(true) reaches the running task.
                if (isCancelled()) return true;
                boolean cancelled = super.cancel(interrupt);
                if (cancelled) source.cancel(interrupt);
                return cancelled;
            }
        };
        source.whenComplete((plan, error) -> {
            if (source.isCancelled()) mapped.cancel(false);
            else if (error != null) mapped.completeExceptionally(error);
            else {
                try { mapped.complete(new BigCraftingPlan(target, amount, plan, "")); }
                catch (RuntimeException | Error failure) { mapped.completeExceptionally(failure); }
            }
        });
        return mapped;
    }
}
