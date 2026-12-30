package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.StorageCells;
import appeng.blockentity.misc.InterfaceBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.me.GridNode;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.logic.energy.AppFluxHelper;
import com.moakiee.ae2lt.registry.ModBlocks;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.energy.EnergyStorage;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Isolated FE sinks exercise the real Applied Flux ticker and LT wireless distributor. */
@GameTestHolder("ae2lt_machine_recharge")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid = "ae2lt", bus = EventBusSubscriber.Bus.MOD)
public final class InterfaceEnergyRoutingGameTests {
    private static final BlockPos HOST = new BlockPos(2, 2, 2);
    private static final BlockPos ADJACENT = HOST.east();
    private static final BlockPos REMOTE = new BlockPos(4, 2, 4);
    private static final Map<BlockEntity, EnergyStorage> SINKS = new WeakHashMap<>();

    @SubscribeEvent
    public static void registerSinks(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BlockEntityType.BARREL,
                (barrel, side) -> SINKS.get(barrel));
    }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 150)
    public static void wirelessFeedsOnlyBoundTarget(GameTestHelper h) { verify(h, true, true, false); }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 150)
    public static void wirelessWithoutBindingDoesNotLeakToAdjacent(GameTestHelper h) { verify(h, true, false, false); }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 150)
    public static void normalModeStillFeedsAdjacent(GameTestHelper h) { verify(h, false, false, false); }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 150)
    public static void nativeAeInterfaceStillFeedsAdjacent(GameTestHelper h) { verify(h, false, false, true); }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 150)
    public static void directedEnergyChannelRecovery(GameTestHelper helper) { checkChannelRecovery(helper, false); }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 150)
    public static void wirelessEnergyChannelRecovery(GameTestHelper helper) { checkChannelRecovery(helper, true); }

    @GameTest(templateNamespace = "ae2lt_machine_recharge", template = "empty", timeoutTicks = 240)
    public static void directedEnergyCacheInvalidatesOnRotateReplaceCardAndCapChange(GameTestHelper helper) {
        var host = (OverloadedInterfaceBlockEntity) setup(helper, false, false, false);
        var westPos = HOST.west();
        helper.setBlock(westPos, Blocks.BARREL);
        var westSink = new EnergyStorage(20_000_000);
        SINKS.put(helper.getBlockEntity(westPos), westSink);
        var eastSink = SINKS.get(helper.getBlockEntity(ADJACENT));

        helper.runAfterDelay(60, () -> {
            helper.assertTrue(eastSink.getEnergyStored() > 0 && westSink.getEnergyStored() == 0,
                    "initial directed supply should only feed east");
            // 1. Rotate direction EAST -> WEST: old target must stop receiving and new target must receive.
            host.getLevel().setBlockAndUpdate(host.getBlockPos(),
                    host.getBlockState().setValue(appeng.block.crafting.PatternProviderBlock.PUSH_DIRECTION,
                            appeng.block.crafting.PushDirection.fromDirection(Direction.WEST)));
            helper.assertTrue(host.getTargetDirection() == Direction.WEST,
                    "expected rotated direction WEST, got " + host.getTargetDirection());
            eastSink.extractEnergy(Integer.MAX_VALUE, false);
            helper.runAfterDelay(20, () -> {
                helper.assertTrue(eastSink.getEnergyStored() == 0 && westSink.getEnergyStored() > 0,
                        "rotated directed supply failed: east=" + eastSink.getEnergyStored()
                                + " west=" + westSink.getEnergyStored());
                // 2. Replace target block entity at WEST.
                helper.setBlock(westPos, Blocks.AIR);
                helper.setBlock(westPos, Blocks.BARREL);
                var replacedSink = new EnergyStorage(20_000_000);
                SINKS.put(helper.getBlockEntity(westPos), replacedSink);
                helper.runAfterDelay(20, () -> {
                    helper.assertTrue(replacedSink.getEnergyStored() > 0, "replaced target did not receive FE");
                    // 3. Invalidate capability in-place (swap sink without replacing BE).
                    var swappedSink = new EnergyStorage(20_000_000);
                    SINKS.put(helper.getBlockEntity(westPos), swappedSink);
                    helper.getLevel().invalidateCapabilities(helper.absolutePos(westPos));
                    helper.runAfterDelay(20, () -> {
                        helper.assertTrue(swappedSink.getEnergyStored() > 0,
                                "in-place capability invalidation did not refresh directed energy cache");
                        // 4. Remove induction card -> must stop supplying; reinstall -> must resume.
                        var removedCard = host.getInterfaceLogic().getUpgrades().getStackInSlot(0).copy();
                        host.getInterfaceLogic().getUpgrades().setItemDirect(0, ItemStack.EMPTY);
                        host.invalidateInductionCardCache();
                        swappedSink.extractEnergy(Integer.MAX_VALUE, false);
                        helper.runAfterDelay(20, () -> {
                            helper.assertTrue(swappedSink.getEnergyStored() == 0,
                                    "removing induction card still supplied FE=" + swappedSink.getEnergyStored());
                            host.getInterfaceLogic().getUpgrades().setItemDirect(0, removedCard);
                            host.invalidateInductionCardCache();
                            helper.runAfterDelay(20, () -> {
                                helper.assertTrue(swappedSink.getEnergyStored() > 0,
                                        "reinstalling induction card did not resume directed supply");
                                helper.succeed();
                            });
                        });
                    });
                });
            });
        });
    }

    private static void checkChannelRecovery(GameTestHelper helper, boolean wireless) {
        var host = setup(helper, wireless, wireless, false);
        var sink = SINKS.get(helper.getBlockEntity(wireless ? REMOTE : ADJACENT));
        helper.runAfterDelay(80, () -> {
            var node = (GridNode) host.getMainNode().getNode();
            helper.assertTrue(node != null && node.isActive() && sink.getEnergyStored() > 0, "initial supply missing");
            int channels = node.getUsedChannels();
            node.setAdHocChannels(0);
            node.finalizeChannels();
            helper.assertTrue(!node.meetsChannelRequirements() && !node.isActive(), "channel still present");
            sink.extractEnergy(Integer.MAX_VALUE, false);
            helper.runAfterDelay(10, () -> {
                helper.assertTrue(node.isPowered() && node.hasGridBooted() && !node.meetsChannelRequirements(),
                        "expected powered grid with only the interface channel withdrawn");
                int inactiveFe = sink.extractEnergy(Integer.MAX_VALUE, false);
                node.setAdHocChannels(channels);
                node.finalizeChannels();
                helper.runAfterDelay(40, () -> {
                    helper.assertTrue(node.isActive() && sink.getEnergyStored() > 0, "supply did not resume");
                    String result = "Interface channel recovery wireless=" + wireless + " inactiveFe=" + inactiveFe;
                    org.slf4j.LoggerFactory.getLogger("ae2lt-interface-energy").info(result);
                    if (wireless || Boolean.getBoolean("ae2lt.interface.acceptance")) {
                        helper.assertTrue(inactiveFe == 0, result);
                    }
                    helper.succeed();
                });
            });
        });
    }

    private static InterfaceBlockEntity setup(GameTestHelper h, boolean wireless, boolean bound, boolean nativeAe) {
        h.assertTrue(AppFluxHelper.isAvailable(), "Applied Flux is required");
        h.setBlock(ADJACENT, Blocks.BARREL);
        h.setBlock(REMOTE, Blocks.BARREL);
        SINKS.put(h.getBlockEntity(ADJACENT), new EnergyStorage(20_000_000));
        SINKS.put(h.getBlockEntity(REMOTE), new EnergyStorage(20_000_000));
        h.setBlock(HOST, nativeAe ? AEBlocks.INTERFACE.block() : ModBlocks.OVERLOADED_INTERFACE.get());
        InterfaceBlockEntity host = h.getBlockEntity(HOST);
        host.getInterfaceLogic().getUpgrades().setItemDirect(0,
                new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("appflux:induction_card"))));
        if (host instanceof OverloadedInterfaceBlockEntity overloaded) {
            AEBlocks.PATTERN_PROVIDER.block().setSide(overloaded.getLevel(), overloaded.getBlockPos(), Direction.EAST.getOpposite());
            overloaded.setInterfaceMode(wireless ? OverloadedInterfaceBlockEntity.InterfaceMode.WIRELESS
                    : OverloadedInterfaceBlockEntity.InterfaceMode.NORMAL);
            if (bound) h.assertTrue(overloaded.addOrUpdateConnection(new OverloadedInterfaceBlockEntity.WirelessConnection(
                    h.getLevel().dimension(), h.absolutePos(REMOTE), Direction.NORTH)), "binding failed");
        }
        h.setBlock(HOST.below(), AEBlocks.CONTROLLER.block());
        h.setBlock(HOST.below(2), AEBlocks.CREATIVE_ENERGY_CELL.block());
        h.setBlock(HOST.below().west(), AEBlocks.DRIVE.block());
        var cell = new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.parse("appflux:fe_64m_cell")));
        var storage = StorageCells.getCellInventory(cell, null);
        h.assertTrue(storage != null && storage.insert(AppFluxHelper.FE_KEY, 100_000_000L,
                Actionable.MODULATE, IActionSource.ofMachine(host)) == 100_000_000L, "could not fill FE cell");
        storage.persist();
        DriveBlockEntity drive = h.getBlockEntity(HOST.below().west());
        drive.getInternalInventory().setItemDirect(0, cell);
        return host;
    }

    private static void verify(GameTestHelper h, boolean wireless, boolean bound, boolean nativeAe) {
        setup(h, wireless, bound, nativeAe);
        h.runAfterDelay(100, () -> {
            var near = h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(ADJACENT), Direction.WEST);
            var far = h.getLevel().getCapability(Capabilities.EnergyStorage.BLOCK, h.absolutePos(REMOTE), Direction.NORTH);
            h.assertTrue(near != null && far != null, "missing test energy capability");
            h.assertTrue(wireless ? near.getEnergyStored() == 0 : near.getEnergyStored() > 0,
                    "adjacent FE=" + near.getEnergyStored() + ", wireless=" + wireless + ", native=" + nativeAe);
            h.assertTrue(bound ? far.getEnergyStored() > 0 : far.getEnergyStored() == 0,
                    "bound target FE=" + far.getEnergyStored() + ", bound=" + bound);
            h.succeed();
        });
    }
}
