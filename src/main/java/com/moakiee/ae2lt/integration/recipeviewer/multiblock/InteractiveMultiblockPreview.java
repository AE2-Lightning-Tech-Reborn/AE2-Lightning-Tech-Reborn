package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import static com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewControls.*;

import java.util.List;
import java.util.Optional;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.multiblock.MultiblockWorldProjection;
import com.moakiee.ae2lt.client.multiblock.ProjectionLayerMode;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;

import appeng.client.gui.Icon;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.Block;

/** Shared Tianshu construction guide. Slot rendering and recipe navigation belong to the viewer. */
public final class InteractiveMultiblockPreview {
    public static final int DEFAULT_WIDTH = 300;
    public static final int DEFAULT_HEIGHT = 184;
    public static final int MAX_ALTERNATIVE_SLOTS = 7;

    private static final int PAD = 4;
    private static final int HEADER_H = 16;
    private static final int HEADER_GAP = 4;
    private static final int BAR_H = 20;
    private static final int BAR_GAP = 4;
    private static final int COL_GAP = 4;
    private static final int RAIL_GAP = 2;
    private static final int RAIL_W = 19;
    private static final int TOOL_W = 22;
    private static final int TOOL_GAP = 3;
    private static final int STEP_BTN_W = 16;
    private static final int STEP_GAP = 1;
    private static final int LAYER_LABEL_W = 34;
    private static final int MODE_GAP = 1;
    private static final int GROUP_GAP = 3;

    enum Mode {
        FULL, UP_TO, SINGLE;

        boolean includes(int y, int layer) {
            return switch (this) {
                case FULL -> true;
                case UP_TO -> y <= layer;
                case SINGLE -> y == layer;
            };
        }
    }

    record Layout(
            Rect frame,
            Rect view,
            Rect rail,
            Rect railInner,
            Rect panel,
            Rect modeFull,
            Rect modeUpTo,
            Rect modeSingle,
            Rect down,
            Rect layerLabel,
            Rect up,
            Rect reset,
            Rect rotate,
            Rect shell,
            Rect plan,
            Rect help) {
        static Layout compute(int width, int height) {
            Rect frame = new Rect(0, 0, width, height);
            int bodyY = PAD + HEADER_H + HEADER_GAP;
            int barY = height - PAD - BAR_H;
            int bodyH = barY - BAR_GAP - bodyY;

            int panelW = 5 * TOOL_W + 4 * TOOL_GAP;
            int panelX = width - PAD - panelW;
            Rect panel = new Rect(panelX, bodyY, panelW, bodyH);

            int leftRight = panelX - COL_GAP;
            Rect rail = new Rect(leftRight - RAIL_W, bodyY, RAIL_W, bodyH);
            Rect railInner = new Rect(rail.x() + 1, rail.y() + 1, rail.w() - 2, rail.h() - 2);
            Rect view = new Rect(PAD, bodyY, rail.x() - RAIL_GAP - PAD, bodyH);

            Rect up = new Rect(leftRight - STEP_BTN_W, barY, STEP_BTN_W, BAR_H);
            Rect layerLabel = new Rect(up.x() - STEP_GAP - LAYER_LABEL_W, barY, LAYER_LABEL_W, BAR_H);
            Rect down = new Rect(layerLabel.x() - STEP_GAP - STEP_BTN_W, barY, STEP_BTN_W, BAR_H);

            int modeSpan = down.x() - GROUP_GAP - PAD;
            int tabW = (modeSpan - 2 * MODE_GAP) / 3;
            int remainder = modeSpan - 2 * MODE_GAP - 3 * tabW;
            Rect modeFull = new Rect(PAD, barY, tabW, BAR_H);
            Rect modeUpTo = new Rect(modeFull.right() + MODE_GAP, barY, tabW, BAR_H);
            Rect modeSingle = new Rect(modeUpTo.right() + MODE_GAP, barY, tabW + remainder, BAR_H);

            Rect reset = new Rect(panelX, barY, TOOL_W, BAR_H);
            Rect rotate = new Rect(reset.right() + TOOL_GAP, barY, TOOL_W, BAR_H);
            Rect shell = new Rect(rotate.right() + TOOL_GAP, barY, TOOL_W, BAR_H);
            Rect plan = new Rect(shell.right() + TOOL_GAP, barY, TOOL_W, BAR_H);
            Rect help = new Rect(plan.right() + TOOL_GAP, barY, TOOL_W, BAR_H);

            return new Layout(frame, view, rail, railInner, panel,
                    modeFull, modeUpTo, modeSingle, down, layerLabel, up,
                    reset, rotate, shell, plan, help);
        }

        Rect modeTab(Mode value) {
            return switch (value) {
                case FULL -> modeFull;
                case UP_TO -> modeUpTo;
                case SINGLE -> modeSingle;
            };
        }
    }

