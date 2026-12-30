package com.moakiee.ae2lt.crafting.runtime;

import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.entity.player.Player;

import appeng.api.networking.crafting.ICraftingRequester;
import appeng.api.networking.security.IActionHost;
import appeng.api.networking.security.IActionSource;
import appeng.helpers.IPriorityHost;

import com.moakiee.ae2lt.logic.tianshu.maintenance.TianshuInventoryMaintenanceService;

/** Order priority is captured once at submission. CPU and pattern selection are independent. */
public final class OrderPriority {
    public static final int MANUAL = 10;
    public static final int MAINTENANCE = -10;
    public static final String TAG = "orderPriority";

    private OrderPriority() {}

    public static int resolve(IActionSource source, @Nullable ICraftingRequester requester) {
        if (requester instanceof TianshuInventoryMaintenanceService) return MAINTENANCE;
        if (source instanceof ManualOrder manual) return manual.priority();
        if (source.player().isPresent()) return MANUAL;
        if (source.machine().orElse(null) instanceof IPriorityHost host) return host.getPriority();
        return requester instanceof IPriorityHost host ? host.getPriority() : 0;
    }

    /** Scope a terminal override to this submission, including synchronous automatic CPU selection. */
    public static IActionSource manual(IActionSource source, int priority) {
        return new ManualOrder(source, priority);
    }

    private record ManualOrder(IActionSource source, int priority) implements IActionSource {
        @Override public Optional<Player> player() { return source.player(); }
        @Override public Optional<IActionHost> machine() { return source.machine(); }
        @Override public <T> Optional<T> context(Class<T> type) { return source.context(type); }
    }
}
