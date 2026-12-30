package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.item.SmartFilterItem;
import com.moakiee.ae2lt.item.SmartFilterTree;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;

import appeng.api.config.*;
import appeng.api.ids.AEComponents;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKeyType;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.*;
import appeng.api.storage.cells.ICellWorkbenchItem;
import appeng.api.util.IConfigManager;
import appeng.core.definitions.AEItems;
import appeng.menu.ISubMenu;
import appeng.menu.SlotSemantic;
import appeng.menu.locator.MenuLocators;
import appeng.util.inv.AppEngInternalInventory;
import com.moakiee.ae2lt.integration.ae2wtlib.*;
import com.moakiee.ae2lt.logic.tianshu.terminal.*;
import com.moakiee.ae2lt.logic.VacuumCollector;
import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.menu.*;
import com.moakiee.ae2lt.menu.SmartFilterEditor.Edit;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.mojang.authlib.GameProfile;
import com.mojang.datafixers.util.Unit;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.AnvilRepairEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Runs native menus and optional mixins in a real server; excluded from the published jar. */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class TianshuCraftingGameTests {
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
    private static void passed(String message) { System.out.println("TIANSHU_WORKSTATION_PASS " + message); }
    private static ServerPlayer player(ServerLevel level, String name) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(java.nio.charset.StandardCharsets.UTF_8)), name));
        player.getInventory().clearContent();
        player.setGameMode(GameType.SURVIVAL);
        player.experienceLevel = 100;
        return player;
    }
    private static Slot slot(TianshuCraftingTermMenu menu, SlotSemantic semantic, int index) {
        return menu.getSlots(semantic).get(index);
    }
    private static long count(ServerPlayer player, net.minecraft.world.item.Item item) {
        return player.getInventory().items.stream().filter(s -> s.is(item)).mapToLong(ItemStack::getCount).sum();
    }
    private static TianshuCraftingTermMenu menu(ServerPlayer player, TestHost host) {
        var menu = new TianshuCraftingTermMenu(7, player.getInventory(), host);
        player.containerMenu = menu;
        menu.broadcastChanges();
        return menu;
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void workstations(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level, "TianshuWork");
        var host = new TestHost(level, helper.absolutePos(BlockPos.ZERO));
        var menu = menu(player, host);
        try {
            menu.setWorkPage(TianshuWorkPage.STONECUTTING);
            var stoneInput = slot(menu, Ae2ltSlotSemantics.TIANSHU_STONECUTTING, 0);
            var stoneResult = slot(menu, Ae2ltSlotSemantics.TIANSHU_STONECUTTING, 1);
            stoneInput.set(new ItemStack(Items.STONE, 3));
            var recipes = menu.getStonecutter().getRecipes();
            int slab = -1;
            for (int i = 0; i < recipes.size(); i++) if (recipes.get(i).value().getResultItem(level.registryAccess()).is(Items.STONE_SLAB)) slab = i;
            require(slab >= 0, "stone slab recipe unavailable");
            menu.selectStoneRecipe(slab);
            require(stoneResult.getItem().getCount() == 2, "stone preview count");
            for (int i = 0; i < 36; i++) player.getInventory().setItem(i, new ItemStack(Items.COBBLESTONE, 64));
            require(menu.quickMoveStack(player, stoneResult.index).isEmpty() && stoneInput.getItem().getCount() == 3,
                    "full inventory must not consume stone input");
            player.getInventory().setItem(9, ItemStack.EMPTY);
            menu.quickMoveStack(player, stoneResult.index);
            require(!stoneInput.hasItem() && count(player, Items.STONE_SLAB) == 6,
                    "Shift crafts available complete batches, consuming exactly one stone per two slabs");
            stoneInput.set(new ItemStack(Items.STONE, 2));
            var changed = stoneInput.getItem().copy();
            changed.set(DataComponents.CUSTOM_NAME, Component.literal("component changed"));
            stoneInput.set(changed);
            require(menu.getStonecutter().getSelectedRecipeIndex() == -1 && stoneResult.getItem().isEmpty(),
                    "same-item component replacement must invalidate selection and preview");
            player.getInventory().clearContent();
            passed("stone preview, full inventory, exact consumption, component invalidation");

            menu.setWorkPage(TianshuWorkPage.ANVIL);
            var anvilInput = slot(menu, Ae2ltSlotSemantics.TIANSHU_ANVIL, 0);
            var anvilResult = slot(menu, Ae2ltSlotSemantics.TIANSHU_ANVIL, 2);
            anvilInput.set(new ItemStack(Items.DIAMOND_SWORD));
            menu.setAnvilName("Tianshu native rename");
            menu.broadcastChanges();
            int cost = menu.anvilCost;
            require(cost > 0 && !anvilResult.getItem().isEmpty(), "native rename preview");
            player.experienceLevel = 0;
            require(menu.quickMoveStack(player, anvilResult.index).isEmpty() && anvilInput.hasItem(), "insufficient levels");
            player.experienceLevel = 30;
            menu.quickMoveStack(player, anvilResult.index);
            require(player.experienceLevel == 30 - cost
                    && !anvilInput.hasItem(), "native rename charges levels once");
            passed("anvil preview, insufficient levels, exact XP charge");
            menu.toggleKeepAnvilName();
            anvilInput.set(new ItemStack(Items.PAPER));
            menu.setAnvilName("北区 总线");
            menu.quickMoveStack(player, anvilResult.index);
            require(!anvilInput.hasItem(), "first template item consumed");
            anvilInput.set(new ItemStack(Items.STICK));
            menu.broadcastChanges();
            require(anvilResult.hasItem() && anvilResult.getItem().getHoverName().getString().equals("北区 总线"),
                    "retained name applied to next item");
            menu.setAnvilName("");
            anvilInput.set(new ItemStack(Items.IRON_INGOT));
            require(!anvilResult.hasItem(), "cleared name must not return");
            anvilInput.set(ItemStack.EMPTY);
            menu.toggleKeepAnvilName();
            passed("repeat rename across empty slot and clear");

            menu.setWorkPage(TianshuWorkPage.SMITHING);
            var smith = Ae2ltSlotSemantics.TIANSHU_SMITHING;
            slot(menu, smith, 0).set(new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE));
            slot(menu, smith, 1).set(new ItemStack(Items.DIAMOND_SWORD));
            slot(menu, smith, 2).set(new ItemStack(Items.NETHERITE_INGOT));
            var smithResult = slot(menu, smith, 3);
            require(smithResult.getItem().is(Items.NETHERITE_SWORD), "smithing native recipe preview");
            menu.quickMoveStack(player, smithResult.index);
            require(count(player, Items.NETHERITE_SWORD) == 1, "smithing take");
            require(!slot(menu, smith, 0).hasItem() && !slot(menu, smith, 1).hasItem() && !slot(menu, smith, 2).hasItem(),
                    "smithing consumes all three inputs exactly once");
            passed("native smithing preview and three-input consumption");

            player.getInventory().clearContent();
            player.getInventory().setItem(10, new ItemStack(Items.STONE, 5));
            stoneInput.set(ItemStack.EMPTY);
            menu.fillWorkRecipe("minecraft:stone_slab_from_stone_stonecutting");
            require(stoneInput.getItem().is(Items.STONE) && stoneInput.getItem().getCount() == 1
                    && count(player, Items.STONE) == 4 && menu.workPage == TianshuWorkPage.STONECUTTING,
                    "recipe transfer takes one real player item and selects target page");
            require(!stoneResult.getItem().isEmpty(), "recipe transfer selects requested recipe");
            menu.setWorkPage(TianshuWorkPage.ANVIL);
            menu.clicked(stoneResult.index, 0, ClickType.PICKUP, player);
            require(menu.getCarried().isEmpty() && stoneInput.getItem().getCount() == 1, "inactive result click rejected");
            passed("real ingredient transfer and stale-page click rejection");

            var other = player(level, "TianshuOther");
            var otherMenu = menu(other, host);
            require(slot(otherMenu, Ae2ltSlotSemantics.TIANSHU_STONECUTTING, 0).getItem().getCount() == 1,
                    "viewers share the same terminal's extra inputs");
            otherMenu.removed(other);
            other.containerMenu = other.inventoryMenu;
            long before = count(player, Items.STONE);
            menu.removed(player);
            player.containerMenu = player.inventoryMenu;
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(() -> true, player.getServer()));
            require(count(player, Items.STONE) == before, "close retains hidden page input in the terminal");
            menu.removed(player);
            require(count(player, Items.STONE) == before, "repeated close must not duplicate input");
            var reopened = menu(player, host);
            require(slot(reopened, Ae2ltSlotSemantics.TIANSHU_STONECUTTING, 0).getItem().getCount() == 1,
                    "hidden input survives closing and reopening");
            reopened.removed(player); player.containerMenu = player.inventoryMenu;
            passed("terminal-owned shared inputs and close/reopen retention without duplicates");
        } finally { menu.removed(player); player.containerMenu = player.inventoryMenu; helper.getLevel().removeBlockEntity(helper.absolutePos(BlockPos.ZERO)); }
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void cellWorkbench(GameTestHelper helper) {
        var player = player(helper.getLevel(), "TianshuCell");
        var cellHost = new TestHost(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));
        var menu = menu(player, cellHost);
        try {
            menu.setWorkPage(TianshuWorkPage.CELL);
            var cellStack = AEItems.ITEM_CELL_1K.stack();
            var cell = (ICellWorkbenchItem) cellStack.getItem();
            slot(menu, Ae2ltSlotSemantics.TIANSHU_CELL, 0).set(cellStack);
            menu.broadcastChanges();
            require(menu.cellConfigSize == 63 && menu.getCellConfigRows() == 21 && menu.getMaxCellConfigRow() == 18, "full 63-slot cell config");
            var marks = menu.getSlots(Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG);
            menu.setFilter(marks.get(0).index, new ItemStack(Items.DIAMOND));
            menu.setCellConfigRow(18);
            menu.setFilter(marks.get(54).index, new ItemStack(Items.GOLD_INGOT));
            menu.setFilter(marks.get(0).index, new ItemStack(Items.DIRT));
            var proxy = ((appeng.menu.slot.FakeSlot) marks.getFirst()).getInventory();
            var before = cellStack.copy();
            for (int index : new int[] { -1, proxy.size(), Integer.MAX_VALUE }) {
                require(proxy.getStackInSlot(index).isEmpty() && proxy.getSlotLimit(index) == 0
                        && !proxy.isItemValid(index, new ItemStack(Items.PAPER)), "out-of-range mark must be unavailable");
                proxy.setItemDirect(index, new ItemStack(Items.PAPER));
            }
            proxy.setItemDirect(0, new ItemStack(Items.PAPER));
            menu.setFilter(-1, new ItemStack(Items.PAPER));
            menu.setFilter(menu.slots.size(), new ItemStack(Items.PAPER));
            menu.setFilter(slot(menu, Ae2ltSlotSemantics.TIANSHU_CELL, 0).index, new ItemStack(Items.PAPER));
            require(ItemStack.matches(before, menu.getCell()), "hidden, out-of-range and non-ghost writes are ignored");
            require(AEItemKey.of(Items.DIAMOND).equals(cell.getConfigInventory(cellStack).getKey(0))
                    && AEItemKey.of(Items.GOLD_INGOT).equals(cell.getConfigInventory(cellStack).getKey(54)),
                    "last page must preserve other marks and reject stale-page writes");
            require(count(player, Items.DIAMOND) == 0, "marks do not create real materials");
            var upgrade = slot(menu, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, 0);
            require(!upgrade.mayPlace(new ItemStack(Items.DIRT)), "upgrade rejects ordinary items");
            require(upgrade.mayPlace(AEItems.FUZZY_CARD.stack()), "native supported card accepted");
            upgrade.set(AEItems.FUZZY_CARD.stack());
            menu.setCellFuzzyMode(FuzzyMode.PERCENT_50);
            require(cell.getFuzzyMode(cellStack) == FuzzyMode.PERCENT_50, "fuzzy config persists");
            menu.removed(player);
            player.containerMenu = player.inventoryMenu;
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(() -> true, player.getServer()));
            var reopened = menu(player, cellHost);
            var retainedCell = reopened.getCell();
            require(count(player, AEItems.ITEM_CELL_1K.asItem()) == 0 && cell.getUpgrades(retainedCell).isInstalled(AEItems.FUZZY_CARD)
                    && cell.getConfigInventory(retainedCell).getKey(54) != null
                    && cell.getFuzzyMode(retainedCell) == FuzzyMode.PERCENT_50, "close retains the whole cell with cards and marks");
            reopened.removed(player); player.containerMenu = player.inventoryMenu;
            passed("cell 21 rows, stale clicks, card validation, fuzzy persistence and whole-cell retention");
        } finally { menu.removed(player); player.containerMenu = player.inventoryMenu; helper.getLevel().removeBlockEntity(helper.absolutePos(BlockPos.ZERO)); }

        var copyPlayer = player(helper.getLevel(), "TianshuCellCopy");
        var copyMenu = menu(copyPlayer, new TestHost(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
        try {
            copyMenu.setWorkPage(TianshuWorkPage.CELL);
            var real = slot(copyMenu, Ae2ltSlotSemantics.TIANSHU_CELL, 0);
            var marks = copyMenu.getSlots(Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG);
            var source = AEItems.ITEM_CELL_1K.stack();
            var cell = (ICellWorkbenchItem) source.getItem();
            real.set(source);
            copyMenu.setFilter(marks.getFirst().index, new ItemStack(Items.DIAMOND));
            copyMenu.setCellConfigRow(18);
            copyMenu.setFilter(marks.get(54).index, new ItemStack(Items.GOLD_INGOT));
            slot(copyMenu, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, 0).set(AEItems.FUZZY_CARD.stack());
            copyMenu.setCellCopyMode(CopyMode.KEEP_ON_REMOVE);
            copyMenu.clicked(real.index, 0, ClickType.PICKUP, copyPlayer);
            require(copyMenu.getCell().isEmpty() && copyMenu.getCarried().is(AEItems.ITEM_CELL_1K.asItem())
                    && marks.getFirst().getItem().is(Items.DIAMOND) && marks.get(54).getItem().is(Items.GOLD_INGOT),
                    "native KEEP_ON_REMOVE preserves all marks after an actual cell pickup");
            require(cell.getUpgrades(copyMenu.getCarried()).isInstalled(AEItems.FUZZY_CARD)
                    && !slot(copyMenu, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, 0).hasItem(),
                    "real upgrade card travels only with the removed cell");
            var blank = AEItems.ITEM_CELL_1K.stack();
            copyMenu.setCarried(blank);
            copyMenu.clicked(real.index, 0, ClickType.PICKUP, copyPlayer);
            require(cell.getConfigInventory(copyMenu.getCell()).getKey(54).equals(AEItemKey.of(Items.GOLD_INGOT))
                    && cell.getUpgrades(copyMenu.getCell()).isEmpty(), "empty cell receives retained marks without copied cards");
            var configured = AEItems.ITEM_CELL_1K.stack();
            cell.getConfigInventory(configured).createMenuWrapper().setItemDirect(6, new ItemStack(Items.IRON_INGOT));
            real.set(configured);
            require(cell.getConfigInventory(configured).getKey(0) == null
                    && marks.get(6).getItem().is(Items.IRON_INGOT), "configured cell replaces the template rather than being overwritten");
            copyMenu.setCellCopyMode(CopyMode.CLEAR_ON_REMOVE);
            real.set(ItemStack.EMPTY);
            require(copyMenu.cellConfigSize == 0 && !marks.get(6).hasItem(), "native CLEAR_ON_REMOVE clears only the empty workbench template");
            real.set(AEItems.ITEM_CELL_1K.stack());
            require(cell.getConfigInventory(copyMenu.getCell()).isEmpty(), "clear mode leaves the next blank cell unconfigured");
            copyMenu.setCellCopyMode(CopyMode.KEEP_ON_REMOVE);
            copyMenu.setFilter(marks.getFirst().index, new ItemStack(Items.DIAMOND));
            real.set(ItemStack.EMPTY);
            var fluid = AEItems.FLUID_CELL_1K.stack();
            real.set(fluid);
            require(((ICellWorkbenchItem)fluid.getItem()).getConfigInventory(fluid).isEmpty(),
                    "native copy filters incompatible item marks when inserting a fluid cell");
            passed("native cell keep/clear mode, actual removal/insertion, existing-config priority, card isolation and key-type filtering");
        } finally { copyMenu.removed(copyPlayer); copyPlayer.containerMenu = copyPlayer.inventoryMenu; helper.getLevel().removeBlockEntity(helper.absolutePos(BlockPos.ZERO)); }

        var fluidMenu = menu(player, new TestHost(helper.getLevel(), helper.absolutePos(BlockPos.ZERO)));
        try {
            fluidMenu.setWorkPage(TianshuWorkPage.CELL);
            var fluidCell = AEItems.FLUID_CELL_1K.stack();
            slot(fluidMenu, Ae2ltSlotSemantics.TIANSHU_CELL, 0).set(fluidCell);
            fluidMenu.broadcastChanges();
            fluidMenu.setFilter(slot(fluidMenu, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, 0).index,
                    GenericStack.wrapInItemStack(new GenericStack(AEFluidKey.of(Fluids.WATER), 1000)));
            require(AEFluidKey.of(Fluids.WATER).equals(((ICellWorkbenchItem) fluidCell.getItem()).getConfigInventory(fluidCell).getKey(0)),
                    "fluid ghost mark uses AE fluid key");
            passed("fluid cell ghost configuration");
        } finally { fluidMenu.removed(player); player.containerMenu = player.inventoryMenu; helper.getLevel().removeBlockEntity(helper.absolutePos(BlockPos.ZERO)); }
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void nativeAnvilCallbacks(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level, "TianshuAnvil");
        var pos = helper.absolutePos(BlockPos.ZERO);
        int[] repairs = {0};
        Consumer<AnvilRepairEvent> repair = event -> { if (event.getEntity() == player) { repairs[0]++; event.setBreakChance(1); } };
        Consumer<AnvilUpdateEvent> update = event -> {
            if (event.getPlayer() == player && event.getLeft().is(Items.IRON_INGOT) && event.getRight().is(Items.GOLD_INGOT)) {
                event.setOutput(new ItemStack(Items.DIAMOND)); event.setCost(7); event.setMaterialCost(2);
            }
        };
        NeoForge.EVENT_BUS.addListener(repair);
        NeoForge.EVENT_BUS.addListener(update);
        try {
            level.setBlockAndUpdate(pos, ModBlocks.OVERLOAD_ALLOY_ANVIL.get().defaultBlockState());
            var alloy = new OverloadAlloyAnvilMenu(4, player.getInventory(), ContainerLevelAccess.create(level, pos));
            alloy.getSlot(0).set(new ItemStack(Items.IRON_INGOT));
            alloy.getSlot(1).set(new ItemStack(Items.GOLD_INGOT, 3));
            require(alloy.getCost() == 7 && alloy.getSlot(2).getItem().is(Items.DIAMOND), "mod AnvilUpdateEvent result and cost honored");
            var result = alloy.getSlot(2).remove(1);
            alloy.getSlot(2).onTake(player, result);
            require(player.experienceLevel == 93 && alloy.getSlot(1).getItem().getCount() == 1 && repairs[0] == 1,
                    "mod callback, material and XP honored once");
            require(level.getBlockState(pos).is(ModBlocks.OVERLOAD_ALLOY_ANVIL.get()), "alloy anvil survives forced wear");
            level.setBlockAndUpdate(pos, Blocks.ANVIL.defaultBlockState());
            var normal = new AnvilMenu(4, player.getInventory(), ContainerLevelAccess.create(level, pos));
            normal.getSlot(0).set(new ItemStack(Items.DIAMOND_SWORD)); normal.setItemName("control");
            normal.getSlot(2).onTake(player, normal.getSlot(2).remove(1));
            require(level.getBlockState(pos).is(Blocks.CHIPPED_ANVIL) && repairs[0] == 2, "ordinary anvil retains native wear");
            passed("NeoForge anvil callbacks and alloy-only wear suppression");
        } finally { NeoForge.EVENT_BUS.unregister(repair); NeoForge.EVENT_BUS.unregister(update); }
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void wireless(GameTestHelper helper) {
        if (ModList.get().isLoaded("ae2wtlib")) { TianshuWirelessGameTestChecks.run(helper); }
        else {
            var player = player(helper.getLevel(), "TianshuApiOnly");
            var item = ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get();
            player.getInventory().setItem(0, new ItemStack(item));
            var host = new TianshuWirelessCraftingTermMenuHost(item, player, MenuLocators.forInventorySlot(0), (p, m) -> {});
            var menu = new TianshuWirelessCraftingTermMenu(8, player.getInventory(), host);
            require(menu.getSlots(Ae2ltSlotSemantics.TIANSHU_SMITHING).size() == 4, "API-only wireless menu");
            menu.removed(player);
            passed("API-only wireless class loading and menu construction");
        }
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void cellWorkbenchClientSync(GameTestHelper helper) {
        var player = player(helper.getLevel(), "CellSyncServer");
        var host = new TestHost(helper.getLevel(), helper.absolutePos(BlockPos.ZERO));
        var server = menu(player, host);
        var clientPlayer = player(helper.getLevel(), "CellSyncClient");
        // Drive the client-side menu branch in the native server runtime. Inventory synchronization
        // and click prediction are common code; no GUI, rendering or network is mocked here.
        var client = new TianshuCraftingTermMenu(7, clientPlayer.getInventory(), host) {
            @Override public boolean isClientSide() { return true; }
        };
        try {
            server.setWorkPage(TianshuWorkPage.CELL);
            var cell = AEItems.ITEM_CELL_1K.stack();
            slot(server, Ae2ltSlotSemantics.TIANSHU_CELL, 0).set(cell);
            for (int row = 0; row <= 18; row++) {
                server.setCellConfigRow(row);
                int index = row * 3;
                server.setFilter(slot(server, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, index).index,
                        new ItemStack(Items.DIAMOND));
            }
            server.setCellConfigRow(0);
            client.initializeContents(1, server.slots.stream().map(slot -> slot.getItem().copy()).toList(), ItemStack.EMPTY);
            client.workPage = server.workPage;
            client.cellConfigSize = server.cellConfigSize;
            client.cellUpgradeSize = server.cellUpgradeSize;
            require(ItemStack.matches(server.getCell(), client.getCell()), "full slot sync changed the client cell components");
            // Hidden slot deltas arrive independently of scrolling and must not be thrown away.
            server.setCellConfigRow(3);
            var serverMark = slot(server, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, 9);
            server.setFilter(serverMark.index, new ItemStack(Items.GOLD_INGOT));
            client.setItem(serverMark.index, 2, serverMark.getItem().copy());
            client.cellConfigRow = 3;
            require(slot(client, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, 9).getItem().is(Items.GOLD_INGOT),
                    "fourth-row delta was discarded while its slot was hidden");
            for (int row = 0; row <= 18; row++) {
                client.cellConfigRow = row;
                for (int i = 0; i < 9; i++) require(
                        slot(client, Ae2ltSlotSemantics.TIANSHU_CELL_CONFIG, row * 3 + i).isActive(),
                        "missing visible slot on cell row " + row);
            }
            for (int i = 0; i < 12; i++) {
                var real = slot(server, Ae2ltSlotSemantics.TIANSHU_CELL, 0);
                server.setCarried(ItemStack.EMPTY);
                client.initializeContents(3 + i, server.slots.stream().map(slot -> slot.getItem().copy()).toList(), ItemStack.EMPTY);
                client.cellConfigRow = server.cellConfigRow;
                client.cellConfigSize = server.cellConfigSize;
                client.cellUpgradeSize = server.cellUpgradeSize;
                client.clicked(real.index, 0, ClickType.PICKUP, clientPlayer);
                server.clicked(real.index, 0, ClickType.PICKUP, player);
                require(ItemStack.matches(client.getCarried(), server.getCarried()) && client.getCell().isEmpty(),
                        "first-click cell prediction differs from server " + i);
                require(server.getCell().isEmpty() && server.getCarried().is(AEItems.ITEM_CELL_1K.asItem()),
                        "cell did not come out on first click " + i);
                client.clicked(real.index, 0, ClickType.PICKUP, clientPlayer);
                server.clicked(real.index, 0, ClickType.PICKUP, player);
                require(ItemStack.matches(client.getCell(), server.getCell()) && client.getCarried().isEmpty(),
                        "first-click insertion prediction differs from server " + i);
                require(server.getCarried().isEmpty() && server.getCell().is(AEItems.ITEM_CELL_1K.asItem()),
                        "cell did not return on first click " + i);
                var upgrade = slot(server, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, 0);
                upgrade.set(AEItems.FUZZY_CARD.stack());
                server.clicked(upgrade.index, 0, ClickType.PICKUP, player);
                require(server.getCarried().is(AEItems.FUZZY_CARD.asItem()) && upgrade.getItem().isEmpty(),
                        "upgrade did not come out on first click " + i);
                server.setCarried(ItemStack.EMPTY);
            }
        } finally {
            server.removed(player);
            player.containerMenu = player.inventoryMenu;
            helper.getLevel().removeBlockEntity(helper.absolutePos(BlockPos.ZERO));
        }
        passed("cell client synchronization, all 21 rows and repeated first-click removals");
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void smartComponentScope(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level, "FilterScope");
        var filter = new ItemStack(ModItems.SMART_FILTER.get());
        filter.set(DataComponents.CUSTOM_NAME, Component.literal("Filter A"));
        var component = com.moakiee.ae2lt.registry.ModDataComponents.SMART_FILTER.get();
        var original = filter.copy();
        player.getInventory().setItem(0, filter);
        var hand = new SmartFilterMenu(8, player.getInventory(), new SmartFilterMenu.Host(
                ModItems.SMART_FILTER.get(), player, MenuLocators.forInventorySlot(0)));
        player.containerMenu = hand;
        hand.smart(Edit.page(hand.revision(), 0, 0, "", false, "", 1));
        require(ItemStack.matches(filter, original), "requesting rows is read only");
        hand.smart(Edit.condition(hand.revision(), "add", 0, "nbt", "", "components.minecraft:damage", "number", "12"));
        var withoutRules = filter.copy();
        withoutRules.remove(component);
        require(filter.has(component) && ItemStack.matches(withoutRules, original) && player.getInventory().getItem(0) == filter,
                "hand edits only update smart_filter in place");
        var replacement = original.copy();
        player.getInventory().setItem(0, replacement);
        hand.smart(Edit.node(hand.revision(), "add", 0, "and"));
        require(ItemStack.matches(replacement, original), "hand edit stays bound to the original filter");
        hand.removed(player);
        player.containerMenu = player.inventoryMenu;
        var host = new TestHost(level, helper.absolutePos(BlockPos.ZERO));
        var terminal = menu(player, host);
        terminal.setWorkPage(TianshuWorkPage.STONECUTTING);
        slot(terminal, Ae2ltSlotSemantics.TIANSHU_STONECUTTING, 0).set(new ItemStack(Items.STONE, 3));
        terminal.setWorkPage(TianshuWorkPage.CELL);
        slot(terminal, Ae2ltSlotSemantics.TIANSHU_CELL, 0).set(original.copy());
        terminal.broadcastChanges();
        var previous = host.workstations.read();
        int revision = terminal.smartRevision;
        terminal.smart(Edit.condition(revision, "add", 0, "id", AEKeyType.items().getId().toString(), "minecraft:paper", "", "extra"));
        require(terminal.smartRevision == revision && previous.equals(host.workstations.read()), "noncanonical edit is rejected");
        terminal.smart(Edit.node(revision, "add", 0, "or"));
        var after = host.workstations.read();
        previous.getCompound("cellWorkbench").remove("cell");
        after.getCompound("cellWorkbench").remove("cell");
        withoutRules = terminal.getCell().copy();
        withoutRules.remove(component);
        require(terminal.getCell().has(component) && ItemStack.matches(original, withoutRules) && previous.equals(after),
                "terminal edit preserves other components, workstations and quantities");
        var observer = player(level, "FilterView");
        var other = menu(observer, host);
        require(ItemStack.matches(terminal.getCell(), other.getCell()), "shared host retains the edited filter");
        other.removed(observer);
        observer.containerMenu = observer.inventoryMenu;
        terminal.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("smart edits only affect the active smart_filter component");
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void smartAndExperience(GameTestHelper helper) {
        var level = helper.getLevel();
        var reg = level.registryAccess();
        var player = player(level, "SmartTest");
        var menu = menu(player, new TestHost(level,helper.absolutePos(BlockPos.ZERO)));
        menu.setWorkPage(TianshuWorkPage.CELL);
        var cell = slot(menu, Ae2ltSlotSemantics.TIANSHU_CELL,0);
        var smart = new ItemStack(ModItems.SMART_FILTER.get());
        require(cell.mayPlace(smart), "smart cell slot");
        cell.set(smart);
        menu.broadcastChanges();
        var component = ModItems.SMART_FILTER.get();
        for (int i=0; i<65; i++) {
            if (i == 1) menu.smart(Edit.node(menu.smartRevision,"wrap",1,"or"));
            menu.smart(Edit.condition(menu.smartRevision,"add",i == 0 ? 0 : 1,"id",AEKeyType.items().getId().toString(),i==64?"minecraft:iron_?ng*":"minecraft:stone","",""));
        }
        var rules = component.compile(menu.getCell(),reg);
        require(rules.matcher().test(appeng.api.stacks.AEItemKey.of(Items.IRON_INGOT)), "item 65 must be matched");
        require(!rules.matcher().test(appeng.api.stacks.AEItemKey.of(Items.PAPER)), "negative match");
        var xp = com.moakiee.ae2lt.registry.LiquidExperience.key();
        require(xp.getFluid().is(net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.FLUID,
                net.minecraft.resources.ResourceLocation.parse("c:experience"))), "experience tag");
        menu.smart(Edit.condition(menu.smartRevision,"add",1,"id",AEKeyType.fluids().getId().toString(),"#c:experience","",""));
        require(component.compile(menu.getCell(),reg).matcher().test(xp),"fluid tag");
        var saved = ItemStack.parseOptional(reg, (net.minecraft.nbt.CompoundTag)menu.getCell().save(reg));
        require(component.compile(saved,reg).matcher().test(xp), "saved filter");
        int revision = menu.smartRevision;
        for (int start : new int[]{0, 1, 2, 59, 60, 61, 63}) {
            menu.smart(Edit.page(revision, 0, start, "", false, "", start + 1));
            var window = parseTag(menu.page());
            int first = Math.min(start, 61);
            var rows = window.getList("rows", 10);
            require(window.getInt("offset") == first && rows.size() == 7 && rows.getCompound(0).getInt("index") == first
                    && rows.getCompound(6).getInt("index") == first + 6, "tree scrolls by rows and clamps to the last full window");
        }
        menu.smart(Edit.page(revision, 62, 60, "focus", false, "", 80));
        require(parseTag(menu.page()).getInt("offset") == 60, "visible selection keeps scroll position");
        menu.smart(Edit.page(revision, 45, 1, "focus", false, "", 81));
        require(parseTag(menu.page()).getInt("offset") == 39, "off-screen selection scrolls only enough to reveal it");
        menu.smart(Edit.node(revision,"remove",66,""));
        menu.smart(Edit.node(revision,"remove",66,""));
        require(component.compile(menu.getCell(),reg).matcher().test(xp), "replayed delete ignored");
        cell.set(new ItemStack(ModItems.SMART_FILTER.get()));
        menu.broadcastChanges();
        menu.smart(Edit.condition(revision+1,"add",0,"id",AEKeyType.items().getId().toString(),"minecraft:stick","",""));
        require(!menu.getCell().has(com.moakiee.ae2lt.registry.ModDataComponents.SMART_FILTER.get()), "replacement rejects old edit");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("smart filter pages, wildcard, fluid and reload");
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void upgrades(GameTestHelper helper) {
        var level = helper.getLevel();
        for (boolean universal : new boolean[]{false,true}) for (boolean pattern : new boolean[]{false,true}) {
            if ((universal || pattern) && !ModList.get().isLoaded("ae2wtlib")) continue;
            var recipe = new com.moakiee.ae2lt.recipe.TianshuUpgradeRecipe(pattern,universal);
            var items = new java.util.ArrayList<ItemStack>();
            for (var ingredient : recipe.getIngredients()) items.add(ingredient.getItems()[0].copy());
            var original = items.getFirst();
            require(!original.isEmpty(),"valid base terminal");
            if (universal) {
                var name=pattern?"pattern_encoding":"crafting";
                original.set(de.mari_023.ae2wtlib.api.registration.WTDefinition.of(name).componentType(), Unit.INSTANCE);
                original.set(de.mari_023.ae2wtlib.api.AE2wtlibComponents.CURRENT_TERMINAL,
                        de.mari_023.ae2wtlib.api.registration.WTDefinition.of(name));
            }
            original.set(AEComponents.STORED_ENERGY, 150.0);
            original.set(DataComponents.CUSTOM_NAME,Component.literal("终端甲"));
            original.set(AEComponents.WIRELESS_LINK_TARGET,net.minecraft.core.GlobalPos.of(level.dimension(),BlockPos.ZERO));
            original.set(AEComponents.CRAFTING_INV, ItemContainerContents.fromItems(List.of(new ItemStack(Items.DIAMOND,3))));
            var old = original.copy();
            var input = net.minecraft.world.item.crafting.CraftingInput.of(pattern?2:3,pattern?1:2,items);
            require(recipe.matches(input,level),"base match " + original + " " + pattern);
            var result=recipe.assemble(input, level.registryAccess());
            require(!result.isEmpty() && ItemStack.matches(old,original) && result.get(AEComponents.STORED_ENERGY)==150.0
                    && original.get(AEComponents.CRAFTING_INV).equals(result.get(AEComponents.CRAFTING_INV))
                    && original.get(AEComponents.WIRELESS_LINK_TARGET).equals(result.get(AEComponents.WIRELESS_LINK_TARGET))
                    && result.getHoverName().getString().equals("终端甲"),"upgrade preserves original components");
            items.set(0,result);
            var duplicate=net.minecraft.world.item.crafting.CraftingInput.of(pattern?2:3,pattern?1:2,items);
            require(!recipe.matches(duplicate,level),"cannot upgrade twice");

            // Full charge with two energy cards must upgrade losslessly and keep energy capacity/charge.
            var powered = recipe.getIngredients().getFirst().getItems()[0].copy();
            if (universal) {
                var name = pattern ? "pattern_encoding" : "crafting";
                powered.set(de.mari_023.ae2wtlib.api.registration.WTDefinition.of(name).componentType(), Unit.INSTANCE);
                powered.set(de.mari_023.ae2wtlib.api.AE2wtlibComponents.CURRENT_TERMINAL,
                        de.mari_023.ae2wtlib.api.registration.WTDefinition.of(name));
            }
            var srcItem = (appeng.items.tools.powered.WirelessTerminalItem) powered.getItem();
            var srcUpgrades = srcItem.getUpgrades(powered);
            require(srcUpgrades.addItems(AEItems.ENERGY_CARD.stack()).isEmpty(), "add energy card 1");
            require(srcUpgrades.addItems(AEItems.ENERGY_CARD.stack()).isEmpty(), "add energy card 2");
            double maxCharge = srcItem.getAEMaxPower(powered);
            powered.set(AEComponents.STORED_ENERGY, maxCharge);
            items.set(0, powered);
            var poweredInput = net.minecraft.world.item.crafting.CraftingInput.of(pattern?2:3,pattern?1:2,items);
            require(recipe.matches(poweredInput, level), "full-charge + 2 energy cards match " + pattern + "/" + universal);
            var poweredOut = recipe.assemble(poweredInput, level.registryAccess());
            var dstItem = (appeng.items.tools.powered.WirelessTerminalItem) poweredOut.getItem();
            require(!poweredOut.isEmpty() && dstItem.getUpgrades(poweredOut).getInstalledUpgrades(AEItems.ENERGY_CARD) == 2
                    && dstItem.getAECurrentPower(poweredOut) == maxCharge
                    && dstItem.getAEMaxPower(poweredOut) >= maxCharge,
                    "full-charge energy cards preserved: cap=" + dstItem.getAEMaxPower(poweredOut) + " charge=" + dstItem.getAECurrentPower(poweredOut));

            // Non-finite energy is safely rejected.
            var badEnergy = powered.copy();
            badEnergy.set(AEComponents.STORED_ENERGY, Double.NaN);
            items.set(0, badEnergy);
            require(!recipe.matches(net.minecraft.world.item.crafting.CraftingInput.of(pattern?2:3,pattern?1:2,items), level),
                    "NaN stored energy must be rejected");
        }
        passed("lossless wireless and universal terminal recipes");
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void smartTreeAndVariants(GameTestHelper h) {
        var level = h.getLevel();
        var reg = level.registryAccess();
        var p = player(level, "FilterTree");
        var menu = menu(p, new TestHost(level,h.absolutePos(BlockPos.ZERO)));
        menu.setWorkPage(TianshuWorkPage.CELL);
        slot(menu,Ae2ltSlotSemantics.TIANSHU_CELL,0).set(new ItemStack(ModItems.SMART_FILTER.get()));
        menu.broadcastChanges();
        var sample = new ItemStack(Items.IRON_SWORD);
        sample.setDamageValue(5);
        var smart = ModItems.SMART_FILTER.get();
        menu.smart(Edit.condition(menu.smartRevision,"add",0,"id",AEKeyType.items().getId().toString(),"#minecraft:swords","",""));
        menu.smart(Edit.node(menu.smartRevision,"wrap",1,"and"));
        menu.smart(Edit.condition(menu.smartRevision,"add",1,"nbt","","components.minecraft:damage","number","5"));
        menu.smart(Edit.node(menu.smartRevision,"wrap",1,"or"));
        menu.smart(Edit.condition(menu.smartRevision,"add",1,"nbt","","components.minecraft:custom_data.a\\.b[0].n","range","1..3"));
        require(!menu.invalid() && menu.smartRevision >= 5,"tree edit accepted");
        var predicate = smart.compile(menu.getCell(),reg).matcher();
        var custom = new net.minecraft.nbt.CompoundTag();
        var list = new net.minecraft.nbt.ListTag();
        var value = new net.minecraft.nbt.CompoundTag();
        value.putInt("n",2);
        list.add(value);
        custom.put("a.b",list);
        var stack = sample.copy();
        var key = appeng.api.stacks.AEItemKey.of(stack);
        require(predicate.test(key),"sword with matching damage");
        stack.setDamageValue(6);
        require(!predicate.test(AEItemKey.of(stack)),"same sword, different damage");
        stack.setDamageValue(0);
        require(!predicate.test(AEItemKey.of(stack)),"undamaged sword");
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(custom));
        require(predicate.test(appeng.api.stacks.AEItemKey.of(stack)),"escaped key, list and numeric range");
        value.putInt("n",4);
        stack.set(net.minecraft.core.component.DataComponents.CUSTOM_DATA,net.minecraft.world.item.component.CustomData.of(custom));
        require(!predicate.test(appeng.api.stacks.AEItemKey.of(stack)),"changed NBT must not hit old result");

        var start = System.nanoTime();
        int accepted = 0;
        for (int i=0; i<27648; i++) {
            var candidate = switch (i & 3) {
                case 0 -> key;
                case 1 -> appeng.api.stacks.AEItemKey.of(sample.copy());
                case 2 -> appeng.api.stacks.AEItemKey.of(stack.copy());
                default -> appeng.api.stacks.AEItemKey.of(Items.IRON_INGOT);
            };
            if (predicate.test(candidate)) accepted++;
        }
        require(accepted == 13824,"positive and negative caches");
        System.out.println("FILTER_TREE_27648_NS="+(System.nanoTime()-start));
        int revision=menu.smartRevision;
        menu.smart(Edit.page(revision,0,0,"",false,"damage",1));
        require(menu.page().contains("index:4") && menu.page().contains("index:2") && !menu.page().contains("index:3")
                && !menu.page().contains("hit:") && !menu.page().contains("allow:"),"search returns just the path");
        menu.smart(Edit.page(revision,0,0,"",false,"keyType",2));
        require(menu.page().contains("matches:0") && !menu.page().contains("index:0"),
                "search must not match SNBT structural field names: " + menu.page());
        menu.smart(Edit.condition(menu.smartRevision,"add",1,"nbt","","id","string","minecraft:paper"));
        menu.smart(Edit.condition(menu.smartRevision,"add",1,"nbt","","components.minecraft:custom_data.nums[1]","gt","40"));
        require(!menu.invalid(), "string and int-array nbt rules accepted");
        var extendedPred = smart.compile(menu.getCell(), reg).matcher();
        require(extendedPred.test(AEItemKey.of(Items.PAPER)) && !extendedPred.test(AEItemKey.of(Items.STICK)),
                "root string comparison");
        var arrTag = new CompoundTag();
        arrTag.putIntArray("nums", new int[]{10, 42});
        stack.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(arrTag));
        require(extendedPred.test(AEItemKey.of(stack)), "int-array index path matches numeric comparison");
        menu.smart(Edit.node(menu.smartRevision,"remove",7,""));
        menu.smart(Edit.node(menu.smartRevision,"remove",6,""));
        revision=menu.smartRevision;
        menu.smart(Edit.page(revision,5,0,"",true,"",3));
        require(menu.page().contains("index:5") && menu.page().indexOf("index:5") < menu.page().indexOf("index:2"),
                "reverse order preserves indices");
        menu.smart(Edit.page(revision,2,0,"fold",false,"",4));
        require(menu.page().contains("matches:4") && !menu.page().contains("index:3")
                && smart.compile(menu.getCell(),reg).matcher().test(key),"fold keeps evaluation intact");
        menu.smart(Edit.page(revision,2,0,"",false,"damage",5));
        require(menu.page().contains("index:4"),"search reveals collapsed ancestor path");
        menu.smart(Edit.condition(revision,"add",1,"nbt","","a[-1]","exists",""));
        require(menu.invalid() && menu.smartRevision==revision,"invalid path preserves snapshot");
        menu.smart(Edit.condition(revision,"add",0,"id",AEKeyType.items().getId().toString(),"minecraft:*","",""));
        require(menu.invalid() && menu.smartRevision==revision,"root has at most one child");
        menu.smart(Edit.condition(revision,"add",3,"id",AEKeyType.items().getId().toString(),"minecraft:*","",""));
        require(menu.invalid() && menu.smartRevision==revision,"leaf cannot have children");
        menu.smart(Edit.node(revision,"replace",2,"not"));
        require(menu.invalid() && menu.smartRevision==revision,"cannot negate two children");
        menu.smart(Edit.node(revision,"wrap",4,"not"));
        var nested = smart.compile(menu.getCell(),reg).matcher();
        require(!nested.test(key) && nested.test(AEItemKey.of(Items.IRON_SWORD))
                && !nested.test(AEItemKey.of(Items.PAPER)), "OR(AND(sword, NOT(damage = 5)), nbt)");
        revision=menu.smartRevision;
        menu.smart(Edit.condition(revision,"add",4,"id",AEKeyType.items().getId().toString(),"minecraft:*","",""));
        require(menu.invalid() && menu.smartRevision==revision,"NOT only has one child");
        menu.smart(Edit.node(revision,"wrap",5,"or"));
        menu.smart(Edit.condition(menu.smartRevision,"add",5,"id",AEKeyType.items().getId().toString(),"minecraft:iron_sword","",""));
        require(!smart.compile(menu.getCell(),reg).matcher().test(AEItemKey.of(Items.IRON_SWORD)),
                "nested OR under a local NOT");
        menu.smart(Edit.node(menu.smartRevision,"replace",5,"and"));
        require(smart.compile(menu.getCell(),reg).matcher().test(AEItemKey.of(Items.IRON_SWORD)),
                "changing operator keeps both children");
        menu.smart(Edit.node(menu.smartRevision,"unwrap",4,""));
        require(smart.compile(menu.getCell(),reg).matcher().test(key),"unwrap retains subtree");
        menu.smart(Edit.node(menu.smartRevision,"remove",1,""));
        require(smart.compile(menu.getCell(),reg)==Rules.ALL, "empty root allows all");
        revision = menu.smartRevision;
        menu.smart(Edit.condition(revision,"add",0,"sample","","minecraft:stone","",""));
        require(menu.invalid() && menu.smartRevision == revision,"samples are input helpers, not standalone conditions");
        menu.smart(Edit.condition(revision,"add",0,"id","unknown:missing","minecraft:*","",""));
        require(menu.invalid() && menu.smartRevision == revision,"unregistered key type rejected");
        menu.smart(Edit.condition(revision,"add",0,"id",AEKeyType.items().getId().toString(),"#","",""));
        require(menu.invalid() && menu.smartRevision == revision,"empty tag rejected");
        menu.smart(Edit.condition(revision,"add",0,"id",LightningKey.TYPE_ID.toString(),LightningKey.HIGH_VOLTAGE.getId().toString(),"",""));
        var lightning = smart.compile(menu.getCell(),reg).matcher();
        require(!menu.invalid() && lightning.test(LightningKey.HIGH_VOLTAGE) && !lightning.test(LightningKey.EXTREME_HIGH_VOLTAGE),
                "custom key type and id");
        menu.smart(Edit.condition(menu.smartRevision,"replace",1,"nbt","","tier","string","extreme_high_voltage"));
        var tier = smart.compile(menu.getCell(),reg).matcher();
        require(!tier.test(LightningKey.HIGH_VOLTAGE) && tier.test(LightningKey.EXTREME_HIGH_VOLTAGE)
                && !tier.test(key), "custom key NBT");
        passed("smart filter recursive operators, key types, NBT, search and edit validation");
        menu.removed(p);
        p.containerMenu=p.inventoryMenu;
        h.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void smartEmptyBranches(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var player = player(level, "EmptyBranches");
        var menu = menu(player, new TestHost(level, helper.absolutePos(BlockPos.ZERO)));
        menu.setWorkPage(TianshuWorkPage.CELL);
        var smart = ModItems.SMART_FILTER.get();
        slot(menu, Ae2ltSlotSemantics.TIANSHU_CELL, 0).set(new ItemStack(smart));
        menu.broadcastChanges();
        var paper = AEItemKey.of(Items.PAPER);
        var stick = AEItemKey.of(Items.STICK);
        String items = AEKeyType.items().getId().toString();
        menu.smart(Edit.node(menu.smartRevision, "add", 0, "or"));
        menu.smart(Edit.condition(menu.smartRevision, "add", 1, "id", items, "minecraft:paper", "", ""));
        menu.smart(Edit.node(menu.smartRevision, "add", 1, "and"));
        var disjunction = smart.compile(menu.getCell(), registries).matcher();
        require(!menu.invalid() && disjunction.test(paper) && !disjunction.test(stick), "OR ignores empty AND");
        menu.smart(Edit.node(menu.smartRevision, "replace", 1, "and"));
        menu.smart(Edit.node(menu.smartRevision, "replace", 3, "or"));
        var conjunction = smart.compile(menu.getCell(), registries).matcher();
        require(!menu.invalid() && conjunction.test(paper) && !conjunction.test(stick), "AND ignores empty OR");
        menu.smart(Edit.node(menu.smartRevision, "wrap", 3, "not"));
        menu.smart(Edit.node(menu.smartRevision, "add", 4, "not"));
        var nested = smart.compile(menu.getCell(), registries).matcher();
        require(!menu.invalid() && nested.test(paper) && !nested.test(stick), "nested empty NOT is not inverted");
        menu.smart(Edit.condition(menu.smartRevision, "add", 5, "id", items, "minecraft:stick", "", ""));
        var active = smart.compile(menu.getCell(), registries).matcher();
        require(!menu.invalid() && !active.test(paper) && !active.test(stick), "first leaf activates all its ancestors");
        menu.smart(Edit.node(menu.smartRevision, "remove", 6, ""));
        menu.smart(Edit.page(menu.smartRevision, 0, 0, "follow", false, "", 1));
        require(menu.page().contains("selected:5") && menu.page().contains("total:5") && menu.page().contains("empty:1b")
                && smart.compile(menu.getCell(), registries).matcher().test(paper), "removing last leaf keeps empty NOT selected");
        menu.smart(Edit.node(menu.smartRevision, "remove", 2, ""));
        var saved = ItemStack.parseOptional(registries, (CompoundTag) menu.getCell().save(registries));
        require(SmartFilterTree.read(SmartFilterItem.document(saved)).nodes.size() == 5
                && smart.compile(saved, registries) == Rules.ALL, "entire empty subtree persists and allows all");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("empty and nested logic branches do not participate in filtering");
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void smartTreeMoves(GameTestHelper helper) {
        var level = helper.getLevel();
        var access = level.registryAccess();
        var player = player(level, "SmartMoves");
        var menu = menu(player, new TestHost(level, helper.absolutePos(BlockPos.ZERO)));
        menu.setWorkPage(TianshuWorkPage.CELL);
        var smart = ModItems.SMART_FILTER.get();
        slot(menu, Ae2ltSlotSemantics.TIANSHU_CELL, 0).set(new ItemStack(smart));
        menu.broadcastChanges();
        var paper = AEItemKey.of(Items.PAPER);
        var stick = AEItemKey.of(Items.STICK);
        menu.smart(Edit.node(menu.smartRevision, "add", 0, "or"));
        menu.smart(Edit.node(menu.smartRevision, "add", 1, "and"));
        menu.smart(Edit.condition(menu.smartRevision, "add", 2, "id", AEKeyType.items().getId().toString(), "minecraft:paper", "", ""));
        menu.smart(Edit.node(menu.smartRevision, "add", 1, "not"));
        menu.smart(Edit.page(menu.smartRevision, 0, 0, "", false, "", 1));
        var rows = parseTag(menu.page()).getList("rows", 10);
        require(rows.size() == 5 && rows.getCompound(3).getInt("guides") == 2 && rows.getCompound(4).getInt("guides") == 0,
                "continued line for sibling of parent, elbow for final sibling");
        menu.smart(Edit.page(menu.smartRevision, 0, 0, "", false, "paper", 2));
        require(parseTag(menu.page()).getList("rows", 10).getCompound(3).getInt("guides") == 0, "search hides unmatched guides");
        menu.smart(Edit.page(menu.smartRevision, 0, 0, "", true, "", 3));
        rows = parseTag(menu.page()).getList("rows", 10);
        require(rows.getCompound(2).getInt("index") == 4 && rows.getCompound(2).getInt("guides") == 2,
                "reversing order updates guides");
        menu.smart(Edit.move(menu.smartRevision, 3, 4, "inside"));
        var negated = smart.compile(menu.getCell(), access).matcher();
        require(!menu.invalid() && !negated.test(paper) && negated.test(stick), "move condition into empty NOT");
        int revision = menu.smartRevision;
        var snapshot = SmartFilterItem.document(menu.getCell());
        for (var invalid : List.of(Edit.move(revision, 3, 4, "after"), Edit.move(revision, 2, 3, "inside"),
                Edit.move(revision, 0, 2, "inside"), Edit.move(revision, 2, 1, "before"),
                Edit.move(revision, 1, 2, "inside"), Edit.move(revision, 2, 400, "after"))) {
            menu.smart(invalid);
            require(menu.invalid() && revision == menu.smartRevision && snapshot.equals(SmartFilterItem.document(menu.getCell())),
                    "invalid drag must not mutate tree " + invalid);
        }
        menu.smart(Edit.move(revision, 3, 2, "before"));
        var moved = SmartFilterTree.read(SmartFilterItem.document(menu.getCell()));
        require(moved.nodes.get(2).kind.equals("not") && moved.nodes.get(3).parent == moved.nodes.get(2), "move whole subtree");
        menu.smart(Edit.move(menu.smartRevision, 3, 4, "after"));
        var restored = smart.compile(menu.getCell(), access).matcher();
        require(restored.test(paper) && !restored.test(stick), "drag out of NOT keeps ignored empty ancestor");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("smart filter guide lines and tree moves");
        helper.succeed();
    }

    @GameTest(template = "workstation_test", timeoutTicks = 100)
    public static void smartLegacyAndCorruption(GameTestHelper h) {
        var level = h.getLevel();
        var reg = level.registryAccess();
        var old = new CompoundTag();
        var rows = new ListTag();
        old.putInt("version", 1);
        old.putBoolean("inverse", true);
        old.putBoolean("and7", true);
        old.putString("fuzzy", "IGNORE_ALL");
        old.put("rules", rows);
        for (var field : List.of("minecraft:iron_*", "minecraft:bone", "minecraft:*_sword")) {
            var row = new CompoundTag();
            row.putInt("group", field.endsWith("bone") ? 2 : 7);
            row.putString("kind", "id");
            row.putString("field", field);
            rows.add(row);
        }
        var p = player(level, "LegacyTree");
        var menu = menu(p, new TestHost(level,h.absolutePos(BlockPos.ZERO)));
        menu.setWorkPage(TianshuWorkPage.CELL);
        var stack = new ItemStack(ModItems.SMART_FILTER.get());
        stack.set(com.moakiee.ae2lt.registry.ModDataComponents.SMART_FILTER.get(),
                net.minecraft.world.item.component.CustomData.of(old));
        slot(menu,Ae2ltSlotSemantics.TIANSHU_CELL,0).set(stack);
        menu.broadcastChanges();
        menu.smart(Edit.page(menu.smartRevision,0,0,"",false,"",1));
        require(SmartFilterItem.document(menu.getCell()).equals(old),"opening legacy filter never rewrites it");
        menu.smart(Edit.condition(menu.smartRevision,"replace",6,"id",AEKeyType.items().getId().toString(),"minecraft:bone","",""));
        var doc = SmartFilterItem.document(menu.getCell());
        require(!menu.invalid() && doc.getInt("version")==2 && doc.getString("fuzzy").equals("IGNORE_ALL"),
                "first successful edit upgrades legacy filter");
        for (var data : List.of(old,doc)) {
            var test = SmartFilterItem.compile(data,reg).matcher();
            require(!test.test(AEItemKey.of(Items.IRON_SWORD)) && !test.test(AEItemKey.of(Items.BONE))
                    && test.test(AEItemKey.of(Items.IRON_INGOT)) && test.test(AEItemKey.of(Items.STONE_SWORD)),
                    "legacy NOT((iron AND sword) OR bone)");
        }
        var bad = doc.copy();
        bad.getList("rules",10).getCompound(3).putString("field","INVALID");
        require(SmartFilterItem.compile(bad,reg)==Rules.INVALID,"invalid child cannot be inverted");
        bad = doc.copy();
        bad.getList("rules",10).getCompound(5).putByte("depth",(byte)1);
        require(SmartFilterItem.compile(bad,reg)==Rules.INVALID,"multiple roots rejected");
        bad = doc.copy();
        bad.getList("rules",10).getCompound(1).putByte("depth",(byte)4);
        require(SmartFilterItem.compile(bad,reg)==Rules.INVALID,"orphan rejected");
        for (int i = 4; i < SmartFilterTree.MAX_DEPTH; i++)
            menu.smart(Edit.node(menu.smartRevision,"wrap",1,"not"));
        require(!menu.invalid(),"depth limit inclusive");
        int revision = menu.smartRevision;
        menu.smart(Edit.node(revision,"wrap",1,"not"));
        require(menu.invalid() && menu.smartRevision==revision,"depth overflow rejected before save");
        menu.removed(p);
        p.containerMenu=p.inventoryMenu;
        passed("smart filter legacy conversion, corruption and depth limits");
        h.succeed();
    }

    private static final class SupplyStore implements MEStorage {
        long fluid, items, maximum=Long.MAX_VALUE;
        @Override public Component getDescription() { return Component.literal("receipt fixture"); }
        @Override public long insert(appeng.api.stacks.AEKey key,long amount,Actionable mode,
                                     appeng.api.networking.security.IActionSource src) {
            if(mode==Actionable.SIMULATE) return amount;
            long accepted=Math.min(amount,maximum);
            if(key instanceof AEFluidKey) fluid+=accepted; else items+=accepted;
            return accepted;
        }
        @Override public long extract(appeng.api.stacks.AEKey key,long amount,Actionable mode,
                                      appeng.api.networking.security.IActionSource src) {
            long taken=Math.min(key instanceof AEFluidKey?fluid:items,amount);
            if(mode==Actionable.MODULATE) {
                if(key instanceof AEFluidKey) fluid-=taken; else items-=taken;
            }
            return taken;
        }
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void supplyAndVacuum(GameTestHelper h) {
        var level = h.getLevel();
        var relative = new BlockPos(2,2,2);
        var pos = h.absolutePos(relative);
        h.setBlock(relative,ModBlocks.OVERLOADED_INTERFACE.get());
        h.setBlock(relative.below(),appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block());
        com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity be=h.getBlockEntity(relative);
        h.startSequence().thenWaitUntil(()->h.assertTrue(be.getMainNode().isActive(),"active node")).thenExecute(()->{
            var grid=be.getMainNode().getGrid();
            var store=new SupplyStore();
            grid.getStorageService().addGlobalStorageProvider(m->m.mount(store,100));
            var player=player(level,"PersonalXP");
            var src=appeng.api.networking.security.IActionSource.ofPlayer(player);
            var a=new PersonalSupply.Access(new SupplyProfile(player, "test", ItemStack.EMPTY), be.getMainNode().getNode(),store,grid.getEnergyService(),src,k->true);
            var profile=new net.minecraft.nbt.CompoundTag();
            player.setExperienceLevels(29);player.setExperiencePoints(50);
            store.fluid=1140;
            require(ExperienceBalance.transfer(a,profile,1395)==57 && player.experienceLevel==30 && store.fluid==0,"exact XP top up");
            store.maximum=31;
            require(ExperienceBalance.transfer(a,profile,0)==-2 && profile.getLong("mb")==9 && store.fluid==31,"short XP receipt");
            store.maximum=Long.MAX_VALUE;
            ExperienceBalance.transfer(a,profile,1395);
            require(store.fluid==0 && profile.getLong("mb")==0 && player.experienceLevel==30,"reconcile fraction");
            for(int amount : new int[]{19,20,21}) {
                store.fluid=amount;
                player.setExperienceLevels(0);
                player.setExperiencePoints(0);
                require(ExperienceBalance.transfer(a,profile,1)==amount/20 && store.fluid==amount%20,"whole XP only");
            }
            java.util.function.Consumer<net.neoforged.neoforge.event.entity.player.PlayerXpEvent.XpChange> veto =
                    event->{ if(event.getEntity()==player) event.setCanceled(true); };
            net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener(veto);
            try {
                require(ExperienceBalance.transfer(a,profile,0)==0 && store.fluid==1,"cancelled XP event");
            } finally { net.neoforged.neoforge.common.NeoForge.EVENT_BUS.unregister(veto); }
            store.fluid=0;
            store.items=20;
            var emptyFilter = new ItemStack(ModItems.SMART_FILTER.get());
            var emptyTree = SmartFilterTree.read(SmartFilterItem.document(emptyFilter));
            emptyTree.root.children.add(new SmartFilterTree.Node("not"));
            emptyFilter.set(com.moakiee.ae2lt.registry.ModDataComponents.SMART_FILTER.get(),
                    net.minecraft.world.item.component.CustomData.of(emptyTree.write()));
            player.getInventory().setItem(9, emptyFilter);
            PersonalSupply.edit(a, new PersonalSupply.Edit("item", 9, 0, 0, 0, 18, 0, 0), 0);
            require(parseTag(PersonalSupply.summary(a, -1)).getInt("size") == 0, "empty branches cannot enable bulk import");
            player.getInventory().setItem(9,new ItemStack(Items.TORCH,28));
            PersonalSupply.edit(a,new PersonalSupply.Edit("item",9,32,64,80,19,0,0),0);
            PersonalSupply.edit(a,new PersonalSupply.Edit("once",0,0,0,0,0,0,1),0);
            require(store.items==0 && count(player,Items.TORCH)==48,"partial stock");
            store.items=16;
            PersonalSupply.edit(a,new PersonalSupply.Edit("once",0,0,0,0,0,0,2),0);
            require(store.items==0 && count(player,Items.TORCH)==64,"keep filling to target");
            player.getInventory().setItem(10,new ItemStack(Items.TORCH,24));
            PersonalSupply.edit(a,new PersonalSupply.Edit("once",0,0,0,0,0,0,3),0);
            require(store.items==24 && count(player,Items.TORCH)==64,"deposit surplus");
            PersonalSupply.edit(a,new PersonalSupply.Edit("enable",0,0,0,0,0,0,4),0);
            player.getInventory().setItem(9,ItemStack.EMPTY);
            player.getInventory().setItem(10,ItemStack.EMPTY);
            var legacy = player.getPersistentData().getCompound("ae2lt:supply").getCompound(a.id())
                    .getList("items", net.minecraft.nbt.Tag.TAG_COMPOUND).getCompound(0);
            legacy.putBoolean("hold", true);
            legacy.putString("status", "heldItem");
            PersonalSupply.edit(a,new PersonalSupply.Edit("once",0,0,0,0,0,0,5),0);
            require(store.items==0 && count(player,Items.TORCH)==24 && !legacy.contains("hold")
                    && !legacy.getString("status").equals("heldItem"),"retired hold must not prevent refill");
            store.items=40;
            PersonalSupply.edit(a,new PersonalSupply.Edit("toggle",0,0,0,0,0,0,6),0);
            PersonalSupply.edit(a,new PersonalSupply.Edit("once",0,0,0,0,0,0,7),0);
            require(store.items==40 && count(player,Items.TORCH)==24,"explicit rule disable");
            PersonalSupply.edit(a,new PersonalSupply.Edit("pause",0,0,0,0,0,0,8),0);

            player.setExperienceLevels(600);
            player.setExperiencePoints(25);
            int both = ExperienceBalance.modifiers(true, true);
            PersonalSupply.edit(a, new PersonalSupply.Edit("in10",-1,0,0,0,4,-1,9),0);
            require(player.experienceLevel==600 && store.fluid==0,"invalid XP modifier rejected");
            PersonalSupply.edit(a, new PersonalSupply.Edit("in10",-1,0,0,0,both,-1,9),0);
            require(player.experienceLevel==100 && store.fluid==(1524720L-30970)*20,"store 500 levels");
            PersonalSupply.edit(a, new PersonalSupply.Edit("out10",-1,0,0,0,both,-1,10),0);
            require(player.experienceLevel==600 && store.fluid==0
                    && ExperienceBalance.points(600,player.experienceProgress)==1524745,"take 500 levels");
            passed("Shift + Ctrl deposit and withdrawal conserve XP across 500 levels");
            store.items=0;
            var orb=new net.minecraft.world.entity.ExperienceOrb(level,pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5,7);
            var item=new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+0.5,pos.getY()+0.5,pos.getZ()+0.5,new ItemStack(Items.STICK,4));
            item.setNoPickUpDelay();
            level.addFreshEntity(orb);level.addFreshEntity(item);
            var card=new ItemStack(ModItems.VACUUM_CARD.get());
            require(be.getInterfaceLogic().getUpgrades().addItems(card).isEmpty() && be.hasVacuum(),"install vacuum");
            store.maximum=31;
            be.vacuum.tick(level,pos,true,grid,src,k->true,receipt->{},be::saveChanges);
            require(item.isRemoved() && orb.isRemoved() && store.items==4 && store.fluid==31 && be.vacuum.hasPending(),"vacuum real receipts");
            var state=new net.minecraft.nbt.CompoundTag();
            be.vacuum.save(state);
            require(state.getLong("vacuumRemainder")==109,"persisted 109 mB remainder");
            store.maximum=Long.MAX_VALUE;
            var scanner = new com.moakiee.ae2lt.logic.VacuumCollector();
            var drops = new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
            for (int n=0; n<42; n++) {
                var drop = new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+0.5,pos.getY()+0.5,
                        pos.getZ()+0.5,new ItemStack(n==41 ? Items.DIAMOND : Items.DIRT));
                drop.setNoPickUpDelay();
                level.addFreshEntity(drop);
                drops.add(drop);
            }
            for (int i=0; i<8; i++) {
                scanner.configure(1);
                scanner.tick(level,pos,true,grid,src,appeng.api.stacks.AEItemKey.of(Items.DIAMOND)::equals,receipt->{},be::saveChanges);
            }
            require(drops.getLast().isRemoved() && store.items==5,"rejected drops must not starve later candidates");
            for (var drop : drops) drop.discard();
            // Twelve accepted drops in one section must clear in two consecutive scans without skipping entities.
            var burst = new com.moakiee.ae2lt.logic.VacuumCollector();
            burst.configure(1);
            var burstDrops = new java.util.ArrayList<net.minecraft.world.entity.item.ItemEntity>();
            for (int n = 0; n < 12; n++) {
                var drop = new net.minecraft.world.entity.item.ItemEntity(level, pos.getX() + 0.5, pos.getY() + 0.5,
                        pos.getZ() + 0.5, new ItemStack(Items.GOLD_NUGGET, 1));
                drop.setNoPickUpDelay();
                level.addFreshEntity(drop);
                burstDrops.add(drop);
            }
            long beforeBurst = store.items;
            burst.tick(level, pos, true, grid, src, k -> true, receipt -> {}, be::saveChanges);
            burst.wake();
            burst.tick(level, pos, true, grid, src, k -> true, receipt -> {}, be::saveChanges);
            require(store.items == beforeBurst + 12 && burstDrops.stream().allMatch(net.minecraft.world.entity.Entity::isRemoved),
                    "12 drops in one section must finish in 2 scans without cursor skip, collected=" + (store.items - beforeBurst));
            // Set the maximum Y extent 50 blocks above the device. The device itself is out of range.
            var moved = new VacuumCollector();
            var settings = new net.minecraft.nbt.CompoundTag();
            settings.putInt("vacuum", 3 | 12 << 2 | 8 << 6);
            moved.loadSettings(settings);
            require(VacuumCollector.area(moved.status(false,false)).equals(new VacuumArea(25,17,25,0,0,0)),
                    "legacy radii preserved");
            for (int i=0; i<10; i++) {
                moved.action(VacuumCollector.step(1,5));
                moved.action(VacuumCollector.step(4,5));
            }
            moved.action(VacuumCollector.SHOW);
            moved.saveSettings(settings);
            var restored = new VacuumCollector();
            restored.loadSettings(settings);
            long status=restored.status(false,false);
            require(VacuumCollector.area(status).equals(new VacuumArea(25,25,25,0,50,0))
                    && VacuumCollector.showing(status),"vacuum settings round trip");
            settings.putLong("vacuum",Long.MAX_VALUE);
            restored.loadSettings(settings);
            require(restored.status(false,false)==status && !restored.action(9999),"invalid settings ignored");
            var lower=new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+.5,pos.getY()+38,
                    pos.getZ()+.5,new ItemStack(Items.STICK));
            lower.setNoPickUpDelay();
            var upper=new net.minecraft.world.entity.ExperienceOrb(level,pos.getX()+.5,pos.getY()+62.99,pos.getZ()+.5,1);
            var outside=new net.minecraft.world.entity.ExperienceOrb(level,pos.getX()+.5,pos.getY()+63,pos.getZ()+.5,1);
            var origin=new net.minecraft.world.entity.ExperienceOrb(level,pos.getX()+.5,pos.getY()+.5,pos.getZ()+.5,1);
            level.addFreshEntity(lower); level.addFreshEntity(upper); level.addFreshEntity(outside); level.addFreshEntity(origin);
            long oldFluid=store.fluid, oldItems=store.items;
            restored.tick(level,pos,true,grid,src,k->true,receipt->{},be::saveChanges);
            require(lower.isRemoved() && upper.isRemoved() && store.fluid==oldFluid+20 && store.items==oldItems+1,
                    "item and XP collected at displaced edges");
            require(!outside.isRemoved() && !origin.isRemoved(),"excluded upper plane and device origin");
            outside.discard(); origin.discard();
            restored.action(VacuumCollector.REDSTONE);
            restored.action(VacuumCollector.RESET);
            status=restored.status(false,false);
            require(VacuumCollector.area(status).equals(VacuumArea.DEFAULT) && VacuumCollector.showing(status)
                    && VacuumCollector.redstone(status)==1,"reset only the bounds");
            passed("XP escrow, backpack supply, vacuum item and partial orb receipts, offset 50 and 25 cubed");
            h.succeed();
        });
    }

    private static net.minecraft.nbt.CompoundTag parseTag(String s) {
        try { return net.minecraft.nbt.TagParser.parseTag(s); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new AssertionError(s, e); }
    }

    @GameTest(template = "lt_empty", timeoutTicks = 200)
    public static void supplyEdgeCasesAndMultiOutputRefill(GameTestHelper h) {
        var level = h.getLevel();
        var base = new BlockPos(2, 2, 2);
        var cablePos = h.absolutePos(base);
        h.setBlock(base.below(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block());
        h.setBlock(base.east(), appeng.core.definitions.AEBlocks.DRIVE.block());
        h.setBlock(base.west(), appeng.core.definitions.AEBlocks.CRAFTING_STORAGE_1K.block());
        h.setBlock(base.north(), appeng.core.definitions.AEBlocks.PATTERN_PROVIDER.block());
        h.setBlock(base.north().above(), Blocks.BARREL);
        var drive = (appeng.blockentity.storage.DriveBlockEntity) level.getBlockEntity(h.absolutePos(base.east()));
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        drive.getInternalInventory().setItemDirect(1, AEItems.FLUID_CELL_1K.stack());
        var provider = (appeng.blockentity.crafting.PatternProviderBlockEntity) level.getBlockEntity(h.absolutePos(base.north()));
        var pattern = appeng.api.crafting.PatternDetailsHelper.encodeProcessingPattern(
                List.of(new GenericStack(AEItemKey.of(Items.COAL), 1)),
                List.of(new GenericStack(AEItemKey.of(Items.TORCH), 4)));
        provider.getLogic().getPatternInv().setItemDirect(0, pattern);
        provider.getLogic().updatePatterns();
        var player = player(level, "SupplyEdges");
        player.setPos(cablePos.getX() + 0.5, cablePos.getY() + 1, cablePos.getZ() + 1.5);
        appeng.api.parts.PartHelper.setPart(level, cablePos, null, player, appeng.core.definitions.AEParts.GLASS_CABLE.item(appeng.api.util.AEColor.TRANSPARENT));
        appeng.api.parts.PartHelper.setPart(level, cablePos, net.minecraft.core.Direction.SOUTH, player, ModItems.TIANSHU_CRAFTING_TERMINAL.get());
        var part = (com.moakiee.ae2lt.part.TianshuCraftingTerminalPart) appeng.api.parts.PartHelper.getPart(level, cablePos, net.minecraft.core.Direction.SOUTH);
        var holder = new TianshuCraftingTermMenu[1];
        h.startSequence().thenWaitUntil(() -> h.assertTrue(part.getMainNode().isActive() && provider.getMainNode().isActive(), "network ready"))
                .thenExecute(() -> {
                    var grid = part.getMainNode().getGrid();
                    var storage = grid.getStorageService().getInventory();
                    storage.insert(AEItemKey.of(Items.COAL), 16, Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
                    storage.insert(com.moakiee.ae2lt.registry.LiquidExperience.key(), 4000, Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
                    var m = new TianshuCraftingTermMenu(17, player.getInventory(), part);
                    player.containerMenu = m;
                    holder[0] = m;
                    m.broadcastChanges();
                    var a = m.supplyAccess();
                    require(a != null, "live supply access");

                    // 1. Max-level high-progress player can still deposit XP without lockup or int overflow.
                    player.setExperienceLevels(ExperienceBalance.MAX_LEVEL);
                    player.setExperiencePoints(ExperienceBalance.capacity(ExperienceBalance.MAX_LEVEL) * 3 / 5);
                    require(ExperienceBalance.points(player.experienceLevel, player.experienceProgress) > Integer.MAX_VALUE,
                            "high-progress max level exceeds int max");
                    var maxProfile = new net.minecraft.nbt.CompoundTag();
                    var maxStore = new SupplyStore();
                    var maxAccess = new PersonalSupply.Access(new SupplyProfile(player, "max", ItemStack.EMPTY), a.node(), maxStore, a.energy(), a.source(), k -> true);
                    long deposited = ExperienceBalance.transfer(maxAccess, maxProfile, ExperienceBalance.start(ExperienceBalance.MAX_LEVEL - 10));
                    require(deposited < 0 && player.experienceLevel == ExperienceBalance.MAX_LEVEL - 10 && player.totalExperience >= 0,
                            "max-level deposit succeeds without overflow: moved=" + deposited + " level=" + player.experienceLevel);

                    // 2. allOut reports zero shortfall after taking all available ME liquid XP.
                    player.setExperienceLevels(0);
                    player.setExperiencePoints(0);
                    m.setWorkPage(TianshuWorkPage.EXPERIENCE);
                    var s0 = parseTag(PersonalSupply.summary(a, -1));
                    PersonalSupply.edit(a, new PersonalSupply.Edit("allOut", -1, 0, 0, 0, 0, -1, s0.getInt("revision")), 0);
                    var s1 = parseTag(PersonalSupply.summary(a, -1));
                    require(s1.getLong("last") == 200 && s1.getLong("short") == 0,
                            "allOut must not report 2B shortfall: " + s1);

                    player.getInventory().clearContent();
                    player.getInventory().setItem(9, new ItemStack(Items.TORCH, 10));
                    m.supplyPage(0);
                    int rev = parseTag(PersonalSupply.summary(a, 0)).getInt("revision");
                    // flags = IN(1) | CRAFT(4) | ENABLED(16) = 21
                    PersonalSupply.edit(a, new PersonalSupply.Edit("item", 9, 32, 37, 64, 21, 0, rev++), 0);
                    PersonalSupply.edit(a, new PersonalSupply.Edit("toggle", -1, 0, 0, 0, 0, 0, rev++), 0); // disable
                    PersonalSupply.edit(a, new PersonalSupply.Edit("enable", -1, 0, 0, 0, 0, 0, rev++), 0);
                    require((parseTag(PersonalSupply.summary(a, 0)).getCompound("rule").getInt("flags") & 16) == 0,
                            "disabled rule remains disabled when enabling automatic supply");
                    PersonalSupply.edit(a, new PersonalSupply.Edit("toggle", -1, 0, 0, 0, 0, 0, rev++), 0); // re-enable on first click
                    var ruleReenabled = parseTag(PersonalSupply.summary(a, 0)).getCompound("rule");
                    require((ruleReenabled.getInt("flags") & 16) != 0, "single toggle must re-enable rule");

                    m.supplyPage(PersonalSupply.XP_PAGE);
                    PersonalSupply.edit(a, new PersonalSupply.Edit("xp", -1, 25, 30, 35, 3, PersonalSupply.XP_PAGE, rev++), 0);
                    player.setExperienceLevels(24);
                    player.setExperiencePoints(0);
                    player.tickCount = 20;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    // Player manually levels to 31 (within [25, 35), above target 30) -> tick must clear stale +1 direction.
                    player.setExperienceLevels(31);
                    player.setExperiencePoints(0);
                    player.tickCount = 40;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    // Now refill ME with plenty of XP and drop player to level 28 (above low=25). Must NOT auto-refill.
                    grid.getStorageService().getInventory().insert(com.moakiee.ae2lt.registry.LiquidExperience.key(),
                            20000, Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
                    player.setExperienceLevels(28);
                    player.setExperiencePoints(0);
                    player.tickCount = 60;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    require(player.experienceLevel == 28,
                            "stale XP direction must not trigger refill at level 28 (low=25): got " + player.experienceLevel);

                    var profileTag = player.getPersistentData().getCompound("ae2lt:supply").getCompound(a.id());
                    PersonalSupply.edit(a, new PersonalSupply.Edit("allIn", -1, 0, 0, 0, 0, -1, rev++), 0);
                    require(player.experienceLevel == 0 && !profileTag.getBoolean("hold"), "manual XP deposit does not pause automation");
                    profileTag.putBoolean("hold", true);
                    profileTag.putLong("mb", 9);
                    player.tickCount = 80;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    require(profileTag.getLong("mb") == 0 && player.experienceLevel == 30 && !profileTag.contains("hold"),
                            "XP must return escrow and refill despite legacy hold");
                })
                .thenWaitUntil(() -> {
                    var m = holder[0];
                    var a = m.supplyAccess();
                    var grid = part.getMainNode().getGrid();
                    player.tickCount = 100;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    var rule = parseTag(PersonalSupply.summary(a, 0)).getCompound("rule");
                    String st = rule.getString("status");
                    if ("ingredients".equals(st) || "pattern".equals(st) || "cpu".equals(st))
                        h.fail("multi-output (1->4) refill order rejected with status=" + st);
                    h.assertTrue("ordered".equals(st) || grid.getCraftingService().isRequesting(AEItemKey.of(Items.TORCH)),
                            "waiting for multi-output (1->4) refill plan, status=" + st);
                })
                .thenExecute(() -> {
                    var m = holder[0];
                    m.removed(player);
                    player.containerMenu = player.inventoryMenu;
                    passed("max-level XP deposit, XP hysteresis reset, escrow return, explicit rule disable, multi-output refill order");
                    h.succeed();
                });
    }

    private static TianshuWirelessCraftingTermMenu wirelessSupply(ServerPlayer player, ItemStack stack) {
        player.getInventory().setItem(0, stack);
        var host = new TianshuWirelessCraftingTermMenuHost(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get(),
                player, MenuLocators.forInventorySlot(0), (p, m) -> {});
        var menu = new TianshuWirelessCraftingTermMenu(18, player.getInventory(), host);
        player.containerMenu = menu;
        menu.broadcastChanges();
        menu.supplyPage(0);
        return menu;
    }

    @GameTest(template = "lt_empty", timeoutTicks = 80)
    public static void wirelessOfflineSupply(GameTestHelper h) {
        var player = player(h.getLevel(), "SupplyOffline");
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        var menu = wirelessSupply(player, terminal);
        require(menu.supplyAccess() == null && !parseTag(menu.supplyState).getBoolean("online"), "unbound editor");
        player.getInventory().setItem(9, new ItemStack(Items.ARROW, 8));
        menu.supply(new PersonalSupply.Edit("item", 9, 16, 32, 64, 21, 0, 0));
        require(parseTag(menu.supplyState).getInt("size") == 0, "edit page cannot create a rule");
        menu.supplyPage(PersonalSupply.NEW_RULE_PAGE);
        menu.supply(new PersonalSupply.Edit("item", 9, 16, 32, 64, 21, PersonalSupply.NEW_RULE_PAGE, 0));
        require(!parseTag(menu.supplyState).contains("rule"), "new page must not load an existing row");
        menu.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 1));
        menu.supplyPage(0);
        menu.supply(new PersonalSupply.Edit("lock", 12, 0, 0, 0, 0, 0, 1));
        for (long mask : new long[]{0, 1L << 41, Long.MIN_VALUE, -1L}) {
            menu.supply(new PersonalSupply.Edit("update", -1, 1, 2, 3, 17, 0, 1, mask, ""));
        }
        require(parseTag(menu.supplyState).getInt("revision") == 1, "retired lock and invalid slot masks must be rejected");
        menu.supply(new PersonalSupply.Edit("update", -1, 16, 32, 64, 21, 0, 1, 1L << 9, ""));
        var state = parseTag(menu.supplyState);
        require(state.getInt("size") == 1 && !state.contains("locks") && state.getInt("count") == 8
                        && state.getCompound("rule").getLong("mask") == 512
                        && !state.contains("take") && !state.contains("order"), "offline sample and mask " + state);
        for (var op : List.of("once", "enable", "item"))
            menu.supply(new PersonalSupply.Edit(op, -2, 16, 32, 64, 21, 0, 2));
        menu.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 1));
        require(parseTag(menu.supplyState).equals(state) && count(player, Items.ARROW) == 8,
                "no offline transfer, grant, network sample or stale edit");
        player.getInventory().setItem(9, ItemStack.EMPTY);
        menu.supply(new PersonalSupply.Edit("update", -1, 12, 24, 48, 17, 0, 2, 512, ""));
        menu.supply(new PersonalSupply.Edit("toggle", -1, 0, 0, 0, 0, 0, 3));
        menu.supplyPage(PersonalSupply.XP_PAGE);
        menu.supply(new PersonalSupply.Edit("xp", -1, 15, 21, 28, 3, PersonalSupply.XP_PAGE, 4));
        require(parseTag(menu.supplyState).getInt("target") == 21, "offline XP thresholds");
        var filter = new ItemStack(ModItems.SMART_FILTER.get());
        filter.set(ModDataComponents.SMART_FILTER, net.minecraft.world.item.component.CustomData.of(
                parseTag("{version:2,rules:[{kind:or,depth:1b},{kind:id,depth:2b,field:'minecraft:stone'},{kind:id,depth:2b,field:'minecraft:dirt'}]}")));
        menu.supplyPage(PersonalSupply.NEW_RULE_PAGE);
        menu.setCarried(filter);
        menu.supply(new PersonalSupply.Edit("item", -1, 0, 0, 0, 18, PersonalSupply.NEW_RULE_PAGE, 5));
        menu.supplyPage(1);
        require(parseTag(menu.supplyState).getBoolean("filter") && menu.getCarried() == filter, "offline cursor filter");
        menu.setCarried(ItemStack.EMPTY);
        menu.supplyPage(-1);
        menu.setWorkPage(TianshuWorkPage.EXPERIENCE);
        menu.supply(new PersonalSupply.Edit("allIn", -1, 0, 0, 0, 0, -1, 6));
        require(menu.supplyState.isEmpty() && player.experienceLevel == 100, "offline XP transfer blocked");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        player.getInventory().clearContent();
        var saved = ItemStack.parseOptional(player.registryAccess(), (CompoundTag) terminal.save(player.registryAccess()));
        require(saved.has(ModDataComponents.SUPPLY_RULES), "wireless rule component persisted");
        var savedFilter = saved.get(ModDataComponents.SUPPLY_RULES).copyTag().getList("items", 10).getCompound(1).getCompound("key");
        require(AEItemKey.of(filter).equals(appeng.api.stacks.AEKey.fromTagGeneric(player.registryAccess(), savedFilter)),
                "offline filter tree persisted intact");
        var other = player(h.getLevel(), "SupplyOther");
        saved.set(AEComponents.WIRELESS_LINK_TARGET, net.minecraft.core.GlobalPos.of(other.level().dimension(), h.absolutePos(BlockPos.ZERO)));
        var reopened = wirelessSupply(other, saved);
        state = parseTag(reopened.supplyState);
        require(!state.getBoolean("active") && !state.getBoolean("online") && state.getInt("target") == 21
                        && state.getInt("revision") == 0 && state.getCompound("rule").getLong("mask") == 512 && state.getInt("size") == 2
                        && state.getCompound("rule").getInt("target") == 24 && state.getCompound("rule").getInt("flags") == 1,
                "settings survive reload, binding and handoff, grant stays personal " + state);
        reopened.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 0));
        require(parseTag(reopened.supplyState).getInt("size") == 1 && parseTag(reopened.supplyState).getBoolean("filter"), "delete offline");
        var replacement = saved.copy();
        other.getInventory().setItem(0, replacement);
        reopened.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 1));
        require(ItemStack.matches(saved, replacement), "replaced stack rejects stale menu");
        reopened.removed(other);
        other.containerMenu = other.inventoryMenu;
        passed("unbound and offline wireless supply, stale edits, disabled transfers, persisted rules, handoff");
        h.succeed();
    }

    @GameTest(template = "lt_empty", timeoutTicks = 80)
    public static void wirelessSupplyMigratesSettingsOnly(GameTestHelper h) {
        var player = player(h.getLevel(), "SupplyLegacy");
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        var id = UUID.randomUUID();
        var target = net.minecraft.core.GlobalPos.of(player.level().dimension(), h.absolutePos(BlockPos.ZERO));
        terminal.set(ModDataComponents.SUPPLY_ID, id);
        terminal.set(AEComponents.WIRELESS_LINK_TARGET, target);
        var root = new CompoundTag();
        var legacy = parseTag("{flags:1,low:10,target:15,high:20,revision:7,locks:516L,mb:9L,pendingCount:3,items:[{low:4,target:8,high:12,flags:25,status:done,last:3}]}");
        var item = legacy.getList("items", 10).getCompound(0);
        item.put("key", AEItemKey.of(Items.TORCH).toTagGeneric(player.registryAccess()));
        item.putUUID("uuid", UUID.randomUUID());
        legacy.put("pending", AEItemKey.of(Items.ARROW).toTagGeneric(player.registryAccess()));
        root.put(id + "/" + target, legacy);
        player.getPersistentData().put("ae2lt:supply", root);
        var menu = wirelessSupply(player, terminal);
        var migrated = terminal.get(ModDataComponents.SUPPLY_RULES).copyTag();
        var state = parseTag(menu.supplyState);
        require(state.getString("name").equals("minecraft:torch") && state.getCompound("rule").getInt("last") == 3
                        && state.getInt("target") == 15 && !migrated.contains("locks")
                        && state.getCompound("rule").getLong("mask") == ((1L << 36) - 1 - 516), "existing settings migrated " + state);
        require(!migrated.contains("mb") && !migrated.contains("pending") && !migrated.contains("pendingCount")
                        && !migrated.getList("items", 10).getCompound(0).contains("uuid")
                        && !migrated.getList("items", 10).getCompound(0).contains("status")
                        && legacy.getLong("mb") == 9 && legacy.getInt("pendingCount") == 3 && legacy.contains("pending"),
                "only configuration travels with the terminal");
        menu.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 7));
        menu.supplyPage(0);
        require(parseTag(menu.supplyState).getInt("size") == 0, "no re-import after deletion");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("offline migration preserves personal pending items and XP");
        h.succeed();
    }

    @GameTest(template = "lt_empty", timeoutTicks = 80)
    public static void wirelessMigrateFullSupplyList(GameTestHelper helper) {
        var player = player(helper.getLevel(), "SupplyFull");
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        var old = parseTag("{locks:512L,bulk:{version:2,rules:[{kind:or,depth:1b},{kind:id,depth:2b,field:'minecraft:stone'}]}}");
        var rows = new net.minecraft.nbt.ListTag();
        for (int index = 0; index < PersonalSupply.MAX_RULES; index++) {
            var row = parseTag("{low:4,target:8,high:12,flags:17}");
            row.put("key", AEItemKey.of(Items.TORCH).toTagGeneric(player.registryAccess()));
            rows.add(row);
        }
        old.put("items", rows);
        terminal.set(ModDataComponents.SUPPLY_RULES, net.minecraft.world.item.component.CustomData.of(old));
        var menu = wirelessSupply(player, terminal);
        menu.supplyPage(PersonalSupply.MAX_RULES);
        var state = parseTag(menu.supplyState);
        require(state.getInt("size") == PersonalSupply.MAX_RULES + 1 && state.getBoolean("filter")
                && state.getCompound("rule").getInt("flags") == 18
                && state.getCompound("rule").getLong("mask") == ((1L << 36) - 1024), "legacy bulk moved after full list");
        var saved = terminal.get(ModDataComponents.SUPPLY_RULES).copyTag();
        require(!saved.contains("locks") && !saved.contains("bulk"), "no global lock or separate bulk state survives");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        helper.succeed();
    }

    @GameTest(template = "lt_empty", timeoutTicks = 120)
    public static void wirelessBackgroundSupplyWorksWithoutFullWt(GameTestHelper h) {
        var level = h.getLevel();
        var base = new BlockPos(2, 2, 2);
        var cablePos = h.absolutePos(base);
        var wapPos = h.absolutePos(base.north());
        h.setBlock(base.below(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block());
        h.setBlock(base.north(), appeng.core.definitions.AEBlocks.WIRELESS_ACCESS_POINT.block());
        h.setBlock(base.east(), appeng.core.definitions.AEBlocks.DRIVE.block());
        appeng.api.parts.PartHelper.setPart(level, cablePos, null, null,
                appeng.core.definitions.AEParts.GLASS_CABLE.item(appeng.api.util.AEColor.TRANSPARENT));
        var drive = (appeng.blockentity.storage.DriveBlockEntity) level.getBlockEntity(h.absolutePos(base.east()));
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var wap = (appeng.blockentity.networking.WirelessAccessPointBlockEntity) level.getBlockEntity(wapPos);
        var player = player(level, "WirelessBgSupply");
        player.setPos(wapPos.getX() + 0.5, wapPos.getY() + 1, wapPos.getZ() + 0.5);
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        terminal.set(AEComponents.STORED_ENERGY, 1_000_000.0);
        terminal.set(AEComponents.WIRELESS_LINK_TARGET, net.minecraft.core.GlobalPos.of(level.dimension(), wapPos));
        player.getInventory().setItem(0, terminal);
        player.getInventory().setItem(9, new ItemStack(Items.ARROW, 8));
        h.startSequence().thenWaitUntil(() -> h.assertTrue(wap.getMainNode().isActive() && drive.getMainNode().isActive(), "wireless grid active"))
                .thenExecute(() -> {
                    var grid = wap.getMainNode().getGrid();
                    grid.getStorageService().getInventory().insert(AEItemKey.of(Items.ARROW), 64,
                            Actionable.MODULATE, appeng.api.networking.security.IActionSource.empty());
                    var host = new TianshuWirelessCraftingTermMenuHost(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get(),
                            player, MenuLocators.forInventorySlot(0), (p, m) -> {});
                    host.updateConnectedAccessPoint();
                    host.updateLinkStatus();
                    var m = new TianshuWirelessCraftingTermMenu(18, player.getInventory(), host);
                    player.containerMenu = m;
                    m.broadcastChanges();
                    var a = m.supplyAccess();
                    require(a != null && a.wireless(), "wireless supply access");
                    int rev = parseTag(PersonalSupply.summary(a, 0)).getInt("revision");
                    PersonalSupply.edit(a, new PersonalSupply.Edit("item", 9, 16, 32, 64, 17, 0, rev++), 0);
                    PersonalSupply.edit(a, new PersonalSupply.Edit("enable", -1, 0, 0, 0, 0, 0, rev++), 0);
                    // Close the terminal: background wireless supply must continue from inventoryMenu.
                    m.removed(player);
                    player.containerMenu = player.inventoryMenu;
                    require(!TianshuWirelessIngredientSource.locate(player).isEmpty(),
                            "standalone wireless terminal must be located even without full ae2wtlib");
                })
                .thenIdle(22)
                .thenExecute(() -> {
                    player.tickCount = 20;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    require(count(player, Items.ARROW) == 32,
                            "background wireless supply must refill arrows to 32, got " + count(player, Items.ARROW));
                    // Draining terminal power must safely skip without crashing.
                    terminal.set(AEComponents.STORED_ENERGY, 0.0);
                    player.getInventory().setItem(9, new ItemStack(Items.ARROW, 4));
                    player.tickCount = 40;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    require(count(player, Items.ARROW) == 4, "unpowered wireless terminal must not refill");
                    var offline = wirelessSupply(player, terminal);
                    var state = parseTag(offline.supplyState);
                    require(!state.getBoolean("online") && state.getBoolean("active") && state.getInt("size") == 1,
                            "disconnected editor retains the existing grant and rule " + state);
                    offline.supply(new PersonalSupply.Edit("update", -1, 16, 18, 64, 17, 0, state.getInt("revision")));
                    offline.supply(new PersonalSupply.Edit("once", -1, 0, 0, 0, 0, 0, state.getInt("revision") + 1));
                    require(count(player, Items.ARROW) == 4 && parseTag(offline.supplyState).getInt("revision") == state.getInt("revision") + 1,
                            "only the offline edit was accepted");
                    var stored = terminal.get(ModDataComponents.SUPPLY_RULES);
                    offline.removed(player);
                    player.containerMenu = player.inventoryMenu;
                    terminal.set(AEComponents.STORED_ENERGY, 1_000_000.0);
                    player.tickCount = 60;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    require(count(player, Items.ARROW) == 18 && stored == terminal.get(ModDataComponents.SUPPLY_RULES),
                            "reconnected background tick reads the new target without rewriting settings");
                    player.getInventory().setItem(0, ItemStack.EMPTY);
                    var borrower = player(level, "SupplyLoan");
                    borrower.setPos(player.position());
                    var loan = wirelessSupply(borrower, terminal);
                    require(!parseTag(loan.supplyState).getBoolean("active"), "borrower has no automatic grant");
                    loan.supply(new PersonalSupply.Edit("update", -1, 32, 40, 64, 17, 0, 0));
                    require(parseTag(loan.supplyState).getCompound("rule").getInt("target") == 40, "borrower edited rule");
                    loan.removed(borrower);
                    borrower.containerMenu = borrower.inventoryMenu;
                    borrower.getInventory().setItem(0, ItemStack.EMPTY);
                    player.getInventory().setItem(0, terminal);
                    player.tickCount = 80;
                    PersonalSupply.tick(new net.neoforged.neoforge.event.tick.PlayerTickEvent.Post(player));
                    require(count(player, Items.ARROW) == 18, "another holder's edits require fresh authorization");
                    passed("background wireless supply resumes with own offline edits and rejects borrowed edits");
                    h.succeed();
                });
    }

    private static final class TestHost extends BlockEntity implements TianshuCraftingTerminalHost, IEnergySource {
        private final com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkstationStorage workstations =
                new com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkstationStorage(data -> {});
        @Override public com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWorkstationStorage getWorkstationStorage() { return workstations; }
        private final InternalInventory grid = new AppEngInternalInventory(null, 9);
        private final IConfigManager config = IConfigManager.builder(() -> {})
                .registerSetting(Settings.SORT_BY, SortOrder.NAME).registerSetting(Settings.VIEW_MODE, ViewItems.ALL)
                .registerSetting(Settings.SORT_DIRECTION, SortDir.ASCENDING).build();
        TestHost(ServerLevel level, BlockPos pos) {
            super(BlockEntityType.CHEST, pos, Blocks.CHEST.defaultBlockState());
            level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState()); setLevel(level); level.setBlockEntity(this);
        }
        @Override public InternalInventory getSubInventory(ResourceLocation id) { return grid; }
        @Override public IGridNode getActionableNode() { return null; }
        @Override public MEStorage getInventory() { return () -> Component.literal("empty test storage"); }
        @Override public ILinkStatus getLinkStatus() { return ILinkStatus.ofConnected(); }
        @Override public IConfigManager getConfigManager() { return config; }
        @Override public void returnToMainMenu(Player player, ISubMenu menu) {}
        @Override public ItemStack getMainMenuIcon() { return new ItemStack(Items.CRAFTING_TABLE); }
        @Override public double extractAEPower(double amount, Actionable mode, PowerMultiplier multiplier) { return amount; }
    }
}
