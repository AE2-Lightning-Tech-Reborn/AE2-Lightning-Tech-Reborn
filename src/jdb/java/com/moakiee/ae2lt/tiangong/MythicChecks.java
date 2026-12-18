package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingMenu;
import dev.shadowsoffire.apotheosis.affix.reforging.ReforgingMenu;
import dev.shadowsoffire.apotheosis.socket.WithdrawalRecipe;
import dev.shadowsoffire.apotheosis.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

final class MythicChecks {
    static void test(GameTestHelper helper) {
        var registry = helper.getLevel().registryAccess();
        var enchantments = registry.lookupOrThrow(Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(Enchantments.FORTUNE);
        var sharpness = enchantments.getOrThrow(Enchantments.SHARPNESS);
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(fortune, 3);
        levels.set(sharpness, 2);
        var tool = ModItems.TIANGONG.toStack();
        var gem = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:overworld/earth")).get().toStack(Purity.FLAWED);
        var stock = List.of(ModItems.MYTHIC_MODULE.toStack(), gem, gem.copy());
        var id = MythicIntegration.gemId(gem);
        var base = ToolSettings.DEFAULT.withEffects(List.of("minecraft:fortune", "minecraft:sharpness"));
        var setup = new PhaseProfile.Setup(base, Map.of(), Map.of("gem/0", id,
                "affix/apotheosis:breaker/attribute/destructive", "1"), PhaseProfile.Setup.DEFAULT.gun());
        for (var form : List.of(Form.PICK, Form.SWORD, Form.PICK)) {
            var result = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup.tool(base.withForm(form)), stock, levels.toImmutable());
            helper.assertTrue(result.missing().isEmpty(), "mythic resolver " + result.missing());
            PhaseResolver.publish(registry, Gear.TOOL, tool, result);
            helper.assertTrue(tool.getEnchantmentLevel(fortune) == (form == Form.PICK ? 4 : 0),
                    "fortune " + form + " " + tool.getEnchantmentLevel(fortune));
            helper.assertTrue(tool.getAllEnchantments(enchantments).getLevel(sharpness) == (form == Form.SWORD ? 3 : 0), "sharpness");
            helper.assertTrue(tool.has(Apoth.Components.SOCKETS) && tool.has(Apoth.Components.SOCKETED_GEMS)
                    && tool.has(Apoth.Components.RARITY) && tool.has(Apoth.Components.AFFIXES), "native component projection");
        }
        var duplicate = new PhaseProfile.Setup(base, Map.of(), Map.of("gem/0", id, "gem/1", id), setup.gun());
        var rejected = PhaseResolver.resolve(registry, Gear.TOOL, tool, duplicate, stock, levels.toImmutable());
        helper.assertTrue(!rejected.missing().isEmpty(), "reject duplicate unique gem");

        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GemQA"));
        var pos = helper.absolutePos(new BlockPos(1, 1, 1));
        level.setBlockAndUpdate(pos, Apoth.Blocks.REFORGING_TABLE.value().defaultBlockState());
        var reforge = new ReforgingMenu(1, player.getInventory(), pos);
        helper.assertTrue(!reforge.getSlot(0).mayPlace(tool) && reforge.getSlot(0).mayPlace(Items.DIAMOND_SWORD.getDefaultInstance()),
                "reforge guard");
        level.setBlockAndUpdate(pos, Apoth.Blocks.AUGMENTING_TABLE.value().defaultBlockState());
        var augment = new AugmentingMenu(2, player.getInventory(), pos);
        helper.assertTrue(!augment.getSlot(0).mayPlace(tool), "augment guard");
        var input = new SmithingRecipeInput(ItemStack.EMPTY, tool, Apoth.Items.SIGIL_OF_WITHDRAWAL.value().getDefaultInstance());
        helper.assertTrue(!new WithdrawalRecipe().matches(input, level), "withdrawal guard");

        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        level.setBlockAndUpdate(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get().defaultBlockState());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(pos);
        var session = new PhaseSession(player, station, false);
        var bank = new PhaseStorage().own(player);
        session.context = new PhaseActions(player, player.getUUID(), bank);
        bank.deposit(gem.copy());
        bank.deposit(gem.copy());
        bank.deposit(ModItems.MYTHIC_MODULE.toStack());
        session.context.profile.edit(Map.of(Gear.TOOL, setup));
        var menu = new PhaseRows(session);
        MythicIntegration.rows(session, menu);
        var rows = menu.rows;
        helper.assertTrue(rows.size() >= 3 && !rows.getFirst().buttons().isEmpty(), "gem and affix previews");
        int upgrade = rows.getFirst().buttons().getFirst().action();
        helper.assertTrue(rows.stream().anyMatch(row -> row.section().equals("affix")
                && row.buttons().stream().anyMatch(button -> button.label().equals("rank") && button.menu())),
                "affix ranks are menu entries");
        helper.assertTrue(!session.actions.get(upgrade).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && session.confirm.equals("strength"), "strength preview");
        player.getInventory().add(Apoth.Items.GODFORGED_PEARL.value().getDefaultInstance());
        helper.assertTrue(session.actions.get(upgrade).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && bank.originals.getLast().get(ModDataComponents.MYTHIC_LEVEL) == 1
                && player.getInventory().countItem(Apoth.Items.GODFORGED_PEARL.value()) == 0, "strength cost");
        bank.originals.removeLast();
        player.getInventory().add(new ItemStack(Apoth.Items.GEM_DUST.value(), 5));
        player.getInventory().add(Apoth.Items.ARCANE_SANDS.value().getDefaultInstance());
        var original = bank.originals.getFirst();
        helper.assertTrue(!MythicIntegration.improve(session, original) && bank.originals.size() == 2, "preview");
        helper.assertTrue(MythicIntegration.improve(session, original) && bank.originals.size() == 1
                && bank.originals.getFirst().get(Apoth.Components.PURITY) == Purity.NORMAL
                && player.getMainHandItem() == tool
                && player.getInventory().countItem(Apoth.Items.GEM_DUST.value()) == 0
                && player.getInventory().countItem(Apoth.Items.ARCANE_SANDS.value()) == 0, "upgrade cost and output");
    }
}
