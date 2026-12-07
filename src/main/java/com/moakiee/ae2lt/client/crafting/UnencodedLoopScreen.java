package com.moakiee.ae2lt.client.crafting;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.network.PacketDistributor;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.StackWithBounds;
import appeng.client.gui.me.common.StackSizeRenderer;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Kind;
import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Node;
import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Role;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;

/**
 * Pannable, zoomable graph of a loop that blocks a crafting report, drawn in the style of ECO's
 * crafting graph: material cards, pattern steps, orthogonal edges and a highlighted loop region.
 */
final class UnencodedLoopScreen extends AESubScreen<CraftConfirmMenu, AE2LtCraftConfirmScreen> {
    private static final int CANVAS_LEFT = 9;
    private static final int CANVAS_TOP = 27;
    private static final int CANVAS_RIGHT = 212;
    private static final int CANVAS_BOTTOM = 187;
    private static final int LEGEND_HEIGHT = 10;
    private static final int SEED_LIST_LEFT = 225;
    private static final int SEED_LIST_TOP = 27;
    private static final int SEED_LIST_WIDTH = 83;
    private static final int SEED_LIST_ROWS = 7;
    private static final int SEED_ROW_HEIGHT = 23;
    private static final int SEED_CARD_HEIGHT = 22;
    private static final float MIN_ZOOM = 0.35f;
    private static final float MAX_ZOOM = 2.5f;
    private static final float FIT_MAX_ZOOM = 1.5f;
    private static final float FIT_MARGIN = 14;
    private static final double DRAG_THRESHOLD = 3;

    // Light palette built from the crafting report texture's slate greys and the mod's lightning blue.
    private static final int FRAME = 0xFF696D88;
    private static final int CANVAS = 0xFFF0F1F5;
    private static final int GRID = 0xFFD3D6E0;
    private static final int LEGEND_BAR = 0xFFE3E5EC;
    private static final int SHADOW = 0x22413F54;
    private static final int EDGE = 0xFF878FA5;
    private static final int TEXT = 0xFF413F54;
    private static final int MUTED = 0xFF696D88;
    private static final int ACCENT = 0xFF1864AB;
    private static final int SEED = 0xFFD9383A;
    private static final int EXTERNAL = 0xFF7B64C8;
    private static final int PRIMARY = 0xFF3C9A62;
    private static final int BYPRODUCT = 0xFFC48A1C;
    private static final int RETURN = 0xFF2B8FB3;
    private static final int LOOP_BLUE = 0xFF3D7CC9;
    private static final int STEP = 0xFF696D88;
    private static final int REGION_FILL = 0xFFE4ECF8;
    private static final int REGION_HEADER = 0xFFD2E0F4;
    private static final int REGION_BORDER = 0xFF9DBCE4;

    // ECO PatternUploadScreen-style row folding palette adapted to AE2LT slate tones.
    private static final int LIST_GROUP_BG = 0xFFC5C7D4;
    private static final int LIST_GROUP_TOP = 0xFFD8DAE6;
    private static final int LIST_GROUP_BOTTOM = 0xFFA7AAB9;
    private static final int LIST_CHILD_BG = 0xFFB6B8C7;
    private static final int LIST_CHILD_TOP = 0xFFC4C6D4;
    private static final int LIST_CHILD_BOTTOM = 0xFF9C9FB1;
    private static final int LIST_HOVER_BG = 0xFFD2E3F2;
    private static final int LIST_HOVER_EDGE = 0xFF6B94BF;
    private static final int LIST_TREE_LINE = 0xFF7D8198;
    private static final int LIST_CHEVRON = 0xFF53647C;
    private static final int STATUS_OK = 0xFF3C9A62;
    private static final int STATUS_REFILL = 0xFF3D7CC9;
    private static final int STATUS_PARTIAL = 0xFFC48A1C;
    private static final int STATUS_MISSING = 0xFFB03030;

    private final UnencodedLoopSync sync;
    private final UnencodedLoopSync.Entry entry;
    private final Button previousCandidate;
    private final Button nextCandidate;
    private final Scrollbar scrollbar;
    private final AETextField executionMultiplierField;
    private final AETextField storedMultiplierField;
    private final List<SeedTreeRow> seedTree = new ArrayList<>();
    private final Set<AEKey> expandedSeedGroups = new HashSet<>();
    private int candidate;
    private int executionSeedMultiplier = 1;
    private int storedTaskMultiplier = 1;
    private UnencodedLoopGraph graph;
    private float cameraX;
    private float cameraY;
    private float zoom = 1;
    private boolean pressedInCanvas;
    private boolean dragging;
    private double pressX;
    private double pressY;
    @Nullable private Node hovered;
    @Nullable private SeedTreeRow hoveredSeedRow;

    UnencodedLoopScreen(AE2LtCraftConfirmScreen parent, UnencodedLoopSync sync, UnencodedLoopSync.Entry entry) {
        super(parent, "/screens/ae2lt_unencoded_loop.json");
        this.sync = sync;
        this.entry = entry;
        imageWidth = 332;
        imageHeight = 217;
        scrollbar = widgets.addScrollBar("scrollbar", Scrollbar.SMALL);
        scrollbar.setCaptureMouseWheel(false);
        executionMultiplierField = widgets.addTextField("executionMultiplier");
        storedMultiplierField = widgets.addTextField("storedMultiplier");
        for (var field : List.of(executionMultiplierField, storedMultiplierField)) {
            field.setMaxLength(6);
            field.setFilter(UnencodedLoopScreen::isPositiveIntDraft);
        }
        executionMultiplierField.setValue("1");
        storedMultiplierField.setValue("1");
        executionMultiplierField.setResponder(value -> onMultiplierChanged(true, value));
        storedMultiplierField.setResponder(value -> onMultiplierChanged(false, value));
        executionMultiplierField.setTooltipMessage(List.of(
                Component.translatable("ae2lt.tianshu.closed_loop.execution_multiplier"),
                Component.translatable("ae2lt.tianshu.terminal.closed_loop.execution_seed_multiplier.tooltip")
                        .withStyle(ChatFormatting.GRAY)));
        storedMultiplierField.setTooltipMessage(List.of(
                Component.translatable("ae2lt.tianshu.closed_loop.stored_multiplier"),
                Component.translatable("ae2lt.tianshu.terminal.closed_loop.stored_task_multiplier.tooltip")
                        .withStyle(ChatFormatting.GRAY)));

        previousCandidate = widgets.addButton("previousCandidate", Component.literal("◀"),
                () -> selectCandidate(candidate - 1));
        nextCandidate = widgets.addButton("nextCandidate", Component.literal("▶"),
                () -> selectCandidate(candidate + 1));
        widgets.addButton("fit", Component.translatable("gui.ae2lt.unencoded_loop.fit"), this::fitView);
        widgets.addButton("back", Component.translatable("gui.back"), this::returnToParent);
        var encode = widgets.addButton("encode", Component.translatable("gui.ae2lt.unencoded_loop.encode"),
                this::encodeAndUpload);
        encode.setTooltip(Tooltip.create(Component.translatable("gui.ae2lt.unencoded_loop.encode.tooltip")));
        setTextContent(TEXT_ID_DIALOG_TITLE, Component.empty());
        selectCandidate(0);
    }

    private void onMultiplierChanged(boolean execution, String value) {
        if (value.isEmpty()) return;
        try {
            int parsed = Integer.parseInt(value);
            if (parsed < 1) return;
            if (execution) {
                if (executionSeedMultiplier == parsed) return;
                executionSeedMultiplier = parsed;
            } else {
                if (storedTaskMultiplier == parsed) return;
                storedTaskMultiplier = parsed;
            }
            rebuildSeedTree();
        } catch (NumberFormatException ignored) {
        }
    }

