package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Test-only blocks with no production integration. Both callbacks must still run. */
@PrefixGameTestTemplate(false)
public final class PhaseLockBlockContactGameTests {
    @EventBusSubscriber(modid = "ae2lt")
    public static final class Fixture {
        private static Block floor;
        private static Block field;

        @SubscribeEvent
        public static void registerTests(RegisterGameTestsEvent event) {
            if (Boolean.getBoolean("ae2lt.phaseContactTests")) event.register(PhaseLockBlockContactGameTests.class);
        }

        @SubscribeEvent
        public static void register(RegisterEvent event) {
            if (!Boolean.getBoolean("ae2lt.phaseContactTests")) return;
            event.register(Registries.BLOCK, ResourceLocation.parse("ae2lt:test_push_floor"),
                    () -> floor = new Block(BlockBehaviour.Properties.of()) {
                        @Override
                        public void stepOn(Level level, BlockPos pos, BlockState state, Entity entity) {
                            entity.push(0.25, 0, 0);
                            entity.addTag("stepped");
                        }
                    });
            event.register(Registries.BLOCK, ResourceLocation.parse("ae2lt:test_push_field"),
                    () -> field = new Block(BlockBehaviour.Properties.of().noCollission()) {
                        @Override
                        protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
                            if (!entity.addTag("entered")) return;
                            entity.addDeltaMovement(new Vec3(0.25, 0.4, 0));
                            entity.move(MoverType.SELF, new Vec3(0.125, 0, 0));
                        }
                    });
        }
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void stepOnCannotPushAWalkingPlayer(GameTestHelper h) {
        PhaseLockMovementGameTests.floor(h, Fixture.floor.defaultBlockState());
        checkContact(h, "stepped", false);
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void insideBlockCannotAddVelocityOrMovePlayer(GameTestHelper h) {
        PhaseLockMovementGameTests.floor(h, Blocks.STONE.defaultBlockState());
        h.setBlock(new BlockPos(3, 1, 3), Fixture.field);
        checkContact(h, "entered", true);
    }

    private static void checkContact(GameTestHelper h, String tag, boolean directMove) {
        for (boolean locked : new boolean[]{false, true}) {
            var player = PhaseLockMovementGameTests.player(h, new Vec3(3.5, 1, 3.5));
            var start = player.position();
            player.setDeltaMovement(0, -0.08, 0);
            try {
                PhaseFlightMovementGuard.updatePhaseLockProtection(player, locked, false);
                player.travel(new Vec3(0, 0, 1));
                h.assertTrue(player.getTags().contains(tag), "contact side effect was suppressed");
                h.assertTrue(player.getZ() > start.z, "forward input was suppressed");
                if (directMove) {
                    h.assertTrue(locked ? player.getX() == start.x : player.getX() > start.x,
                            "unexpected direct block displacement " + player.position());
                }
                var v = player.getDeltaMovement();
                h.assertTrue(locked ? v.x == 0 && v.y < 0 : v.x > 0, "unexpected block impulse " + v);
                PhaseFlightMovementGuard.runAsSelfMovement(player, () -> player.setDeltaMovement(0, 0.25, 0));
                h.assertTrue(player.getDeltaMovement().y == 0.25, "block contact scope leaked");
            } finally {
                PhaseFlightMovementGuard.clear(player);
            }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void nestedContactOnlyRestrictsItsPlayerUntilExit(GameTestHelper h) {
        var player = PhaseLockMovementGameTests.player(h, new Vec3(3.5, 1, 3.5));
        var other = PhaseLockMovementGameTests.player(h, new Vec3(2.5, 1, 3.5));
        var failure = new IllegalStateException("test block failed");
        try {
            PhaseFlightMovementGuard.updatePhaseLockProtection(player, true, true);
            PhaseFlightMovementGuard.updatePhaseLockProtection(other, true, true);
            PhaseFlightMovementGuard.runAsSelfMovement(player, () -> {
                try {
                    PhaseFlightMovementGuard.runBlockContact(player, () -> {
                        Fixture.field.defaultBlockState().entityInside(h.getLevel(), player.blockPosition(), player);
                        player.push(0.25, 0, 0);
                        h.assertTrue(player.getTags().contains("entered") && player.getDeltaMovement().equals(Vec3.ZERO),
                                "nested contact ended the outer restriction");
                        h.assertTrue(PhaseFlightMovementGuard.isSelfTeleportAuthorized(player),
                                "contact changed teleport authorization");
                        PhaseFlightMovementGuard.runAsSelfMovement(other, () -> other.push(0.25, 0, 0));
                        h.assertTrue(other.getDeltaMovement().x == 0.25, "contact affected another player");
                        throw failure;
                    });
                    h.fail("contact swallowed an exception");
                } catch (IllegalStateException ex) {
                    if (ex != failure) throw ex;
                }
                player.push(0.25, 0, 0);
                h.assertTrue(player.getDeltaMovement().x == 0.25, "contact leaked after exception");
            });
        } finally {
            PhaseFlightMovementGuard.clear(player);
            PhaseFlightMovementGuard.clear(other);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void bubbleColumnCannotLiftOrPullDuringAuthorizedMovement(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(3, 1, 3));
        var player = PhaseLockMovementGameTests.player(h, new Vec3(3.5, 1, 3.5));
        try {
            for (boolean down : new boolean[]{true, false}) {
                var column = Blocks.BUBBLE_COLUMN.defaultBlockState().setValue(BlockStateProperties.DRAG, down);
                for (boolean locked : new boolean[]{false, true}) {
                    PhaseFlightMovementGuard.updatePhaseLockProtection(player, locked, false);
                    PhaseFlightMovementGuard.runAsSelfMovement(player, () -> {
                        player.setDeltaMovement(Vec3.ZERO);
                        column.entityInside(h.getLevel(), pos, player);
                    });
                    double y = player.getDeltaMovement().y;
                    h.assertTrue(locked ? y == 0 : down ? y < 0 : y > 0, "unexpected bubble impulse " + y);
                }
            }
        } finally {
            PhaseFlightMovementGuard.clear(player);
        }
        h.succeed();
    }
}
