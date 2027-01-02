package com.moakiee.ae2lt.logic.energy;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.energy.SimpleEnergyHandler;
import net.neoforged.neoforge.transfer.transaction.SnapshotJournal;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import net.neoforged.neoforge.registries.RegisterEvent;

/** Dedicated ticker fixture; excluded from the product JAR. No production tick hook is faked. */
@EventBusSubscriber(modid = "ae2lt")
public final class WirelessEnergyTestMachine extends BlockEntity {
    private static final Identifier ID = Identifier.parse("ae2lt:energy_admission_test_machine");
    static MachineBlock BLOCK;
    static BlockEntityType<WirelessEnergyTestMachine> TYPE;
    Direction inputFace = Direction.NORTH;
    int simulations;
    int ticks, receiveCalls, received, receiveLimit = 100000, actualLimit = 100000, retainedFloor, reportedCapacity = 100000;
    boolean drain, instantTrash, unknown, inputReady = true, accepting = true;
    Runnable duringTick = () -> {}, duringSimulation = () -> {}, afterReceive = () -> {}, duringCapability = () -> {};
    ProbeStorage energy = makeStorage();
    ProbeStorage makeStorage() { return new ProbeStorage(); }
    final class ProbeStorage extends SimpleEnergyHandler {
        private int offered;
        private final SnapshotJournal<Integer> receipts = new SnapshotJournal<>() {
            @Override protected Integer createSnapshot() { return offered; }
            @Override protected void revertToSnapshot(Integer snapshot) {
                offered = snapshot; simulations++; duringSimulation.run();
            }
            @Override protected void onRootCommit(Integer snapshot) {
                int accepted = offered - snapshot; receiveCalls++; received += accepted;
                setChanged(); afterReceive.run();
            }
        };
        ProbeStorage() { super(100000, 100000, 0); }
        void prime(int value) { set(value); }
        int getEnergyStored() { return (int) getAmountAsLong(); }
        @Override public int insert(int amount, TransactionContext transaction) {
            receipts.updateSnapshots(transaction);
            int limit = accepting ? Math.min(receiveLimit, actualLimit) : 0;
            int accepted = instantTrash ? Math.min(amount, limit) : super.insert(Math.min(amount, limit), transaction);
            offered += accepted; return accepted;
        }
        @Override public long getAmountAsLong() { return unknown ? Integer.MAX_VALUE : super.getAmountAsLong(); }
        @Override public long getCapacityAsLong() { return reportedCapacity; }
    }
    WirelessEnergyTestMachine(BlockPos pos, BlockState state) { super(TYPE, pos, state); }
    private void machineTick() {
        ticks++; duringTick.run();
        if (drain) energy.prime(retainedFloor);
    }
    @SubscribeEvent public static void register(RegisterEvent event) {
        event.register(Registries.BLOCK, ID, () -> BLOCK = new MachineBlock(BlockBehaviour.Properties.of().setId(net.minecraft.resources.ResourceKey.create(Registries.BLOCK, ID))));
        event.register(Registries.ITEM, ID, () -> new net.minecraft.world.item.BlockItem(BLOCK, new net.minecraft.world.item.Item.Properties().setId(net.minecraft.resources.ResourceKey.create(Registries.ITEM, ID))));
        event.register(Registries.BLOCK_ENTITY_TYPE, ID, () -> TYPE = com.moakiee.ae2lt.recipe.compat.LegacyBlockEntityTypes.of(WirelessEnergyTestMachine::new, BLOCK));
    }
    @SubscribeEvent public static void capabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.Energy.BLOCK, TYPE,
                (be, face) -> {
                    be.duringCapability.run();
                    return be.inputReady && face == be.inputFace ? be.energy : null;
                });
    }
    static final class MachineBlock extends BaseEntityBlock {
        MachineBlock(Properties properties) { super(properties); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return simpleCodec(MachineBlock::new); }
        @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new WirelessEnergyTestMachine(pos, state); }
        @Override public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide() ? null : (l, p, s, be) -> ((WirelessEnergyTestMachine) be).machineTick();
        }
    }
}
