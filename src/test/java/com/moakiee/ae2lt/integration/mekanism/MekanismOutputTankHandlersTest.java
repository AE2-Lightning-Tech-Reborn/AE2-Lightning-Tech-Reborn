package com.moakiee.ae2lt.integration.mekanism;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static com.moakiee.ae2lt.test.ResourceTransactions.extract;
import static com.moakiee.ae2lt.test.ResourceTransactions.insert;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import net.minecraft.SharedConstants;
import net.minecraft.core.Direction;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.loading.LoadingModList;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEFluidKey;
import appeng.me.storage.ExternalStorageFacade;

import mekanism.api.chemical.BasicChemicalTank;
import mekanism.api.fluid.IFluidTank;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import mekanism.api.resource.IMekanismResourceHandler;
import mekanism.common.capabilities.fluid.BasicFluidTank;
import mekanism.common.capabilities.proxy.ProxyResourceHandler;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.ChemicalSlotInfo;
import mekanism.common.tile.component.config.slot.FluidSlotInfo;

class MekanismOutputTankHandlersTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    /** Mirrors TileComponentConfig.setupIOConfig(type, tank, side): one tank in every group. */
    @Test
    void secondaryChemicalTankRegisteredAsOutputIsNotAProduct() {
        var secondary = BasicChemicalTank.create(1000, null);
        var config = new ConfigInfo();
        config.addSlotInfo(DataType.INPUT, new ChemicalSlotInfo(true, false, secondary));
        config.addSlotInfo(DataType.OUTPUT, new ChemicalSlotInfo(false, true, secondary));
        config.addSlotInfo(DataType.INPUT_OUTPUT, new ChemicalSlotInfo(true, true, secondary));

        assertFalse(MekanismOutputRoles.isProductTank(config, secondary));
    }

    /** Mirrors setupIOConfig(type, input, output, side): separate input and product tanks. */
    @Test
    void separateOutputChemicalTankIsAProduct() {
        var input = BasicChemicalTank.create(1000, null);
        var output = BasicChemicalTank.create(1000, null);
        var config = new ConfigInfo();
        config.addSlotInfo(DataType.INPUT, new ChemicalSlotInfo(true, false, input));
        config.addSlotInfo(DataType.OUTPUT, new ChemicalSlotInfo(false, true, output));
        config.addSlotInfo(DataType.INPUT_OUTPUT, new ChemicalSlotInfo(true, true, input, output));

        assertFalse(MekanismOutputRoles.isProductTank(config, input));
        assertTrue(MekanismOutputRoles.isProductTank(config, output));
    }

    @Test
    void extraAndUnlistedTanksAreNeverProducts() {
        var extra = BasicChemicalTank.create(1000, null);
        var unlisted = BasicChemicalTank.create(1000, null);
        var config = new ConfigInfo();
        config.addSlotInfo(DataType.OUTPUT, new ChemicalSlotInfo(false, true, extra));
        config.addSlotInfo(DataType.EXTRA, new ChemicalSlotInfo(true, true, extra));

        assertFalse(MekanismOutputRoles.isProductTank(config, extra));
        assertFalse(MekanismOutputRoles.isProductTank(config, unlisted));
        assertFalse(MekanismOutputRoles.isProductTank(null, extra));
    }

    /** Bidirectional machines (setupIOConfig with alwaysAllow) keep their extractable tank. */
    @Test
    void alwaysExtractableBidirectionalTankRemainsReturnable() {
        var tank = BasicChemicalTank.create(1000, null);
        var config = new ConfigInfo();
        config.addSlotInfo(DataType.INPUT, new ChemicalSlotInfo(true, true, tank));
        config.addSlotInfo(DataType.OUTPUT, new ChemicalSlotInfo(true, true, tank));

        assertTrue(MekanismOutputRoles.isProductTank(config, tank));
    }

    @Test
    void fluidViewOnlyDrainsProductTankEvenWithTheSameFluid() {
        var fixture = new FluidFixture();
        var storage = ExternalStorageFacade.ofFluidHandler(fixture.handler);
        var water = AEFluidKey.of(Fluids.WATER);

        assertEquals(300, storage.getAvailableStacks().get(water));
        assertEquals(300, storage.extract(water, 10_000, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(700, fixture.input.amountAsLong());
        assertEquals(0, fixture.output.amountAsLong());
    }

    @Test
    void fluidViewHidesInputTankAndRefusesCompensationIntoIt() {
        var fixture = new FluidFixture();
        assertEquals(2, fixture.handler.size());
        assertTrue(fixture.handler.getResource(0).isEmpty());
        assertEquals(300, fixture.handler.getAmountAsLong(1));

        fixture.output.setContents(FluidResource.EMPTY, 0, null);
        assertEquals(0, extract(fixture.handler, FluidResource.of(Fluids.WATER), 1000, true));
        // The output tank refuses external inserts, so compensation must not leak into the input.
        assertEquals(0, insert(fixture.handler, FluidResource.of(Fluids.WATER), 50, true));
        assertEquals(700, fixture.input.amountAsLong());
    }

    @Test
    void changingExposedTanksCannotReuseAnOldProductIndex() {
        var fixture = new FluidFixture();
        fixture.machine.tanks = List.of(fixture.input);
        assertEquals(1, fixture.handler.size());
        assertTrue(fixture.handler.getResource(0).isEmpty());
        assertEquals(0, extract(fixture.handler, FluidResource.of(Fluids.WATER), 1000, true));
        assertEquals(700, fixture.input.amountAsLong());
    }

    private static final class FluidFixture {
        private final BasicFluidTank input = BasicFluidTank.create(1000, null);
        private final BasicFluidTank output = BasicFluidTank.output(1000, null);
        private final Machine machine = new Machine(List.of(input, output));
        private final ConfigInfo config = new ConfigInfo();
        private final MekanismOutputFluidHandler handler;

        private FluidFixture() {
            input.setContents(FluidResource.of(Fluids.WATER), 700, null);
            output.setContents(FluidResource.of(Fluids.WATER), 300, null);
            config.addSlotInfo(DataType.INPUT, new FluidSlotInfo(true, false, input));
            config.addSlotInfo(DataType.OUTPUT, new FluidSlotInfo(false, true, output));
            config.addSlotInfo(DataType.INPUT_OUTPUT, new FluidSlotInfo(true, true, input, output));
            handler = new MekanismOutputFluidHandler(
                    () -> new ProxyResourceHandler<>(machine, Direction.NORTH, null), () -> config);
        }
    }

    private static final class Machine implements IMekanismResourceHandler<FluidResource, IFluidTank> {
        private List<IFluidTank> tanks;

        private Machine(List<IFluidTank> tanks) {
            this.tanks = tanks;
        }

        @Override
        public List<IFluidTank> getContainers() {
            return tanks;
        }

    }
}
