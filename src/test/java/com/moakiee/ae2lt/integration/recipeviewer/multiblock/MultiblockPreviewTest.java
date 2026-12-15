package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.joml.Matrix4f;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview.Layout;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview.Mode;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewControls.Rect;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;

class MultiblockPreviewTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void cumulativeViewIncludesTheChosenLayer() {
        assertTrue(Mode.FULL.includes(10, 0));
        assertTrue(Mode.UP_TO.includes(0, 5));
        assertTrue(Mode.UP_TO.includes(5, 5));
        assertFalse(Mode.UP_TO.includes(6, 5));
        assertFalse(Mode.SINGLE.includes(4, 5));
        assertTrue(Mode.SINGLE.includes(5, 5));
        assertFalse(Mode.SINGLE.includes(6, 5));
    }

    @Test
    void firstSolidHitRespectsMaterialIsolationAndIgnoresOptionalAir() {
        var front = cell(Blocks.GLASS, 2);
        var back = cell(Blocks.STONE, 0);
        var cells = List.of(back, front, cell(Blocks.AIR, 3));
        var inverse = new Matrix4f();
        assertSame(front, MultiblockCamera.nearest(cells, null, inverse, 0.5F, 0.5F));
        assertSame(back, MultiblockCamera.nearest(cells, Blocks.STONE, inverse, 0.5F, 0.5F));
        assertNull(MultiblockCamera.nearest(cells, null, inverse, 1.2F, 0.5F));
    }

    @Test
    void obliqueViewRejectsEmptyCornersOfProjectedBounds() {
        var cells = List.of(cell(Blocks.STONE, 0));
        var inverse = new Matrix4f().rotateX(0.5F).rotateY(0.75F).translate(-0.5F, -0.5F, -0.5F).invert();
        assertNull(MultiblockCamera.nearest(cells, null, inverse, 0.68F, 0.7F));
        assertEquals(cells.getFirst(), MultiblockCamera.nearest(cells, null, inverse, 0, 0));
    }

    @Test
    void layoutKeepsRegionsAlignedAndDisjointAcrossHeights() {
        for (int height : new int[] { InteractiveMultiblockPreview.DEFAULT_HEIGHT, 240, 300 }) {
            Layout layout = Layout.compute(InteractiveMultiblockPreview.DEFAULT_WIDTH, height);
            assertEquals(layout.view().y(), layout.rail().y());
            assertEquals(layout.view().y(), layout.panel().y());
            assertEquals(layout.view().bottom(), layout.rail().bottom());
            assertEquals(layout.view().bottom(), layout.panel().bottom());

            assertEquals(layout.view().x(), layout.modeFull().x());
            assertEquals(layout.rail().right(), layout.up().right());
            assertEquals(layout.panel().x(), layout.reset().x());
            assertEquals(layout.panel().right(), layout.help().right());
            assertEquals(layout.frame().w() - layout.view().x(), layout.panel().right());
            assertEquals(layout.frame().h() - layout.view().x(), layout.help().bottom());

            List<Rect> bottomRow = List.of(
                    layout.modeFull(), layout.modeUpTo(), layout.modeSingle(),
                    layout.down(), layout.layerLabel(), layout.up(),
                    layout.reset(), layout.rotate(), layout.shell(), layout.plan(), layout.help());
            for (int i = 0; i < bottomRow.size(); i++) {
                Rect current = bottomRow.get(i);
                assertTrue(current.w() > 0 && current.h() > 0);
                assertTrue(current.y() > layout.view().bottom());
                if (i > 0) {
                    assertTrue(bottomRow.get(i - 1).right() < current.x(),
                            "Controls should stay separated without overlapping at index " + i);
                }
            }
        }
    }

    @Test
    void largeFactoryCameraFacesNorthControllerAndHandlesCompact3x3x3Bounds() {
        var cells = List.of(
                cell(Blocks.IRON_BLOCK, 1, 1, 0),
                cell(Blocks.GOLD_BLOCK, 1, 1, 1),
                cell(Blocks.STONE, 1, 1, 2));
        var factory = MultiblockStructureRecipe.create(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("ae2lt", "large_overload_factory"),
                Component.literal("Large Factory"),
                3, 3, 3,
                new BlockPos(1, 1, 0),
                cells,
                List.of(
                        MultiblockStructureRecipe.MaterialSpec.of(Blocks.IRON_BLOCK),
                        MultiblockStructureRecipe.MaterialSpec.of(Blocks.GOLD_BLOCK),
                        MultiblockStructureRecipe.MaterialSpec.of(Blocks.STONE)));

        // Controller at Z=0 faces North (-Z), so defaultYaw must rotate -Z toward the viewer (+Z).
        float yaw = MultiblockCamera.defaultYaw(factory);
        double rotatedFrontZ = -Math.cos(Math.toRadians(yaw));
        assertTrue(rotatedFrontZ > 0.5, "North controller must face viewer at defaultYaw=" + yaw);

        // Matrix (X=6) and Tianshu (X=0) keep their exact original default yaw values.
        var tianshu = MultiblockStructureRecipe.create(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("ae2lt", "tianshu"),
                Component.literal("Tianshu"), 7, 7, 7, new BlockPos(0, 3, 3),
                List.of(cell(Blocks.IRON_BLOCK, 0, 3, 3)),
                List.of(MultiblockStructureRecipe.MaterialSpec.of(Blocks.IRON_BLOCK)));
        var matrix = MultiblockStructureRecipe.create(
                net.minecraft.resources.Identifier.fromNamespaceAndPath("ae2lt", "matrix"),
                Component.literal("Matrix"), 7, 7, 7, new BlockPos(6, 3, 3),
                List.of(cell(Blocks.IRON_BLOCK, 6, 3, 3)),
                List.of(MultiblockStructureRecipe.MaterialSpec.of(Blocks.IRON_BLOCK)));
        assertEquals(42F, MultiblockCamera.defaultYaw(tianshu));
        assertEquals(-42F, MultiblockCamera.defaultYaw(matrix));

        // Compact 3-layer bounds: layers 0, 1, 2 are all reachable and layer 1 includes the center & controller.
        assertTrue(Mode.SINGLE.includes(0, 0));
        assertTrue(Mode.SINGLE.includes(1, 1));
        assertTrue(Mode.SINGLE.includes(2, 2));
        assertFalse(Mode.SINGLE.includes(2, 1));
        assertTrue(Mode.UP_TO.includes(0, 1));
        assertTrue(Mode.UP_TO.includes(1, 1));
        assertFalse(Mode.UP_TO.includes(2, 1));
    }

    private static Cell cell(Block block, int z) {
        return cell(block, 0, 0, z);
    }

    private static Cell cell(Block block, int x, int y, int z) {
        return new Cell(new BlockPos(x, y, z), block.defaultBlockState(), Component.empty(), List.of(block),
                List.of(), false);
    }
}