    private static boolean isPositiveIntDraft(String value) {
        if (value.isEmpty()) return true;
        try {
            return Integer.parseInt(value) >= 1;
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    @Override
    protected void init() {
        super.init();
        var title = Component.translatable("gui.ae2lt.unencoded_loop.title", entry.what().getDisplayName())
                .getString();
        setTextContent("loop_title", Component.literal(font.plainSubstrByWidth(title, 158)));
        scrollbar.setHeight(SEED_LIST_ROWS * SEED_ROW_HEIGHT - 1);
        updateScrollbarRange();
    }

    private void selectCandidate(int index) {
        candidate = Math.floorMod(index, entry.loops().size());
        boolean multiple = entry.loops().size() > 1;
        previousCandidate.active = multiple;
        nextCandidate.active = multiple;
        graph = UnencodedLoopGraph.build(entry.what(), entry.loops().get(candidate));
        hovered = null;
        hoveredSeedRow = null;
        rebuildSeedTree();
        // Candidate order matches the terminal's auto-fill, so the index is also the click count.
        setTextContent("candidate", Component.translatable("gui.ae2lt.unencoded_loop.candidate",
                candidate + 1, entry.candidateCount()));
        fitView();
    }

    private void updateScrollbarRange() {
        int maxScroll = Math.max(0, seedTree.size() - SEED_LIST_ROWS);
        int current = Math.min(scrollbar.getCurrentScroll(), maxScroll);
        scrollbar.setRange(0, maxScroll, 1);
        scrollbar.setCurrentScroll(current);
    }

    /** The server re-authors the candidate, uploads it to Tianshu and replans the report. */
    private void encodeAndUpload() {
        PacketDistributor.sendToServer(new EncodeUnencodedLoopPacket(
                menu.containerId, entry.what(), candidate, executionSeedMultiplier, storedTaskMultiplier));
        returnToParent();
    }

    private void fitView() {
        var bounds = graph.bounds;
        float width = CANVAS_RIGHT - CANVAS_LEFT - 2 * FIT_MARGIN;
        float height = CANVAS_BOTTOM - LEGEND_HEIGHT - CANVAS_TOP - 2 * FIT_MARGIN;
        zoom = clamp(Math.min(width / Math.max(1, bounds.width()), height / Math.max(1, bounds.height())),
                MIN_ZOOM, FIT_MAX_ZOOM);
        cameraX = (CANVAS_LEFT + CANVAS_RIGHT) / 2f - (bounds.left() + bounds.width() / 2) * zoom;
        cameraY = (CANVAS_TOP + CANVAS_BOTTOM - LEGEND_HEIGHT) / 2f - (bounds.top() + bounds.height() / 2) * zoom;
    }

    // ---- coordinates ------------------------------------------------------------------------

    private float worldX(double screenX) {
        return (float) ((screenX - leftPos - cameraX) / zoom);
    }

    private float worldY(double screenY) {
        return (float) ((screenY - topPos - cameraY) / zoom);
    }

    private boolean overCanvas(double screenX, double screenY) {
        double x = screenX - leftPos;
        double y = screenY - topPos;
        return x >= CANVAS_LEFT && x < CANVAS_RIGHT && y >= CANVAS_TOP && y < CANVAS_BOTTOM - LEGEND_HEIGHT;
    }

    private boolean overSeedList(double screenX, double screenY) {
        double x = screenX - leftPos;
        double y = screenY - topPos;
        return x >= SEED_LIST_LEFT && x < SEED_LIST_LEFT + SEED_LIST_WIDTH
                && y >= SEED_LIST_TOP && y < SEED_LIST_TOP + SEED_LIST_ROWS * SEED_ROW_HEIGHT - 1;
    }

    // ---- rendering --------------------------------------------------------------------------

    @Override
    public void drawBG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY,
            float partialTicks) {
        super.drawBG(graphics, offsetX, offsetY, mouseX, mouseY, partialTicks);
        hovered = overCanvas(mouseX, mouseY) && !dragging ? graph.nodeAt(worldX(mouseX), worldY(mouseY)) : null;
        int seedRowIndex = seedRowAt(mouseX, mouseY);
        hoveredSeedRow = seedRowIndex >= 0 ? seedTree.get(seedRowIndex) : null;

        int left = offsetX + CANVAS_LEFT;
        int top = offsetY + CANVAS_TOP;
        int right = offsetX + CANVAS_RIGHT;
        int bottom = offsetY + CANVAS_BOTTOM;
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, FRAME);
        graphics.fill(left, top, right, bottom, CANVAS);
        graphics.enableScissor(left, top, right, bottom);
        drawGrid(graphics, offsetX, offsetY);

        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(offsetX + cameraX, offsetY + cameraY, 0);
        pose.scale(zoom, zoom, 1);
        drawRegion(graphics);
        for (var node : graph.nodes) drawCard(graphics, node);
        for (var edge : graph.edges) {
            if (!touchesHovered(edge)) drawEdge(graphics, edge, edgeColor(edge), false);
        }
        for (var edge : graph.edges) {
            if (touchesHovered(edge)) drawEdge(graphics, edge, ACCENT, true);
        }
        graphics.flush();
        for (var node : graph.nodes) drawContent(graphics, node);
        int returns = 0;
        for (var edge : graph.edges) if (edge.back()) returns++;
        int returnIndex = 0;
        for (var edge : graph.edges) {
            if (edge.back()) {
                drawReturnLabel(graphics, edge, touchesHovered(edge) ? ACCENT : RETURN, returnIndex++, returns);
            }
        }
        graphics.flush();
        pose.popPose();

        graphics.fill(left, bottom - LEGEND_HEIGHT, right, bottom, LEGEND_BAR);
        graphics.fill(left, bottom - LEGEND_HEIGHT - 1, right, bottom - LEGEND_HEIGHT, GRID);
        drawLegend(graphics, left + 4, bottom - LEGEND_HEIGHT + 2);
        graphics.flush();
        graphics.disableScissor();

        drawMultiplierLabels(graphics, offsetX, offsetY);
        drawSeedList(graphics, offsetX, offsetY);
    }

    private void drawMultiplierLabels(GuiGraphics graphics, int offsetX, int offsetY) {
        float scale = 0.6f;
        String execLabel = Component.translatable("gui.ae2lt.unencoded_loop.seed.exec_mult.short").getString();
        String storedLabel = Component.translatable("gui.ae2lt.unencoded_loop.seed.stored_mult.short").getString();
        text(graphics, execLabel, offsetX + 223 - font.width(execLabel) * scale, offsetY + 11, TEXT, scale);
        text(graphics, storedLabel, offsetX + 286 - font.width(storedLabel) * scale, offsetY + 11, TEXT, scale);
        graphics.flush();
    }

    private void drawGrid(GuiGraphics graphics, int offsetX, int offsetY) {
        float step = 16 * zoom;
        while (step < 10) step *= 2;
        float originX = offsetX + cameraX;
        float originY = offsetY + cameraY;
        float left = offsetX + CANVAS_LEFT;
        float top = offsetY + CANVAS_TOP;
        float firstX = originX + (float) Math.floor((left - originX) / step) * step;
        float firstY = originY + (float) Math.floor((top - originY) / step) * step;
        for (float y = firstY; y < offsetY + CANVAS_BOTTOM - LEGEND_HEIGHT; y += step) {
            for (float x = firstX; x < offsetX + CANVAS_RIGHT; x += step) {
                quadFill(graphics, x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f, GRID);
            }
        }
    }

