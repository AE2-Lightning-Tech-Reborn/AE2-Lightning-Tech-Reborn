package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class TiangongGameTests {
    @GameTest(template = "empty")
    public static void switching(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseSwitch"));
        var stack = ModItems.TIANGONG.toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        stack.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        var bank = PhaseStorage.get(player).own(player);
        var ctx = new PhaseActions(player, player.getUUID(), bank);
        var a = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.SWORD));
        var b = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.HOE));
        ctx.edit(Map.of(Gear.TOOL, a));
        ctx.profile.save(new PhaseProfile.Preset("A", Gear.TOOL, Map.of(Gear.TOOL, a)), -1, true);
        ctx.edit(Map.of(Gear.TOOL, b));
        helper.assertTrue(ctx.apply("A", Map.of(Gear.TOOL, a), false) && ctx.profile.get(Gear.TOOL).equals(a), "apply A");
        helper.assertTrue(ctx.apply("", ctx.profile.custom, false) && ctx.profile.get(Gear.TOOL).equals(b), "restore custom");
        var missing = Map.of(Gear.TOOL, a, Gear.HEAD, PhaseProfile.Setup.DEFAULT);
        helper.assertTrue(!ctx.apply("B", missing, false) && ctx.profile.get(Gear.TOOL).equals(b), "atomic refusal");
        helper.assertTrue(ctx.apply("B", missing, true) && ctx.profile.get(Gear.TOOL).equals(a), "partial");
        helper.assertTrue(!ctx.form(Form.MACE), "module gate");
        var session = new PhaseSession(player, null, true);
        session.context = ctx;
        session.revision = bank.revision;
        var rows = new PhaseRows(session).build();
        helper.assertTrue(rows.size() == Form.values().length, "wheel without placeholders");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var msg = new PhasePackets.View(UUID.randomUUID(), true, false, stack.getHoverName(), rows, 1, 2, 3, "");
            PhasePackets.View.CODEC.encode(buf, msg);
            helper.assertTrue(PhasePackets.View.CODEC.decode(buf).rows().size() == rows.size(), "wire format");
        } finally {
            buf.release();
        }
        helper.assertTrue(session.valid(), "session");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
        helper.assertTrue(!session.valid(), "same-looking replacement");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void projection(GameTestHelper helper) {
        var registry = helper.getLevel().registryAccess();
        var helmet = ModItems.CELESTWEAVE_OCULUS.toStack();
        var night = ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.toStack();
        var plan = new PhaseProfile.Setup(ToolSettings.DEFAULT, Map.of(PhaseResolver.id(night), 1),
                Map.of(), PhaseProfile.Setup.DEFAULT.gun());
        var result = PhaseResolver.resolve(registry, Gear.HEAD, helmet, plan, List.of(night), ItemEnchantments.EMPTY);
        helper.assertTrue(result.missing().isEmpty(), "shared night vision");
        PhaseResolver.publish(registry, Gear.HEAD, helmet, result);
        var sub = CelestweaveArmorState.collectSubmodules(helmet, registry).getFirst();
        helper.assertTrue(CelestweaveArmorState.uninstallOneModule(helmet, registry, sub.id()).isEmpty(), "no extra module");
        PhaseRuntime.clear(helmet);
        helper.assertTrue(CelestweaveArmorState.collectSubmodules(helmet, registry).isEmpty(), "detach");
        var tool = ModItems.TIANGONG.toStack();
        var gun = plan.tool().withForm(Form.RAILGUN);
        var stock = List.of(ModItems.RAILGUN_FORM_MODULE.toStack());
        var target = PhaseProfile.Setup.DEFAULT.tool(gun);
        var unlocked = PhaseResolver.resolve(registry, Gear.TOOL, tool, target, stock, ItemEnchantments.EMPTY);
        PhaseResolver.publish(registry, Gear.TOOL, tool, unlocked);
        helper.assertTrue(RailgunModuleStorage.effective(tool).hasCore()
                && RailgunModuleStorage.INSTANCE.uninstallOne(tool, "core").isEmpty(), "gun core cannot be extracted");
        var missing = PhaseResolver.resolve(registry, Gear.TOOL, tool, target, List.of(), ItemEnchantments.EMPTY);
        helper.assertTrue(missing.actual().tool().form() == Form.AUTO && !missing.missing().isEmpty()
                && target.tool().form() == Form.RAILGUN, "lost form");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void storage(GameTestHelper helper) {
        var level = helper.getLevel();
        var first = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseA"));
        var second = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseB"));
        var store = new PhaseStorage();
        var bank = store.own(first);
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var fortune = registry.getOrThrow(Enchantments.FORTUNE);
        var efficiency = registry.getOrThrow(Enchantments.EFFICIENCY);
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        var spells = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        spells.set(fortune, 3);
        spells.set(efficiency, 5);
        book.set(DataComponents.STORED_ENCHANTMENTS, spells.toImmutable());
        book.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("A+B"));
        helper.assertTrue(bank.deposit(book) && book.isEmpty(), "deposit");
        var profile = bank.profile(first);
        var plan = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withEffects(List.of("minecraft:fortune")));
        profile.edit(Map.of(Gear.TOOL, plan));
        helper.assertTrue(profile.save(new PhaseProfile.Preset("A", Gear.TOOL, profile.current), -1, true), "save");
        profile.edit(Map.of(Gear.TOOL, PhaseProfile.Setup.DEFAULT));
        helper.assertTrue(bank.profile(second).presets.isEmpty(), "per-player presets");
        var copy = PhaseStorage.load(store.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).own(first);
        helper.assertTrue(copy.profile(first).presets.getFirst().targets().get(Gear.TOOL).equals(plan)
                && copy.profile(first).selected.isEmpty(), "reload");
        var tool = ModItems.TIANGONG.toStack();
        tool.set(ModDataComponents.PHASE_ENCHANTMENTS, PhaseEnchantments.resolve(Gear.TOOL, plan.tool(),
                PhaseEnchantments.books(copy.originals), ItemEnchantments.EMPTY));
        helper.assertTrue(tool.getEnchantmentLevel(fortune) == 3 && tool.getAllEnchantments(registry).getLevel(fortune) == 3
                && tool.getEnchantmentLevel(efficiency) == 0 && !EnchantmentHelper.hasAnyEnchantments(tool), "virtual levels");
        helper.assertTrue(copy.withdraw(first, 0) && !copy.withdraw(first, 0), "one withdrawal");
        var original = first.getInventory().getItem(0);
        helper.assertTrue(original.getHoverName().getString().equals("A+B")
                && spells.toImmutable().equals(original.get(DataComponents.STORED_ENCHANTMENTS)), "original restored");
        var armor = ModItems.CELESTWEAVE_CORE.toStack();
        armor.set(DataComponents.ENCHANTMENTS, spells.toImmutable());
        PhaseEnchantments.migrate(armor);
        PhaseEnchantments.migrate(armor);
        helper.assertTrue(!EnchantmentHelper.hasAnyEnchantments(armor) && armor.getEnchantmentLevel(fortune) == 3,
                "old armor migrated once");
        helper.succeed();
    }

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
