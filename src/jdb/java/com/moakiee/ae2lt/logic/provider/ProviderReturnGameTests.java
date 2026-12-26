package com.moakiee.ae2lt.logic.provider;

import appeng.api.AECapabilities;
import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.blockentity.networking.EnergyCellBlockEntity;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.logic.energy.PowerCostUtil;
import com.moakiee.ae2lt.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

public final class ProviderReturnGameTests {
    private static double available(IEnergyService energy) {
        return energy.extractAEPower(1000000, Actionable.SIMULATE, PowerMultiplier.CONFIG);
    }

    public static void checkReturns(GameTestHelper h, boolean extended) {
        var pos = new BlockPos(2, 2, 2);
        h.setBlock(pos, extended ? ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get()
                : ModBlocks.OVERLOADED_PATTERN_PROVIDER.get());
        h.setBlock(pos.below(), AEBlocks.ENERGY_CELL.block());
        var level = h.getLevel();
        var battery = (EnergyCellBlockEntity) level.getBlockEntity(h.absolutePos(pos.below()));
        battery.injectAEPower(50000, Actionable.MODULATE);
        var be = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(h.absolutePos(pos));
        h.runAfterDelay(20, () -> {
            var grid = be.getMainNode().getGrid();
            var energy = grid.getEnergyService();
            var buffer = ((OverloadedPatternProviderLogic) be.getLogic()).getInternalReturnInv();
            var inventory = level.getCapability(AECapabilities.GENERIC_INTERNAL_INV, be.getBlockPos(), Direction.UP);
            var items = level.getCapability(Capabilities.Item.BLOCK, be.getBlockPos(), Direction.UP);
            var fluids = level.getCapability(Capabilities.Fluid.BLOCK, be.getBlockPos(), Direction.NORTH);
            var sticks = ItemResource.of(Items.STICK);
            var dirt = ItemResource.of(Items.DIRT);
            var water = FluidResource.of(Fluids.WATER);
            var lava = FluidResource.of(Fluids.LAVA);
            double before = available(energy);
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(items.insert(0, sticks, 12, tx) == 12, "Item simulation rejected");
                try (var child = Transaction.open(tx)) {
                    h.assertTrue(fluids.insert(water, 1000, child) == 1000, "Fluid simulation rejected");
                    child.commit();
                }
            }
            h.assertTrue(buffer.isEmpty() && available(energy) == before, "Rollback changed storage or power");
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(items.insert(0, sticks, 12, tx) == 12 && fluids.insert(water, 1000, tx) == 1000,
                        "First deposits rejected");
                tx.commit();
            }
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(items.insert(0, sticks, 5, tx) == 5 && items.insert(0, dirt, 7, tx) == 7
                        && fluids.insert(water, 500, tx) == 500 && fluids.insert(lava, 250, tx) == 250,
                        "Repeated deposits rejected");
                h.assertTrue(items.extract(0, sticks, 1, tx) == 0, "Extraction must be blocked");
                tx.commit();
            }
            h.assertTrue(new GenericStack(AEItemKey.of(Items.STICK), 17).equals(buffer.getStack(0))
                    && new GenericStack(AEFluidKey.of(Fluids.WATER), 1500).equals(buffer.getStack(1))
                    && new GenericStack(AEItemKey.of(Items.DIRT), 7).equals(buffer.getStack(2))
                    && new GenericStack(AEFluidKey.of(Fluids.LAVA), 250).equals(buffer.getStack(3)),
                    "Inserting into a read-empty slot replaced earlier returns");
            h.assertTrue(inventory.getAmount(0) == 0 && items.getResource(0).isEmpty()
                    && fluids.getResource(1).isEmpty(), "Exposed the return buffer");
            h.assertTrue(before - available(energy) == 11, "Expected 7 AE for items and 4 AE for fluids");

            be.setFilteredImport(true);
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(items.insert(0, sticks, 1, tx) == 0 && fluids.insert(water, 1, tx) == 0,
                        "A provider with no patterns accepted filtered returns");
            }
            be.setFilteredImport(false);

            // All faces, item types and fluids compete for the same last slot.
            for (int i = 3; i < buffer.size() - 1; i++) {
                buffer.setStack(i, new GenericStack(AEItemKey.of(Items.STONE), 1));
            }
            try (var tx = Transaction.openRoot()) {
                var iron = ItemResource.of(Items.IRON_INGOT);
                h.assertTrue(items.insert(0, iron, 1, tx) == 1 && items.insert(1, iron, 1, tx) == 1
                        && fluids.insert(lava, 1, tx) == 0,
                        "Shared type slots were overbooked");
            }
            buffer.setStack(2, new GenericStack(AEItemKey.of(Items.DIRT), Long.MAX_VALUE - 3));
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(items.insert(0, dirt, 2, tx) == 2 && items.insert(1, dirt, 2, tx) == 1,
                        "Pending returns exceeded the representable amount");
                tx.commit();
            }
            h.assertTrue(buffer.getAmount(2) == Long.MAX_VALUE, "Overflow lost buffered items");

            energy.extractAEPower(available(energy) - PowerCostUtil.idleReserve(grid) - 1,
                    Actionable.MODULATE, PowerMultiplier.CONFIG);
            try (var tx = Transaction.openRoot()) {
                h.assertTrue(items.insert(0, sticks, 5, tx) == 4 && fluids.insert(water, 1, tx) == 0,
                        "Pending transfers spent the same AE twice");
                tx.commit();
            }
            h.assertTrue(buffer.getAmount(0) == 21 && buffer.getAmount(1) == 1500,
                    "Energy-limited returns were lost");
            h.succeed();
        });
    }
}
