package com.moakiee.ae2lt.crafting.timewheel;

import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingProvider;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor;
import java.util.*;

/** Ephemeral observations from a single task visit. An empty list denotes a material wait. */
public record DispatchWait(List<ICraftingProvider> providers) {
    public static final DispatchWait MATERIAL = new DispatchWait(List.of());
    public static DispatchWait rejected(DispatchWait previous, ICraftingProvider provider) {
        if (provider == null || previous != null && previous.providers.contains(provider)) return previous;
        var next = new ArrayList<ICraftingProvider>();
        if (previous != null) next.addAll(previous.providers);
        if (next.size() < 128) next.add(provider);
        return new DispatchWait(List.copyOf(next));
    }

    public DeviceLocation location(int index, IGrid grid) {
        if (index < 0 || index >= providers.size() || grid == null) return null;
        var provider = providers.get(index);
        if (provider instanceof PatternProviderLogicAccessor access) {
            var node = access.getMainNode().getNode();
            if (node == null || !node.isActive() || node.getGrid() != grid || node.getService(ICraftingProvider.class) != provider)
                return null;
            return DeviceLocation.of(node);
        }
        for (var node : grid.getNodes()) {
            if (node.isActive() && node.getService(ICraftingProvider.class) == provider) {
                return DeviceLocation.of(node);
            }
        }
        return null;
    }
}
