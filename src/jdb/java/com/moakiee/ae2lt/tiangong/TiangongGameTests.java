package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class TiangongGameTests {
    @GameTest(template = "empty")
    public static void mining(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TiangongQA"));
        var tool = ModItems.TIANGONG.toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        helper.assertTrue(!EnchantmentHelper.canStoreEnchantments(tool), "direct enchantment");
        var pos = helper.absolutePos(BlockPos.ZERO);
        int[][] cases = {{2, 0, 3, 6, 100}, {2, 4, 7, 10, 104}, {0, 5, 5, 5, 5}};
        for (int[] row : cases) {
            tool.set(ModDataComponents.TIANGONG, new ToolSettings(Form.AUTO, ToolSettings.MINING,
                    List.of(), row[0], row[1], List.of()));
            int i = 2;
            for (Block block : List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.OBSIDIAN)) {
                float progress = block.defaultBlockState().getDestroyProgress(player, level, pos);
                helper.assertTrue(Math.abs(progress * row[i++] - 1) < .0001, "progress " + block + " " + progress);
            }
        }
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.SHOVEL));
        helper.assertTrue(!tool.isCorrectToolForDrops(Blocks.STONE.defaultBlockState()), "fixed shovel");
        for (Form first : List.of(Form.SHEARS, Form.HOE)) {
            var order = first == Form.SHEARS ? List.of(first, Form.HOE) : List.of(first, Form.SHEARS);
            tool.set(ModDataComponents.TIANGONG, new ToolSettings(Form.AUTO, order, List.of(), 2, 0, List.of()));
            var loot = Block.getDrops(Blocks.OAK_LEAVES.defaultBlockState(), level, pos, null, player, tool);
            helper.assertTrue(loot.stream().anyMatch(s -> s.is(Items.OAK_LEAVES)) == (first == Form.SHEARS), "loot " + first);
        }
        helper.succeed();
    }
}