    private void drawRegion(GuiGraphics graphics) {
        var region = graph.loopRegion;
        float unit = lineWidth();
        float headerBottom = region.top() + 7;
        rounded(graphics, region.left(), region.top() + unit, region.right(), region.bottom() + unit, SHADOW, unit);
        rounded(graphics, region.left(), region.top(), region.right(), region.bottom(), REGION_BORDER, unit);
        rounded(graphics, region.left() + unit, region.top() + unit, region.right() - unit,
                region.bottom() - unit, REGION_FILL, unit);
        roundedTop(graphics, region.left() + unit, region.top() + unit, region.right() - unit, headerBottom,
                REGION_HEADER, unit);
        quadFill(graphics, region.left() + unit, headerBottom, region.right() - unit, headerBottom + unit,
                REGION_BORDER);
        String label = "↻ " + Component.translatable("gui.ae2lt.unencoded_loop.region").getString();
        text(graphics, label, region.left() + 3, region.top() + 1.8f, LOOP_BLUE, 0.55f);
    }

    /** Orthogonal edge with square joins and an arrowhead that stops at the target card's border. */
    private void drawEdge(GuiGraphics graphics, UnencodedLoopGraph.Edge edge, int color, boolean highlighted) {
        var route = graph.routes.get(edge);
        if (route == null || route.size() < 2) return;
        float width = lineWidth() * (highlighted ? 1.5f : 1);
        float half = width / 2;
        float arrowLength = Math.max(4.5f, width * 3);
        float arrowHalf = Math.max(2.5f, width * 1.8f);
        var points = new ArrayList<>(route);
        // Pull the line back so it ends inside the arrowhead instead of poking through its tip.
        var tip = points.getLast();
        var beforeTip = points.get(points.size() - 2);
        float lastLength = (float) Math.hypot(tip.x() - beforeTip.x(), tip.y() - beforeTip.y());
        float pull = Math.min(arrowLength - 0.5f, lastLength);
        float ux = lastLength == 0 ? 0 : (tip.x() - beforeTip.x()) / lastLength;
        float uy = lastLength == 0 ? 0 : (tip.y() - beforeTip.y()) / lastLength;
        points.set(points.size() - 1, new UnencodedLoopGraph.Point(tip.x() - ux * pull, tip.y() - uy * pull));

        if (edge.external()) {
            dashedPath(graphics, points, color, half);
        } else {
            for (int i = 1; i < points.size(); i++) {
                var a = points.get(i - 1);
                var b = points.get(i);
                // Joints extend by half the width so corners close squarely.
                segment(graphics, a.x(), a.y(), b.x(), b.y(), color, half, i > 1, i < points.size() - 1);
            }
        }
        float baseX = tip.x() - ux * arrowLength;
        float baseY = tip.y() - uy * arrowLength;
        triangle(graphics, tip.x(), tip.y(), baseX - uy * arrowHalf, baseY + ux * arrowHalf,
                baseX + uy * arrowHalf, baseY - ux * arrowHalf, color);
    }

    private void drawReturnLabel(GuiGraphics graphics, UnencodedLoopGraph.Edge edge, int color, int index,
            int count) {
        var route = graph.routes.get(edge);
        if (route == null || route.size() < 2) return;
        // The label sits on the long bottom lane of the return edge.
        UnencodedLoopGraph.Point a = route.get(0);
        UnencodedLoopGraph.Point b = route.get(1);
        float best = -1;
        for (int i = 1; i < route.size(); i++) {
            var p = route.get(i - 1);
            var q = route.get(i);
            float length = Math.abs(q.x() - p.x());
            if (Math.abs(q.y() - p.y()) < 0.01f && length > best) {
                best = length;
                a = p;
                b = q;
            }
        }
        String label = "↻ " + Component.translatable("gui.ae2lt.unencoded_loop.return_edge").getString();
        float scale = 0.5f;
        float width = font.width(label) * scale;
        // Several returns share the bottom lanes, so their labels are staggered along them.
        float fraction = (index + 1f) / (count + 1f);
        float x = Math.min(a.x(), b.x()) + Math.abs(b.x() - a.x()) * fraction - width / 2;
        float unit = lineWidth();
        rounded(graphics, x - 2.5f, a.y() - 3.5f, x + width + 2, a.y() + 3.5f, color, unit);
        rounded(graphics, x - 2.5f + unit, a.y() - 3.5f + unit, x + width + 2 - unit, a.y() + 3.5f - unit,
                0xFFFFFFFF, unit);
        text(graphics, label, x, a.y() - 2, color, scale);
    }

    private boolean touchesHovered(UnencodedLoopGraph.Edge edge) {
        if (hovered != null && (edge.from() == hovered.id || edge.to() == hovered.id)) return true;
        return matchesHoveredSeed(graph.nodes.get(edge.from())) || matchesHoveredSeed(graph.nodes.get(edge.to()));
    }

    private boolean matchesHoveredSeed(Node node) {
        if (hoveredSeedRow == null || node.key == null) return false;
        if (hoveredSeedRow.group()) {
            return node.key.dropSecondary().equals(hoveredSeedRow.groupKey());
        }
        var item = hoveredSeedRow.item();
        return item != null && (node.key.equals(item.what()) || node.key.dropSecondary().equals(item.groupKey()));
    }

    private int edgeColor(UnencodedLoopGraph.Edge edge) {
        if (edge.back()) return RETURN;
        if (edge.external()) return EXTERNAL;
        var target = graph.nodes.get(edge.to());
        return target.kind == Kind.MATERIAL && target.role != Role.INTERMEDIATE ? roleColor(target.role) : EDGE;
    }

    private void drawCard(GuiGraphics graphics, Node node) {
        float unit = lineWidth();
        int accent = roleColor(node.role);
        boolean active = node == hovered || matchesHoveredSeed(node);
        boolean neighbor = hovered != null && hovered != node && isNeighbor(hovered, node);
        int border = active || neighbor ? ACCENT : node.kind == Kind.PATTERN ? EDGE : accent;
        rounded(graphics, node.x, node.y + unit, node.right(), node.bottom() + unit, SHADOW, unit);
        rounded(graphics, node.x, node.y, node.right(), node.bottom(), border, unit);
        float inset = active ? 2 * unit : unit;
        rounded(graphics, node.x + inset, node.y + inset, node.right() - inset, node.bottom() - inset,
                roleFill(node.role), unit);
        if (node.kind == Kind.PATTERN) {
            roundedTop(graphics, node.x + inset, node.y + inset, node.right() - inset, node.y + 10,
                    LEGEND_BAR, unit);
            quadFill(graphics, node.x + inset, node.y + 10, node.right() - inset, node.y + 10 + unit, GRID);
        } else {
            // Role stripe on the left edge, like the reference cards.
            quadFill(graphics, node.x + inset, node.y + 2 * unit + inset, node.x + inset + 1.5f * unit,
                    node.bottom() - 2 * unit - inset, accent);
        }
    }

    private void drawContent(GuiGraphics graphics, Node node) {
        var pose = graphics.pose();
        if (node.kind == Kind.PATTERN) {
            centered(graphics, "#" + (node.member + 1), node.centerX(), node.y + 3, TEXT, 0.55f);
            centered(graphics, "⚒", node.centerX(), node.y + 12, STEP, 0.8f);
            if (node.amount > 1) {
                centered(graphics, "×" + node.amount, node.centerX(), node.bottom() - 5.5f, MUTED, 0.45f);
            }
            return;
        }
        if (node.key == null) return;
        float iconX = node.x + (node.size() - 16) / 2f;
        float iconY = node.y + (node.size() - 16) / 2f - 1;
        pose.pushPose();
        pose.translate(iconX, iconY, 0);
        AEKeyRendering.drawInGui(minecraft, graphics, 0, 0, node.key);
        if (node.amount > 0) {
            StackSizeRenderer.renderSizeLabel(graphics, font, 0, 0,
                    node.key.formatAmount(node.amount, AmountFormat.SLOT));
        }
        pose.popPose();
        if (node.feedsSeed) {
            pose.pushPose();
            pose.translate(0, 0, 250);
            text(graphics, "↻", node.right() - 5.5f, node.y + 1, RETURN, 0.6f);
            pose.popPose();
        }
    }

