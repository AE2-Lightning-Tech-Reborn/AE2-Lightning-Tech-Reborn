package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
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
    static void wearablesAndSigils(GameTestHelper helper) {
        var level = helper.getLevel();
        var registry = level.registryAccess();
        var module = ModItems.MYTHIC_MODULE.toStack();
        var ordinary = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:core/ballast")).get();
        var group = ordinary.toStack(Purity.NORMAL).copyWithCount(6);
        var high = ordinary.toStack(Purity.PERFECT).copyWithCount(5);
        helper.assertTrue(ModuleInventory.insert(module, group) && group.getCount() == 2 && !ModuleInventory.insert(module, group)
                && ModuleInventory.insert(module, high) && high.getCount() == 1 && ModuleInventory.contents(module).size() == 2,
                "ordinary gems limited to four per purity");
        String id = MythicIntegration.gemId(group);
        var plan = new PhaseProfile.Setup(ToolSettings.DEFAULT, Map.of(),
                Map.of("gem/0", id, "gem/1", id, "gem/2", id, "gem/3", id, "gem/4", id), PhaseProfile.Setup.DEFAULT.gun());
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        var four = PhaseResolver.resolve(registry, Gear.TOOL, tool, plan, List.of(module), ItemEnchantments.EMPTY);
        PhaseResolver.publish(registry, Gear.TOOL, tool, four);
        helper.assertTrue(four.missing().isEmpty() && !four.actual().options().containsKey("gem/4")
                && tool.get(Apoth.Components.SOCKETED_GEMS).stream().filter(item -> !item.isEmpty()).count() == 4
                && ModuleInventory.contents(module).getFirst().getCount() == 4, "four gems project from one stack without spending it");
        var surge = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:the_end/endersurge")).get().toStack(Purity.PERFECT);
        var wearable = ModItems.MYTHIC_MODULE.toStack();
        ModuleInventory.insert(wearable, surge.copy());
        for (var gear : List.of(Gear.HEAD, Gear.CHEST, Gear.LEGS, Gear.FEET, Gear.GUN)) {
            var device = TiangongGameTests.equippedWithCore(gear);
            helper.assertTrue(ModuleInventory.install(device, wearable) && !ModuleInventory.canInstall(device, wearable),
                    gear + " supports one physical mythic module");
            var enchant = registry.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(gear.armor() ? Enchantments.PROTECTION : Enchantments.LOOTING);
            var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            levels.set(enchant, 3);
            var setup = new PhaseProfile.Setup(ToolSettings.DEFAULT.withEffects(List.of(PhaseEnchantments.key(enchant))),
                    Map.of(), Map.of("gem/0", MythicIntegration.gemId(surge)), PhaseProfile.Setup.DEFAULT.gun());
            var resolved = PhaseResolver.resolve(registry, gear, device, setup, ModuleInventory.installed(device), levels.toImmutable());
            PhaseResolver.publish(registry, gear, device, resolved);
            helper.assertTrue(resolved.missing().isEmpty() && device.getEnchantmentLevel(enchant) == 5,
                    gear + " perfect endersurge bonus: " + device.getEnchantmentLevel(enchant) + " " + resolved.missing());
            var reloaded = ItemStack.parse(registry, device.save(registry)).orElseThrow();
            var returned = ModuleInventory.remove(reloaded, PhaseResolver.id(wearable));
            helper.assertTrue(ItemStack.matches(returned, wearable) && !reloaded.has(Apoth.Components.SOCKETED_GEMS),
                    gear + " reload and removal preserve only the original module");
            device.set(ModDataComponents.PHASE_OWNER, UUID.randomUUID());
            var shared = PhaseResolver.resolve(registry, gear, device, setup, List.of(wearable), levels.toImmutable());
            PhaseResolver.publish(registry, gear, device, shared);
            helper.assertTrue(shared.missing().isEmpty() && device.getEnchantmentLevel(enchant) == 5, gear + " shared projection");
        }
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "SigilQA"));
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        player.setPos(station.getBlockPos().above().getCenter());
        module.set(ModDataComponents.MYTHIC_LEVEL, 4);
        station.getDeviceInventory().setItemDirect(0, module);
        var menu = new com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu(1, player.getInventory(), station);
        player.containerMenu = menu;
        menu.broadcastChanges();
        menu.navigate("forge", 0);
        for (var sigil : List.of(Apoth.Items.SIGIL_OF_SUPREMACY.value(), Apoth.Items.SIGIL_OF_MALICE.value())) {
            player.getInventory().add(new ItemStack(sigil, 2));
            var button = menu.stationView.rows().stream().filter(row -> row.icon() == sigil)
                    .flatMap(row -> row.buttons().stream()).findFirst().orElseThrow();
            PhaseSession.handle(player, new PhasePackets.Request(menu.stationView.session(), button.action(), false, "", 0));
            helper.assertTrue(menu.confirming() && player.getInventory().countItem(sigil) == 2, "sigil preview costs nothing");
            var confirm = new PhasePackets.Request(menu.stationView.session(), PhasePackets.CONFIRM, false, "", 0);
            PhaseSession.handle(player, confirm);
            PhaseSession.handle(player, confirm);
            menu.broadcastChanges();
            helper.assertTrue(player.getInventory().countItem(sigil) == 1, "one sigil per unlock");
        }
        var unlocked = station.getInstalledDevice();
        helper.assertTrue(unlocked.getOrDefault(ModDataComponents.MYTHIC_SIGILS, 0) == 2, "upgrades belong to module");
        menu.navigate("gems", 0);
        int grid = com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu.GRID_START;
        var unique = surge.copyWithCount(3);
        player.getInventory().setItem(9, unique);
        menu.transfer(3, 0, true);
        helper.assertTrue(unique.getCount() == 2 && menu.getSlot(grid + 2).getItem().getCount() == 1,
                "shift only takes one unique gem per purity");
        menu.navigate("page", 1);
        menu.transfer(3, 0, true);
        helper.assertTrue(unique.getCount() == 2 && menu.used == 3, "a different page cannot bypass uniqueness");
        menu.setCarried(GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:the_end/endersurge")).get().toStack(Purity.NORMAL));
        menu.transfer(grid, 0, false);
        helper.assertTrue(menu.getCarried().isEmpty() && menu.used == 4, "other purity has its own quota");
        menu.setCarried(group.copy());
        menu.transfer(grid + 1, 0, false);
        helper.assertTrue(menu.getCarried().getCount() == 2 && menu.used == 4, "ordinary limit spans all pages");
        menu.setCarried(ItemStack.EMPTY);
        menu.navigate("page", 0);
        menu.transfer(grid, 1, false);
        helper.assertTrue(menu.getCarried().getCount() == Math.min(2, group.getMaxStackSize()), "split respects item limit");
        menu.transfer(grid, 0, false);
        helper.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(grid).getItem().getCount() == 4, "ordinary gem re-stacks");
        String key = "affix/apotheosis:breaker/attribute/destructive";
        for (String mode : List.of("max", "malice", "max", "off")) {
            var options = mode.equals("off") ? Map.<String, String>of() : Map.of(key, mode);
            var setup = new PhaseProfile.Setup(ToolSettings.DEFAULT.withForm(Form.PICK), Map.of(), options, plan.gun());
            var resolved = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup, List.of(unlocked), ItemEnchantments.EMPTY);
            PhaseResolver.publish(registry, Gear.TOOL, tool, resolved);
            var live = AffixHelper.getAffixes(tool).values();
            helper.assertTrue(resolved.missing().isEmpty() && (mode.equals("off") ? live.isEmpty()
                    : live.size() == 1 && live.iterator().next().level() == (mode.equals("malice") ? 2f : 1.5f)),
                    "active affix strength " + mode + " " + resolved.missing());
        }
        menu.removed(player);
    }

    static void combinedGemLevels(GameTestHelper helper) {
        var registry = helper.getLevel().registryAccess();
        var enchantments = registry.lookupOrThrow(Registries.ENCHANTMENT);
        var fortune = enchantments.getOrThrow(Enchantments.FORTUNE);
        var efficiency = enchantments.getOrThrow(Enchantments.EFFICIENCY);
        var books = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        books.set(fortune, 7);
        books.set(efficiency, 9);
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        var module = ModItems.MYTHIC_MODULE.toStack();
        var surge = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:the_end/endersurge")).get().toStack(Purity.PERFECT);
        var earth = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:overworld/earth")).get().toStack(Purity.PERFECT);
        var options = Map.of("gem/0", MythicIntegration.gemId(surge), "gem/1", MythicIntegration.gemId(earth));
        ModuleInventory.setContents(module, List.of(surge, earth));
        var settings = ToolSettings.DEFAULT.withEffects(List.of("minecraft:fortune", "minecraft:efficiency"));
        var setup = new PhaseProfile.Setup(settings, Map.of(), options, PhaseProfile.Setup.DEFAULT.gun());
        var result = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup, List.of(module), books.toImmutable());
        PhaseResolver.publish(registry, Gear.TOOL, tool, result);
        int loot = EnchantmentHelper.getItemEnchantmentLevel(fortune, tool);
        int speed = tool.getEnchantmentLevel(efficiency);
        var all = tool.getAllEnchantments(enchantments);
        helper.assertTrue(loot == 13 && speed == 11 && all.getLevel(fortune) == loot && all.getLevel(efficiency) == speed,
                "AUTO with perfect endersurge and earth: fortune=" + loot + ", efficiency=" + speed + ", all=" + all);
        helper.assertTrue(result.levels().getLevel(fortune) == 7 && result.levels().getLevel(efficiency) == 9,
                "gem bonuses stay out of stored book levels");
        helper.assertTrue(result.minimumA() == 0.008, "efficiency IX + II must unlock 0.008, got " + result.minimumA());
        var tooltip = new java.util.ArrayList<Component>();
        PhaseTooltip.append(tool, net.minecraft.world.item.Item.TooltipContext.of(helper.getLevel()), tooltip);
        helper.assertTrue(tooltip.stream().anyMatch(line -> line.getString().contains("(+6)"))
                && tooltip.stream().anyMatch(line -> line.getString().contains("(+2)")), "tooltip shows both bonuses");
        var header = tooltip.stream().flatMap(line -> line.getSiblings().stream()).map(Component::getContents)
                .filter(TranslatableContents.class::isInstance).map(TranslatableContents.class::cast)
                .filter(text -> text.getKey().equals("ae2lt.phase.tooltip.mythic_header")).findFirst().orElseThrow();
        helper.assertTrue(header.getArgs()[0].equals(20) && header.getArgs()[1].equals(2) && header.getArgs()[3].equals(0),
                "unupgraded module with two gems and no affixes still shows 20% strength");
        books.set(efficiency, 3);
        var slower = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup, List.of(module), books.toImmutable());
        helper.assertTrue(slower.minimumA() == 0.029, "efficiency III + II must unlock 0.029, got " + slower.minimumA());
        var removed = PhaseResolver.resolve(registry, Gear.TOOL, tool, PhaseProfile.Setup.DEFAULT.tool(settings),
                List.of(module), books.toImmutable());
        PhaseResolver.publish(registry, Gear.TOOL, tool, removed);
        helper.assertTrue(removed.minimumA() == 0.053 && tool.getEnchantmentLevel(fortune) == 7
                && tool.getEnchantmentLevel(efficiency) == 3 && !tool.has(ModDataComponents.MYTHIC_PLAN),
                "unsocketing restores base levels, mining limit and tooltip");
    }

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
        var higherEarth = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:overworld/earth")).get().toStack(Purity.PERFECT);
        helper.assertTrue(ModuleInventory.insert(savedModule, gem.copy()) && !ModuleInventory.insert(savedModule, gem.copy())
                && ModuleInventory.insert(savedModule, higherEarth.copy()) && !ModuleInventory.insert(savedModule, higherEarth)
                && higherEarth.getCount() == 1, "each purity accepts exactly one unique gem");
        session.context.profile.edit(Map.of(Gear.TOOL, setup));

        // Verify Tooltip includes mythic gem & affix summary when mythic plan is published.
        var pub = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup.tool(base.withForm(Form.PICK)), bank.originals, levels.toImmutable());
        PhaseResolver.publish(registry, Gear.TOOL, tool, pub);
        PhaseTooltip.publishSummary(tool, "GemQA", "", false);
        var tips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        tool.getItem().appendHoverText(tool, net.minecraft.world.item.Item.TooltipContext.of(level), tips, net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(tips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.mythic_header")),
                "Tiangong tooltip shows mythic gem/affix summary");

        var config = new PhaseSession(player, null, false);
        config.context = session.context;
        // Every view numbers its actions afresh, as the session does when it sends one.
        java.util.function.Function<PhaseSession, List<PhasePackets.Row>> mythic = from -> {
            from.actions.clear();
            var menu = new PhaseRows(from);
            MythicIntegration.rows(from, menu);
            return menu.rows;
        };
        for (var form : List.of(Form.PICK, Form.SWORD, Form.WRENCH)) {
            config.context.profile.edit(Map.of(Gear.TOOL, setup.tool(base.withForm(form))));
            var sockets = mythic.apply(config).stream().filter(row -> row.section().equals("sockets")).toList();
            var view = new PhasePackets.View(UUID.randomUUID(), false, false, Component.empty(), Component.empty(),
                    Component.empty(), false, Component.empty(), List.of(), sockets, List.of(), -1, 0, 0, "");
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registry);
            try {
                PhasePackets.View.CODEC.encode(buf, view);
                var socket = PhasePackets.View.CODEC.decode(buf).rows().getFirst();
                helper.assertTrue(ItemStack.isSameItemSameComponents(socket.iconStack(), gem)
                        && socket.title().getString().contains(gem.getHoverName().getString()), "socket identity " + form);
                if (form == Form.WRENCH) {
                    helper.assertTrue(socket.state() == 0 && socket.hint().getString().isEmpty()
                            && socket.title().toString().contains("ae2lt.phase.paused"), "paused socket hides bonus");
                } else {
                    var effect = form == Form.PICK ? "fortune" : "sharpness";
                    helper.assertTrue(socket.hint().toString().contains(effect), "socket bonus " + socket.hint());
                }
            } finally {
                buf.release();
            }
        }
        config.context.profile.edit(Map.of(Gear.TOOL, setup));
        var press = new PhasePackets.Request(PhasePackets.START, 0, false, "", 0);
        var rows = mythic.apply(session);
        helper.assertTrue(rows.size() == 3 && !rows.getFirst().buttons().isEmpty()
                && rows.stream().allMatch(row -> row.page() == PhasePackets.Page.FORGE)
                && rows.stream().noneMatch(row -> row.section().equals("affix") || row.section().equals("sockets")
                        || row.buttons().stream().anyMatch(button -> button.label().equals("socket_gem"))),
                "the workstation lists only what costs items");
        int upgrade = rows.getFirst().buttons().getFirst().action();
        var chosen = mythic.apply(config);
        helper.assertTrue(chosen.stream().allMatch(row -> row.page() == PhasePackets.Page.MYTHIC)
                && chosen.stream().noneMatch(row -> row.buttons().stream().anyMatch(button ->
                        button.label().equals("upgrade") || button.label().equals("socket")
                                || button.label().equals("improve"))),
                "the equipment's settings spend nothing");
        helper.assertTrue(chosen.stream().anyMatch(row -> row.section().equals("affix")
                && row.buttons().stream().anyMatch(button -> button.label().equals("rank") && button.menu())),
                "affix ranks are menu entries");
        var attribute = chosen.stream().filter(row -> row.section().equals("affix") && row.check() == 1)
                .findFirst().orElseThrow();
        helper.assertTrue(!attribute.hint().getString().isBlank()
                && !attribute.hint().toString().contains("ae2lt.phase.affix_level_hint"),
                "attribute affix shows its numeric effect without the shared rank instructions");
        var sigil = Apoth.Items.SIGIL_OF_ENHANCEMENT.value();
        var inventory = player.getInventory();
        inventory.setItem(10, new ItemStack(sigil, 32));
        inventory.setItem(11, new ItemStack(sigil, 32));
        player.setExperienceLevels(600);
        helper.assertTrue(!session.actions.get(upgrade).test(press) && session.confirm.equals("strength")
                && inventory.countItem(sigil) == 64 && player.experienceLevel == 600, "strength preview is free");
        inventory.removeItem(10, 1);
        helper.assertTrue(!session.actions.get(upgrade).test(press) && inventory.countItem(sigil) == 63
                && player.experienceLevel == 600, "missing sigils cannot spend experience");
        inventory.setItem(10, new ItemStack(sigil, 32));
        player.setExperienceLevels(599);
        helper.assertTrue(!session.actions.get(upgrade).test(press) && inventory.countItem(sigil) == 64
                && player.experienceLevel == 599, "missing levels cannot spend sigils");
        player.setExperienceLevels(600);
        helper.assertTrue(session.actions.get(upgrade).test(press)
                && bank.originals.getLast().get(ModDataComponents.MYTHIC_LEVEL) == 1
                && inventory.countItem(sigil) == 0 && player.experienceLevel == 0, "strength cost across stacks");
        inventory.setItem(10, new ItemStack(sigil, 64));
        player.setExperienceLevels(600);
        helper.assertTrue(!session.actions.get(upgrade).test(press) && inventory.countItem(sigil) == 64
                && player.experienceLevel == 600,
                "stale strength action refuses double spend");
        inventory.removeItem(10, 64);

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
        ModuleInventory.setContents(savedModule, List.of());
        for (var candidate : compatibleGems) ModuleInventory.insert(savedModule, candidate.copy());
        var sixthFlawed = dev.shadowsoffire.apotheosis.socket.gem.UnsocketedGem.of(compatibleGems.get(5))
                .gem().get().toStack(Purity.FLAWED);
        helper.assertTrue(ModuleInventory.insert(savedModule, sixthFlawed), "different purities may share a gem type");
        String oId = MythicIntegration.gemId(compatibleGems.get(5));
        var fullSlots = new java.util.LinkedHashMap<String, String>();
        for (int i = 0; i < 5; i++) fullSlots.put("gem/" + i, MythicIntegration.gemId(compatibleGems.get(i)));
        session.context.profile.edit(Map.of(Gear.TOOL, new PhaseProfile.Setup(
                ToolSettings.DEFAULT.withForm(Form.SWORD), Map.of(), fullSlots, setup.gun())));
        var groupedRows = mythic.apply(config);
        savedModule.set(ModDataComponents.MYTHIC_SOCKET_MODIFIER, 1);
        helper.assertTrue(MythicIntegration.socketCount(savedModule) == 4
                && groupedRows.stream().filter(row -> row.section().equals("sockets")).count() == 4
                && mythic.apply(session).stream().flatMap(row -> row.buttons().stream()).noneMatch(button ->
                button.label().equals("socket") || button.label().equals("improve")), "four fixed sockets even on a legacy module");
        var groupRow = groupedRows.stream().filter(r -> r.title().getString().startsWith("▸ ")).findFirst();
        helper.assertTrue(groupRow.isPresent() && MythicIntegration.gemId(groupRow.get().iconStack()).equals(oId),
                "gem group shows the highest purity");
        helper.assertTrue(config.actions.get(groupRow.get().action()).test(press), "expand gem type group");

        String sixthName = compatibleGems.get(5).getHoverName().getString();
        var otherRow = mythic.apply(config).stream()
                .filter(r -> r.title().getString().startsWith("  ") && r.title().getString().contains(sixthName))
                .findFirst().orElseThrow();
        var slots = otherRow.buttons().stream().filter(button -> button.label().equals("slot")).toList();
        helper.assertTrue(ItemStack.isSameItemSameComponents(otherRow.iconStack(), compatibleGems.get(5)),
                "expanded gem shows its own purity");
        helper.assertTrue(slots.size() == 4 && slots.stream().allMatch(PhasePackets.Button::menu)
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
                    .filter(r -> r.page() == PhasePackets.Page.MYTHIC && r.section().equals("affix")).toList();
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
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.mythicAvailable == 0 && workbench.forging == 0, "ambiguous bank needs an explicit target");
        workbench.navigate("enter", 1);
        helper.assertTrue(workbench.mythicAvailable == 1, "opened module exposes the mythic page");
        workbench.navigate("forge", 0);
        inventory.setItem(10, new ItemStack(sigil, 64));
        inventory.setItem(11, new ItemStack(sigil, 64));
        player.setExperienceLevels(1200);
        int action = workbench.stationView.rows().stream().filter(row -> row.page() == PhasePackets.Page.FORGE)
                .flatMap(row -> row.buttons().stream()).filter(button -> button.label().equals("upgrade"))
                .findFirst().orElseThrow().action();
        PhaseSession.handle(player, new PhasePackets.Request(workbench.stationView.session(), action, false, "", 0));
        helper.assertTrue(workbench.confirming() && inventory.countItem(sigil) == 128 && player.experienceLevel == 1200,
                "opening a forge preview spends nothing");
        var confirm = new PhasePackets.Request(workbench.stationView.session(), PhasePackets.CONFIRM, false, "", 0);
        PhaseSession.handle(player, confirm);
        PhaseSession.handle(player, confirm);
        helper.assertTrue(untouched.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) == 0
                && second.getOrDefault(ModDataComponents.MYTHIC_LEVEL, 0) == 1
                && inventory.countItem(sigil) == 64 && player.experienceLevel == 600,
                "only the opened module is upgraded; duplicate confirmation does not spend twice");
        workbench.broadcastChanges();
        workbench.navigate("assembly", 0);
        station.getDeviceInventory().setItemDirect(0, ModItems.MYTHIC_MODULE.toStack());
        workbench.broadcastChanges();
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.forging == 1 && workbench.parent < 0, "standalone module opens its own page");
        workbench.navigate("gems", 0);
        helper.assertTrue(workbench.gridVisible(), "return to gem inventory");
        var localTool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        station.getDeviceInventory().setItemDirect(0, localTool);
        helper.assertTrue(station.installOneModule(registry, ModItems.MYTHIC_MODULE.toStack()), "install local mythic module");
        workbench.broadcastChanges();
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.forging == 1 && ModuleInventory.mythic(workbench.managedModule()),
                "assembly opens the installed module directly");
        workbench.removed(player);
    }
}
