package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterGameTestsEvent;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Uses the real Dark Utilities collision callback nested inside Player.travel. */
@EventBusSubscriber(modid = "ae2lt")
@PrefixGameTestTemplate(false)
public final class PhaseLockVectorPlateGameTests {
    @SubscribeEvent
    public static void registerTests(RegisterGameTestsEvent event) {
        if (ModList.get().isLoaded("darkutils")) event.register(PhaseLockVectorPlateGameTests.class);
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void walkAcrossUltraPlatesWithoutSidewaysPush(GameTestHelper h) {
        PhaseLockMovementGameTests.floor(h, Blocks.STONE.defaultBlockState());
        var state = plate(h, "vector_plate_ultra", Direction.NORTH);
        for (int x = 2; x < 5; x++) h.setBlock(new BlockPos(x, 1, 3), state);
        for (int y = 1; y < 4; y++) h.setBlock(new BlockPos(5, y, 3), Blocks.STONE);
        var player = PhaseLockMovementGameTests.player(h, new Vec3(1.5, 1, 3.5));
        player.setDeltaMovement(0, -0.08, 0);
        Vec3 start = player.position();
        try {
            PhaseFlightMovementGuard.updatePhaseLockProtection(player, true, false);
            for (int tick = 0; tick < 24; tick++) {
                player.travel(new Vec3(1, 0, 0));
                h.assertTrue(Math.abs(player.getZ() - start.z) < 1.0E-9
                                && Math.abs(player.getDeltaMovement().z) < 1.0E-9,
                        "ultra plate pushed walking player sideways: " + player.getDeltaMovement());
            }
            h.assertTrue(player.getX() > start.x + 3 && player.horizontalCollision && player.onGround(),
                    "player should walk across the plates and stop at the wall");
            player.jumpFromGround();
            player.travel(Vec3.ZERO);
            h.assertTrue(player.getY() > start.y, "jumping off the plate must still work");
        } finally {
            PhaseFlightMovementGuard.clear(player);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void onlyForceLockStopsAllVectorPlateTiers(GameTestHelper h) {
        PhaseLockMovementGameTests.floor(h, Blocks.STONE.defaultBlockState());
        for (String id : new String[]{"vector_plate", "vector_plate_fast", "vector_plate_extreme", "vector_plate_ultra"}) {
            h.setBlock(new BlockPos(3, 1, 3), plate(h, id, Direction.EAST));
            var player = PhaseLockMovementGameTests.player(h, new Vec3(3.5, 1, 3.5));
            player.setDeltaMovement(0, -0.08, 0);
            try {
                PhaseFlightMovementGuard.updatePhaseLockProtection(player, true, false);
                player.travel(Vec3.ZERO);
                h.assertTrue(player.getDeltaMovement().horizontalDistance() < 1.0E-9,
                        id + " accelerated a stationary protected player");
                PhaseFlightMovementGuard.updatePhaseLockProtection(player, false, true);
                player.travel(Vec3.ZERO);
                h.assertTrue(player.getDeltaMovement().x > 0, id + " must push when only teleport lock is on");
            } finally {
                PhaseFlightMovementGuard.clear(player);
            }
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty")
    public static void ultraPlateStillPushesItems(GameTestHelper h) {
        var pos = h.absolutePos(new BlockPos(3, 1, 3));
        var item = new ItemEntity(h.getLevel(), pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5,
                new ItemStack(Items.STONE));
        item.setDeltaMovement(Vec3.ZERO);
        plate(h, "vector_plate_ultra", Direction.SOUTH).entityInside(h.getLevel(), pos, item);
        h.assertTrue(item.getDeltaMovement().z > 0, "ultra plate must still push dropped items");
        h.succeed();
    }

    private static BlockState plate(GameTestHelper h, String name, Direction direction) {
        var id = ResourceLocation.fromNamespaceAndPath("darkutils", name);
        h.assertTrue(BuiltInRegistries.BLOCK.containsKey(id), "missing Dark Utilities block " + id);
        return BuiltInRegistries.BLOCK.get(id).defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
    }
}
