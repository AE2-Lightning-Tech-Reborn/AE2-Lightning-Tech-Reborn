package com.moakiee.ae2lt.arc.client;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.arc.engine.ArcAxis;
import com.moakiee.ae2lt.arc.engine.ArcConstants;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.network.ArcAnalyzerSnapshotPacket;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraftforge.client.gui.overlay.ForgeGui;
import net.minecraftforge.client.gui.overlay.IGuiOverlay;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * First-person HUD rendered while holding the Arc Analyzer.
 * Uniform 12px line rhythm, compact default card, Shift-expanded diagnostics.
 */
public final class ArcAnalyzerHudOverlay implements IGuiOverlay {
    public static final ArcAnalyzerHudOverlay INSTANCE = new ArcAnalyzerHudOverlay();

    private static final ResourceLocation HUD_TEXTURE =
            new ResourceLocation(AE2LightningTech.MODID, "textures/guis/arc_hud_panel.png");
    private static final int TEX_SIZE = 64;
    private static final int CARD_SIZE = 24;
    private static final int SLICE = 6;

    private static final int DOT_CYAN = 0;
    private static final int DOT_SURGE = 1;
    private static final int DOT_AMBER = 3;
    private static final int DOT_RED = 4;

    // Uniform baseline grid: every text row renders at y + 1 with 12px stride (9px glyph + 3px gap)
    private static final int PAD_X = 8;
    private static final int PAD_Y = 7;
    private static final int LINE_H = 12;
    private static final int COMPACT_W = 176;
    private static final int DETAIL_W = 206;

    // Calm industrial palette
    private static final int COL_TITLE = 0xFFFFFFFF;
    private static final int COL_VALUE = 0xFFF0F0F0;
    private static final int COL_LABEL = 0xFFBBBBBB;
    private static final int COL_MUTED = 0xFF989898;
    private static final int COL_CYAN = 0xFF56CCF2;
    private static final int COL_SURGE = 0xFFD6F5FF;
    private static final int COL_GREEN = 0xFF4ADE80;
    private static final int COL_AMBER = 0xFFFBBF24;
    private static final int COL_RED = 0xFFF87171;
    private static final int COL_RULE_SUB = 0x508B8B8B;
    private static final int COL_BAR_TRACK = 0xFF203047;

    private ArcAnalyzerHudOverlay() {
    }

