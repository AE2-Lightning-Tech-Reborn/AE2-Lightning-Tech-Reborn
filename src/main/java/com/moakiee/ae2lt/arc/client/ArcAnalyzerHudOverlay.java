package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.arc.engine.ArcAxis;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.LayeredDraw;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * First-person difference-oriented HUD rendered while holding the Arc Analyzer.
 * Shows bound/followed circuit status, surge window countdown, ray length/cold-gap deltas,
 * and blank preheat/axis-accumulation progress.
 */
public final class ArcAnalyzerHudOverlay implements LayeredDraw.Layer {
    public static final ArcAnalyzerHudOverlay INSTANCE = new ArcAnalyzerHudOverlay();

    private ArcAnalyzerHudOverlay() {
    }

    @Override
    public void render(GuiGraphics gui, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui) {
            return;
        }
        if (!ArcClientEvents.isHoldingAnalyzer(mc.player)) {
            return;
        }
        ArcAnalyzerSnapshotPacket snap = ArcClientState.getAnalyzerSnapshot(mc.level.getGameTime());
        if (snap == null || (snap.circuits().isEmpty() && snap.targetHint() == null)) {
            return;
        }

        Font font = mc.font;
        List<Line> lines = new ArrayList<>();

        lines.add(new Line(
                Component.translatable(snap.boundMode()
                        ? "hud.ae2lt.arc.analyzer.header_bound"
                        : "hud.ae2lt.arc.analyzer.header_auto", snap.circuits().size()),
                0xFF7DD3FC));

        for (ArcAnalyzerSnapshotPacket.CircuitSnapshot c : snap.circuits()) {
            int col = ArcClientState.circuitColor(c.colorIndex());
            Component badge;
            if (c.shorted()) {
                badge = Component.translatable("hud.ae2lt.arc.status.shorted");
                col = 0xFFF87171;
            } else if (c.partialUnloaded()) {
                badge = Component.translatable("hud.ae2lt.arc.status.unloaded");
                col = 0xFFFBBF24;
            } else if (c.surge()) {
                badge = Component.translatable("hud.ae2lt.arc.status.surge", c.age(), ArcConstants.SURGE_MAX_AGE);
            } else if (c.active()) {
                badge = Component.translatable("hud.ae2lt.arc.status.steady", c.age());
            } else {
                badge = Component.translatable("hud.ae2lt.arc.status." + c.status().name().toLowerCase(java.util.Locale.ROOT),
                        c.detailRequired(), c.detailLimit());
            }

            lines.add(new Line(
                    Component.translatable("hud.ae2lt.arc.analyzer.circuit_row",
                            c.dischargerPos().toShortString(), c.energy(), c.effMaxEnergy(), c.effMaxPower(), badge),
                    col));

            // Difference-oriented ray summary (up to 2 rays per circuit to keep HUD clean)
            int shown = 0;
            for (ArcAnalyzerSnapshotPacket.RaySnapshot r : c.rays()) {
                if (shown >= 2) break;
                shown++;
                if (r.valid()) {
                    Component deltaHint = formatRayDeltaHint(r, c.active());
                    lines.add(new Line(
                            Component.translatable("hud.ae2lt.arc.analyzer.ray_open",
                                    r.length(), r.resistance(), r.coldGap(), r.cost(), deltaHint),
                            0xFFE2E8F0));
                } else {
                    Component reason = Component.translatable("hud.ae2lt.arc.block_reason."
                            + r.blockReason().name().toLowerCase(java.util.Locale.ROOT));
                    lines.add(new Line(
                            Component.translatable("hud.ae2lt.arc.analyzer.ray_blocked", r.length(), reason),
                            0xFFFCA5A5));
                }
            }
        }

        ArcAnalyzerSnapshotPacket.TargetBlockHint hint = snap.targetHint();
        if (hint != null) {
            lines.add(new Line(Component.translatable("hud.ae2lt.arc.analyzer.target_header",
                    Component.translatable(hint.blockKey())), 0xFFCBD5E1));
            if (hint.targetHeat() > 0) {
                if (hint.heat() >= hint.targetHeat()) {
                    lines.add(new Line(Component.translatable("hud.ae2lt.arc.analyzer.target_excited",
                            hint.idleTicks(), hint.maxHold()), 0xFFFDE047));
                } else {
                    lines.add(new Line(Component.translatable("hud.ae2lt.arc.analyzer.target_preheat",
                            hint.heat(), hint.targetHeat()), 0xFFFDBA74));
                }
            }
            if (hint.requiredAxes() > 1) {
                String axesStr = hint.lockedAxesMask() == 0 ? "-" : ArcAxis.formatMask(hint.lockedAxesMask());
                lines.add(new Line(Component.translatable("hud.ae2lt.arc.analyzer.target_axes",
                        axesStr, ArcAxis.axisCount(hint.lockedAxesMask()), hint.requiredAxes()), 0xFF6EE7B7));
            }
            lines.add(new Line(Component.translatable("hud.ae2lt.arc.analyzer.target_req",
                    hint.minLength(),
                    hint.requireSurge() ? Component.translatable("hud.ae2lt.arc.req.surge") : Component.empty()),
                    0xFF94A3B8));
            if (!hint.lastFailureKey().isEmpty()) {
                lines.add(new Line(Component.translatable(hint.lastFailureKey(), hint.failureParamA(), hint.failureParamB()),
                        0xFFFCA5A5));
            }
        }

        int maxWidth = 120;
        for (Line line : lines) {
            int w = font.width(line.text);
            if (w > maxWidth) maxWidth = w;
        }
        int pad = 6;
        int boxW = maxWidth + pad * 2;
        int boxH = lines.size() * 11 + pad * 2 - 2;
        int x = gui.guiWidth() - boxW - 8;
        int y = 8;

        gui.fill(x, y, x + boxW, y + boxH, 0xCC0F172A);
        gui.renderOutline(x, y, boxW, boxH, 0xFF38BDF8);

        int ty = y + pad;
        for (Line line : lines) {
            gui.drawString(font, line.text, x + pad, ty, line.color, true);
            ty += 11;
        }
    }

    private static Component formatRayDeltaHint(ArcAnalyzerSnapshotPacket.RaySnapshot r, boolean circuitActive) {
        Component base;
        if (!circuitActive && r.coldGap() > ArcConstants.COLD_IGNITION_MAX_GAP) {
            base = Component.translatable("hud.ae2lt.arc.delta.cold_too_wide",
                    r.coldGap() - ArcConstants.COLD_IGNITION_MAX_GAP);
        } else if (r.length() < ArcConstants.LONG_ARC_MIN_LENGTH && r.length() >= ArcConstants.WARM_ARC_MAX_LENGTH + 1) {
            base = Component.translatable("hud.ae2lt.arc.delta.need_long",
                    ArcConstants.LONG_ARC_MIN_LENGTH - r.length());
        } else if (r.length() >= ArcConstants.LONG_ARC_MIN_LENGTH) {
            base = Component.translatable("hud.ae2lt.arc.delta.long_ok");
        } else if (r.length() >= ArcConstants.WARM_ARC_MIN_LENGTH && r.length() <= ArcConstants.WARM_ARC_MAX_LENGTH) {
            base = Component.translatable("hud.ae2lt.arc.delta.warm_ok");
        } else {
            base = Component.translatable("hud.ae2lt.arc.delta.short_gap");
        }
        if (r.priority() > 0) {
            return Component.translatable("hud.ae2lt.arc.delta.deflected", base);
        }
        return base;
    }

    private record Line(Component text, int color) {
    }
}
