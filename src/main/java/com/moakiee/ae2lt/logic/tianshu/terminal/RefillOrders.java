package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.networking.IGrid;
import appeng.api.networking.IGridNode;
import appeng.api.networking.crafting.*;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.logic.tianshu.maintenance.InventoryMaintenanceCalculationClaims;
import java.util.*;
import java.util.concurrent.Future;

/** Player orders compete with network maintenance for the same per-grid calculation claim. */
final class RefillOrders {
    private record Source(IGridNode node, IActionSource source) implements ICraftingSimulationRequester {
        @Override public IGridNode getGridNode() { return node; }
        @Override public IActionSource getActionSource() { return source; }
    }
    private record Plan(IGrid grid, AEItemKey key, int amount, Future<ICraftingPlan> future) {}
    private static final Map<UUID,Plan> plans = new HashMap<>();
    private static final Map<UUID,Long> retry = new HashMap<>();

    static void cancel(UUID owner) {
        var plan = plans.remove(owner);
        if (plan != null) {
            plan.future.cancel(false);
            InventoryMaintenanceCalculationClaims.release(plan.grid, plan.key, owner);
        }
        retry.remove(owner);
    }

    static void stop() { new HashSet<>(plans.keySet()).forEach(RefillOrders::cancel); retry.clear(); }

    static String request(PersonalSupply.Access access, UUID owner, AEItemKey key, int amount) {
        long now = access.player().serverLevel().getGameTime();
        var grid = access.node().getGrid();
        var service = grid.getCraftingService();
        var pending = plans.get(owner);
        amount = Math.min(amount, 4096);
        if (pending != null && (pending.grid != grid || !pending.key.equals(key) || pending.amount != amount)) {
            cancel(owner);
            pending = null;
        }
        if (retry.getOrDefault(owner, 0L) > now) return "retry";
        if (service.isRequesting(key)) { cancel(owner); return "waiting"; }
        if (!service.isCraftable(key)) {
            cancel(owner);
            retry.put(owner, now + 200);
            return "pattern";
        }
        if (pending == null) {
            if (!InventoryMaintenanceCalculationClaims.tryClaim(grid, key, owner)) return "waiting";
            try {
                var calc = service.beginCraftingCalculation(access.player().serverLevel(),
                        new Source(access.node(), access.source()), key, amount, CalculationStrategy.REPORT_MISSING_ITEMS);
                plans.put(owner, new Plan(grid, key, amount, calc));
                return "waiting";
            } catch (RuntimeException failure) {
                InventoryMaintenanceCalculationClaims.release(grid, key, owner);
                retry.put(owner, now + 100);
                return "retry";
            }
        }
        if (!pending.future.isDone()) return "waiting";
        try {
            var plan = pending.future.get();
            if (plan == null || plan.simulation() || !plan.missingItems().isEmpty()
                    || !plan.finalOutput().what().equals(key) || plan.finalOutput().amount() != amount) return "ingredients";
            return service.submitJob(plan, null, null, true, access.source()).successful() ? "ordered" : "cpu";
        } catch (Exception failed) {
            return "ingredients";
        } finally {
            cancel(owner);
            retry.put(owner, now + 100);
        }
    }
}
