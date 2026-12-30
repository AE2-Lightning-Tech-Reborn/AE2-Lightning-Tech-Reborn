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
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FastColor;
import net.neoforged.neoforge.network.PacketDistributor;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.StackWithBounds;
import appeng.client.gui.me.common.StackSizeRenderer;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.widgets.Scrollbar;
import appeng.menu.me.crafting.CraftConfirmMenu;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibAeSubScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Kind;
import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Node;
import com.moakiee.ae2lt.client.crafting.UnencodedLoopGraph.Role;
import com.moakiee.ae2lt.crafting.report.UnencodedLoopSync;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket;
import com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket.Action;

/**
 * Pannable, zoomable graph of a loop that blocks a crafting report, drawn in the style of ECO's
 * crafting graph: material cards, pattern steps, orthogonal edges and a highlighted loop region.
 */
final class UnencodedLoopScreen extends LdlibAeSubScreen<CraftConfirmMenu, AE2LtCraftConfirmScreen> {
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
    private static final int GRID = 0xFFD3D6E0;
    private static final int LEGEND_BAR = 0xFFE3E5EC;
    private static final int SHADOW = 0x22413F54;
    private static final int EDGE = 0xFF878FA5;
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
    private static final int LIST_TREE_LINE = 0xFF7D8198;
    private static final int STATUS_OK = 0xFF3C9A62;
    private static final int STATUS_REFILL = 0xFF3D7CC9;
    private static final int STATUS_PARTIAL = 0xFFC48A1C;
    private static final int STATUS_MISSING = 0xFFB03030;

