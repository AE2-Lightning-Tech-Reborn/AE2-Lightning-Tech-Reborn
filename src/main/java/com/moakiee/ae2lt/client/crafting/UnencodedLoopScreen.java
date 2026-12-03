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
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;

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

/**
 * Pannable, zoomable graph of a loop that blocks a crafting report, drawn in the style of ECO's
 * crafting graph: material cards, pattern steps, orthogonal edges and a highlighted loop region.
 */
final class UnencodedLoopScreen extends AESubScreen<CraftConfirmMenu, AE2LtCraftConfirmScreen> {
    private static final int CANVAS_LEFT = 9;
    private static final int CANVAS_TOP = 27;
    private static final int CANVAS_RIGHT = 229;
    private static final int CANVAS_BOTTOM = 187;
    private static final int HINT_Y = 209;
    private static final float MIN_ZOOM = 0.35f;
    private static final float MAX_ZOOM = 2.5f;
    private static final float FIT_MAX_ZOOM = 1.5f;
    private static final float FIT_MARGIN = 14;
    private static final double DRAG_THRESHOLD = 3;

    // ECO's dark graph palette, so both mods' graphs read the same way.
    private static final int CANVAS = 0xFF151A21;
    private static final int GRID = 0xFF2D3542;
    private static final int PANEL = 0xFF1C222B;
    private static final int EDGE = 0xFF5D6675;
    private static final int TEXT = 0xFFD8DDE5;
    private static final int MUTED = 0xFF8B94A3;
    private static final int ACCENT = 0xFF4CC3D6;
    private static final int SEED = 0xFF4CC3D6;
    private static final int EXTERNAL = 0xFFA08CF0;
    private static final int PRIMARY = 0xFF5CC489;
    private static final int BYPRODUCT = 0xFFE3A840;
    private static final int RETURN = 0xFF7BB2D4;
    private static final int STEP = 0xFF83C5BE;
    private static final int FRAME = 0xFF0E1116;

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

    private void fitView() {
        var bounds = graph.bounds;
        float width = CANVAS_RIGHT - CANVAS_LEFT - 2 * FIT_MARGIN;
        float height = CANVAS_BOTTOM - CANVAS_TOP - 2 * FIT_MARGIN;
        zoom = clamp(Math.min(width / Math.max(1, bounds.width()), height / Math.max(1, bounds.height())),
                MIN_ZOOM, FIT_MAX_ZOOM);
        cameraX = (CANVAS_LEFT + CANVAS_RIGHT) / 2f - (bounds.left() + bounds.width() / 2) * zoom;
        cameraY = (CANVAS_TOP + CANVAS_BOTTOM) / 2f - (bounds.top() + bounds.height() / 2) * zoom;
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
        return x >= CANVAS_LEFT && x < CANVAS_RIGHT && y >= CANVAS_TOP && y < CANVAS_BOTTOM;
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
        for (var edge : graph.edges) {
            if (!touchesHovered(edge)) drawEdge(graphics, edge, edgeColor(edge));
        }
        for (var edge : graph.edges) {
            if (touchesHovered(edge)) drawEdge(graphics, edge, ACCENT);
        }
        for (var node : graph.nodes) drawCard(graphics, node);
        graphics.flush();
        for (var node : graph.nodes) drawContent(graphics, node);
        graphics.flush();
        pose.popPose();

        drawLegend(graphics, left + 3, bottom - 10);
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
        for (float y = firstY; y < offsetY + CANVAS_BOTTOM; y += step) {
            for (float x = firstX; x < offsetX + CANVAS_RIGHT; x += step) {
                quadFill(graphics, x - 0.5f, y - 0.5f, x + 0.5f, y + 0.5f, GRID);
            }
        }
    }

    private void drawRegion(GuiGraphics graphics) {
        var region = graph.loopRegion;
        float unit = lineWidth();
        rounded(graphics, region.left(), region.top(), region.right(), region.bottom(), 0x1A4CC3D6, unit);
        for (float x = region.left() + 4; x < region.right() - 4; x += 8) {
            quadFill(graphics, x, region.top(), Math.min(x + 4, region.right() - 4), region.top() + unit, SEED);
            quadFill(graphics, x, region.bottom() - unit, Math.min(x + 4, region.right() - 4), region.bottom(), SEED);
        }
        for (float y = region.top() + 4; y < region.bottom() - 4; y += 8) {
            quadFill(graphics, region.left(), y, region.left() + unit, Math.min(y + 4, region.bottom() - 4), SEED);
            quadFill(graphics, region.right() - unit, y, region.right(), Math.min(y + 4, region.bottom() - 4), SEED);
        }
        String label = Component.translatable("gui.ae2lt.unencoded_loop.region").getString();
        float scale = 0.6f;
        quadFill(graphics, region.left() + 3, region.top() - 3, region.left() + 7 + font.width(label) * scale,
                region.top() + 3, CANVAS);
        text(graphics, label, region.left() + 5, region.top() - 2.5f, SEED, scale);
    }

