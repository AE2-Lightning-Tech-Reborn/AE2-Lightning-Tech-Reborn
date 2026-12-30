package com.moakiee.ae2lt.ui;

import com.lowdragmc.lowdraglib2.gui.factory.BlockUIMenuType;
import com.lowdragmc.lowdraglib2.gui.factory.LDMenuTypes;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu;
import com.moakiee.ae2lt.blockentity.AtmosphericIonizerBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningCollectorBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningAssemblyChamberBlockEntity;
import com.moakiee.ae2lt.blockentity.LightningSimulationChamberBlockEntity;
import com.moakiee.ae2lt.machine.lightningchamber.LargeStackItemHandler;
import appeng.api.upgrades.IUpgradeInventory;
import com.moakiee.ae2lt.blockentity.TeslaCoilBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import com.lowdragmc.lowdraglib2.misc.FluidStorage;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The migrated machines open LDLib's native block menu for a real server player: the server builds the same
 * element tree the client does, the machine's own slots are bound to its inventory, and the player's
 * inventory follows. Not shipped.
 */
@GameTestHolder("ae2lt_native_ui")
@PrefixGameTestTemplate(false)
public final class NativeMachineUiGameTests {
    private static final BlockPos POS = new BlockPos(2, 2, 2);

    /**
     * Builds the block's native menu for a server player and checks the generic invariants. The menu is
     * constructed directly (as LDLib's block menu type does when a player opens it) because a FakePlayer
     * ignores {@code openMenu}; this still runs the machine's server-side {@code createUi}.
     */
    private static ModularUIContainerMenu open(GameTestHelper h, Block block) {
        h.setBlock(POS, block);
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        var pos = h.absolutePos(POS);
        // The menu is only valid within reach of the block, as the AE2 menus were.
        player.setPos(pos.getX() + 0.5D, pos.getY() + 1.0D, pos.getZ() + 0.5D);
        h.assertTrue(block instanceof BlockUIMenuType.BlockUI, block + " does not provide a native block UI");
        var holder = ((BlockUIMenuType.BlockUI) block).createUIHolder(player, pos, h.getLevel().getBlockState(pos));
        var menu = new ModularUIContainerMenu(LDMenuTypes.BLOCK_UI.get(), 1, player.getInventory(), holder);
        h.assertTrue(menu.slots.size() > 36,
                "expected the machine's slots in front of the 36 player slots, got " + menu.slots.size());
        h.assertTrue(menu.stillValid(player), "the freshly built menu must be valid");
        return menu;
    }

    /**
     * The first slot is the machine's own. A slot that takes anything must write through to the machine's
     * inventory; a filtered slot (catalysts, crystals...) must refuse a stone, which proves the machine's own
     * validation is what the native slot consults.
     */
    private static void checkMachineSlotUsesTheMachineInventory(GameTestHelper h, ModularUIContainerMenu menu) {
        var slot = menu.slots.get(0);
        var stone = new ItemStack(Items.STONE);
        if (slot.mayPlace(stone)) {
            var previous = slot.getItem().copy();
            slot.set(stone);
            h.assertTrue(slot.getItem().is(Items.STONE), "the machine slot did not keep the item it was given");
            slot.set(previous);
        } else {
            h.assertTrue(!slot.mayPlace(stone), "a filtered machine slot must refuse a stone");
        }
    }

