package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.engine.ArcAxis;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.neoforged.neoforge.client.gui.GuiLayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * First-person telemetry HUD rendered while holding the Arc Analyzer.
 * Uses a dark translucent 9-slice texture atlas ({@code textures/guis/arc_hud_panel.png})
 * with high-contrast typography, status dots, and hairline section dividers.
 */
public final class ArcAnalyzerHudOverlay implements GuiLayer {
    public static final ArcAnalyzerHudOverlay INSTANCE = new ArcAnalyzerHudOverlay();

    private static final Identifier HUD_TEXTURE =
            Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, "textures/guis/arc_hud_panel.png");
    private static final int TEX_SIZE = 64;
    private static final int CARD_SIZE = 24;
    private static final int SLICE = 6;

    private static final int DOT_NONE = -1;
    private static final int DOT_CYAN = 0;
    private static final int DOT_SURGE = 1;
    private static final int DOT_GREEN = 2;
    private static final int DOT_AMBER = 3;
    private static final int DOT_RED = 4;

    private ArcAnalyzerHudOverlay() {
    }

    @Override
    public void render(GuiGraphicsExtractor gui, DeltaTracker deltaTracker) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.gui.screen() != null || mc.gui.hud.isHidden()) {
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
        List<Row> rows = new ArrayList<>();

        Component headerText = Component.translatable(snap.boundMode()
                ? "hud.ae2lt.arc.analyzer.header_bound"
                : "hud.ae2lt.arc.analyzer.header_auto", snap.circuits().size());
        rows.add(Row.header(headerText));

        if (!snap.circuits().isEmpty()) {
            rows.add(Row.divider());
        }

        for (ArcAnalyzerSnapshotPacket.CircuitSnapshot c : snap.circuits()) {
            int col;
            int dot;
            Component badge;
            if (c.shorted()) {
                badge = Component.translatable("hud.ae2lt.arc.status.shorted");
                col = 0xFFFCA5A5;
                dot = DOT_RED;
            } else if (c.status() == ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION) {
                badge = Component.translatable("hud.ae2lt.arc.status.foreign_obstruction");
                col = 0xFFFCA5A5;
                dot = DOT_RED;
            } else if (c.partialUnloaded()) {
                badge = Component.translatable("hud.ae2lt.arc.status.unloaded");
                col = 0xFFFDE68A;
                dot = DOT_AMBER;
            } else if (c.surge()) {
                badge = Component.translatable("hud.ae2lt.arc.status.surge", c.age(), ArcConstants.SURGE_MAX_AGE);
                col = 0xFFE0F7FF;
                dot = DOT_SURGE;
            } else if (c.active()) {
                badge = Component.translatable("hud.ae2lt.arc.status.steady", c.age());
                col = 0xFFBAE6FD;
                dot = DOT_CYAN;
            } else {
                badge = Component.translatable("hud.ae2lt.arc.status." + c.status().name().toLowerCase(Locale.ROOT),
                        c.detailRequired(), c.detailLimit());
                col = 0xFFFDE68A;
                dot = DOT_AMBER;
            }

            rows.add(Row.line(
                    Component.translatable("hud.ae2lt.arc.analyzer.circuit_row",
                            c.dischargerPos().toShortString(), c.energy(), c.effMaxEnergy(), c.effMaxPower(), badge),
                    col, dot));

            if (c.hysteresisLatched()) {
                rows.add(Row.line(Component.translatable("hud.ae2lt.arc.latched"), 0xFFFDE68A, DOT_AMBER));
            }
            int shown = 0;
            for (ArcAnalyzerSnapshotPacket.RaySnapshot r : c.rays()) {
                if (shown >= 2) break;
                shown++;
                if (!r.deflectorDirections().isEmpty()) {
                    rows.add(Row.line(Component.translatable("hud.ae2lt.arc.delta.deflected", r.deflectorDirections()),
                            0xFFBAE6FD, DOT_NONE));
                }
                if (r.valid()) {
                    Component deltaHint = formatRayDeltaHint(r, c.active());
                    rows.add(Row.line(
                            Component.translatable("hud.ae2lt.arc.analyzer.ray_open",
                                    Component.translatable(r.fired() ? "hud.ae2lt.arc.fired"
                                            : c.active() && r.resistance() > c.rays().getFirst().resistance()
                                                    ? "hud.ae2lt.arc.higher_resistance" : "hud.ae2lt.arc.unselected"),
                                    r.length(), r.resistance(), r.coldGap(), r.cost(), deltaHint),
                            0xFFE2E8F0, DOT_NONE));
                } else {
                    Component reason = Component.translatable("hud.ae2lt.arc.block_reason."
                            + r.blockReason().name().toLowerCase(Locale.ROOT));
                    rows.add(Row.line(
                            Component.translatable("hud.ae2lt.arc.analyzer.ray_blocked", r.length(), reason, r.blockedAt().toShortString()),
                            0xFFFCA5A5, DOT_NONE));
                }
            }
        }

        ArcAnalyzerSnapshotPacket.TargetBlockHint hint = snap.targetHint();
        if (hint != null) {
            rows.add(Row.divider());
            rows.add(Row.line(Component.translatable("hud.ae2lt.arc.analyzer.target_header",
                    Component.translatable(hint.blockKey())), 0xFFF8FAFC, DOT_GREEN));
            if (hint.targetHeat() > 0) {
                if (hint.heat() >= hint.targetHeat()) {
                    rows.add(Row.line(Component.translatable("hud.ae2lt.arc.analyzer.target_excited",
                            hint.idleTicks(), hint.maxHold()), 0xFFFDE047, DOT_NONE));
                } else {
                    rows.add(Row.line(Component.translatable("hud.ae2lt.arc.analyzer.target_preheat",
                            hint.heat(), hint.targetHeat()), 0xFFFDBA74, DOT_NONE));
                }
            }
            if (hint.requiredAxes() > 1) {
                String axes = hint.axesMask() == 0 ? "–" : ArcAxis.formatMask(hint.axesMask());
                Component axisRow;
                if (hint.stepped()) {
                    axisRow = Component.translatable("hud.ae2lt.arc.analyzer.target_axes",
                            axes, ArcAxis.axisCount(hint.axesMask()), hint.requiredAxes());
                } else if (hint.requiredAxes() == 3) {
                    int missing = ArcAxis.ALL_3D_MASK & ~hint.axesMask();
                    axisRow = Component.translatable("hud.ae2lt.arc.analyzer.tick_axes", axes,
                            missing == 0 ? "–" : ArcAxis.formatMask(missing));
                } else {
                    axisRow = Component.translatable("hud.ae2lt.arc.analyzer.tick_count",
                            axes, ArcAxis.axisCount(hint.axesMask()), hint.requiredAxes());
                }
                rows.add(Row.line(axisRow, 0xFF6EE7B7, DOT_NONE));
            }
            rows.add(Row.line(Component.translatable("hud.ae2lt.arc.analyzer.target_req",
                    hint.minLength(),
                    hint.requireSurge() ? Component.translatable("hud.ae2lt.arc.req.surge") : Component.empty()),
                    0xFFCBD5E1, DOT_NONE));
            if (!hint.lastFailureKey().isEmpty()
                    && !(hint.requiredAxes() == 3 && hint.lastFailureKey().endsWith(".missing_orthogonal_axis"))) {
                rows.add(Row.line(Component.literal("  ").append(
                                Component.translatable(hint.lastFailureKey(), hint.failureParamA(), hint.failureParamB())),
                        0xFFFCA5A5, DOT_NONE));
            }
            if (!hint.challengeStatus().isEmpty()) {
                boolean eligible = hint.challengeStatus().equals("eligible");
                rows.add(Row.line(Component.translatable("hud.ae2lt.arc.challenge." + hint.challengeStatus(),
                                hint.challengeTick(), hint.challengePosition().toShortString()),
                        eligible ? 0xFF6EE7B7 : 0xFFFDE68A, eligible ? DOT_GREEN : DOT_AMBER));
            }
        }

        int padX = 8;
        int padY = 6;
        int maxWidth = 124;
        int contentH = 0;
        for (Row row : rows) {
            if (row.kind == RowKind.DIVIDER) {
                contentH += 5;
            } else {
                int prefixW = row.kind == RowKind.HEADER ? 13 : (row.dotIndex >= 0 ? 8 : 0);
                int w = prefixW + font.width(row.text);
                if (w > maxWidth) maxWidth = w;
                contentH += 11;
            }
        }

        int boxW = maxWidth + padX * 2;
        int boxH = contentH + padY * 2 - 2;
        float scale = Math.min(1F, Math.min((mc.getWindow().getGuiScaledWidth() - 16F) / boxW, (mc.getWindow().getGuiScaledHeight() - 16F) / boxH));
        gui.pose().pushMatrix();
        gui.pose().scale(scale, scale);
        int x = (int) ((mc.getWindow().getGuiScaledWidth() - 8) / scale) - boxW;
        int y = 8;

        drawNineSliceCard(gui, x, y, boxW, boxH);

        int ty = y + padY;
        for (Row row : rows) {
            if (row.kind == RowKind.DIVIDER) {
                gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE,
                        x + padX, ty + 1, 28, 0, boxW - padX * 2, 2, 16, 2, TEX_SIZE, TEX_SIZE);
                ty += 5;
            } else if (row.kind == RowKind.HEADER) {
                gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE,
                        x + padX, ty - 1, 28, 14, 10, 10, TEX_SIZE, TEX_SIZE);
                gui.text(font, row.text, x + padX + 13, ty, row.color, true);
                ty += 11;
            } else {
                int textX = x + padX;
                if (row.dotIndex >= 0) {
                    int dotU = 28 + row.dotIndex * 6;
                    gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE,
                            textX, ty + 2, dotU, 6, 5, 5, TEX_SIZE, TEX_SIZE);
                    textX += 8;
                }
                gui.text(font, row.text, textX, ty, row.color, true);
                ty += 11;
            }
        }
        gui.pose().popMatrix();
    }

    private static void drawNineSliceCard(GuiGraphicsExtractor gui, int x, int y, int w, int h) {
        int s = SLICE;
        int midTex = CARD_SIZE - s * 2;
        int midW = Math.max(0, w - s * 2);
        int midH = Math.max(0, h - s * 2);

        gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x, y, 0, 0, s, s, TEX_SIZE, TEX_SIZE);
        gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x + w - s, y, CARD_SIZE - s, 0, s, s, TEX_SIZE, TEX_SIZE);
        gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x, y + h - s, 0, CARD_SIZE - s, s, s, TEX_SIZE, TEX_SIZE);
        gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x + w - s, y + h - s, CARD_SIZE - s, CARD_SIZE - s, s, s, TEX_SIZE, TEX_SIZE);

        if (midW > 0) {
            gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x + s, y, s, 0, midW, s, midTex, s, TEX_SIZE, TEX_SIZE);
            gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x + s, y + h - s, s, CARD_SIZE - s, midW, s, midTex, s, TEX_SIZE, TEX_SIZE);
        }
        if (midH > 0) {
            gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x, y + s, 0, s, s, midH, s, midTex, TEX_SIZE, TEX_SIZE);
            gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x + w - s, y + s, CARD_SIZE - s, s, s, midH, s, midTex, TEX_SIZE, TEX_SIZE);
        }

        if (midW > 0 && midH > 0) {
            gui.blit(RenderPipelines.GUI_TEXTURED, HUD_TEXTURE, x + s, y + s, s, s, midW, midH, midTex, midTex, TEX_SIZE, TEX_SIZE);
        }
    }

    private static Component formatRayDeltaHint(ArcAnalyzerSnapshotPacket.RaySnapshot r, boolean circuitActive) {
        if (!circuitActive && !r.breakdown() && r.coldGap() > ArcConstants.COLD_IGNITION_MAX_GAP) {
            return Component.translatable("hud.ae2lt.arc.delta.cold_too_wide",
                    r.coldGap() - ArcConstants.COLD_IGNITION_MAX_GAP);
        } else if (r.length() < ArcConstants.LONG_ARC_MIN_LENGTH && r.length() >= ArcConstants.WARM_ARC_MAX_LENGTH + 1) {
            return Component.translatable("hud.ae2lt.arc.delta.need_long",
                    ArcConstants.LONG_ARC_MIN_LENGTH - r.length());
        } else if (r.length() >= ArcConstants.LONG_ARC_MIN_LENGTH) {
            return Component.translatable("hud.ae2lt.arc.delta.long_ok");
        } else if (r.length() >= ArcConstants.WARM_ARC_MIN_LENGTH && r.length() <= ArcConstants.WARM_ARC_MAX_LENGTH) {
            return Component.translatable("hud.ae2lt.arc.delta.warm_ok");
        } else {
            return Component.translatable("hud.ae2lt.arc.delta.short_gap");
        }
    }

    private enum RowKind { HEADER, LINE, DIVIDER }

    private record Row(RowKind kind, Component text, int color, int dotIndex) {
        static Row header(Component text) {
            return new Row(RowKind.HEADER, text, 0xFFE6F4FF, DOT_NONE);
        }

        static Row line(Component text, int color, int dotIndex) {
            return new Row(RowKind.LINE, text, color, dotIndex);
        }

        static Row divider() {
            return new Row(RowKind.DIVIDER, Component.empty(), 0, DOT_NONE);
        }
    }
}
