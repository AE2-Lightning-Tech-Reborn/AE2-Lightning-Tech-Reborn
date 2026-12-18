package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import java.util.List;
import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.level.block.Block;

final class MultiblockCamera {
    private final LdlibMultiblockScene scene;
    private final MultiblockPreviewControls.Rect view;
    private double mouseX;
    private double mouseY;

    MultiblockCamera(MultiblockStructureRecipe recipe, MultiblockPreviewControls.Rect view) {
        this.view = view;
        this.scene = new LdlibMultiblockScene(recipe, Math.max(1, view.w() - 2), Math.max(1, view.h() - 2));
    }

    void reset() {
        scene.resetCamera();
    }

    void rotate(double dx, double dy) {
        scene.drag(0, dx, dy);
    }

    void pan(double dx, double dy) {
        scene.drag(2, dx, dy);
    }

    void zoom(double x, double y, double delta) {
        scene.scroll(delta);
    }

    Cell pick(List<Cell> cells, float midY, Block isolate, double x, double y) {
        mouseX = x;
        mouseY = y;
        Cell hit = scene.pick();
        return hit != null && cells.contains(hit) && (isolate == null || hit.state().is(isolate)) ? hit : null;
    }

    static Cell nearest(List<Cell> cells, Block isolate, Matrix4f inverse, float x, float y) {
        var origin = inverse.transformPosition(new Vector3f(x, y, 200));
        var direction = inverse.transformDirection(new Vector3f(0, 0, -1)).normalize();
        var hit = new Vector2f();
        float nearest = Float.POSITIVE_INFINITY;
        Cell result = null;
        for (var cell : cells) {
            if (cell.state().isAir() || isolate != null && !cell.state().is(isolate)) {
                continue;
            }
            var p = cell.localPos();
            if (Intersectionf.intersectRayAab(origin.x, origin.y, origin.z, direction.x, direction.y, direction.z,
                    p.getX(), p.getY(), p.getZ(), p.getX() + 1, p.getY() + 1, p.getZ() + 1, hit)
                    && hit.x < nearest) {
                nearest = hit.x;
                result = cell;
            }
        }
        return result;
    }

    void draw(GuiGraphics graphics, List<Cell> cells, float midY, Block isolate, Block highlight, Cell focus) {
        var positions = cells.stream()
                .filter(cell -> isolate == null || cell.state().is(isolate))
                .map(Cell::localPos)
                .toList();
        scene.focus(focus, highlight);
        scene.render(graphics, view.x() + 1, view.y() + 1,
                Math.max(1, view.w() - 2), Math.max(1, view.h() - 2), mouseX, mouseY,
                positions.hashCode(), positions, scene.yaw(), scene.pitch());
    }
}