    @Override
    public void render(ForgeGui forgeGui, GuiGraphics gui, float partialTick, int screenWidth, int screenHeight) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui) {
            return;
        }
        if (!ArcClientEvents.isHoldingAnalyzer(mc.player)) {
            return;
        }
        ArcAnalyzerSnapshotPacket snap = ArcClientState.getAnalyzerSnapshot(mc.level.getGameTime());
        if (snap == null || (snap.circuits().isEmpty() && snap.targetHint() == null && snap.standHint() == null)) {
            return;
        }

        boolean details = isDetailExpanded(mc);
        int contentW = details ? DETAIL_W : COMPACT_W;
        Font font = mc.font;
        int colIndent = computeLabelIndent(font);
        List<Item> items = buildItems(snap, details, colIndent);

        int totalH = 0;
        for (Item item : items) {
            totalH += item.height(font, contentW);
        }
        int trailingTrim = !items.isEmpty() && items.get(items.size() - 1).hasTrailingLineGap() ? 3 : 0;

        int boxW = contentW + PAD_X * 2;
        int boxH = Math.max(24, totalH - trailingTrim) + PAD_Y * 2;
        int topMargin = computeTopMargin(mc);
        int bottomReserve = 28; // Clear hotbar (22px) + 6px gap
        float scale = Math.min(1F, Math.min(
                (gui.guiWidth() - 16F) / boxW,
                (gui.guiHeight() - topMargin - bottomReserve) / (float) boxH));
        scale = Math.max(0.5F, scale);

        gui.pose().pushPose();
        gui.pose().scale(scale, scale, 1F);
        int x = (int) ((gui.guiWidth() - 8) / scale) - boxW;
        int y = (int) (topMargin / scale);

        RenderSystem.enableBlend();
        drawNineSliceCard(gui, x, y, boxW, boxH);

        int innerX = x + PAD_X;
        int curY = y + PAD_Y;
        for (Item item : items) {
            int h = item.height(font, contentW);
            item.render(gui, font, innerX, curY, contentW);
            curY += h;
        }

        gui.pose().popPose();
        RenderSystem.disableBlend();
    }

    private static int computeLabelIndent(Font font) {
        int maxW = 0;
        String[] keys = {
                "hud.ae2lt.arc.analyzer.preheat_label",
                "hud.ae2lt.arc.analyzer.hold_short",
                "hud.ae2lt.arc.analyzer.axes_stepped",
                "hud.ae2lt.arc.analyzer.axes_beat",
                "hud.ae2lt.arc.analyzer.fired_short",
                "hud.ae2lt.arc.analyzer.breakdown_short",
                "hud.ae2lt.arc.analyzer.high_r_short",
                "hud.ae2lt.arc.analyzer.blocked_short"
        };
        for (String key : keys) {
            maxW = Math.max(maxW, font.width(Component.translatable(key)));
        }
        return Math.max(26, maxW + 8);
    }

    private static boolean isDetailExpanded(Minecraft mc) {
        return Screen.hasShiftDown()
                || mc.options.keyShift.isDown()
                || (mc.player != null && mc.player.isShiftKeyDown());
    }

    private static int computeTopMargin(Minecraft mc) {
        if (mc.player == null) return 8;
        boolean hasBeneficial = false;
        boolean hasHarmful = false;
        for (MobEffectInstance effect : mc.player.getActiveEffects()) {
            if (!effect.showIcon()) continue;
            if (effect.getEffect().isBeneficial()) hasBeneficial = true;
            else hasHarmful = true;
        }
        if (hasHarmful) return 60;
        if (hasBeneficial) return 34;
        return 8;
    }

    private static List<Item> buildItems(ArcAnalyzerSnapshotPacket snap, boolean details, int colIndent) {
        List<Item> items = new ArrayList<>();

        Component title = Component.translatable("hud.ae2lt.arc.analyzer.title");
        Component modeText = snap.boundMode()
                ? Component.translatable("hud.ae2lt.arc.analyzer.mode_bound", snap.circuits().size())
                : Component.translatable("hud.ae2lt.arc.analyzer.mode_auto");
        items.add(new HeaderRow(title, modeText, snap.boundMode() ? COL_CYAN : COL_LABEL));

        List<ArcAnalyzerSnapshotPacket.CircuitSnapshot> circuits = snap.circuits();
        if (!circuits.isEmpty()) {
            items.add(new DividerRow(true));
        }

        boolean multiColor = snap.boundMode() && circuits.size() > 1;
        for (int ci = 0; ci < circuits.size(); ci++) {
            if (ci > 0) {
                items.add(new DividerRow(false));
            }
            ArcAnalyzerSnapshotPacket.CircuitSnapshot c = circuits.get(ci);
            StatusVisual st = resolveCircuitStatus(c);

            int dot = multiColor ? -1 : st.dot;
            MutableComponent leftStatus = Component.empty();
            if (multiColor) {
                int circuitArgb = ArcClientState.circuitColor(c.colorIndex());
                leftStatus.append(Component.literal("#" + (c.colorIndex() + 1)).withStyle(style -> style.withColor(circuitArgb & 0xFFFFFF)))
                        .append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)));
            }
            leftStatus.append(st.label.copy().withStyle(style -> style.withColor(st.color & 0xFFFFFF)));

            MutableComponent energyRight = Component.literal(Integer.toString(c.energy())).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF))
                    .append(Component.literal("/" + c.effMaxEnergy()).withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)));
            float energyRatio = c.effMaxEnergy() > 0 ? net.minecraft.util.Mth.clamp((float) c.energy() / c.effMaxEnergy(), 0F, 1F) : 0F;
            int barFill = c.shorted() ? COL_RED
                    : c.surge() ? COL_SURGE
                    : (c.status() == ArcRouteSelector.CircuitStatus.INSUFFICIENT_ENERGY || energyRatio < 0.25F) ? COL_AMBER
                    : 0xFF38BDF8;
            items.add(new CircuitTopRow(dot, leftStatus, energyRight, energyRatio, barFill));

            if (details) {
                addCircuitDetails(items, c, colIndent);
            } else {
                addCircuitCompactRay(items, c);
            }
        }

        var stand = snap.standHint();
        if (stand != null) {
            items.add(new DividerRow(true));
            String status = stand.itemKey().isEmpty() ? "empty" : stand.finished() ? "finished"
                    : stand.hits().isEmpty() ? "waiting" : "active";
            items.add(new SplitRow(Component.translatable("hud.ae2lt.arc.stand.name").withStyle(style -> style.withColor(COL_CYAN & 0xFFFFFF)),
                    Component.translatable("hud.ae2lt.arc.stand." + status).withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF))));
            if (!stand.itemKey().isEmpty()) items.add(new WrappedTextRow(
                    Component.translatable(stand.itemKey()), COL_VALUE, colIndent));
            if (!stand.hits().isEmpty()) items.add(new WrappedTextRow(
                    Component.literal(stand.hits()), COL_AMBER, colIndent));
        }
        ArcAnalyzerSnapshotPacket.TargetBlockHint hint = snap.targetHint();
        if (hint != null) {
            items.add(new DividerRow(true));

            MutableComponent reqBadge = Component.literal(hint.ranges()).withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF));
            if (hint.requireSurge()) {
                reqBadge.append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                        .append(Component.translatable("hud.ae2lt.arc.analyzer.req_surge_short").withStyle(style -> style.withColor(COL_CYAN & 0xFFFFFF)));
            }
            items.add(new SplitRow(Component.translatable(hint.blockKey()).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)), reqBadge));

            items.add(new SplitRow(Component.literal(hint.state()).withStyle(style -> style.withColor(COL_CYAN & 0xFFFFFF)),
                    Component.literal(hint.selection()).withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF))));
            if (hint.requiredBeats() > 0) {
                items.add(new TargetGaugeRow(Component.translatable("hud.ae2lt.arc.match.progress"), colIndent,
                        net.minecraft.util.Mth.clamp((float) hint.consecutiveBeats() / hint.requiredBeats(), 0F, 1F), COL_AMBER,
                        Component.literal(hint.consecutiveBeats() + "/" + hint.requiredBeats()).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF))));
            }
            if (hint.maxHold() > 0) {
                int remaining = Math.max(0, hint.maxHold() - hint.idleTicks());
                items.add(new TargetGaugeRow(Component.translatable("hud.ae2lt.arc.analyzer.hold_short"), colIndent,
                        (float) remaining / hint.maxHold(), COL_CYAN,
                        Component.literal(remaining + "/" + hint.maxHold()).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF))));
            }
            if (hint.stepped()) items.add(new WrappedTextRow(Component.translatable("hud.ae2lt.arc.match.window",
                    hint.axisHold() - hint.axisAge(), hint.axisHold()), COL_LABEL, colIndent));
            if (!hint.missingItem().isEmpty()) items.add(new WrappedTextRow(
                    Component.translatable(hint.missingItem()).append(hint.stand() == null ? "" : " @ " + compactPos(hint.stand())),
                    COL_AMBER, colIndent));

            if (hint.requiredAxes() > 1) {
                int count = ArcAxis.axisCount(hint.axesMask());
                Component label = Component.translatable(hint.stepped()
                        ? "hud.ae2lt.arc.analyzer.axes_stepped"
                        : "hud.ae2lt.arc.analyzer.axes_beat");
                MutableComponent trailing = Component.literal(count + "/" + hint.requiredAxes())
                        .withStyle(style -> style.withColor((count >= hint.requiredAxes() ? COL_GREEN : COL_VALUE) & 0xFFFFFF));
                if (!hint.stepped() && hint.requiredAxes() == 3) {
                    int missing = ArcAxis.ALL_3D_MASK & ~hint.axesMask();
                    if (missing != 0) {
                        trailing.append(Component.literal(" ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                                .append(Component.translatable("hud.ae2lt.arc.analyzer.axes_missing",
                                        ArcAxis.formatMask(missing)).withStyle(style -> style.withColor(COL_AMBER & 0xFFFFFF)));
                    }
                }
                items.add(new AxesIndicatorRow(label, colIndent, hint.axesMask(), trailing));
            }

            if (!hint.lastFailureKey().isEmpty()) {
                items.add(new WrappedTextRow(
                        Component.translatable(hint.lastFailureKey()),
                        COL_RED, 0));
            }

            if (details && !hint.challengeStatus().isEmpty()) {
                boolean eligible = hint.challengeStatus().equals("eligible");
                items.add(new WrappedTextRow(
                        Component.translatable("hud.ae2lt.arc.challenge." + hint.challengeStatus(),
                                hint.challengeTick(), compactPos(hint.challengePosition())),
                        eligible ? COL_GREEN : COL_AMBER, 0));
            }
        }

        if (!details) {
            items.add(new FooterHintRow(Component.translatable("hud.ae2lt.arc.analyzer.shift_hint")));
        }

        return items;
    }

    private static void addCircuitCompactRay(List<Item> items, ArcAnalyzerSnapshotPacket.CircuitSnapshot c) {
        ArcAnalyzerSnapshotPacket.RaySnapshot primary = selectPrimaryRay(c.rays());
        if (primary == null) {
            return;
        }
        if (primary.valid()) {
            boolean coldBad = !c.active() && !primary.breakdown()
                    && primary.coldGap() > ArcConstants.COLD_IGNITION_MAX_GAP;
            MutableComponent metrics = formatMetrics(primary.length(), primary.resistance(), primary.coldGap(),
                    coldBad, 0);
            DeltaBadge delta = resolveRayDelta(primary, c.active());
            items.add(new SplitRow(metrics, delta.text.copy().withStyle(style -> style.withColor(delta.color & 0xFFFFFF))));
        } else {
            Component reason = Component.translatable("hud.ae2lt.arc.block_reason."
                    + primary.blockReason().name().toLowerCase(Locale.ROOT)).withStyle(style -> style.withColor(COL_RED & 0xFFFFFF));
            Component lenRight = primary.length() > 0
                    ? Component.translatable("hud.ae2lt.arc.analyzer.len_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF))
                            .append(Component.literal(" " + primary.length()).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)))
                    : Component.empty();
            items.add(new SplitRow(reason, lenRight));
        }
    }

    private static void addCircuitDetails(List<Item> items, ArcAnalyzerSnapshotPacket.CircuitSnapshot c, int colIndent) {
        MutableComponent metaLeft = Component.literal(c.dischargerPos().toShortString()).withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF));
        if (c.matrixCount() > 0) {
            metaLeft.append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                    .append(Component.translatable("hud.ae2lt.arc.analyzer.matrix_tag", c.matrixCount())
                            .withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)));
        }
        MutableComponent metaRight = Component.translatable("hud.ae2lt.arc.analyzer.peak_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF))
                .append(Component.literal(" " + c.effMaxPower() + "/t").withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)));
        items.add(new SplitRow(metaLeft, metaRight));

        if (c.hysteresisLatched()) {
            items.add(new WrappedTextRow(Component.translatable("hud.ae2lt.arc.latched"), COL_AMBER, 0));
        }

        int shown = 0;
        int totalRays = c.rays().size();
        for (ArcAnalyzerSnapshotPacket.RaySnapshot r : c.rays()) {
            if (shown >= 2) break;
            shown++;
            if (r.valid()) {
                boolean higherR = !r.fired() && c.active() && !c.rays().isEmpty()
                        && r.resistance() > c.rays().get(0).resistance();
                String stateKey = r.fired()
                        ? (r.breakdown() ? "hud.ae2lt.arc.analyzer.breakdown_short" : "hud.ae2lt.arc.analyzer.fired_short")
                        : higherR ? "hud.ae2lt.arc.analyzer.high_r_short"
                        : "hud.ae2lt.arc.analyzer.idle_short";
                int stateCol = r.fired() ? (r.breakdown() ? COL_SURGE : COL_CYAN)
                        : higherR ? COL_AMBER : COL_LABEL;

                boolean coldBad = !c.active() && !r.breakdown() && r.coldGap() > ArcConstants.COLD_IGNITION_MAX_GAP;
                int shownCost = r.fired() ? r.cost() : 0;
                MutableComponent metrics = formatMetrics(r.length(), r.resistance(), r.coldGap(), coldBad, shownCost);
                DeltaBadge delta = resolveRayDelta(r, c.active());
                items.add(new DetailRayRow(
                        Component.translatable(stateKey).withStyle(style -> style.withColor(stateCol & 0xFFFFFF)),
                        colIndent,
                        metrics,
                        delta.text.copy().withStyle(style -> style.withColor(delta.color & 0xFFFFFF))));
            } else {
                Component reason = Component.translatable("hud.ae2lt.arc.block_reason."
                        + r.blockReason().name().toLowerCase(Locale.ROOT)).withStyle(style -> style.withColor(COL_RED & 0xFFFFFF));
                MutableComponent loc = Component.translatable("hud.ae2lt.arc.analyzer.len_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF))
                        .append(Component.literal(Integer.toString(r.length())).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)))
                        .append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                        .append(Component.literal(compactPos(r.blockedAt())).withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)));
                var level = Minecraft.getInstance().level;
                if (level != null && level.isLoaded(r.blockedAt())) {
                    var block = level.getBlockState(r.blockedAt());
                    if (!block.isAir()) loc.append(" ").append(block.getBlock().getName());
                }
                items.add(new DetailBlockedRow(
                        Component.translatable("hud.ae2lt.arc.analyzer.blocked_short"), COL_RED,
                        colIndent, reason, loc));
            }

            if (!r.deflectorDirections().isEmpty()) {
                MutableComponent turn = Component.translatable("hud.ae2lt.arc.analyzer.turn_prefix").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF))
                        .append(Component.literal(" " + localizeDirections(r.deflectorDirections())).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)));
                items.add(new WrappedTextRow(turn, COL_VALUE, colIndent));
            }
        }

        if (totalRays > shown) {
            items.add(new WrappedTextRow(
                    Component.translatable("hud.ae2lt.arc.analyzer.more_rays", totalRays - shown),
                    COL_MUTED, colIndent));
        }
    }

    private static ArcAnalyzerSnapshotPacket.RaySnapshot selectPrimaryRay(
            List<ArcAnalyzerSnapshotPacket.RaySnapshot> rays
    ) {
        if (rays.isEmpty()) return null;
        for (ArcAnalyzerSnapshotPacket.RaySnapshot r : rays) {
            if (r.valid() && r.fired()) return r;
        }
        for (ArcAnalyzerSnapshotPacket.RaySnapshot r : rays) {
            if (r.valid()) return r;
        }
        return rays.get(0);
    }

    private static MutableComponent formatMetrics(int length, int resistance, int coldGap, boolean coldBad, int cost) {
        MutableComponent out = Component.empty()
                .append(Component.translatable("hud.ae2lt.arc.analyzer.len_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)))
                .append(Component.literal(Integer.toString(length)).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)))
                .append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                .append(Component.translatable("hud.ae2lt.arc.analyzer.res_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)))
                .append(Component.literal(Integer.toString(resistance)).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)))
                .append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                .append(Component.translatable("hud.ae2lt.arc.analyzer.cold_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)))
                .append(Component.literal(Integer.toString(coldGap)).withStyle(style -> style.withColor((coldBad ? COL_RED : COL_VALUE) & 0xFFFFFF)));
        if (cost > 0) {
            out.append(Component.literal(" · ").withStyle(style -> style.withColor(COL_MUTED & 0xFFFFFF)))
                    .append(Component.translatable("hud.ae2lt.arc.analyzer.cost_short").withStyle(style -> style.withColor(COL_LABEL & 0xFFFFFF)))
                    .append(Component.literal(Integer.toString(cost)).withStyle(style -> style.withColor(COL_VALUE & 0xFFFFFF)));
        }
        return out;
    }

    private static String compactPos(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private static String localizeDirections(String raw) {
        String[] segments = raw.trim().split("\\s+");
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < segments.length; i++) {
            if (i > 0) out.append(' ');
            String seg = segments[i];
            int arrow = seg.indexOf('→');
            if (arrow > 0 && arrow < seg.length() - 1) {
                out.append(dirShort(seg.substring(0, arrow)))
                        .append('→')
                        .append(dirShort(seg.substring(arrow + 1)));
            } else {
                out.append(seg);
            }
        }
        return out.toString();
    }

    private static String dirShort(String token) {
        String key = switch (token.toUpperCase(Locale.ROOT)) {
            case "E", "EAST" -> "gui.ae2lt.arc.face_short.east";
            case "W", "WEST" -> "gui.ae2lt.arc.face_short.west";
            case "N", "NORTH" -> "gui.ae2lt.arc.face_short.north";
            case "S", "SOUTH" -> "gui.ae2lt.arc.face_short.south";
            case "U", "UP" -> "gui.ae2lt.arc.face_short.up";
            case "D", "DOWN" -> "gui.ae2lt.arc.face_short.down";
            default -> null;
        };
        return key == null ? token : Component.translatable(key).getString();
    }

    private static StatusVisual resolveCircuitStatus(ArcAnalyzerSnapshotPacket.CircuitSnapshot c) {
        if (c.shorted()) {
            return new StatusVisual(Component.translatable("hud.ae2lt.arc.status.shorted"), COL_RED, DOT_RED);
        }
        if (c.status() == ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION) {
            return new StatusVisual(Component.translatable("hud.ae2lt.arc.status.foreign_obstruction"), COL_RED, DOT_RED);
        }
        if (c.partialUnloaded()) {
            return new StatusVisual(Component.translatable("hud.ae2lt.arc.status.unloaded"), COL_AMBER, DOT_AMBER);
        }
        if (c.surge()) {
            return new StatusVisual(
                    Component.translatable("hud.ae2lt.arc.status.surge", c.age(), ArcConstants.SURGE_MAX_AGE),
                    COL_SURGE, DOT_SURGE);
        }
        if (c.active()) {
            return new StatusVisual(
                    Component.translatable("hud.ae2lt.arc.status.steady", c.age()),
                    COL_CYAN, DOT_CYAN);
        }
        return new StatusVisual(
                Component.translatable("hud.ae2lt.arc.status." + c.status().name().toLowerCase(Locale.ROOT),
                        c.detailRequired(), c.detailLimit()),
                COL_AMBER, DOT_AMBER);
    }

    private static DeltaBadge resolveRayDelta(ArcAnalyzerSnapshotPacket.RaySnapshot r, boolean circuitActive) {
        if (!circuitActive && !r.breakdown() && r.coldGap() > ArcConstants.COLD_IGNITION_MAX_GAP) {
            return new DeltaBadge(Component.translatable("hud.ae2lt.arc.analyzer.delta_cold",
                    r.coldGap() - ArcConstants.COLD_IGNITION_MAX_GAP), COL_RED);
        }
        if (r.length() < ArcConstants.LONG_ARC_MIN_LENGTH && r.length() >= ArcConstants.WARM_ARC_MAX_LENGTH + 1) {
            return new DeltaBadge(Component.translatable("hud.ae2lt.arc.analyzer.delta_need_long",
                    ArcConstants.LONG_ARC_MIN_LENGTH - r.length()), COL_AMBER);
        }
        if (r.length() >= ArcConstants.LONG_ARC_MIN_LENGTH) {
            return new DeltaBadge(Component.translatable("hud.ae2lt.arc.analyzer.delta_long"), COL_GREEN);
        }
        if (r.length() >= ArcConstants.WARM_ARC_MIN_LENGTH && r.length() <= ArcConstants.WARM_ARC_MAX_LENGTH) {
            return new DeltaBadge(Component.translatable("hud.ae2lt.arc.analyzer.delta_warm"), COL_AMBER);
        }
        return new DeltaBadge(Component.translatable("hud.ae2lt.arc.analyzer.delta_short"), COL_LABEL);
    }

    private static void drawDot(GuiGraphics gui, int x, int y, int dotIndex) {
        if (dotIndex < 0) return;
        int dotU = 28 + dotIndex * 6;
        gui.blit(HUD_TEXTURE, x, y, dotU, 6, 5, 5, TEX_SIZE, TEX_SIZE);
    }

    private static void drawFlatBar(GuiGraphics gui, int x, int y, int w, int h, float ratio, int fillArgb) {
        gui.fill(x, y, x + w, y + h, COL_BAR_TRACK);
        int filled = Math.round(w * net.minecraft.util.Mth.clamp(ratio, 0F, 1F));
        if (filled > 0) {
            gui.fill(x, y, x + filled, y + h, fillArgb);
        }
    }

    private static void drawNineSliceCard(GuiGraphics gui, int x, int y, int w, int h) {
        int s = SLICE;
        int midTex = CARD_SIZE - s * 2;
        int midW = Math.max(0, w - s * 2);
        int midH = Math.max(0, h - s * 2);

        gui.blit(HUD_TEXTURE, x, y, 0, 0, s, s, TEX_SIZE, TEX_SIZE);
        gui.blit(HUD_TEXTURE, x + w - s, y, CARD_SIZE - s, 0, s, s, TEX_SIZE, TEX_SIZE);
        gui.blit(HUD_TEXTURE, x, y + h - s, 0, CARD_SIZE - s, s, s, TEX_SIZE, TEX_SIZE);
        gui.blit(HUD_TEXTURE, x + w - s, y + h - s, CARD_SIZE - s, CARD_SIZE - s, s, s, TEX_SIZE, TEX_SIZE);

        if (midW > 0) {
            gui.blit(HUD_TEXTURE, x + s, y, midW, s, s, 0, midTex, s, TEX_SIZE, TEX_SIZE);
            gui.blit(HUD_TEXTURE, x + s, y + h - s, midW, s, s, CARD_SIZE - s, midTex, s, TEX_SIZE, TEX_SIZE);
        }
        if (midH > 0) {
            gui.blit(HUD_TEXTURE, x, y + s, s, midH, 0, s, s, midTex, TEX_SIZE, TEX_SIZE);
            gui.blit(HUD_TEXTURE, x + w - s, y + s, s, midH, CARD_SIZE - s, s, s, midTex, TEX_SIZE, TEX_SIZE);
        }

        if (midW > 0 && midH > 0) {
            gui.blit(HUD_TEXTURE, x + s, y + s, midW, midH, s, s, midTex, midTex, TEX_SIZE, TEX_SIZE);
        }
    }

    private static void drawTruncated(GuiGraphics gui, Font font, Component text, int x, int y, int maxW, int color) {
        if (font.width(text) <= maxW) {
            gui.drawString(font, text, x, y, color, true);
            return;
        }
        String raw = text.getString();
        String clipped = font.plainSubstrByWidth(raw, Math.max(0, maxW - font.width("…"))) + "…";
        gui.drawString(font, clipped, x, y, color, true);
    }

    private record StatusVisual(Component label, int color, int dot) {}
    private record DeltaBadge(Component text, int color) {}

    private sealed interface Item {
        default int height(Font font, int contentW) { return LINE_H; }
        default boolean hasTrailingLineGap() { return true; }
        void render(GuiGraphics gui, Font font, int x, int y, int contentW);
    }

    private record HeaderRow(Component title, Component modeText, int modeColor) implements Item {
        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            gui.blit(HUD_TEXTURE, x, y, 28, 14, 10, 10, TEX_SIZE, TEX_SIZE);
            gui.drawString(font, title, x + 13, y + 1, COL_TITLE, true);
            int mw = font.width(modeText);
            gui.drawString(font, modeText, x + contentW - mw, y + 1, modeColor, true);
        }
    }

    /**
     * Symmetric divider: previous row already ends with 3px below its text shadow,
     * and the next row begins text at y + 1. Placing the rule at y + 2 leaves 5px above and 5px below.
     */
    private record DividerRow(boolean major) implements Item {
        @Override public int height(Font font, int contentW) { return major ? 8 : 7; }
        @Override public boolean hasTrailingLineGap() { return false; }

        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            if (major) {
                gui.blit(HUD_TEXTURE, x, y + 2, contentW, 2, 28, 0, 16, 2, TEX_SIZE, TEX_SIZE);
            } else {
                gui.fill(x, y + 2, x + contentW, y + 3, COL_RULE_SUB);
            }
        }
    }

    /**
     * Unified circuit header + 2px energy bar:
     * text at y+1..y+9, 2px gap, 2px visible bar at y+11..y+13, 3px bottom gap (+ next y+1 = 4px).
     */
    private record CircuitTopRow(int dot, Component left, Component right, float ratio, int fillColor) implements Item {
        @Override public int height(Font font, int contentW) { return 16; }

        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            int rw = font.width(right);
            int lx = x;
            if (dot >= 0) {
                drawDot(gui, lx, y + 3, dot);
                lx += 7;
            }
            int avail = Math.max(30, x + contentW - rw - lx - 6);
            drawTruncated(gui, font, left, lx, y + 1, avail, COL_VALUE);
            gui.drawString(font, right, x + contentW - rw, y + 1, COL_VALUE, true);
            drawFlatBar(gui, x, y + 11, contentW, 2, ratio, fillColor);
        }
    }

    private record SplitRow(Component left, Component right) implements Item {
        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            int rw = font.width(right);
            int avail = rw > 0 ? Math.max(30, contentW - rw - 6) : contentW;
            drawTruncated(gui, font, left, x, y + 1, avail, COL_VALUE);
            if (rw > 0) {
                gui.drawString(font, right, x + contentW - rw, y + 1, COL_VALUE, true);
            }
        }
    }

    private record DetailRayRow(Component state, int indent, Component metrics, Component delta) implements Item {
        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            drawTruncated(gui, font, state, x, y + 1, indent - 4, COL_VALUE);
            int dw = font.width(delta);
            int avail = Math.max(30, contentW - indent - dw - 6);
            drawTruncated(gui, font, metrics, x + indent, y + 1, avail, COL_VALUE);
            gui.drawString(font, delta, x + contentW - dw, y + 1, COL_VALUE, true);
        }
    }

    /**
     * Blocked ray detail row: keeps reason and location cleanly separated so coordinates
     * never leave a dangling dot or split awkwardly across wrapped lines.
     */
    private record DetailBlockedRow(Component key, int keyColor, int indent, Component reason, Component loc) implements Item {
        private boolean fitsSingleLine(Font font, int contentW) {
            int avail = Math.max(40, contentW - indent);
            return font.width(reason) + font.width(loc) + 8 <= avail;
        }

        @Override
        public int height(Font font, int contentW) {
            if (fitsSingleLine(font, contentW)) {
                return LINE_H;
            }
            int avail = Math.max(40, contentW - indent);
            int reasonLines = Math.max(1, font.split(reason, avail).size());
            return (reasonLines + 1) * LINE_H;
        }

        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            drawTruncated(gui, font, key, x, y + 1, indent - 4, keyColor);
            if (fitsSingleLine(font, contentW)) {
                gui.drawString(font, reason, x + indent, y + 1, COL_RED, true);
                int lw = font.width(loc);
                gui.drawString(font, loc, x + contentW - lw, y + 1, COL_LABEL, true);
                return;
            }
            int avail = Math.max(40, contentW - indent);
            int ty = y + 1;
            for (FormattedCharSequence line : font.split(reason, avail)) {
                gui.drawString(font, line, x + indent, ty, COL_RED, true);
                ty += LINE_H;
            }
            gui.drawString(font, loc, x + indent, ty, COL_LABEL, true);
        }
    }

    private record WrappedTextRow(Component text, int color, int indent) implements Item {
        @Override
        public int height(Font font, int contentW) {
            int avail = Math.max(40, contentW - indent);
            return Math.max(1, font.split(text, avail).size()) * LINE_H;
        }

        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            int avail = Math.max(40, contentW - indent);
            int ty = y + 1;
            for (FormattedCharSequence line : font.split(text, avail)) {
                gui.drawString(font, line, x + indent, ty, color, true);
                ty += LINE_H;
            }
        }
    }

    private record TargetGaugeRow(Component label, int indent, float ratio, int barColor, Component rightText) implements Item {
        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            gui.drawString(font, label, x, y + 1, COL_LABEL, true);
            int rw = font.width(rightText);
            int barW = Math.max(24, contentW - indent - rw - 8);
            drawFlatBar(gui, x + indent, y + 4, barW, 3, ratio, barColor);
            gui.drawString(font, rightText, x + contentW - rw, y + 1, COL_VALUE, true);
        }
    }

    private record AxesIndicatorRow(Component label, int indent, int axesMask, Component trailing) implements Item {
        private static final int CHIP_W = 13;
        private static final int CHIP_H = 10;
        private static final int CHIP_GAP = 2;

        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            gui.drawString(font, label, x, y + 1, COL_LABEL, true);
            int cx = x + indent;
            for (ArcAxis axis : ArcAxis.values()) {
                boolean lit = (axesMask & axis.bit()) != 0;
                int bg = lit ? 0x88065F46 : 0x550F172A;
                int border = lit ? 0xFF34D399 : 0x44475569;
                int ink = lit ? 0xFFECFDF5 : COL_MUTED;
                gui.fill(cx, y, cx + CHIP_W, y + CHIP_H, bg);
                gui.fill(cx, y, cx + CHIP_W, y + 1, border);
                gui.fill(cx, y + CHIP_H - 1, cx + CHIP_W, y + CHIP_H, border);
                gui.fill(cx, y + 1, cx + 1, y + CHIP_H - 1, border);
                gui.fill(cx + CHIP_W - 1, y + 1, cx + CHIP_W, y + CHIP_H - 1, border);
                String ch = axis.label();
                gui.drawString(font, ch, cx + (CHIP_W - font.width(ch) + 1) / 2, y + 2, ink, false);
                cx += CHIP_W + CHIP_GAP;
            }
            int tw = font.width(trailing);
            gui.drawString(font, trailing, x + contentW - tw, y + 1, COL_VALUE, true);
        }
    }

    private record FooterHintRow(Component hint) implements Item {
        @Override public int height(Font font, int contentW) { return 16; }
        @Override public boolean hasTrailingLineGap() { return false; }

        @Override
        public void render(GuiGraphics gui, Font font, int x, int y, int contentW) {
            gui.fill(x, y + 2, x + contentW, y + 3, COL_RULE_SUB);
            int hw = font.width(hint);
            gui.drawString(font, hint, x + contentW - hw, y + 7, COL_MUTED, false);
        }
    }
}
