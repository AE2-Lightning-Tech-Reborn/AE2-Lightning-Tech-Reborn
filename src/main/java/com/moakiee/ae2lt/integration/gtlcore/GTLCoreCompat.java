package com.moakiee.ae2lt.integration.gtlcore;

import java.lang.reflect.Field;
import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;

import net.minecraftforge.fml.ModList;

import com.mojang.logging.LogUtils;

import appeng.api.stacks.AEKey;
import appeng.menu.me.crafting.CraftingCPUMenu;

/**
 * Reflection-only bridge for GTLCore's transfinite CPU menu selection.
 */
public final class GTLCoreCompat {
    private static final Logger LOG = LogUtils.getLogger();

    private static final String MOD_ID = "gtlcore";
    private static final String TRANSFINITE_CPU_FIELD = "gtlcore$transfiniteCpu";

    private static final class Menu {
        private static final @Nullable Field TRANSFINITE_CPU = lookupTransfiniteCpuField();
    }

    private GTLCoreCompat() {
    }

    /** True when GTLCore's transfinite CPU currently owns the selection of the given menu. */
    public static boolean isTransfiniteSelected(CraftingCPUMenu menu) {
        var field = Menu.TRANSFINITE_CPU;
        if (field == null || menu == null) {
            return false;
        }
        try {
            return field.get(menu) != null;
        } catch (Throwable unavailable) {
            return false;
        }
    }

    /**
     * Drops GTLCore's transfinite selection. Both its status broadcast and its job cancellation gate
     * on that field, and the selection's listener keeps feeding this menu's incremental updates, so
     * clearing it is what makes the TimeWheel selection the only live one.
     */
    public static void clearTransfiniteSelection(CraftingCPUMenu menu, Consumer<AEKey> listener) {
        var field = Menu.TRANSFINITE_CPU;
        if (field == null || menu == null) {
            return;
        }
        try {
            var cpu = field.get(menu);
            if (cpu == null) {
                return;
            }
            field.set(menu, null);
            removeListener(cpu, listener);
        } catch (Throwable unavailable) {
            // A failed read changes nothing: GTLCore simply keeps driving its own selection.
        }
    }

    private static void removeListener(Object cpu, Consumer<AEKey> listener) {
        try {
            var logic = cpu.getClass().getMethod("getCraftingLogic").invoke(cpu);
            if (logic != null) {
                logic.getClass().getMethod("removeListener", Consumer.class).invoke(logic, listener);
            }
        } catch (Throwable unavailable) {
            // The stale listener only costs a few redundant incremental updates.
        }
    }

    private static @Nullable Field lookupTransfiniteCpuField() {
        try {
            var field = CraftingCPUMenu.class.getDeclaredField(TRANSFINITE_CPU_FIELD);
            field.setAccessible(true);
            return field;
        } catch (Throwable absent) {
            if (isLoaded()) {
                LOG.warn("GTLCore is present but its transfinite CPU selection field was not found; "
                        + "switching CPU families in the crafting CPU menu may leave a stale selection");
            }
            return null;
        }
    }

    public static boolean isLoaded() {
        var modList = ModList.get();
        return modList != null && modList.isLoaded(MOD_ID);
    }
}
