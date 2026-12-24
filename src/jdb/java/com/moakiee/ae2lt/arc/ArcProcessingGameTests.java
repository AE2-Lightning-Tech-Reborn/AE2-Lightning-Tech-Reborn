package com.moakiee.ae2lt.arc;

import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.arc.block.ArcBlankBlock;
import com.moakiee.ae2lt.arc.block.ArcDeflectorBlock;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcPrismBlock;
import com.moakiee.ae2lt.arc.block.ArcFirmamentCoreBlock;
import com.moakiee.ae2lt.arc.block.ProgrammableElectrodeBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDeflectorBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.blockentity.ProgrammableElectrodeBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcPrismKind;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.engine.ArcSchedule;
import com.moakiee.ae2lt.arc.recipe.ArcRecipeIndex;
import com.moakiee.ae2lt.arc.world.WorldArcSavedData;
import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.piston.PistonBaseBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * End-to-end Minecraft 1.21.1 / NeoForge GameTestServer suite for World Arc Processing (v4).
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

    private static ProgrammableElectrodeBlockEntity placeProgPos(GameTestHelper helper, BlockPos rel, Direction facing, ArcSchedule schedule) {
        BlockPos abs = helper.absolutePos(rel);
        helper.getLevel().setBlockAndUpdate(abs,
                ArcRegistration.PROGRAMMABLE_ARC_ELECTRODE.get().defaultBlockState().setValue(ProgrammableElectrodeBlock.FACING, facing));
        ProgrammableElectrodeBlockEntity be = (ProgrammableElectrodeBlockEntity) helper.getLevel().getBlockEntity(abs);
        check(be != null, "Missing ProgrammableElectrodeBlockEntity at " + rel);
        be.setSchedule(schedule);
        return be;
    }

    private static void placeNeg(GameTestHelper helper, BlockPos rel, Direction facing) {
        helper.getLevel().setBlockAndUpdate(helper.absolutePos(rel),
                ArcRegistration.ARC_NEGATIVE_ELECTRODE.get().defaultBlockState().setValue(ArcElectrodeBlock.FACING, facing));
    }

    @GameTest(template = "empty")
    public static void idleDeflectorFollowsGlobalBeat(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 2, 2));
        level.setBlockAndUpdate(pos, ArcRegistration.ARC_DEFLECTOR.get().defaultBlockState());
        var deflector = (ArcDeflectorBlockEntity) level.getBlockEntity(pos);
        deflector.setSchedule(ArcSchedule.cycle(2, 1 << (int) ((nextManualArcTick + 1) % 2)));
        stepArc(level);
        check(!level.getBlockState(pos).getValue(ArcDeflectorBlock.ACTIVE), "Idle mirror stayed lit on straight beat");
        stepArc(level);
        check(level.getBlockState(pos).getValue(ArcDeflectorBlock.ACTIVE), "Idle mirror did not light on turning beat");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void deflectorSwitchesOnGlobalBeatAndRestoresMirror(GameTestHelper helper) {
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
        var deflector = (ArcDeflectorBlockEntity) level.getBlockEntity(pos);
        var schedule = ArcSchedule.cycle(2, 1 << (int) ((nextManualArcTick + 1) % 2));
        deflector.setSchedule(schedule);
        CompoundTag tag = deflector.saveWithoutMetadata(level.registryAccess());
        deflector.cycleMirror();
        deflector.loadWithComponents(tag, level.registryAccess());
        check(deflector.getMirror() == ArcPrismKind.SLASH, "Mirror did not reload");
        stepArc(level);
        check(gen.getLastTickCost() == 2, "Inactive beat should fire east");
        stepArc(level);
        check(gen.getLastTickCost() == 5 && gen.getEnergy() == 73, "Active beat should fire north");
        check(deflector.getSchedule().equals(schedule), "Schedule did not reload");
        level.setBlockAndUpdate(pos.north(), Blocks.STONE.defaultBlockState());
        stepArc(level);
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.NO_OPEN_PATH, "Blocked turn fell back east");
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
    public static void permeabilityAirAndAe2CablePass_glassAndWaterBlock(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 2, 2), 60, 0, 20);
        placePos(helper, new BlockPos(2, 2, 4), Direction.EAST);
        placeNeg(helper, new BlockPos(5, 2, 4), Direction.WEST); // 2-cell gap: (3,2,4) & (4,2,4)
        wire(helper, new BlockPos(2, 2, 2), new BlockPos(2, 2, 4));
        wire(helper, new BlockPos(2, 2, 2), new BlockPos(5, 2, 2));
        wire(helper, new BlockPos(5, 2, 2), new BlockPos(5, 2, 4));

        // 1. Air passes -> fires
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING,
                "Air gap should fire, got " + gen.getLastStatus());

        // 2. AE2 CableBus passes like ordinary air -> still fires!
        BlockPos mid = helper.absolutePos(new BlockPos(3, 2, 4));
        level.setBlockAndUpdate(mid, AEBlocks.CABLE_BUS.block().defaultBlockState());
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING,
                "AE2 CableBus should allow arc pass-through, got " + gen.getLastStatus());

        // 3. Glass strictly blocks arc
        level.setBlockAndUpdate(mid, Blocks.GLASS.defaultBlockState());
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.NO_OPEN_PATH,
                "Glass must block arc, got " + gen.getLastStatus());

        // 4. Water strictly blocks arc
        level.setBlockAndUpdate(mid, Blocks.WATER.defaultBlockState());
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.NO_OPEN_PATH,
                "Water must block arc, got " + gen.getLastStatus());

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
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 1, 2), 100, 0, 20);
        // Ignition gap at z=3 (2 cells) driven by programmable electrode ON only at current tick
        long ignTick = nextManualArcTick;
        placeProgPos(helper, new BlockPos(2, 2, 3), Direction.EAST, ArcSchedule.onceBits(1));
        // Use explicit single-tick cycle or pulse? Wait: programmable electrode uses arcTick!
        // Use a simple piston or manually toggle programmable electrode between tick 0 and tick 1:
        ProgrammableElectrodeBlockEntity prog = (ProgrammableElectrodeBlockEntity)
                level.getBlockEntity(helper.absolutePos(new BlockPos(2, 2, 3)));
        check(prog != null, "Missing prog electrode");
        prog.setSchedule(ArcSchedule.always());
        placeNeg(helper, new BlockPos(5, 2, 3), Direction.WEST);

        // Main L=12 line at z=6: pos(2,2,6 E) -> neg(15,2,6 W), blank at (8,2,6)
        placePos(helper, new BlockPos(2, 2, 6), Direction.EAST);
        placeNeg(helper, new BlockPos(15, 2, 6), Direction.WEST);
        BlockPos blankPos = helper.absolutePos(new BlockPos(8, 2, 6));
        level.setBlockAndUpdate(blankPos, ArcRegistration.PHASE_CRYSTAL_BLANK.get().defaultBlockState());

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
        prog.setSchedule(ArcSchedule.cycle(16, 0));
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
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 1, 2), 100, 0, 24);
        // Ignition gap at z=3
        ProgrammableElectrodeBlockEntity prog = placeProgPos(helper, new BlockPos(2, 2, 3), Direction.EAST, ArcSchedule.always());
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
        prog.setSchedule(ArcSchedule.cycle(16, 0));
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
        ServerLevel level = helper.getLevel();
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(2, 1, 2), 200, 0, 24);
        ProgrammableElectrodeBlockEntity ign = placeProgPos(helper, new BlockPos(2, 2, 3), Direction.EAST, ArcSchedule.always());
        placeNeg(helper, new BlockPos(5, 2, 3), Direction.WEST);

        // Warm line L=6 at z=6: pos(5,2,6 E) -> neg(12,2,6 W), blank at (8,2,6)
        // High-energy line L=12 at z=6: pos(2,2,6 E) -> neg(15,2,6 W), blank at (8,2,6)
        // Wait: put warm line on z=6 using a programmable electrode at (5,2,6) and removable/toggleable neg!
        // Simpler: warm line along Z-axis? No, T4 X-axis lock test -> warm along Z (L=6) and lock along X (L=12)!
        // Warm line Z-axis (L=6): progPos(8,2,3 S) -> neg(8,2,10 N) passing through (8,2,6) (cells z=4..9 = 6 cells!)
        // Lock line X-axis (L=12): progPos(2,2,6 E) -> neg(15,2,6 W) passing through (8,2,6) (cells x=3..14 = 12 cells!)
        ProgrammableElectrodeBlockEntity warmProg = placeProgPos(helper, new BlockPos(8, 2, 3), Direction.SOUTH, ArcSchedule.cycle(16, 0));
        placeNeg(helper, new BlockPos(8, 2, 10), Direction.NORTH);
        ProgrammableElectrodeBlockEntity lockProg = placeProgPos(helper, new BlockPos(2, 2, 6), Direction.EAST, ArcSchedule.cycle(16, 0));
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
        ign.setSchedule(ArcSchedule.cycle(16, 0));
        lockProg.setSchedule(ArcSchedule.always());
        stepArc(level);
        check(level.getBlockState(blankPos).is(ArcRegistration.SCORCHED_FIRMAMENT_ARC_BLANK.get()),
                "Unpreheated L=12 hit on T4 must scorch into scorched_firmament_arc_blank!");

        // Part B: Replace with fresh firmament_arc_blank, preheat 2 warm ticks (L=6), then X-axis L=12 lock -> SLASH prism!
        level.setBlockAndUpdate(blankPos, ArcRegistration.FIRMAMENT_ARC_BLANK.get().defaultBlockState());
        lockProg.setSchedule(ArcSchedule.cycle(16, 0));
        warmProg.setSchedule(ArcSchedule.always());
        stepArc(level); // heat 0 -> 1
        check(level.getBlockState(blankPos).getValue(ArcBlankBlock.HEAT) == 1, "Expected HEAT=1 after 1 warm tick");
        stepArc(level); // heat 1 -> 2 (excited!)
        check(level.getBlockState(blankPos).getValue(ArcBlankBlock.HEAT) == 2, "Expected HEAT=2 after 2 warm ticks");

        warmProg.setSchedule(ArcSchedule.cycle(16, 0));
        lockProg.setSchedule(ArcSchedule.always());
        stepArc(level); // X-axis L=12 lock!
        BlockState formed = level.getBlockState(blankPos);
        check(formed.is(ArcRegistration.FIRMAMENT_ARC_CORE_BLOCK.get()),
                "Preheated T4 should form firmament_arc_core_block, got " + formed.getBlock());
        check(formed.getValue(ArcFirmamentCoreBlock.PRISM_KIND) == ArcPrismKind.SLASH,
                "X-axis lock must polarize T4 to SLASH ('/'), got " + formed.getValue(ArcFirmamentCoreBlock.PRISM_KIND));

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void t5CelestialCore3DSteppedAxisAccumulation(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // 3D T5 setup around center blank at (8, 6, 8) using 20x12x20 template!
        // Wait: template height is 12 (y=0..11), so vertical L=12 needs 2 prisms bending horizontally into vertical!
        // Y-axis L=12 via prism bend:
        // progPos(2,2,8 E) -> (3..7,2,8) [5] -> prism XU at (8,2,8) bends E->U [6] -> (8,3..8,8) [12! passes (8,6,8) on Y-axis!] -> neg(8,9,8 DOWN)
        // Wait: count exact steps for Y-line:
        // (3,2,8),(4,2,8),(5,2,8),(6,2,8),(7,2,8) = 5
        // (8,2,8) prism XU (E->U) = 6
        // (8,3,8),(8,4,8),(8,5,8),(8,6,8 [Y!]),(8,7,8),(8,8,8) = 12 steps!
        // neg at (8,9,8) facing DOWN!
        // X-axis L=12: progPos(1,6,8 E) -> (2..13,6,8) [12! passes (8,6,8) on X!] -> neg(14,6,8 W)
        // Z-axis L=12: progPos(8,6,1 S) -> (8,6,2..13) [12! passes (8,6,8) on Z!] -> neg(8,6,14 N)
        // Warm Z-line L=6: progPos(8,6,4 S)? No, that would block Z-axis L=12! Put warm line via Y-prism or X-axis:
        // Actually put warm line at X-axis using a second progPos? Wait: progPos blocks incoming rays!
        // Even cleaner: warm line along X using prism? No: warm line on Z-axis at (8,6,8) isn't blocked if we use a Deflector or just toggleable electrodes,
        // OR put warm line along X using (5,2,8) -> wait: X-axis L=12 is at (1..14,6,8), Z-axis L=12 is at (8,6,1..14), Y-axis L=12 is at (8,2..9,8)!
        // We can simply place warm line's progPos at (5,6,8) during warm ticks, then remove it before X-axis L=12 lock! (Just like a piston or clean stage setup)
        ArcDischargerBlockEntity gen = placeDischarger(helper, new BlockPos(1, 1, 1), 300, 0, 32);
        ProgrammableElectrodeBlockEntity ign = placeProgPos(helper, new BlockPos(2, 1, 2), Direction.EAST, ArcSchedule.always());
        placeNeg(helper, new BlockPos(5, 1, 2), Direction.WEST);

        // Build all 3 long-axis lines (initially disabled via schedule)
        ProgrammableElectrodeBlockEntity xLock = placeProgPos(helper, new BlockPos(1, 6, 8), Direction.EAST, ArcSchedule.cycle(16, 0));
        placeNeg(helper, new BlockPos(14, 6, 8), Direction.WEST);

        ProgrammableElectrodeBlockEntity zLock = placeProgPos(helper, new BlockPos(8, 6, 1), Direction.SOUTH, ArcSchedule.cycle(16, 0));
        placeNeg(helper, new BlockPos(8, 6, 14), Direction.NORTH);

        ProgrammableElectrodeBlockEntity yLock = placeProgPos(helper, new BlockPos(2, 2, 8), Direction.EAST, ArcSchedule.cycle(16, 0));
        level.setBlockAndUpdate(helper.absolutePos(new BlockPos(8, 2, 8)),
                ArcRegistration.ARC_PRISM.get().defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.XU));
        placeNeg(helper, new BlockPos(8, 9, 8), Direction.DOWN);

        // Connect all electrodes to gen(1,1,1) along outer frame (x=1, x=15, z=1, z=15, y=1, y=10)
        wire(helper, new BlockPos(1, 1, 1), new BlockPos(1, 1, 8));
        wire(helper, new BlockPos(1, 1, 2), new BlockPos(2, 1, 2));
        wire(helper, new BlockPos(1, 1, 1), new BlockPos(15, 1, 1));
        wire(helper, new BlockPos(5, 1, 1), new BlockPos(5, 1, 2));
        wire(helper, new BlockPos(1, 1, 8), new BlockPos(1, 6, 8));
        wire(helper, new BlockPos(1, 2, 8), new BlockPos(2, 2, 8));
        wire(helper, new BlockPos(8, 1, 1), new BlockPos(8, 6, 1));
        wire(helper, new BlockPos(15, 1, 1), new BlockPos(15, 1, 15));
        wire(helper, new BlockPos(15, 1, 8), new BlockPos(15, 6, 8));
        wire(helper, new BlockPos(15, 6, 8), new BlockPos(14, 6, 8));
        wire(helper, new BlockPos(15, 1, 15), new BlockPos(8, 1, 15));
        wire(helper, new BlockPos(8, 1, 15), new BlockPos(8, 6, 15));
        wire(helper, new BlockPos(8, 6, 15), new BlockPos(8, 6, 14));
        wire(helper, new BlockPos(8, 6, 15), new BlockPos(8, 10, 15));
        wire(helper, new BlockPos(8, 10, 15), new BlockPos(8, 10, 8));
        wire(helper, new BlockPos(8, 10, 8), new BlockPos(8, 9, 8));

        BlockPos blankPos = helper.absolutePos(new BlockPos(8, 6, 8));
        level.setBlockAndUpdate(blankPos, ArcRegistration.CELESTIAL_BLANK.get().defaultBlockState());

        // Temporary warm-arc electrode along X (L=6: pos(5,6,8 E) -> neg(12,6,8 W), connected via y=5 bus)
        BlockPos warmPosRel = new BlockPos(5, 6, 8);
        BlockPos warmNegRel = new BlockPos(12, 6, 8);
        placePos(helper, warmPosRel, Direction.EAST);
        placeNeg(helper, warmNegRel, Direction.WEST);
        wire(helper, new BlockPos(1, 5, 8), new BlockPos(5, 5, 8));
        wire(helper, new BlockPos(5, 5, 8), new BlockPos(5, 6, 8));
        wire(helper, new BlockPos(15, 5, 8), new BlockPos(12, 5, 8));
        wire(helper, new BlockPos(12, 5, 8), new BlockPos(12, 6, 8));

        // Tick 0: ignite on 2-cell gap
        stepArc(level);
        check(gen.getLastStatus() == ArcRouteSelector.CircuitStatus.FIRING, "T5 tick 0 ignition failed");

        // Tick 1 & 2: warm preheat L=6 -> HEAT=2
        ign.setSchedule(ArcSchedule.cycle(16, 0));
        stepArc(level);
        check(level.getBlockState(blankPos).getValue(ArcBlankBlock.HEAT) == 1, "T5 expected HEAT=1");
        stepArc(level);
        check(level.getBlockState(blankPos).getValue(ArcBlankBlock.HEAT) == 2, "T5 expected HEAT=2");

        // Remove temporary warm electrodes so X-axis L=12 is clear
        level.setBlockAndUpdate(helper.absolutePos(warmPosRel), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(helper.absolutePos(warmNegRel), Blocks.AIR.defaultBlockState());

        // Tick 3: stepped lock X-axis (L=12)
        xLock.setSchedule(ArcSchedule.always());
        stepArc(level);
        check(level.getBlockState(blankPos).is(ArcRegistration.CELESTIAL_BLANK.get()), "T5 needs 3 axes, only X locked so far");

        // Tick 4: stepped lock Z-axis (L=12)
        xLock.setSchedule(ArcSchedule.cycle(16, 0));
        zLock.setSchedule(ArcSchedule.always());
        stepArc(level);
        check(level.getBlockState(blankPos).is(ArcRegistration.CELESTIAL_BLANK.get()), "T5 needs 3 axes, X+Z locked so far");

        // Tick 5: stepped lock Y-axis (L=12 via XU prism) -> FORMS T5 Celestial Singularity Core!
        zLock.setSchedule(ArcSchedule.cycle(16, 0));
        yLock.setSchedule(ArcSchedule.always());
        stepArc(level);
        check(level.getBlockState(blankPos).is(ArcRegistration.CELESTIAL_SINGULARITY_CORE_BLOCK.get()),
                "T5 Celestial Singularity Core should form on 3rd orthogonal axis (Y) lock! got "
                        + level.getBlockState(blankPos).getBlock() + " status=" + gen.getLastStatus());

        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stickyPistonMovesPrismAndDischargerNbtPersists(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        // Verify sticky piston can push ArcPrismBlock cleanly
        BlockPos pistonPos = helper.absolutePos(new BlockPos(4, 2, 4));
        BlockPos prismStart = helper.absolutePos(new BlockPos(5, 2, 4));
        BlockPos prismTarget = helper.absolutePos(new BlockPos(6, 2, 4));
        BlockPos powerPos = helper.absolutePos(new BlockPos(4, 3, 4));

        level.setBlockAndUpdate(pistonPos, Blocks.STICKY_PISTON.defaultBlockState().setValue(PistonBaseBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(prismStart, ArcRegistration.ARC_PRISM.get().defaultBlockState().setValue(ArcPrismBlock.PRISM_KIND, ArcPrismKind.SLASH));
        level.setBlockAndUpdate(powerPos, Blocks.REDSTONE_BLOCK.defaultBlockState());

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

        // Wait 4 game ticks for vanilla sticky piston extension to finish moving the prism
        helper.runAfterDelay(4, () -> {
            BlockState moved = level.getBlockState(prismTarget);
            check(moved.is(ArcRegistration.ARC_PRISM.get()),
                    "Sticky piston should push arc_prism to target pos, got " + moved.getBlock());
            check(moved.getValue(ArcPrismBlock.PRISM_KIND) == ArcPrismKind.SLASH,
                    "Sticky piston must preserve prism_kind orientation");
            helper.succeed();
        });
    }
}
