package com.moakiee.ae2lt.debug;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.SlotSemantics;
import com.moakiee.ae2lt.blockentity.TianshuPatternStorageBlockEntity;
import com.moakiee.ae2lt.item.ClosedLoopPatternItem;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.menu.TianshuPatternStorageMenu;
import com.moakiee.ae2lt.overload.runtime.pattern.SourcePatternSnapshot;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt_pattern_storage")
@PrefixGameTestTemplate(false)
public final class TianshuPatternStorageGameTests {
    @GameTest(template = "workstation_test")
    public static void warehouseMenuTransfersAndPersistsPatterns(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.CLOSED_LOOP_PATTERN_STORAGE.get());
        var warehouse = (TianshuPatternStorageBlockEntity) helper.getBlockEntity(pos);
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PatternStorageQA"));
        player.setPos(warehouse.getBlockPos().getCenter());
        var menu = new TianshuPatternStorageMenu(1, player.getInventory(), warehouse);
        player.containerMenu = menu;
        try {
            assertTransfers(helper, warehouse, menu, player);
        } finally {
            player.containerMenu = player.inventoryMenu;
        }
        helper.succeed();
    }

    private static void assertTransfers(GameTestHelper helper, TianshuPatternStorageBlockEntity warehouse,
            TianshuPatternStorageMenu menu, ServerPlayer player) {
        var seed = new GenericStack(AEItemKey.of(Items.DIAMOND), 1);
        var input = new GenericStack(AEItemKey.of(Items.REDSTONE), 1);
        var output = new GenericStack(AEItemKey.of(Items.PAPER), 1);
        var member = PatternDetailsHelper.encodeProcessingPattern(
                new GenericStack[]{seed, input}, new GenericStack[]{seed, output});
        var payload = new ClosedLoopPatternPayload(List.of(new ClosedLoopMemberPattern(
                SourcePatternSnapshot.fromItemStack(member), 1)),
                List.of(seed), List.of(input), List.of(output), 1, 1, true);
        var pattern = ((ClosedLoopPatternItem) ModItems.CLOSED_LOOP_PATTERN.get())
                .createStack(payload, helper.getLevel().registryAccess());
        var hotbar = menu.getSlots(SlotSemantics.PLAYER_HOTBAR).get(0);
        player.getInventory().setItem(hotbar.getContainerSlot(), new ItemStack(Items.COBBLESTONE, 4));
        helper.assertTrue(menu.quickMoveStack(player, hotbar.index).isEmpty()
                && hotbar.getItem().getCount() == 4 && warehouse.patterns().isEmpty(),
                "invalid items stay in the player inventory");

        player.getInventory().setItem(hotbar.getContainerSlot(), pattern.copy());
        menu.quickMoveStack(player, hotbar.index);
        var inventory = warehouse.getTerminalPatternInventory();
        helper.assertTrue(warehouse.patterns().size() == 1 && !hotbar.hasItem()
                && ItemStack.matches(pattern, inventory.getStackInSlot(0)),
                "shift insertion transfers one pattern into the shared warehouse");
        menu.quickMoveStack(player, 0);
        helper.assertTrue(warehouse.patterns().isEmpty() && player.getInventory().countItem(pattern.getItem()) == 1,
                "shift extraction returns one pattern without duplication");

        player.getInventory().clearContent();
        inventory.insertItem(5, pattern.copy(), false);
        menu.clicked(5, 0, ClickType.PICKUP, player);
        menu.clicked(7, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty() && inventory.getStackInSlot(5).isEmpty()
                && ItemStack.matches(pattern, inventory.getStackInSlot(7)), "moving a pattern preserves its payload");
        var restored = new TianshuPatternStorageBlockEntity(warehouse.getBlockPos(), warehouse.getBlockState());
        restored.setLevel(helper.getLevel());
        restored.load(warehouse.saveWithoutMetadata());
        helper.assertTrue(restored.patterns().size() == 1
                && ItemStack.matches(pattern, restored.getTerminalPatternInventory().getStackInSlot(0)),
                "saved warehouse retains the edited pattern");

        player.setPos(player.position().add(0, 9, 0));
        helper.assertTrue(!menu.stillValid(player) && menu.quickMoveStack(player, 7).isEmpty()
                && inventory.getStackInSlot(7).getCount() == 1,
                "a distant player cannot extract from a stale menu");
    }
}