    private void drawLegend(GuiGraphics graphics, int x, int y) {
        Role[] roles = {Role.SEED, Role.EXTERNAL, Role.PRIMARY, Role.BYPRODUCT, Role.RETURN};
        float scale = 0.55f;
        float total = 0;
        for (var role : roles) {
            total += 10 + font.width(roleLabel(role).getString()) * scale;
        }
        float maxW = CANVAS_RIGHT - CANVAS_LEFT - 8;
        if (total > maxW && total > 0) {
            scale *= maxW / total;
        }
        float cursor = x;
        for (var role : roles) {
            String label = roleLabel(role).getString();
            quadFill(graphics, cursor, y + 0.5f, cursor + 5, y + 5.5f, roleColor(role));
            quadFill(graphics, cursor + 1, y + 1.5f, cursor + 4, y + 4.5f, roleFill(role));
            text(graphics, label, cursor + 7, y + 1, TEXT, scale);
            cursor += 9 + font.width(label) * scale;
        }
    }

    // ---- right seed tree list (ECO PatternUploadScreen folding style) -----------------------

    private enum SeedDetailKind {
        TIANSHU_STORAGE,
        NETWORK,
        VARIANT,
        MEMBER_STEP
    }

    private record SeedItem(
            SeedDetailKind detailKind,
            AEKey what,
            AEKey groupKey,
            long basePerCycle,
            long required,
            long tianshuStored,
            long networkAvailable,
            int tianshuIndex,
            boolean uploadTarget,
            boolean supportsSeeds,
            int memberIndex,
            long memberConsumed,
            List<Integer> consumers) {
        boolean readyInSeedStorage() {
            return supportsSeeds && tianshuStored >= required;
        }

        boolean refillableFromNetwork() {
            return supportsSeeds && tianshuStored < required && saturatingAdd(tianshuStored, networkAvailable) >= required;
        }

        long deficit() {
            long total = supportsSeeds ? saturatingAdd(tianshuStored, networkAvailable) : networkAvailable;
            return Math.max(0L, required - total);
        }
    }

    private record SeedGroupSummary(
            AEKey primaryKey,
            long required,
            long totalStored,
            long networkAvailable,
            int targetCount,
            int readyTargets,
            boolean anySupportsSeeds,
            List<Integer> consumers) {
        boolean readyInSeedStorage() {
            return anySupportsSeeds && totalStored >= required;
        }

        boolean refillableFromNetwork() {
            return anySupportsSeeds && totalStored < required && saturatingAdd(totalStored, networkAvailable) >= required;
        }

        long deficit() {
            long total = anySupportsSeeds ? saturatingAdd(totalStored, networkAvailable) : networkAvailable;
            return Math.max(0L, required - total);
        }
    }

    private record SeedTreeRow(
            AEKey groupKey,
            @Nullable SeedGroupSummary summary,
            @Nullable SeedItem item,
            @Nullable List<SeedItem> children,
            boolean child,
            boolean lastChild) {
        static SeedTreeRow group(AEKey groupKey, SeedGroupSummary summary, List<SeedItem> children) {
            return new SeedTreeRow(groupKey, summary, null, List.copyOf(children), false, false);
        }

        static SeedTreeRow child(AEKey groupKey, SeedItem item, boolean lastChild) {
            return new SeedTreeRow(groupKey, null, item, null, true, lastChild);
        }

        boolean group() {
            return children != null;
        }
    }

    private long effectiveRequired(long basePerCycle) {
        return saturatingMul(saturatingMul(Math.max(1L, basePerCycle), executionSeedMultiplier), storedTaskMultiplier);
    }

    private void rebuildSeedTree() {
        seedTree.clear();
        var loop = entry.loops().get(candidate);
        var byGroup = new LinkedHashMap<AEKey, List<GenericStack>>();
        for (var seedStack : loop.seeds()) {
            byGroup.computeIfAbsent(seedStack.what().dropSecondary(), ignored -> new ArrayList<>()).add(seedStack);
        }
        var targets = sync.tianshuTargets();
        for (var groupEntry : byGroup.entrySet()) {
            var baseKey = groupEntry.getKey();
            var groupSeeds = groupEntry.getValue();
            var children = new ArrayList<SeedItem>();
            long groupReq = 0L;
            long groupStored = 0L;
            long groupNet = 0L;
            int targetCount = 0;
            int readyTargets = 0;
            boolean anySupportsSeeds = false;
            var allConsumers = new TreeSet<Integer>();

            for (var seedStack : groupSeeds) {
                var key = seedStack.what();
                long required = effectiveRequired(seedStack.amount());
                groupReq = saturatingAdd(groupReq, required);
                var stock = sync.stockOf(key);
                long netAmt = stock != null ? stock.networkAmount() : 0L;
                groupNet = saturatingAdd(groupNet, netAmt);
                var consumers = findSeedConsumers(loop, key);
                allConsumers.addAll(consumers);

                if (targets.isEmpty()) {
                    targetCount++;
                    children.add(new SeedItem(
                            SeedDetailKind.TIANSHU_STORAGE, key, baseKey, seedStack.amount(), required,
                            0L, netAmt, -1, false, false, -1, 0L, consumers));
                } else {
                    for (int i = 0; i < targets.size(); i++) {
                        var target = targets.get(i);
                        long stored = stock != null && i < stock.tianshuStored().size()
                                ? stock.tianshuStored().get(i) : 0L;
                        groupStored = saturatingAdd(groupStored, stored);
                        targetCount++;
                        if (target.supportsSeeds()) {
                            anySupportsSeeds = true;
                            if (stored >= required) readyTargets++;
                        }
                        children.add(new SeedItem(
                                SeedDetailKind.TIANSHU_STORAGE, key, baseKey, seedStack.amount(), required,
                                stored, netAmt, i, target.uploadTarget(), target.supportsSeeds(),
                                -1, 0L, consumers));
                    }
                }

                long exactStored = stock != null ? stock.totalTianshuStored() : 0L;
                children.add(new SeedItem(
                        SeedDetailKind.NETWORK, key, baseKey, seedStack.amount(), required,
                        exactStored, netAmt, -1, false, anySupportsSeeds || !targets.isEmpty(),
                        -1, 0L, consumers));

                if (stock != null) {
                    for (var variant : stock.variants()) {
                        long vStored = 0L;
                        for (long v : variant.tianshuStored()) vStored = saturatingAdd(vStored, v);
                        boolean sSeeds = !targets.isEmpty()
                                && targets.stream().anyMatch(UnencodedLoopSync.TianshuTarget::supportsSeeds);
                        targetCount++;
                        if (sSeeds && vStored >= required) readyTargets++;
                        children.add(new SeedItem(
                                SeedDetailKind.VARIANT, variant.what(), baseKey, seedStack.amount(), required,
                                vStored, variant.networkAmount(), -1, false, sSeeds,
                                -1, 0L, consumers));
                    }
                }

                for (int memberIdx : consumers) {
                    long consumed = memberConsumedAmount(loop.members().get(memberIdx - 1), key);
                    children.add(new SeedItem(
                            SeedDetailKind.MEMBER_STEP, key, baseKey, seedStack.amount(), required,
                            exactStored, netAmt, -1, false, anySupportsSeeds,
                            memberIdx - 1, consumed, consumers));
                }
            }

            var summary = new SeedGroupSummary(
                    groupSeeds.getFirst().what(), groupReq, groupStored, groupNet,
                    targetCount, readyTargets, anySupportsSeeds, List.copyOf(allConsumers));
            seedTree.add(SeedTreeRow.group(baseKey, summary, children));
            if (expandedSeedGroups.contains(baseKey)) {
                for (int i = 0; i < children.size(); i++) {
                    seedTree.add(SeedTreeRow.child(baseKey, children.get(i), i == children.size() - 1));
                }
            }
        }
        updateScrollbarRange();
    }

