package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.UUID;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import dev.shadowsoffire.apotheosis.affix.reforging.ReforgingMenu;
import dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingMenu;
import dev.shadowsoffire.apotheosis.socket.WithdrawalRecipe;
import java.util.Map;

import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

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
            helper.assertTrue(!tool.has(Apoth.Components.SOCKETED_GEMS) && !tool.has(Apoth.Components.AFFIXES), "no extractable bonus");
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

        var session = new PhaseSession(player, null, false);
        var bank = new PhaseStorage().own(player);
        session.context = new PhaseActions(player, player.getUUID(), bank);
        bank.deposit(gem.copy());
        bank.deposit(gem.copy());
        player.getInventory().add(new ItemStack(Apoth.Items.GEM_DUST.value(), 5));
        player.getInventory().add(Apoth.Items.ARCANE_SANDS.value().getDefaultInstance());
        var original = bank.originals.getFirst();
        helper.assertTrue(!MythicIntegration.improve(session, original) && bank.originals.size() == 2, "preview");
        helper.assertTrue(MythicIntegration.improve(session, original) && bank.originals.size() == 1
                && bank.originals.getFirst().get(Apoth.Components.PURITY) == Purity.NORMAL
                && player.getInventory().isEmpty(), "upgrade cost and output");
    }
}
