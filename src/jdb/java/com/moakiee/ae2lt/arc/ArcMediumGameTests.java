package com.moakiee.ae2lt.arc;

import com.moakiee.ae2lt.arc.block.ArcConductorBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRayStep.StepKind;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector.CircuitStatus;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.arc.world.ArcTopologyHooks;
import com.moakiee.ae2lt.arc.world.WorldArcMediumClassifier;
import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_arc")
@PrefixGameTestTemplate(false)
public final class ArcMediumGameTests {
    private static WorldArcMediumClassifier.ProbeResult probe(GameTestHelper helper, Block block) {
        var level = helper.getLevel();
        var result = new WorldArcMediumClassifier.ProbeResult();
        WorldArcMediumClassifier.classify(level, helper.absolutePos(new BlockPos(2, 2, 2)),
                block.defaultBlockState(), ArcRecipeIndex.get(level), false, result);
        return result;
    }

    @GameTest(template = "empty", batch = "arc_medium")
    public static void tagsRespectWorkpiecesAndDevices(GameTestHelper helper) {
        var level = helper.getLevel();
        var recipes = ArcRecipeIndex.get(level);
        var bridge = probe(helper, Blocks.PURPLE_CONCRETE);
        helper.assertTrue(bridge.stepKind == StepKind.ALLOY_BRIDGE && bridge.resistance == 1 && bridge.coldGap == 1
                && ArcConductorBlock.isConductiveVisual(Blocks.PURPLE_CONCRETE.defaultBlockState(), level), "Bridge");
        var catalyst = probe(helper, Blocks.LIME_CONCRETE);
        helper.assertTrue(catalyst.stepKind == StepKind.CORE_CATALYST && catalyst.resistance == 1 && catalyst.coldGap == 0,
                "Catalyst");
        var blank = probe(helper, Blocks.WAXED_CUT_COPPER);
        helper.assertTrue(blank.stepKind == StepKind.BLANK && blank.coldGap == 0 && blank.resistance == 2
                && !WorldArcMediumClassifier.isConductiveState(Blocks.WAXED_CUT_COPPER.defaultBlockState(), recipes),
                "Exempt workpiece must not conduct or lose resistance");
        helper.assertTrue(!WorldArcMediumClassifier.isCatalyst(Blocks.CUT_COPPER.defaultBlockState(), recipes)
                && probe(helper, Blocks.CUT_COPPER).coldGap == 1
                && probe(helper, Blocks.WAXED_EXPOSED_CUT_COPPER).stepKind == StepKind.BLANK, "Next stage wins");
        helper.assertTrue(!WorldArcMediumClassifier.isConductiveState(ArcRegistration.ARC_STAND.get().defaultBlockState(), recipes)
                && probe(helper, ArcRegistration.ARC_SENSOR.get()).stepKind == StepKind.AIR, "Device rules");
        helper.assertTrue(probe(helper, Blocks.PURPUR_BLOCK).prismKind == ArcPrismKind.SLASH
                && probe(helper, Blocks.PURPUR_PILLAR).prismKind == ArcPrismKind.XU, "Default prism directions");
        helper.succeed();
    }

    private static ArcDischargerBlockEntity source(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, ArcRegistration.ARC_DISCHARGER.get().defaultBlockState());
        var source = (ArcDischargerBlockEntity) level.getBlockEntity(pos);
        source.configureLimits(80, 0, 24);
        source.setEnergy(80);
        source.setRedstoneMode(ArcDischargerBlockEntity.RedstoneMode.ALWAYS);
        level.setBlockAndUpdate(pos.east(), ArcRegistration.ARC_POSITIVE_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, Direction.EAST));
        return source;
    }

    @GameTest(template = "empty", batch = "arc_medium_network")
    public static void silentBridgeAndAdjacentCatalystChangeRealCircuit(GameTestHelper helper) {
        var level = helper.getLevel();
        var start = helper.absolutePos(new BlockPos(1, 2, 2));
        var middle = start.east(3);
        var end = start.east(5);
        level.setBlockAndUpdate(middle.above(), Blocks.LIME_CONCRETE.defaultBlockState());
        var generator = source(level, start);
        level.setBlockAndUpdate(end, ArcRegistration.ARC_NEGATIVE_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, Direction.WEST));
        for (int offset = 0; offset <= 5; offset++) {
            if (offset != 3) level.setBlockAndUpdate(start.east(offset).below(), ArcRegistration.ARC_CONDUCTOR.get().defaultBlockState());
        }
        helper.assertTrue(ArcTopologyHooks.resolveOwningDischarger(level, end) == null, "Return wire must start open");
        int silent = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        level.setBlock(middle.below(), Blocks.PURPLE_CONCRETE.defaultBlockState(), silent);
        helper.assertTrue(start.equals(ArcTopologyHooks.resolveOwningDischarger(level, end)), "Bridge did not close circuit");
        WorldArcTickManager.runArcTickNow(level, 210_000);
        helper.assertTrue(generator.getLastTickCost() == 3, "Existing catalyst must allow three-cell ignition");
        level.setBlock(middle, Blocks.MAGENTA_STAINED_GLASS.defaultBlockState(), silent);
        level.setBlock(middle.above(), Blocks.AIR.defaultBlockState(), silent);
        WorldArcTickManager.runArcTickNow(level, 210_001);
        helper.assertTrue(generator.getLastStatus() == CircuitStatus.NO_OPEN_PATH, "Glass must block only the ray");
        level.setBlock(middle, Blocks.AIR.defaultBlockState(), silent);
        WorldArcTickManager.runArcTickNow(level, 210_002);
        helper.assertTrue(generator.getLastStatus() == CircuitStatus.COLD_GAP_TOO_WIDE, "Stale catalyst");
        level.setBlock(middle.below(), Blocks.AIR.defaultBlockState(), silent);
        helper.assertTrue(ArcTopologyHooks.resolveOwningDischarger(level, end) == null, "Stale bridge");
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "arc_medium_prism")
    public static void taggedPillarReflectsAccordingToAxis(GameTestHelper helper) {
        var level = helper.getLevel();
        var start = helper.absolutePos(new BlockPos(2, 2, 5));
        var generator = source(level, start);
        var mirror = start.east(2);
        level.setBlockAndUpdate(start.east().north(), ArcRegistration.ARC_CONDUCTOR.get().defaultBlockState());
        level.setBlockAndUpdate(mirror.north(), ArcRegistration.ARC_NEGATIVE_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, Direction.SOUTH));
        var pillar = Blocks.PURPUR_PILLAR.defaultBlockState();
        level.setBlockAndUpdate(mirror, pillar.setValue(BlockStateProperties.AXIS, Direction.Axis.X));
        WorldArcTickManager.runArcTickNow(level, 220_000);
        helper.assertTrue(generator.getLastTickCost() == 1, "X must turn east to north");
        level.setBlockAndUpdate(mirror, pillar.setValue(BlockStateProperties.AXIS, Direction.Axis.Z));
        WorldArcTickManager.runArcTickNow(level, 220_001);
        helper.assertTrue(generator.getLastStatus() != CircuitStatus.FIRING, "Z must turn east away from receiver");
        helper.succeed();
    }
}
