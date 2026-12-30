package com.moakiee.ae2lt.ui;

import appeng.client.gui.Icon;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibMachineButtons;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.machine.common.ManualInputTransfer;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;

/**
 * The left-column buttons the machines share, on the native menu: frequency, auto export, the output
 * configuration cog and the manual input transfer. Server effects run in the click handler; the visuals and
 * tooltips are read on the client from {@link SyncedValue}s.
 */
public final class NativeMachineButtons {
    private NativeMachineButtons() {
    }

    public static void frequency(MachineUiBuilder ui, Player player, BlockEntity machine) {
        frequency(ui, player, machine, () -> true);
    }

    public static void frequency(MachineUiBuilder ui, Player player, BlockEntity machine, BooleanSupplier visible) {
        var visuals = LdlibMachineButtons.frequencyVisuals(false);
        ui.toolbarButton(visuals.glyph(), visuals.selected(),
                backwards -> OpenFrequency.fromMachine(player, machine), visuals.tooltip(), visible);
    }

    /**
     * The auto-export toggle. Returns the synchronised state, which the output cog uses as its visibility.
     */
    public static SyncedValue<Boolean> autoExport(MachineUiBuilder ui, String translationPrefix,
            BooleanSupplier enabled, Runnable toggle) {
        var state = ui.syncBoolean(enabled::getAsBoolean);
        var title = Component.translatable(translationPrefix + ".title");
        List<Component> on = List.of(title, Component.translatable(translationPrefix + ".on"));
        List<Component> off = List.of(title, Component.translatable(translationPrefix + ".off"));
        ui.toolbarButton(
                () -> LdlibAe2Icons.texture(state.get() ? Icon.AUTO_EXPORT_ON : Icon.AUTO_EXPORT_OFF), () -> false,
                backwards -> toggle.run(), () -> state.get() ? on : off, () -> true);
        return state;
    }

    /** The cog that shows the output page; it is only visible while auto export is on. */
    public static void configureOutput(MachineUiBuilder ui, Component label, BooleanSupplier visible) {
        var visuals = LdlibMachineButtons.configureVisuals(label);
        ui.toolbarButton(visuals.glyph(), visuals.selected(), backwards -> { },
                () -> ui.showOutputPage(true), visuals.tooltip(), visible);
    }

    /**
     * The manual input transfer. The server runs {@code transfer}; its result is synchronised so the tooltip can
     * report it, and the button greys out for a moment after a click, as the AE2 button did.
     */
    public static void inputTransfer(MachineUiBuilder ui, Supplier<ManualInputTransfer.Result> transfer) {
        var state = new TransferState();
        var revision = ui.syncInt(() -> state.revision);
        var moved = ui.syncLong(() -> state.result.moved());
        var exported = ui.syncLong(() -> state.result.exported());
        var remaining = ui.syncInt(() -> state.result.remainingSlots());
        var accepted = ui.syncBoolean(() -> state.result.accepted());
        var client = new ClientTransfer();

        ui.toolbarButton(
                () -> client.active(revision.get()) ? inputGlyph(true) : inputGlyph(false), () -> false,
                backwards -> {
                    state.result = transfer.get();
                    state.revision++;
                },
                () -> client.markSent(revision.get()),
                () -> {
                    var lines = new ArrayList<Component>();
                    lines.add(Component.translatable("ae2lt.gui.input_transfer.title"));
                    lines.add(Component.translatable("ae2lt.gui.input_transfer.description"));
                    lines.add(Component.translatable("ae2lt.gui.input_transfer.progress_warning"));
                    if (client.pending(revision.get())) {
                        lines.add(Component.translatable("ae2lt.gui.input_transfer.pending"));
                    } else if (revision.get() != 0) {
                        lines.add(accepted.get()
                                ? Component.translatable("ae2lt.gui.input_transfer.result", moved.get(),
                                        exported.get(), remaining.get())
                                : Component.translatable("ae2lt.gui.input_transfer.cooldown"));
                    }
                    return lines;
                }, () -> true);
    }

    private static IGuiTexture inputGlyph(boolean active) {
        return active ? INPUT_ICON.get() : INPUT_ICON_DISABLED.get();
    }

    private static final Supplier<IGuiTexture> INPUT_ICON = memo(
            () -> LdlibToolbarButton.glyph("input_transfer"));
    private static final Supplier<IGuiTexture> INPUT_ICON_DISABLED = memo(
            () -> LdlibToolbarButton.dimmedGlyph("input_transfer"));

    private static <T> Supplier<T> memo(Supplier<T> source) {
        return new Supplier<>() {
            private T value;

            @Override
            public T get() {
                if (value == null) {
                    value = source.get();
                }
                return value;
            }
        };
    }

    /** The server's last transfer result. */
    private static final class TransferState {
        volatile int revision;
        volatile ManualInputTransfer.Result result = new ManualInputTransfer.Result(false, 0L, 0L, 0);
    }

    /** Client-side click timing, so the button can grey out until the server answers or a timeout passes. */
    private static final class ClientTransfer {
        private long sentAt = -1;
        private int sentRevision;

        void markSent(int currentRevision) {
            sentAt = Util.getMillis();
            sentRevision = currentRevision;
        }

        boolean pending(int currentRevision) {
            return sentAt >= 0 && currentRevision == sentRevision && Util.getMillis() - sentAt < 3000;
        }

        boolean active(int currentRevision) {
            return !pending(currentRevision) && (sentAt < 0 || Util.getMillis() - sentAt >= 200);
        }
    }
}
