package com.moakiee.ae2lt.blockentity;

import appeng.api.config.Actionable;
import appeng.api.config.PowerMultiplier;
import appeng.api.networking.energy.IEnergyService;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.blockentity.networking.EnergyCellBlockEntity;
import appeng.capabilities.Capabilities;
import appeng.core.definitions.AEBlocks;
import com.moakiee.ae2lt.logic.energy.PowerCostUtil;
import com.moakiee.ae2lt.logic.provider.OverloadedPatternProviderLogic;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.fluids.FluidStack;
import net.minecraftforge.fluids.capability.IFluidHandler.FluidAction;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_io")
@PrefixGameTestTemplate(false)
public final class MachinePowerGameTests {
    private static final BlockPos POS = new BlockPos(2, 2, 2);

    private static void connectBattery(GameTestHelper h) {
        h.setBlock(POS.below(), AEBlocks.ENERGY_CELL.block());
        var battery = (EnergyCellBlockEntity) h.getBlockEntity(POS.below());
        battery.injectAEPower(50000, Actionable.MODULATE);
    }

    private static double available(IEnergyService energy) {
        return energy.extractAEPower(1000000, Actionable.SIMULATE, PowerMultiplier.CONFIG);
    }

    @GameTest(template = "wireless_io_empty")
    public static void ionizerLeavesIdlePower(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.ATMOSPHERIC_IONIZER.get());
        connectBattery(h);
        h.setBlock(POS.below().east(), AEBlocks.DRIVE.block());
        var ionizer = (AtmosphericIonizerBlockEntity) h.getBlockEntity(POS);
        h.runAfterDelay(20, () -> {
            var grid = ionizer.getMainNode().getGrid();
            var energy = grid.getEnergyService();
            double reserve = PowerCostUtil.idleReserve(grid);
            h.assertTrue(reserve > 0, "Drive must draw idle power");
            ionizer.getAutomationInventory().insertItem(0, new ItemStack(ModItems.RAIN_CONDENSATE.get()), false);
            energy.extractAEPower(available(energy) - 10000 - reserve, Actionable.MODULATE, PowerMultiplier.CONFIG);
            h.assertTrue(ionizer.hasEnoughEnergyForSelectedStart(), "Rain must start with the idle reserve");
            energy.extractAEPower(reserve, Actionable.MODULATE, PowerMultiplier.CONFIG);
            h.assertTrue(Math.abs(available(energy) - 10000) < 0.01 && !ionizer.hasEnoughEnergyForSelectedStart(),
                    "Ionizer would spend the last tick of idle power");
            h.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty")
    public static void providerChargesExternalReturns(GameTestHelper h) {
        checkReturns(h, false);
    }

    @GameTest(template = "wireless_io_empty")
    public static void extendedProviderChargesExternalReturns(GameTestHelper h) {
        checkReturns(h, true);
    }

    private static void checkReturns(GameTestHelper h, boolean extended) {
        h.setBlock(POS, extended ? ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get()
                : ModBlocks.OVERLOADED_PATTERN_PROVIDER.get());
        connectBattery(h);
        var be = (OverloadedPatternProviderBlockEntity) h.getBlockEntity(POS);
        h.runAfterDelay(20, () -> {
            var grid = be.getMainNode().getGrid();
            var energy = grid.getEnergyService();
            var buffer = ((OverloadedPatternProviderLogic) be.getLogic()).getInternalReturnInv();
            var inventory = be.getCapability(Capabilities.GENERIC_INTERNAL_INV, Direction.UP).resolve().orElseThrow();
            var items = be.getCapability(ForgeCapabilities.ITEM_HANDLER, Direction.UP).resolve().orElseThrow();
            var fluids = be.getCapability(ForgeCapabilities.FLUID_HANDLER, Direction.NORTH).resolve().orElseThrow();
            double before = available(energy);
            var sticks = new ItemStack(Items.STICK, 12);
            var water = new FluidStack(Fluids.WATER, 1000);
            h.assertTrue(items.insertItem(0, sticks, true).isEmpty() && fluids.fill(water, FluidAction.SIMULATE) == 1000
                    && buffer.isEmpty() && available(energy) == before, "Simulation changed storage or power");
            h.assertTrue(items.insertItem(0, sticks, false).isEmpty()
                    && items.insertItem(0, new ItemStack(Items.STICK, 5), false).isEmpty()
                    && fluids.fill(water, FluidAction.EXECUTE) == 1000, "External returns rejected");
            h.assertTrue(AEItemKey.of(Items.STICK).equals(buffer.getKey(0)) && buffer.getAmount(0) == 17
                    && AEFluidKey.of(Fluids.WATER).equals(buffer.getKey(1)) && buffer.getAmount(1) == 1000,
                    "Returned resources did not merge");
            h.assertTrue(inventory.getAmount(0) == 0 && items.getStackInSlot(0).isEmpty()
                    && fluids.getFluidInTank(1).isEmpty() && items.extractItem(0, 1, false).isEmpty(),
                    "Automation can read or extract the return buffer");
            h.assertTrue(before - available(energy) == 7, "Expected 3 + 2 + 2 AE");
            be.setFilteredImport(true);
            h.assertTrue(items.insertItem(0, sticks, false).getCount() == 12
                    && fluids.fill(water, FluidAction.EXECUTE) == 0, "Bypassed import filter");
            be.setFilteredImport(false);
            energy.extractAEPower(available(energy) - PowerCostUtil.idleReserve(grid) - 1,
                    Actionable.MODULATE, PowerMultiplier.CONFIG);
            h.assertTrue(items.insertItem(0, sticks, false).getCount() == 8 && buffer.getAmount(0) == 21,
                    "One available AE should accept exactly four items");
            h.assertTrue(items.insertItem(0, sticks, false).getCount() == 12
                    && fluids.fill(water, FluidAction.EXECUTE) == 0 && buffer.getAmount(0) == 21,
                    "Returns must leave idle power untouched");
            h.succeed();
        });
    }
}
