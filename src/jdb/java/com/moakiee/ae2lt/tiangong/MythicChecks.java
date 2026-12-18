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
                "reforge guard Tiangong");
        // Linked Celestweave armor and Railgun (even unlinked) must be protected from reforging, augmenting,
        // smithing, and salvaging recipes, while unlinked armor stays normal.
        var unlinkedHelm = ModItems.CELESTWEAVE_OCULUS.toStack();
        var linkedHelm = ModItems.CELESTWEAVE_OCULUS.toStack();
        linkedHelm.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        var unlinkedGun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        var linkedGun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        linkedGun.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        helper.assertTrue(reforge.getSlot(0).mayPlace(unlinkedHelm), "unlinked armor allowed in reforge");
        helper.assertTrue(!reforge.getSlot(0).mayPlace(linkedHelm), "linked armor blocked in reforge");
        helper.assertTrue(!reforge.getSlot(0).mayPlace(unlinkedGun), "unlinked railgun blocked in reforge");
        helper.assertTrue(!reforge.getSlot(0).mayPlace(linkedGun), "linked railgun blocked in reforge");
        level.setBlockAndUpdate(pos, Apoth.Blocks.AUGMENTING_TABLE.value().defaultBlockState());
        var augment = new AugmentingMenu(2, player.getInventory(), pos);
        helper.assertTrue(!augment.getSlot(0).mayPlace(tool), "augment guard Tiangong");
        helper.assertTrue(!augment.getSlot(0).mayPlace(linkedHelm), "augment guard linked armor");
        helper.assertTrue(!augment.getSlot(0).mayPlace(unlinkedGun), "augment guard unlinked railgun");
        helper.assertTrue(!augment.getSlot(0).mayPlace(linkedGun), "augment guard linked railgun");
        var input = new SmithingRecipeInput(ItemStack.EMPTY, tool, Apoth.Items.SIGIL_OF_WITHDRAWAL.value().getDefaultInstance());
        helper.assertTrue(!new WithdrawalRecipe().matches(input, level), "withdrawal guard Tiangong");
        var armorInput = new SmithingRecipeInput(ItemStack.EMPTY, linkedHelm, Apoth.Items.SIGIL_OF_WITHDRAWAL.value().getDefaultInstance());
        helper.assertTrue(!new WithdrawalRecipe().matches(armorInput, level), "withdrawal guard linked armor");
        var gunInput = new SmithingRecipeInput(ItemStack.EMPTY, unlinkedGun, Apoth.Items.SIGIL_OF_WITHDRAWAL.value().getDefaultInstance());
        helper.assertTrue(!new WithdrawalRecipe().matches(gunInput, level), "withdrawal guard railgun");
        var sockInput = new SmithingRecipeInput(ItemStack.EMPTY, linkedHelm, Apoth.Items.SIGIL_OF_SOCKETING.value().getDefaultInstance());
        helper.assertTrue(!new dev.shadowsoffire.apotheosis.socket.AddSocketsRecipe(
                net.minecraft.world.item.crafting.Ingredient.of(Apoth.Items.SIGIL_OF_SOCKETING.value()), 3)
                .matches(sockInput, level), "add sockets guard linked armor");
        var maliceInput = new SmithingRecipeInput(ItemStack.EMPTY, linkedHelm, Apoth.Items.SIGIL_OF_MALICE.value().getDefaultInstance());
        helper.assertTrue(!new dev.shadowsoffire.apotheosis.recipe.MaliceRecipe().matches(maliceInput, level),
                "malice guard linked armor");
        var salvage = new dev.shadowsoffire.apotheosis.affix.salvaging.SalvagingRecipe(
                net.minecraft.world.item.crafting.Ingredient.of(tool.getItem(), linkedHelm.getItem(), unlinkedGun.getItem()),
                List.of());
        helper.assertTrue(!salvage.matches(new net.minecraft.world.item.crafting.SingleRecipeInput(tool), level),
                "salvaging guard Tiangong");
        helper.assertTrue(!salvage.matches(new net.minecraft.world.item.crafting.SingleRecipeInput(linkedHelm), level),
                "salvaging guard linked armor");
        helper.assertTrue(!salvage.matches(new net.minecraft.world.item.crafting.SingleRecipeInput(unlinkedGun), level),
                "salvaging guard railgun");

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

        // Verify Tooltip includes mythic gem & affix summary when mythic plan is published.
        var pub = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup.tool(base.withForm(Form.PICK)), bank.originals, levels.toImmutable());
        PhaseResolver.publish(registry, Gear.TOOL, tool, pub);
        PhaseTooltip.publishSummary(tool, "GemQA", "", false);
        var tips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        tool.getItem().appendHoverText(tool, net.minecraft.world.item.Item.TooltipContext.of(level), tips, net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(tips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.mythic_header")),
                "Tiangong tooltip shows mythic gem/affix summary");

        var rows = new java.util.ArrayList<PhasePackets.Row>();
        MythicIntegration.rows(session, rows, new PhaseRows(session));
        helper.assertTrue(rows.size() >= 4 && rows.getFirst().click() >= 0, "gem and affix previews");
        helper.assertTrue(!session.actions.get(rows.getFirst().click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && session.confirm.equals("strength"), "strength preview");
        player.getInventory().add(Apoth.Items.GODFORGED_PEARL.value().getDefaultInstance());
        helper.assertTrue(session.actions.get(rows.getFirst().click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && bank.originals.getLast().get(ModDataComponents.MYTHIC_LEVEL) == 1
                && player.getInventory().countItem(Apoth.Items.GODFORGED_PEARL.value()) == 0, "strength cost");

        // Verify concurrent/stale strength upgrade does not consume a second pearl once level already advanced.
        player.getInventory().add(Apoth.Items.GODFORGED_PEARL.value().getDefaultInstance());
        helper.assertTrue(!session.actions.get(rows.getFirst().click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && player.getInventory().countItem(Apoth.Items.GODFORGED_PEARL.value()) == 1,
                "stale strength action refuses double spend");
        player.getInventory().removeItem(
                player.getInventory().findSlotMatchingItem(Apoth.Items.GODFORGED_PEARL.value().getDefaultInstance()), 1);

        // Verify Railgun mythic affix rank selection, looting-only enchantment rule, and tooltip summary.
        var looting = enchantments.getOrThrow(Enchantments.LOOTING);
        var gunLevels = new ItemEnchantments.Mutable(levels.toImmutable());
        gunLevels.set(looting, 3);
        var gunSetup = new PhaseProfile.Setup(
                ToolSettings.DEFAULT.withEffects(List.of("minecraft:looting", "minecraft:sharpness")),
                Map.of(),
                Map.of("affix/apotheosis:melee/attribute/violent", "rank:2",
                        "affix/apotheosis:generic/telepathic", "max",
                        "gem/0", id),
                setup.gun());
        var gunRes = PhaseResolver.resolve(registry, Gear.GUN, linkedGun, gunSetup, bank.originals, gunLevels.toImmutable());
        helper.assertTrue(gunRes.missing().isEmpty(), "railgun mythic resolve " + gunRes.missing());
        PhaseResolver.publish(registry, Gear.GUN, linkedGun, gunRes);
        PhaseTooltip.publishSummary(linkedGun, "GemQA", "", false);
        helper.assertTrue(linkedGun.getEnchantmentLevel(looting) == 3 && linkedGun.getEnchantmentLevel(sharpness) == 0,
                "railgun restricts enchantments to looting");
        var gunTips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        linkedGun.getItem().appendHoverText(linkedGun, net.minecraft.world.item.Item.TooltipContext.of(level), gunTips,
                net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(gunTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.mythic_header")),
                "Railgun tooltip shows mythic gem/affix summary");

        // Verify 4->5 socket upgrade with Sigil of Socketing, locked 5th slot before upgrade,
        // click-to-replace flow for full sockets (no manual slot number typing required),
        // gem type grouping with purity expansion, and compatible-form gem filter.
        var compatibleGems = new java.util.ArrayList<ItemStack>();
        for (var holder : GemRegistry.INSTANCE.getValues().stream()
                .sorted(java.util.Comparator.comparing(g -> GemRegistry.INSTANCE.getKey(g).toString())).toList()) {
            var stack = GemRegistry.INSTANCE.holder(holder).get().toStack(Purity.NORMAL);
            if (MythicIntegration.gem(Form.SWORD, MythicIntegration.gemId(stack), 0) != null) {
                compatibleGems.add(stack);
                if (compatibleGems.size() == 6) break;
            }
        }
        helper.assertTrue(compatibleGems.size() == 6, "found 6 sword-compatible gems: " + compatibleGems.size());
        for (var g : compatibleGems) bank.deposit(g.copy());
        // Also deposit a second purity of the 6th gem to verify type grouping & expansion.
        var sixthFlawed = dev.shadowsoffire.apotheosis.socket.gem.UnsocketedGem.of(compatibleGems.get(5))
                .gem().get().toStack(Purity.FLAWED);
        bank.deposit(sixthFlawed);
        String oId = MythicIntegration.gemId(compatibleGems.get(5));
        var fullSlots = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 5; i++) fullSlots.put("gem/" + i, MythicIntegration.gemId(compatibleGems.get(i)));
        session.context.profile.edit(Map.of(Gear.TOOL, new PhaseProfile.Setup(
                ToolSettings.DEFAULT.withForm(Form.SWORD), Map.of(), fullSlots, setup.gun())));
        session.actions.clear();
        var groupedRows = new java.util.ArrayList<PhasePackets.Row>();
        MythicIntegration.rows(session, groupedRows, new PhaseRows(session));
        // Default 4 sockets -> 5th slot shows socket_locked; upgrade with Sigil of Socketing unlocks 5/5.
        helper.assertTrue(groupedRows.stream().anyMatch(r -> r.title().toString().contains("ae2lt.phase.socket_locked")),
                "5th gem slot locked before sigil upgrade");
        var socketRow = groupedRows.stream()
                .filter(r -> r.title().toString().contains("ae2lt.phase.socket_count")).findFirst().orElseThrow();
        player.getInventory().add(Apoth.Items.SIGIL_OF_SOCKETING.value().getDefaultInstance());
        helper.assertTrue(!session.actions.get(socketRow.click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && session.confirm.equals("socket4"), "socket upgrade preview");
        helper.assertTrue(session.actions.get(socketRow.click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && MythicIntegration.socketCount(bank.originals.stream()
                        .filter(st -> st.is(ModItems.MYTHIC_MODULE)).findFirst().orElseThrow()) == 5
                && player.getInventory().countItem(Apoth.Items.SIGIL_OF_SOCKETING.value()) == 0,
                "sigil upgrades sockets 4->5");

        // Rebuild rows after 5-socket unlock: 5th slot no longer locked, multi-purity 6th gem is grouped.
        session.actions.clear();
        groupedRows.clear();
        MythicIntegration.rows(session, groupedRows, new PhaseRows(session));
        helper.assertTrue(groupedRows.stream().noneMatch(r -> r.title().toString().contains("ae2lt.phase.socket_locked")),
                "5th gem slot unlocked after sigil upgrade");
        // The 6th gem has 2 purities in storage -> collapsed group header row should appear first.
        var groupRow = groupedRows.stream().filter(r -> r.title().getString().startsWith("▸ ")).findFirst();
        helper.assertTrue(groupRow.isPresent(), "multi-purity gem is grouped by type");
        helper.assertTrue(session.actions.get(groupRow.get().click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0)), "expand gem type group");

        // Now expanded, click the 6th gem (NORMAL purity) while 5 slots are full -> enters click-to-replace mode.
        session.actions.clear();
        var replaceRows = new java.util.ArrayList<PhasePackets.Row>();
        MythicIntegration.rows(session, replaceRows, new PhaseRows(session));
        String sixthName = compatibleGems.get(5).getHoverName().getString();
        var otherRow = replaceRows.stream()
                .filter(r -> r.title().getString().startsWith("  ") && r.title().getString().contains(sixthName))
                .findFirst();
        helper.assertTrue(otherRow.isPresent() && otherRow.get().click() >= 0, "expanded 6th gem row present");
        boolean entered = session.actions.get(otherRow.get().click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0));
        helper.assertTrue(!entered && session.pendingGemReplace.equals(oId), "full 5 slots enters click-to-replace mode");
        session.actions.clear();
        var pickRows = new java.util.ArrayList<PhasePackets.Row>();
        MythicIntegration.rows(session, pickRows, new PhaseRows(session));
        var slot1 = pickRows.stream().filter(r -> r.title().getString().startsWith("1 · ")).findFirst().orElseThrow();
        helper.assertTrue(session.actions.get(slot1.click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0)), "click slot 1 replaces gem");
        helper.assertTrue(oId.equals(session.context.profile.get(Gear.TOOL).options().get("gem/0"))
                && session.pendingGemReplace.isEmpty(), "gem/0 replaced by clicked slot");

        // Verify gem compatibility filter toggle works cleanly.
        session.actions.clear();
        var filterRows = new java.util.ArrayList<PhasePackets.Row>();
        MythicIntegration.rows(session, filterRows, new PhaseRows(session));
        var filterToggle = filterRows.stream().filter(r -> r.title().toString().contains("ae2lt.phase.gem_filter_off")).findFirst().orElseThrow();
        helper.assertTrue(session.actions.get(filterToggle.click()).test(
                new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))
                && session.filterCompatibleGems, "gem filter toggled on");

        // Verify multi-select affix click-to-replace (no manual number typing required).
        var menu = new PhaseRows(session);
        session.actions.clear();
        var statRows = new java.util.ArrayList<PhasePackets.Row>();
        var allAffixRows = menu.build();
        var statCandidates = allAffixRows.stream()
                .filter(r -> r.page() == PhasePackets.Page.MODULES && r.title().getString().contains(" 0/3 · "))
                .toList();
        if (statCandidates.size() >= 4) {
            // Select 3 compatible STAT affixes one by one (re-building between selections since action indices refresh).
            var picked = new java.util.ArrayList<String>();
            for (int step = 0; step < 3; step++) {
                session.actions.clear();
                var built = new PhaseRows(session).build();
                var next = built.stream()
                        .filter(r -> r.page() == PhasePackets.Page.MODULES && r.state() == 0
                                && r.title().getString().contains("/3 · ") && r.click() >= 0)
                        .findFirst();
                if (next.isEmpty()) break;
                if (session.actions.get(next.get().click()).test(new PhasePackets.Request(PhasePackets.START, 0, false, "", 0))) {
                    picked.add(next.get().title().getString());
                }
            }
            // Now at 3/3 STAT affixes, clicking a 4th STAT affix should enter pendingAffixReplace mode.
            session.actions.clear();
            var fullBuilt = new PhaseRows(session).build();
            var fourth = fullBuilt.stream()
                    .filter(r -> r.page() == PhasePackets.Page.MODULES && r.state() == 0
                            && r.title().getString().contains(" 3/3 · ") && r.click() >= 0)
                    .findFirst();
            if (fourth.isPresent()) {
                boolean immediate = session.actions.get(fourth.get().click()).test(
                        new PhasePackets.Request(PhasePackets.START, 0, false, "", 0));
                if (!immediate && !session.pendingAffixReplace.isEmpty()) {
                    String replacementKey = session.pendingAffixReplace.split("\\|", 2)[0];
                    session.actions.clear();
                    var pickAffixRows = new PhaseRows(session).build();
                    var replaceTarget = pickAffixRows.stream()
                            .filter(r -> r.page() == PhasePackets.Page.MODULES && r.state() == 1
                                    && r.title().getString().contains(" 3/3 · ") && r.click() >= 0)
                            .findFirst().orElseThrow();
                    helper.assertTrue(session.actions.get(replaceTarget.click()).test(
                            new PhasePackets.Request(PhasePackets.START, 0, false, "", 0)), "click active affix replaces it");
                    helper.assertTrue(session.context.profile.get(Gear.TOOL).options().containsKey(replacementKey)
                            && session.pendingAffixReplace.isEmpty(), "affix replaced cleanly");
                }
            }
        }

        // Clean up extra test gems before purity upgrade check.
        bank.originals.removeIf(s -> s.is(ModItems.MYTHIC_MODULE) || MythicIntegration.isGem(s) && !MythicIntegration.gemId(s).equals(id));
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
