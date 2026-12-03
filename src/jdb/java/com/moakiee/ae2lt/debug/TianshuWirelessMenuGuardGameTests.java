package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.AEBaseMenu;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessSettings;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWTMenuHost;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuWirelessCraftingTermMenuHost;
import com.moakiee.ae2lt.menu.TianshuWirelessMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import de.mari_023.ae2wtlib.AE2wtlib;
import de.mari_023.ae2wtlib.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Real portable menus on a powered AE2 network; no service mocks or manual CPU ticks. */
@GameTestHolder("ae2lt_wireless_guard")
@PrefixGameTestTemplate(false)
public final class TianshuWirelessMenuGuardGameTests {
    private static final String TEMPLATE = "workstation_test";

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void validMenusKeepTheirNetworkAndSettings(GameTestHelper helper) {
        network(helper, context -> {
            var pattern = context.pattern(false);
            require(pattern.menu.stillValid(context.player), "pattern menu must start with a valid session");
            require(pattern.menu.getNetworkNode() == pattern.host.getActionableNode(), "pattern node must be its host node");
            require(TianshuWirelessMenu.acceptPacket(context.player), "valid pattern packets must remain accepted");
            pattern.menu.setWirelessPage(WirelessPage.SETTINGS);
            pattern.menu.setWirelessSettings(settings(true));
            require(pattern.stack.getOrCreateTag().getBoolean("pick_block"), "valid pattern settings must still write");
            context.close();
            var crafting = context.crafting(false);
            require(crafting.menu.stillValid(context.player), "crafting menu must start with a valid session");
            require(crafting.menu.getNetworkNode() == crafting.host.getActionableNode(), "crafting node must be its host node");
            crafting.menu.setWirelessPage(WirelessPage.SETTINGS);
            crafting.menu.setWirelessSettings(settings(true));
            require(crafting.stack.getOrCreateTag().getBoolean("pick_block"), "valid crafting settings must still write");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void removedPatternTerminalRejectsLateSettings(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.pattern(false);
            opened.menu.setWirelessPage(WirelessPage.SETTINGS);
            var original = opened.stack.copy();
            var replacement = context.terminal(false, false);
            replacement.getOrCreateTag().putString("guard_owner", "replacement");
            var expectedReplacement = replacement.copy();
            context.player.getInventory().setItem(0, replacement);
            require(!opened.menu.stillValid(context.player), "replaced terminal must invalidate the menu immediately");
            opened.menu.setWirelessSettings(settings(true));
            require(ItemStack.matches(opened.stack, original), "late settings must not mutate the detached terminal");
            opened.menu.broadcastChanges();
            require(!opened.menu.isValidMenu(), "broadcast must also invalidate the old menu");
            require(!TianshuWirelessMenu.acceptPacket(context.player), "late AE2 packet must be rejected");
            require(context.player.containerMenu == context.player.inventoryMenu, "invalid packet must close the old container");
            require(context.player.getInventory().getItem(0) == replacement
                    && ItemStack.matches(replacement, expectedReplacement), "closing cannot overwrite a newly inserted terminal");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void removedCraftingTerminalRejectsLateSlotAndSettings(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.crafting(false);
            var input = opened.menu.getSlots(SlotSemantics.CRAFTING_GRID).get(0);
            input.set(new ItemStack(Items.OAK_LOG, 3));
            opened.menu.setWirelessPage(WirelessPage.SETTINGS);
            context.player.getInventory().setItem(0, ItemStack.EMPTY);
            require(!opened.menu.stillValid(context.player), "removed crafting terminal must invalidate immediately");
            opened.menu.setWirelessSettings(settings(true));
            opened.menu.setWirelessPage(WirelessPage.MAIN);
            opened.menu.clicked(input.index, 0, ClickType.PICKUP, context.player);
            require(input.getItem().getCount() == 3 && opened.menu.getCarried().isEmpty(), "late slot click cannot extract from detached inputs");
            require(!opened.stack.getOrCreateTag().getBoolean("pick_block"), "late crafting settings must be rejected");
            require(!TianshuWirelessMenu.acceptPacket(context.player), "late crafting packet must close the invalid menu");
            require(context.player.getInventory().getItem(0).isEmpty(), "closing cannot resurrect a removed terminal");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void switchedPatternModuleRejectsTheOldMenu(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.pattern(true);
            opened.menu.setWirelessPage(WirelessPage.SETTINGS);
            opened.stack.getOrCreateTag().putString("currentTerminal", "crafting");
            require(!opened.menu.stillValid(context.player), "WUT module switch must invalidate the old pattern session");
            opened.menu.setWirelessSettings(settings(true));
            require(!opened.stack.getOrCreateTag().getBoolean("pick_block"), "old pattern menu cannot change another module's settings");
            require(!TianshuWirelessMenu.acceptPacket(context.player), "old WUT pattern packet must close the menu");
            require(WUTHandler.getCurrentTerminal(opened.stack).equals("crafting"), "close must preserve the newly selected module");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void switchedCraftingModuleRejectsTheOldMenu(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.crafting(true);
            opened.menu.setWirelessPage(WirelessPage.SETTINGS);
            opened.stack.getOrCreateTag().putString("currentTerminal", "crafting");
            require(!opened.menu.stillValid(context.player), "WUT module switch must invalidate the old Tianshu crafting session");
            opened.menu.setWirelessSettings(settings(true));
            require(!opened.stack.getOrCreateTag().getBoolean("pick_block"), "old crafting menu cannot write new module settings");
            require(!TianshuWirelessMenu.acceptPacket(context.player), "old WUT crafting packet must close the menu");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void hiddenPhysicalSlotCannotJoinDoubleClick(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.pattern(false);
            var hidden = singularity(opened.menu);
            var item = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            require(item.getMaxStackSize() > 4, "the bulk test needs a stackable physical item");
            hidden.set(item.copyWithCount(3));
            opened.menu.setCarried(item.copy());
            var origin = opened.menu.getSlots(SlotSemantics.PLAYER_INVENTORY).get(0);
            require(!origin.hasItem(), "double-click starts from an empty visible player slot");
            opened.menu.setWirelessPage(WirelessPage.SETTINGS);
            opened.menu.clicked(origin.index, 0, ClickType.PICKUP_ALL, context.player);
            require(hidden.getItem().getCount() == 3 && opened.menu.getCarried().getCount() == 1,
                    "settings-page double-click must leave hidden inventory unchanged");
            // Positive control: the same original vanilla bulk action must work on the main page.
            opened.menu.setWirelessPage(WirelessPage.MAIN);
            opened.menu.clicked(origin.index, 0, ClickType.PICKUP_ALL, context.player);
            require(!hidden.hasItem() && opened.menu.getCarried().getCount() == 4,
                    "main-page double-click still collects the accessible physical slot exactly once");
            opened.menu.setCarried(ItemStack.EMPTY);
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void pageChangeDiscardsPendingDragParticipants(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.pattern(false);
            var hidden = singularity(opened.menu);
            var visible = opened.menu.getSlots(SlotSemantics.PLAYER_INVENTORY).get(0);
            var end = opened.menu.getSlots(SlotSemantics.PLAYER_INVENTORY).get(1);
            opened.menu.setCarried(AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack(8));
            drag(opened.menu, context.player, hidden, visible, false);
            opened.menu.setWirelessPage(WirelessPage.SETTINGS);
            opened.menu.clicked(end.index, 2, ClickType.QUICK_CRAFT, context.player);
            require(!hidden.hasItem() && !visible.hasItem() && opened.menu.getCarried().getCount() == 8,
                    "cross-page drag must not use any participant retained from the main page");
            opened.menu.setWirelessPage(WirelessPage.MAIN);
            drag(opened.menu, context.player, visible, end, true);
            require(visible.getItem().getCount() == 4 && end.getItem().getCount() == 4 && opened.menu.getCarried().isEmpty(),
                    "a new drag within the main page must distribute all eight items without duplication");
        });
    }

    @GameTest(template = TEMPLATE, timeoutTicks = 100)
    public static void staleSessionCannotAuthorizeBulkParticipants(GameTestHelper helper) {
        network(helper, context -> {
            var opened = context.pattern(false);
            var slot = singularity(opened.menu);
            var item = AEItems.QUANTUM_ENTANGLED_SINGULARITY.stack();
            require(opened.menu.canDragTo(slot) && opened.menu.canTakeItemForPickAll(item, slot),
                    "valid main-page participants must remain usable");
            context.player.getInventory().setItem(0, ItemStack.EMPTY);
            require(!opened.menu.canDragTo(slot) && !opened.menu.canTakeItemForPickAll(item, slot),
                    "removed terminal cannot authorize either bulk-operation path");
        });
    }

    private static void drag(AEBaseMenu menu, ServerPlayer player, Slot first, Slot second, boolean finish) {
        menu.clicked(-999, 0, ClickType.QUICK_CRAFT, player);
        menu.clicked(first.index, 1, ClickType.QUICK_CRAFT, player);
        menu.clicked(second.index, 1, ClickType.QUICK_CRAFT, player);
        if (finish) menu.clicked(-999, 2, ClickType.QUICK_CRAFT, player);
    }
    private static Slot singularity(TianshuWirelessPatternEncodingTermMenu menu) {
        return menu.getSlots(AE2wtlibSlotSemantics.SINGULARITY).get(0);
    }
    private static WirelessSettings settings(boolean enabled) {
        return new WirelessSettings(enabled, enabled, enabled, false, false);
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new net.minecraft.gametest.framework.GameTestAssertException(message);
    }
    private static void network(GameTestHelper helper, Consumer<Context> test) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "MenuGuard"));
        player.getInventory().clearContent();
        player.setGameMode(GameType.SURVIVAL);
        var cable = new BlockPos(3, 3, 3);
        PartHelper.setPart(helper.getLevel(), helper.absolutePos(cable), null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        helper.setBlock(cable.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(cable.west(), AEBlocks.DRIVE.block());
        helper.setBlock(cable.north(), AEBlocks.WIRELESS_ACCESS_POINT.block());
        var drive = (DriveBlockEntity) helper.getBlockEntity(cable.west());
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var access = helper.absolutePos(cable.north());
        player.setPos(access.getX() + 0.5, access.getY() + 1, access.getZ() + 0.5);
        helper.runAtTickTime(40, () -> {
            var grid = drive.getMainNode().getGrid();
            require(grid != null && grid.getEnergyService().isNetworkPowered(), "real AE network must be powered");
            require(((WirelessAccessPointBlockEntity) helper.getLevel().getBlockEntity(access)).getGrid() == grid,
                    "wireless access point must be in the same real grid");
            var context = new Context(player, access);
            try {
                test.accept(context);
            } finally {
                context.close();
            }
            helper.succeed();
        });
    }
    private record Pattern(ItemStack stack, TianshuWTMenuHost host, TianshuWirelessPatternEncodingTermMenu menu) {}
    private record Crafting(ItemStack stack, TianshuWirelessCraftingTermMenuHost host, TianshuEnhancedWirelessCraftingMenu menu) {}
    private record Context(ServerPlayer player, BlockPos access) {
        ItemStack terminal(boolean crafting, boolean universal) {
            var stack = new ItemStack(universal ? AE2wtlib.UNIVERSAL_TERMINAL
                    : crafting ? ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get()
                    : ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get());
            if (universal) {
                var module = crafting ? Ae2wtlibIntegration.TIANSHU_CRAFTING_NAME : Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME;
                stack.getOrCreateTag().putBoolean(module, true);
                stack.getOrCreateTag().putBoolean("crafting", true);
                stack.getOrCreateTag().putString("currentTerminal", module);
            }
            stack.getOrCreateTag().putDouble("internalCurrentPower", 1_000_000);
            WirelessTerminalItem.LINKABLE_HANDLER.link(stack, GlobalPos.of(player.level().dimension(), access));
            return stack;
        }
        Pattern pattern(boolean universal) {
            var stack = terminal(false, universal);
            player.getInventory().setItem(0, stack);
            var host = new TianshuWTMenuHost(player, 0, stack, (p, m) -> {});
            var menu = new TianshuWirelessPatternEncodingTermMenu(23, player.getInventory(), host);
            player.containerMenu = menu;
            require(host.stillValid() && menu.stillValid(player), "pattern fixture must open a live bound session");
            return new Pattern(stack, host, menu);
        }
        Crafting crafting(boolean universal) {
            var stack = terminal(true, universal);
            player.getInventory().setItem(0, stack);
            var host = new TianshuWirelessCraftingTermMenuHost(player, 0, stack, (p, m) -> {});
            var menu = new TianshuEnhancedWirelessCraftingMenu(24, player.getInventory(), host);
            player.containerMenu = menu;
            require(host.stillValid() && menu.stillValid(player), "crafting fixture must open a live bound session");
            return new Crafting(stack, host, menu);
        }
        void close() {
            if (player.containerMenu != player.inventoryMenu) player.closeContainer();
        }
    }
}
