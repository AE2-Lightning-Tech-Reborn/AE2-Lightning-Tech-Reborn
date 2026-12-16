package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionHost;
import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/** Stable discovery and binding shared by crafting and pattern terminals. */
public interface TianshuTerminalHost extends IActionHost {
    default List<TianshuTerminalEndpoint> getAvailableTianshu() {
        var node = getActionableNode();
        return availableTianshu(com.moakiee.ae2lt.me.GridNodeAccess.getActiveGrid(node));
    }

    /** Keep the original multiblock order first when an addon CPU joins an existing grid. */
    static List<TianshuTerminalEndpoint> availableTianshu(@Nullable IGrid grid) {
        if (grid == null) return List.of();
        var endpoints = new ArrayList<TianshuTerminalEndpoint>();
        // AE2 indexes node owners by exact class. Query machines instead of the scheduler's
        // available CPU list so that even a fully allocated CPU remains a terminal target.
        for (var type : grid.getMachineClasses()) {
            if (!TianshuTerminalEndpoint.class.isAssignableFrom(type)) continue;
            for (var endpoint : grid.getActiveMachines(type.asSubclass(TianshuTerminalEndpoint.class))) {
                if (endpoint.getGrid() == grid && endpoint.isLinkActive()) endpoints.add(endpoint);
            }
        }
        return endpoints.stream().sorted(Comparator
                        .comparing((TianshuTerminalEndpoint target) ->
                                !(target instanceof TianshuSupercomputerPortBlockEntity))
                        .thenComparing(port -> port.getLevel().dimension().location().toString())
                        .thenComparing(port -> port.getTianshuId().toString())
                        .thenComparingLong(port -> port.getControllerPos().asLong())
                        .thenComparingLong(port -> port.getBlockPos().asLong()))
                .toList();
    }

    /** Captures one machine once; menus must retain this identity for their whole lifetime. */
    @Nullable
    default TianshuTerminalTarget selectTianshuTarget() {
        var available = getAvailableTianshu();
        return available.isEmpty() ? null : TianshuTerminalTarget.from(available.get(0));
    }

    /** Resolves a captured identity without falling back to another machine. */
    @Nullable
    default TianshuTerminalEndpoint resolveTianshuTarget(
            @Nullable TianshuTerminalTarget target) {
        if (target == null) return null;
        for (var port : getAvailableTianshu()) {
            if (target.matches(port)) return port;
        }
        return null;
    }
}
