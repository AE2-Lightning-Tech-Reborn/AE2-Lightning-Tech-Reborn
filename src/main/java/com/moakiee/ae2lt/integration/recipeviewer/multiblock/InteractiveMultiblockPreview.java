package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import static com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewControls.*;

import java.util.List;
import java.util.Optional;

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

    private final MultiblockStructureRecipe recipe;
    private final Rect frame;
    private final Rect view;
    private final Rect rail;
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
    private final int tile;
    private final int gridX;
    private final int gridY;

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
        this.recipe = recipe;
        frame = new Rect(0, 0, width, height);
        view = new Rect(4, 23, width - 150, height - 50);
        rail = new Rect(view.right() + 2, view.y(), 18, view.h());
        int barY = view.bottom() + 3;
        up = new Rect(rail.right() - 18, barY, 18, 20);
        int gap = 2;
        int labelWidth = 37;
        layerLabel = new Rect(up.x() - gap - labelWidth, barY, labelWidth, up.h());
        down = new Rect(layerLabel.x() - gap - up.w(), barY, up.w(), up.h());
        reset = new Rect(rail.right() + 4, barY, 22, 20);
        rotate = new Rect(reset.x() + 24, barY, 22, 20);
        shell = new Rect(rotate.x() + 24, barY, 22, 20);
        plan = new Rect(shell.x() + 24, barY, 22, 20);
        help = new Rect(plan.x() + 24, barY, 22, 20);
        controller = recipe.cells().stream().filter(c -> c.localPos().equals(recipe.controller())).findFirst().orElseThrow();
        camera = new MultiblockCamera(recipe, view);
        panel = new MultiblockPartsPanel(recipe, slots, new Rect(reset.x(), view.y(), help.right() - reset.x(), view.h()));
        tile = Math.min((view.w() - 22) / recipe.sizeX(), (view.h() - 19) / recipe.sizeZ());
        gridX = view.x() + (view.w() - tile * recipe.sizeX()) / 2 + 3;
        gridY = view.y() + (view.h() - tile * recipe.sizeZ()) / 2 + 5;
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
        int stride = (down.x() - view.x()) / 3;
        return new Rect(view.x() + value.ordinal() * stride, down.y(), stride - 2, 20);
    }

    private Rect layerRow(int index) {
        int y = rail.y() + rail.h() * (recipe.sizeY() - index - 1) / recipe.sizeY();
        int bottom = rail.y() + rail.h() * (recipe.sizeY() - index) / recipe.sizeY();
        return new Rect(rail.x(), y, rail.w(), bottom - y);
    }

    private int layerAt(double x, double y) {
        for (int i = 0; i < recipe.sizeY(); i++) {
            if (layerRow(i).contains(x, y)) {
                return i;
            }
        }
        return -1;
    }

    private Cell pick(double x, double y) {
        if (!view.contains(x, y)) {
            return null;
        }
        if (!blueprint) {
            return camera.pick(visible, midY(), isolate, x, y);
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
        frame.fill(g, PANEL);
        g.renderOutline(0, 0, frame.w(), frame.h(), EDGE);
        g.fill(1, 1, frame.w() - 1, 2, LIGHT);
        drawHeader(g, font);
        view.inset(g, SURFACE);
        enableLocalScissor(g, view.x() + 1, view.y() + 1, view.right() - 1, view.bottom() - 1);
        try {
            if (blueprint) {
                drawPlan(g, font, hovered, material);
            } else {
                drawModel(g, font, hovered, material);
            }
        } finally {
            g.disableScissor();
        }
        drawLayers(g, font, x, y, hovered, material);
        panel.draw(g, font, x, y, hovered, isolate, mode, hideShell);
        drawTools(g, x, y);
    }

    private void drawHeader(GuiGraphics g, Font font) {
        g.renderItem(controller.state().getBlock().asItem().getDefaultInstance(), 5, 4);
        String size = recipe.sizeX() + " × " + recipe.sizeY() + " × " + recipe.sizeZ();
        int sizeX = rail.right() - font.width(size) - 1;
        drawFit(g, font, recipe.title().getString(), 25, 8, sizeX - 29, INK);
        g.drawString(font, size, sizeX, 8, MUTED, false);
    }

    private void drawTools(GuiGraphics g, double x, double y) {
        reset.button(g, PixelIcon.RESET_VIEW, false, reset.contains(x, y), true);
        rotate.button(g, autoRotate ? PixelIcon.PAUSE : PixelIcon.PLAY, autoRotate, rotate.contains(x, y), true);
        shell.button(g, hideShell ? PixelIcon.SHELL_HIDDEN : PixelIcon.SHELL, hideShell, shell.contains(x, y), true);
        plan.button(g, PixelIcon.PLAN, blueprint, plan.contains(x, y), true);
        help.background(g, false, help.contains(x, y));
        Icon.HELP.getBlitter().dest(help.x() + 3, help.y() + 1).blit(g);
    }

    private void drawModel(GuiGraphics g, Font font, Cell hovered, Block material) {
        camera.draw(g, visible, midY(), isolate, material, hovered != null ? hovered : selected);
        if (isolate != null) {
            String text = panel.name(isolate);
            var pose = g.pose();
            pose.pushPose();
            pose.translate(0, 0, 160);
            g.fill(view.x() + 5, view.y() + 5, view.x() + 13 + font.width(text), view.y() + 18, LIGHT);
            g.drawString(font, text, view.x() + 9, view.y() + 8, ACCENT, false);
            pose.popPose();
        }
    }

    private void drawPlan(GuiGraphics g, Font font, Cell hovered, Block material) {
        for (int col = 0; col < recipe.sizeX(); col++) {
            int x = gridX + col * tile;
            new Rect(x, gridY - 11, tile, 10).label(g, font, String.valueOf(col + 1), ACCENT);
            for (int row = 0; row < recipe.sizeZ(); row++) {
                int y = gridY + row * tile;
                if (col == 0) {
                    new Rect(x - 10, y, 9, tile).label(g, font, String.valueOf(row + 1), ACCENT);
                }
                g.fill(x, y, x + tile - 1, y + tile - 1, 0xFFD2D5E0);
            }
        }
        int marker = recipe.controller().getX() == 0 ? gridX - 2 : gridX + recipe.sizeX() * tile;
        int markerY = gridY + recipe.controller().getZ() * tile;
        g.fill(marker, markerY, marker + 1, markerY + tile - 1, 0xFFBD6812);
        for (Cell c : visible) {
            if (isolate != null && !c.state().is(isolate)) continue;
            int x = gridX + c.localPos().getX() * tile;
            int y = gridY + c.localPos().getZ() * tile;
            boolean focus = c == selected || c == hovered || material != null && c.state().is(material);
            g.fill(x, y, x + tile - 1, y + tile - 1, focus ? SELECTED : 0xFFF5F5FA);
            if (c.state().isAir()) {
                new Rect(x, y, tile, tile).label(g, font, "+", ACCENT);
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
                g.renderOutline(x, y, tile - 1, tile - 1, focus ? ACCENT : 0xFFBD6812);
            }
        }
    }

    private void drawLayers(GuiGraphics g, Font font, double x, double y, Cell hovered, Block material) {
        for (int i = 0; i < recipe.sizeY(); i++) {
            var row = layerRow(i);
            boolean current = mode != Mode.FULL && layer == i;
            boolean focus = current || hovered != null && hovered.localPos().getY() == i;
            int background = mode.includes(i, layer) ? SURFACE : 0xFFB8BACA;
            row.fill(g, focus ? SELECTED : row.contains(x, y) ? LIGHT : background);
            g.fill(row.x(), row.bottom() - 1, row.right(), row.bottom(), 0xFFABADBF);
            row.label(g, font, String.valueOf(i + 1), INK);
            Block match = material != null ? material : isolate;
            if (current || match != null && containsMaterial(i, match)) {
                g.fill(row.x(), row.y(), row.x() + 2, row.bottom() - 1, ACCENT);
            }
        }
        for (Mode value : Mode.values()) {
            var tab = modeTab(value);
            tab.tab(g, font, modeLabel(value), mode == value, tab.contains(x, y));
        }
        down.button(g, PixelIcon.MINUS, false, down.contains(x, y), layer > 0);
        up.button(g, PixelIcon.PLUS, false, up.contains(x, y), layer < recipe.sizeY() - 1);
        layerLabel.inset(g, SURFACE);
        layerLabel.label(g, font, (layer + 1) + "/" + recipe.sizeY(), INK);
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

    public List<Component> getTooltip(double x, double y) {
        if (reset.contains(x, y)) return List.of(tr("tooltip.reset"));
        if (rotate.contains(x, y)) return List.of(tr("tooltip.auto"));
        if (shell.contains(x, y)) return List.of(tr("tooltip.shell"));
        if (plan.contains(x, y)) return List.of(tr("tooltip.plan"));
        if (help.contains(x, y)) {
            return List.of(recipe.title(), tr("controls"), tr("tooltip.layer"), tr("tooltip.locate"), tr("tooltip.grid"));
        }
        if (y < view.y() && x < rail.right()) return List.of(recipe.title());
        if (down.contains(x, y) || up.contains(x, y) || layerLabel.contains(x, y)) {
            return List.of(tr("tooltip.layer"));
        }
        for (Mode value : Mode.values()) {
            if (modeTab(value).contains(x, y)) {
                return List.of(modeLabel(value), tr("tooltip.layer_mode"));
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

        if (reset.contains(x, y)) {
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
        if (font.width(value) > width) {
            value = font.plainSubstrByWidth(value, width - font.width("...")) + "...";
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