    private static long memberConsumedAmount(UnencodedLoopSync.Member member, AEKey key) {
        long perCopy = 0L;
        for (var input : member.inputs()) {
            if (input.what().equals(key)) {
                perCopy = saturatingAdd(perCopy, input.amount());
            }
        }
        return saturatingMul(perCopy, Math.max(1L, member.copiesPerCycle()));
    }

    private static List<Integer> findSeedConsumers(UnencodedLoopSync.Loop loop, AEKey seedKey) {
        var result = new ArrayList<Integer>();
        var members = loop.members();
        for (int i = 0; i < members.size(); i++) {
            for (var input : members.get(i).inputs()) {
                if (input.what().equals(seedKey)) {
                    result.add(i + 1);
                    break;
                }
            }
        }
        return List.copyOf(result);
    }

    private static int slotTop(int slot) {
        return slot == 0 ? 29 : SEED_LIST_TOP + slot * SEED_ROW_HEIGHT;
    }

    private static int slotHeight(int slot) {
        return slot == 0 ? 20 : SEED_CARD_HEIGHT;
    }

    private int seedRowAt(double screenX, double screenY) {
        double x = screenX - leftPos;
        double y = screenY - topPos;
        if (x < SEED_LIST_LEFT || x >= SEED_LIST_LEFT + SEED_LIST_WIDTH) return -1;
        for (int slot = 0; slot < SEED_LIST_ROWS; slot++) {
            int top = slotTop(slot);
            int height = slotHeight(slot);
            if (y >= top && y < top + height) {
                int index = scrollbar.getCurrentScroll() + slot;
                return index >= 0 && index < seedTree.size() ? index : -1;
            }
        }
        return -1;
    }

    private void drawSeedList(GuiGraphics graphics, int offsetX, int offsetY) {
        int listX = offsetX + SEED_LIST_LEFT;
        int listTop = offsetY + SEED_LIST_TOP + 2;
        int listBottom = offsetY + SEED_LIST_TOP + SEED_LIST_ROWS * SEED_ROW_HEIGHT - 1;
        graphics.enableScissor(listX, listTop, listX + SEED_LIST_WIDTH, listBottom);

        if (seedTree.isEmpty()) {
            centered(graphics, Component.translatable("gui.ae2lt.unencoded_loop.seed.empty").getString(),
                    listX + SEED_LIST_WIDTH / 2f, listTop + 6, MUTED, 0.55f);
            graphics.flush();
            graphics.disableScissor();
            return;
        }

        int scroll = scrollbar.getCurrentScroll();
        // Pass 1: slate card fills with clean top/bottom bevels, tree guide lines, and status bars.
        for (int slot = 0; slot < SEED_LIST_ROWS; slot++) {
            int index = scroll + slot;
            if (index >= seedTree.size()) break;
            var row = seedTree.get(index);
            int y = offsetY + slotTop(slot);
            int w = SEED_LIST_WIDTH;
            int h = slotHeight(slot);
            boolean hover = row == hoveredSeedRow;
            int bg = hover ? LIST_HOVER_BG : row.child() ? LIST_CHILD_BG : LIST_GROUP_BG;
            int topEdge = hover ? LIST_HOVER_EDGE : row.child() ? LIST_CHILD_TOP : LIST_GROUP_TOP;
            int bottomEdge = hover ? LIST_HOVER_EDGE : row.child() ? LIST_CHILD_BOTTOM : LIST_GROUP_BOTTOM;
            quadFill(graphics, listX, y, listX + w, y + h, bg);
            quadFill(graphics, listX, y, listX + w, y + 1, topEdge);
            quadFill(graphics, listX, y + h - 1, listX + w, y + h, bottomEdge);
            if (row.child()) {
                int branchY = y + h / 2;
                int spineBottom = row.lastChild() ? branchY + 1 : y + h;
                quadFill(graphics, listX + 4, y, listX + 5, spineBottom, LIST_TREE_LINE);
                quadFill(graphics, listX + 4, branchY, listX + 9, branchY + 1, LIST_TREE_LINE);
                var item = row.item();
                if (item != null) {
                    quadFill(graphics, listX + 11, y + 3, listX + 13, y + h - 3, seedStatusColor(item));
                }
            }
        }
        graphics.flush();

        // Pass 2: icons and text labels.
        var pose = graphics.pose();
        for (int slot = 0; slot < SEED_LIST_ROWS; slot++) {
            int index = scroll + slot;
            if (index >= seedTree.size()) break;
            var row = seedTree.get(index);
            int y = offsetY + slotTop(slot);
            int h = slotHeight(slot);
            int iconY = y + (h - 16) / 2;
            int textTopY = y + (h <= 20 ? 2 : 3);
            int textBotY = y + (h <= 20 ? 11 : 13);
            if (row.group()) {
                boolean open = expandedSeedGroups.contains(row.groupKey());
                text(graphics, open ? "▼" : "▶", listX + 2, y + (h - 5) / 2f, LIST_CHEVRON, 0.6f);
                var summary = row.summary();
                pose.pushPose();
                pose.translate(listX + 9, iconY, 0);
                AEKeyRendering.drawInGui(minecraft, graphics, 0, 0, summary.primaryKey());
                pose.popPose();
                boolean showBadge = summary.targetCount() > 1;
                float textMaxW = showBadge ? 38f : 54f;
                String title = trimText(row.groupKey().getDisplayName().getString(), textMaxW, 0.55f);
                text(graphics, title, listX + 27, textTopY, TEXT, 0.55f);
                String sub = trimText(groupSummaryLine(summary), textMaxW, 0.55f);
                text(graphics, sub, listX + 27, textBotY, groupStatusTextColor(summary), 0.55f);
                if (showBadge) {
                    centered(graphics, "×" + summary.targetCount(), listX + 74, y + (h - 5) / 2f, TEXT, 0.6f);
                }
                continue;
            }
            var item = row.item();
            if (item == null) continue;
            pose.pushPose();
            pose.translate(listX + 14, iconY, 0);
            AEKeyRendering.drawInGui(minecraft, graphics, 0, 0, item.what());
            pose.popPose();
            int textX = listX + 32;
            int textW = listX + SEED_LIST_WIDTH - 2 - textX;
            String title = trimText(seedRowTitle(item), textW, 0.55f);
            text(graphics, title, textX, textTopY,
                    item.detailKind() == SeedDetailKind.VARIANT ? MUTED : TEXT, 0.55f);
            String sub = trimText(seedRowSubtitle(item), textW, 0.55f);
            text(graphics, sub, textX, textBotY, seedLineTextColor(item), 0.55f);
        }
        graphics.flush();
        graphics.disableScissor();
    }

    private String groupSummaryLine(SeedGroupSummary summary) {
        if (summary.targetCount() > 1) {
            return Component.translatable("gui.ae2lt.unencoded_loop.seed.group_sub",
                    summary.readyTargets(), summary.targetCount()).getString();
        }
        String req = summary.primaryKey().formatAmount(summary.required(), AmountFormat.SLOT);
        if (!summary.anySupportsSeeds()) {
            return Component.translatable("gui.ae2lt.unencoded_loop.seed.line.no_storage", req).getString();
        }
        if (summary.readyInSeedStorage()) {
            return Component.translatable("gui.ae2lt.unencoded_loop.seed.line.ready",
                    summary.primaryKey().formatAmount(summary.totalStored(), AmountFormat.SLOT), req).getString();
        }
        if (summary.refillableFromNetwork()) {
            return Component.translatable("gui.ae2lt.unencoded_loop.seed.line.refill",
                    req, summary.primaryKey().formatAmount(summary.networkAvailable(), AmountFormat.SLOT)).getString();
        }
        return Component.translatable("gui.ae2lt.unencoded_loop.seed.line.missing",
                req, summary.primaryKey().formatAmount(summary.deficit(), AmountFormat.SLOT)).getString();
    }

