package com.moakiee.ae2lt.debug;

import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.projectile.ShulkerBullet;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.menu.me.crafting.CraftAmountMenu;

import com.moakiee.ae2lt.celestweave.PhaseFlightMovementGuard;
import com.moakiee.ae2lt.celestweave.PhaseFlightPlayerState;
import com.moakiee.ae2lt.crafting.big.BigAmountMenu;
import com.moakiee.ae2lt.registry.ModItems;

/** Runtime regression tests for event/API replacements and narrowed mixins. */
@GameTestHolder("ae2lt_mixin_refactor")
@PrefixGameTestTemplate(false)
public final class MixinRefactorRegressionGameTests {

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty", timeoutTicks = 120)
    public static void shulkerBulletCapturedOnlyBySilkTouchAnnihilationPlaneFront(GameTestHelper h) {
        var level = h.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ShulkerCaptureQA"));
        player.setGameMode(GameType.CREATIVE);

        var cablePos = h.absolutePos(new BlockPos(2, 2, 2));
        var drivePos = cablePos.west();
        var energyPos = cablePos.north();
        level.setBlockAndUpdate(drivePos, AEBlocks.DRIVE.block().defaultBlockState());
        level.setBlockAndUpdate(energyPos, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(drivePos);
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());

        PartHelper.setPart(level, cablePos, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));