    private final MultiblockStructureRecipe recipe;
    private final Layout layout;
    private final Rect frame;
    private final Rect view;
    private final Rect rail;
    private final Rect railInner;
    private final Rect layerLabel;
    private final Rect down;
    private final Rect up;
    private final Rect reset;
    private final Rect rotate;
    private final Rect shell;
    private final Rect plan;
    private final Rect help;
    private final MultiblockCamera camera;
    private final MultiblockPartsPanel panel;
    private final Cell controller;
    private final Runnable projectionAction;
    private final Rect projectionButton;
    private final int tile;
    private final int gridX;
    private final int gridY;
    private final int gridW;
    private final int gridH;

    private List<Cell> visible;
    private Cell selected;
    private Block isolate;
    private boolean autoRotate;
    private boolean hideShell;
    private boolean blueprint;
    private Mode mode = Mode.FULL;
    private int layer;
    private boolean dragged;

    public InteractiveMultiblockPreview(MultiblockStructureRecipe recipe, int width, int height, SlotDelegate slots) {
        this(recipe, width, height, slots, null);
    }

    public InteractiveMultiblockPreview(
            MultiblockStructureRecipe recipe,
            int width,
            int height,
            SlotDelegate slots,
            Runnable projectionAction) {
        this.recipe = recipe;
        this.layout = Layout.compute(width, height);
        frame = layout.frame();
        view = layout.view();
        rail = layout.rail();
        railInner = layout.railInner();
        up = layout.up();
        layerLabel = layout.layerLabel();
        down = layout.down();
        reset = layout.reset();
        rotate = layout.rotate();
        shell = layout.shell();
        plan = layout.plan();
        help = layout.help();
        this.projectionAction = projectionAction != null
                ? projectionAction
                : (MultiblockWorldProjection.supports(recipe)
                        ? () -> MultiblockWorldProjection.toggleFromCrosshair(
                                recipe,
                                hasExplicitLayerFilter() ? projectionMode() : null,
                                layer)
                        : null);
        this.projectionButton = this.projectionAction != null
                ? new Rect(rail.right() - 14, PAD + 2, 12, 12) : null;
        controller = recipe.cells().stream().filter(c -> c.localPos().equals(recipe.controller())).findFirst().orElseThrow();
        camera = new MultiblockCamera(recipe, view);
        panel = new MultiblockPartsPanel(recipe, slots, layout.panel());
        int planPadX = view.h() < 96 ? 16 : 22;
        int planPadY = view.h() < 96 ? 14 : 20;
        tile = Math.min(30, Math.max(4, Math.min((view.w() - planPadX) / recipe.sizeX(), (view.h() - planPadY) / recipe.sizeZ())));
        gridW = tile * recipe.sizeX() - 1;
        gridH = tile * recipe.sizeZ() - 1;
        int labelMarginX = tile >= 10 ? 10 : 8;
        int labelMarginY = tile >= 10 ? 12 : 8;
        gridX = view.x() + Math.max(labelMarginX + 2, (view.w() - (gridW + labelMarginX)) / 2 + labelMarginX);
        gridY = view.y() + Math.max(labelMarginY + 1, (view.h() - (gridH + labelMarginY)) / 2 + labelMarginY);
        layer = recipe.sizeY() / 2;
        refresh();
    }

