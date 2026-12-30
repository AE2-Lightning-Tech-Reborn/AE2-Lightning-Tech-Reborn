package com.moakiee.ae2lt.machine.largeoverload;

import appeng.core.definitions.AEBlocks;
import appeng.util.SettingsFrom;
import com.moakiee.ae2lt.block.TeslaCoilBlock;
import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_large_factory")
@PrefixGameTestTemplate(false)
public final class TeslaCoilGameTests {
    @GameTest(template = "empty", batch = "tesla_boost", timeoutTicks = 300)
    public static void boostAndPartialSettlement(GameTestHelper h) {
        var pos = new BlockPos(2, 3, 2);
        h.setBlock(pos, ModBlocks.TESLA_COIL.get());
        h.setBlock(pos.above(), ModBlocks.TESLA_COIL.get().defaultBlockState()
                .setValue(TeslaCoilBlock.HALF, DoubleBlockHalf.UPPER));
        h.setBlock(pos.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        TeslaCoilBlockEntity coil = h.getBlockEntity(pos);
        h.startSequence().thenWaitUntil(() -> h.assertTrue(coil.getMainNode().isActive(), "coil grid"))
                .thenExecute(() -> {
            var storage = new LargeFactoryGameTests.Store();
            var hv = LightningKey.HIGH_VOLTAGE;
            var ehv = LightningKey.EXTREME_HIGH_VOLTAGE;
            storage.put(hv, 2560);
            coil.getMainNode().getGrid().getStorageService().addGlobalStorageProvider(m -> m.mount(storage, 0));
            coil.cycleMode();
            var matrices = new ItemStack(ModItems.LIGHTNING_COLLAPSE_MATRIX.get(), 9);
            h.assertTrue(coil.getInventory().insertItem(1, matrices, false).getCount() == 1, "matrix limit");
            Runnable tick = () -> coil.getLogic().tickingRequest(coil.getMainNode().getNode(), 1);
            for (int i = 0; i < 20; i++) {
                coil.getEnergyStorage().receiveEnergy(6_400_000, false);
                tick.run();
            }
            h.assertTrue(storage.get(hv) == 512 && storage.get(ehv) == 256 && coil.getInstalledMatrixCount() == 8
                    && coil.getEnergyStorage().getEnergyStored() == 0, "four full batches");
            coil.getEnergyStorage().receiveEnergy(16_000_000, false);
            tick.run();
            tick.run();
            tick.run();
            h.assertTrue(coil.getProcessingTicksSpent() == 2 && coil.getEnergyStorage().getEnergyStored() == 3_200_000,
                    "insufficient FE preserves progress");
            coil.cycleMode();
            var saved = coil.saveWithoutMetadata(h.getLevel().registryAccess());
            var restored = new TeslaCoilBlockEntity(coil.getBlockPos(), coil.getBlockState());
            restored.loadWithComponents(saved, h.getLevel().registryAccess());
            h.assertTrue(restored.currentBatch().size() == 64 && restored.currentBatch().input() == 512
                    && restored.getConsumedEnergy() == 12_800_000 && restored.getProcessingTicksSpent() == 2
                    && restored.currentBatch().mode() != restored.getSelectedMode()
                    && restored.getRequiredEnergyForNextTick() == 6_400_000, "locked batch survives mode change and reload");
            saved.remove("LockedEnergy");
            saved.remove("LockedInput");
            saved.putLong("LockedBatchSize", 1);
            saved.putLong("ConsumedEnergy", 200_000);
            restored.loadWithComponents(saved, h.getLevel().registryAccess());
            h.assertTrue(restored.currentBatch().input() == 8 && restored.getRequiredEnergyForNextTick() == 100_000,
                    "legacy EHV lock retains one portion");
            saved.putString("LockedMode", "high_voltage");
            saved.putLong("LockedBatchSize", 512);
            restored.loadWithComponents(saved, h.getLevel().registryAccess());
            h.assertTrue(restored.currentBatch().size() == 512 && restored.currentBatch().input() == 1024,
                    "legacy HV lock is not capped by matrix count");
            var removed = coil.getInventory().extractItem(1, 1, false);
            coil.getEnergyStorage().receiveEnergy(12_800_000, false);
            tick.run();
            h.assertTrue(coil.getProcessingTicksSpent() == 2, "seven matrices pause a full batch");
            coil.getInventory().insertItem(1, removed, false);
            tick.run();
            tick.run();
            storage.insertLimit = 40;
            storage.shortKey = hv;
            storage.actualLimit = 100;
            coil.getEnergyStorage().receiveEnergy(6_400_000, false);
            tick.run();
            h.assertTrue(coil.pendingAmount() == 60 && storage.get(hv) == 452 && storage.get(ehv) == 256,
                    "partial extraction leaves a refund");
            storage.shortKey = null;
            removed = coil.getInventory().extractItem(1, 1, false);
            tick.run();
            tick.run();
            h.assertTrue(coil.isReadyToCommit() && storage.get(hv) == 512 && storage.get(ehv) == 256,
                    "refund completes but paid conversion waits for matrices");
            coil.getInventory().insertItem(1, removed, false);
            tick.run();
            h.assertTrue(coil.pendingAmount() == 24 && storage.get(hv) == 0 && storage.get(ehv) == 296,
                    "only undelivered EHV remains");
            var copy = new TeslaCoilBlockEntity(coil.getBlockPos(), coil.getBlockState());
            copy.importSettings(SettingsFrom.MEMORY_CARD, coil.exportSettings(SettingsFrom.MEMORY_CARD, null), null);
            h.assertTrue(copy.pendingAmount() == 0, "memory card cannot copy lightning");
            copy.importSettings(SettingsFrom.DISMANTLE_ITEM, coil.exportSettings(SettingsFrom.DISMANTLE_ITEM, null), null);
            h.assertTrue(copy.pendingAmount() == 24, "drop carries the remainder");
            tick.run();
            h.assertTrue(storage.get(ehv) == 320 && coil.pendingAmount() == 0, "delivery completes exactly once");
        }).thenSucceed();
    }
}
