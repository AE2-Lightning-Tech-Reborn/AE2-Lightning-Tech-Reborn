package com.moakiee.ae2lt.arc;

import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.core.definitions.AEParts;
import com.moakiee.ae2lt.arc.block.ArcBlankBlock;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.block.ArcFirmamentCoreBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcSequencerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcBlankState;
import com.moakiee.ae2lt.arc.engine.ArcProgress;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipeAccess;
import com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipes;
import appeng.api.stacks.AEItemKey;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.arc.world.WorldArcSavedData;
import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * End-to-end Minecraft 1.21.1 / NeoForge GameTestServer suite for World Arc Processing.
 */
@GameTestHolder("ae2lt_arc")
@PrefixGameTestTemplate(false)
public final class ArcProcessingGameTests {

    private static long nextManualArcTick = 100_000L;

    private static void stepArc(ServerLevel level) {
        WorldArcTickManager.runArcTickNow(level, nextManualArcTick++);
    }

    private static void check(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError(msg);
        }
    }

    private static ArcDischargerBlockEntity placeDischarger(
            GameTestHelper helper, BlockPos rel, int maxE, int charge, int maxP
    ) {
        BlockPos abs = helper.absolutePos(rel);
        helper.getLevel().setBlockAndUpdate(abs, ArcRegistration.ARC_DISCHARGER.get().defaultBlockState());
        ArcDischargerBlockEntity be = (ArcDischargerBlockEntity) helper.getLevel().getBlockEntity(abs);
        check(be != null, "Missing ArcDischargerBlockEntity at " + rel);
        be.configureLimits(maxE, charge, maxP);
        be.setEnergy(maxE);
        be.setRedstoneMode(ArcDischargerBlockEntity.RedstoneMode.ALWAYS);
        return be;
    }

    private static void wire(GameTestHelper helper, BlockPos a, BlockPos b) {
        ServerLevel level = helper.getLevel();
        int x = a.getX(), y = a.getY(), z = a.getZ();
        while (x != b.getX() || y != b.getY() || z != b.getZ()) {
            BlockPos p = helper.absolutePos(new BlockPos(x, y, z));
            if (level.getBlockState(p).isAir()) {
                level.setBlockAndUpdate(p, ArcRegistration.ARC_CONDUCTOR.get().defaultBlockState());
            }
            if (x != b.getX()) x += Integer.signum(b.getX() - x);
            else if (y != b.getY()) y += Integer.signum(b.getY() - y);
            else z += Integer.signum(b.getZ() - z);
        }
        BlockPos end = helper.absolutePos(b);
        if (level.getBlockState(end).isAir()) {
            level.setBlockAndUpdate(end, ArcRegistration.ARC_CONDUCTOR.get().defaultBlockState());
        }
    }

    private static void placePos(GameTestHelper helper, BlockPos rel, Direction facing) {
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(rel),
                ArcRegistration.ARC_POSITIVE_ELECTRODE.get().defaultBlockState().setValue(ArcElectrodeBlock.FACING, facing));
    }

    private interface ArcGate {
        void open(boolean enabled);
    }

    private static ArcGate gate(GameTestHelper helper, BlockPos rel, Direction facing,
                                boolean redstone, boolean enabled) {
        var level = helper.getLevel();
        var pos = helper.absolutePos(rel);
        ArcGate gate;
        placePos(helper, rel, facing);
        if (redstone) {
            level.setBlockAndUpdate(pos.relative(facing), ArcRegistration.ARC_BREAKER.get().defaultBlockState());
            gate = open -> level.setBlockAndUpdate(pos.relative(facing).above(),
                    open ? Blocks.AIR.defaultBlockState() : Blocks.REDSTONE_BLOCK.defaultBlockState());
        } else {
            gate = open -> level.setBlockAndUpdate(pos.relative(facing),
                    open ? Blocks.AIR.defaultBlockState() : ArcRegistration.ARC_INSULATOR.get().defaultBlockState());
        }
        gate.open(enabled);
        return gate;
    }

    private static void placeNeg(GameTestHelper helper, BlockPos rel, Direction facing) {
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(rel),
                ArcRegistration.ARC_NEGATIVE_ELECTRODE.get().defaultBlockState().setValue(ArcElectrodeBlock.FACING, facing));
    }

    @GameTest(template = "empty", batch = "arc_sequencer_clock", timeoutTicks = 640)
    public static void sequencerPulseDrivesRepeaterAndSameBeatDischarge(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos source = new BlockPos(3, 2, 4);
        var discharger = placeDischarger(helper, source, 80, 0, 24);
        discharger.setRedstoneMode(ArcDischargerBlockEntity.RedstoneMode.HIGH);
        placePos(helper, source.east(), Direction.EAST);
        placeNeg(helper, source.east(4), Direction.WEST);
        wire(helper, source.below(), source.east(4).below());

        BlockPos emitter = discharger.getBlockPos().north();
        BlockPos repeater = emitter.east();
        level.setBlockAndUpdate(repeater.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(repeater, Blocks.REPEATER.defaultBlockState().setValue(RepeaterBlock.FACING, Direction.WEST));
        level.setBlockAndUpdate(emitter, ArcRegistration.ARC_SEQUENCER.get().defaultBlockState());
        var sequencer = (ArcSequencerBlockEntity) level.getBlockEntity(emitter);
        int interval = ArcProcessingConfig.arcTickInterval();
        long firstBeat = level.getGameTime() / interval + 1;
        long startDelay = firstBeat * interval - level.getGameTime();
        int skipped = Math.floorMod(firstBeat + 2, 3);
        ArcSchedule cycle = ArcSchedule.cycle(3, 0b111 ^ (1 << skipped));
        sequencer.setOutputFaceMask((1 << Direction.EAST.get3DDataValue()) | (1 << Direction.SOUTH.get3DDataValue()));
        sequencer.setSchedule(cycle.withMode(ArcSchedule.Mode.CYCLE_PULSE));
        var restored = new ArcSequencerBlockEntity(emitter, sequencer.getBlockState());
        restored.loadWithComponents(sequencer.saveWithoutMetadata(level.registryAccess()), level.registryAccess());
        check(restored.getSchedule().equals(sequencer.getSchedule()), "Pulse schedule lost on save");
        check(restored.getOutputFaceMask() == sequencer.getOutputFaceMask(), "Output faces lost on save");

        BlockPos steady = emitter.north(2);
        level.setBlockAndUpdate(steady, ArcRegistration.ARC_SEQUENCER.get().defaultBlockState());
        ((ArcSequencerBlockEntity) level.getBlockEntity(steady)).setSchedule(cycle);
        int lastSample = 2 * interval + 4;
        for (int offset = 1; offset <= lastSample; offset++) {
            int elapsed = offset;
            helper.runAfterDelay(startDelay + elapsed, () -> {
                boolean high = elapsed == 1 || elapsed == interval + 1;
                boolean delayed = elapsed == 2 || elapsed == 3 || elapsed == interval + 2 || elapsed == interval + 3;
                check(level.getSignal(emitter, Direction.WEST) == (high ? 15 : 0), "Pulse width at +" + elapsed);
                check(level.getSignal(emitter, Direction.EAST) == 0, "Disabled output face powered");
                check(level.getBlockState(repeater).getValue(RepeaterBlock.POWERED) == delayed, "Repeater at +" + elapsed);
                check(level.getSignal(steady, Direction.WEST) == (elapsed <= 2 * interval ? 15 : 0), "Cycle at +" + elapsed);
                check(discharger.getEnergy() == (elapsed <= interval ? 78 : 76), "Discharge at +" + elapsed);
                if (elapsed == lastSample) helper.succeed();
            });
        }
    }

    @GameTest(template = "empty")
    public static void sensorFeedbackTurnsOnlyNextBeat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos source = new BlockPos(1, 2, 6);
        var gen = placeDischarger(helper, source, 80, 0, 24);
        placePos(helper, new BlockPos(2, 2, 6), Direction.EAST);
        placeNeg(helper, new BlockPos(5, 2, 6), Direction.WEST);
        placeNeg(helper, new BlockPos(4, 2, 2), Direction.SOUTH);
        wire(helper, source, new BlockPos(1, 1, 6));
        wire(helper, new BlockPos(1, 1, 6), new BlockPos(5, 1, 6));
        wire(helper, new BlockPos(4, 1, 6), new BlockPos(4, 1, 2));
        BlockPos pos = helper.absolutePos(new BlockPos(4, 2, 6));
        level.setBlockAndUpdate(pos, ArcRegistration.ARC_DEFLECTOR.get().defaultBlockState());
        BlockPos sensor = pos.west();
        level.setBlockAndUpdate(sensor, ArcRegistration.ARC_SENSOR.get().defaultBlockState());
        stepArc(level);
        check(gen.getLastTickCost() == 2, "Feedback changed the emitting beat");
        for (Direction dir : Direction.values()) {
            check(level.getSignal(sensor, dir) == 2 && level.getDirectSignal(sensor, dir) == 0, "Incorrect signal " + dir);
        }
        check(level.getBlockState(pos).getValue(ArcDeflectorBlock.ACTIVE), "Missing redstone indicator");
        stepArc(level);
        check(gen.getLastTickCost() == 5 && gen.getEnergy() == 73, "Expected reflected path");
        check(level.getSignal(sensor, Direction.UP) == 5, "Sensor missed reflected length");
        stepArc(level);
        check(gen.getLastTickCost() == 5, "Constant signal must keep turning");
        level.setBlockAndUpdate(pos.north(), Blocks.STONE.defaultBlockState());
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.NO_OPEN_PATH && gen.getLastTickCost() == 0, "Blocked turn fell back east");
        check(level.getSignal(sensor, Direction.UP) == 0, "Afterglow must not power the sensor");
        stepArc(level);
        check(gen.getLastTickCost() == 2 && gen.getLastAge() == 0, "Clearing input did not restart cold");
        level.removeBlock(gen.getBlockPos(), false);
        stepArc(level);
        check(level.getSignal(sensor, Direction.UP) == 0, "Stale sensor after removing source");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void recipesAnnealingAndOrientationlessFirmamentArcDrop(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArcRecipeIndex.Snapshot snap = ArcRecipeIndex.get(level);
        check(snap.all().size() >= 5, "Expected at least 5 arc_processing datapack recipes, got " + snap.all().size());
        check(snap.byInputBlock().containsKey(ArcRegistration.IONIZED_ALLOY_BLANK.get()), "Missing T1 recipe");
        check(snap.byInputBlock().containsKey(ArcRegistration.PHASE_CRYSTAL_BLANK.get()), "Missing T2 recipe");
        check(snap.byInputBlock().containsKey(ArcRegistration.PHASE_CORE_BLANK.get()), "Missing T3 recipe");
        check(snap.byInputBlock().containsKey(ArcRegistration.FIRMAMENT_ARC_BLANK.get()), "Missing T4 recipe");
        check(snap.byInputBlock().containsKey(ArcRegistration.CELESTIAL_BLANK.get()), "Missing T5 recipe");

        // Verify 100% annealing recovery via both smelting and blasting
        SingleRecipeInput resIn = new SingleRecipeInput(new ItemStack(ArcRegistration.SCORCHED_FIRMAMENT_ARC_BLANK.get()));
        var resSmelt = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, resIn, level)
                .orElseThrow(() -> new AssertionError("Missing firmament arc smelting annealing recipe"));
        var resBlast = level.getRecipeManager().getRecipeFor(RecipeType.BLASTING, resIn, level)
                .orElseThrow(() -> new AssertionError("Missing firmament arc blasting annealing recipe"));
        check(resSmelt.value().assemble(resIn, level.registryAccess()).is(ArcRegistration.FIRMAMENT_ARC_BLANK.get().asItem()),
                "Firmament Arc smelting must yield firmament_arc_blank");
        check(resBlast.value().assemble(resIn, level.registryAccess()).is(ArcRegistration.FIRMAMENT_ARC_BLANK.get().asItem()),
                "Firmament Arc blasting must yield firmament_arc_blank");

        SingleRecipeInput celIn = new SingleRecipeInput(new ItemStack(ArcRegistration.SCORCHED_CELESTIAL_BLANK.get()));
        var celSmelt = level.getRecipeManager().getRecipeFor(RecipeType.SMELTING, celIn, level)
                .orElseThrow(() -> new AssertionError("Missing celestial smelting annealing recipe"));
        var celBlast = level.getRecipeManager().getRecipeFor(RecipeType.BLASTING, celIn, level)
                .orElseThrow(() -> new AssertionError("Missing celestial blasting annealing recipe"));
        check(celSmelt.value().assemble(celIn, level.registryAccess()).is(ArcRegistration.CELESTIAL_BLANK.get().asItem()),
                "Celestial smelting must yield celestial_blank");
        check(celBlast.value().assemble(celIn, level.registryAccess()).is(ArcRegistration.CELESTIAL_BLANK.get().asItem()),
                "Celestial blasting must yield celestial_blank");

        // Verify mining Firmament Arc Core in ANY orientation drops plain orientation-less item
        ItemStack pick = new ItemStack(Items.IRON_PICKAXE);
        BlockPos dropPos = helper.absolutePos(new BlockPos(2, 2, 2));
        for (ArcPrismKind kind : ArcPrismKind.values()) {
            BlockState st = ArcRegistration.FIRMAMENT_ARC_CORE_BLOCK.get().defaultBlockState()
                    .setValue(ArcFirmamentCoreBlock.PRISM_KIND, kind);
            var drops = Block.getDrops(st, level, dropPos, null, null, pick);
            check(drops.size() == 1 && drops.getFirst().is(ArcRegistration.FIRMAMENT_ARC_CORE_BLOCK.get().asItem()),
                    "Firmament Arc Core drop failed for orientation " + kind);
            check(drops.getFirst().getComponentsPatch().isEmpty(),
                    "Firmament Arc Core drop must be orientation-less (no custom component patch)");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void ae2PlanesAndTransparentBlocksCountAsAir(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 2, 2), 60, 0, 20);
        placePos(helper, new BlockPos(2, 2, 4), Direction.EAST);
        placeNeg(helper, new BlockPos(6, 2, 4), Direction.WEST);
        wirePath(helper, 2, 2, 4, 2, 2, 2, 6, 2, 2, 6, 2, 4);
        BlockPos target = helper.absolutePos(new BlockPos(4, 2, 4));
        placeAe2Planes(level, target);

        for (var block : new Block[]{Blocks.AIR, Blocks.GLASS, Blocks.BLUE_STAINED_GLASS, Blocks.GLASS_PANE}) {
            level.setBlockAndUpdate(target, block.defaultBlockState());
            stepArc(level);
            check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.COLD_GAP_TOO_WIDE
                    && gen.getLastDetailRequired() == 3, "Expected three cold cells with " + block);
        }

        level.setBlockAndUpdate(target, ArcRegistration.IONIZED_ALLOY_BLANK.get().defaultBlockState());
        stepArc(level);
        check(gen.getLastTickCost() == 3 && gen.getLastAge() == 0, "T1 blank must allow ignition between AE2 planes");
        level.setBlockAndUpdate(target, Blocks.GLASS.defaultBlockState());
        stepArc(level);
        check(gen.getLastTickCost() == 3 && gen.isInSurge(), "Glass must preserve arc length and hot state");

        level.setBlockAndUpdate(target, Blocks.STONE.defaultBlockState());
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.NO_OPEN_PATH && gen.getEnergy() == 54,
                "AE2 planes must not hide stone at their target");
        level.setBlockAndUpdate(target, Blocks.GLASS_PANE.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, true));
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION,
                "A waterlogged pane must not pass arcs");
        level.setBlockAndUpdate(target, Blocks.GLASS.defaultBlockState());
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.COLD_GAP_TOO_WIDE,
                "Clearing the obstruction must require cold ignition");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void t1StaticDirectBurnAndItemEntityNeverHarmed(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 2, 2), 60, 0, 20);
        placePos(helper, new BlockPos(2, 2, 4), Direction.EAST);
        placeNeg(helper, new BlockPos(7, 2, 4), Direction.WEST); // 4-cell gap: (3..6,2,4)
        wire(helper, new BlockPos(2, 2, 2), new BlockPos(2, 2, 4));
        wire(helper, new BlockPos(2, 2, 2), new BlockPos(7, 2, 2));
        wire(helper, new BlockPos(7, 2, 2), new BlockPos(7, 2, 4));

        // Fill all 4 cells with T1 Ionized Alloy blanks (coldGapExempt = true -> 0 cold gap -> static direct burn!)
        for (int x = 3; x <= 6; x++) {
            level.setBlockAndUpdate(helper.absolutePos(new BlockPos(x, 2, 4)),
                    ArcRegistration.IONIZED_ALLOY_BLANK.get().defaultBlockState());
        }

        // Spawn an ItemEntity directly on top of the active beam cell
        BlockPos itemPos = helper.absolutePos(new BlockPos(4, 2, 4));
        ItemEntity drop = new ItemEntity(level, itemPos.getX() + 0.5, itemPos.getY() + 0.5, itemPos.getZ() + 0.5,
                new ItemStack(Items.DIAMOND, 1));
        level.addFreshEntity(drop);

        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING,
                "T1 coldGapExempt direct burn should ignite immediately, got " + gen.getLastStatus());
        for (int x = 3; x <= 6; x++) {
            BlockState st = level.getBlockState(helper.absolutePos(new BlockPos(x, 2, 4)));
            check(st.is(ArcRegistration.IONIZED_ALLOY_BLOCK.get()),
                    "Expected ionized_alloy_block at x=" + x + ", got " + st.getBlock());
        }
        check(drop.isAlive() && !drop.isRemoved(), "ItemEntity inside active arc beam must NEVER be destroyed!");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void t2PhaseCrystalFormsOnlyDuringSurgeLongArcAndBecomesInsulator(GameTestHelper helper) {
        t2(helper, true);
    }

    @GameTest(template = "empty")
    public static void t2WithOrdinaryElectrodes(GameTestHelper helper) {
        t2(helper, false);
    }

    private static void placeAe2Planes(ServerLevel level, BlockPos target) {
        var player = FakePlayerFactory.getMinecraft(level);
        for (var side : new Direction[]{Direction.WEST, Direction.EAST}) {
            var pos = target.relative(side);
            PartHelper.setPart(level, pos, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
            var face = side.getOpposite();
            if (side == Direction.WEST) {
                PartHelper.setPart(level, pos, face, player, AEParts.FORMATION_PLANE.get());
            } else {
                PartHelper.setPart(level, pos, face, player, AEParts.ANNIHILATION_PLANE.get());
            }
            check(PartHelper.getPart(level, pos, face) != null, "Missing AE2 plane at " + pos);
        }
    }

    private static void t2(GameTestHelper helper, boolean redstone) {
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 1, 2), 100, 0, 20);
        var ignition = gate(helper, new BlockPos(2, 2, 3), Direction.EAST, redstone, true);
        placeNeg(helper, new BlockPos(5, 2, 3), Direction.WEST);

        placePos(helper, new BlockPos(2, 2, 6), Direction.EAST);
        placeNeg(helper, new BlockPos(15, 2, 6), Direction.WEST);
        BlockPos blankPos = helper.absolutePos(new BlockPos(8, 2, 6));
        level.setBlockAndUpdate(blankPos, ArcRegistration.PHASE_CRYSTAL_BLANK.get().defaultBlockState());
        placeAe2Planes(level, blankPos);

        // Wire on y=1
        wire(helper, new BlockPos(2, 1, 2), new BlockPos(2, 1, 6));
        wire(helper, new BlockPos(2, 1, 3), new BlockPos(2, 2, 3));
        wire(helper, new BlockPos(2, 1, 6), new BlockPos(2, 2, 6));
        wire(helper, new BlockPos(2, 1, 2), new BlockPos(15, 1, 2));
        wire(helper, new BlockPos(5, 1, 2), new BlockPos(5, 1, 3));
        wire(helper, new BlockPos(5, 1, 3), new BlockPos(5, 2, 3));
        wire(helper, new BlockPos(15, 1, 2), new BlockPos(15, 1, 6));
        wire(helper, new BlockPos(15, 1, 6), new BlockPos(15, 2, 6));

        // Tick 0: ignite on 2-cell gap (age=0)
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING && gen.getLastAge() == 0,
                "Tick 0 ignition failed: " + gen.getLastStatus() + " age=" + gen.getLastAge());
        check(level.getBlockState(blankPos).is(ArcRegistration.PHASE_CRYSTAL_BLANK.get()), "Should not form on tick 0");

        // Disable ignition electrode so Tick 1 (age=1, SURGE!) jumps to L=12 main branch
        ignition.open(false);
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING && gen.isInSurge(),
                "Tick 1 surge failed: " + gen.getLastStatus() + " age=" + gen.getLastAge());
        check(level.getBlockState(blankPos).is(ArcRegistration.PHASE_CRYSTAL_BLOCK.get()),
                "T2 Phase Crystal should form during L=12 surge!");

        // Tick 2: formed Phase Crystal is now an INSULATOR and blocks the L=12 line!
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.NO_OPEN_PATH,
                "Formed T2 Phase Crystal must block subsequent arc as insulator, got " + gen.getLastStatus());

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void t3PhaseCoreSelfIntersectionAndPermanentCatalystAura(GameTestHelper helper) {
        t3(helper, true);
    }

    @GameTest(template = "empty")
    public static void t3WithOrdinaryElectrodes(GameTestHelper helper) {
        t3(helper, false);
    }

    private static void t3(GameTestHelper helper, boolean redstone) {
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 1, 2), 100, 0, 24);
        // Ignition gap at z=3
        var ignition = gate(helper, new BlockPos(2, 2, 3), Direction.EAST, redstone, true);
        placeNeg(helper, new BlockPos(5, 2, 3), Direction.WEST);

        // Single-arc 3-prism self-intersection loop (L=12) crossing (6,2,6) on both X and Z!
        // pos(2,2,6 E) -> (3,2,6) (4,2,6) (5,2,6) (6,2,6 [X]) (7,2,6) -> prism \ at (8,2,6) reflects E->S
        // -> (8,2,7) -> prism / at (8,2,8) reflects S->W -> (7,2,8) -> prism \ at (6,2,8) reflects W->N
        // -> (6,2,7) (6,2,6 [Z]) (6,2,5) -> neg(6,2,4 S)
        // Total steps: 3,4,5,6,7, (8,6\), (8,7), (8,8/), (7,8), (6,8\), (6,7), (6,6), (6,5) = 13 steps (>= 12)!
        placePos(helper, new BlockPos(2, 2, 6), Direction.EAST);
        placeNeg(helper, new BlockPos(6, 2, 4), Direction.SOUTH);
        level.setBlockAndUpdate(helper.absolutePos(new BlockPos(8, 2, 6)),
                ArcRegistration.ARC_PRISM.get().defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.BACKSLASH));
        level.setBlockAndUpdate(helper.absolutePos(new BlockPos(8, 2, 8)),
                ArcRegistration.ARC_PRISM.get().defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.SLASH));
        level.setBlockAndUpdate(helper.absolutePos(new BlockPos(6, 2, 8)),
                ArcRegistration.ARC_PRISM.get().defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.BACKSLASH));

        BlockPos corePos = helper.absolutePos(new BlockPos(6, 2, 6));
        level.setBlockAndUpdate(corePos, ArcRegistration.PHASE_CORE_BLANK.get().defaultBlockState());

        // Wire on y=1
        wire(helper, new BlockPos(2, 1, 2), new BlockPos(2, 1, 6));
        wire(helper, new BlockPos(2, 1, 3), new BlockPos(2, 2, 3));
        wire(helper, new BlockPos(2, 1, 6), new BlockPos(2, 2, 6));
        wire(helper, new BlockPos(2, 1, 2), new BlockPos(6, 1, 2));
        wire(helper, new BlockPos(5, 1, 2), new BlockPos(5, 1, 3));
        wire(helper, new BlockPos(5, 1, 3), new BlockPos(5, 2, 3));
        wire(helper, new BlockPos(6, 1, 2), new BlockPos(6, 1, 4));
        wire(helper, new BlockPos(6, 1, 4), new BlockPos(6, 2, 4));

        // Tick 0: ignite on 2-cell gap
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING, "Tick 0 ignition failed");

        // Tick 1: jump to 13-cell 3-prism self-intersection loop -> forms T3 Phase Core!
        ignition.open(false);
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING, "Tick 1 self-intersection failed: " + gen.getLastStatus());
        check(level.getBlockState(corePos).is(ArcRegistration.PHASE_CORE_BLOCK.get()),
                "T3 Phase Core should form from single-arc 3-prism orthogonal self-intersection!");
        check(WorldArcSavedData.get(level).catalystPositions().contains(corePos.asLong()),
                "Formed T3 Phase Core must be registered in WorldArcSavedData catalyst index");

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void t4FirmamentArcPreheatLockPolarizationAndColdScorch(GameTestHelper helper) {
        t4(helper, true);
    }

    @GameTest(template = "empty")
    public static void t4WithOrdinaryElectrodes(GameTestHelper helper) {
        t4(helper, false);
    }

    private static void t4(GameTestHelper helper, boolean redstone) {
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 1, 2), 200, 0, 24);
        var ign = gate(helper, new BlockPos(2, 2, 3), Direction.EAST, redstone, true);
        placeNeg(helper, new BlockPos(5, 2, 3), Direction.WEST);

        // The six-block Z preheat and twelve-block X lock cross at the blank.
        var warmGate = gate(helper, new BlockPos(8, 2, 3), Direction.SOUTH, redstone, false);
        placeNeg(helper, new BlockPos(8, 2, 10), Direction.NORTH);
        var lockGate = gate(helper, new BlockPos(2, 2, 6), Direction.EAST, redstone, false);
        placeNeg(helper, new BlockPos(15, 2, 6), Direction.WEST);

        // Wire everything on y=1
        wire(helper, new BlockPos(2, 1, 2), new BlockPos(2, 1, 6));
        wire(helper, new BlockPos(2, 1, 3), new BlockPos(2, 2, 3));
        wire(helper, new BlockPos(2, 1, 6), new BlockPos(2, 2, 6));
        wire(helper, new BlockPos(2, 1, 2), new BlockPos(15, 1, 2));
        wire(helper, new BlockPos(5, 1, 2), new BlockPos(5, 1, 3));
        wire(helper, new BlockPos(5, 1, 3), new BlockPos(5, 2, 3));
        wire(helper, new BlockPos(8, 1, 2), new BlockPos(8, 1, 3));
        wire(helper, new BlockPos(8, 1, 3), new BlockPos(8, 2, 3));
        wire(helper, new BlockPos(15, 1, 2), new BlockPos(15, 1, 10));
        wire(helper, new BlockPos(15, 1, 6), new BlockPos(15, 2, 6));
        wire(helper, new BlockPos(15, 1, 10), new BlockPos(8, 1, 10));
        wire(helper, new BlockPos(8, 1, 10), new BlockPos(8, 2, 10));

        BlockPos blankPos = helper.absolutePos(new BlockPos(8, 2, 6));
        level.setBlockAndUpdate(blankPos, ArcRegistration.FIRMAMENT_ARC_BLANK.get().defaultBlockState());

        // Part A: Cold ignition (tick 0) then direct L=12 without preheat -> SCORCHED!
        stepArc(level);
        ign.open(false);
        lockGate.open(true);
        stepArc(level);
        check(level.getBlockState(blankPos).is(ArcRegistration.SCORCHED_FIRMAMENT_ARC_BLANK.get()),
                "Unpreheated L=12 hit on T4 must scorch into scorched_firmament_arc_blank!");

        // Part B: Replace with fresh firmament_arc_blank, preheat 2 warm ticks (L=6), then X-axis L=12 lock -> SLASH prism!
        level.setBlockAndUpdate(blankPos, ArcRegistration.FIRMAMENT_ARC_BLANK.get().defaultBlockState());
        lockGate.open(false);
        warmGate.open(true);
        stepArc(level); // heat 0 -> 1
        check(level.getBlockState(blankPos).getValue(ArcBlankBlock.HEAT) == 1, "Expected HEAT=1 after 1 warm tick");
        stepArc(level); // heat 1 -> 2 (excited!)
        check(level.getBlockState(blankPos).getValue(ArcBlankBlock.HEAT) == 2, "Expected HEAT=2 after 2 warm ticks");

        warmGate.open(false);
        lockGate.open(true);
        stepArc(level); // X-axis L=12 lock!
        BlockState formed = level.getBlockState(blankPos);
        check(formed.is(ArcRegistration.FIRMAMENT_ARC_CORE_BLOCK.get()),
                "Preheated T4 should form firmament_arc_core_block, got " + formed.getBlock());
        check(formed.getValue(ArcFirmamentCoreBlock.PRISM_KIND) == ArcPrismKind.SLASH,
                "X-axis lock must polarize T4 to SLASH ('/'), got " + formed.getValue(ArcFirmamentCoreBlock.PRISM_KIND));

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void singleLeverLocksAllThreeAxes(GameTestHelper helper) {
        singleLever(helper, 2, true);
    }

    @GameTest(template = "empty")
    public static void singleLeverAfterExtendedPreheat(GameTestHelper helper) {
        singleLever(helper, 12, true);
    }

    @GameTest(template = "empty")
    public static void singleLeverTooEarlyScorches(GameTestHelper helper) {
        singleLever(helper, 1, true);
    }

    @GameTest(template = "empty")
    public static void singleLeverWithoutMatrixCannotPayAllThreePaths(GameTestHelper helper) {
        singleLever(helper, 2, false);
    }

    private static void singleLever(GameTestHelper helper, int warmTicks, boolean matrix) {
        ServerLevel level = helper.getLevel();
        var gen = placeDischarger(helper, BlockPos.ZERO, 120, 0, 24);
        if (matrix) helper.setBlock(1, 0, 0, ArcRegistration.INSTANT_DISCHARGE_MATRIX.get());
        helper.setBlock(5, 6, 6, ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, Direction.EAST));
        helper.setBlock(6, 6, 6, ArcRegistration.ARC_SENSOR.get());
        helper.setBlock(7, 6, 6, ArcRegistration.CELESTIAL_BLANK.get());
        helper.setBlock(8, 6, 6, ArcRegistration.ARC_DEFLECTOR.get().defaultBlockState()
                .setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.BACKSLASH));
        helper.setBlock(8, 6, 12, ArcRegistration.ARC_PRISM.get().defaultBlockState()
                .setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.BACKSLASH));
        placeNeg(helper, new BlockPos(10, 6, 6), Direction.WEST);
        placeNeg(helper, new BlockPos(13, 6, 12), Direction.WEST);
        placePos(helper, new BlockPos(7, 6, 1), Direction.SOUTH);
        placeNeg(helper, new BlockPos(7, 6, 14), Direction.NORTH);
        placePos(helper, new BlockPos(7, 1, 6), Direction.UP);
        placeNeg(helper, new BlockPos(7, 14, 6), Direction.DOWN);
        wirePath(helper, 0, 0, 0, 0, 0, 6, 0, 6, 6, 5, 6, 6);
        wirePath(helper, 0, 0, 0, 13, 0, 0, 13, 0, 12, 13, 6, 12);
        wirePath(helper, 13, 0, 6, 10, 0, 6, 10, 6, 6);
        wirePath(helper, 7, 0, 0, 7, 0, 14, 7, 6, 14);
        wirePath(helper, 7, 0, 1, 7, 6, 1);
        wirePath(helper, 0, 6, 6, 0, 14, 6, 7, 14, 6);
        BlockPos sensor = helper.absolutePos(new BlockPos(6, 6, 6));
        for (int i = 0; i < warmTicks; i++) {
            stepArc(level);
            check(gen.getLastTickCost() == 4 && level.getSignal(sensor, Direction.UP) == 4,
                    "Expected a 4-block warm arc at beat " + i + ", got " + gen.getLastStatus());
        }
        helper.setBlock(8, 7, 6, Blocks.REDSTONE_BLOCK);
        stepArc(level);
        if (!matrix) {
            check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.INSUFFICIENT_POWER
                    && gen.getLastTickCost() == 0 && level.getSignal(sensor, Direction.UP) == 0,
                    "The three paths must be rejected together");
            helper.assertBlockPresent(ArcRegistration.CELESTIAL_BLANK.get(), 7, 6, 6);
        } else {
            check(gen.getLastTickCost() == 37 && level.getSignal(sensor, Direction.UP) == 13, "Expected 13 + 12 + 12");
            helper.assertBlockPresent(warmTicks < 2 ? ArcRegistration.SCORCHED_CELESTIAL_BLANK.get()
                    : ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get(), 7, 6, 6);
            stepArc(level);
            check(gen.getLastTickCost() == 0 && level.getSignal(sensor, Direction.UP) == 0, "Product must close all paths");
        }
        helper.succeed();
    }

    private static void wirePath(GameTestHelper helper, int... points) {
        for (int i = 3; i < points.length; i += 3) {
            wire(helper, new BlockPos(points[i - 3], points[i - 2], points[i - 1]),
                    new BlockPos(points[i], points[i + 1], points[i + 2]));
        }
    }

    private static void breakdown(GameTestHelper helper, int x, int y, int z, Direction direction) {
        helper.setBlock(x, y, z, ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, direction));
    }

    @GameTest(template = "empty")
    public static void factoryRequiresArcCoreAndExactReturns(GameTestHelper h) {
        var manager = h.getLevel().getRecipeManager();
        var process = com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.PROCESS;
        var core = ArcRegistration.ARC_PROCESS_CORE.get();
        var orders = LargeFactoryRecipes.get(manager).recipes();
        var unlock = com.moakiee.ae2lt.machine.largeoverload.LargeFactoryProcessRegistry.matchProcess(new ItemStack(core));
        var tier = com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent.CORE_T1;
        var firmament = com.moakiee.ae2lt.machine.largeoverload.LargeFactoryComponent.FIRMAMENT_CORE;
        check(process.equals(unlock), "Core registration");
        check(!LargeFactoryRecipeAccess.ofIds(tier, java.util.Set.of()).allows(process), "Core missing");
        check(LargeFactoryRecipeAccess.ofIds(tier, java.util.Set.of(unlock)).allows(process), "Core installed");
        check(!LargeFactoryRecipeAccess.ofIds(firmament, java.util.Set.of(unlock)).allows(process), "Firmament mode");
        var bootstrap = orders.stream().filter(o -> o.id().equals(com.moakiee.ae2lt.arc.recipe.ArcFactoryOrders.CORE))
                .findFirst().orElseThrow();
        check(LargeFactoryRecipeAccess.ofIds(tier, java.util.Set.of()).allows(bootstrap.processId()), "Core depends on itself");
        var t5 = AEItemKey.of(ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get());
        var out = AEItemKey.of(core);
        check(bootstrap.match(java.util.Map.of(t5, 255L), java.util.Map.of(out, 1L)) == 0
                && bootstrap.match(java.util.Map.of(t5, 256L), java.util.Map.of(out, 1L)) == 1
                && bootstrap.match(java.util.Map.of(t5, 512L), java.util.Map.of(out, 2L)) == 2, "T5 cost");
        var registered = orders.stream().filter(o -> o.processId().equals(process)).toList();
        boolean scripts = net.neoforged.fml.ModList.get().isLoaded("kubejs");
        check(registered.size() == (scripts ? 10 : 8), "Unexpected arc orders " + registered.size());
        var automatic = registered.stream().filter(order -> order.id().getPath().equals("arc_order/ae2lt/arc_test/stand/0"))
                .findFirst().orElseThrow();
        var rawCopper = AEItemKey.of(Blocks.CUT_COPPER);
        var ironIngot = AEItemKey.of(Items.IRON_INGOT);
        var goldBlock = AEItemKey.of(Blocks.GOLD_BLOCK);
        var goldIngot = AEItemKey.of(Items.GOLD_INGOT);
        var materials = java.util.Map.<appeng.api.stacks.AEKey, Long>of(rawCopper, 2L, ironIngot, 2L);
        check(automatic.match(materials, java.util.Map.of(goldBlock, 2L, goldIngot, 2L)) == 2, "Automatic order multiplier");
        check(automatic.match(materials, java.util.Map.of(goldBlock, 2L)) == 0, "Missing stand output");
        var cyclic = registered.stream().filter(order -> order.id().getPath().equals("arc_order/ae2lt/arc_test/chunk/0"))
                .findFirst().orElseThrow();
        check(cyclic.match(java.util.Map.of(AEItemKey.of(Blocks.WAXED_EXPOSED_CUT_COPPER), 1L),
                java.util.Map.of(AEItemKey.of(Blocks.IRON_BLOCK), 1L)) == 1, "Non-cyclic exit was lost");
        if (scripts) {
            var order = registered.stream().filter(o -> o.energy() == 240000).findFirst().orElseThrow();
            var diamond = AEItemKey.of(net.minecraft.world.item.Items.DIAMOND);
            var gold = AEItemKey.of(net.minecraft.world.item.Items.GOLD_INGOT);
            var in = java.util.Map.<appeng.api.stacks.AEKey, Long>of(AEItemKey.of(Blocks.POLISHED_DIORITE), 1L,
                    AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT), 1L, diamond, 1L);
            check(order.match(in, java.util.Map.of(gold, 1L)) == 0, "Missing return was accepted");
            check(order.match(in, java.util.Map.of(gold, 1L, diamond, 1L)) == 1, "Complete order rejected");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_decisions")
    public static void scriptDecisionsRespectReservedMaterials(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            h.succeed();
            return;
        }
        var level = h.getLevel();
        var saved = WorldArcSavedData.get(level);
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 256, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        var block = Blocks.POLISHED_BLACKSTONE;
        var recipe = ArcRecipeIndex.get(level).byInputBlock().get(block);
        var pos = h.absolutePos(new BlockPos(4, 2, 2));
        var iron = stand(h, 5, 2);
        var gold = stand(h, 6, 2);
        var diamond = stand(h, 7, 2);
        for (var mode : java.util.List.of("default", "clear", "reject", "reset", "finish", "skip", "jump",
                "convert", "convertReset", "output", "replace", "invalid", "badOutput", "error", "undefined", "short", "jumpNoDiamond", "stolen", "repeat", "idle")) {
            h.setBlock(4, 2, 2, block);
            var state = ArcBlankState.of(recipe.program(), new ArcProgress("warm", -1, 0, 0, java.util.Map.of()),
                    recipe.version());
            String data = "{'mode':'" + (mode.equals("repeat") ? "reject" : mode) + "','heat':20}";
            saved.setBlankState(pos.asLong(), state.withScript(recipe.version(), data, 0, null, false));
            iron.replace(new ItemStack(Items.IRON_INGOT), false);
            gold.replace(mode.equals("short") ? ItemStack.EMPTY : new ItemStack(Items.GOLD_INGOT), false);
            boolean missingDiamond = mode.equals("jumpNoDiamond") || mode.equals("short");
            diamond.replace(missingDiamond ? ItemStack.EMPTY : new ItemStack(Items.DIAMOND), false);
            if (mode.equals("stolen")) {
                h.setBlock(3, 2, 2, Blocks.CUT_COPPER);
                stepArc(level);
                var after = saved.getBlankState(pos.asLong());
                check(after.progress().waiting() == 1 && after.last().contains("true")
                        && gold.getStackInSlot(0).is(Items.GOLD_INGOT), "Fallthrough after lost reservation");
                h.setBlock(3, 2, 2, Blocks.AIR);
                continue;
            }
            if (mode.equals("repeat")) {
                placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
                for (int i = 1; i <= 6; i++) {
                    stepArc(level);
                    var after = saved.getBlankState(pos.asLong());
                    check("warm".equals(after.progress().stage()) && after.progress().count() == i % 3, "Rejected " + i);
                    check(iron.getStackInSlot(0).is(Items.IRON_INGOT), "Consumed on rejection");
                    check(after.last().contains("true"), "Matching history lost");
                }
                h.setBlock(9, 2, 2, Blocks.AIR);
                continue;
            }
            if (mode.equals("idle")) {
                level.removeBlock(gen.getBlockPos(), false);
                stepArc(level);
                check(saved.getBlankState(pos.asLong()).progress().count() == 1, "First idle beat");
                stepArc(level);
                var after = saved.getBlankState(pos.asLong());
                check("repair".equals(after.progress().stage()) && after.scriptState().contains("idle")
                        && after.last() == null, "Second idle beat " + after);
                continue;
            }
            stepArc(level);
            var after = saved.getBlankState(pos.asLong());
            boolean pay = java.util.Set.of("default", "clear", "finish", "jump", "jumpNoDiamond", "output").contains(mode);
            check(iron.getStackInSlot(0).isEmpty() == pay, "Outer material " + mode + " " + after);
            if (!mode.equals("short")) check(gold.getStackInSlot(0).is(pay ? Items.COPPER_INGOT : Items.GOLD_INGOT),
                    "Group material " + mode);
            if (!missingDiamond) check(diamond.getStackInSlot(0).is(mode.startsWith("convert") ? Items.EMERALD : Items.DIAMOND),
                    "Explicit conversion " + mode);
            check(level.getBlockState(pos).is(mode.equals("output") ? Blocks.GLASS : mode.equals("replace")
                    ? Blocks.OBSIDIAN : block), "Unexpected world write " + mode);
            switch (mode) {
                case "default", "clear", "convert" -> check("repair".equals(after.progress().stage()), mode);
                case "jump", "jumpNoDiamond", "skip" -> check("quench".equals(after.progress().stage()), mode);
                case "reject", "short" -> check("warm".equals(after.progress().stage()) && after.scriptState().contains("22"),
                        "Heat lost " + mode);
                default -> check(after.isCold(), "Did not end round " + mode);
            }
            if (mode.equals("clear")) check(after.scriptState().equals("null") && after.last() != null, "State or history");
        }
        h.succeed();
    }

    private static com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity stand(GameTestHelper h, int x, int z) {
        h.setBlock(x, 2, z, ArcRegistration.ARC_STAND.get());
        return (com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity) h.getLevel()
                .getBlockEntity(h.absolutePos(new BlockPos(x, 2, z)));
    }

    public static com.moakiee.ae2lt.arc.engine.ArcProgram phaseOrders() {
        var json = com.google.gson.JsonParser.parseString("""
                {
                  "input_block": "minecraft:clay", "output_block": "minecraft:prismarine", "length_groups": [[8]],
                  "factory": [
                    {"inputs":["clay","gold_block","copper_block","diamond_block"],
                     "outputs":["prismarine","copper_ingot","diamond_block"]},
                    {"inputs":["clay","gold_block","copper_block","diamond_block"],
                     "outputs":["dark_prismarine","copper_ingot","diamond_block"]}
                  ]
                }
                """).getAsJsonObject();
        return com.moakiee.ae2lt.arc.engine.ArcProgramCodec.parse(json, false);
    }

    @GameTest(template = "empty", batch = "arc_order_variants")
    public static void manualVariantsValidateAllOutputs(GameTestHelper h) {
        var manager = new net.minecraft.world.item.crafting.RecipeManager(h.getLevel().registryAccess());
        var id = ResourceLocation.parse("test:phase_orders");
        var recipe = new com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe(
                phaseOrders());
        manager.replaceRecipes(java.util.List.of(new net.minecraft.world.item.crafting.RecipeHolder<>(id, recipe)));
        var orders = LargeFactoryRecipes.get(manager).recipes().stream()
                .filter(o -> o.id().getPath().startsWith("arc_order/test/phase_orders/")).toList();
        check(orders.size() == 2, "Both phases must be registered");
        var in = new java.util.HashMap<appeng.api.stacks.AEKey, Long>();
        for (var block : java.util.List.of(Blocks.CLAY, Blocks.GOLD_BLOCK, Blocks.COPPER_BLOCK, Blocks.DIAMOND_BLOCK))
            in.put(AEItemKey.of(block), 1L);
        var diamond = AEItemKey.of(Blocks.DIAMOND_BLOCK);
        for (var result : java.util.List.of(Blocks.PRISMARINE, Blocks.DARK_PRISMARINE)) {
            var expected = java.util.Map.<appeng.api.stacks.AEKey, Long>of(AEItemKey.of(result), 1L,
                    AEItemKey.of(Items.COPPER_INGOT), 1L, diamond, 1L);
            var matches = orders.stream().filter(o -> o.match(in, expected) == 1).toList();
            check(matches.size() == 1, "Wrong phase for " + result);
            var order = matches.getFirst();
            check(order.match(in, java.util.Map.of(AEItemKey.of(result), 1L, diamond, 1L)) == 0, "Omitted byproduct");
            in.remove(diamond);
            check(order.match(in, expected) == 0, "Created free diamond");
            in.put(diamond, 1L);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_reload")
    public static void reloadDropsOldOrdersAndBindings(GameTestHelper h) {
        var manager = new net.minecraft.world.item.crafting.RecipeManager(h.getLevel().registryAccess());
        var recipe = ArcRecipeIndex.get(h.getLevel()).byInputBlock().get(Blocks.CUT_COPPER);
        check(recipe.program().factory().isEmpty() && !recipe.program().noFactory(), "Expected auto registration");
        var id = ResourceLocation.parse("test:reload");
        manager.replaceRecipes(java.util.List.of(new net.minecraft.world.item.crafting.RecipeHolder<>(id, recipe)));
        var before = LargeFactoryRecipes.get(manager);
        var orderId = ResourceLocation.parse("ae2lt:arc_order/test/reload/0");
        check(before.recipes().stream().anyMatch(o -> o.id().equals(orderId)), "Registered order missing");
        var json = com.google.gson.JsonParser.parseString(recipe.program().source()).getAsJsonObject();
        json.remove("factory");
        json.addProperty("no_factory", true);
        var after = new com.moakiee.ae2lt.arc.recipe.ArcProcessingRecipe(
                com.moakiee.ae2lt.arc.engine.ArcProgramCodec.parse(json, false));
        manager.replaceRecipes(java.util.List.of(new net.minecraft.world.item.crafting.RecipeHolder<>(id, after)));
        check(!LargeFactoryRecipes.isCurrent(manager, before.generation()), "Binding survived reload");
        check(LargeFactoryRecipes.get(manager).recipes().stream().noneMatch(o -> o.id().equals(orderId)), "Stale order");
        check(ArcRecipeIndex.get(manager).byInputBlock().containsKey(recipe.resolveInputBlock()), "World recipe missing");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_named_hooks")
    public static void namedHooksForceRepairAndTntFallback(GameTestHelper h) {
        var level = h.getLevel();
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            check(!ArcRecipeIndex.get(level).byInputBlock().containsKey(Blocks.TNT), "Missing hook was not disabled");
            h.succeed();
            return;
        }
        placeDischarger(h, new BlockPos(1, 2, 2), 160, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        var pos = h.absolutePos(new BlockPos(6, 2, 2));
        h.setBlock(6, 2, 2, Blocks.POLISHED_GRANITE);
        stepArc(level);
        check("repair".equals(WorldArcSavedData.get(level).getBlankState(pos.asLong()).progress().stage()), "Missing forced jump");
        stepArc(level);
        check(level.getBlockState(pos).is(Blocks.GOLD_BLOCK), "Jump was not applied on next beat");
        h.setBlock(6, 2, 2, Blocks.TNT);
        stepArc(level);
        stepArc(level);
        h.setBlock(11, 2, 2, Blocks.AIR);
        placeNeg(h, new BlockPos(13, 2, 2), Direction.WEST);
        wirePath(h, 11, 1, 2, 13, 1, 2, 13, 2, 2);
        stepArc(level);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        stepArc(level);
        check(WorldArcSavedData.get(level).getBlankState(pos.asLong()).progress().count() == 1, "Wrong streak survived");
        stepArc(level);
        h.setBlock(3, 2, 2, Blocks.STONE);
        stepArc(level);
        h.setBlock(3, 2, 2, Blocks.AIR);
        stepArc(level);
        stepArc(level);
        check(level.getBlockState(pos).is(Blocks.TNT), "Idle did not reset wrong beats");
        stepArc(level);
        check(level.getBlockState(pos).isAir(), "TNT was not removed on third wrong beat");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_stone")
    public static void sameStoneOnlyClosesItsBranch(GameTestHelper h) {
        var level = h.getLevel();
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 128, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(5, 2, 2), Direction.WEST);
        breakdown(h, 2, 2, 5, Direction.EAST);
        placeNeg(h, new BlockPos(9, 2, 5), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 2, 5, 2, 2, 5);
        wirePath(h, 1, 2, 2, 1, 1, 2, 9, 1, 2, 9, 1, 5, 9, 2, 5);
        var pos = h.absolutePos(new BlockPos(4, 2, 2));
        var player = FakePlayerFactory.getMinecraft(level);
        var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
        var old = player.getMainHandItem();
        try {
            var stone = new ItemStack(Items.STONE);
            player.setItemInHand(hand, stone);
            stone.useOn(new net.minecraft.world.item.context.UseOnContext(player, hand,
                    new net.minecraft.world.phys.BlockHitResult(net.minecraft.world.phys.Vec3.atCenterOf(pos.below()),
                            Direction.UP, pos.below(), false)));
        } finally {
            player.setItemInHand(hand, old);
        }
        h.assertBlockPresent(Blocks.STONE, 4, 2, 2);
        stepArc(level);
        check(gen.getLastTickCost() == 6, "Player stone stopped both branches");
        if (net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            h.setBlock(4, 2, 2, Blocks.CHISELED_TUFF);
            stepArc(level);
            h.assertBlockPresent(Blocks.STONE, 4, 2, 2);
            stepArc(level);
            check(gen.getLastTickCost() == 6, "Output stone stopped both branches");
        }
        h.setBlock(4, 2, 2, Blocks.AIR);
        h.setBlock(4, 2, 0, Blocks.PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
        h.setBlock(4, 2, 1, Blocks.STONE);
        h.setBlock(4, 3, 0, Blocks.REDSTONE_BLOCK);
        h.startSequence().thenWaitUntil(() -> h.assertBlockPresent(Blocks.STONE, 4, 2, 2))
                .thenExecute(() -> {
                    stepArc(level);
                    check(gen.getLastTickCost() == 6, "Pushed stone stopped both branches");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "arc_piston")
    public static void pistonRoundTripClearsWork(GameTestHelper h) {
        var level = h.getLevel();
        var saved = WorldArcSavedData.get(level);
        boolean scripted = net.neoforged.fml.ModList.get().isLoaded("kubejs");
        var block = scripted ? Blocks.POLISHED_BLACKSTONE : Blocks.WAXED_EXPOSED_CUT_COPPER;
        var recipe = ArcRecipeIndex.get(level).byInputBlock().get(block);
        var pos = h.absolutePos(new BlockPos(5, 2, 3));
        h.setBlock(5, 2, 2, Blocks.STICKY_PISTON.defaultBlockState().setValue(BlockStateProperties.FACING, Direction.SOUTH));
        h.setBlock(5, 2, 3, block);
        var state = ArcBlankState.of(recipe.program(), new ArcProgress("warm", -1, 0, 0, java.util.Map.of()), recipe.version());
        saved.setBlankState(pos.asLong(), state);
        var iron = stand(h, 6, 3);
        var gold = stand(h, 7, 3);
        if (scripted) {
            var source = placeDischarger(h, new BlockPos(1, 2, 3), 128, 0, 24);
            breakdown(h, 2, 2, 3, Direction.EAST);
            placeNeg(h, new BlockPos(11, 2, 3), Direction.WEST);
            wirePath(h, 1, 2, 3, 1, 1, 3, 11, 1, 3, 11, 2, 3);
            iron.replace(new ItemStack(Items.IRON_INGOT), false);
            gold.replace(new ItemStack(Items.GOLD_INGOT), false);
            stepArc(level);
            check("repair".equals(saved.getBlankState(pos.asLong()).progress().stage()), "Missing paid step");
            source.setEnergy(0);
        }
        h.setBlock(5, 3, 2, Blocks.REDSTONE_BLOCK);
        h.startSequence().thenWaitUntil(() -> h.assertBlockPresent(block, 5, 2, 4))
                .thenExecute(() -> {
                    check(saved.getBlankState(pos.asLong()).isCold() && saved.getBlankState(pos.south().asLong()).isCold(),
                            "Progress travelled with piston");
                    saved.setBlankState(pos.south().asLong(), state);
                    h.setBlock(5, 3, 2, Blocks.AIR);
                }).thenWaitUntil(() -> h.assertBlockPresent(block, 5, 2, 3))
                .thenExecute(() -> {
                    check(saved.getBlankState(pos.asLong()).isCold()
                            && saved.getBlankState(pos.south().asLong()).isCold(), "Retracted progress");
                    if (scripted) check(iron.getStackInSlot(0).isEmpty() && gold.getStackInSlot(0).is(Items.COPPER_INGOT),
                            "Piston refunded already committed inputs");
                }).thenSucceed();
    }

    @GameTest(template = "empty", batch = "arc_chunk", timeoutTicks = 320)
    public static void unloadedWorkPausesWithoutForcingChunks(GameTestHelper h) {
        var level = h.getLevel();
        var saved = WorldArcSavedData.get(level);
        var remote = h.absolutePos(new BlockPos(1024, 3, 1024));
        var recipe = ArcRecipeIndex.get(level).byInputBlock().get(Blocks.WAXED_EXPOSED_CUT_COPPER);
        level.getChunk(remote);
        level.setBlockAndUpdate(remote, Blocks.WAXED_EXPOSED_CUT_COPPER.defaultBlockState());
        saved.setBlankState(remote.asLong(), ArcBlankState.of(recipe.program(),
                new ArcProgress("warm", -1, 0, 0, java.util.Map.of()), recipe.version()));
        long[] paused = {-1};
        int[] waiting = {0};
        h.onEachTick(() -> {
            var state = saved.getBlankState(remote.asLong());
            if (paused[0] == -1) {
                if (level.isLoaded(remote)) return;
                paused[0] = level.getGameTime();
                waiting[0] = state.progress().waiting();
            }
            long elapsed = level.getGameTime() - paused[0];
            check("warm".equals(state.progress().stage()), "Progress lost across unload");
            if (elapsed <= 32) {
                check(!level.isLoaded(remote) && state.progress().waiting() == waiting[0], "Unloaded work advanced");
                if (elapsed == 32) level.getChunk(remote);
            } else if (state.progress().waiting() != waiting[0]) {
                check(state.progress().waiting() == waiting[0] + 1, "Replayed offline beats");
                level.removeBlock(remote, false);
                h.succeed();
            } else level.getChunk(remote);
        });
    }

    @GameTest(template = "empty", batch = "arc_blast")
    public static void explosionCannotResurrectEarlierOrPendingWork(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        for (int z : new int[]{2, 6}) {
            int charger = z == 2 ? 5 : 6;
            placeDischarger(h, new BlockPos(1, 2, z), 128, 0, 24);
            breakdown(h, 2, 2, z, Direction.EAST);
            placeNeg(h, new BlockPos(11, 2, z), Direction.WEST);
            wirePath(h, 1, 2, z, 1, 1, z, 11, 1, z, 11, 2, z);
            h.setBlock(charger, 2, z, Blocks.CHISELED_DEEPSLATE);
            h.setBlock(11 - charger, 2, z, Blocks.GILDED_BLACKSTONE);
            h.setBlock(charger, 3, z, net.minecraft.core.registries.BuiltInRegistries.BLOCK
                    .get(ResourceLocation.parse("kubejs:arc_receiver")));
            var slot = stand(h, 9, z);
            slot.replace(new ItemStack(Items.IRON_INGOT), false);
            var sink = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                    h.absolutePos(new BlockPos(charger, 3, z)), Direction.DOWN);
            stepArc(level);
            check(sink != null && sink.getEnergyStored() == (charger == 5 ? 250 : 0), "Settlement order " + z);
            check(slot.getStackInSlot(0).isEmpty() == (charger == 5), "Stand rollback " + z);
            h.assertBlockPresent(Blocks.AIR, 5, 2, z);
            h.assertBlockPresent(Blocks.AIR, 6, 2, z);
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_stand_stock")
    public static void newStandOutputWaitsUntilNextBeat(GameTestHelper h) {
        var level = h.getLevel();
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 128, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        var slot = stand(h, 8, 2);
        for (var item : java.util.List.of(Items.AIR, ArcRegistration.PHASE_CRYSTAL_BLOCK.get().asItem(), Items.DIAMOND, Items.STONE)) {
            slot.replace(new ItemStack(item), false);
            stepArc(level);
            check(gen.getLastTickCost() == 8, "Stand changed the path " + item);
        }
        var json = com.google.gson.JsonParser.parseString(
                "{'input_block':'stone','output_block':'quartz_block','length_groups':[[4]]}").getAsJsonObject();
        var index = ArcRecipeIndex.publish(java.util.List.of(new com.moakiee.ae2lt.arc.recipe.ArcCatalog.Entry(
                ResourceLocation.parse("test:stone"), com.moakiee.ae2lt.arc.engine.ArcProgramCodec.parse(json, false))));
        var probe = new com.moakiee.ae2lt.arc.world.WorldArcMediumClassifier.ProbeResult();
        com.moakiee.ae2lt.arc.world.WorldArcMediumClassifier.classify(level, slot.getBlockPos(),
                slot.getBlockState(), index, false, probe);
        check(probe.stepKind == com.moakiee.ae2lt.arc.engine.ArcRayStep.StepKind.AIR, "Item blocked stand");
        h.setBlock(6, 2, 2, Blocks.STONE);
        var stone = slot.getBlockPos().west(2);
        com.moakiee.ae2lt.arc.world.WorldArcMediumClassifier.classify(level, stone,
                level.getBlockState(stone), index, false, probe);
        check(probe.stepKind == com.moakiee.ae2lt.arc.engine.ArcRayStep.StepKind.BLANK, "World stone not a workpiece");
        h.setBlock(6, 2, 2, Blocks.WAXED_EXPOSED_CUT_COPPER);
        stepArc(level);
        placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
        stepArc(level);
        h.assertBlockPresent(Blocks.IRON_BLOCK, 6, 2, 2);
        check(WorldArcSavedData.get(level).getBlankState(h.absolutePos(new BlockPos(6, 2, 2)).asLong()).isCold(),
                "Finished work inherited its previous state");
        h.setBlock(9, 2, 2, Blocks.AIR);
        slot.replace(new ItemStack(Items.IRON_INGOT), false);
        h.setBlock(4, 2, 2, Blocks.CUT_COPPER);
        h.setBlock(6, 2, 2, Blocks.WAXED_CUT_COPPER);
        stepArc(level);
        h.assertBlockPresent(Blocks.GOLD_BLOCK, 4, 2, 2);
        h.assertBlockPresent(Blocks.WAXED_CUT_COPPER, 6, 2, 2);
        check(slot.getStackInSlot(0).is(Items.GOLD_INGOT), "New product consumed in same beat");
        h.setBlock(4, 2, 2, Blocks.AIR);
        stepArc(level);
        h.assertBlockPresent(Blocks.DIAMOND_BLOCK, 6, 2, 2);
        check(slot.getStackInSlot(0).isEmpty(), "Missing second payment");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_axes")
    public static void scriptChoosesUnionOrIndividualAxis(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        placeDischarger(h, new BlockPos(1, 2, 6), 128, 0, 24);
        breakdown(h, 2, 2, 6, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 6), Direction.WEST);
        wirePath(h, 1, 2, 6, 1, 1, 6, 11, 1, 6, 11, 2, 6);
        placeDischarger(h, new BlockPos(6, 2, 1), 128, 0, 24);
        breakdown(h, 6, 2, 2, Direction.SOUTH);
        placeNeg(h, new BlockPos(6, 2, 11), Direction.NORTH);
        wirePath(h, 6, 2, 1, 6, 3, 1, 6, 3, 11, 6, 2, 11);
        h.setBlock(6, 2, 6, Blocks.CHISELED_POLISHED_BLACKSTONE);
        var x1 = stand(h, 4, 6);
        var x2 = stand(h, 8, 6);
        var z1 = stand(h, 6, 4);
        var z2 = stand(h, 6, 8);
        x1.replace(new ItemStack(Items.IRON_INGOT), false);
        z2.replace(new ItemStack(Items.GOLD_INGOT), false);
        stepArc(level);
        check(x1.getStackInSlot(0).is(Items.EMERALD) && z2.getStackInSlot(0).is(Items.DIAMOND),
                "Union did not convert both stands");
        x1.replace(new ItemStack(Items.IRON_INGOT), false);
        x2.replace(new ItemStack(Items.GOLD_INGOT), false);
        z1.replace(new ItemStack(Items.IRON_INGOT), false);
        z2.replace(new ItemStack(Items.GOLD_INGOT), false);
        stepArc(level);
        check(x1.getStackInSlot(0).is(Items.IRON_INGOT) && x2.getStackInSlot(0).is(Items.GOLD_INGOT)
                && z1.getStackInSlot(0).is(Items.EMERALD) && z2.getStackInSlot(0).is(Items.DIAMOND),
                "Selected axis did not remain isolated");
        h.assertBlockPresent(Blocks.CHISELED_POLISHED_BLACKSTONE, 6, 2, 6);
        h.setBlock(6, 2, 6, Blocks.AIR);
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_power_limits", timeoutTicks = 120)
    public static void oscillatorObeysReceiverRatesAndCapacity(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(6, 2, 2));
        var blocks = net.minecraft.core.registries.BuiltInRegistries.BLOCK;
        var source = placeDischarger(h, new BlockPos(1, 2, 2), 256, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(15, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 15, 1, 2, 15, 2, 2);
        h.setBlock(6, 2, 2, blocks.get(ResourceLocation.parse("kubejs:oscillation_core")));
        var cap = net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK;
        var storage = level.getCapability(cap, pos, Direction.UP);
        Runnable charge = () -> {
            source.setEnergy(256);
            for (int i = 0; i < 4; i++) {
                if (i % 2 == 0) placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
                else h.setBlock(9, 2, 2, Blocks.AIR);
                stepArc(level);
            }
            source.setEnergy(0);
        };
        charge.run();
        charge.run();
        source.setEnergy(128);
        stepArc(level);
        source.setEnergy(0);
        var reset = WorldArcSavedData.get(level).getBlankState(pos.asLong());
        check(reset.scriptState().equals("null") && reset.last() != null && reset.last().contains("12"),
                "A wrong beat cleared the snapshot");
        h.setBlock(6, 3, 2, blocks.get(ResourceLocation.parse("kubejs:arc_receiver")));
        var slow = level.getCapability(cap, pos.above(), Direction.DOWN);
        var fast = placeDischarger(h, new BlockPos(6, 2, 3), 128, 0, 24);
        check(storage != null && slow != null && storage.getEnergyStored() == 480000, "Storage missing");
        h.onEachTick(() -> {
            int ticks = fast.getFeBuffer() / 1000;
            check(slow.getEnergyStored() == ticks * 250 && storage.getEnergyStored() == 480000 - ticks * 1250,
                    "Unexpected split at " + ticks + " slow " + slow.getEnergyStored() + " stored " + storage.getEnergyStored());
            if (ticks == 64) {
                level.removeBlock(pos.above(), false);
                level.removeBlock(pos.south(), false);
                check(storage.getEnergyStored() == 400000, "Initial energy");
                charge.run();
                check(storage.getEnergyStored() == 480000, "Overcharged");
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty", batch = "arc_oscillation")
    public static void oscillatingCoreChargesAfterFourHits(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(6, 2, 2));
        var core = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.parse("kubejs:oscillation_core"));
        check(core != Blocks.AIR, "Oscillator startup script failed");
        placeDischarger(h, new BlockPos(1, 2, 2), 256, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(15, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 15, 1, 2, 15, 2, 2);
        h.setBlock(6, 2, 2, core);
        var storage = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK, pos, Direction.UP);
        check(storage != null, "No oscillation storage");
        var source = (ArcDischargerBlockEntity) level.getBlockEntity(h.absolutePos(new BlockPos(1, 2, 2)));
        placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
        stepArc(level);
        h.setBlock(9, 2, 2, Blocks.AIR);
        stepArc(level);
        source.setEnergy(0);
        stepArc(level);
        source.setEnergy(256);
        for (int i = 0; i < 4; i++) {
            if (i % 2 == 0) placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
            else h.setBlock(9, 2, 2, Blocks.AIR);
            stepArc(level);
            check(storage.getEnergyStored() == (i + 1) / 4 * 240000,
                    "Oscillation beat " + i + " stored " + storage.getEnergyStored());
        }
        level.removeBlock(h.absolutePos(new BlockPos(1, 2, 2)), false);
        for (var dir : Direction.values()) {
            level.setBlockAndUpdate(pos.relative(dir), ArcRegistration.ARC_DISCHARGER.get().defaultBlockState());
        }
        h.runAfterDelay(2, () -> {
            int start = storage.getEnergyStored();
            int received = ((ArcDischargerBlockEntity) level.getBlockEntity(pos.above())).getFeBuffer();
            h.runAfterDelay(5, () -> {
                h.assertTrue(storage.getEnergyStored() == start - 30000, "Six-sided output after five ticks " + storage.getEnergyStored());
                for (var dir : Direction.values()) {
                    var sink = (ArcDischargerBlockEntity) level.getBlockEntity(pos.relative(dir));
                    h.assertTrue(sink.getFeBuffer() == received + 5000, "Unequal output on " + dir + " " + sink.getFeBuffer());
                }
                h.runAfterDelay(36, () -> {
                    h.assertTrue(storage.getEnergyStored() == 0, "Oscillator did not drain");
                    for (var dir : Direction.values()) {
                        var sink = (ArcDischargerBlockEntity) level.getBlockEntity(pos.relative(dir));
                        h.assertTrue(sink.getFeBuffer() == 40000, "Incorrect total on " + dir);
                    }
                    h.succeed();
                });
            });
        });
    }

    @GameTest(template = "empty", batch = "arc_rounds")
    public static void emptyTargetsEndEachRoundAndChainStartsFresh(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        var saved = WorldArcSavedData.get(level);
        check(!ArcRecipeIndex.get(level).byInputBlock().containsKey(Blocks.CHISELED_TUFF_BRICKS), "Conflicting modes");
        placeDischarger(h, new BlockPos(1, 2, 2), 256, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        h.setBlock(5, 2, 2, Blocks.POLISHED_TUFF);
        h.setBlock(5, 3, 2, net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .get(ResourceLocation.parse("kubejs:arc_receiver")));
        var pos = h.absolutePos(new BlockPos(5, 2, 2));
        var sink = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.EnergyStorage.BLOCK,
                pos.above(), Direction.DOWN);
        for (int i = 1; i <= 12; i++) {
            if (i == 7) placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
            stepArc(level);
            var st = saved.getBlankState(pos.asLong());
            check(sink.getEnergyStored() == i / 3 * 250 && st.progress().count() == i % 3,
                    "Repeated commit " + i + " " + st);
            if (i % 3 == 0) check(st.isCold() && st.last() == null && st.scriptState().equals("null"), "Stale round");
        }
        h.setBlock(5, 2, 2, Blocks.WAXED_WEATHERED_CUT_COPPER);
        var slot = stand(h, 7, 2);
        slot.replace(new ItemStack(Items.GOLD_INGOT), false);
        stepArc(level);
        h.assertBlockPresent(Blocks.WAXED_CUT_COPPER, 5, 2, 2);
        check(saved.getBlankState(pos.asLong()).isCold() && slot.getStackInSlot(0).is(Items.GOLD_INGOT), "Re-entered");
        stepArc(level);
        h.assertBlockPresent(Blocks.DIAMOND_BLOCK, 5, 2, 2);
        check(slot.getStackInSlot(0).isEmpty(), "Second step failed");
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_history")
    public static void fallbackIdleAndRegularSnapshots(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        var saved = WorldArcSavedData.get(level);
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 128, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        h.setBlock(6, 2, 2, Blocks.CRACKED_STONE_BRICKS);
        var key = h.absolutePos(new BlockPos(6, 2, 2)).asLong();
        stepArc(level);
        check(saved.getBlankState(key).scriptState().startsWith("1"), "Unmatched history");
        gen.setEnergy(0);
        stepArc(level);
        check(saved.getBlankState(key).scriptState().startsWith("2"), "Empty beat history");
        gen.setEnergy(128);
        placeNeg(h, new BlockPos(9, 2, 2), Direction.WEST);
        stepArc(level);
        check(saved.getBlankState(key).scriptState().startsWith("3"), "Matched history");
        h.setBlock(6, 2, 2, Blocks.AIR);
        h.succeed();
    }

    private record Sources(ArcDischargerBlockEntity x, ArcDischargerBlockEntity y, ArcDischargerBlockEntity z) {}

    private static Sources crossingArcs(GameTestHelper h, int end) {
        var gen = placeDischarger(h, new BlockPos(1, 6, 6), 128, 0, 24);
        breakdown(h, 2, 6, 6, Direction.EAST);
        placeNeg(h, new BlockPos(end, 6, 6), Direction.WEST);
        wirePath(h, 1, 6, 6, 1, 4, 4, end, 4, 4, end, 6, 6);
        var cross = placeDischarger(h, new BlockPos(6, 6, 1), 128, 0, 24);
        breakdown(h, 6, 6, 2, Direction.SOUTH);
        placeNeg(h, new BlockPos(6, 6, end), Direction.NORTH);
        wirePath(h, 6, 6, 1, 8, 8, 1, 8, 8, end, 6, 6, end);
        var vertical = placeDischarger(h, new BlockPos(6, 1, 6), 128, 0, 24);
        breakdown(h, 6, 2, 6, Direction.UP);
        placeNeg(h, new BlockPos(6, end, 6), Direction.DOWN);
        wirePath(h, 6, 1, 6, 4, 1, 8, 4, end, 8, 6, end, 6);
        return new Sources(gen, vertical, cross);
    }

    @GameTest(template = "empty", batch = "arc_split")
    public static void celestialRequiresAllThreeOnOnePaidBeat(GameTestHelper h) {
        var sources = crossingArcs(h, 15);
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(6, 6, 6));
        wirePath(h, 9, 4, 4, 9, 4, 6, 9, 5, 6);
        for (boolean complete : new boolean[]{false, true}) {
            sources.x().setEnergy(128);
            sources.y().setEnergy(0);
            sources.z().setEnergy(0);
            placeNeg(h, new BlockPos(9, 6, 6), Direction.WEST);
            h.setBlock(6, 6, 6, ArcRegistration.CELESTIAL_BLANK.get());
            stepArc(level);
            stepArc(level);
            h.setBlock(9, 6, 6, Blocks.AIR);
            sources.y().setEnergy(128);
            stepArc(level);
            check(sources.x().getLastTickCost() == 12 && sources.y().getLastTickCost() == 12, "Two long arcs");
            sources.x().setEnergy(0);
            sources.y().setEnergy(0);
            sources.z().setEnergy(128);
            stepArc(level);
            var saved = WorldArcSavedData.get(level);
            check(sources.z().getLastTickCost() == 12 && saved.getBlankState(pos.asLong()).idleTicks() == 2,
                    "Split axes formed or reset too soon");
            if (complete) {
                sources.x().setEnergy(128);
                sources.y().setEnergy(128);
            } else sources.z().setEnergy(0);
            stepArc(level);
            if (complete) h.assertBlockPresent(ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get(), 6, 6, 6);
            else check(saved.getBlankState(pos.asLong()).isCold(), "No cooling after grace");
        }
        h.succeed();
    }

    @GameTest(template = "empty", batch = "arc_heat_gap", timeoutTicks = 75)
    public static void heatPausesAcrossUnpaidBeatAndNullCancelsTask(GameTestHelper h) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) { h.succeed(); return; }
        var level = h.getLevel();
        var sources = crossingArcs(h, 11);
        var gen = sources.x();
        var cross = sources.z();
        var vertical = sources.y();
        h.setBlock(6, 6, 6, Blocks.POLISHED_DEEPSLATE);
        h.setBlock(8, 6, 6, Blocks.SMOOTH_BASALT);
        var mixedSource = placeDischarger(h, new BlockPos(1, 2, 12), 128, 0, 24);
        breakdown(h, 2, 2, 12, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 12), Direction.WEST);
        wirePath(h, 1, 2, 12, 1, 1, 12, 11, 1, 12, 11, 2, 12);
        h.setBlock(4, 2, 12, Blocks.POLISHED_TUFF);
        var mixedKey = h.absolutePos(new BlockPos(4, 2, 12)).asLong();
        h.setBlock(7, 6, 7, Blocks.POLISHED_DEEPSLATE);
        var pos = h.absolutePos(new BlockPos(6, 6, 6));
        var saved = WorldArcSavedData.get(level);
        long[] first = {-1};
        h.onEachTick(() -> {
            var st = saved.getBlankState(pos.asLong());
            if (first[0] < 0 && st.isCold()) return;
            if (first[0] < 0) first[0] = level.getGameTime();
            int elapsed = (int) (level.getGameTime() - first[0]);
            var data = com.google.gson.JsonParser.parseString(st.scriptState()).getAsJsonObject();
            int expected = elapsed < 20 ? elapsed + 1 : elapsed < 30 ? 20 : elapsed - 9;
            check(data.get("heat").getAsInt() == 2 * expected, "Clock at " + elapsed + " " + data);
            check(saved.getBlankState(pos.east(2).asLong()).isCold(), "Reset task survived");
            check(saved.getBlankState(pos.east().south().asLong()).isCold(), "Adjacent block received a tick");
            var mixed = saved.getBlankState(mixedKey);
            check((int) Double.parseDouble(mixed.scriptState()) == expected, "Mixed tick count " + mixed);
            if (elapsed == 9) {
                placeNeg(h, new BlockPos(10, 2, 12), Direction.WEST);
                check(data.get("hits").getAsInt() == 3 && data.get("commits").getAsInt() == 1
                        && data.get("oldHits").getAsInt() == 0, "Triple shot " + data);
                cross.setEnergy(0);
                vertical.setEnergy(0);
            }
            if (elapsed == 19) {
                check(data.get("hits").getAsInt() == 1 && data.get("commits").getAsInt() == 2
                        && data.get("oldHits").getAsInt() == 3, "Triple shot history " + data);
                gen.setEnergy(0);
                mixedSource.setEnergy(0);
            }
            if (elapsed == 29) {
                h.setBlock(10, 2, 12, Blocks.AIR);
                placeNeg(h, new BlockPos(7, 2, 12), Direction.WEST);
                mixedSource.setEnergy(128);
                gen.setEnergy(128);
            }
            if (elapsed == 39) {
                check(!data.get("previous").getAsBoolean() && data.get("commits").getAsInt() == 3,
                        "Last or commit count across gap " + data);
                h.setBlock(4, 2, 12, Blocks.AIR);
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty", batch = "arc_review_path_order", timeoutTicks = 60)
    public static void transparentPhaseChangeMustNotDependOnWorkpieceOrder(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        for (int lane : new int[]{2, 7}) {
            placeDischarger(helper, new BlockPos(1, 2, lane), 160, 0, 24);
            breakdown(helper, 2, 2, lane, Direction.EAST);
            placeNeg(helper, new BlockPos(11, 2, lane), Direction.WEST);
            wirePath(helper, 1, 2, lane, 1, 2, lane + 2, 11, 2, lane + 2, 11, 2, lane);
            helper.setBlock(4, 2, lane, Blocks.POLISHED_ANDESITE);
            helper.setBlock(8, 2, lane, Blocks.POLISHED_ANDESITE);
        }
        helper.setBlock(6, 2, 2, ArcRegistration.IONIZED_ALLOY_BLANK.get());
        helper.setBlock(3, 2, 7, ArcRegistration.IONIZED_ALLOY_BLANK.get());
        var west = helper.absolutePos(new BlockPos(4, 2, 2));
        var saved = WorldArcSavedData.get(level);
        long[] first = {-1};
        helper.onEachTick(() -> {
            var earlier = saved.getBlankState(west.asLong());
            if (earlier.isCold() && first[0] < 0) return;
            if (first[0] < 0) first[0] = level.getGameTime();
            if (level.getGameTime() - first[0] != 9) return;
            helper.assertTrue(level.getBlockState(west.east(2)).is(ArcRegistration.IONIZED_ALLOY_BLOCK.get())
                    && level.getBlockState(west.south(5).west()).is(ArcRegistration.IONIZED_ALLOY_BLOCK.get()),
                    "Both paths must form a conducting T1 block");
            var counts = java.util.stream.Stream.of(west, west.east(4), west.south(5), west.south(5).east(4))
                    .map(pos -> saved.getBlankState(pos.asLong()).scriptState())
                    .map(raw -> com.google.gson.JsonParser.parseString(raw).getAsJsonObject().get("ticks").getAsInt()).toList();
            helper.assertTrue(counts.equals(java.util.List.of(10, 10, 10, 10)), "T1 in middle vs first: " + counts);
            helper.succeed();
        });
    }

    @GameTest(template = "empty", batch = "arc_review_timeout")
    public static void mixedRecipeStopsWaitingAfterTimeoutToInitial(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var generator = placeDischarger(helper, new BlockPos(1, 2, 2), 160, 0, 24);
        breakdown(helper, 2, 2, 2, Direction.EAST);
        placeNeg(helper, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(helper, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        helper.setBlock(4, 2, 2, Blocks.POLISHED_TUFF);
        var key = helper.absolutePos(new BlockPos(4, 2, 2)).asLong();
        var saved = WorldArcSavedData.get(level);
        stepArc(level);
        helper.assertTrue(saved.waiting().contains(key), "Failed to start arc_test/clock");
        level.removeBlock(generator.getBlockPos(), false);
        for (int beat = 1; beat <= 12; beat++) stepArc(level);
        helper.assertTrue(!saved.waiting().contains(key), "Still queued after 12 empty beats: " + saved.getBlankState(key));
        helper.succeed();
    }

    @GameTest(template = "empty", batch = "arc_script_clock", timeoutTicks = 75)
    public static void scriptedHeatFollowsGameTimeAndPaidBeats(GameTestHelper h) {
        var level = h.getLevel();
        var recipes = ArcRecipeIndex.get(level).byInputBlock();
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            check(!recipes.containsKey(Blocks.POLISHED_ANDESITE), "Unexpected script registration");
            h.succeed();
            return;
        }
        check(recipes.containsKey(Blocks.POLISHED_ANDESITE), "KubeJS arc builder not registered");
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 160, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 11, 1, 2, 11, 2, 2);
        h.setBlock(4, 2, 2, Blocks.POLISHED_ANDESITE);
        h.setBlock(5, 2, 2, Blocks.POLISHED_DIORITE);
        h.setBlock(6, 2, 2, Blocks.POLISHED_DIORITE);
        h.setBlock(8, 2, 2, ArcRegistration.ARC_STAND.get());
        var interrupted = placeDischarger(h, new BlockPos(1, 2, 6), 160, 0, 24);
        breakdown(h, 2, 2, 6, Direction.EAST);
        placeNeg(h, new BlockPos(11, 2, 6), Direction.WEST);
        wirePath(h, 1, 2, 6, 1, 1, 6, 11, 1, 6, 11, 2, 6);
        h.setBlock(4, 2, 6, Blocks.POLISHED_ANDESITE);
        var pos = h.absolutePos(new BlockPos(4, 2, 2));
        var stand = (com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity) level.getBlockEntity(pos.east(4));
        stand.insertItem(0, new ItemStack(net.minecraft.world.item.Items.IRON_INGOT), false);
        var saved = WorldArcSavedData.get(level);
        long[] first = {-1};
        h.onEachTick(() -> {
            var st = saved.getBlankState(pos.asLong());
            if (first[0] < 0 && st.isCold()) return;
            if (first[0] < 0) first[0] = level.getGameTime();
            long elapsed = level.getGameTime() - first[0];
            if (elapsed == 3) level.removeBlock(interrupted.getBlockPos(), false);
            if (elapsed == 8) {
                var stopped = saved.getBlankState(pos.south(4).asLong());
                var data = com.google.gson.JsonParser.parseString(stopped.scriptState()).getAsJsonObject();
                check(data.get("ticks").getAsInt() == 4 && data.get("commits").getAsInt() == 1,
                        "Removed source continued updating the workpiece " + data);
            }
            if (elapsed == 19) {
                var data = com.google.gson.JsonParser.parseString(st.scriptState()).getAsJsonObject();
                check(data.get("ticks").getAsInt() == 20 && data.get("commits").getAsInt() == 2
                        && data.get("previous").getAsInt() == 8, "Bad script clocks or last " + data);
                check(gen.getEnergy() == 144, "Wrong payment count " + gen.getEnergy());
                check(stand.getStackInSlot(0).is(net.minecraft.world.item.Items.GOLD_INGOT),
                        "Explicit conversion was lost on false");
            }
            if (elapsed == 29) {
                var data = com.google.gson.JsonParser.parseString(st.scriptState()).getAsJsonObject();
                check(data.get("ticks").getAsInt() == 30 && data.get("commits").getAsInt() == 3, "Premature heat");
            }
            if (elapsed == 30) {
                check(level.getBlockState(pos).is(Blocks.DIAMOND_BLOCK), "Tick 31 did not form the block");
                h.succeed();
            }
        });
    }

    @GameTest(template = "empty")
    public static void paidPathSharesOneStandAndOnlyOneWorkpieceWins(GameTestHelper h) {
        var level = h.getLevel();
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 80, 0, 24);
        breakdown(h, 2, 2, 2, Direction.EAST);
        placeNeg(h, new BlockPos(7, 2, 2), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 1, 2, 7, 1, 2, 7, 2, 2);
        h.setBlock(3, 2, 2, Blocks.CUT_COPPER);
        h.setBlock(4, 2, 2, Blocks.CUT_COPPER);
        h.setBlock(6, 2, 2, ArcRegistration.ARC_STAND.get());
        var stand = h.absolutePos(new BlockPos(6, 2, 2));
        var handler = level.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, stand, Direction.DOWN);
        check(handler != null, "Missing stand automation capability");
        var iron = new ItemStack(net.minecraft.world.item.Items.IRON_INGOT, 2);
        check(handler.insertItem(0, iron, true).getCount() == 1 && handler.getStackInSlot(0).isEmpty(), "Simulation changed stand");
        check(handler.insertItem(0, iron, false).getCount() == 1 && handler.extractItem(0, 1, false).isEmpty(), "Raw stock leaked");
        stepArc(level);
        check(gen.getLastTickCost() == 4, "A paid path must be charged once");
        check(level.getBlockState(stand.west(3)).is(Blocks.GOLD_BLOCK)
                && level.getBlockState(stand.west(2)).is(Blocks.CUT_COPPER), "Workpiece order or allocation failed");
        check(handler.extractItem(0, 1, false).is(net.minecraft.world.item.Items.GOLD_INGOT)
                && handler.extractItem(0, 1, false).isEmpty(), "Product missing or duplicated");
        handler.insertItem(0, iron, false);
        level.setBlockAndUpdate(stand.west(3), Blocks.AIR.defaultBlockState());
        stepArc(level);
        check(level.getBlockState(stand.west(2)).is(Blocks.GOLD_BLOCK), "Refill failed");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void silentReplacementInvalidatesWork(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(2, 2, 2));
        var saved = WorldArcSavedData.get(level);
        level.setBlock(pos, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        saved.setBlankState(pos.asLong(), new ArcBlankState(new ArcProgress("charged", -1, 0, 0,
                java.util.Map.of()), 2, 0, "one"));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        level.setBlock(pos, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        check(saved.getBlankState(pos.asLong()).isCold(), "A replacement of the same type inherited work");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void onlyForeignBlocksStopTheEntireCircuit(GameTestHelper h) {
        var level = h.getLevel();
        var gen = placeDischarger(h, new BlockPos(1, 2, 2), 80, 0, 24);
        placePos(h, new BlockPos(2, 2, 2), Direction.EAST);
        placeNeg(h, new BlockPos(5, 2, 2), Direction.WEST);
        breakdown(h, 2, 2, 5, Direction.EAST);
        placeNeg(h, new BlockPos(9, 2, 5), Direction.WEST);
        wirePath(h, 1, 2, 2, 1, 2, 5, 2, 2, 5);
        wirePath(h, 1, 2, 2, 1, 1, 2, 9, 1, 2, 9, 1, 5, 9, 2, 5);
        h.setBlock(4, 2, 5, ArcRegistration.ARC_SENSOR.get());
        if (net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            h.setBlock(7, 2, 5, Blocks.POLISHED_ANDESITE);
        }
        var sensor = h.absolutePos(new BlockPos(4, 2, 5));
        stepArc(level);
        check(WorldArcSavedData.get(level).getBlankState(sensor.east(3).asLong()).isCold(),
                "Unselected path updated its script");
        h.setBlock(7, 2, 5, Blocks.AIR);
        check(gen.getLastTickCost() == 2 && level.getSignal(sensor, Direction.UP) == 0, "Unselected sensor fired");
        for (var block : new Block[]{Blocks.WATER, Blocks.LAVA, ArcRegistration.ARC_CONDUCTOR.get()}) {
            h.setBlock(4, 2, 2, block);
            stepArc(level);
            check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FOREIGN_OBSTRUCTION && gen.getEnergy() == 78,
                    "Unexpected bypass around " + block);
        }
        h.setBlock(4, 2, 2, Blocks.STONE);
        h.setBlock(3, 2, 2, ArcRegistration.ARC_BREAKER.get());
        h.setBlock(3, 3, 2, Blocks.REDSTONE_BLOCK);
        stepArc(level);
        check(gen.getLastTickCost() == 6 && gen.getLastAge() == 0 && level.getSignal(sensor, Direction.UP) == 6,
                "Powered breaker must stop tracing before stone");
        for (var block : new Block[]{ArcRegistration.ARC_INSULATOR.get(), ArcRegistration.PHASE_CRYSTAL_BLOCK.get(),
                ArcRegistration.SCORCHED_CELESTIAL_BLANK.get()}) {
            h.setBlock(3, 2, 2, block);
            stepArc(level);
            check(gen.getLastTickCost() == 6 && gen.isInSurge(), "Lost hot state behind " + block);
        }
        h.setBlock(3, 2, 2, Blocks.AIR);
        for (var block : new Block[]{Blocks.PISTON_HEAD, Blocks.MOVING_PISTON, Blocks.PISTON,
                Blocks.STICKY_PISTON, Blocks.STONE}) {
            h.setBlock(4, 2, 2, block);
            stepArc(level);
            check(gen.getLastTickCost() == 6 && level.getSignal(sensor, Direction.UP) == 6, "Blocked other branch " + block);
        }
        h.setBlock(4, 2, 2, Blocks.AIR);
        h.setBlock(6, 2, 5, Blocks.GLASS);
        stepArc(level);
        check(gen.getLastTickCost() == 2 && level.getSignal(sensor, Direction.UP) == 0,
                "Glass on an unselected path must not stop the shorter path");
        h.setBlock(6, 2, 5, Blocks.STONE);
        stepArc(level);
        check(gen.getLastTickCost() == 2
                && level.getSignal(sensor, Direction.UP) == 0, "Stone must only insulate its branch");
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void sensorTakesLongestPaidArcAndClampsAtFifteen(GameTestHelper h) {
        var level = h.getLevel();
        var x = placeDischarger(h, new BlockPos(1, 4, 7), 80, 0, 24);
        breakdown(h, 2, 4, 7, Direction.EAST);
        placeNeg(h, new BlockPos(16, 4, 7), Direction.WEST);
        wirePath(h, 1, 4, 7, 1, 3, 7, 16, 3, 7, 16, 4, 7);
        var z = placeDischarger(h, new BlockPos(7, 4, 1), 80, 0, 24);
        breakdown(h, 7, 4, 2, Direction.SOUTH);
        placeNeg(h, new BlockPos(7, 4, 15), Direction.NORTH);
        wirePath(h, 7, 4, 1, 7, 5, 1, 7, 5, 15, 7, 4, 15);
        h.setBlock(7, 4, 7, ArcRegistration.ARC_SENSOR.get());
        h.setBlock(8, 4, 8, ArcRegistration.ARC_SENSOR.get());
        var sensor = h.absolutePos(new BlockPos(7, 4, 7));
        stepArc(level);
        check(x.getLastTickCost() == 13 && z.getLastTickCost() == 12 && level.getSignal(sensor, Direction.NORTH) == 13,
                "Crossing arcs must report the longer length");
        check(level.getSignal(sensor.south().east(), Direction.SOUTH) == 0, "Neighbor arc triggered sensor");
        h.setBlock(16, 4, 7, Blocks.AIR);
        placeNeg(h, new BlockPos(20, 4, 7), Direction.WEST);
        wirePath(h, 16, 3, 7, 20, 3, 7, 20, 4, 7);
        stepArc(level);
        check(x.getLastTickCost() == 17 && level.getSignal(sensor, Direction.NORTH) == 15, "Missing cap");
        x.setEnergy(0);
        z.setEnergy(0);
        stepArc(level);
        check(level.getSignal(sensor, Direction.NORTH) == 0, "Unpaid path powered sensor");
        h.succeed();
    }

    private static void starter(GameTestHelper h, int x, int y, int z) {
        placePos(h, new BlockPos(x, y, z), Direction.EAST);
        placeNeg(h, new BlockPos(x + 13, y, z), Direction.WEST);
        for (int i = 1; i <= 12; i++) {
            h.setBlock(x + i, y, z, i == 1 || i == 12
                    ? ArcRegistration.PHASE_CRYSTAL_BLANK.get() : ArcRegistration.IONIZED_ALLOY_BLANK.get());
        }
    }

    private enum Intervention { NONE, MATRIX, ROTATE, DISABLE, OBSTRUCT, PISTON, BREAKER, ATTACH, CATALYST }

    @GameTest(template = "empty")
    public static void fiveBeatStaticCore(GameTestHelper h) {
        // A nearby but independent enhanced circuit must not invalidate the challenge.
        placeDischarger(h, new BlockPos(17, 3, 9), 80, 0, 24);
        h.setBlock(17, 4, 9, ArcRegistration.INSTANT_DISCHARGE_MATRIX.get());
        breakdown(h, 18, 3, 9, Direction.EAST);
        placeNeg(h, new BlockPos(23, 3, 9), Direction.WEST);
        wirePath(h, 17, 3, 9, 17, 2, 9, 23, 2, 9, 23, 3, 9);
        staticCore(h, Intervention.NONE);
    }

    @GameTest(template = "empty")
    public static void removedMatrixOnIndirectCircuitStillDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.MATRIX, Intervention.NONE);
    }

    @GameTest(template = "empty")
    public static void restoredPrismStillDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.ROTATE);
    }

    @GameTest(template = "empty")
    public static void temporaryRedstoneDisableStillDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.DISABLE);
    }

    @GameTest(template = "empty")
    public static void temporaryObstructionStillDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.OBSTRUCT, Intervention.PISTON);
    }

    @GameTest(template = "empty")
    public static void openBreakerDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.BREAKER);
    }

    @GameTest(template = "empty")
    public static void temporaryMatrixDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.ATTACH);
    }

    @GameTest(template = "empty")
    public static void changingIonizationNextToPathDisqualifies(GameTestHelper h) {
        staticCore(h, Intervention.CATALYST);
    }

    private static void staticCore(GameTestHelper h, Intervention... rounds) {
        var level = h.getLevel();
        var a = placeDischarger(h, new BlockPos(0, 3, 0), 80, 0, 24);
        var b = placeDischarger(h, new BlockPos(6, 0, 4), 80, 0, 24);
        placePos(h, new BlockPos(1, 3, 5), Direction.EAST);
        placeNeg(h, new BlockPos(8, 3, 5), Direction.WEST);
        placePos(h, new BlockPos(5, 3, 1), Direction.SOUTH);
        placeNeg(h, new BlockPos(4, 1, 5), Direction.UP);
        placePos(h, new BlockPos(6, 1, 5), Direction.UP);
        placeNeg(h, new BlockPos(6, 14, 5), Direction.DOWN);
        h.setBlock(2, 3, 5, ArcRegistration.ARC_SENSOR.get());
        h.setBlock(2, 4, 5, Blocks.REDSTONE_LAMP);
        var prism = ArcRegistration.ARC_PRISM.get().defaultBlockState();
        h.setBlock(5, 3, 6, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.SLASH));
        h.setBlock(4, 3, 6, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.BACKSLASH));
        h.setBlock(4, 3, 4, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.ZD));
        h.setBlock(4, 4, 4, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.ZU));
        h.setBlock(4, 4, 5, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.ZD));
        wirePath(h, 1, 3, 5, 0, 3, 5, 0, 3, 0, 8, 3, 0, 8, 3, 5);
        wirePath(h, 0, 3, 5, 0, 0, 5, 4, 0, 5, 4, 1, 5);
        wirePath(h, 0, 3, 5, 0, 3, 12, 13, 3, 12, 13, 3, 10);
        wirePath(h, 6, 1, 5, 6, 0, 5, 6, 0, 4, 16, 0, 4, 16, 14, 4, 6, 14, 4, 6, 14, 5);
        wirePath(h, 10, 0, 2, 10, 0, 4, 23, 0, 4, 23, 0, 2);
        var advancement = level.getServer().getAdvancements().get(
                ResourceLocation.fromNamespaceAndPath("ae2lt", "main/static_arc"));
        check(advancement != null, "Missing static arc challenge");
        // A server player receives advancements without creating a client login or a mod handshake.
        var player = new ServerPlayer(level.getServer(), level,
                new GameProfile(UUID.randomUUID(), "ArcOperator"),
                ClientInformation.createDefault());
        level.players().add(player);
        try {
            a.setPlacedBy(player.getUUID());
            var progress = player.getAdvancements().getOrStartProgress(advancement);
            for (Intervention intervention : rounds) {
                a.setEnergy(80);
                b.setEnergy(80);
                starter(h, 0, 3, 10);
                starter(h, 10, 0, 2);
                h.setBlock(4, 3, 5, ArcRegistration.CELESTIAL_BLANK.get());
                h.setBlock(5, 3, 5, ArcRegistration.FIRMAMENT_ARC_BLANK.get());
                h.setBlock(6, 3, 5, ArcRegistration.PHASE_CRYSTAL_BLANK.get());
                if (intervention == Intervention.MATRIX) {
                    h.setBlock(6, 1, 4, ArcRegistration.INSTANT_DISCHARGE_MATRIX.get());
                } else if (intervention == Intervention.BREAKER) {
                    h.setBlock(2, 3, 5, ArcRegistration.ARC_BREAKER.get());
                } else if (intervention == Intervention.DISABLE) {
                    a.setRedstoneMode(ArcDischargerBlockEntity.RedstoneMode.HIGH);
                    h.setBlock(0, 4, 0, Blocks.REDSTONE_BLOCK);
                }
                int[] costsA = {12, 18, 6, 12, 12, 0};
                int[] costsB = {12, 12, 12, 0, 0, 0};
                for (int i = 0; i < costsA.length; i++) {
                    stepArc(level);
                    check(a.getLastTickCost() == costsA[i] && b.getLastTickCost() == costsB[i],
                            "Beat " + i + " A=" + a.getLastTickCost() + " " + a.getLastStatus()
                                    + " B=" + b.getLastTickCost() + " " + b.getLastStatus());
                    if (i == 0) {
                        switch (intervention) {
                            case CATALYST -> {
                                h.setBlock(3, 4, 5, ArcRegistration.PHASE_CORE_BLOCK.get());
                                h.setBlock(3, 4, 5, Blocks.AIR);
                            }
                            case ATTACH -> {
                                h.setBlock(6, 1, 4, ArcRegistration.INSTANT_DISCHARGE_MATRIX.get());
                                h.setBlock(6, 1, 4, Blocks.AIR);
                            }
                            case ROTATE -> {
                                h.setBlock(5, 3, 6, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.ZD));
                                h.setBlock(5, 3, 6, prism.setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.SLASH));
                            }
                            case DISABLE -> {
                                h.setBlock(0, 4, 0, Blocks.AIR);
                                h.setBlock(0, 4, 0, Blocks.REDSTONE_BLOCK);
                            }
                            case PISTON -> {
                                var piston = h.absolutePos(new BlockPos(3, 5, 5));
                                h.setBlock(3, 5, 5, Blocks.PISTON.defaultBlockState()
                                        .setValue(BlockStateProperties.FACING, Direction.DOWN));
                                h.setBlock(3, 4, 5, Blocks.STONE);
                                h.setBlock(3, 6, 5, Blocks.REDSTONE_BLOCK);
                                var state = level.getBlockState(piston);
                                check(state.triggerEvent(level, piston, 0, Direction.DOWN.get3DDataValue()), "Piston event");
                                h.assertBlockPresent(Blocks.MOVING_PISTON, 3, 3, 5);
                                h.setBlock(3, 3, 5, Blocks.AIR);
                                h.setBlock(3, 4, 5, Blocks.AIR);
                                h.setBlock(3, 5, 5, Blocks.AIR);
                                h.setBlock(3, 6, 5, Blocks.AIR);
                            }
                            case OBSTRUCT -> {
                                h.setBlock(3, 3, 5, Blocks.STONE);
                                h.setBlock(3, 3, 5, Blocks.AIR);
                            }
                        }
                    }
                    if (i == 2) {
                        h.assertBlockPresent(ArcRegistration.PHASE_CRYSTAL_BLOCK.get(), 6, 3, 5);
                        if (intervention == Intervention.MATRIX) h.setBlock(6, 1, 4, Blocks.AIR);
                    }
                    if (i == 3) {
                        var state = WorldArcSavedData.get(level).getBlankState(h.absolutePos(new BlockPos(4, 3, 5)).asLong());
                        check(state.idleTicks() == 1 && state.lockedAxesMask() == 0, "Partial lock saved axes");
                        check(h.getBlockState(new BlockPos(5, 3, 5)).getValue(ArcPrismBlock.PRISM_KIND)
                                == ArcPrismKind.BACKSLASH, "T4 did not lock on Z");
                    }
                    if (i >= 4) h.assertBlockPresent(ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get(), 4, 3, 5);
                    check(progress.isDone() == (intervention == Intervention.NONE && i >= 4), "Wrong advancement state for " + intervention + " on beat " + i);
                }
                check(a.getEnergy() == 20 && b.getEnergy() == 44, "Expected 96 energy total");
            }
        } finally {
            level.players().remove(player);
            player.getAdvancements().stopListening();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void stickyPistonCannotMovePrismAndDischargerNbtPersists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (var entry : ArcRegistration.allBlocks()) {
            var state = entry.get().defaultBlockState();
            boolean movable = state.getBlock() instanceof ArcBlankBlock;
            check((state.getPistonPushReaction() == PushReaction.NORMAL) == movable,
                    "Unexpected push reaction " + entry.getId());
        }
        BlockPos pistonPos = helper.absolutePos(new BlockPos(4, 2, 4));
        BlockPos prismStart = helper.absolutePos(new BlockPos(5, 2, 4));
        BlockPos prismTarget = helper.absolutePos(new BlockPos(6, 2, 4));
        BlockPos powerPos = helper.absolutePos(new BlockPos(4, 3, 4));

        level.setBlockAndUpdate(pistonPos, Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(prismStart, ArcRegistration.ARC_PRISM.get().defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.SLASH));
        level.setBlockAndUpdate(powerPos, Blocks.REDSTONE_BLOCK.defaultBlockState());

        BlockPos blank = prismStart.south(3);
        level.setBlockAndUpdate(blank.west(), Blocks.STICKY_PISTON.defaultBlockState()
                .setValue(PistonBaseBlock.FACING, Direction.EAST));
        var cold = ArcRegistration.CELESTIAL_BLANK.get().defaultBlockState();
        level.setBlockAndUpdate(blank, cold);
        level.setBlockAndUpdate(blank, cold.setValue(ArcBlankBlock.HEAT, 2));
        var saved = WorldArcSavedData.get(level);
        saved.setBlankState(blank.asLong(), new ArcBlankState(new ArcProgress("excited", -1, 0, 1, java.util.Map.of()), 2, 0, ""));
        level.setBlockAndUpdate(blank.west().above(), Blocks.REDSTONE_BLOCK.defaultBlockState());

        // Also verify ArcDischargerBlockEntity NBT persistence round-trip
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(10, 2, 10), 120, 12, 32);
        gen.setEnergy(77);
        gen.setRedstoneMode(ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE);
        gen.onNeighborRedstoneChanged(true); // latches 5 pulse ticks
        CompoundTag savedTag = gen.saveWithoutMetadata(level.registryAccess());

        ArcDischargerBlockEntity loaded = new ArcDischargerBlockEntity(gen.getBlockPos(), gen.getBlockState());
        loaded.loadWithComponents(savedTag, level.registryAccess());
        check(loaded.getEnergy() == 77, "NBT energy mismatch: " + loaded.getEnergy());
        check(loaded.getBaseMaxEnergy() == 120, "NBT maxEnergy mismatch");
        check(loaded.getChargeRate() == 12, "NBT chargeRate mismatch");
        check(loaded.getBaseMaxPower() == 32, "NBT maxPower mismatch");
        check(loaded.getRedstoneMode() == ArcDischargerBlockEntity.RedstoneMode.SINGLE_PULSE, "NBT redstoneMode mismatch");
        check(loaded.getPulseRemainingTicks() == 5, "NBT pulseRemainingTicks mismatch: " + loaded.getPulseRemainingTicks());

        helper.runAfterDelay(4, () -> {
            check(level.getBlockState(prismStart).is(ArcRegistration.ARC_PRISM.get())
                    && level.getBlockState(prismTarget).isAir(), "Sticky piston moved a fixed prism");
            check(level.getBlockState(blank.east()).equals(cold), "Moved blank must appear cold");
            check(saved.getBlankState(blank.asLong()).isCold() && saved.getBlankState(blank.east().asLong()).isCold(),
                    "Piston transfer retained blank progress");
            helper.succeed();
        });
    }
}
