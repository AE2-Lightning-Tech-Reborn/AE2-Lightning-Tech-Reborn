package com.moakiee.ae2lt.arc;

import appeng.api.config.Actionable;
import appeng.api.networking.GridFlags;
import appeng.api.networking.GridHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.util.AEColor;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEParts;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.world.WorldArcTickManager;
import com.moakiee.ae2lt.event.NaturalLightningTransformationHandler;
import com.moakiee.ae2lt.logic.energy.AppFluxHelper;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestAssertException;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_arc")
@PrefixGameTestTemplate(false)
public final class ArcEnergyGameTests {
    private static final LightningKey EHV = LightningKey.EXTREME_HIGH_VOLTAGE;
    private static final IActionSource SOURCE = IActionSource.empty();

    private static ArcDischargerBlockEntity machine(ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos, ArcRegistration.ARC_DISCHARGER.get().defaultBlockState());
        var be = (ArcDischargerBlockEntity) level.getBlockEntity(pos);
        check(be.getEnergy() == 0 && be.getFeBuffer() == 0 && be.getLightningCredit() == 0, "New machine wasn't empty");
        return be;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new GameTestAssertException(message);
    }

    private static void cable(ServerLevel level, BlockPos pos) {
        check(PartHelper.setPart(level, pos, null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT)) != null,
                "Could not place cable");
    }

    private static void network(ServerLevel level, BlockPos pos) {
        cable(level, pos);
        level.setBlockAndUpdate(pos.north(), AEBlocks.DRIVE.block().defaultBlockState());
        level.setBlockAndUpdate(pos.below(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        var drive = (DriveBlockEntity) level.getBlockEntity(pos.north());
        drive.getInternalInventory().setItemDirect(0, new ItemStack(ModItems.BULK_LIGHTNING_STORAGE_COMPONENT.get()));
        check(AppFluxHelper.isAvailable() == ModList.get().isLoaded("appflux"), "Unexpected AppFlux bridge state");
        if (AppFluxHelper.isAvailable()) {
            var cell = BuiltInRegistries.ITEM.get(ResourceLocation.parse("appflux:fe_1k_cell"));
            drive.getInternalInventory().setItemDirect(1, new ItemStack(cell));
        }
    }

    private static MEStorage online(ArcDischargerBlockEntity be) {
        var node = GridHelper.getExposedNode(be.getLevel(), be.getBlockPos(), Direction.EAST);
        check(node != null && node.hasFlag(GridFlags.REQUIRE_CHANNEL), "Missing exposed channel node");
        check(node.isActive() && node.meetsChannelRequirements(), "Offline at " + be.getBlockPos()
                + ", channels " + node.getUsedChannels() + ", power " + node.isPowered() + ", boot " + node.hasGridBooted());
        return node.getGrid().getStorageService().getInventory();
    }

    private static void supply(ArcDischargerBlockEntity be, int amount) {
        var port = be.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, be.getBlockPos(), Direction.UP);
        check(port != null && port.receiveEnergy(amount, false) == amount, "FE input failed");
    }

    private static void insert(MEStorage inventory, AEKey key, long amount) {
        check(inventory.insert(key, amount, Actionable.MODULATE, SOURCE) == amount, "Cell rejected " + key);
    }

    private static long stock(MEStorage inventory, AEKey key) {
        return inventory.extract(key, Long.MAX_VALUE, Actionable.SIMULATE, SOURCE);
    }

    @GameTest(template = "empty")
    public static void bothPlacementOrdersAndLastUnitCompetition(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 3, 4));
        var first = machine(level, pos.west());
        network(level, pos);
        var second = machine(level, pos.east());
        h.runAfterDelay(40, () -> {
            var inventory = online(first);
            check(inventory == online(second), "Machines did not join the same grid");
            // Ad-hoc nodes report the entire network, including the drive.
            check(first.getActionableNode().getUsedChannels() == 3, "Expected drive plus two discharger channels");
            first.rechargeOneArcTick(0);
            check(first.getEnergy() == 0 && first.isMeOnline() && first.isMissingFe() && first.isMissingLightning(),
                    "AE power alone charged the machine");
            insert(inventory, LightningKey.HIGH_VOLTAGE, 2);
            supply(first, 12000);
            first.rechargeOneArcTick(0);
            check(first.getFeBuffer() == 12000 && first.isMissingLightning() && !first.isMissingFe()
                    && stock(inventory, LightningKey.HIGH_VOLTAGE) == 2, "HV or FE was consumed without EHV");
            insert(inventory, EHV, 1);
            second.rechargeOneArcTick(0);
            check(second.isMissingFe() && !second.isMissingLightning() && stock(inventory, EHV) == 1,
                    "Lightning was lost without FE");
            supply(second, 12000);
            WorldArcTickManager.runArcTickNow(level, 201_000);
            check(first.getEnergy() + second.getEnergy() == 12 && first.getFeBuffer() + second.getFeBuffer() == 12000
                    && first.getLightningCredit() + second.getLightningCredit() == 0 && stock(inventory, EHV) == 0,
                    "Last unit was billed twice");
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void dischargeBeforeRechargeAndNoFreeReplacement(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 3, 3));
        network(level, pos.west());
        var be = machine(level, pos);
        be.setRedstoneMode(ArcDischargerBlockEntity.RedstoneMode.ALWAYS);
        level.setBlockAndUpdate(pos.south(), ArcRegistration.ARC_POSITIVE_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, Direction.EAST));
        level.setBlockAndUpdate(pos.south().east(3), ArcRegistration.ARC_NEGATIVE_ELECTRODE.get().defaultBlockState()
                .setValue(ArcElectrodeBlock.FACING, Direction.WEST));
        for (int i = 1; i <= 3; i++) {
            level.setBlockAndUpdate(pos.east(i), ArcRegistration.ARC_CONDUCTOR.get().defaultBlockState());
        }
        h.runAfterDelay(40, () -> {
            var inventory = online(be);
            insert(inventory, EHV, 1);
            supply(be, 12000);
            WorldArcTickManager.runArcTickNow(level, 202_000);
            check(be.getLastStatus() == ArcRouteSelector.CircuitStatus.INSUFFICIENT_ENERGY && be.getEnergy() == 12
                    && be.getLastRecharge() == 12 && be.getFeBuffer() == 0 && stock(inventory, EHV) == 0,
                    "Recharge was not deferred until after discharge");
            for (int i = 1; i <= 6; i++) {
                WorldArcTickManager.runArcTickNow(level, 202_000 + i);
                check(be.getLastTickCost() == 2 && be.getEnergy() == 12 - 2 * i, "Stored energy was not usable");
            }
            level.destroyBlock(pos, true);
            machine(level, pos);
            h.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void networkFeAndPartialReceipts(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 3, 4));
        network(level, pos);
        var be = machine(level, pos.east());
        h.runAfterDelay(40, () -> {
            var inventory = online(be);
            if (AppFluxHelper.isAvailable()) {
                var fe = AppFluxHelper.FE_KEY;
                insert(inventory, fe, 50000);
                be.rechargeOneArcTick(0);
                check(stock(inventory, fe) == 50000, "Network FE was lost without lightning");
                insert(inventory, EHV, 2);
                be.rechargeOneArcTick(0);
                check(be.getEnergy() == 12 && stock(inventory, fe) == 38000, "Network-only bill mismatch");
                supply(be, 5000);
                be.rechargeOneArcTick(1);
                check(be.getEnergy() == 24 && stock(inventory, fe) == 31000 && stock(inventory, EHV) == 0
                        && be.getFeBuffer() == 0 && be.getEffectiveMaxPower() == 72, "Mixed FE bill or matrix rate mismatch");
                inventory.extract(fe, 31000, Actionable.MODULATE, SOURCE);
            }
            var competing = new MEStorage() {
                @Override
                public long extract(AEKey key, long amount, Actionable mode, IActionSource source) {
                    if (key.equals(EHV)) return mode == Actionable.SIMULATE ? amount : 0;
                    if (key.equals(AppFluxHelper.FE_KEY)) return mode == Actionable.SIMULATE ? amount : Math.min(3500, amount);
                    return 0;
                }

                @Override
                public Component getDescription() {
                    return Component.literal("Contended storage");
                }
            };
            be.getActionableNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(competing));
            if (!AppFluxHelper.isAvailable()) supply(be, 3500);
            be.rechargeOneArcTick(0);
            check(be.getLastRecharge() == 0 && be.getFeBuffer() == 3500 && be.getLightningCredit() == 0,
                    "Partial receipt was lost when lightning ran out");
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 800)
    public static void reconnectAndDiskReloadPreserveBothBalances(GameTestHelper h) {
        var level = h.getLevel();
        var pos = new BlockPos(40008, 96, 40008);
        int cx = pos.getX() >> 4;
        int cz = pos.getZ() >> 4;
        level.setChunkForced(cx, cz, true);
        network(level, pos);
        var original = machine(level, pos.east());
        h.startSequence()
                .thenIdle(100)
                .thenExecute(() -> {
                    var inventory = online(original);
                    insert(inventory, EHV, 10);
                    supply(original, 4500);
                    original.rechargeOneArcTick(0);
                    check(original.getEnergy() == 4 && original.getLightningCredit() == 8 && stock(inventory, EHV) == 9,
                            "First partial charge did not reserve eight points");
                    level.getChunkSource().save(true);
                    level.setChunkForced(cx, cz, false);
                })
                .thenIdle(400)
                .thenExecute(() -> {
                    check(level.getChunkSource().getChunkNow(cx, cz) == null, "Test chunk did not unload");
                    level.setChunkForced(cx, cz, true);
                    var restored = (ArcDischargerBlockEntity) level.getBlockEntity(pos.east());
                    check(restored != null && restored != original && restored.getLightningCredit() == 8
                            && restored.getEnergy() == 4 && restored.getFeBuffer() == 500, "Disk balances changed");
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    var restored = (ArcDischargerBlockEntity) level.getBlockEntity(pos.east());
                    var afterLoad = online(restored);
                    supply(restored, 3500);
                    restored.rechargeOneArcTick(0);
                    check(restored.getEnergy() == 8 && restored.getLightningCredit() == 4 && stock(afterLoad, EHV) == 9,
                            "Reload double-billed lightning");
                    level.removeBlock(pos, false);
                })
                .thenIdle(20)
                .thenExecute(() -> {
                    var restored = (ArcDischargerBlockEntity) level.getBlockEntity(pos.east());
                    supply(restored, 4000);
                    restored.rechargeOneArcTick(0);
                    check(!restored.isMeOnline() && restored.getEnergy() == 12 && restored.getLightningCredit() == 0
                            && restored.getFeBuffer() == 0, "Disconnected device did not use local balances");
                    cable(level, pos);
                })
                .thenIdle(80)
                .thenExecute(() -> {
                    var restored = (ArcDischargerBlockEntity) level.getBlockEntity(pos.east());
                    var afterReconnect = online(restored);
                    check(stock(afterReconnect, EHV) == 9, "Cable reconnect changed stock");
                    supply(restored, 67000);
                    for (int i = 0; i < 6; i++) restored.rechargeOneArcTick(0);
                    check(restored.getEnergy() == 79 && restored.getLightningCredit() == 5, "Partial refill mismatch");
                    supply(restored, 3000);
                    restored.rechargeOneArcTick(0);
                    check(restored.getLastRecharge() == 1, "Only one point should fit");
                    check(restored.getEnergy() == 80 && restored.getLightningCredit() == 4
                            && restored.getFeBuffer() == 2000 && stock(afterReconnect, EHV) == 3,
                            "Filling 80 energy should cost 7 lightning and 80000 FE");
                    restored.rechargeOneArcTick(0);
                    check(restored.getLastRecharge() == 0 && restored.getFeBuffer() == 2000
                            && stock(afterReconnect, EHV) == 3, "Full machine billed resources");
                    level.removeBlock(pos.east(), false);
                    level.removeBlock(pos.north(), false);
                    level.removeBlock(pos.below(), false);
                    level.removeBlock(pos, false);
                    level.setChunkForced(cx, cz, false);
                })
                .thenSucceed();
    }

    @GameTest(template = "empty")
    public static void nearbyLightningNeverChargesDischargers(GameTestHelper h) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(4, 3, 4));
        var a = machine(level, pos.west());
        var b = machine(level, pos.east());
        for (boolean natural : new boolean[]{true, false}) {
            var bolt = EntityType.LIGHTNING_BOLT.create(level);
            bolt.moveTo(Vec3.atBottomCenterOf(pos));
            bolt.setVisualOnly(true);
            bolt.getPersistentData().putBoolean(NaturalLightningTransformationHandler.NATURAL_WEATHER_LIGHTNING_TAG, natural);
            check(level.addFreshEntity(bolt), "Could not spawn bolt");
            check(a.getEnergy() == 0 && b.getEnergy() == 0, "World lightning recharged a discharger");
        }
        h.succeed();
    }
}
