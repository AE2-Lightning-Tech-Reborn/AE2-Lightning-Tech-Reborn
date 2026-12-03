package com.moakiee.ae2lt.client.crafting;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import appeng.api.client.AEKeyRendering;
import appeng.api.stacks.AmountFormat;
import appeng.api.stacks.GenericStack;
import appeng.client.gui.AESubScreen;
import appeng.client.gui.StackWithBounds;
import appeng.client.gui.me.common.StackSizeRenderer;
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
    private static final int CANVAS_RIGHT = 229;
    private static final int CANVAS_BOTTOM = 224;
    private static final int LEGEND_HEIGHT = 10;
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
    private static final int SEED = 0xFF3D7CC9;
    private static final int EXTERNAL = 0xFF7B64C8;
    private static final int PRIMARY = 0xFF3C9A62;
    private static final int BYPRODUCT = 0xFFC48A1C;
    private static final int RETURN = 0xFF2F9AA8;
    private static final int STEP = 0xFF696D88;
    private static final int REGION_FILL = 0xFFE4ECF8;
    private static final int REGION_HEADER = 0xFFD2E0F4;
    private static final int REGION_BORDER = 0xFF9DBCE4;

    private final UnencodedLoopSync.Entry entry;
    private final Button previousCandidate;
    private final Button nextCandidate;
    private int candidate;
    private UnencodedLoopGraph graph;
    private float cameraX;
    private float cameraY;
    private float zoom = 1;
    private boolean pressedInCanvas;
    private boolean dragging;
    private double pressX;
    private double pressY;
    @Nullable private Node hovered;

    UnencodedLoopScreen(AE2LtCraftConfirmScreen parent, UnencodedLoopSync.Entry entry) {
        super(parent, "/screens/ae2lt_unencoded_loop.json");
        this.entry = entry;
        imageWidth = 238;
        imageHeight = 260;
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
        setTextContent("loop_title", Component.translatable(
                "gui.ae2lt.unencoded_loop.title", entry.what().getDisplayName()));
        selectCandidate(0);
    }

    private void selectCandidate(int index) {
        candidate = Math.floorMod(index, entry.loops().size());
        boolean multiple = entry.loops().size() > 1;
        previousCandidate.active = multiple;
        nextCandidate.active = multiple;
        graph = UnencodedLoopGraph.build(entry.what(), entry.loops().get(candidate));
        hovered = null;
        // Candidate order matches the terminal's auto-fill, so the index is also the click count.
        setTextContent("candidate", Component.translatable("gui.ae2lt.unencoded_loop.candidate",
                candidate + 1, entry.candidateCount()));
        fitView();
    }

    /** The server re-authors the candidate, uploads it to Tianshu and replans the report. */
    private void encodeAndUpload() {
        PacketDistributor.sendToServer(new EncodeUnencodedLoopPacket(menu.containerId, entry.what(), candidate));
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

    // ---- rendering --------------------------------------------------------------------------

    @Override
    public void drawBG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY,
            float partialTicks) {
        super.drawBG(graphics, offsetX, offsetY, mouseX, mouseY, partialTicks);
        hovered = overCanvas(mouseX, mouseY) && !dragging ? graph.nodeAt(worldX(mouseX), worldY(mouseY)) : null;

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
                drawReturnLabel(graphics, edge, touchesHovered(edge) ? ACCENT : SEED, returnIndex++, returns);
            }
        }
        graphics.flush();
        pose.popPose();

        graphics.fill(left, bottom - LEGEND_HEIGHT, right, bottom, LEGEND_BAR);
        graphics.fill(left, bottom - LEGEND_HEIGHT - 1, right, bottom - LEGEND_HEIGHT, GRID);
        drawLegend(graphics, left + 4, bottom - LEGEND_HEIGHT + 2);
        graphics.flush();
        graphics.disableScissor();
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
        text(graphics, label, region.left() + 3, region.top() + 1.8f, SEED, 0.55f);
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
        return hovered != null && (edge.from() == hovered.id || edge.to() == hovered.id);
    }

    private int edgeColor(UnencodedLoopGraph.Edge edge) {
        if (edge.back()) return SEED;
        if (edge.external()) return EXTERNAL;
        var target = graph.nodes.get(edge.to());
        return target.kind == Kind.MATERIAL && target.role != Role.INTERMEDIATE ? roleColor(target.role) : EDGE;
    }

    private void drawCard(GuiGraphics graphics, Node node) {
        float unit = lineWidth();
        int accent = roleColor(node.role);
        boolean neighbor = hovered != null && hovered != node && isNeighbor(hovered, node);
        int border = node == hovered || neighbor ? ACCENT : node.kind == Kind.PATTERN ? EDGE : accent;
        rounded(graphics, node.x, node.y + unit, node.right(), node.bottom() + unit, SHADOW, unit);
        rounded(graphics, node.x, node.y, node.right(), node.bottom(), border, unit);
        float inset = node == hovered ? 2 * unit : unit;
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
            text(graphics, "↻", node.right() - 5.5f, node.y + 1, SEED, 0.6f);
            pose.popPose();
        }
    }

    private void drawLegend(GuiGraphics graphics, int x, int y) {
        Role[] roles = {Role.SEED, Role.EXTERNAL, Role.PRIMARY, Role.BYPRODUCT, Role.RETURN};
        float scale = 0.55f;
        float cursor = x;
        for (var role : roles) {
            String label = roleLabel(role).getString();
            quadFill(graphics, cursor, y + 0.5f, cursor + 5, y + 5.5f, roleColor(role));
            quadFill(graphics, cursor + 1, y + 1.5f, cursor + 4, y + 4.5f, roleFill(role));
            text(graphics, label, cursor + 7, y + 1, TEXT, scale);
            cursor += 10 + font.width(label) * scale;
        }
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        if (hovered != null) {
            drawTooltipWithHeader(graphics, mouseX - leftPos, mouseY - topPos, tooltip(hovered));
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

    // ---- input ------------------------------------------------------------------------------

    @Override
    public @Nullable StackWithBounds getStackUnderMouse(double mouseX, double mouseY) {
        // Lets JEI/EMI recipe and usage keys work on any material card.
        if (overCanvas(mouseX, mouseY)) {
            var node = graph.nodeAt(worldX(mouseX), worldY(mouseY));
            if (node != null && node.key != null) {
                int x = Math.round(leftPos + cameraX + node.x * zoom);
                int y = Math.round(topPos + cameraY + node.y * zoom);
                int size = Math.max(1, Math.round(node.size() * zoom));
                return new StackWithBounds(new GenericStack(node.key, 0), new Rect2i(x, y, size, size));
            }
        }
        return super.getStackUnderMouse(mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && overCanvas(mouseX, mouseY)) {
            pressedInCanvas = true;
            dragging = false;
            pressX = mouseX;
            pressY = mouseY;
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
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
        if (deltaY != 0 && overCanvas(mouseX, mouseY)) {
            float anchorX = worldX(mouseX);
            float anchorY = worldY(mouseY);
            zoom = clamp(zoom * (float) Math.pow(1.15, deltaY), MIN_ZOOM, MAX_ZOOM);
            // Keep the world point under the cursor fixed while zooming.
            cameraX = (float) (mouseX - leftPos - anchorX * zoom);
            cameraY = (float) (mouseY - topPos - anchorY * zoom);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, deltaX, deltaY);
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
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
            case SEED -> 0xFFE3EDFA;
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
