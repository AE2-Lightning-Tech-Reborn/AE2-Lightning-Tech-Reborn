package com.moakiee.ae2lt.logic.multiblock;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import com.moakiee.ae2lt.client.multiblock.MultiblockProjectionSpec;
import com.moakiee.ae2lt.client.multiblock.MultiblockWorldProjection;
import com.moakiee.ae2lt.client.multiblock.MultiblockWorldProjection.CellStatus;
import com.moakiee.ae2lt.client.multiblock.ProjectionLayerMode;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockScanner;
import com.moakiee.ae2lt.logic.craft.MatrixMultiblockTemplate;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockScanner;
import com.moakiee.ae2lt.logic.tianshu.TianshuMultiblockTemplate;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryStructure;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import org.junit.jupiter.api.Test;

class MultiblockSharedLogicTest {

    @Test
    void orientationMatchesAllThreeScannersInEveryHorizontalDirection() {
        var anchor = new BlockPos(120, 68, -45);

        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (var entry : MatrixMultiblockTemplate.entries()) {
                BlockPos expected = MatrixMultiblockScanner.worldPos(anchor, entry.localPos(), facing);
                BlockPos actual = MultiblockOrientation.worldPos(
                        anchor, MatrixMultiblockTemplate.CONTROLLER_LOCAL, entry.localPos(), Direction.EAST, facing);
                assertEquals(expected, actual,
                        "Matrix mismatch for local=" + entry.localPos() + " facing=" + facing);
            }

            for (int x = 0; x < TianshuMultiblockTemplate.SIZE; x++) {
                for (int y = 0; y < TianshuMultiblockTemplate.SIZE; y++) {
                    for (int z = 0; z < TianshuMultiblockTemplate.SIZE; z++) {
                        BlockPos local = new BlockPos(x, y, z);
                        BlockPos expected = TianshuMultiblockScanner.worldPos(anchor, local, facing);
                        BlockPos actual = MultiblockOrientation.worldPos(
                                anchor, TianshuMultiblockTemplate.CONTROLLER, local, Direction.WEST, facing);
                        assertEquals(expected, actual,
                                "Tianshu mismatch for local=" + local + " facing=" + facing);
                    }
                }
            }

            for (var cell : LargeFactoryStructure.cells()) {
                BlockPos expected = LargeFactoryStructure.worldPosition(anchor, cell.localPosition(), facing);
                BlockPos actual = MultiblockOrientation.worldPos(
                        anchor, LargeFactoryStructure.CONTROLLER, cell.localPosition(), Direction.NORTH, facing);
                assertEquals(expected, actual,
                        "LargeFactory mismatch for local=" + cell.localPosition() + " facing=" + facing);
            }
        }
    }

    @Test
    void freehandProjectionExtendsAwayFromPlayerAndRestsFlushOnGround() {
        var base = new BlockPos(10, 64, 20);
        var matrixSpec = new MultiblockProjectionSpec(
                ResourceLocation.fromNamespaceAndPath("ae2lt", "matrix_test"),
                Blocks.IRON_BLOCK, HorizontalDirectionalBlock.FACING, Direction.EAST, false,
                ProjectionLayerMode.AUTO_LAYER);
        var tianshuSpec = new MultiblockProjectionSpec(
                ResourceLocation.fromNamespaceAndPath("ae2lt", "tianshu_test"),
                Blocks.IRON_BLOCK, HorizontalDirectionalBlock.FACING, Direction.WEST, false,
                ProjectionLayerMode.AUTO_LAYER);
        var factorySpec = new MultiblockProjectionSpec(
                ResourceLocation.fromNamespaceAndPath("ae2lt", "factory_test"),
                Blocks.IRON_BLOCK, HorizontalDirectionalBlock.FACING, Direction.NORTH, true,
                ProjectionLayerMode.AUTO_LAYER);

        for (Direction playerFacing : Direction.Plane.HORIZONTAL) {
            assertForwardAndFlush(matrixSpec, base, MatrixMultiblockTemplate.CONTROLLER_LOCAL,
                    new BlockPos(3, 5, 3), playerFacing, "matrix");
            assertForwardAndFlush(tianshuSpec, base, TianshuMultiblockTemplate.CONTROLLER,
                    new BlockPos(3, 3, 3), playerFacing, "tianshu");
            assertForwardAndFlush(factorySpec, base, LargeFactoryStructure.CONTROLLER,
                    LargeFactoryStructure.CORE, playerFacing, "factory");
        }
    }

    private static void assertForwardAndFlush(
            MultiblockProjectionSpec spec,
            BlockPos base,
            BlockPos controllerLocal,
            BlockPos interiorLocal,
            Direction playerFacing,
            String name) {
        BlockPos anchor = spec.freehandAnchor(base, controllerLocal);
        Direction facing = spec.placementFacing(playerFacing);
        BlockPos bottomWorld = spec.worldPos(anchor, controllerLocal, new BlockPos(0, 0, 0), facing);
        assertEquals(base.getY(), bottomWorld.getY(), name + " bottom layer must rest flush on base Y");

        BlockPos interiorWorld = spec.worldPos(anchor, controllerLocal, interiorLocal, facing);
        int dot = (interiorWorld.getX() - anchor.getX()) * playerFacing.getStepX()
                + (interiorWorld.getZ() - anchor.getZ()) * playerFacing.getStepZ();
        assertTrue(dot > 0, name + " must extend away from playerFacing=" + playerFacing);
    }

    @Test
    void cellClassificationAndAutoLayerProgressionHandleOptionalAirAndWrongBlocks() {
        var requiredAlternatives = List.of(Blocks.IRON_BLOCK, Blocks.GOLD_BLOCK);
        assertEquals(CellStatus.SATISFIED,
                MultiblockWorldProjection.classifyCell(Blocks.GOLD_BLOCK, false, false, requiredAlternatives, false));
        assertEquals(CellStatus.MISSING_REQUIRED,
                MultiblockWorldProjection.classifyCell(Blocks.AIR, true, false, requiredAlternatives, false));
        assertEquals(CellStatus.WRONG_BLOCK,
                MultiblockWorldProjection.classifyCell(Blocks.STONE, false, false, requiredAlternatives, false));

        var optionalPatternBay = List.of(Blocks.AIR, Blocks.DIAMOND_BLOCK);
        // Optional air slot: empty is valid, wrong solid is flagged, valid block is satisfied.
        assertEquals(CellStatus.SATISFIED,
                MultiblockWorldProjection.classifyCell(Blocks.AIR, true, true, optionalPatternBay, false));
        assertEquals(CellStatus.WRONG_BLOCK,
                MultiblockWorldProjection.classifyCell(Blocks.STONE, false, true, optionalPatternBay, false));
        assertEquals(CellStatus.SATISFIED,
                MultiblockWorldProjection.classifyCell(Blocks.DIAMOND_BLOCK, false, true, optionalPatternBay, false));

        // Optional example slot (e.g. Matrix (1,1,1) example pattern storage): prompts until one exists elsewhere.
        assertEquals(CellStatus.MISSING_OPTIONAL_EXAMPLE,
                MultiblockWorldProjection.classifyCell(Blocks.AIR, true, false, optionalPatternBay, false));
        assertEquals(CellStatus.SATISFIED,
                MultiblockWorldProjection.classifyCell(Blocks.AIR, true, false, optionalPatternBay, true));

        // Auto layer advances from lowest incomplete layer and returns -1 when all complete.
        assertEquals(0, MultiblockWorldProjection.lowestIncompleteLayer(11, y -> y >= 0));
        assertEquals(3, MultiblockWorldProjection.lowestIncompleteLayer(11, y -> y == 3 || y == 7));
        assertEquals(-1, MultiblockWorldProjection.lowestIncompleteLayer(11, y -> false));
    }

    @Test
    void buildOrderAndPositionFormattingAndModeCycleAreDeterministic() {
        var positions = new java.util.ArrayList<>(List.of(
                new BlockPos(2, 2, 2),
                new BlockPos(0, 0, 2),
                new BlockPos(1, 0, 0),
                new BlockPos(1, 1, 1)));
        positions.sort(MultiblockAutoBuildSupport.buildOrder(new BlockPos(1, 1, 0)));
        assertEquals(new BlockPos(1, 0, 0), positions.get(0));
        assertEquals(new BlockPos(0, 0, 2), positions.get(1));
        assertEquals(new BlockPos(1, 1, 1), positions.get(2));
        assertEquals(new BlockPos(2, 2, 2), positions.get(3));

        var formatted = MultiblockAutoBuildSupport.describePositions(List.of(
                new BlockPos(1, 2, 3),
                new BlockPos(4, 5, 6),
                new BlockPos(7, 8, 9),
                new BlockPos(10, 11, 12),
                new BlockPos(13, 14, 15))).getString();
        assertEquals("[1, 2, 3], [4, 5, 6], [7, 8, 9], [10, 11, 12], ...", formatted);

        assertEquals(ProjectionLayerMode.FULL, ProjectionLayerMode.AUTO_LAYER.nextCycle());
        assertEquals(ProjectionLayerMode.UP_TO, ProjectionLayerMode.FULL.nextCycle());
        assertEquals(ProjectionLayerMode.SINGLE, ProjectionLayerMode.UP_TO.nextCycle());
        assertEquals(ProjectionLayerMode.AUTO_LAYER, ProjectionLayerMode.SINGLE.nextCycle());
    }
}