    private static int groupStatusTextColor(SeedGroupSummary summary) {
        if (!summary.anySupportsSeeds()) return STATUS_MISSING;
        if (summary.readyInSeedStorage()) return 0xFF287346;
        if (summary.refillableFromNetwork()) return ACCENT;
        return STATUS_MISSING;
    }

    private String seedRowTitle(SeedItem item) {
        return switch (item.detailKind()) {
            case TIANSHU_STORAGE -> {
                if (item.tianshuIndex() < 0) {
                    yield Component.translatable("gui.ae2lt.unencoded_loop.seed.no_storage_tip").getString();
                }
                String name = Component.translatable("gui.ae2lt.unencoded_loop.seed.tianshu",
                        item.tianshuIndex() + 1).getString();
                yield item.uploadTarget() && sync.tianshuTargets().size() > 1 ? "★ " + name : name;
            }
            case NETWORK -> Component.translatable("gui.ae2lt.unencoded_loop.seed.net_node").getString();
            case VARIANT -> Component.translatable("gui.ae2lt.unencoded_loop.seed.variant",
                    item.what().getDisplayName()).getString();
            case MEMBER_STEP -> Component.translatable("gui.ae2lt.unencoded_loop.seed.member_step",
                    item.memberIndex() + 1).getString();
        };
    }

    private String seedRowSubtitle(SeedItem item) {
        String req = item.what().formatAmount(item.required(), AmountFormat.SLOT);
        return switch (item.detailKind()) {
            case NETWORK -> Component.translatable("gui.ae2lt.unencoded_loop.seed.net_avail",
                    item.what().formatAmount(item.networkAvailable(), AmountFormat.SLOT)).getString();
            case MEMBER_STEP -> Component.translatable("gui.ae2lt.unencoded_loop.seed.member_use",
                    item.what().formatAmount(item.memberConsumed(), AmountFormat.SLOT)).getString();
            case TIANSHU_STORAGE, VARIANT -> {
                if (!item.supportsSeeds()) {
                    yield Component.translatable("gui.ae2lt.unencoded_loop.seed.line.no_storage", req).getString();
                }
                if (item.readyInSeedStorage()) {
                    yield Component.translatable("gui.ae2lt.unencoded_loop.seed.line.ready",
                            item.what().formatAmount(item.tianshuStored(), AmountFormat.SLOT), req).getString();
                }
                if (item.refillableFromNetwork()) {
                    yield Component.translatable("gui.ae2lt.unencoded_loop.seed.line.refill",
                            req, item.what().formatAmount(item.networkAvailable(), AmountFormat.SLOT)).getString();
                }
                yield Component.translatable("gui.ae2lt.unencoded_loop.seed.line.missing",
                        req, item.what().formatAmount(item.deficit(), AmountFormat.SLOT)).getString();
            }
        };
    }

    private static int seedStatusColor(SeedItem item) {
        return switch (item.detailKind()) {
            case NETWORK -> item.networkAvailable() >= item.required() ? STATUS_REFILL
                    : item.networkAvailable() > 0L ? STATUS_PARTIAL : STATUS_MISSING;
            case MEMBER_STEP -> LOOP_BLUE;
            case TIANSHU_STORAGE, VARIANT -> {
                if (!item.supportsSeeds()) yield STATUS_MISSING;
                if (item.readyInSeedStorage()) yield STATUS_OK;
                if (item.refillableFromNetwork()) yield STATUS_REFILL;
                long total = saturatingAdd(item.tianshuStored(), item.networkAvailable());
                yield total > 0L ? STATUS_PARTIAL : STATUS_MISSING;
            }
        };
    }

    private static int seedLineTextColor(SeedItem item) {
        return switch (item.detailKind()) {
            case NETWORK -> item.networkAvailable() >= item.required() ? ACCENT
                    : item.networkAvailable() > 0L ? MUTED : STATUS_MISSING;
            case MEMBER_STEP -> MUTED;
            case TIANSHU_STORAGE, VARIANT -> {
                if (!item.supportsSeeds()) yield STATUS_MISSING;
                if (item.readyInSeedStorage()) yield 0xFF287346;
                if (item.refillableFromNetwork()) yield ACCENT;
                yield STATUS_MISSING;
            }
        };
    }

    private String trimText(String value, float maxScreenPixels, float scale) {
        int maxFontWidth = Math.max(0, (int) (maxScreenPixels / scale));
        return font.plainSubstrByWidth(value, maxFontWidth);
    }

    private static long saturatingAdd(long a, long b) {
        try {
            return Math.addExact(Math.max(0L, a), Math.max(0L, b));
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    private static long saturatingMul(long a, long b) {
        try {
            return Math.multiplyExact(Math.max(0L, a), Math.max(0L, b));
        } catch (ArithmeticException overflow) {
            return Long.MAX_VALUE;
        }
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        if (hovered != null) {
            drawTooltipWithHeader(graphics, mouseX - leftPos, mouseY - topPos, tooltip(hovered));
        } else if (hoveredSeedRow != null) {
            drawTooltipWithHeader(graphics, mouseX - leftPos, mouseY - topPos, seedRowTooltip(hoveredSeedRow));
        }
    }

    // ---- tooltips ---------------------------------------------------------------------------

    private List<Component> tooltip(Node node) {
        if (node.kind == Kind.PATTERN) return patternTooltip(node);
        var lines = new ArrayList<Component>(AEKeyRendering.getTooltip(node.key));
        lines.add(Component.translatable("gui.ae2lt.unencoded_loop.role", roleLabel(node.role))
                .withStyle(ChatFormatting.GOLD));
        lines.add(Component.translatable("gui.ae2lt.unencoded_loop.amount",
                node.key.formatAmount(node.amount, AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
        if (node.net > 0) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.net",
                    node.key.formatAmount(node.net, AmountFormat.FULL)).withStyle(ChatFormatting.GREEN));
        }
        var producers = new TreeSet<Integer>();
        var consumers = new TreeSet<Integer>();
        for (var edge : graph.edges) {
            if (edge.to() == node.id && graph.nodes.get(edge.from()).kind == Kind.PATTERN) {
                producers.add(graph.nodes.get(edge.from()).member + 1);
            }
            if (edge.from() == node.id && graph.nodes.get(edge.to()).kind == Kind.PATTERN) {
                consumers.add(graph.nodes.get(edge.to()).member + 1);
            }
        }
        if (!producers.isEmpty()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.produced_by", memberList(producers))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (!consumers.isEmpty()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.consumed_by", memberList(consumers))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (node.role == Role.SEED) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed_hint").withStyle(ChatFormatting.AQUA));
        }
        if (node.feedsSeed) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.returns").withStyle(ChatFormatting.AQUA));
        }
        return lines;
    }

    private List<Component> patternTooltip(Node node) {
        var member = entry.loops().get(candidate).members().get(node.member);
        return List.of(
                Component.translatable("gui.ae2lt.unencoded_loop.member_title", node.member + 1,
                        member.copiesPerCycle()).withStyle(ChatFormatting.GOLD),
                Component.translatable("gui.ae2lt.unencoded_loop.member_inputs",
                        AE2LtCraftConfirmTableRenderer.joinStacks(member.inputs())).withStyle(ChatFormatting.GRAY),
                Component.translatable("gui.ae2lt.unencoded_loop.member_outputs",
                        AE2LtCraftConfirmTableRenderer.joinStacks(member.outputs())).withStyle(ChatFormatting.GRAY));
    }