    private void refresh() {
        visible = recipe.cells().stream()
                .filter(c -> mode.includes(c.localPos().getY(), layer) && (!hideShell || !c.shell()))
                .toList();
        if (selected != null && (!visible.contains(selected) || !blueprint && selected.state().isAir())) {
            selected = null;
        }
        isolate = null;
        panel.update(visible, selected);
    }

    private float midY() {
        return switch (mode) {
            case FULL -> recipe.sizeY() / 2F;
            case UP_TO -> (layer + 1) / 2F;
            case SINGLE -> layer + 0.5F;
        };
    }

    private Rect modeTab(Mode value) {
        return layout.modeTab(value);
    }

    private Rect layerRow(int index) {
        int y = railInner.y() + railInner.h() * (recipe.sizeY() - index - 1) / recipe.sizeY();
        int bottom = railInner.y() + railInner.h() * (recipe.sizeY() - index) / recipe.sizeY();
        return new Rect(railInner.x(), y, railInner.w(), bottom - y);
    }

    private int layerAt(double x, double y) {
        for (int i = 0; i < recipe.sizeY(); i++) {
            if (layerRow(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private Rect isolateBadge(Font font) {
        if (isolate == null) {
            return null;
        }
        int rightEdge = projectionButton != null ? projectionButton.x() - 3 : rail.right();
        String text = panel.name(isolate);
        int maxWidth = Math.max(32, rightEdge - (PAD + 20) - 44);
        int width = Math.min(maxWidth, font.width(text) + font.width("×") + 12);
        return new Rect(rightEdge - width, PAD + 2, width, 12);
    }

    private Cell pick(double x, double y) {
        if (!view.contains(x, y)) {
            return null;
        }
        if (!blueprint) {
            return camera.pick(visible, midY(), isolate, x, y);
        }
        if (x < gridX || x >= gridX + gridW || y < gridY || y >= gridY + gridH) {
            return null;
        }
        int col = (int) Math.floor((x - gridX) / tile);
        int row = (int) Math.floor((y - gridY) / tile);
        for (Cell cell : visible) {
            if ((isolate == null || cell.state().is(isolate)) && cell.localPos().getX() == col && cell.localPos().getZ() == row) {
                return cell;
            }
        }
        return null;
    }

    public void drawWidget(GuiGraphics g, double x, double y) {
        Font font = Minecraft.getInstance().font;
        Cell hovered = pick(x, y);
        Block material = panel.materialAt(x, y);
        frame.draw(g, GuiSprite.MULTIBLOCK_FRAME);
        drawHeader(g, font, x, y);
        view.draw(g, GuiSprite.MULTIBLOCK_VIEW);
        enableLocalScissor(g, view.x() + 1, view.y() + 1, view.right() - 1, view.bottom() - 1);
        try {
            if (blueprint) {
                drawPlan(g, font, x, y, hovered, material);
            } else {
                drawModel(g, hovered, material);
            }
        } finally {
            g.disableScissor();
        }
        drawLayers(g, font, x, y, hovered, material);
        panel.draw(g, font, x, y, hovered, isolate, mode, hideShell);
        drawTools(g, x, y);
    }

    private void drawHeader(GuiGraphics g, Font font, double mouseX, double mouseY) {
        g.renderItem(controller.state().getBlock().asItem().getDefaultInstance(), PAD + 1, PAD);
        int rightEdge = rail.right();
        if (projectionButton != null) {
            boolean active = MultiblockWorldProjection.isActiveFor(recipe);
            boolean hover = projectionButton.contains(mouseX, mouseY);
            projectionButton.draw(g, active ? GuiSprite.MULTIBLOCK_SELECTED
                    : hover ? GuiSprite.MULTIBLOCK_BADGE_HOVER : GuiSprite.MULTIBLOCK_BADGE);
            int color = active ? ACCENT : INK;
            drawPixelIcon(g, PixelIcon.PROJECTION, projectionButton.x() + 2, projectionButton.y() + 2, color);
            rightEdge = projectionButton.x() - 3;
        }
        Rect rightTag = isolateBadge(font);
        if (rightTag != null) {
            boolean hover = rightTag.contains(mouseX, mouseY);
            rightTag.draw(g, hover ? GuiSprite.MULTIBLOCK_TAG_HOVER : GuiSprite.MULTIBLOCK_TAG);
            int closeX = rightTag.right() - font.width("×") - 3;
            drawFit(g, font, panel.name(isolate), rightTag.x() + 5, rightTag.y() + 2, closeX - rightTag.x() - 7, ACCENT);
            g.drawString(font, "×", closeX, rightTag.y() + 2, hover ? INK : MUTED, false);
        } else {
            String size = recipe.sizeX() + "×" + recipe.sizeY() + "×" + recipe.sizeZ();
            rightTag = rightBadge(font, size, rightEdge, PAD + 2, 12);
            rightTag.badge(g, font, size, MUTED);
        }
        int titleX = PAD + 20;
        drawFit(g, font, recipe.title().getString(), titleX, PAD + 4, rightTag.x() - titleX - 4, INK);
        int sepX = rail.right() + 1;
        g.fill(sepX, PAD + 1, sepX + 1, PAD + HEADER_H - 1, SHADOW);
        g.fill(sepX + 1, PAD + 1, sepX + 2, PAD + HEADER_H - 1, LIGHT);
    }

    private static void drawPixelIcon(GuiGraphics g, PixelIcon icon, int left, int top, int color) {
        Rect proxy = new Rect(left, top, 9, 9);
        proxy.drawIcon(g, icon, color);
    }

    private void drawTools(GuiGraphics g, double x, double y) {
        reset.button(g, PixelIcon.RESET_VIEW, false, reset.contains(x, y), true);
        rotate.button(g, autoRotate ? PixelIcon.PAUSE : PixelIcon.PLAY, autoRotate, rotate.contains(x, y), true);
        shell.button(g, hideShell ? PixelIcon.SHELL_HIDDEN : PixelIcon.SHELL, hideShell, shell.contains(x, y), true);
        plan.button(g, PixelIcon.PLAN, blueprint, plan.contains(x, y), true);
        help.background(g, false, help.contains(x, y));
        Icon.HELP.getBlitter().dest(help.x() + 3, help.y() + 1).blit(g);
    }

    private void drawModel(GuiGraphics g, Cell hovered, Block material) {
        camera.draw(g, visible, midY(), isolate, material, hovered != null ? hovered : selected);
    }

    private void drawPlan(GuiGraphics g, Font font, double mouseX, double mouseY, Cell hovered, Block material) {
        int hoverCol = mouseX >= gridX && mouseX < gridX + gridW && mouseY >= gridY && mouseY < gridY + gridH
                ? (int) Math.floor((mouseX - gridX) / tile)
                : -1;
        int hoverRow = hoverCol >= 0 ? (int) Math.floor((mouseY - gridY) / tile) : -1;

        GuiSprite.MULTIBLOCK_GRID.draw(g, gridX - 1, gridY - 1, gridW + 2, gridH + 2);
        boolean showCoords = tile >= 10;
        for (int col = 0; col < recipe.sizeX(); col++) {
            int x = gridX + col * tile;
            if (showCoords) {
                int labelY = recipe.controller().getZ() == 0 && recipe.controller().getX() != 0
                        && recipe.controller().getX() != recipe.sizeX() - 1 ? gridY - 12 : gridY - 11;
                new Rect(x, labelY, tile - 1, 9).label(g, font, String.valueOf(col + 1),
                        col == hoverCol ? ACCENT : MUTED);
            }
            for (int row = 0; row < recipe.sizeZ(); row++) {
                int y = gridY + row * tile;
                if (col == 0 && showCoords) {
                    new Rect(gridX - 13, y, 9, tile - 1).label(g, font, String.valueOf(row + 1),
                            row == hoverRow ? ACCENT : MUTED);
                }
                GuiSprite.MULTIBLOCK_EMPTY.draw(g, x, y, tile - 1, tile - 1);
            }
        }
        drawControllerEdgeMarker(g);
        for (Cell c : visible) {
            if (isolate != null && !c.state().is(isolate)) continue;
            int x = gridX + c.localPos().getX() * tile;
            int y = gridY + c.localPos().getZ() * tile;
            boolean focus = c == selected || c == hovered || material != null && c.state().is(material);
            var cell = focus ? GuiSprite.MULTIBLOCK_SELECTED : GuiSprite.MULTIBLOCK_TILE;
            cell.draw(g, x, y, tile - 1, tile - 1);
            if (c.state().isAir()) {
                new Rect(x, y, tile - 1, tile - 1).label(g, font, "+", ACCENT);
            } else {
                var pose = g.pose();
                pose.pushPose();
                pose.translate(x, y, 0);
                float scale = (tile - 1) / 16F;
                pose.scale(scale, scale, 1);
                g.renderItem(c.state().getBlock().asItem().getDefaultInstance(), 0, 0);
                pose.popPose();
            }
            if (focus || c == controller) {
                g.renderOutline(x, y, tile - 1, tile - 1, focus ? ACCENT : CONTROLLER_MARK);
            }
        }
    }

    private void drawControllerEdgeMarker(GuiGraphics g) {
        var pos = recipe.controller();
        if (pos.getX() == 0) {
            int markerY = gridY + pos.getZ() * tile;
            g.fill(gridX - 3, markerY, gridX - 1, markerY + tile - 1, CONTROLLER_MARK);
        } else if (pos.getX() == recipe.sizeX() - 1) {
            int markerY = gridY + pos.getZ() * tile;
            g.fill(gridX + gridW + 1, markerY, gridX + gridW + 3, markerY + tile - 1, CONTROLLER_MARK);
        } else if (pos.getZ() == 0) {
            int markerX = gridX + pos.getX() * tile;
            g.fill(markerX, gridY - 3, markerX + tile - 1, gridY - 1, CONTROLLER_MARK);
        } else {
            int markerX = gridX + pos.getX() * tile;
            g.fill(markerX, gridY + gridH + 1, markerX + tile - 1, gridY + gridH + 3, CONTROLLER_MARK);
        }
    }

    private void drawLayers(GuiGraphics g, Font font, double x, double y, Cell hovered, Block material) {
        rail.draw(g, GuiSprite.MULTIBLOCK_RAIL);
        boolean compactRail = railInner.h() / recipe.sizeY() < 9;
        for (int i = 0; i < recipe.sizeY(); i++) {
            var row = layerRow(i);
            boolean included = mode.includes(i, layer);
            boolean current = mode != Mode.FULL && layer == i;
            boolean hoveredRow = row.contains(x, y) || hovered != null && hovered.localPos().getY() == i;
            row.draw(g, current ? GuiSprite.MULTIBLOCK_SELECTED : hoveredRow ? GuiSprite.MULTIBLOCK_HOVER
                    : included ? GuiSprite.MULTIBLOCK_ROW : GuiSprite.MULTIBLOCK_HIDDEN);
            int innerBottom = i > 0 ? row.bottom() - 1 : row.bottom();
            if (i > 0) {
                g.fill(row.x(), row.bottom() - 1, row.right(), row.bottom(), DIVIDER);
            }
            Block match = material != null ? material : isolate;
            if (current || match != null && containsMaterial(i, match)) {
                g.fill(row.x(), row.y(), row.x() + 2, innerBottom, ACCENT);
            }
            if (!compactRail) {
                new Rect(row.x() + 2, row.y(), row.w() - 2, innerBottom - row.y())
                        .label(g, font, String.valueOf(i + 1), current ? ACCENT : included ? INK : MUTED);
            }
        }
        for (Mode value : Mode.values()) {
            var tab = modeTab(value);
            tab.tab(g, font, modeLabel(value), mode == value, tab.contains(x, y));
        }
        down.button(g, PixelIcon.MINUS, false, down.contains(x, y), layer > 0);
        up.button(g, PixelIcon.PLUS, false, up.contains(x, y), layer < recipe.sizeY() - 1);
        layerLabel.draw(g, GuiSprite.MULTIBLOCK_LAYER);
        layerLabel.label(g, font, (layer + 1) + "/" + recipe.sizeY(), mode == Mode.FULL ? MUTED : INK);
    }

    private boolean containsMaterial(int layer, Block block) {
        for (Cell cell : recipe.cells()) {
            if (cell.localPos().getY() == layer && cell.state().is(block) && (!hideShell || !cell.shell())) {
                return true;
            }
        }
        return false;
    }

    private Component modeLabel(Mode value) {
        return tr(switch (value) {
            case FULL -> "mode.full";
            case UP_TO -> "mode.up_to";
            case SINGLE -> "mode.single";
        });
    }

    private Component modeTooltip(Mode value) {
        return tr(switch (value) {
            case FULL -> "tooltip.mode.full";
            case UP_TO -> "tooltip.mode.up_to";
            case SINGLE -> "tooltip.mode.single";
        });
    }

    public List<Component> getTooltip(double x, double y) {
        if (reset.contains(x, y)) return List.of(tr("tooltip.reset"));
        if (rotate.contains(x, y)) return List.of(tr("tooltip.auto"));
        if (shell.contains(x, y)) return List.of(tr("tooltip.shell"));
        if (plan.contains(x, y)) return List.of(tr("tooltip.plan"));
        if (help.contains(x, y)) {
            return List.of(tr("controls"), tr("tooltip.layer"), tr("tooltip.locate"), tr("tooltip.grid"));
        }
        if (y < view.y() && x < rail.right()) {
            if (projectionButton != null && projectionButton.contains(x, y)) {
                return List.of(Component.translatable(
                        MultiblockWorldProjection.isActiveFor(recipe)
                                ? "ae2lt.multiblock.projection.button_off"
                                : "ae2lt.multiblock.projection.hint"));
            }
            Rect badge = isolateBadge(Minecraft.getInstance().font);
            if (badge != null && badge.contains(x, y)) {
                return List.of(isolate.getName(), tr("tooltip.locate").withStyle(ChatFormatting.GRAY));
            }
            return List.of(recipe.title());
        }
        if (rail.contains(x, y) || down.contains(x, y) || up.contains(x, y) || layerLabel.contains(x, y)) {
            return List.of(tr("tooltip.layer"));
        }
        for (Mode value : Mode.values()) {
            if (modeTab(value).contains(x, y)) {
                return List.of(modeTooltip(value));
            }
        }
        if (view.contains(x, y)) {
            Cell c = pick(x, y);
            if (c == null) {
                return blueprint ? List.of(tr("tooltip.grid")) : List.of();
            }
            return List.of(c.state().isAir() ? tr("air") : c.state().getBlock().getName(),
                    c.role().copy().withStyle(ChatFormatting.AQUA), position(c), tr("click_for_details").withStyle(ChatFormatting.GRAY));
        }
        return panel.tooltip(x, y);
    }

    public Optional<SlotReference> getSlotUnderMouse(double x, double y) {
        return panel.slotAt(x, y);
    }

    public boolean inViewport(double x, double y) {
        return view.contains(x, y);
    }

    public boolean handleMouseClick(double x, double y, int button, boolean simulate) {
        if (simulate) {
            dragged = false;
        } else if (dragged) {
            dragged = false;
            return true;
        }
        if (button == 2) return view.contains(x, y);
        if (button != 0 || getSlotUnderMouse(x, y).isPresent()) return false;
        if (simulate) return frame.contains(x, y);

        Rect badge = isolateBadge(Minecraft.getInstance().font);
        if (projectionButton != null && projectionButton.contains(x, y)) {
            projectionAction.run();
        } else if (badge != null && badge.contains(x, y)) {
            isolate = null;
        } else if (reset.contains(x, y)) {
            camera.reset();
            autoRotate = hideShell = blueprint = false;
            mode = Mode.FULL;
            layer = recipe.sizeY() / 2;
            selected = null;
            refresh();
        } else if (rotate.contains(x, y)) {
            if (blueprint) {
                blueprint = false;
                if (selected != null && selected.state().isAir()) {
                    selected = null;
                    panel.update(visible, null);
                }
            }
            autoRotate = !autoRotate;
        } else if (shell.contains(x, y)) {
            hideShell = !hideShell;
            refresh();
        } else if (plan.contains(x, y)) {
            changeMode(Mode.SINGLE, !blueprint, selected == null ? layer : selected.localPos().getY());
        } else if (rail.contains(x, y)) {
            changeLayer(layerAt(x, y));
        } else if (up.contains(x, y) || down.contains(x, y)) {
            changeLayer(layer + (up.contains(x, y) ? 1 : -1));
        } else if (view.contains(x, y)) {
            autoRotate = false;
            selected = pick(x, y);
            if (selected == null) isolate = null;
            panel.update(visible, selected);
            return true;
        } else if (panel.backAt(x, y)) {
            selected = null;
            panel.update(visible, null);
        } else if (panel.materialAt(x, y) != null) {
            Block block = panel.materialAt(x, y);
            isolate = isolate == block ? null : block;
        } else {
            for (Mode value : Mode.values()) {
                if (modeTab(value).contains(x, y)) {
                    changeMode(value, value == Mode.SINGLE, selected == null ? layer : selected.localPos().getY());
                    clickSound();
                    return true;
                }
            }
            return panel.scrollTo(x, y);
        }
        clickSound();
        return true;
    }

    private static void clickSound() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK.value(), 1));
    }

    private void changeLayer(int next) {
        if (next >= 0 && next < recipe.sizeY()) {
            changeMode(mode == Mode.FULL ? Mode.SINGLE : mode, blueprint || mode == Mode.FULL, next);
        }
    }

    private void changeMode(Mode next, boolean grid, int index) {
        mode = next;
        layer = index;
        blueprint = grid;
        autoRotate = false;
        refresh();
    }

    public boolean handleMouseDragged(double x, double y, int button, double dx, double dy) {
        if (button == 0 && panel.scrollTo(x, y)) return true;
        if (!view.contains(x, y) || blueprint || button != 0 && button != 2) return false;
        dragged = true;
        autoRotate = false;
        if (button == 2 || Screen.hasShiftDown()) {
            camera.pan(dx, dy);
        } else {
            camera.rotate(dx * 0.8, dy * 0.8);
        }
        return true;
    }

    public boolean handleMouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (scrollY == 0) return false;
        if (rail.contains(x, y) || y >= down.y() && x < rail.right()
                || view.contains(x, y) && (blueprint || Screen.hasShiftDown())) {
            changeLayer(layer + (scrollY > 0 ? 1 : -1));
            return true;
        }
        if (view.contains(x, y)) {
            camera.zoom(x, y, scrollY);
            autoRotate = false;
            return true;
        }
        return panel.scroll(x, y, scrollY);
    }

