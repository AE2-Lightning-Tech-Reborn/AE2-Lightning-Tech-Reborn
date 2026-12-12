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

import com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview.Mode;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.fml.loading.LoadingModList;

class MultiblockPreviewTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), Map.of());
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

    private static Cell cell(Block block, int z) {
        return new Cell(new BlockPos(0, 0, z), block.defaultBlockState(), Component.empty(), List.of(block),
                List.of(), false);
    }
}
