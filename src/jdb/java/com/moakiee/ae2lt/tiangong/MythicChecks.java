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
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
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
        var linkedHelm = TiangongGameTests.equippedWithCore(Gear.HEAD);
        linkedHelm.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        var unlinkedGun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        var linkedGun = TiangongGameTests.equippedWithCore(Gear.GUN);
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
        level.setBlockAndUpdate(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get().defaultBlockState());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(pos);
        var session = new PhaseSession(player, station, false);
        var bank = new PhaseStorage().own(player);
        session.context = new PhaseActions(player, player.getUUID(), bank);
        bank.deposit(ModItems.MYTHIC_MODULE.toStack());
        var savedModule = bank.originals.getFirst();
        helper.assertTrue(ModuleInventory.insert(savedModule, gem.copy()) && ModuleInventory.insert(savedModule, gem.copy()),
                "store two gems in mythic module");
        session.context.profile.edit(Map.of(Gear.TOOL, setup));

        // Verify Tooltip includes mythic gem & affix summary when mythic plan is published.
        var pub = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup.tool(base.withForm(Form.PICK)), bank.originals, levels.toImmutable());
        PhaseResolver.publish(registry, Gear.TOOL, tool, pub);
        PhaseTooltip.publishSummary(tool, "GemQA", "", false);
        var tips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        tool.getItem().appendHoverText(tool, net.minecraft.world.item.Item.TooltipContext.of(level), tips, net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(tips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.mythic_header")),
                "Tiangong tooltip shows mythic gem/affix summary");

        // The workstation upgrades the module and refines gems; sockets and affixes are chosen from the equipment.
        var config = new PhaseSession(player, null, false);
        config.context = session.context;
        // Every view numbers its actions afresh, as the session does when it sends one.
        java.util.function.Function<PhaseSession, List<PhasePackets.Row>> mythic = from -> {
            from.actions.clear();
            var menu = new PhaseRows(from);
            MythicIntegration.rows(from, menu);
            return menu.rows;
        };
        var press = new PhasePackets.Request(PhasePackets.START, 0, false, "", 0);
        var rows = mythic.apply(session);
        helper.assertTrue(rows.size() >= 4 && !rows.getFirst().buttons().isEmpty()
                && rows.stream().allMatch(row -> row.page() == PhasePackets.Page.FORGE)
                && rows.stream().noneMatch(row -> row.section().equals("affix") || row.section().equals("sockets")
                        || row.buttons().stream().anyMatch(button -> button.label().equals("socket_gem"))),
                "the workstation lists only what costs items");
        int upgrade = rows.getFirst().buttons().getFirst().action();
        var chosen = mythic.apply(config);
        helper.assertTrue(chosen.stream().allMatch(row -> row.page() == PhasePackets.Page.MODULES)
                && chosen.stream().noneMatch(row -> row.buttons().stream().anyMatch(button ->
                        button.label().equals("upgrade") || button.label().equals("socket")
                                || button.label().equals("improve"))),
                "the equipment's settings spend nothing");
        helper.assertTrue(chosen.stream().anyMatch(row -> row.section().equals("affix")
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

        // Verify concurrent/stale strength upgrade does not consume a second pearl once level already advanced.
        player.getInventory().add(Apoth.Items.GODFORGED_PEARL.value().getDefaultInstance());
        helper.assertTrue(!session.actions.get(upgrade).test(press)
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
        for (var g : compatibleGems) ModuleInventory.insert(savedModule, g.copy());
        // Also deposit a second purity of the 6th gem to verify type grouping & expansion.
        var sixthFlawed = dev.shadowsoffire.apotheosis.socket.gem.UnsocketedGem.of(compatibleGems.get(5))
                .gem().get().toStack(Purity.FLAWED);
        ModuleInventory.insert(savedModule, sixthFlawed);
        String oId = MythicIntegration.gemId(compatibleGems.get(5));
        var fullSlots = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 5; i++) fullSlots.put("gem/" + i, MythicIntegration.gemId(compatibleGems.get(i)));
        session.context.profile.edit(Map.of(Gear.TOOL, new PhaseProfile.Setup(
                ToolSettings.DEFAULT.withForm(Form.SWORD), Map.of(), fullSlots, setup.gun())));
        var groupedRows = mythic.apply(config);
        // Default 4 sockets -> 5th slot shows socket_locked; upgrade with Sigil of Socketing unlocks 5/5.
        helper.assertTrue(groupedRows.stream().anyMatch(r -> r.title().toString().contains("ae2lt.phase.socket_locked")),
                "5th gem slot locked before sigil upgrade");
        int socket = mythic.apply(session).stream().filter(r -> r.title().toString().contains("ae2lt.phase.socket_count"))
                .findFirst().orElseThrow().buttons().getFirst().action();
        player.getInventory().add(Apoth.Items.SIGIL_OF_SOCKETING.value().getDefaultInstance());
        helper.assertTrue(!session.actions.get(socket).test(press) && session.confirm.equals("socket4"),
                "socket upgrade preview");
        helper.assertTrue(session.actions.get(socket).test(press)
                && MythicIntegration.socketCount(bank.originals.stream()
                        .filter(st -> st.is(ModItems.MYTHIC_MODULE)).findFirst().orElseThrow()) == 5
                && player.getInventory().countItem(Apoth.Items.SIGIL_OF_SOCKETING.value()) == 0,
                "sigil upgrades sockets 4->5");

        // After the fifth socket opens it is no longer locked, and the two purities of the sixth gem form a group.
        groupedRows = mythic.apply(config);
        helper.assertTrue(groupedRows.stream().noneMatch(r -> r.title().toString().contains("ae2lt.phase.socket_locked")),
                "5th gem slot unlocked after sigil upgrade");
        var groupRow = groupedRows.stream().filter(r -> r.title().getString().startsWith("▸ ")).findFirst();
        helper.assertTrue(groupRow.isPresent(), "multi-purity gem is grouped by type");
        helper.assertTrue(config.actions.get(groupRow.get().action()).test(press), "expand gem type group");

        // With all five sockets taken, the gem offers one menu entry per socket and asks before it replaces.
        String sixthName = compatibleGems.get(5).getHoverName().getString();
        var otherRow = mythic.apply(config).stream()
                .filter(r -> r.title().getString().startsWith("  ") && r.title().getString().contains(sixthName))
                .findFirst().orElseThrow();
        var slots = otherRow.buttons().stream().filter(button -> button.label().equals("slot")).toList();
        helper.assertTrue(slots.size() == 5 && slots.stream().allMatch(PhasePackets.Button::menu)
                && otherRow.buttons().stream().noneMatch(button -> button.label().equals("socket_gem")),
                "full sockets offer a slot menu");
        var first = new PhasePackets.Request(PhasePackets.START, 0, false, "", slots.getFirst().position());
        helper.assertTrue(!config.actions.get(slots.getFirst().action()).test(first)
                && !oId.equals(session.context.profile.get(Gear.TOOL).options().get("gem/0")), "replacing asks first");
        helper.assertTrue(config.actions.get(slots.getFirst().action()).test(first)
                && oId.equals(session.context.profile.get(Gear.TOOL).options().get("gem/0")), "gem/0 replaced");

        var filterToggle = mythic.apply(config).stream()
                .filter(r -> r.title().toString().contains("ae2lt.phase.gem_filter")).findFirst().orElseThrow();
        helper.assertTrue(filterToggle.check() == 0 && config.actions.get(filterToggle.action()).test(press)
                && config.filterCompatibleGems, "gem filter toggled on");

        // An affix type that is full offers the active affixes of that type as replacement targets.
        java.util.function.Supplier<List<PhasePackets.Row>> affixes = () -> {
            config.actions.clear();
            return new PhaseRows(config).build().stream()
                    .filter(r -> r.page() == PhasePackets.Page.MODULES && r.section().equals("affix")).toList();
        };
        if (affixes.get().stream().filter(r -> r.title().getString().contains(" 0/3 · ")).count() >= 4) {
            for (int step = 0; step < 3; step++) {
                var next = affixes.get().stream()
                        .filter(r -> r.check() == 0 && r.title().getString().contains("/3 · ")).findFirst();
                if (next.isEmpty()) break;
                config.actions.get(next.get().action()).test(press);
            }
            var fourth = affixes.get().stream()
                    .filter(r -> r.check() == 0 && r.title().getString().contains(" 3/3 · ")).findFirst();
            if (fourth.isPresent()) {
                var before = java.util.Set.copyOf(session.context.profile.get(Gear.TOOL).options().keySet());
                var replace = fourth.get().buttons().stream().filter(b -> b.label().equals("replace")).toList();
                helper.assertTrue(replace.size() == 3 && replace.stream().allMatch(PhasePackets.Button::menu),
                        "full affix type offers replacement targets");
                helper.assertTrue(!config.actions.get(fourth.get().action()).test(press)
                        && before.equals(session.context.profile.get(Gear.TOOL).options().keySet()),
                        "a plain click on a full type changes nothing");
                helper.assertTrue(config.actions.get(replace.getFirst().action()).test(press), "replace an affix");
                var after = session.context.profile.get(Gear.TOOL).options().keySet();
                helper.assertTrue(after.size() == before.size() && !after.equals(before), "affix replaced cleanly");
            }
        }

        // Clean up extra test gems before purity upgrade check.
        ModuleInventory.setContents(savedModule, List.of(gem.copy(), gem.copy()));
        player.getInventory().add(new ItemStack(Apoth.Items.GEM_DUST.value(), 5));
        player.getInventory().add(Apoth.Items.ARCANE_SANDS.value().getDefaultInstance());
        var original = ModuleInventory.contents(savedModule).getFirst();
        helper.assertTrue(!MythicIntegration.improve(session, original) && ModuleInventory.contents(savedModule).size() == 2, "preview");
        helper.assertTrue(MythicIntegration.improve(session, original) && ModuleInventory.contents(savedModule).size() == 1
                && ModuleInventory.contents(savedModule).getFirst().get(Apoth.Components.PURITY) == Purity.NORMAL
                && player.getMainHandItem() == tool
                && player.getInventory().countItem(Apoth.Items.GEM_DUST.value()) == 0
                && player.getInventory().countItem(Apoth.Items.ARCANE_SANDS.value()) == 0, "upgrade cost and output");

        player.setPos(station.getBlockPos().above().getCenter());
        var store = PhaseStorage.get(player);
        var library = store.banks.get(store.station(station));
        var untouched = ModItems.MYTHIC_MODULE.toStack();
        var second = ModItems.MYTHIC_MODULE.toStack();
        library.originals.add(untouched);
        library.originals.add(second);
        var workbench = new com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu(6, player.getInventory(), station);
        player.containerMenu = workbench;
        workbench.broadcastChanges();
        workbench.navigate("library", 0);
        workbench.navigate("enter", 1);
        workbench.navigate("forge", 0);
        player.getInventory().add(new ItemStack(Apoth.Items.GODFORGED_PEARL.value(), 2));
        int action = workbench.stationView.rows().stream().filter(row -> row.page() == PhasePackets.Page.FORGE)
                .flatMap(row -> row.buttons().stream()).filter(button -> button.label().equals("upgrade"))
                .findFirst().orElseThrow().action();
        PhaseSession.handle(player, new PhasePackets.Request(workbench.stationView.session(), action, false, "", 0));
        helper.assertTrue(workbench.confirming() && player.getInventory().countItem(Apoth.Items.GODFORGED_PEARL.value()) == 2,
                "opening a forge preview spends nothing");
        var confirm = new PhasePackets.Request(workbench.stationView.session(), PhasePackets.CONFIRM, false, "", 0);
        PhaseSession.handle(player, confirm);
        PhaseSession.handle(player, confirm);
        helper.assertTrue(untouched.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) == 0
                && second.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) == 1
                && player.getInventory().countItem(Apoth.Items.GODFORGED_PEARL.value()) == 1,
                "only the opened module is upgraded; duplicate confirmation does not consume another pearl");
        workbench.removed(player);
    }
}