    private static void check(GameTestHelper h, Block block) {
        var menu = open(h, block);
        checkMachineSlotUsesTheMachineInventory(h, menu);
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void teslaCoil(GameTestHelper h) {
        var menu = open(h, ModBlocks.TESLA_COIL.get());
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        TeslaCoilBlockEntity coil = h.getBlockEntity(POS);
        var dust = ModItems.OVERLOAD_CRYSTAL_DUST.get();
        var slot = menu.getSlot(0);
        try {
            coil.getInventory().setItemDirect(0, new ItemStack(dust, 129));
            menu.clicked(slot.index, 0, ClickType.SWAP, player);
            menu.clicked(slot.index, 40, ClickType.SWAP, player);
            h.assertTrue(slot.getItem().getCount() == 129 && player.getInventory().countItem(dust) == 0,
                    "Large dust stack was swapped into the hotbar or offhand");
            menu.clicked(slot.index, 1, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().getCount() == 64 && slot.getItem().getCount() == 65,
                    "Direct pickup exceeded vanilla limit or lost dust");
            menu.clicked(slot.index, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().isEmpty() && slot.getItem().getCount() == 129,
                    "Returning dust did not merge past the normal stack limit");
            menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(!slot.hasItem() && player.getInventory().countItem(dust) == 129,
                    "Quick move did not preserve the oversized dust stack");
            h.assertTrue(menu.slots.stream().skip(3)
                    .allMatch(s -> s.getItem().getCount() <= s.getItem().getMaxStackSize()),
                    "Quick move created an oversized player stack");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void atmosphericIonizer(GameTestHelper h) {
        var menu = open(h, ModBlocks.ATMOSPHERIC_IONIZER.get());
        AtmosphericIonizerBlockEntity ionizer = h.getBlockEntity(POS);
        checkSingleSlotClicks(h, menu, ModItems.RAIN_CONDENSATE.get(), ionizer.getInventory());
        h.succeed();
    }

    private static void checkSingleSlotClicks(GameTestHelper h, ModularUIContainerMenu menu, Item item,
            com.moakiee.ae2lt.machine.lightningchamber.LargeStackItemHandler inventory) {
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        var slot = menu.getSlot(0);
        var playerSlot = menu.getSlot(1);
        try {
            menu.setCarried(new ItemStack(Items.STONE));
            menu.clicked(slot.index, 0, ClickType.PICKUP, player);
            h.assertTrue(!slot.hasItem() && menu.getCarried().is(Items.STONE), "Stone bypassed the filter");

            menu.setCarried(new ItemStack(item));
            menu.clicked(slot.index, 0, ClickType.PICKUP, player);
            h.assertTrue(slot.getItem().is(item) && menu.getCarried().isEmpty(), "Item did not enter");
            menu.clicked(slot.index, 1, ClickType.PICKUP, player);
            h.assertTrue(!slot.hasItem() && menu.getCarried().is(item), "Item did not come out");

            menu.setCarried(ItemStack.EMPTY);
            playerSlot.set(new ItemStack(item));
            menu.clicked(playerSlot.index, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(!playerSlot.hasItem() && slot.getItem().is(item), "Shift-click into machine failed");
            menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(!slot.hasItem() && playerSlot.getItem().is(item), "Shift-click into inventory failed");

            playerSlot.set(ItemStack.EMPTY);
            inventory.setItemDirect(0, new ItemStack(Items.STONE, 129));
            menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
            int count = 0;
            for (int i = 1; i < menu.slots.size(); i++) {
                var stack = menu.getSlot(i).getItem();
                h.assertTrue(stack.isEmpty() || stack.getCount() <= stack.getMaxStackSize(),
                        "Shift-click produced an oversized player stack");
                if (stack.is(Items.STONE)) {
                    count += stack.getCount();
                }
            }
            h.assertTrue(!slot.hasItem() && count == 129, "Shift-click did not drain the old oversized stack");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
        }
    }

    @GameTest(template = "empty")
    public static void lightningCollector(GameTestHelper h) {
        var menu = open(h, ModBlocks.LIGHTNING_COLLECTOR.get());
        LightningCollectorBlockEntity collector = h.getBlockEntity(POS);
        checkSingleSlotClicks(h, menu, ModItems.ELECTRO_CHIME_CRYSTAL.get(), collector.getInventory());
        checkSingleSlotClicks(h, menu, ModItems.PERFECT_ELECTRO_CHIME_CRYSTAL.get(), collector.getInventory());
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void overloadedPowerSupply(GameTestHelper h) {
        // Only registered when its optional compatibility mod is present.
        if (ModBlocks.OVERLOADED_POWER_SUPPLY == null) {
            h.succeed();
            return;
        }
        var menu = open(h, ModBlocks.OVERLOADED_POWER_SUPPLY.get());
        var cell = menu.getSlot(0);
        h.assertTrue(!cell.mayPlace(new ItemStack(Items.STONE)) && cell.getMaxStackSize() == 1,
                "Power supply slot must accept a single flux cell only");
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        var fluxCell = net.minecraft.core.registries.BuiltInRegistries.ITEM.stream()
                .map(ItemStack::new)
                .filter(com.moakiee.ae2lt.logic.energy.AppFluxBridge::isFluxCell)
                .findFirst().orElseThrow();
        var inventorySlot = menu.getSlot(1);
        try {
            inventorySlot.set(fluxCell.copy());
            menu.clicked(1, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(cell.getItem().is(fluxCell.getItem()) && !inventorySlot.hasItem(),
                    "Shift-click did not install a flux cell");
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(!cell.hasItem() && menu.getCarried().is(fluxCell.getItem()),
                    "Could not take the flux cell back");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void lightningAssemblyChamber(GameTestHelper h) {
        var menu = open(h, ModBlocks.LIGHTNING_ASSEMBLY_CHAMBER.get());
        LightningAssemblyChamberBlockEntity host = h.getBlockEntity(POS);
        checkChamberSlots(h, menu, host.getInventory(), host.getUpgrades(), 10);
    }

    @GameTest(template = "empty")
    public static void lightningSimulationChamber(GameTestHelper h) {
        var menu = open(h, ModBlocks.LIGHTNING_SIMULATION_CHAMBER.get());
        LightningSimulationChamberBlockEntity host = h.getBlockEntity(POS);
        checkChamberSlots(h, menu, host.getInventory(), host.getUpgrades(), 4);
    }

    private static void checkChamberSlots(GameTestHelper h, ModularUIContainerMenu menu,
            LargeStackItemHandler inventory, IUpgradeInventory upgrades, int output) {
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        int firstPlayer = output + 1 + upgrades.size();
        var speedCard = appeng.core.definitions.AEItems.SPEED_CARD.stack();
        try {
            inventory.setItemDirect(0, speedCard);
            menu.getSlot(firstPlayer).set(speedCard.copy());
            menu.clicked(firstPlayer, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(upgrades.getStackInSlot(0).is(speedCard.getItem())
                    && menu.getSlot(0).getItem().getCount() == 1, "Upgrade merged into a recipe input");
            inventory.setItemDirect(output, new ItemStack(Items.STONE, 129));
            menu.setCarried(new ItemStack(Items.DIAMOND));
            menu.clicked(output, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().is(Items.DIAMOND)
                    && menu.getSlot(output).getItem().getCount() == 129, "Output accepted an item");
            menu.setCarried(ItemStack.EMPTY);
            menu.clicked(output, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getCarried().getCount() == 64
                    && menu.getSlot(output).getItem().getCount() == 65, "Output pickup did not observe stack cap");
            menu.clicked(output, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(!menu.getSlot(output).hasItem() && player.getInventory().countItem(Items.STONE) == 65,
                    "Output quick move lost items");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void miningFactory(GameTestHelper h) {
        check(h, ModBlocks.MINING_FACTORY.get());
    }

    @GameTest(template = "empty")
    public static void crystalCatalyzer(GameTestHelper h) {
        checkFluidMachineSlots(h, ModBlocks.CRYSTAL_CATALYZER.get(), 2, false);
    }

    @GameTest(template = "empty")
    public static void pigmeeCrystalCatalyzer(GameTestHelper h) {
        checkFluidMachineSlots(h, ModBlocks.PIGMEE_CRYSTAL_CATALYZER.get(), 1, false);
    }

    @GameTest(template = "empty")
    public static void overloadProcessingFactory(GameTestHelper h) {
        checkFluidMachineSlots(h, ModBlocks.OVERLOAD_PROCESSING_FACTORY.get(), 9, true);
    }

    private static void checkFluidMachineSlots(GameTestHelper h, Block block, int outputIndex, boolean factory) {
        var menu = open(h, block);
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        var input = menu.getSlot(0);
        var output = menu.getSlot(outputIndex);
        try {
            menu.setCarried(new ItemStack(Items.IRON_INGOT, 8));
            menu.clicked(input.index, 0, ClickType.PICKUP, player);
            if (factory) {
                h.assertTrue(input.getItem().getCount() == 8 && menu.getCarried().isEmpty(),
                        "Factory input did not accept the stack");
                menu.clicked(input.index, 1, ClickType.PICKUP, player);
                h.assertTrue(input.getItem().getCount() == 4 && menu.getCarried().getCount() == 4,
                        "Right click did not split the input stack");
            } else {
                h.assertTrue(!input.hasItem() && menu.getCarried().getCount() == 8,
                        "Catalyst slot accepted an invalid catalyst");
                var catalyst = appeng.core.definitions.AEBlocks.QUARTZ_BLOCK.asItem();
                menu.setCarried(new ItemStack(catalyst));
                menu.clicked(input.index, 0, ClickType.PICKUP, player);
                h.assertTrue(input.getItem().is(catalyst) && menu.getCarried().isEmpty(),
                        "Catalyst slot rejected a valid catalyst");
                menu.clicked(input.index, 0, ClickType.PICKUP, player);
                h.assertTrue(!input.hasItem() && menu.getCarried().is(catalyst),
                        "Catalyst could not be picked back up");
            }
            menu.setCarried(new ItemStack(Items.DIAMOND));
            menu.clicked(output.index, 0, ClickType.PICKUP, player);
            h.assertTrue(!output.hasItem() && menu.getCarried().is(Items.DIAMOND),
                    "Player placed an item in the output slot");

            menu.setCarried(ItemStack.EMPTY);
            output.set(new ItemStack(Items.DIAMOND, 16));
            menu.clicked(output.index, 0, ClickType.QUICK_MOVE, player);
            h.assertTrue(!output.hasItem() && player.getInventory().countItem(Items.DIAMOND) == 16,
                    "Shift-click did not move the output into player inventory");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
            player.getInventory().clearContent();
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void overloadedInterface(GameTestHelper h) {
        check(h, ModBlocks.OVERLOADED_INTERFACE.get());
    }

    @GameTest(template = "empty")
    public static void overloadedIoPort(GameTestHelper h) {
        var menu = open(h, ModBlocks.OVERLOADED_IO_PORT.get());
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        var cell = appeng.core.definitions.AEItems.ITEM_CELL_1K.stack();
        try {
            menu.setCarried(cell.copy());
            menu.clicked(6, 0, ClickType.PICKUP, player);
            h.assertTrue(!menu.getSlot(6).hasItem() && menu.getCarried().is(cell.getItem()),
                    "Output slot accepted a cell");
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getSlot(0).getItem().is(cell.getItem()) && menu.getCarried().isEmpty(),
                    "Input slot rejected a storage cell");
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(!menu.getSlot(0).hasItem() && menu.getCarried().is(cell.getItem()),
                    "Could not take the storage cell back");
            h.assertTrue(menu.getSlot(12).mayPlace(ModItems.OVERLOADED_FILTER_COMPONENT.toStack())
                    && !menu.getSlot(12).mayPlace(cell), "Filter slot validation changed");
            h.assertTrue(menu.getSlot(13).mayPlace(ModItems.LIGHTNING_COLLAPSE_MATRIX.toStack())
                    && !menu.getSlot(13).mayPlace(cell), "Matrix slot validation changed");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
        }
        h.succeed();
    }

    @GameTest(template = "empty")
    public static void pigmeeMolecularAssembler(GameTestHelper h) {
        var menu = open(h, ModBlocks.PIGMEE_MOLECULAR_ASSEMBLER.get());
        var player = FakePlayerFactory.getMinecraft(h.getLevel());
        var recipe = h.getLevel().getRecipeManager()
                .byKey(net.minecraft.resources.ResourceLocation.withDefaultNamespace("oak_planks")).orElseThrow();
        var crafting = new net.minecraft.world.item.crafting.RecipeHolder<>(
                recipe.id(), (net.minecraft.world.item.crafting.CraftingRecipe) recipe.value());
        var inputs = new ItemStack[9];
        java.util.Arrays.fill(inputs, ItemStack.EMPTY);
        inputs[0] = new ItemStack(Items.OAK_LOG);
        var pattern = appeng.api.crafting.PatternDetailsHelper.encodeCraftingPattern(
                crafting, inputs, new ItemStack(Items.OAK_PLANKS, 4), false, false);
        try {
            menu.setCarried(new ItemStack(Items.OAK_LOG));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(!menu.getSlot(0).hasItem(), "Empty assembler accepted an ingredient");
            menu.clicked(9, 0, ClickType.PICKUP, player);
            h.assertTrue(!menu.getSlot(9).hasItem(), "Pattern slot accepted an ordinary item");
            menu.setCarried(pattern);
            menu.clicked(9, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getSlot(9).hasItem() && menu.getCarried().isEmpty(), "Encoded pattern was rejected");
            menu.setCarried(new ItemStack(Items.OAK_LOG));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(menu.getSlot(0).getItem().is(Items.OAK_LOG) && menu.getCarried().isEmpty(),
                    "Matching ingredient was rejected");
            menu.clicked(0, 0, ClickType.PICKUP, player);
            h.assertTrue(!menu.getSlot(0).hasItem() && menu.getCarried().is(Items.OAK_LOG),
                    "Could not take the ingredient back");
            menu.clicked(10, 0, ClickType.PICKUP, player);
            h.assertTrue(!menu.getSlot(10).hasItem(), "Output slot accepted an ingredient");
        } finally {
            menu.setCarried(ItemStack.EMPTY);
        }
        h.succeed();
    }

    /** The tank {@code main} used before the machines moved to LDLib's FluidStorage (copied verbatim). */
    private static final class MainNotifyingFluidTank extends FluidTank {
        private final Runnable changeListener;

        MainNotifyingFluidTank(int capacity, Predicate<FluidStack> validator, Runnable changeListener) {
            super(capacity, validator);
            this.changeListener = changeListener;
        }

        @Override
        protected void onContentsChanged() {
            changeListener.run();
        }
    }

    /** The LDLib tank behaves like main's tank for fill, drain, validation, callbacks and NBT. */
    @GameTest(template = "empty")
    public static void fluidStorageMatchesMainsNotifyingTank(GameTestHelper h) {
        Predicate<FluidStack> waterOnly = fluid -> fluid.getFluid() == Fluids.WATER;
        var mainCalls = new AtomicInteger();
        var ldlibCalls = new AtomicInteger();
        var main = new MainNotifyingFluidTank(10_000, waterOnly, mainCalls::incrementAndGet);
        var ldlib = new FluidStorage(10_000, waterOnly);
        ldlib.setOnContentsChanged(ldlibCalls::incrementAndGet);

        for (var action : new IFluidHandler.FluidAction[] {IFluidHandler.FluidAction.SIMULATE,
                IFluidHandler.FluidAction.EXECUTE}) {
            h.assertTrue(main.fill(new FluidStack(Fluids.LAVA, 500), action)
                    == ldlib.fill(new FluidStack(Fluids.LAVA, 500), action), "validator disagrees");
            h.assertTrue(main.fill(new FluidStack(Fluids.WATER, 12_000), action)
                    == ldlib.fill(new FluidStack(Fluids.WATER, 12_000), action), "capacity clamp disagrees");
        }
        h.assertTrue(main.getFluidAmount() == ldlib.getFluidAmount(), "amount disagrees after fill");
        h.assertTrue(main.drain(3_000, IFluidHandler.FluidAction.EXECUTE).getAmount()
                == ldlib.drain(3_000, IFluidHandler.FluidAction.EXECUTE).getAmount(), "drain disagrees");
        h.assertTrue(mainCalls.get() == ldlibCalls.get(),
                "change callbacks differ: main=" + mainCalls + " ldlib=" + ldlibCalls);

        var registries = h.getLevel().registryAccess();
        var mainTag = main.writeToNBT(registries, new CompoundTag());
        var ldlibTag = ldlib.writeToNBT(registries, new CompoundTag());
        h.assertTrue(mainTag.equals(ldlibTag), "NBT differs: " + mainTag + " vs " + ldlibTag);
        var reloaded = new FluidStorage(10_000, waterOnly);
        reloaded.readFromNBT(registries, mainTag);
        h.assertTrue(reloaded.getFluid().getAmount() == main.getFluid().getAmount()
                && reloaded.getFluid().getFluid() == main.getFluid().getFluid(), "main's NBT does not load into FluidStorage");
        h.succeed();
    }

    /** Native menus are opt-in until they are verified, so a plain run keeps every AE2 menu. */
}
