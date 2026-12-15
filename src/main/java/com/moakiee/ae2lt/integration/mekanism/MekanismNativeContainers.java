package com.moakiee.ae2lt.integration.mekanism;

import java.util.List;
import mekanism.common.capabilities.proxy.ProxyResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;

/** Uses the public proxy container order that backs Mekanism's native resource indices. */
final class MekanismNativeContainers {
    private MekanismNativeContainers() {}

    @SuppressWarnings("unchecked")
    static <T> List<T> view(ResourceHandler<?> handler, Class<T> type) {
        if (!(handler instanceof ProxyResourceHandler<?, ?> proxy)) return List.of();
        var containers = proxy.getProxiedContainers();
        if (containers.size() != handler.size()
                || containers.stream().anyMatch(container -> !type.isInstance(container))) return List.of();
        return (List<T>) containers;
    }
}
