package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import java.util.List;

import org.joml.Intersectionf;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;

/** Orthographic camera shared by the two recipe viewers. */
final class MultiblockCamera {
    private static final float DEPTH_SCALE = 0.1F;
    private final MultiblockStructureRecipe recipe;
    private final MultiblockPreviewControls.Rect view;
    private final float centerX;
    private final float centerY;
    private final float baseScale;
    private final float defaultYaw;
    private float yaw;
    private float pitch;
    private float zoom;
    private float panX;
    private float panY;

    MultiblockCamera(MultiblockStructureRecipe recipe, MultiblockPreviewControls.Rect view) {
        this.recipe = recipe;
        this.view = view;
        centerX = view.x() + view.w() * 0.5F;
        centerY = view.y() + view.h() * 0.5F;
        defaultYaw = defaultYaw(recipe);
        float diagonal = (float) Math.hypot(recipe.sizeX(), recipe.sizeZ());
        float projected = recipe.sizeY() * 0.91F + diagonal * 0.41F;
        baseScale = Math.min((view.w() - 10) / diagonal, (view.h() - 12) / projected);
        reset();
    }

    static float defaultYaw(MultiblockStructureRecipe recipe) {
        var controller = recipe.controller();
        if (controller.getX() == 0) {
            return 42F;
        }
        if (controller.getX() == recipe.sizeX() - 1) {
            return -42F;
        }
        if (controller.getZ() == 0) {
            return 142F;
        }
        return -38F;
    }

    void reset() {
        yaw = defaultYaw;
        pitch = 24;
        zoom = 1;
        panX = panY = 0;
    }

    void rotate(double dx, double dy) {
        yaw = Mth.wrapDegrees(yaw + (float) dx);
        pitch = Mth.clamp(pitch + (float) dy, -90, 90);
    }

    void pan(double dx, double dy) {
        float limit = baseScale * zoom * recipe.sizeY() * 0.65F;
        panX = Mth.clamp(panX + (float) dx, -limit, limit);
        panY = Mth.clamp(panY + (float) dy, -limit, limit);
    }

    void zoom(double x, double y, double delta) {
        float previous = zoom;
        zoom = Mth.clamp((float) (zoom * Math.exp(delta * 0.12)), 0.35F, 3.5F);
        pan((1 - zoom / previous) * (x - centerX - panX), (1 - zoom / previous) * (y - centerY - panY));
    }

    private void transform(PoseStack pose, float midY) {
        float scale = baseScale * zoom;
        pose.translate(centerX + panX, centerY + panY, 80);
        pose.scale(scale, -scale, scale);
        // Compress GUI depth without distorting the normals used for block lighting.
        pose.last().pose().scale(1, 1, DEPTH_SCALE);
        pose.mulPose(Axis.XP.rotationDegrees(pitch));
        pose.mulPose(Axis.YP.rotationDegrees(yaw));
        pose.translate(-recipe.sizeX() / 2F, -midY, -recipe.sizeZ() / 2F);
    }

    Cell pick(List<Cell> cells, float midY, Block isolate, double x, double y) {
        var pose = new PoseStack();
        transform(pose, midY);
        return nearest(cells, isolate, pose.last().pose().invert(), (float) x, (float) y);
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

    void draw(GuiGraphicsExtractor graphics, List<Cell> cells, float midY, Block isolate, Block highlight, Cell focus) {
        var blocks = new java.util.ArrayList<MultiblockPreviewPip.Block>(cells.size());
        for (var cell : cells) {
            if (cell.state().getRenderShape() != RenderShape.MODEL
                    || isolate != null && !cell.state().is(isolate)) continue;
            int color = cell.equals(focus) ? 0xB93EE8FF
                    : highlight != null && isolate == null && cell.state().is(highlight) ? 0x643EE8FF : 0;
            var pos = cell.localPos();
            blocks.add(new MultiblockPreviewPip.Block(cell.state(), pos.getX(), pos.getY(), pos.getZ(), color));
        }
        MultiblockPreviewPip.submit(graphics, view.x(), view.y(), view.w(), view.h(), baseScale * zoom,
                pitch, yaw, panX, panY, recipe.sizeX() / 2F, midY, recipe.sizeZ() / 2F, DEPTH_SCALE, blocks);
    }
}