    private final UnencodedLoopSync sync;
    private final UnencodedLoopSync.Entry entry;
    private Button previousCandidate;
    private Button nextCandidate;
    private LdlibIntegerRows scrollbar;
    private TextField executionMultiplierField;
    private TextField storedMultiplierField;
    private String executionDraft = "1";
    private String storedDraft = "1";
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
        setTextContent(TEXT_ID_DIALOG_TITLE, Component.empty());
        selectCandidate(0);
    }

    private void onMultiplierChanged(boolean execution, String value) {
        if (execution) executionDraft = value;
        else storedDraft = value;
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
        int savedScroll = scrollbar == null ? 0 : scrollbar.getCurrentScroll();
        super.init();
        var title = Component.translatable("gui.ae2lt.unencoded_loop.title", entry.what().getDisplayName())
                .getString();
        setTextContent("loop_title", Component.literal(font.plainSubstrByWidth(title, 158)));

        var screen = new Rect2i(0, 0, imageWidth, imageHeight);
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);

        int scrollHeight = SEED_LIST_ROWS * SEED_ROW_HEIGHT - 1;
        scrollbar = new LdlibIntegerRows(Scrollbar.SMALL, scrollHeight, 1);
        var scrollPos = style.getWidget("scrollbar").resolve(screen);
        root.addChild(LdlibScreens.at(scrollbar, scrollPos.getX(), scrollPos.getY(), 8, scrollHeight));

        executionMultiplierField = addMultiplierField(root, screen, "executionMultiplier", executionDraft, true,
                List.of(Component.translatable("ae2lt.tianshu.closed_loop.execution_multiplier"),
                        Component.translatable("ae2lt.tianshu.terminal.closed_loop.execution_seed_multiplier.tooltip")
                                .withStyle(ChatFormatting.GRAY)));
        storedMultiplierField = addMultiplierField(root, screen, "storedMultiplier", storedDraft, false,
                List.of(Component.translatable("ae2lt.tianshu.closed_loop.stored_multiplier"),
                        Component.translatable("ae2lt.tianshu.terminal.closed_loop.stored_task_multiplier.tooltip")
                                .withStyle(ChatFormatting.GRAY)));

        previousCandidate = addStyledButton(root, screen, "previousCandidate",
                Component.literal("◀"), () -> selectCandidate(candidate - 1), null);
        nextCandidate = addStyledButton(root, screen, "nextCandidate",
                Component.literal("▶"), () -> selectCandidate(candidate + 1), null);
        boolean multiple = entry.loops().size() > 1;
        previousCandidate.setActive(multiple);
        nextCandidate.setActive(multiple);

        addStyledButton(root, screen, "fit", Component.translatable("gui.ae2lt.unencoded_loop.fit"),
                this::fitView, null);
        addStyledButton(root, screen, "back", Component.translatable("gui.back"),
                this::returnToParent, null);
        addEncodeButton(root, screen, "give", Action.GIVE);
        addEncodeButton(root, screen, "encode", Action.UPLOAD);
        addEncodeButton(root, screen, "refill", Action.UPLOAD_AND_REFILL);

        mountUi(root);
        updateScrollbarRange();
        scrollbar.setCurrentScroll(Math.min(savedScroll, Math.max(0, seedTree.size() - SEED_LIST_ROWS)));
    }

    private TextField addMultiplierField(UIElement root, Rect2i screen, String id, String initial,
            boolean execution, List<Component> tooltip) {
        var field = new TextField().setAnyString();
        field.setTextValidator(value -> value.length() <= 6 && isPositiveIntDraft(value));
        var bounds = style.getWidget(id);
        LdlibForm.styleField(field, bounds.getHeight(), () -> true);
        field.textFieldStyle(s -> s.textColor(style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB()));
        field.setText(initial, false);
        field.setTextResponder(value -> onMultiplierChanged(execution, value));
        LdlibScreens.tooltip(field, () -> tooltip);
        LdlibScreens.at(root, style, screen, id, field, 26, 12);
        return field;
    }

    private Button addStyledButton(UIElement root, Rect2i screen, String id, Component label,
            Runnable action, @Nullable List<Component> tooltip) {
        var button = new Button();
        LdlibForm.styleButton(button, () -> label, action);
        if (tooltip != null) LdlibScreens.tooltip(button, () -> tooltip);
        LdlibScreens.at(root, style, screen, id, button, 0, 0);
        return button;
    }

    private void selectCandidate(int index) {
        candidate = Math.floorMod(index, entry.loops().size());
        boolean multiple = entry.loops().size() > 1;
        if (previousCandidate != null) previousCandidate.setActive(multiple);
        if (nextCandidate != null) nextCandidate.setActive(multiple);
        graph = UnencodedLoopGraph.build(entry.what(), entry.loops().get(candidate));
        hovered = null;
        hoveredSeedRow = null;
        rebuildSeedTree();
        // Candidate order matches the terminal's auto-fill, so the index is also the click count.
        setTextContent("candidate", Component.translatable("gui.ae2lt.unencoded_loop.candidate",
                candidate + 1, entry.loops().size()));
        fitView();
    }

    private void updateScrollbarRange() {
        if (scrollbar == null) return;
        int maxScroll = Math.max(0, seedTree.size() - SEED_LIST_ROWS);
        int current = Math.min(scrollbar.getCurrentScroll(), maxScroll);
        scrollbar.setRange(0, maxScroll, 1);
        scrollbar.setCurrentScroll(current);
    }

    private void addEncodeButton(UIElement root, Rect2i screen, String id, Action action) {
        String key = "gui.ae2lt.unencoded_loop." + id;
        var button = addStyledButton(root, screen, id, Component.translatable(key), () -> {
            PacketDistributor.sendToServer(new EncodeUnencodedLoopPacket(menu.containerId, entry.what(),
                    entry.revision(), candidate, executionSeedMultiplier, storedTaskMultiplier, action));
            returnToParent();
        }, List.of(Component.translatable(key + ".tooltip")));
        button.setActive(action == Action.GIVE || sync.tianshuTargets().stream()
                .anyMatch(UnencodedLoopSync.TianshuTarget::uploadTarget));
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
        GuiSprite.LOOP_CANVAS.draw(graphics, left - 1, top - 1, right - left + 2, bottom - top + 2);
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

        GuiSprite.LOOP_LEGEND.draw(graphics, left, bottom - LEGEND_HEIGHT - 1,
                right - left, LEGEND_HEIGHT + 1);
        drawLegend(graphics, left + 4, bottom - LEGEND_HEIGHT + 2);
        graphics.flush();
        graphics.disableScissor();

        drawMultiplierLabels(graphics, offsetX, offsetY);
        drawSeedList(graphics, offsetX, offsetY);
    }

    private int textColor() {
        return style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
    }

    // These fills are drawn directly, so a resource pack cannot replace them with dark sprites.
    private int labelBackground(int fill) {
        int text = textColor();
        int luma = 299 * FastColor.ARGB32.red(text) + 587 * FastColor.ARGB32.green(text)
                + 114 * FastColor.ARGB32.blue(text);
        return luma >= 128000 ? FastColor.ARGB32.multiply(fill, 0xFF303344) : fill;
    }

    private void drawMultiplierLabels(GuiGraphics graphics, int offsetX, int offsetY) {
        String execLabel = Component.translatable("gui.ae2lt.unencoded_loop.seed.exec_mult.short").getString();
        String storedLabel = Component.translatable("gui.ae2lt.unencoded_loop.seed.stored_mult.short").getString();
        float execScale = Math.min(0.55f, 12f / Math.max(1, font.width(execLabel)));
        float storedScale = Math.min(0.55f, 13f / Math.max(1, font.width(storedLabel)));
        text(graphics, execLabel, offsetX + SEED_LIST_LEFT, offsetY + 11.5f, textColor(), execScale);
        text(graphics, storedLabel, offsetX + 280 - font.width(storedLabel) * storedScale,
                offsetY + 11.5f, textColor(), storedScale);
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
                labelBackground(REGION_HEADER), unit);
        quadFill(graphics, region.left() + unit, headerBottom, region.right() - unit, headerBottom + unit,
                REGION_BORDER);
        String label = "↻ " + Component.translatable("gui.ae2lt.unencoded_loop.region").getString();
        text(graphics, label, region.left() + 3, region.top() + 1.8f, AE2GuiPalette.accent(style, LOOP_BLUE), 0.55f);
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
                labelBackground(0xFFFFFFFF), unit);
        text(graphics, label, x, a.y() - 2, AE2GuiPalette.accent(style, color), scale);
    }

    private boolean touchesHovered(UnencodedLoopGraph.Edge edge) {
        if (hovered != null && (edge.from() == hovered.id || edge.to() == hovered.id)) return true;
        return matchesHoveredSeed(graph.nodes.get(edge.from())) || matchesHoveredSeed(graph.nodes.get(edge.to()));
    }

    private boolean matchesHoveredSeed(Node node) {
        if (hoveredSeedRow == null || node.key == null) return false;
        if (hoveredSeedRow.group()) {
            return node.role == Role.PRIMARY && node.key.equals(entry.what());
        }
        var item = hoveredSeedRow.item();
        if (item == null) return false;
        if (!node.key.equals(item.what()) && !node.key.dropSecondary().equals(item.what().dropSecondary())) {
            return false;
        }
        return item.role() == Role.SEED ? node.role == Role.SEED || node.feedsSeed
                : node.role == item.role();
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
                node.kind == Kind.PATTERN ? labelBackground(roleFill(node.role)) : roleFill(node.role), unit);
        if (node.kind == Kind.PATTERN) {
            roundedTop(graphics, node.x + inset, node.y + inset, node.right() - inset, node.y + 10,
                    labelBackground(LEGEND_BAR), unit);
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
            centered(graphics, "#" + (node.member + 1), node.centerX(), node.y + 3, textColor(), 0.55f);
            centered(graphics, "⚒", node.centerX(), node.y + 12, AE2GuiPalette.accent(style, STEP), 0.8f);
            if (node.amount > 1) {
                centered(graphics, "×" + node.amount, node.centerX(), node.bottom() - 5.5f,
                        AE2GuiPalette.accent(style, MUTED), 0.45f);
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
            int cx = Math.round(cursor);
            GuiSprite.COMMON_OUTLINE.drawTinted(graphics, cx, y, 5, 5, roleColor(role));
            GuiSprite.COMMON_SWATCH_FILL.overlayTinted(graphics, cx + 1, y + 1, 3, 3, roleFill(role));
            text(graphics, label, cursor + 7, y + 1, textColor(), scale);
            cursor += 9 + font.width(label) * scale;
        }
    }

    // ---- right loop material tree (ECO PatternUploadScreen folding style) ------------------

    private record SeedItem(
            Role role,
            AEKey what,
            long basePerCycle,
            long required,
            long tianshuStored,
            long networkAvailable,
            boolean anySupportsSeeds,
            List<Integer> consumers,
            List<Integer> producers) {
        boolean isSeed() {
            return role == Role.SEED;
        }

        boolean readyInSeedStorage() {
            return isSeed() && anySupportsSeeds && tianshuStored >= required;
        }

        boolean refillableFromNetwork() {
            return isSeed() && anySupportsSeeds && tianshuStored < required
                    && saturatingAdd(tianshuStored, networkAvailable) >= required;
        }

        long deficit() {
            if (!isSeed()) return 0L;
            long total = anySupportsSeeds ? saturatingAdd(tianshuStored, networkAvailable) : networkAvailable;
            return Math.max(0L, required - total);
        }
    }

    private record LoopSummary(
            AEKey primaryKey,
            long primaryPerCycle,
            int seedCount,
            int readySeedCount,
            int refillableSeedCount,
            int missingSeedCount,
            boolean anySupportsSeeds) {
        boolean allReady() {
            return anySupportsSeeds && missingSeedCount == 0 && refillableSeedCount == 0;
        }

        boolean allRefillable() {
            return anySupportsSeeds && missingSeedCount == 0 && refillableSeedCount > 0;
        }
    }

    private record SeedTreeRow(
            AEKey groupKey,
            @Nullable LoopSummary summary,
            @Nullable SeedItem item,
            @Nullable List<SeedItem> children,
            boolean child,
            boolean lastChild) {
        static SeedTreeRow group(AEKey groupKey, LoopSummary summary, List<SeedItem> children) {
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
        var targets = sync.tianshuTargets();
        boolean anySupportsSeeds = targets.stream().anyMatch(UnencodedLoopSync.TianshuTarget::supportsSeeds);
        var children = new ArrayList<SeedItem>();

        int seedCount = 0;
        int readySeeds = 0;
        int refillableSeeds = 0;
        int missingSeeds = 0;

        // 1. Seeds (each seed holds required, seed-bay stock, and ME network stock in one card).
        for (var seedStack : loop.seeds()) {
            var key = seedStack.what();
            long required = effectiveRequired(seedStack.amount());
            var stock = sync.stockOf(key);
            long stored = stock != null ? stock.totalTianshuStored() : 0L;
            long netAmt = stock != null ? stock.networkAmount() : 0L;
            var item = new SeedItem(
                    Role.SEED, key, seedStack.amount(), required, stored, netAmt, anySupportsSeeds,
                    findConsumers(loop, key), findProducers(loop, key));
            children.add(item);
            seedCount++;
            if (item.readyInSeedStorage()) readySeeds++;
            else if (item.refillableFromNetwork()) refillableSeeds++;
            else missingSeeds++;
        }

        // 2. External inputs consumed per cycle.
        for (var extStack : loop.externalInputs()) {
            var key = extStack.what();
            var stock = sync.stockOf(key);
            long netAmt = stock != null ? stock.networkAmount() : 0L;
            children.add(new SeedItem(
                    Role.EXTERNAL, key, extStack.amount(), extStack.amount(), 0L, netAmt, anySupportsSeeds,
                    findConsumers(loop, key), List.of()));
        }

        // 3. Net byproducts (excluding the primary output already shown on the group header).
        long primaryPerCycle = 0L;
        for (var outStack : loop.netOutputs()) {
            if (outStack.what().equals(entry.what())) {
                primaryPerCycle = saturatingAdd(primaryPerCycle, outStack.amount());
            } else {
                var key = outStack.what();
                var stock = sync.stockOf(key);
                long netAmt = stock != null ? stock.networkAmount() : 0L;
                children.add(new SeedItem(
                        Role.BYPRODUCT, key, outStack.amount(), outStack.amount(), 0L, netAmt, anySupportsSeeds,
                        List.of(), findProducers(loop, key)));
            }
        }

        var summary = new LoopSummary(
                entry.what(), primaryPerCycle, seedCount, readySeeds, refillableSeeds, missingSeeds, anySupportsSeeds);
        seedTree.add(SeedTreeRow.group(entry.what(), summary, children));
        if (expandedSeedGroups.contains(entry.what())) {
            for (int i = 0; i < children.size(); i++) {
                seedTree.add(SeedTreeRow.child(entry.what(), children.get(i), i == children.size() - 1));
            }
        }
        updateScrollbarRange();
    }

    private static List<Integer> findConsumers(UnencodedLoopSync.Loop loop, AEKey key) {
        var result = new ArrayList<Integer>();
        var members = loop.members();
        for (int i = 0; i < members.size(); i++) {
            for (var input : members.get(i).inputs()) {
                if (input.what().equals(key)) {
                    result.add(i + 1);
                    break;
                }
            }
        }
        return List.copyOf(result);
    }

    private static List<Integer> findProducers(UnencodedLoopSync.Loop loop, AEKey key) {
        var result = new ArrayList<Integer>();
        var members = loop.members();
        for (int i = 0; i < members.size(); i++) {
            for (var output : members.get(i).outputs()) {
                if (output.what().equals(key)) {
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
                    listX + SEED_LIST_WIDTH / 2f, listTop + 6, style.getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB(), 0.55f);
            graphics.flush();
            graphics.disableScissor();
            return;
        }

        int scroll = scrollbar.getCurrentScroll();
        // Pass 1: slate card fills with clean top/bottom bevels, tree guide lines, and role/status bars.
        for (int slot = 0; slot < SEED_LIST_ROWS; slot++) {
            int index = scroll + slot;
            if (index >= seedTree.size()) break;
            var row = seedTree.get(index);
            int y = offsetY + slotTop(slot);
            int w = SEED_LIST_WIDTH;
            int h = slotHeight(slot);
            boolean hover = row == hoveredSeedRow;
            var background = hover ? GuiSprite.LOOP_HOVER : row.child() ? GuiSprite.LOOP_CHILD : GuiSprite.LOOP_GROUP;
            background.draw(graphics, listX, y, w, h);
            if (row.child()) {
                int branchY = y + h / 2;
                int spineBottom = row.lastChild() ? branchY + 1 : y + h;
                GuiSprite.COMMON_ACCENT_GRAY.draw(graphics, listX + 4, y, 1, spineBottom - y);
                GuiSprite.COMMON_ACCENT_GRAY.draw(graphics, listX + 4, branchY, 5, 1);
                var item = row.item();
                if (item != null) {
                    GuiSprite.COMMON_SWATCH_FILL.overlayTinted(graphics, listX + 11, y + 3, 2, h - 6, materialBarColor(item));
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
                text(graphics, open ? "▼" : "▶", listX + 2, y + (h - 5) / 2f, textColor(), 0.6f);
                var summary = row.summary();
                pose.pushPose();
                pose.translate(listX + 9, iconY, 0);
                AEKeyRendering.drawInGui(minecraft, graphics, 0, 0, summary.primaryKey());
                pose.popPose();
                int childCount = row.children().size();
                boolean showBadge = childCount > 1;
                float textMaxW = showBadge ? 40f : 54f;
                String title = trimText(summary.primaryKey().getDisplayName().getString(), textMaxW, 0.55f);
                text(graphics, title, listX + 27, textTopY, textColor(), 0.55f);
                fitText(graphics, loopSummaryLine(summary), listX + 27, textBotY, textMaxW, 0.55f,
                        loopStatusTextColor(summary));
                if (showBadge) {
                    centered(graphics, "×" + childCount, listX + 75, y + (h - 5) / 2f, textColor(), 0.6f);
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
            float textW = listX + SEED_LIST_WIDTH - 2 - textX;
            String title = trimText(item.what().getDisplayName().getString(), textW, 0.55f);
            text(graphics, title, textX, textTopY, textColor(), 0.55f);
            fitText(graphics, materialCardLine(item), textX, textBotY, textW, 0.55f, materialTextColor(item));
        }
        graphics.flush();
        graphics.disableScissor();
    }

    private String loopSummaryLine(LoopSummary summary) {
        String prod = summary.primaryKey().formatAmount(Math.max(1L, summary.primaryPerCycle()), AmountFormat.SLOT);
        if (!summary.anySupportsSeeds()) {
            return Component.translatable("gui.ae2lt.unencoded_loop.list.loop_no_bay", prod).getString();
        }
        if (summary.allReady()) {
            return Component.translatable("gui.ae2lt.unencoded_loop.list.loop_ready", prod).getString();
        }
        if (summary.allRefillable()) {
            return Component.translatable("gui.ae2lt.unencoded_loop.list.loop_refill", prod).getString();
        }
        return Component.translatable("gui.ae2lt.unencoded_loop.list.loop_missing",
                prod, summary.missingSeedCount()).getString();
    }

    private int loopStatusTextColor(LoopSummary summary) {
        if (summary.anySupportsSeeds()) {
            if (summary.allReady()) return AE2GuiPalette.accent(style, 0xFF287346);
            if (summary.allRefillable()) return AE2GuiPalette.accent(style, ACCENT);
        }
        return style.getColor(PaletteColor.ERROR).toARGB();
    }

    private String materialCardLine(SeedItem item) {
        return switch (item.role()) {
            case SEED -> {
                String req = item.what().formatAmount(item.required(), AmountFormat.SLOT);
                String net = item.what().formatAmount(item.networkAvailable(), AmountFormat.SLOT);
                if (!item.anySupportsSeeds()) {
                    yield Component.translatable("gui.ae2lt.unencoded_loop.list.seed_no_bay", req, net).getString();
                }
                String stored = item.what().formatAmount(item.tianshuStored(), AmountFormat.SLOT);
                if (item.readyInSeedStorage()) {
                    yield Component.translatable("gui.ae2lt.unencoded_loop.list.seed_ready", stored, req).getString();
                }
                yield Component.translatable("gui.ae2lt.unencoded_loop.list.seed_line", req, stored, net).getString();
            }
            case EXTERNAL -> Component.translatable("gui.ae2lt.unencoded_loop.list.external_line",
                    item.what().formatAmount(item.basePerCycle(), AmountFormat.SLOT),
                    item.what().formatAmount(item.networkAvailable(), AmountFormat.SLOT)).getString();
            case BYPRODUCT -> Component.translatable("gui.ae2lt.unencoded_loop.list.byproduct_line",
                    item.what().formatAmount(item.basePerCycle(), AmountFormat.SLOT)).getString();
            default -> "";
        };
    }

    private static int materialBarColor(SeedItem item) {
        return switch (item.role()) {
            case SEED -> {
                if (!item.anySupportsSeeds()) yield STATUS_MISSING;
                if (item.readyInSeedStorage()) yield STATUS_OK;
                if (item.refillableFromNetwork()) yield STATUS_REFILL;
                long total = saturatingAdd(item.tianshuStored(), item.networkAvailable());
                yield total > 0L ? STATUS_PARTIAL : STATUS_MISSING;
            }
            case EXTERNAL -> EXTERNAL;
            case BYPRODUCT -> BYPRODUCT;
            default -> MUTED;
        };
    }

    private int materialTextColor(SeedItem item) {
        return switch (item.role()) {
            case SEED -> {
                if (item.anySupportsSeeds()) {
                    if (item.readyInSeedStorage()) yield AE2GuiPalette.accent(style, 0xFF287346);
                    if (item.refillableFromNetwork()) yield AE2GuiPalette.accent(style, ACCENT);
                }
                yield style.getColor(PaletteColor.ERROR).toARGB();
            }
            case EXTERNAL -> AE2GuiPalette.accent(style, 0xFF5D46A8);
            case BYPRODUCT -> AE2GuiPalette.accent(style, 0xFF96660E);
            default -> textColor();
        };
    }

    private void fitText(
            GuiGraphics graphics, String value, float x, float y, float maxScreenPixels, float baseScale, int color) {
        int rawWidth = Math.max(1, font.width(value));
        float scale = Math.min(baseScale, maxScreenPixels / rawWidth);
        scale = Math.max(0.38f, scale);
        text(graphics, trimText(value, maxScreenPixels, scale), x, y, color, scale);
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
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.role", roleLabel(Role.PRIMARY))
                    .withStyle(ChatFormatting.GOLD));
            if (summary.primaryPerCycle() > 0L) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.net",
                        summary.primaryKey().formatAmount(summary.primaryPerCycle(), AmountFormat.FULL))
                        .withStyle(ChatFormatting.GREEN));
            }
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.list.seed_summary",
                    summary.readySeedCount(), summary.seedCount())
                    .withStyle(summary.allReady() ? ChatFormatting.GREEN : ChatFormatting.AQUA));
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.list.expand_loop_tip")
                    .withStyle(ChatFormatting.DARK_GRAY));
            return lines;
        }
        var item = row.item();
        if (item == null) return List.of();
        var lines = new ArrayList<Component>(AEKeyRendering.getTooltip(item.what()));
        lines.add(Component.translatable("gui.ae2lt.unencoded_loop.role", roleLabel(item.role()))
                .withStyle(ChatFormatting.GOLD));
        if (item.isSeed()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.amount",
                    item.what().formatAmount(item.basePerCycle(), AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.required",
                    item.what().formatAmount(item.required(), AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
            if (item.anySupportsSeeds()) {
                lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.stored",
                        item.what().formatAmount(item.tianshuStored(), AmountFormat.FULL))
                        .withStyle(item.readyInSeedStorage() ? ChatFormatting.GREEN : ChatFormatting.AQUA));
                var stock = sync.stockOf(item.what());
                var targets = sync.tianshuTargets();
                if (stock != null && targets.size() > 1) {
                    for (int i = 0; i < targets.size(); i++) {
                        long stored = i < stock.tianshuStored().size() ? stock.tianshuStored().get(i) : 0L;
                        var pos = targets.get(i).pos();
                        var line = Component.translatable("gui.ae2lt.unencoded_loop.list.tianshu_detail",
                                i + 1, pos.getX(), pos.getY(), pos.getZ(),
                                item.what().formatAmount(stored, AmountFormat.FULL));
                        if (targets.get(i).uploadTarget()) {
                            line = Component.literal("★ ").withStyle(ChatFormatting.GOLD).append(line);
                        }
                        lines.add(line.withStyle(ChatFormatting.GRAY));
                    }
                }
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
        } else if (item.role() == Role.EXTERNAL) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.amount",
                    item.what().formatAmount(item.basePerCycle(), AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.seed.network",
                    item.what().formatAmount(item.networkAvailable(), AmountFormat.FULL)).withStyle(ChatFormatting.GRAY));
        } else if (item.role() == Role.BYPRODUCT) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.net",
                    item.what().formatAmount(item.basePerCycle(), AmountFormat.FULL)).withStyle(ChatFormatting.GREEN));
        }
        if (!item.producers().isEmpty()) {
            lines.add(Component.translatable("gui.ae2lt.unencoded_loop.produced_by",
                    memberList(new TreeSet<>(item.producers()))).withStyle(ChatFormatting.GRAY));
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
                    focusNodeByRoleAndKey(row.item().what(), row.item().role());
                }
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void focusNodeByRoleAndKey(AEKey exactKey, Role preferredRole) {
        Node target = null;
        for (var node : graph.nodes) {
            if (node.role == preferredRole && exactKey.equals(node.key)) {
                target = node;
                break;
            }
        }
        if (target == null) {
            for (var node : graph.nodes) {
                if (exactKey.equals(node.key)) {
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
            if (executionMultiplierField != null && executionMultiplierField.isFocused()) {
                executionMultiplierField.blur();
                return true;
            }
            if (storedMultiplierField != null && storedMultiplierField.isFocused()) {
                storedMultiplierField.blur();
                return true;
            }
            returnToParent();
            return true;
        }
        if ((executionMultiplierField != null && executionMultiplierField.isFocused())
                || (storedMultiplierField != null && storedMultiplierField.isFocused())) {
            if (mountedUi() != null) mountedUi().getWidget().keyPressed(keyCode, scanCode, modifiers);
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
