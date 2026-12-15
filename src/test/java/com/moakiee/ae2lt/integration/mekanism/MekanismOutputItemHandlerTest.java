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
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.fml.loading.LoadingModList;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.me.storage.ExternalStorageFacade;

import mekanism.api.inventory.IInventorySlot;
import mekanism.api.resource.IMekanismResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import mekanism.common.capabilities.proxy.ProxyResourceHandler;
import mekanism.common.inventory.slot.BasicInventorySlot;
import mekanism.common.tile.component.config.ConfigInfo;
import mekanism.common.tile.component.config.DataType;
import mekanism.common.tile.component.config.slot.InventorySlotInfo;

class MekanismOutputItemHandlerTest extends com.moakiee.ae2lt.test.MinecraftComponentsTestBase {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(), List.of(), List.of(), java.util.List.of(), Map.of());
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void onlyProductsAreVisibleEvenWhenEverySlotContainsTheSameItem() {
        var fixture = new Fixture();
        var storage = ExternalStorageFacade.ofItemHandler(fixture.handler);
        var stone = AEItemKey.of(Items.STONE);

        assertEquals(23, storage.getAvailableStacks().get(stone));
        assertEquals(23, storage.extract(stone, 100, Actionable.MODULATE, IActionSource.empty()));
        assertEquals(11, fixture.input.amountAsLong());
        assertEquals(17, fixture.extra.amountAsLong());
        assertEquals(9, fixture.energy.amountAsLong());
        assertTrue(fixture.output.isEmpty());
    }

    @Test
    void extractableAuxiliaryAndEnergySlotsRemainProtected() {
        var fixture = new Fixture();
        var raw = new ProxyResourceHandler<>(fixture.inventory, Direction.NORTH, null);
        assertEquals(17, extract(raw, 1, ItemResource.of(Items.STONE), 64, false));
        assertEquals(9, extract(raw, 2, ItemResource.of(Items.STONE), 64, false));

        assertTrue(extract(fixture.handler, 1, ItemResource.of(Items.STONE), 64, true) == 0);
        assertTrue(extract(fixture.handler, 2, ItemResource.of(Items.STONE), 64, true) == 0);
        assertEquals(17, fixture.extra.amountAsLong());
        assertEquals(9, fixture.energy.amountAsLong());
    }

    @Test
    void mixedInputOutputGroupDoesNotMakeAnInputAProduct() {
        var fixture = new Fixture();
        assertTrue(fixture.handler.getResource(0).isEmpty());
        assertTrue(extract(fixture.handler, 0, ItemResource.of(Items.STONE), 64, true) == 0);
        assertEquals(23, extract(fixture.handler, 3, ItemResource.of(Items.STONE), 64, false));
        assertEquals(23, fixture.output.amountAsLong());
    }

    @Test
    void bothSeparateOutputGroupsAreReturned() {
        var fixture = new Fixture();
        fixture.config = new ConfigInfo();
        fixture.config.addSlotInfo(DataType.OUTPUT_1, new InventorySlotInfo(false, true, fixture.input));
        fixture.config.addSlotInfo(DataType.OUTPUT_2, new InventorySlotInfo(false, true, fixture.output));
        var storage = ExternalStorageFacade.ofItemHandler(fixture.handler);

        assertEquals(34, storage.extract(AEItemKey.of(Items.STONE), 100,
                Actionable.MODULATE, IActionSource.empty()));
        assertEquals(17, fixture.extra.amountAsLong());
    }

    @Test
    void changingExposedSlotsCannotReuseAnOldOutputIndex() {
        var fixture = new Fixture();
        fixture.inventory.slots = List.of(fixture.output);
        assertEquals(23, fixture.handler.getAmountAsLong(0));
        fixture.inventory.slots = List.of(fixture.extra);
        assertTrue(fixture.handler.getResource(0).isEmpty());
        assertTrue(extract(fixture.handler, 0, ItemResource.of(Items.STONE), 64, true) == 0);
        fixture.inventory.slots = List.of(fixture.output);
        assertEquals(23, extract(fixture.handler, 0, ItemResource.of(Items.STONE), 64, true));
        assertEquals(17, fixture.extra.amountAsLong());
    }

    @Test
    void replacingAnOutputGroupRevokesItsOldSlots() {
        var fixture = new Fixture();
        fixture.config.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, fixture.extra));
        assertTrue(fixture.handler.getResource(3).isEmpty());
        assertTrue(extract(fixture.handler, 3, ItemResource.of(Items.STONE), 64, true) == 0);
        assertEquals(17, extract(fixture.handler, 1, ItemResource.of(Items.STONE), 64, false));
        assertEquals(23, fixture.output.amountAsLong());
    }

    @Test
    void outputClassificationAndExternalExtractionPermissionsAreCheckedLive() {
        var fixture = new Fixture();
        fixture.config = new ConfigInfo();
        assertTrue(extract(fixture.handler, 3, ItemResource.of(Items.STONE), 64, true) == 0);

        var lockedOutput = BasicInventorySlot.at((resource, automation) -> false, (resource, automation) -> true, null, 0, 0);
        lockedOutput.setContents(ItemResource.of(Items.STONE), 5, null);
        fixture.config.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, lockedOutput));
        fixture.inventory.slots = List.of(lockedOutput);
        assertEquals(5, fixture.handler.getAmountAsLong(0));
        assertTrue(extract(fixture.handler, 0, ItemResource.of(Items.STONE), 64, true) == 0);
        assertEquals(5, lockedOutput.amountAsLong());
    }

    @Test
    void compensationCannotInsertIntoInputsOrAuxiliarySlots() {
        var fixture = new Fixture();
        var remainder = new ItemStack(Items.STONE, 4);
        for (int slot = 0; slot < 3; slot++) {
            assertEquals(0, insert(fixture.handler, slot, ItemResource.of(remainder), 4, true));
            assertFalse(fixture.handler.isValid(slot, ItemResource.of(remainder)));
        }
        assertEquals(11, fixture.input.amountAsLong());
        assertEquals(17, fixture.extra.amountAsLong());
        assertEquals(9, fixture.energy.amountAsLong());
    }

    private static final class Fixture {
        private final IInventorySlot input = slot(11);
        private final IInventorySlot extra = slot(17);
        private final IInventorySlot energy = slot(9);
        private final IInventorySlot output = slot(23);
        private final Inventory inventory = new Inventory(List.of(input, extra, energy, output));
        private ConfigInfo config = new ConfigInfo();
        private final MekanismOutputItemHandler handler;

        private Fixture() {
            config.addSlotInfo(DataType.INPUT, new InventorySlotInfo(true, true, input));
            config.addSlotInfo(DataType.EXTRA, new InventorySlotInfo(true, true, extra));
            config.addSlotInfo(DataType.ENERGY, new InventorySlotInfo(true, true, energy));
            config.addSlotInfo(DataType.OUTPUT, new InventorySlotInfo(false, true, output));
            config.addSlotInfo(DataType.INPUT_OUTPUT, new InventorySlotInfo(true, true, input, output));
            handler = new MekanismOutputItemHandler(
                    () -> new ProxyResourceHandler<>(inventory, Direction.NORTH, null), () -> config);
        }

        private static IInventorySlot slot(int count) {
            var slot = BasicInventorySlot.at(null, 0, 0);
            slot.setContents(ItemResource.of(Items.STONE), count, null);
            return slot;
        }
    }

    private static final class Inventory implements IMekanismResourceHandler<ItemResource, IInventorySlot> {
        private List<IInventorySlot> slots;

        private Inventory(List<IInventorySlot> slots) {
            this.slots = slots;
        }

        @Override
        public List<IInventorySlot> getContainers() {
            return slots;
        }

    }
}
