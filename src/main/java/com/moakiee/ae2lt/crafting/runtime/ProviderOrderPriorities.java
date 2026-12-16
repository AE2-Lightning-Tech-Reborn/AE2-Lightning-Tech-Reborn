package com.moakiee.ae2lt.crafting.runtime;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.IGridService;
import appeng.api.networking.IGridServiceProvider;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.hooks.ticking.TickHandler;
import appeng.me.service.CraftingService;

/**
 * One index per ME grid, shared by ordinary and exact orders even on separate controllers.
 * Only build the provider index when a lower priority actually tries to dispatch. The index
 * identifies potential competitors, not reservations: check live readiness before yielding.
 */
public final class ProviderOrderPriorities implements IGridService, IGridServiceProvider {
    public interface Order {
        int orderPriority();
        void indexPending(ProviderOrderPriorities index, CraftingService crafting);
    }

    private record RankedOrder(int priority, Order order) {}
    private record Demand(int priority, Predicate<ICraftingProvider> ready) {}

    private final List<RankedOrder> orders = new ArrayList<>();
    private final IdentityHashMap<ICraftingProvider, List<Demand>> demands = new IdentityHashMap<>();
    private long tick = Long.MIN_VALUE;
    private int highest = Integer.MIN_VALUE;
    private int nextOrder;
    private boolean dirty;

    @Nullable
    public static ProviderOrderPriorities find(@Nullable IGrid grid, CraftingService crafting, int priority) {
        if (grid == null) return null;
        var index = grid.getService(ProviderOrderPriorities.class);
        if (index == null) return null;
        return index.prepare(crafting, TickHandler.instance().getCurrentTick(), priority) ? index : null;
    }

    public static void ordersChanged(@Nullable IGrid grid) {
        if (grid == null) return;
        var index = grid.getService(ProviderOrderPriorities.class);
        // A synchronous output callback can wake a task inside a dispatch. Do not erase the
        // index already in use by that dispatch; refresh it at the next scheduling quantum.
        if (index != null) index.dirty = true;
    }

    public static void pendingChanged(@Nullable IGrid grid) {
        if (grid == null) return;
        var index = grid.getService(ProviderOrderPriorities.class);
        if (index != null && index.nextOrder > 0) index.dirty = true;
    }

    private boolean prepare(CraftingService crafting, long now, int priority) {
        if (tick != now || dirty) {
            clear();
            tick = now;
            for (var cpu : crafting.getCpus()) {
                if (cpu instanceof Order order && cpu.isBusy()) {
                    int rank = order.orderPriority();
                    orders.add(new RankedOrder(rank, order));
                    highest = Math.max(highest, rank);
                }
            }
        }
        if (priority >= highest) return false;
        // Only this private lookup list is ordered. The physical CPU keeps its round robin.
        if (nextOrder == 0) orders.sort(Comparator.comparingInt(RankedOrder::priority).reversed());
        while (nextOrder < orders.size()) {
            var ranked = orders.get(nextOrder);
            if (ranked.priority <= priority) break;
            nextOrder++;
            ranked.order.indexPending(this, crafting);
        }
        return !demands.isEmpty();
    }

    public void add(CraftingService crafting, IPatternDetails pattern, int priority,
                    Predicate<ICraftingProvider> ready) {
        var demand = new Demand(priority, ready);
        for (var provider : crafting.getProviders(pattern)) {
            demands.computeIfAbsent(provider, ignored -> new ArrayList<>()).add(demand);
        }
    }

    public long currentTick() {
        return tick;
    }

    public boolean yieldToHigher(ICraftingProvider provider, int priority) {
        var competitors = demands.get(provider);
        if (competitors == null) return false;
        for (var demand : competitors) {
            // Demands are appended in descending order, including incremental lookups.
            if (demand.priority <= priority) break;
            if (demand.ready.test(provider)) return true;
        }
        return false;
    }

    private void clear() {
        orders.clear();
        demands.clear();
        highest = Integer.MIN_VALUE;
        nextOrder = 0;
        dirty = false;
        tick = Long.MIN_VALUE;
    }

    @Override
    public void onServerEndTick() {
        if (tick != Long.MIN_VALUE) clear();
    }
}