    public int selectedLayer() {
        return layer;
    }

    public boolean hasExplicitLayerFilter() {
        return mode != Mode.FULL;
    }

    public ProjectionLayerMode projectionMode() {
        return switch (mode) {
            case FULL -> ProjectionLayerMode.AUTO_LAYER;
            case UP_TO -> ProjectionLayerMode.UP_TO;
            case SINGLE -> ProjectionLayerMode.SINGLE;
        };
    }

    public void tick() {
        if (autoRotate) camera.rotate(0.5, 0);
    }

    static MutableComponent tr(String key, Object... args) {
        return Component.translatable("jei.ae2lt.multiblock." + key, args);
    }

    static Component position(Cell c) {
        var p = c.localPos();
        return tr("position", p.getX() + 1, p.getY() + 1, p.getZ() + 1);
    }

    static void drawFit(GuiGraphics g, Font font, String value, int x, int y, int width, int color) {
        if (width <= 0) {
            return;
        }
        if (font.width(value) > width) {
            int ellipsis = font.width("...");
            value = width <= ellipsis ? "" : font.plainSubstrByWidth(value, width - ellipsis) + "...";
        }
        g.drawString(font, value, x, y, color, false);
    }

    public enum SlotKind {
        MATERIAL,
        SELECTED,
        ALTERNATIVE
    }

    public record SlotReference(SlotKind kind, int index) {
    }

    public interface SlotDelegate {
        int materialSlotCount();

        int alternativeSlotCount();

        void drawMaterialSlot(GuiGraphics guiGraphics, int index, int x, int y);

        void drawSelectedBlockSlot(GuiGraphics guiGraphics, Block block, int x, int y);

        void drawAlternativeSlot(GuiGraphics guiGraphics, int index, Block block, int x, int y);
    }

}
