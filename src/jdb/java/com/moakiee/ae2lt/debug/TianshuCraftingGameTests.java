package com.moakiee.ae2lt.debug;

import com.moakiee.ae2lt.item.SmartFilterItem;
import com.moakiee.ae2lt.item.SmartFilterTree;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem.Rules;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import appeng.api.stacks.AEKeyType;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.menu.SmartFilterEditor.Edit;
import com.moakiee.ae2lt.registry.ModDataComponents;
import appeng.api.config.*;
import appeng.api.ids.AEComponents;
import appeng.api.inventories.InternalInventory;
import appeng.api.networking.IGridNode;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.stacks.AEFluidKey;
import appeng.api.stacks.AEItemKey;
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
import com.moakiee.ae2lt.menu.*;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.AnvilUpdateEvent;
import net.neoforged.neoforge.event.entity.player.AnvilCraftEvent;

/** Runs native menus and optional mixins in a real server; excluded from the published jar. */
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
        return player.getInventory().getNonEquipmentItems().stream().filter(s -> s.is(item)).mapToLong(ItemStack::getCount).sum();
    }
    private static TianshuCraftingTermMenu menu(ServerPlayer player, TestHost host) {
        var menu = new TianshuCraftingTermMenu(7, player.getInventory(), host);
        player.containerMenu = menu;
        menu.broadcastChanges();
        return menu;
    }

    public static void wirelessAccessPointBinding(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level, "TianshuBinding");
        for (var item : List.of(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get(),
                ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get())) {
            var terminal = new ItemStack(item);
            terminal.set(appeng.api.ids.AEComponents.STORED_ENERGY, 12345.0);
            terminal.set(DataComponents.CUSTOM_NAME, Component.literal("Binding preserves components"));
            // Bind and then rebind through AE2's actual GUI slots, without prewriting the target.
            for (int x = 1; x <= 2; x++) {
                var pos = helper.absolutePos(new BlockPos(x, 1, 1));
                level.setBlockAndUpdate(pos, appeng.core.definitions.AEBlocks.WIRELESS_ACCESS_POINT
                        .block().defaultBlockState());
                var accessPoint = (appeng.blockentity.networking.WirelessAccessPointBlockEntity)
                        level.getBlockEntity(pos);
                var menu = new appeng.menu.implementations.WirelessAccessPointMenu(
                        7, player.getInventory(), accessPoint);
                player.containerMenu = menu;
                try {
                    var input = menu.getSlots(appeng.menu.SlotSemantics.MACHINE_INPUT).getFirst();
                    var output = menu.getSlots(appeng.menu.SlotSemantics.MACHINE_OUTPUT).getFirst();
                    require(!input.mayPlace(new ItemStack(Items.STONE)), "binding slot rejects unrelated items");
                    require(input.mayPlace(terminal), "wireless access point rejects " + item);
                    var expected = terminal.copy();
                    expected.set(appeng.api.ids.AEComponents.WIRELESS_LINK_TARGET,
                            net.minecraft.core.GlobalPos.of(level.dimension(), pos));
                    menu.setCarried(terminal);
                    menu.clicked(input.index, 0, ContainerInput.PICKUP, player);
                    require(menu.getCarried().isEmpty() && !input.hasItem(),
                            "binding consumes exactly the carried terminal");
                    require(output.getItem().getCount() == 1
                                    && ItemStack.isSameItemSameComponents(expected, output.getItem()),
                            "binding writes this access point and preserves all other terminal components");
                    menu.clicked(output.index, 0, ContainerInput.PICKUP, player);
                    require(!output.hasItem() && menu.getCarried().getCount() == 1
                                    && ItemStack.isSameItemSameComponents(expected, menu.getCarried()),
                            "bound terminal can be taken out exactly once");
                    terminal = menu.getCarried();
                    menu.setCarried(ItemStack.EMPTY);
                } finally {
                    menu.removed(player);
                    player.containerMenu = player.inventoryMenu;
                }
            }
        }
        passed("native access point binds and rebinds both wireless terminals without losing components");
        helper.succeed();
    }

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
            var recipes = menu.getStonecutter().getVisibleRecipes().entries();
            int slab = -1;
            for (int i = 0; i < recipes.size(); i++) if (recipes.get(i).recipe().optionDisplay().resolveForFirstStack(net.minecraft.world.item.crafting.display.SlotDisplayContext.fromLevel(level)).is(Items.STONE_SLAB)) slab = i;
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
            menu.clicked(stoneResult.index, 0, ContainerInput.PICKUP, player);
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
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(() -> true, player.level().getServer()));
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
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.tick.ServerTickEvent.Post(() -> true, player.level().getServer()));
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
            copyMenu.clicked(real.index, 0, ContainerInput.PICKUP, copyPlayer);
            require(copyMenu.getCell().isEmpty() && copyMenu.getCarried().is(AEItems.ITEM_CELL_1K.asItem())
                    && marks.getFirst().getItem().is(Items.DIAMOND) && marks.get(54).getItem().is(Items.GOLD_INGOT),
                    "native KEEP_ON_REMOVE preserves all marks after an actual cell pickup");
            require(cell.getUpgrades(copyMenu.getCarried()).isInstalled(AEItems.FUZZY_CARD)
                    && !slot(copyMenu, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, 0).hasItem(),
                    "real upgrade card travels only with the removed cell");
            var blank = AEItems.ITEM_CELL_1K.stack();
            copyMenu.setCarried(blank);
            copyMenu.clicked(real.index, 0, ContainerInput.PICKUP, copyPlayer);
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

        public static void nativeAnvilCallbacks(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(level, "TianshuAnvil");
        var pos = helper.absolutePos(BlockPos.ZERO);
        int[] repairs = {0};
        Consumer<AnvilCraftEvent.Pre> repair = event -> { if (event.getEntity() == player) { repairs[0]++; long seed = 0; while (net.minecraft.util.RandomSource.create(seed).nextFloat() >= 0.12F) seed++; player.getRandom().setSeed(seed); } };
        Consumer<AnvilUpdateEvent> update = event -> {
            if (event.getPlayer() == player && event.getLeft().is(Items.IRON_INGOT) && event.getRight().is(Items.GOLD_INGOT)) {
                event.setOutput(new ItemStack(Items.DIAMOND)); event.setXpCost(7); event.setMaterialCost(2);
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
                client.clicked(real.index, 0, ContainerInput.PICKUP, clientPlayer);
                server.clicked(real.index, 0, ContainerInput.PICKUP, player);
                require(ItemStack.matches(client.getCarried(), server.getCarried()) && client.getCell().isEmpty(),
                        "first-click cell prediction differs from server " + i);
                require(server.getCell().isEmpty() && server.getCarried().is(AEItems.ITEM_CELL_1K.asItem()),
                        "cell did not come out on first click " + i);
                client.clicked(real.index, 0, ContainerInput.PICKUP, clientPlayer);
                server.clicked(real.index, 0, ContainerInput.PICKUP, player);
                require(ItemStack.matches(client.getCell(), server.getCell()) && client.getCarried().isEmpty(),
                        "first-click insertion prediction differs from server " + i);
                require(server.getCarried().isEmpty() && server.getCell().is(AEItems.ITEM_CELL_1K.asItem()),
                        "cell did not return on first click " + i);
                var upgrade = slot(server, Ae2ltSlotSemantics.TIANSHU_CELL_UPGRADE, 0);
                upgrade.set(AEItems.FUZZY_CARD.stack());
                server.clicked(upgrade.index, 0, ContainerInput.PICKUP, player);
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
        var saved = roundTrip(registries, menu.getCell());
        require(SmartFilterTree.read(SmartFilterItem.document(saved)).nodes.size() == 5
                && smart.compile(saved, registries) == Rules.ALL, "entire empty subtree persists and allows all");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("empty and nested logic branches do not participate in filtering");
        helper.succeed();
    }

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
        var rows = parseTag(menu.page()).getListOrEmpty("rows");
        require(rows.size() == 5 && rows.getCompoundOrEmpty(3).getIntOr("guides", 0) == 2 && rows.getCompoundOrEmpty(4).getIntOr("guides", 0) == 0,
                "continued line for sibling of parent, elbow for final sibling");
        menu.smart(Edit.page(menu.smartRevision, 0, 0, "", false, "paper", 2));
        require(parseTag(menu.page()).getListOrEmpty("rows").getCompoundOrEmpty(3).getIntOr("guides", 0) == 0, "search hides unmatched guides");
        menu.smart(Edit.page(menu.smartRevision, 0, 0, "", true, "", 3));
        rows = parseTag(menu.page()).getListOrEmpty("rows");
        require(rows.getCompoundOrEmpty(2).getIntOr("index", 0) == 4 && rows.getCompoundOrEmpty(2).getIntOr("guides", 0) == 2,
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
        require(!menu.invalid() && doc.getIntOr("version", 0)==2 && doc.getStringOr("fuzzy", "").equals("IGNORE_ALL"),
                "first successful edit upgrades legacy filter");
        for (var data : List.of(old,doc)) {
            var test = SmartFilterItem.compile(data,reg).matcher();
            require(!test.test(AEItemKey.of(Items.IRON_SWORD)) && !test.test(AEItemKey.of(Items.BONE))
                    && test.test(AEItemKey.of(Items.IRON_INGOT)) && test.test(AEItemKey.of(Items.STONE_SWORD)),
                    "legacy NOT((iron AND sword) OR bone)");
        }
        var bad = doc.copy();
        bad.getListOrEmpty("rules").getCompoundOrEmpty(3).putString("field","INVALID");
        require(SmartFilterItem.compile(bad,reg)==Rules.INVALID,"invalid child cannot be inverted");
        bad = doc.copy();
        bad.getListOrEmpty("rules").getCompoundOrEmpty(5).putByte("depth",(byte)1);
        require(SmartFilterItem.compile(bad,reg)==Rules.INVALID,"multiple roots rejected");
        bad = doc.copy();
        bad.getListOrEmpty("rules").getCompoundOrEmpty(1).putByte("depth",(byte)4);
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

    private static ItemStack roundTrip(net.minecraft.core.HolderLookup.Provider registries, ItemStack stack) {
        var ops = registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        return ItemStack.CODEC.parse(ops, ItemStack.CODEC.encodeStart(ops, stack).getOrThrow()).getOrThrow();
    }

    private static net.minecraft.nbt.CompoundTag parseTag(String s) {
        try { return net.minecraft.nbt.TagParser.parseCompoundFully(s); }
        catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { throw new AssertionError(s, e); }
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

    public static void wirelessOfflineSupply(GameTestHelper h) {
        var player = player(h.getLevel(), "SupplyOffline");
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        var menu = wirelessSupply(player, terminal);
        require(menu.supplyAccess() == null && !parseTag(menu.supplyState).getBooleanOr("online", false), "unbound editor");
        player.getInventory().setItem(9, new ItemStack(Items.ARROW, 8));
        menu.supply(new PersonalSupply.Edit("item", 9, 16, 32, 64, 21, 0, 0));
        require(parseTag(menu.supplyState).getIntOr("size", 0) == 0, "edit page cannot create a rule");
        menu.supplyPage(PersonalSupply.NEW_RULE_PAGE);
        menu.supply(new PersonalSupply.Edit("item", 9, 16, 32, 64, 21, PersonalSupply.NEW_RULE_PAGE, 0));
        require(!parseTag(menu.supplyState).contains("rule"), "new page must not load an existing row");
        menu.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 1));
        menu.supplyPage(0);
        menu.supply(new PersonalSupply.Edit("lock", 12, 0, 0, 0, 0, 0, 1));
        for (long mask : new long[]{0, 1L << 41, Long.MIN_VALUE, -1L}) {
            menu.supply(new PersonalSupply.Edit("update", -1, 1, 2, 3, 17, 0, 1, mask, ""));
        }
        require(parseTag(menu.supplyState).getIntOr("revision", 0) == 1, "retired lock and invalid slot masks must be rejected");
        menu.supply(new PersonalSupply.Edit("update", -1, 16, 32, 64, 21, 0, 1, 1L << 9, ""));
        var state = parseTag(menu.supplyState);
        require(state.getIntOr("size", 0) == 1 && !state.contains("locks") && state.getIntOr("count", 0) == 8
                        && state.getCompoundOrEmpty("rule").getLongOr("mask", 0L) == 512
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
        require(parseTag(menu.supplyState).getIntOr("target", 0) == 21, "offline XP thresholds");
        var filter = new ItemStack(ModItems.SMART_FILTER.get());
        filter.set(ModDataComponents.SMART_FILTER, net.minecraft.world.item.component.CustomData.of(
                parseTag("{version:2,rules:[{kind:or,depth:1b},{kind:id,depth:2b,field:'minecraft:stone'},{kind:id,depth:2b,field:'minecraft:dirt'}]}")));
        menu.supplyPage(PersonalSupply.NEW_RULE_PAGE);
        menu.setCarried(filter);
        menu.supply(new PersonalSupply.Edit("item", -1, 0, 0, 0, 18, PersonalSupply.NEW_RULE_PAGE, 5));
        menu.supplyPage(1);
        require(parseTag(menu.supplyState).getBooleanOr("filter", false) && menu.getCarried() == filter, "offline cursor filter");
        menu.setCarried(ItemStack.EMPTY);
        menu.supplyPage(-1);
        menu.setWorkPage(TianshuWorkPage.EXPERIENCE);
        menu.supply(new PersonalSupply.Edit("allIn", -1, 0, 0, 0, 0, -1, 6));
        require(menu.supplyState.isEmpty() && player.experienceLevel == 100, "offline XP transfer blocked");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        player.getInventory().clearContent();
        var saved = roundTrip(player.registryAccess(), terminal);
        require(saved.has(ModDataComponents.SUPPLY_RULES), "wireless rule component persisted");
        var savedFilter = saved.get(ModDataComponents.SUPPLY_RULES).copyTag().getListOrEmpty("items").getCompoundOrEmpty(1).getCompoundOrEmpty("key");
        require(AEItemKey.of(filter).equals(com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.readKey(player.registryAccess(), savedFilter)),
                "offline filter tree persisted intact");
        var other = player(h.getLevel(), "SupplyOther");
        saved.set(AEComponents.WIRELESS_LINK_TARGET, net.minecraft.core.GlobalPos.of(other.level().dimension(), h.absolutePos(BlockPos.ZERO)));
        var reopened = wirelessSupply(other, saved);
        state = parseTag(reopened.supplyState);
        require(!state.getBooleanOr("active", false) && !state.getBooleanOr("online", false) && state.getIntOr("target", 0) == 21
                        && state.getIntOr("revision", 0) == 0 && state.getCompoundOrEmpty("rule").getLongOr("mask", 0L) == 512 && state.getIntOr("size", 0) == 2
                        && state.getCompoundOrEmpty("rule").getIntOr("target", 0) == 24 && state.getCompoundOrEmpty("rule").getIntOr("flags", 0) == 1,
                "settings survive reload, binding and handoff, grant stays personal " + state);
        reopened.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 0));
        require(parseTag(reopened.supplyState).getIntOr("size", 0) == 1 && parseTag(reopened.supplyState).getBooleanOr("filter", false), "delete offline");
        var replacement = saved.copy();
        other.getInventory().setItem(0, replacement);
        reopened.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 1));
        require(ItemStack.matches(saved, replacement), "replaced stack rejects stale menu");
        reopened.removed(other);
        other.containerMenu = other.inventoryMenu;
        passed("unbound and offline wireless supply, stale edits, disabled transfers, persisted rules, handoff");
        h.succeed();
    }

    public static void wirelessSupplyMigratesSettingsOnly(GameTestHelper h) {
        var player = player(h.getLevel(), "SupplyLegacy");
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        var id = UUID.randomUUID();
        var target = net.minecraft.core.GlobalPos.of(player.level().dimension(), h.absolutePos(BlockPos.ZERO));
        terminal.set(ModDataComponents.SUPPLY_ID, id);
        terminal.set(AEComponents.WIRELESS_LINK_TARGET, target);
        var root = new CompoundTag();
        var legacy = parseTag("{flags:1,low:10,target:15,high:20,revision:7,locks:516L,mb:9L,pendingCount:3,items:[{low:4,target:8,high:12,flags:25,status:done,last:3}]}");
        var item = legacy.getListOrEmpty("items").getCompoundOrEmpty(0);
        item.put("key", com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(player.registryAccess(), AEItemKey.of(Items.TORCH)));
        item.store("uuid", net.minecraft.core.UUIDUtil.CODEC, UUID.randomUUID());
        legacy.put("pending", com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(player.registryAccess(), AEItemKey.of(Items.ARROW)));
        root.put(id + "/" + target, legacy);
        player.getPersistentData().put("ae2lt:supply", root);
        var menu = wirelessSupply(player, terminal);
        var migrated = terminal.get(ModDataComponents.SUPPLY_RULES).copyTag();
        var state = parseTag(menu.supplyState);
        require(state.getStringOr("name", "").equals("minecraft:torch") && state.getCompoundOrEmpty("rule").getIntOr("last", 0) == 3
                        && state.getIntOr("target", 0) == 15 && !migrated.contains("locks")
                        && state.getCompoundOrEmpty("rule").getLongOr("mask", 0L) == ((1L << 36) - 1 - 516), "existing settings migrated " + state);
        require(!migrated.contains("mb") && !migrated.contains("pending") && !migrated.contains("pendingCount")
                        && !migrated.getListOrEmpty("items").getCompoundOrEmpty(0).contains("uuid")
                        && !migrated.getListOrEmpty("items").getCompoundOrEmpty(0).contains("status")
                        && legacy.getLongOr("mb", 0L) == 9 && legacy.getIntOr("pendingCount", 0) == 3 && legacy.contains("pending"),
                "only configuration travels with the terminal");
        menu.supply(new PersonalSupply.Edit("drop", -1, 0, 0, 0, 0, 0, 7));
        menu.supplyPage(0);
        require(parseTag(menu.supplyState).getIntOr("size", 0) == 0, "no re-import after deletion");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        passed("offline migration preserves personal pending items and XP");
        h.succeed();
    }

    public static void wirelessMigrateFullSupplyList(GameTestHelper helper) {
        var player = player(helper.getLevel(), "SupplyFull");
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        var old = parseTag("{locks:512L,bulk:{version:2,rules:[{kind:or,depth:1b},{kind:id,depth:2b,field:'minecraft:stone'}]}}");
        var rows = new net.minecraft.nbt.ListTag();
        for (int index = 0; index < PersonalSupply.MAX_RULES; index++) {
            var row = parseTag("{low:4,target:8,high:12,flags:17}");
            row.put("key", com.moakiee.ae2lt.recipe.compat.LegacyAeStackTags.writeKey(player.registryAccess(), AEItemKey.of(Items.TORCH)));
            rows.add(row);
        }
        old.put("items", rows);
        terminal.set(ModDataComponents.SUPPLY_RULES, net.minecraft.world.item.component.CustomData.of(old));
        var menu = wirelessSupply(player, terminal);
        menu.supplyPage(PersonalSupply.MAX_RULES);
        var state = parseTag(menu.supplyState);
        require(state.getIntOr("size", 0) == PersonalSupply.MAX_RULES + 1 && state.getBooleanOr("filter", false)
                && state.getCompoundOrEmpty("rule").getIntOr("flags", 0) == 18
                && state.getCompoundOrEmpty("rule").getLongOr("mask", 0L) == ((1L << 36) - 1024), "legacy bulk moved after full list");
        var saved = terminal.get(ModDataComponents.SUPPLY_RULES).copyTag();
        require(!saved.contains("locks") && !saved.contains("bulk"), "no global lock or separate bulk state survives");
        menu.removed(player);
        player.containerMenu = player.inventoryMenu;
        helper.succeed();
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
        @Override public InternalInventory getSubInventory(Identifier id) { return grid; }
        @Override public IGridNode getActionableNode() { return null; }
        @Override public MEStorage getInventory() { return () -> Component.literal("empty test storage"); }
        @Override public ILinkStatus getLinkStatus() { return ILinkStatus.ofConnected(); }
        @Override public IConfigManager getConfigManager() { return config; }
        @Override public void returnToMainMenu(Player player, ISubMenu menu) {}
        @Override public ItemStack getMainMenuIcon() { return new ItemStack(Items.CRAFTING_TABLE); }
        @Override public double extractAEPower(double amount, Actionable mode, PowerMultiplier multiplier) { return amount; }
    }
}
