package com.moakiee.ae2lt.ui.machine;

import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.moakiee.ae2lt.blockentity.MatrixControllerBlockEntity;
import com.moakiee.ae2lt.logic.craft.migration.PatternMigrationSnapshot;
import com.moakiee.ae2lt.ui.MachineUiBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.WeakHashMap;
import java.util.function.Supplier;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import org.jetbrains.annotations.Nullable;

/** Shared native LDLib migration sync, button, and summary helpers for the Matrix Controller and Port. */
public final class MatrixMigrationUi {
    private static final WeakHashMap<ModularUI, Supplier<PatternMigrationSnapshot>> SNAPSHOTS =
            new WeakHashMap<>();

    private MatrixMigrationUi() {
    }

    /** Installs migration state sync, side button, and footer summary; returns the live snapshot supplier. */
    static Supplier<PatternMigrationSnapshot> install(MachineUiBuilder ui,
            Supplier<@Nullable MatrixControllerBlockEntity> controllerSupplier,
            int buttonX, int buttonY, int summaryX, int summaryY, int summaryWidth) {
        if (ui.player() instanceof ServerPlayer serverPlayer) {
            var controller = controllerSupplier.get();
            if (controller != null) {
                controller.getPatternMigration().recover(serverPlayer);
            }
        }
        var raw = new Tag[1];
        Supplier<PatternMigrationSnapshot> snapshot = () -> readSnapshot(raw[0]);
        var synced = ui.syncTag(() -> {
            var controller = controllerSupplier.get();
            return writeSnapshot(controller == null
                    ? PatternMigrationSnapshot.IDLE : controller.getPatternMigration().snapshot());
        });
        ui.onFrame(() -> raw[0] = synced.get());

        MultiblockControllerUi.sideButton(ui, "migration", buttonX, buttonY,
                () -> snapshot.get().active() ? "auto_input_ejection" : "auto_input_off",
                serverPlayer -> {
                    var controller = controllerSupplier.get();
                    if (controller == null) return;
                    var service = controller.getPatternMigration();
                    if (service.snapshot().active()) {
                        service.stop(PatternMigrationSnapshot.Reason.CANCELLED);
                    } else {
                        service.start(serverPlayer);
                    }
                },
                () -> Client.tooltipLines(snapshot.get()));
        MultiblockControllerUi.footerText(ui, () -> {
            var line = summary(snapshot.get());
            return line == null ? null : line.getString();
        }, summaryX, summaryY, summaryWidth);
        return snapshot;
    }

    static void registerClientSnapshot(ModularUI ui, Supplier<PatternMigrationSnapshot> snapshot) {
        synchronized (SNAPSHOTS) {
            SNAPSHOTS.put(ui, snapshot);
        }
    }

    /** Current client-side migration snapshot of an open Matrix Controller or Port UI. */
    public static PatternMigrationSnapshot clientSnapshot(@Nullable ModularUI ui) {
        if (ui == null) return PatternMigrationSnapshot.IDLE;
        synchronized (SNAPSHOTS) {
            var supplier = SNAPSHOTS.get(ui);
            return supplier == null ? PatternMigrationSnapshot.IDLE : supplier.get();
        }
    }

    public static CompoundTag writeSnapshot(PatternMigrationSnapshot s) {
        var tag = new CompoundTag();
        tag.putInt("stage", s.stage().ordinal());
        tag.putInt("reason", s.reason().ordinal());
        tag.putInt("tier", s.tier());
        tag.putLong("scanned", s.scanned());
        tag.putLong("total", s.total());
        tag.putLong("moved", s.moved());
        tag.putLong("recovered", s.recovered());
        tag.putLong("incompatible", s.incompatible());
        tag.putLong("noSpace", s.noSpace());
        tag.putLong("refundBlocked", s.refundBlocked());
        tag.putLong("unavailable", s.unavailable());
        tag.putLong("unsupported", s.unsupported());
        tag.putLong("disks", s.disks());
        return tag;
    }

    public static PatternMigrationSnapshot readSnapshot(@Nullable Tag raw) {
        if (!(raw instanceof CompoundTag tag) || tag.isEmpty()) return PatternMigrationSnapshot.IDLE;
        var stages = PatternMigrationSnapshot.Stage.values();
        var reasons = PatternMigrationSnapshot.Reason.values();
        int stageIndex = Math.clamp(tag.getInt("stage"), 0, stages.length - 1);
        int reasonIndex = Math.clamp(tag.getInt("reason"), 0, reasons.length - 1);
        return new PatternMigrationSnapshot(stages[stageIndex], reasons[reasonIndex], tag.getInt("tier"),
                tag.getLong("scanned"), tag.getLong("total"), tag.getLong("moved"), tag.getLong("recovered"),
                tag.getLong("incompatible"), tag.getLong("noSpace"), tag.getLong("refundBlocked"),
                tag.getLong("unavailable"), tag.getLong("unsupported"), tag.getLong("disks"), 0L, 0L);
    }

    /** One-line progress summary, or {@code null} while no migration is running. */
    public static @Nullable Component summary(PatternMigrationSnapshot s) {
        if (s.stage() == PatternMigrationSnapshot.Stage.IDLE) return null;
        return s.reason() == PatternMigrationSnapshot.Reason.RECOVERY
                ? Component.translatable("ae2lt.matrix.migration.recovery_summary")
                : stage(s).copy().append(" · ").append(
                        Component.translatable("ae2lt.matrix.migration.counts", s.moved(), s.recovered()));
    }

    private static Component stage(PatternMigrationSnapshot s) {
        return Component.translatable("ae2lt.matrix.migration.stage." + s.stage().name().toLowerCase(Locale.ROOT));
    }

    private static final class Client {
        private static List<Component> tooltipLines(PatternMigrationSnapshot s) {
            boolean details = Screen.hasShiftDown();
            var lines = new ArrayList<Component>();
            lines.add(Component.translatable("ae2lt.matrix.migration." + (s.active() ? "stop" : "start")));
            lines.add(Component.translatable("ae2lt.matrix.migration.description"));
            if (s.stage() != PatternMigrationSnapshot.Stage.IDLE) {
                lines.add(stage(s));
            }
            if (s.reason() != PatternMigrationSnapshot.Reason.NONE) {
                lines.add(Component.translatable("ae2lt.matrix.migration.reason."
                        + s.reason().name().toLowerCase(Locale.ROOT)));
            }
            if (s.stage() != PatternMigrationSnapshot.Stage.IDLE) {
                lines.add(Component.translatable("ae2lt.matrix.migration.counts", s.moved(), s.recovered()));
                if (details) {
                    lines.add(Component.translatable("ae2lt.matrix.migration.scan", s.tier(), s.scanned(), s.total()));
                    lines.add(Component.translatable("ae2lt.matrix.migration.remaining",
                            s.incompatible(), s.noSpace(), s.refundBlocked(), s.unavailable(), s.unsupported(), s.disks()));
                } else {
                    lines.add(Component.translatable("ae2lt.matrix.migration.details_hint"));
                }
            }
            return lines;
        }
    }
}