        var silkPlane = new ItemStack(AEParts.ANNIHILATION_PLANE.asItem());
        var silkTouch = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT)
                .getOrThrow(Enchantments.SILK_TOUCH);
        silkPlane.enchant(silkTouch, 1);
        player.setItemInHand(InteractionHand.MAIN_HAND, silkPlane);
        var placeFrontHit = new BlockHitResult(Vec3.atCenterOf(cablePos).add(0.5, 0, 0), Direction.EAST, cablePos, false);
        PartHelper.usePartItem(new UseOnContext(player, InteractionHand.MAIN_HAND, placeFrontHit));

        var plainPlane = new ItemStack(AEParts.ANNIHILATION_PLANE.asItem());
        player.setItemInHand(InteractionHand.MAIN_HAND, plainPlane);
        var placeSideHit = new BlockHitResult(Vec3.atCenterOf(cablePos).add(0, 0, 0.5), Direction.SOUTH, cablePos, false);
        PartHelper.usePartItem(new UseOnContext(player, InteractionHand.MAIN_HAND, placeSideHit));

        h.runAfterDelay(40, () -> {
            var host = PartHelper.getPartHost(level, cablePos);
            h.assertTrue(host != null && host.getPart(Direction.EAST) != null, "silk touch plane missing");
            h.assertTrue(host.getPart(Direction.SOUTH) != null, "plain plane missing");
            var grid = drive.getMainNode().getGrid();
            h.assertTrue(grid != null && drive.getMainNode().isActive(), "grid offline");

            // Non-silk-touch plane must not capture.
            var plainBullet = new ShulkerBullet(EntityType.SHULKER_BULLET, level);
            plainBullet.setPos(cablePos.getX() + 0.5, cablePos.getY() + 0.5, cablePos.getZ() + 1.2);
            level.addFreshEntity(plainBullet);
            var plainEvent = new ProjectileImpactEvent(plainBullet,
                    new BlockHitResult(Vec3.atCenterOf(cablePos).add(0, 0, 0.5), Direction.SOUTH, cablePos, false));
            NeoForge.EVENT_BUS.post(plainEvent);
            h.assertTrue(!plainEvent.isCanceled() && plainBullet.isAlive(),
                    "plain annihilation plane must not capture shulker bullet");
            plainBullet.discard();

            // Back/other face without plane must not capture.
            var backBullet = new ShulkerBullet(EntityType.SHULKER_BULLET, level);
            backBullet.setPos(cablePos.getX() + 0.5, cablePos.getY() + 1.2, cablePos.getZ() + 0.5);
            level.addFreshEntity(backBullet);
            var backEvent = new ProjectileImpactEvent(backBullet,
                    new BlockHitResult(Vec3.atCenterOf(cablePos).add(0, 0.5, 0), Direction.UP, cablePos, false));
            NeoForge.EVENT_BUS.post(backEvent);
            h.assertTrue(!backEvent.isCanceled() && backBullet.isAlive(),
                    "non-plane face must not capture shulker bullet");
            backBullet.discard();

            // Front of silk-touch plane must capture, discard bullet, cancel impact, and insert Floating Matter.
            var frontBullet = new ShulkerBullet(EntityType.SHULKER_BULLET, level);
            frontBullet.setPos(cablePos.getX() + 1.2, cablePos.getY() + 0.5, cablePos.getZ() + 0.5);
            level.addFreshEntity(frontBullet);
            var frontEvent = new ProjectileImpactEvent(frontBullet,
                    new BlockHitResult(Vec3.atCenterOf(cablePos).add(0.5, 0, 0), Direction.EAST, cablePos, false));
            NeoForge.EVENT_BUS.post(frontEvent);
            h.assertTrue(frontEvent.isCanceled() && !frontBullet.isAlive(),
                    "silk touch annihilation plane failed to capture shulker bullet via ProjectileImpactEvent");

            long captured = grid.getStorageService().getInventory().extract(
                    AEItemKey.of(ModItems.FLOATING_MATTER.get()), 10L, Actionable.SIMULATE, IActionSource.empty());
            h.assertTrue(captured == 1L, "expected exactly 1 Floating Matter in ME storage, got " + captured);
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty", timeoutTicks = 40)
    public static void phaseFlyingPlacerIgnoresSelfObstructionButRespectsOtherEntities(GameTestHelper h) {
        var level = h.getLevel();
        var floor = h.absolutePos(new BlockPos(2, 1, 2));
        var target = floor.above();
        level.setBlockAndUpdate(floor, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());

        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhasePlaceQA"));
        player.setGameMode(GameType.CREATIVE);
        player.setPos(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STONE, 64));
        level.addFreshEntity(player);

        var stoneItem = (BlockItem) Items.STONE;
        var hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);

        try {
            // Normal player standing in target block must be obstructed.
            PhaseFlightMovementGuard.clear(player);
            PhaseFlightPlayerState.endControl(player, false);
            player.getAbilities().flying = false;
            InteractionResult normalResult = stoneItem.place(new BlockPlaceContext(
                    player, InteractionHand.MAIN_HAND, player.getMainHandItem(), hit));
            h.assertTrue(!normalResult.consumesAction() && level.getBlockState(target).isAir(),
                    "normal player standing inside block should not place stone");

            // Phase-flying player standing in target block must bypass self-obstruction.
            player.getAbilities().mayfly = true;
            player.getAbilities().flying = true;
            PhaseFlightPlayerState.activate(player);
            PhaseFlightMovementGuard.updatePhaseFlightState(player, true, true);
            InteractionResult phaseResult = stoneItem.place(new BlockPlaceContext(
                    player, InteractionHand.MAIN_HAND, player.getMainHandItem(), hit));
            h.assertTrue(phaseResult.consumesAction() && level.getBlockState(target).is(Blocks.STONE),
                    "phase-flying player should be able to place block at own position");

            // Another entity in the target block must still block placement even during phase flight.
            level.setBlockAndUpdate(target, Blocks.AIR.defaultBlockState());
            var stand = new ArmorStand(level, target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
            level.addFreshEntity(stand);
            try {
                InteractionResult blockedByOther = stoneItem.place(new BlockPlaceContext(
                        player, InteractionHand.MAIN_HAND, player.getMainHandItem(), hit));
                h.assertTrue(!blockedByOther.consumesAction() && level.getBlockState(target).isAir(),
                        "phase-flying player must still be blocked by other entities");
            } finally {
                stand.discard();
            }
        } finally {
            PhaseFlightMovementGuard.clear(player);
            PhaseFlightPlayerState.endControl(player, false);
            player.discard();
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "lt_empty", timeoutTicks = 40)
    public static void bigCraftAmountBroadcastHookRefreshesAvailability(GameTestHelper h) {
        var level = h.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "BigBroadcastQA"));
        var cablePos = h.absolutePos(new BlockPos(2, 2, 2));
        PartHelper.setPart(level, cablePos, null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        var terminal = PartHelper.setPart(level, cablePos, Direction.UP, player, AEParts.CRAFTING_TERMINAL.get());
        h.assertTrue(terminal != null, "crafting terminal part missing");
        var menu = new CraftAmountMenu(42, player.getInventory(), terminal);
        // Trigger AEBaseMenu#broadcastChanges to verify BigCraftAmountBroadcastMixin weaves and runs cleanly.
        menu.broadcastChanges();
        h.assertTrue(!((BigAmountMenu) menu).ae2lt$bigAvailable(),
                "unpowered terminal should report big crafting unavailable after broadcastChanges");
        h.succeed();
    }
}
