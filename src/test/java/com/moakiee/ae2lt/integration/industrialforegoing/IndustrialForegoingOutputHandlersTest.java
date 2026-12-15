package com.moakiee.ae2lt.integration.industrialforegoing;

import static org.junit.jupiter.api.Assertions.*;
import static com.moakiee.ae2lt.test.ResourceTransactions.extract;
import static com.moakiee.ae2lt.test.ResourceTransactions.insert;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import com.hrznstudio.titanium.component.IComponentHarness;
import com.hrznstudio.titanium.component.fluid.FluidTankComponent;
import com.hrznstudio.titanium.component.inventory.MultiInventoryComponent.MultiInvCapabilityHandler;
import com.hrznstudio.titanium.component.inventory.SidedInventoryComponent;
import com.hrznstudio.titanium.component.sideness.IFacingComponent.FaceMode;
import com.hrznstudio.titanium.util.FacingUtil.Sideness;

class IndustrialForegoingOutputHandlersTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void tankGuiTypeAndExtractabilityDoNotIdentifyProducts() {
        var both = tank("input_fluid", FluidTankComponent.Action.BOTH, 1000);
        var fill = tank("water", FluidTankComponent.Action.FILL, 1000);
        var product = tank("output_fluid", FluidTankComponent.Action.DRAIN, 2000);
        var dissolution = Identifier.parse("industrialforegoing:dissolution_chamber");
        assertEquals(1000, extract(both, FluidResource.of(Fluids.WATER), 1000, false));
        assertFalse(IndustrialForegoingOutputFluidHandler.isProduct(dissolution, both));
        assertFalse(IndustrialForegoingOutputFluidHandler.isProduct(dissolution, fill));
        assertTrue(IndustrialForegoingOutputFluidHandler.isProduct(dissolution, product));
        var rancherOutput = tank("fluid_output", FluidTankComponent.Action.BOTH, 1000);
        assertTrue(IndustrialForegoingOutputFluidHandler.isProduct(
                Identifier.parse("industrialforegoing:animal_rancher"), rancherOutput));
        assertFalse(IndustrialForegoingOutputFluidHandler.isProduct(dissolution, rancherOutput));
    }

    @Test
    void sameFluidInputsCannotBeDrainedOrFilledThroughProductView() {
        var input = tank("input_fluid", FluidTankComponent.Action.BOTH, 1000);
        var first = tank("output_fluid", FluidTankComponent.Action.DRAIN, 1200);
        var second = tank("output_fluid", FluidTankComponent.Action.DRAIN, 800);
        var handler = new IndustrialForegoingOutputFluidHandler(() -> List.of(first, second));
        assertEquals(2000, extract(handler, FluidResource.of(Fluids.WATER), 5000, false));
        assertEquals(1200, first.getFluidAmount());
        assertEquals(2000, extract(handler, FluidResource.of(Fluids.WATER), 5000, true));
        assertEquals(1000, input.getFluidAmount());
        assertEquals(0, insert(handler, FluidResource.of(Fluids.WATER), 2000, true));
        assertEquals(1000, input.getFluidAmount());
    }

    @Test
    void fluidComponentsDifferentFluidsAndSimulationArePreserved() {
        var water = tank("output", FluidTankComponent.Action.DRAIN, 1500);
        var lava = tank("output", FluidTankComponent.Action.DRAIN, 800);
        lava.setFluidStack(new FluidStack(Fluids.LAVA, 800));
        var handler = new IndustrialForegoingOutputFluidHandler(() -> List.of(water, lava));
        assertThrows(IllegalArgumentException.class, () -> extract(handler, FluidResource.EMPTY, 1, true));
        assertEquals(800, extract(handler, FluidResource.of(Fluids.LAVA), 2000, false));
        assertEquals(800, lava.getFluidAmount());
        assertEquals(800, extract(handler, FluidResource.of(Fluids.LAVA), 2000, true));
        assertEquals(1500, water.getFluidAmount());
    }

    @Test
    void revokedFluidViewFailsClosedAndBothOutputCanRestore() {
        var product = tank("fluid_output", FluidTankComponent.Action.BOTH, 1000);
        var visible = new AtomicReference<List<FluidTankComponent<?>>>(List.of(product));
        var handler = new IndustrialForegoingOutputFluidHandler(visible::get);
        assertEquals(700, extract(handler, FluidResource.of(Fluids.WATER), 700, true));
        assertEquals(700, insert(handler, FluidResource.of(Fluids.WATER), 700, true));
        visible.set(List.of());
        assertEquals(0, handler.size());
        assertTrue(handler.getResource(0).isEmpty());
        assertEquals(0, extract(handler, FluidResource.of(Fluids.WATER), 5000, true));
        assertEquals(0, insert(handler, FluidResource.of(Fluids.WATER), 1, true));
        assertEquals(1000, product.getFluidAmount());
    }

    @Test
    void itemRolesAreMachineSpecificAndUnknownMachinesFallBack() {
        assertEquals(Set.of("fertilizer"), IndustrialForegoingOutputItemHandler.outputNames("sewage_composter"));
        assertEquals(Set.of(), IndustrialForegoingOutputItemHandler.outputNames("plant_fertilizer"));
        assertEquals(Set.of("noEnchanted", "enchanted"), IndustrialForegoingOutputItemHandler.outputNames("enchantment_sorter"));
        assertNull(IndustrialForegoingOutputItemHandler.outputNames("material_stonework_factory"));
        assertNull(IndustrialForegoingOutputItemHandler.outputNames("unknown_future_machine"));
    }

    @Test
    void itemSlotsPreservePredicatesAndCannotCompensateIntoMatchingInputs() {
        var input = inventory("input", 11);
        var output = inventory("output", 23);
        var raw = new MultiInvCapabilityHandler<IComponentHarness>(List.of(input, output));
        var handler = new IndustrialForegoingOutputItemHandler(() -> raw, () -> Sideness.FRONT, Set.of("output"));
        var stone = ItemResource.of(Items.STONE);
        assertEquals(11, extract(raw, 0, stone, 64, false));
        assertEquals(0, extract(handler, 0, stone, 64, true));
        assertEquals(23, extract(handler, 1, stone, 64, false));
        output.setOutputFilter((stack, slot) -> false);
        assertEquals(0, extract(handler, 1, stone, 64, true));
        output.setOutputFilter((stack, slot) -> true);
        assertEquals(23, extract(handler, 1, stone, 64, true));
        assertEquals(0, insert(handler, 0, stone, 4, true));
        output.setInputFilter((stack, slot) -> false);
        assertEquals(0, insert(handler, 1, stone, 4, true));
        assertEquals(11, input.getStackInSlot(0).getCount());
    }

    @Test
    void itemCapabilityReplacementAndSideChangeRevokeOldIndices() {
        var output = inventory("output", 23);
        var input = inventory("input", 11);
        var view = new AtomicReference<MultiInvCapabilityHandler<?>>(new MultiInvCapabilityHandler<>(List.of(output)));
        var handler = new IndustrialForegoingOutputItemHandler(view::get, () -> Sideness.FRONT, Set.of("output"));
        assertEquals(23, handler.getAmountAsLong(0));
        output.getFacingModes().put(Sideness.FRONT, FaceMode.NONE);
        assertEquals(0, extract(handler, 0, ItemResource.of(Items.STONE), 64, true));
        view.set(new MultiInvCapabilityHandler<>(List.of(input)));
        assertTrue(handler.getResource(0).isEmpty());
        view.set(null);
        assertEquals(0, handler.size());
        assertEquals(0, extract(handler, 0, ItemResource.of(Items.STONE), 64, true));
        assertEquals(11, input.getStackInSlot(0).getCount());
    }

    private static FluidTankComponent<IComponentHarness> tank(String name, FluidTankComponent.Action action, int amount) {
        var tank = new FluidTankComponent<IComponentHarness>(name, 10000, 0, 0).setTankAction(action);
        tank.setFluidStack(new FluidStack(Fluids.WATER, amount));
        return tank;
    }

    private static SidedInventoryComponent<IComponentHarness> inventory(String name, int amount) {
        var inventory = new SidedInventoryComponent<IComponentHarness>(name, 0, 0, 1, 0);
        inventory.setStackInSlot(0, new ItemStack(Items.STONE, amount));
        return inventory;
    }
}
