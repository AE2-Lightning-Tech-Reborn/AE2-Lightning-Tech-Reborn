package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import java.util.function.IntSupplier;
import java.util.function.Supplier;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.fluids.FluidStack;

/**
 * A machine fluid tank on the native menu. The tank element exists on both sides with a server click handler
 * (Shift clears, left click extracts into the carried item, right click inserts from it, as before); the
 * client decorates it with the LDLib fluid fill, optional tick marks and tooltip.
 */
public final class NativeFluidTank {
    private NativeFluidTank() {
    }

    public static UIElement place(MachineUiBuilder ui, String widgetId, int width, int height, Runnable clear,
            Runnable extract, Runnable insert) {
        var tank = new UIElement();
        tank.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.isShiftDown()) {
                clear.run();
            } else if (event.button == 0) {
                extract.run();
            } else if (event.button == 1) {
                insert.run();
            }
        });
        if (ui.isClient()) {
            NativeUiClient.playClickSound(tank);
        }
        return ui.widget(widgetId, tank, width, height);
    }

    public static void decorate(MachineUiBuilder ui, UIElement tank, int width, int height,
            Supplier<FluidStack> fluid, IntSupplier capacity, String amountTooltip) {
        if (ui.isClient()) {
            ui.onFrame(NativeUiClient.decorateFluidTank(tank, width, height, fluid, capacity, amountTooltip));
        }
    }

    public static void decorateWithCrystalTicks(MachineUiBuilder ui, UIElement tank, int width, int height,
            Supplier<FluidStack> fluid, IntSupplier capacity, String amountTooltip) {
        if (ui.isClient()) {
            ui.onFrame(NativeUiClient.decorateFluidTank(tank, width, height, fluid, capacity, amountTooltip,
                    NativeUiClient.crystalCatalyzerTankTicks(width, height)));
        }
    }

    /** Synchronises a tank's fluid and returns what the client should draw. */
    public static Supplier<FluidStack> synced(MachineUiBuilder ui, Supplier<FluidStack> server) {
        var registries = ui.player().registryAccess();
        var value = ui.syncTag(() -> {
            var fluid = server.get();
            return fluid.isEmpty() ? new CompoundTag() : fluid.save(registries);
        });
        return () -> value.get() instanceof CompoundTag tag ? FluidStack.parseOptional(registries, tag) : FluidStack.EMPTY;
    }
}
