package com.moakiee.ae2lt.compat;

import appeng.core.AELog;
import net.neoforged.bus.api.IEventBus;

/** Keeps the optional MEST API outside the base mod's class loading path. */
public final class MestIntegration {
    private MestIntegration() {}

    public static void register(IEventBus bus) {
        try {
            Class.forName("com.moakiee.ae2lt.integration.mest.MestCompat")
                    .getMethod("register", IEventBus.class).invoke(null, bus);
        } catch (ClassNotFoundException unavailable) {
            AELog.warn("[ae2lt] MEST integration requires a matching native API at build time (ae2ltMestNativeApi).");
        } catch (ReflectiveOperationException failure) {
            throw new IllegalStateException("Could not register MEST integration", failure);
        }
    }
}