    private static String memberList(TreeSet<Integer> indices) {
        var result = new StringBuilder();
        for (int index : indices) {
            if (!result.isEmpty()) result.append(", ");
            result.append('#').append(index);
        }
        return result.toString();
    }

    private boolean isNeighbor(Node a, Node b) {
        for (var edge : graph.edges) {
            if ((edge.from() == a.id && edge.to() == b.id) || (edge.from() == b.id && edge.to() == a.id)) return true;
        }
        return false;
    }

    private List<Component> seedRowTooltip(SeedTreeRow row) {
        if (row.group()) {
            var summary = row.summary();
            var lines = new ArrayList<Component>(AEKeyRendering.getTooltip(summary.primaryKey()));
            if (summary.targetCount() > 1) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.group_tip_count",
                        summary.targetCount(), summary.readyTargets()).withStyle(ChatFormatting.GOLD));
            }
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.required",
                    summary.primaryKey().formatAmount(summary.required(), AmountFormat.FULL))
                    .withStyle(ChatFormatting.GRAY));
            if (summary.anySupportsSeeds()) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.stored_total",
                        summary.primaryKey().formatAmount(summary.totalStored(), AmountFormat.FULL))
                        .withStyle(summary.readyInSeedStorage() ? ChatFormatting.GREEN : ChatFormatting.AQUA));
            } else {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.no_storage_tip")
                        .withStyle(ChatFormatting.RED));
            }
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.network",
                    summary.primaryKey().formatAmount(summary.networkAvailable(), AmountFormat.FULL))
                    .withStyle(ChatFormatting.GRAY));
            long deficit = summary.deficit();
            if (deficit > 0L) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.deficit",
                        summary.primaryKey().formatAmount(deficit, AmountFormat.FULL))
                        .withStyle(ChatFormatting.RED));
            } else if (!summary.readyInSeedStorage() && summary.refillableFromNetwork()) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.refill_tip")
                        .withStyle(ChatFormatting.AQUA));
            }
            if (!summary.consumers().isEmpty()) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.consumed_by",
                        memberList(new TreeSet<>(summary.consumers()))).withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.expand_tip")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return lines;
        }
        var item = row.item();
        if (item == null) return List.of();
        var lines = new ArrayList<Component>(AEKeyRendering.getTooltip(item.what()));
        if (item.tianshuIndex() >= 0 && item.tianshuIndex() < sync.tianshuTargets().size()) {
            var target = sync.tianshuTargets().get(item.tianshuIndex());
            var header = Component.translatable("gui.ae2lt.unencoded_loop.seed.tianshu_pos",
                    item.tianshuIndex() + 1, target.pos().getX(), target.pos().getY(), target.pos().getZ());
            if (item.uploadTarget()) {
                header = Component.literal("★ ").withStyle(ChatFormatting.GOLD).append(header);
            }
            lines.add(header.withStyle(ChatFormatting.YELLOW));
        } else if (item.detailKind() == SeedDetailKind.VARIANT) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.variant_hint")
                    .withStyle(ChatFormatting.LIGHT_PURPLE));
        } else if (item.detailKind() == SeedDetailKind.MEMBER_STEP) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.member_title",
                    item.memberIndex() + 1, entry.loops().get(candidate).members().get(item.memberIndex()).copiesPerCycle())
                    .withStyle(ChatFormatting.GOLD));
        }
        lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.required",
                item.what().formatAmount(item.required(), AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
        if (item.supportsSeeds()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.stored",
                    item.what().formatAmount(item.tianshuStored(), AmountFormat.FULL))
                    .withStyle(item.readyInSeedStorage() ? ChatFormatting.GREEN : ChatFormatting.AQUA));
        } else {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.no_storage_tip")
                    .withStyle(ChatFormatting.RED));
        }
        lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.network",
                item.what().formatAmount(item.networkAvailable(), AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
        long deficit = item.deficit();
        if (deficit > 0L) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.deficit",
                    item.what().formatAmount(deficit, AmountFormat.FULL)).withStyle(ChatFormatting.RED));
        } else if (!item.readyInSeedStorage() && item.refillableFromNetwork()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.refill_tip")
                    .withStyle(ChatFormatting.AQUA));
        }
        if (!item.consumers().isEmpty()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.consumed_by",
                    memberList(new TreeSet<>(item.consumers()))).withStyle(ChatFormatting.GRAY));
        }
        return lines;
    }

    // ---- input ------------------------------------------------------------------------------

    @Override
    public @Nullable StackWithBounds getStackUnderMouse(double mouseX, double mouseY) {
        // Lets JEI/EMI recipe and usage keys work on any material card or right-side seed entry.
        if (overCanvas(mouseX, mouseY)) {
            var node = graph.nodeAt(worldX(mouseX), worldY(mouseY));
            if (node != null && node.key != null) {
                int x = Math.round(leftPos + cameraX + node.x * zoom);
                int y = Math.round(topPos + cameraY + node.y * zoom);
                int size = Math.max(1, Math.round(node.size() * zoom));
                return new StackWithBounds(new GenericStack(node.key, 0), new Rect2i(x, y, size, size));
            }
        }
        int seedIndex = seedRowAt(mouseX, mouseY);
        if (seedIndex >= 0) {
            var row = seedTree.get(seedIndex);
            var key = row.group() ? row.summary().primaryKey() : row.item().what();
            int slot = seedIndex - scrollbar.getCurrentScroll();
            int y = topPos + slotTop(slot);
            int h = slotHeight(slot);
            int iconX = leftPos + SEED_LIST_LEFT + (row.group() ? 9 : 14);
            int iconY = y + (h - 16) / 2;
            return new StackWithBounds(new GenericStack(key, 0), new Rect2i(iconX, iconY, 16, 16));
        }
        return super.getStackUnderMouse(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (overCanvas(mouseX, mouseY)) {
                pressedInCanvas = true;
                dragging = false;
                pressX = mouseX;
                pressY = mouseY;
                return true;
            }
            int seedIndex = seedRowAt(mouseX, mouseY);
            if (seedIndex >= 0) {
                minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
                var row = seedTree.get(seedIndex);
                if (row.group()) {
                    if (!expandedSeedGroups.remove(row.groupKey())) {
                        expandedSeedGroups.add(row.groupKey());
                    }
                    rebuildSeedTree();
                } else if (row.item() != null) {
                    if (row.item().detailKind() == SeedDetailKind.MEMBER_STEP) {
                        focusPatternNode(row.item().memberIndex());
                    } else {
                        focusNodeByKey(row.item().what(), row.item().groupKey());
                    }
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void focusPatternNode(int memberIndex) {
        for (var node : graph.nodes) {
            if (node.kind == Kind.PATTERN && node.member == memberIndex) {
                cameraX = (CANVAS_LEFT + CANVAS_RIGHT) / 2f - node.centerX() * zoom;
                cameraY = (CANVAS_TOP + CANVAS_BOTTOM - LEGEND_HEIGHT) / 2f - node.centerY() * zoom;
                return;
            }
        }
    }

    private void focusNodeByKey(AEKey exactKey, AEKey groupKey) {
        Node target = null;
        for (var node : graph.nodes) {
            if (node.role == Role.SEED && exactKey.equals(node.key)) {
                target = node;
                break;
            }
        }
        if (target == null) {
            for (var node : graph.nodes) {
                if (node.key != null && groupKey.equals(node.key.dropSecondary())) {
                    target = node;
                    break;
                }
            }
        }
        if (target != null) {
            cameraX = (CANVAS_LEFT + CANVAS_RIGHT) / 2f - target.centerX() * zoom;
            cameraY = (CANVAS_TOP + CANVAS_BOTTOM - LEGEND_HEIGHT) / 2f - target.centerY() * zoom;
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
        if (pressedInCanvas && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            if (!dragging && Math.hypot(mouseX - pressX, mouseY - pressY) >= DRAG_THRESHOLD) dragging = true;
            if (dragging) {
                cameraX += (float) dragX;
                cameraY += (float) dragY;
            }
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (pressedInCanvas && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            pressedInCanvas = false;
            dragging = false;
            return true;
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double deltaX, double deltaY) {
        if (deltaY != 0) {
            if (overCanvas(mouseX, mouseY)) {
                float anchorX = worldX(mouseX);
                float anchorY = worldY(mouseY);
                zoom = clamp(zoom * (float) Math.pow(1.15, deltaY), MIN_ZOOM, MAX_ZOOM);
                // Keep the world point under the cursor fixed while zooming.
                cameraX = (float) (mouseX - leftPos - anchorX * zoom);
                cameraY = (float) (mouseY - topPos - anchorY * zoom);
                return true;
            }
            if (overSeedList(mouseX, mouseY)) {
                scrollbar.setCurrentScroll(scrollbar.getCurrentScroll() + (deltaY > 0 ? -1 : 1));
                return true;
            }
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
            if (executionMultiplierField.isFocused()) {
                executionMultiplierField.setFocused(false);
                return true;
            }
            if (storedMultiplierField.isFocused()) {
                storedMultiplierField.setFocused(false);
                return true;
            }
            returnToParent();
            return true;
        }
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public void onClose() {
        returnToParent();
    }

    // ---- drawing primitives -----------------------------------------------------------------

    /** World-space width that never drops below about one physical pixel. */
    private float lineWidth() {
        return Math.max(1, 0.75f / zoom);
    }

    private static int roleColor(Role role) {
        return switch (role) {
            case SEED -> SEED;
            case EXTERNAL -> EXTERNAL;
            case PRIMARY -> PRIMARY;
            case BYPRODUCT -> BYPRODUCT;
            case RETURN -> RETURN;
            case INTERMEDIATE -> MUTED;
            case PATTERN -> STEP;
        };
    }

    private static int roleFill(Role role) {
        return switch (role) {
            case SEED -> 0xFFFCE8E8;
            case EXTERNAL -> 0xFFEDE9FA;
            case PRIMARY -> 0xFFE2F3E9;
            case BYPRODUCT -> 0xFFF8EFDA;
            case RETURN -> 0xFFDFF2F4;
            case INTERMEDIATE -> 0xFFF4F5F8;
            case PATTERN -> 0xFFFAFAFC;
        };
    }

    private void text(GuiGraphics graphics, String value, float x, float y, int color, float scale) {
        var pose = graphics.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1);
        graphics.drawString(font, value, 0, 0, color, false);
        pose.popPose();
    }

    private void centered(GuiGraphics graphics, String value, float centerX, float y, int color, float scale) {
        text(graphics, value, centerX - font.width(value) * scale / 2, y, color, scale);
    }

    /** Axis-aligned segment; each end extends by half the width only where it joins another segment. */
    private static void segment(GuiGraphics graphics, float x1, float y1, float x2, float y2, int color,
            float half, boolean extendStart, boolean extendEnd) {
        float startCap = extendStart ? half : 0;
        float endCap = extendEnd ? half : 0;
        if (Math.abs(y2 - y1) < 0.001f) {
            float sign = Math.signum(x2 - x1);
            quadFill(graphics, x1 - sign * startCap, y1 - half, x2 + sign * endCap, y1 + half, color);
        } else {
            float sign = Math.signum(y2 - y1);
            quadFill(graphics, x1 - half, y1 - sign * startCap, x1 + half, y2 + sign * endCap, color);
        }
    }

    /** Dash pattern measured along the whole path, so dashes stay evenly spaced around corners. */
    private static void dashedPath(GuiGraphics graphics, List<UnencodedLoopGraph.Point> points, int color,
            float half) {
        float dash = 3;
        float gap = 2;
        float phase = 0;
        for (int i = 1; i < points.size(); i++) {
            var a = points.get(i - 1);
            var b = points.get(i);
            float length = (float) Math.hypot(b.x() - a.x(), b.y() - a.y());
            if (length < 0.001f) continue;
            float dx = (b.x() - a.x()) / length;
            float dy = (b.y() - a.y()) / length;
            float position = 0;
            while (position < length) {
                boolean on = phase < dash;
                float step = Math.min(length - position, on ? dash - phase : dash + gap - phase);
                if (on) {
                    segment(graphics, a.x() + dx * position, a.y() + dy * position, a.x() + dx * (position + step),
                            a.y() + dy * (position + step), color, half, position == 0 && i > 1,
                            position + step >= length && i < points.size() - 1);
                }
                position += step;
                phase = (phase + step) % (dash + gap);
            }
        }
    }

    /** Pixel-stepped rounded rectangle, matching ECO's card corners. */
    private static void rounded(GuiGraphics graphics, float left, float top, float right, float bottom, int color,
            float unit) {
        if (right <= left || bottom <= top) return;
        float u = Math.min(unit, Math.min(right - left, bottom - top) / 5);
        quadFill(graphics, left + 2 * u, top, right - 2 * u, top + u, color);
        quadFill(graphics, left + u, top + u, right - u, top + 2 * u, color);
        quadFill(graphics, left, top + 2 * u, right, bottom - 2 * u, color);
        quadFill(graphics, left + u, bottom - 2 * u, right - u, bottom - u, color);
        quadFill(graphics, left + 2 * u, bottom - u, right - 2 * u, bottom, color);
    }

    /** Rounded only at the top corners, for card and group headers. */
    private static void roundedTop(GuiGraphics graphics, float left, float top, float right, float bottom,
            int color, float unit) {
        if (right <= left || bottom <= top) return;
        float u = Math.min(unit, Math.min(right - left, bottom - top) / 3);
        quadFill(graphics, left + 2 * u, top, right - 2 * u, top + u, color);
        quadFill(graphics, left + u, top + u, right - u, top + 2 * u, color);
        quadFill(graphics, left, top + 2 * u, right, bottom, color);
    }

    private static void quadFill(GuiGraphics graphics, float x1, float y1, float x2, float y2, int color) {
        float left = Math.min(x1, x2);
        float right = Math.max(x1, x2);
        float top = Math.min(y1, y2);
        float bottom = Math.max(y1, y2);
        if (left == right || top == bottom) return;
        quad(graphics, right, bottom, right, top, left, top, left, bottom, color);
    }

    private static void triangle(GuiGraphics graphics, float ax, float ay, float bx, float by, float cx, float cy,
            int color) {
        // Keep the GUI quad winding regardless of the arrow's direction.
        if ((bx - ax) * (cy - ay) - (by - ay) * (cx - ax) > 0) quad(graphics, ax, ay, cx, cy, bx, by, bx, by, color);
        else quad(graphics, ax, ay, bx, by, cx, cy, cx, cy, color);
    }

    private static void quad(GuiGraphics graphics, float ax, float ay, float bx, float by, float cx, float cy,
            float dx, float dy, int color) {
        var matrix = graphics.pose().last().pose();
        var buffer = graphics.bufferSource().getBuffer(RenderType.gui());
        buffer.addVertex(matrix, ax, ay, 0).setColor(color);
        buffer.addVertex(matrix, bx, by, 0).setColor(color);
        buffer.addVertex(matrix, cx, cy, 0).setColor(color);
        buffer.addVertex(matrix, dx, dy, 0).setColor(color);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    static Component roleLabel(Role role) {
        return Component.translatable("gui.ae2lt.unencoded_loop.role." + role.name().toLowerCase(Locale.ROOT));
    }
}
