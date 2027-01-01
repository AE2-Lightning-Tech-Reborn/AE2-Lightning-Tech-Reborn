package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import com.mojang.serialization.JsonOps;

import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class HandheldSetupGameTests {
    private static PhaseActions hold(ServerPlayer player, ItemStack stack) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        PhaseRuntime.refresh(player);
        return new PhaseActions(player, player.getUUID(), PhaseStorage.get(player).own(player));
    }

    @GameTest(template = "empty")
    public static void distinctToolsKeepTheirOwnSetupAndRestorePoint(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        for (boolean linked : List.of(false, true)) {
            var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ToolsQA"));
            var first = TiangongGameTests.equippedWithCore(Gear.TOOL);
            var second = TiangongGameTests.equippedWithCore(Gear.TOOL);
            if (linked) {
                first.set(ModDataComponents.PHASE_OWNER, player.getUUID());
                second.set(ModDataComponents.PHASE_OWNER, player.getUUID());
            }
            var context = hold(player, first);
            var mining = ToolSettings.DEFAULT.withForm(Form.PICK).withTime(0.325, 13)
                    .withMelee(new MeleeSettings(false, 11, true, 23));
            var custom = HandheldModules.magnet(Setup.DEFAULT.tool(mining), false, RailgunSettings.MagnetMode.INVENTORY);
            helper.assertTrue(context.edit(Map.of(Gear.TOOL, custom)), "set first tool");
            PhaseRuntime.refresh(player);
            var raid = Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.SWORD));
            var preset = new PhaseProfile.Preset("Raid", Gear.TOOL, Map.of(Gear.TOOL, raid));
            helper.assertTrue(context.profile.save(preset, -1, false) && context.apply(preset, false), "apply shared preset");
            PhaseRuntime.refresh(player);
            context = hold(player, second);
            helper.assertTrue(Form.of(second) == Form.AUTO && context.current(Gear.TOOL).equals(Setup.DEFAULT)
                    && context.selected(Gear.TOOL).isEmpty() && context.custom(Gear.TOOL).equals(Setup.DEFAULT), "new tool starts fresh");
            helper.assertTrue(context.form(Form.AXE), "second tool can be edited");
            PhaseRuntime.refresh(player);
            var restored = ItemStack.parse(registries, first.save(registries)).orElseThrow();
            context = hold(player, restored);
            helper.assertTrue(context.selected(Gear.TOOL).equals("Raid") && Form.of(restored) == Form.SWORD
                    && context.custom(Gear.TOOL).equals(custom), "restore point belongs to first item, not player");
            helper.assertTrue(context.apply("", context.equippedTargets(true), false), "return to first custom setup");
            PhaseRuntime.refresh(player);
            helper.assertTrue(TiangongItem.settings(restored).equals(mining) && context.current(Gear.TOOL).equals(custom),
                    "form, mining, melee and paused magnet retained after save/load");
            context = hold(player, second);
            helper.assertTrue(Form.of(second) == Form.AXE && context.current(Gear.TOOL).tool().b() == 0,
                    "restoring first tool does not change second");
            if (!linked) {
                var other = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "RecipientQA"));
                helper.assertTrue(hold(other, restored).current(Gear.TOOL).equals(custom), "setup follows a transferred item");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void gunSettingsAndMissingRequirementsDoNotBleed(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "GunsQA"));
        var first = TiangongGameTests.equippedWithCore(Gear.GUN);
        var second = TiangongGameTests.equippedWithCore(Gear.GUN);
        var context = hold(player, first);
        first.set(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT.withSound(false));
        PhaseRuntime.hubEdited(player, first);
        PhaseRuntime.refresh(player);
        helper.assertTrue(hold(player, second).current(Gear.GUN).gun().soundEnabled(), "second gun does not inherit hub edits");
        helper.assertTrue(!hold(player, first).current(Gear.GUN).gun().soundEnabled(), "recover first gun settings");
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        context = hold(player, tool);
        var target = Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.MACE));
        helper.assertTrue(context.apply("", Map.of(Gear.TOOL, target), true), "remember unavailable form");
        PhaseRuntime.refresh(player);
        helper.assertTrue(Form.of(tool) == Form.AUTO && context.current(Gear.TOOL).equals(target), "only effective form falls back");
        hold(player, TiangongGameTests.equippedWithCore(Gear.TOOL)).form(Form.SWORD);
        helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, ModItems.MODULE_MACE_FORM.toStack()), "add missing module");
        hold(player, tool);
        helper.assertTrue(Form.of(tool) == Form.MACE, "recover desired form from that item");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void legacySelectionsAreClaimedOnlyByTheMatchingItem(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "LegacyToolQA"));
        var bank = PhaseStorage.get(player).own(player);
        var old = TiangongGameTests.equippedWithCore(Gear.TOOL);
        var desired = HandheldModules.magnet(Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.PICK).withTime(0.029, 0)),
                false, RailgunSettings.MagnetMode.INVENTORY);
        old.set(ModDataComponents.TIANGONG, desired.tool().forMining(ToolSettings.BASE_A));
        old.set(ModDataComponents.RAILGUN_SETTINGS, desired.gun());
        var legacy = new PhaseProfile();
        legacy.edit(Map.of(Gear.TOOL, desired));
        var data = PhaseProfile.CODEC.encodeStart(JsonOps.INSTANCE, legacy).getOrThrow().getAsJsonObject();
        data.remove("pending_handhelds");
        bank.profiles.put(player.getUUID(), PhaseProfile.CODEC.parse(JsonOps.INSTANCE, data).getOrThrow());
        var duplicate = old.copy();
        var fresh = hold(player, TiangongGameTests.equippedWithCore(Gear.TOOL));
        helper.assertTrue(fresh.current(Gear.TOOL).equals(Setup.DEFAULT), "fresh tool does not import old settings");
        helper.assertTrue(fresh.form(Form.AXE), "edit new tool before loading old one");
        var saved = PhaseProfile.CODEC.encodeStart(JsonOps.INSTANCE, fresh.profile).getOrThrow();
        bank.profiles.put(player.getUUID(), PhaseProfile.CODEC.parse(JsonOps.INSTANCE, saved).getOrThrow());
        helper.assertTrue(hold(player, old).current(Gear.TOOL).equals(desired), "restore paused settings despite mining clamp");
        helper.assertTrue(hold(player, duplicate).current(Gear.TOOL).options().isEmpty(), "legacy state imported once");
        helper.succeed();
    }
}