    private void drawEdge(GuiGraphics graphics, UnencodedLoopGraph.Edge edge, int color) {
        var route = graph.routes.get(edge);
        if (route == null || route.size() < 2) return;
        float half = lineWidth() * (color == ACCENT ? 0.9f : 0.6f);
        for (int i = 1; i < route.size(); i++) {
            var a = route.get(i - 1);
            var b = route.get(i);
            if (edge.external()) dashed(graphics, a.x(), a.y(), b.x(), b.y(), color, half);
            else segment(graphics, a.x(), a.y(), b.x(), b.y(), color, half);
        }
        arrowHead(graphics, route.get(route.size() - 2), route.getLast(), color);
        if (edge.back()) {
            var a = route.get(1);
            var b = route.get(2);
            String label = "↻ " + Component.translatable("gui.ae2lt.unencoded_loop.return_edge").getString();
            float scale = 0.55f;
            float width = font.width(label) * scale;
            float x = (a.x() + b.x()) / 2 - width / 2;
            quadFill(graphics, x - 1.5f, a.y() - 3, x + width + 1.5f, a.y() + 3, CANVAS);
            text(graphics, label, x, a.y() - 2.2f, color, scale);
        }
    }

    private boolean touchesHovered(UnencodedLoopGraph.Edge edge) {
        return hovered != null && (edge.from() == hovered.id || edge.to() == hovered.id);
    }

    private int edgeColor(UnencodedLoopGraph.Edge edge) {
        if (edge.back()) return SEED;
        if (edge.external()) return EXTERNAL;
        var target = graph.nodes.get(edge.to());
        return target.kind == Kind.MATERIAL ? roleColor(target.role) : EDGE;
    }

    private void drawCard(GuiGraphics graphics, Node node) {
        float unit = lineWidth();
        int border = roleColor(node.role);
        boolean neighbor = hovered != null && hovered != node && isNeighbor(hovered, node);
        if (node == hovered || neighbor) border = ACCENT;
        rounded(graphics, node.x, node.y + unit, node.right(), node.bottom() + unit, 0x66000000, unit);
        rounded(graphics, node.x, node.y, node.right(), node.bottom(), border, unit);
        float inset = node == hovered ? 2 * unit : unit;
        rounded(graphics, node.x + inset, node.y + inset, node.right() - inset, node.bottom() - inset, PANEL, unit);
        if (node.kind == Kind.MATERIAL) {
            // Status strip, as on ECO's compact material nodes.
            quadFill(graphics, node.x + 3, node.bottom() - 1.5f - inset + unit, node.right() - 3,
                    node.bottom() - inset + unit, roleColor(node.role));
        }
    }

    private void drawContent(GuiGraphics graphics, Node node) {
        var pose = graphics.pose();
        if (node.kind == Kind.PATTERN) {
            centered(graphics, "⚒", node.centerX(), node.y + 3, STEP, 1);
            centered(graphics, "#" + (node.member + 1), node.centerX(), node.y + 12.5f, TEXT, 0.55f);
            if (node.amount > 1) {
                text(graphics, "×" + node.amount, node.x + 2, node.y + 2, MUTED, 0.5f);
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
            text(graphics, "↻", node.right() - 5.5f, node.y + 0.5f, SEED, 0.6f);
            pose.popPose();
        }
    }

    private void drawLegend(GuiGraphics graphics, int x, int y) {
        Role[] roles = {Role.SEED, Role.EXTERNAL, Role.PRIMARY, Role.BYPRODUCT, Role.RETURN};
        float scale = 0.55f;
        float cursor = x;
        for (var role : roles) {
            String label = roleLabel(role).getString();
            quadFill(graphics, cursor, y + 1, cursor + 4, y + 5, roleColor(role));
            text(graphics, label, cursor + 6, y + 1, MUTED, scale);
            cursor += 10 + font.width(label) * scale;
        }
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        var hint = Component.translatable("gui.ae2lt.unencoded_loop.hint", candidate + 1);
        float scale = 0.75f;
        float y = HINT_Y;
        var lines = font.split(hint, (int) ((CANVAS_RIGHT - CANVAS_LEFT) / scale));
        var pose = graphics.pose();
        for (int i = 0; i < Math.min(2, lines.size()); i++) {
            pose.pushPose();
            pose.translate(CANVAS_LEFT, y, 0);
            pose.scale(scale, scale, 1);
            graphics.drawString(font, lines.get(i), 0, 0, 0xFF404050, false);
            pose.popPose();
            y += font.lineHeight * scale + 1;
        }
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

    private static void segment(GuiGraphics graphics, float x1, float y1, float x2, float y2, int color,
            float half) {
        quadFill(graphics, Math.min(x1, x2) - half, Math.min(y1, y2) - half,
                Math.max(x1, x2) + half, Math.max(y1, y2) + half, color);
    }

    private static void dashed(GuiGraphics graphics, float x1, float y1, float x2, float y2, int color,
            float half) {
        float length = (float) Math.hypot(x2 - x1, y2 - y1);
        if (length < 0.001f) return;
        float dx = (x2 - x1) / length;
        float dy = (y2 - y1) / length;
        for (float start = 0; start < length; start += 5) {
            float end = Math.min(length, start + 3);
            segment(graphics, x1 + dx * start, y1 + dy * start, x1 + dx * end, y1 + dy * end, color, half);
        }
    }

    private static void arrowHead(GuiGraphics graphics, UnencodedLoopGraph.Point from,
            UnencodedLoopGraph.Point to, int color) {
        float dx = to.x() - from.x();
        float dy = to.y() - from.y();
        float length = Math.max(0.001f, (float) Math.hypot(dx, dy));
        float ux = dx / length;
        float uy = dy / length;
        float baseX = to.x() - ux * 4;
        float baseY = to.y() - uy * 4;
        float nx = -uy * 2.5f;
        float ny = ux * 2.5f;
        triangle(graphics, to.x(), to.y(), baseX + nx, baseY + ny, baseX - nx, baseY - ny, color);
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
