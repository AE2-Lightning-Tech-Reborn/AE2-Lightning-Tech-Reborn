package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

import dev.shadowsoffire.apothic_attributes.modifiers.StackAttributeModifiers;
import dev.shadowsoffire.apothic_attributes.modifiers.StackAttributeModifiersEvent;
import dev.shadowsoffire.apotheosis.Apoth;
import dev.shadowsoffire.apotheosis.affix.AffixHelper;
import dev.shadowsoffire.apotheosis.affix.AffixRegistry;
import dev.shadowsoffire.apotheosis.affix.ItemAffixes;
import dev.shadowsoffire.apotheosis.affix.augmenting.AugmentingMenu;
import dev.shadowsoffire.apotheosis.affix.reforging.ReforgingMenu;
import dev.shadowsoffire.apotheosis.loot.RarityRegistry;
import dev.shadowsoffire.apotheosis.socket.SocketHelper;
import dev.shadowsoffire.apotheosis.socket.WithdrawalRecipe;
import dev.shadowsoffire.apotheosis.socket.gem.GemRegistry;
import dev.shadowsoffire.apotheosis.socket.gem.Purity;
import dev.shadowsoffire.apotheosis.util.ApothMiscUtil;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

final class MythicChecks {
    static void nativeArmorUpgrades(GameTestHelper helper) {
        var registry = helper.getLevel().registryAccess();
        var chest = TiangongGameTests.equippedWithCore(Gear.CHEST);
        var rare = RarityRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:rare"));
        var ironforged = AffixRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:armor/attribute/ironforged"));
        var ballast = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:core/ballast")).get().toStack(Purity.NORMAL);
        AffixHelper.setRarity(chest, rare.get());
        AffixHelper.setAffixes(chest, ItemAffixes.EMPTY.toBuilder().put(ironforged, 0.5f).build());
        AffixHelper.setName(chest, Component.literal("Ironforged"));
        chest.set(Apoth.Components.SOCKETS, 2);
        chest.set(Apoth.Components.SOCKETED_GEMS, ItemContainerContents.fromItems(List.of(ItemStack.EMPTY, ballast)));
        var originalArmor = chest.save(registry);
        var upgrades = List.of(Apoth.Components.RARITY, Apoth.Components.AFFIXES, Apoth.Components.AFFIX_NAME,
                Apoth.Components.SOCKETS, Apoth.Components.SOCKETED_GEMS);
        var enchanted = chest.copy();
        helper.assertTrue(ModuleInventory.install(enchanted, ModItems.MODULE_ENCHANTMENT.toStack())
                && upgrades.stream().allMatch(component -> chest.get(component).equals(enchanted.get(component))),
                "an enchantment module leaves native Apotheosis upgrades in place");

        var module = ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack();
        var surge = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:the_end/endersurge")).get().toStack(Purity.PERFECT);
        helper.assertTrue(ModuleInventory.insert(module, surge.copy()), "stock the mythic module with a different gem");
        var originalModule = module.copy();
        helper.assertTrue(ModuleInventory.canInstall(chest, module) && ModuleInventory.install(chest, module),
                "native armor upgrades allow a physical mythic module");
        var stock = ModuleInventory.installed(chest);
        helper.assertTrue(PhaseTooltip.inspect(chest).sealedMythic() && upgrades.stream().noneMatch(chest::has)
                && stock.size() == 1 && ItemStack.matches(stock.getFirst(), originalModule),
                "native upgrades leave the armor without entering the installed module");
        var sealedGem = new PhaseProfile.Setup(ToolSettings.DEFAULT, Map.of(),
                Map.of("gem/0", MythicIntegration.gemId(ballast)), PhaseProfile.Setup.DEFAULT.gun());
        var unavailable = PhaseResolver.resolve(registry, Gear.CHEST, chest, sealedGem, stock, ItemEnchantments.EMPTY);
        helper.assertTrue(!unavailable.missing().isEmpty() && !unavailable.actual().options().containsKey("gem/0"),
                "a sealed gem cannot satisfy a projection request");

        var stalwart = ResourceLocation.parse("apotheosis:armor/attribute/stalwart");
        var plan = new PhaseProfile.Setup(ToolSettings.DEFAULT, Map.of(),
                Map.of("gem/0", MythicIntegration.gemId(surge), "affix/" + stalwart, "1"), sealedGem.gun());
        var result = PhaseResolver.resolve(registry, Gear.CHEST, chest, plan, stock, ItemEnchantments.EMPTY);
        helper.assertTrue(result.missing().isEmpty(), "project the module's own upgrades: " + result.missing());
        PhaseResolver.publish(registry, Gear.CHEST, chest, result);
        var gems = chest.getOrDefault(Apoth.Components.SOCKETED_GEMS, ItemContainerContents.EMPTY).stream()
                .filter(gem -> !gem.isEmpty()).toList();
        var affixes = chest.getOrDefault(Apoth.Components.AFFIXES, ItemAffixes.EMPTY);
        var mythic = RarityRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:mythic"));
        helper.assertTrue(chest.has(ModDataComponents.MYTHIC_PLAN) && mythic.equals(chest.get(Apoth.Components.RARITY))
                && !chest.has(Apoth.Components.AFFIX_NAME) && affixes.size() == 1 && affixes.keySet().contains(AffixRegistry.INSTANCE.holder(stalwart))
                && chest.getOrDefault(Apoth.Components.SOCKETS, 0) == MythicIntegration.socketCount(module)
                && gems.size() == 1 && ItemStack.matches(gems.getFirst(), surge), "only the module's projection is visible");
        PhaseRuntime.clear(chest);
        helper.assertTrue(!chest.has(ModDataComponents.MYTHIC_PLAN) && upgrades.stream().noneMatch(chest::has),
                "clearing the projection does not unseal native upgrades");
        PhaseResolver.publish(registry, Gear.CHEST, chest, result);
        var reloaded = ItemStack.parse(registry, chest.save(registry)).orElseThrow();
        var returned = ModuleInventory.remove(reloaded, PhaseResolver.id(module));
        helper.assertTrue(ItemStack.matches(returned, originalModule), "uninstall after reload returns the original module and gem");
        helper.assertTrue(originalArmor.equals(reloaded.save(registry)), "uninstall restores the exact native armor including socket order");
        var books = ModItems.MODULE_ENCHANTMENT.toStack();
        ModuleInventory.syncLinked(reloaded, List.of(books, returned));
        helper.assertTrue(PhaseEnchantments.managed(reloaded) && upgrades.stream().noneMatch(reloaded::has),
                "both projected modules seal their respective upgrades");
        ModuleInventory.syncLinked(reloaded, List.of(books));
        helper.assertTrue(PhaseEnchantments.managed(reloaded) && upgrades.stream().allMatch(component ->
                enchanted.get(component).equals(reloaded.get(component))), "withdrawing mythic keeps the enchantment seal");
        ModuleInventory.syncLinked(reloaded, List.of(returned));
        helper.assertTrue(!PhaseEnchantments.managed(reloaded) && upgrades.stream().noneMatch(reloaded::has),
                "withdrawing the enchantment module keeps the mythic seal");
        ModuleInventory.syncLinked(reloaded, List.of());
        helper.assertTrue(originalArmor.equals(reloaded.save(registry)), "empty bank restores all native upgrades");
    }

    static void wearablesAndSigils(GameTestHelper helper) {
        var level = helper.getLevel();
        var registry = level.registryAccess();
        var module = ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack();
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
        var wearable = ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack();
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
        var malice = Apoth.Items.SIGIL_OF_MALICE.value();
        var supremacy = Apoth.Items.SIGIL_OF_SUPREMACY.value();
        int installed = 0;
        boolean supreme = false;
        for (var sigil : List.of(malice, malice, supremacy, malice)) {
            player.getInventory().add(new ItemStack(sigil, 2));
            int before = player.getInventory().countItem(sigil);
            var button = menu.stationView.rows().stream().filter(row -> row.icon() == sigil)
                    .flatMap(row -> row.buttons().stream()).findFirst().orElseThrow();
            PhaseSession.handle(player, new PhasePackets.Request(menu.stationView.session(), button.action(), false, "", 0));
            helper.assertTrue(menu.confirming() && player.getInventory().countItem(sigil) == before, "sigil preview costs nothing");
            var confirm = new PhasePackets.Request(menu.stationView.session(), PhasePackets.CONFIRM, false, "", 0);
            PhaseSession.handle(player, confirm);
            PhaseSession.handle(player, confirm);
            menu.broadcastChanges();
            helper.assertTrue(player.getInventory().countItem(sigil) == before - 1, "one sigil per confirmation");
            if (sigil == malice) installed++;
            else supreme = true;
            var current = station.getInstalledDevice();
            var info = MythicIntegration.moduleInfo(current);
            helper.assertTrue(info.sigils().equals(new MythicSigils(supreme, installed))
                    && info.strengthPercent() == (supreme ? 150 : 100), "independent sigils and normal cap");
            var pair = new PhaseProfile.Setup(ToolSettings.DEFAULT.withForm(Form.PICK), Map.of(), Map.of(
                    "affix/apotheosis:breaker/attribute/destructive", "malice",
                    "affix/apotheosis:breaker/attribute/experienced", "malice",
                    "affix/apotheosis:breaker/attribute/lengthy", "max"), plan.gun());
            var resolved = PhaseResolver.resolve(registry, Gear.TOOL, tool, pair, List.of(current), ItemEnchantments.EMPTY);
            PhaseResolver.publish(registry, Gear.TOOL, tool, resolved);
            var live = AffixHelper.getAffixes(tool).values();
            float cap = supreme ? 1.5f : 1f;
            helper.assertTrue(resolved.missing().isEmpty() == (installed >= 2) && live.size() == 3
                    && live.stream().filter(affix -> affix.level() == 2f).count() == Math.min(installed, 2)
                    && live.stream().anyMatch(affix -> affix.level() == cap), "one boost per installed sigil");
        }
        var unlocked = station.getInstalledDevice();
        helper.assertTrue(menu.stationView.rows().stream().filter(row -> row.icon() == supremacy)
                .allMatch(row -> row.buttons().isEmpty()), "supremacy cannot be purchased twice");
        var saved = ItemStack.parse(registry, unlocked.save(registry)).orElseThrow();
        helper.assertTrue(new MythicSigils(true, 3).equals(saved.get(ModDataComponents.MYTHIC_SIGILS)), "sigils survive reload");
        var fourBoosts = Map.of("affix/apotheosis:breaker/attribute/destructive", "malice",
                "affix/apotheosis:breaker/attribute/experienced", "malice",
                "affix/apotheosis:breaker/attribute/lengthy", "malice",
                "affix/apotheosis:breaker/attribute/submerged", "malice");
        for (boolean hasSupremacy : new boolean[] {false, true}) {
            saved.set(ModDataComponents.MYTHIC_SIGILS, new MythicSigils(hasSupremacy, 4));
            var missing = new java.util.ArrayList<Component>();
            var actual = MythicIntegration.resolve(Form.PICK, fourBoosts, List.of(saved), missing);
            helper.assertTrue(missing.isEmpty() == hasSupremacy
                    && actual.values().stream().filter("malice"::equals).count() == (hasSupremacy ? 4 : 3),
                    "supremacy waives all extra slots, not the base slots");
        }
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
        var module = ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack();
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

    private static void checkFirmament(GameTestHelper helper, ItemStack module) {
        var level = helper.getLevel();
        var registry = level.registryAccess();
        var quality = RarityRegistry.INSTANCE.holder(ResourceLocation.parse("ae2lt:firmament"));
        var recipe = (LightningAssemblyRecipe) level.getRecipeManager().byKey(
                ResourceLocation.parse("ae2lt:lightning_assembly/firmament_marrow")).orElseThrow().value();
        var breach = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:core/breach")).get();
        var surge = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:the_end/endersurge")).get();
        var perfectBreach = breach.toStack(Purity.PERFECT);
        helper.assertTrue(recipe.inputs().stream().map(input -> input.ingredient()).anyMatch(ingredient ->
                ingredient.test(perfectBreach) && !ingredient.test(breach.toStack(Purity.NORMAL))
                        && !ingredient.test(surge.toStack(Purity.PERFECT))), "marrow requires a perfect Breach gem");
        helper.assertTrue(quality.isBound() && MythicIntegration.moduleInfo(module).strengthPercent() == 100
                && MythicIntegration.socketCount(module) == 8, "ascend directly to full strength and eight sockets");
        var paired = surge.toStack(Purity.PERFECT).copyWithCount(3);
        helper.assertTrue(ModuleInventory.insert(module, paired) && paired.getCount() == 1
                && !ModuleInventory.insert(module, paired), "store two copies per unique gem purity");
        var lower = surge.toStack(Purity.FLAWLESS);
        String lowerId = MythicIntegration.gemId(lower);
        helper.assertTrue(ModuleInventory.insert(module, lower), "other purities have separate storage");
        var ballast = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:core/ballast")).get().toStack(Purity.NORMAL);
        String ordinaryId = MythicIntegration.gemId(ballast);
        var ordinary = ballast.copyWithCount(9);
        helper.assertTrue(ModuleInventory.insert(module, ordinary) && ordinary.getCount() == 1
                && !ModuleInventory.insert(module, ordinary), "store only eight ordinary gems per purity");
        String surgeId = MythicIntegration.gemId(paired);
        var loaded = ItemStack.parse(registry, module.save(registry)).orElseThrow();
        var stock = ModuleInventory.expanded(List.of(loaded));
        var missing = new java.util.ArrayList<Component>();
        var options = new java.util.LinkedHashMap<String, String>();
        for (int slot = 0; slot < 8; slot++) options.put("gem/" + slot, ordinaryId);
        options.put("gem/8", surgeId);
        var full = MythicIntegration.resolve(Form.PICK, options, stock, missing);
        helper.assertTrue(missing.isEmpty() && full.values().stream().filter(ordinaryId::equals).count() == 8
                && !full.containsKey("gem/8") && !ModuleInventory.accepts(loaded, ballast),
                "all eight copies survive reload, with no ninth socket or extra storage");
        options.remove("gem/8");
        options.put("gem/6", surgeId);
        options.put("gem/7", surgeId);
        options.put("affix/apotheosis:breaker/attribute/destructive", "rank:3");
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        var fortune = registry.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.FORTUNE);
        var books = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        books.set(fortune, 3);
        var settings = ToolSettings.DEFAULT.withForm(Form.PICK).withEffects(List.of("minecraft:fortune"));
        var setup = new PhaseProfile.Setup(settings, Map.of(), options, PhaseProfile.Setup.DEFAULT.gun());
        var resolved = PhaseResolver.resolve(registry, Gear.TOOL, tool, setup, List.of(loaded), books.toImmutable());
        PhaseResolver.publish(registry, Gear.TOOL, tool, resolved);
        helper.assertTrue(resolved.missing().isEmpty() && quality.equals(tool.get(Apoth.Components.RARITY))
                && tool.getOrDefault(Apoth.Components.SOCKETS, 0) == 8
                && tool.get(Apoth.Components.SOCKETED_GEMS).stream().filter(stack -> !stack.isEmpty()).count() == 8
                && tool.getEnchantmentLevel(fortune) == 7 && AffixHelper.getAffixes(tool).values().stream()
                .anyMatch(affix -> affix.level() == 0.6f), "two real endersurges and legacy rank after reload");
        options.put("gem/3", lowerId);
        var actual = MythicIntegration.resolve(Form.PICK, options, stock, missing);
        helper.assertTrue(!missing.isEmpty() && !actual.containsKey("gem/3"), "third unique blocked across purities");
        checkFirmamentGemEffects(helper, loaded);
    }

    private static ItemStack projectPair(GameTestHelper helper, ItemStack module, Gear gear, Form form, String path, int expected) {
        var gem = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:" + path)).get().toStack(Purity.PERFECT);
        var source = module.copy();
        ModuleInventory.setContents(source, List.of(gem.copyWithCount(2)));
        String id = MythicIntegration.gemId(gem);
        var setup = new PhaseProfile.Setup(ToolSettings.DEFAULT.withForm(form), Map.of(),
                Map.of("gem/7", id, "gem/6", id), PhaseProfile.Setup.DEFAULT.gun());
        var device = TiangongGameTests.equippedWithCore(gear);
        var registry = helper.getLevel().registryAccess();
        var resolved = PhaseResolver.resolve(registry, gear, device, setup, List.of(source), ItemEnchantments.EMPTY);
        PhaseResolver.publish(registry, gear, device, resolved);
        var sockets = SocketHelper.getGems(device);
        helper.assertTrue(resolved.missing().isEmpty() && resolved.actual().options().containsKey("gem/7")
                && sockets.streamValidGems().count() == expected
                && sockets.get(6).isValid() && sockets.get(7).isValid() == (expected == 2),
                path + " on " + gear + "/" + form + " should project " + expected + " valid gems");
        return device;
    }

    private static void checkGemModifiers(GameTestHelper helper, ItemStack device, Holder<Attribute> attribute, double amount) {
        var attributes = new StackAttributeModifiersEvent(device, StackAttributeModifiers.EMPTY);
        SocketHelper.getGems(device).addModifiers(attributes);
        var modifiers = attributes.getModifiers().stream().filter(entry -> entry.attribute().equals(attribute))
                .map(entry -> entry.modifier()).toList();
        helper.assertTrue(modifiers.size() == 2 && !modifiers.getFirst().id().equals(modifiers.getLast().id())
                && modifiers.stream().allMatch(modifier -> Math.abs(modifier.amount() - amount) < 0.0001),
                "two distinct modifiers on " + attribute + ": " + modifiers);
    }

    private static void checkFirmamentGemEffects(GameTestHelper helper, ItemStack module) {
        checkGemModifiers(helper, projectPair(helper, module, Gear.TOOL, Form.PICK, "core/breach", 2),
                Attributes.BLOCK_INTERACTION_RANGE, 3);
        checkGemModifiers(helper, projectPair(helper, module, Gear.TOOL, Form.SWORD, "overworld/verdant_ruin", 2),
                Attributes.ARMOR, -0.1);
        checkGemModifiers(helper, projectPair(helper, module, Gear.HEAD, Form.AUTO, "overworld/royalty", 2),
                Attributes.MAX_HEALTH, 0.15);

        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "GemPairQA"));
        var damage = helper.getLevel().damageSources();
        var chest = projectPair(helper, module, Gear.CHEST, Form.AUTO, "core/combatant", 2);
        float physical = SocketHelper.getGems(chest).onHurt(damage.playerAttack(player), player, 100);
        helper.assertTrue(Math.abs(physical - 52.5625f) < 0.001f, "two physical reductions apply sequentially");
        var helmet = projectPair(helper, module, Gear.HEAD, Form.AUTO, "the_end/mageslayer", 2);
        player.setHealth(5);
        float magic = SocketHelper.getGems(helmet).onHurt(damage.magic(), player, 10);
        helper.assertTrue(Math.abs(magic - 4.225f) < 0.001f && Math.abs(player.getHealth() - 10.775f) < 0.001f,
                "each mage slayer heals only the magic damage it prevents");
        var sword = projectPair(helper, module, Gear.TOOL, Form.SWORD, "core/combatant", 2);
        double durability = SocketHelper.getGems(sword).getDurabilityBonusPercentage().reduce(0, ApothMiscUtil::duraProd);
        helper.assertTrue(Math.abs(durability - 0.64) < 0.0001, "two durability bonuses use the native product");
        projectPair(helper, module, Gear.TOOL, Form.PICK, "overworld/royalty", 2);
        projectPair(helper, module, Gear.TOOL, Form.PICK, "overworld/verdant_ruin", 1);
        projectPair(helper, module, Gear.TOOL, Form.PICK, "the_nether/molten_breach", 1);
    }

    private static List<PhasePackets.Row> mythicRows(PhaseSession session) {
        session.actions.clear();
        var menu = new PhaseRows(session);
        MythicIntegration.rows(session, menu);
        return menu.rows;
    }

    private static List<PhasePackets.Row> sockets(List<PhasePackets.Row> rows) {
        return rows.stream().filter(row -> row.page() == PhasePackets.Page.MYTHIC && row.section().equals("sockets")).toList();
    }

    private static PhasePackets.Row gemRow(List<PhasePackets.Row> rows, ItemStack gem) {
        return rows.stream().filter(row -> row.section().equals("gems") && row.title().getSiblings().contains(gem.getHoverName()))
                .findFirst().orElseThrow();
    }

    private static void configureTool(PhaseSession session, PhaseProfile.Setup setup) {
        if (!session.context.apply("", Map.of(Gear.TOOL, setup), true)) throw new AssertionError("Unable to configure test tool");
    }

    private static void checkSockets(GameTestHelper helper, PhaseSession session, ItemStack module, ItemStack earth, ItemStack higher) {
        var ballast = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:core/ballast")).get();
        var ordinary = ballast.toStack(Purity.NORMAL);
        var incompatible = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:overworld/royalty")).get().toStack(Purity.NORMAL);
        helper.assertTrue(ModuleInventory.insert(module, ordinary.copyWithCount(2)) && ModuleInventory.insert(module, incompatible.copy()),
                "stock two ordinary gems and a non-sword gem");
        var original = module.copy();
        var profile = session.context.profile;
        var empty = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.SWORD));
        configureTool(session, empty);
        var press = new PhasePackets.Request(PhasePackets.START, 0, false, "", 0);
        var rows = mythicRows(session);
        var cards = sockets(rows);
        helper.assertTrue(cards.size() == 4 && cards.stream().allMatch(row -> row.title().equals(PhaseSession.tr("gem_empty"))
                && row.state() == 0 && row.click() != null && row.buttons().isEmpty() && !row.hint().getString().isEmpty()),
                "four selectable empty sockets without remove actions");
        var disabled = gemRow(rows, incompatible);
        helper.assertTrue(disabled.state() == -1 && disabled.click() == null && disabled.buttons().isEmpty()
                && disabled.hint().equals(PhaseSession.tr("unsupported")), "an incompatible gem explains why it cannot be used");
        helper.assertTrue(session.actions.get(cards.get(2).action()).test(press) && session.selectedSocket == 2,
                "select the third socket");
        cards = sockets(mythicRows(session));
        helper.assertTrue(cards.get(2).state() == 1 && cards.stream().filter(row -> row.state() == 1).count() == 1
                && session.actions.get(cards.get(2).action()).test(press) && session.selectedSocket == -1,
                "click the selected socket again to deselect it");
        session.actions.get(sockets(mythicRows(session)).get(2).action()).test(press);
        var group = mythicRows(session).stream().filter(row -> row.title().getString().startsWith("▸ ")).findFirst().orElseThrow();
        helper.assertTrue(session.actions.get(group.action()).test(press) && session.selectedSocket == 2,
                "expanding purities keeps the target socket");
        var insert = session.actions.get(gemRow(mythicRows(session), earth).action());
        helper.assertTrue(!insert.test(new PhasePackets.Request(PhasePackets.START, 0, false, "", 1))
                && profile.get(Gear.TOOL).equals(empty) && session.selectedSocket == 2, "a forged position cannot redirect a click");
        helper.assertTrue(insert.test(press) && session.selectedSocket == -1 && !insert.test(press)
                && MythicIntegration.gemId(earth).equals(profile.get(Gear.TOOL).options().get("gem/2"))
                && !profile.get(Gear.TOOL).options().containsKey("gem/0"), "fill exactly the selected socket once");
        cards = sockets(mythicRows(session));
        helper.assertTrue(cards.get(2).title().equals(earth.getHoverName()) && cards.get(2).state() == 0
                && cards.get(2).buttons().getFirst().label().equals("remove"), "occupied title has no index or selection marker");
        session.actions.get(cards.get(1).action()).test(press);
        rows = mythicRows(session);
        var duplicate = gemRow(rows, higher);
        helper.assertTrue(duplicate.click() == null && duplicate.buttons().isEmpty() && duplicate.state() == -1
                && duplicate.title().getSiblings().contains(PhaseSession.tr("gem_unique_used", 3)),
                "another purity cannot duplicate a unique gem in a different socket");
        session.actions.get(sockets(rows).get(2).action()).test(press);
        var replace = session.actions.get(gemRow(mythicRows(session), higher).action());
        var before = profile.get(Gear.TOOL);
        helper.assertTrue(!replace.test(press) && !session.confirm.isEmpty() && session.selectedSocket == 2
                && profile.get(Gear.TOOL).equals(before), "replacing the same unique type in place still requires confirmation");
        var withdrawn = module.copy();
        ModuleInventory.setContents(withdrawn, List.of(earth));
        session.context.bank.originals.set(0, withdrawn);
        helper.assertTrue(!replace.test(press) && session.status.equals(PhaseSession.tr("gem_shortage"))
                && session.selectedSocket == 2 && profile.get(Gear.TOOL).equals(before), "confirmation rechecks the requested purity");
        session.context.bank.originals.set(0, module);
        helper.assertTrue(replace.test(press) && session.selectedSocket == -1
                && MythicIntegration.gemId(higher).equals(profile.get(Gear.TOOL).options().get("gem/2")),
                "confirm a purity change in the occupied socket");
        session.confirm = "";
        for (int slot = 0; slot < 2; slot++) {
            var available = gemRow(mythicRows(session), ordinary);
            var auto = available.buttons().stream().filter(button -> button.label().equals("socket_gem")).findFirst().orElseThrow();
            helper.assertTrue(available.title().getSiblings().contains(PhaseSession.tr("gem_usage", slot, 2))
                    && session.actions.get(auto.action()).test(press)
                    && MythicIntegration.gemId(ordinary).equals(profile.get(Gear.TOOL).options().get("gem/" + slot)),
                    "auto-fill the first empty socket, counting copies in the stack");
        }
        rows = mythicRows(session);
        var exhausted = gemRow(rows, ordinary);
        helper.assertTrue(exhausted.click() == null && exhausted.buttons().isEmpty() && exhausted.state() == -1
                && exhausted.title().getSiblings().contains(PhaseSession.tr("gem_usage", 2, 2))
                && exhausted.title().getSiblings().contains(PhaseSession.tr("gem_shortage")), "no third copy in storage");
        var remove = sockets(rows).get(2).buttons().getFirst();
        helper.assertTrue(session.actions.get(remove.action()).test(press) && !profile.get(Gear.TOOL).options().containsKey("gem/2")
                && profile.get(Gear.TOOL).options().containsKey("gem/1") && sockets(mythicRows(session)).get(2).buttons().isEmpty()
                && ItemStack.matches(original, module), "remove only the chosen projection and leave the originals untouched");
        String lower = MythicIntegration.gemId(ballast.toStack(Purity.FLAWED));
        configureTool(session, new PhaseProfile.Setup(empty.tool(), Map.of(), Map.of("gem/3", lower), empty.gun()));
        rows = mythicRows(session);
        helper.assertTrue(sockets(rows).get(3).title().equals(ordinary.getHoverName())
                && gemRow(rows, ordinary).title().getSiblings().contains(PhaseSession.tr("gem_usage", 1, 2)),
                "when a higher purity fills a preset, charge its actual stack in the display");
        var filter = rows.stream().filter(row -> row.title().equals(PhaseSession.tr("gem_filter"))).findFirst().orElseThrow();
        helper.assertTrue(session.actions.get(filter.action()).test(press) && mythicRows(session).stream()
                .noneMatch(row -> row.title().getSiblings().contains(incompatible.getHoverName())),
                "the form filter hides incompatible gems without hiding the sockets");
        session.filterCompatibleGems = false;
        session.expandedGemType = "";

        var ascended = module.copy();
        ascended.set(ModDataComponents.FIRMAMENT_ASCENDED, true);
        ascended.set(ModDataComponents.MYTHIC_LEVEL, 4);
        ModuleInventory.setContents(ascended, List.of(ordinary.copyWithCount(8)));
        session.context.bank.originals.set(0, ascended);
        var previous = profile.get(Gear.TOOL);
        var filled = new java.util.LinkedHashMap<String, String>();
        for (int slot = 0; slot < 6; slot++) filled.put("gem/" + slot, MythicIntegration.gemId(ordinary));
        configureTool(session, new PhaseProfile.Setup(empty.tool(), Map.of(), filled, empty.gun()));
        for (int slot = 6; slot < 8; slot++) {
            cards = sockets(mythicRows(session));
            helper.assertTrue(cards.size() == 8 && session.actions.get(cards.get(slot).action()).test(press)
                    && session.selectedSocket == slot, "select Firmament socket " + (slot + 1));
            var add = gemRow(mythicRows(session), ordinary);
            helper.assertTrue(session.actions.get(add.action()).test(press)
                    && MythicIntegration.gemId(ordinary).equals(profile.get(Gear.TOOL).options().get("gem/" + slot)),
                    "fill Firmament socket " + (slot + 1));
        }
        rows = mythicRows(session);
        var lastRemove = sockets(rows).get(7).buttons().getFirst();
        helper.assertTrue(gemRow(rows, ordinary).title().getSiblings().contains(PhaseSession.tr("gem_usage", 8, 8))
                && session.actions.get(lastRemove.action()).test(press) && !profile.get(Gear.TOOL).options().containsKey("gem/7")
                && profile.get(Gear.TOOL).options().keySet().stream().filter(key -> key.startsWith("gem/")).count() == 7
                && ModuleInventory.remaining(ascended, ordinary) == 0,
                "remove only socket eight and keep all originals");
        var verdant = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:overworld/verdant_ruin")).get();
        var lesser = verdant.toStack(Purity.FLAWLESS);
        var perfect = verdant.toStack(Purity.PERFECT);
        ModuleInventory.setContents(ascended, List.of(lesser, perfect));
        var pair = Map.of("gem/6", MythicIntegration.gemId(lesser), "gem/7", MythicIntegration.gemId(perfect));
        configureTool(session, new PhaseProfile.Setup(empty.tool(), Map.of(), pair, empty.gun()));
        helper.assertTrue(session.context.form(Form.PICK), "switch to a single-effect form with a pair installed");
        rows = sockets(mythicRows(session));
        helper.assertTrue(rows.get(6).hint().getString().contains(PhaseSession.tr("gem_single_effect", 8).getString())
                && profile.get(Gear.TOOL).options().entrySet().containsAll(pair.entrySet()),
                "keep the lower purity dormant without dropping its configuration");
        helper.assertTrue(session.context.form(Form.SWORD) && sockets(mythicRows(session)).stream().skip(6)
                .allMatch(card -> card.hint().getSiblings().contains(PhaseSession.tr("gem_usage", 1, 1))),
                "restore both gems on returning to a compatible form");
        session.context.bank.originals.set(0, module);
        configureTool(session, previous);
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
        var stock = List.of(ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack(), gem, gem.copy());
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
        bank.deposit(ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack());
        var savedModule = bank.originals.getFirst();
        var higherEarth = GemRegistry.INSTANCE.holder(ResourceLocation.parse("apotheosis:overworld/earth")).get().toStack(Purity.PERFECT);
        helper.assertTrue(ModuleInventory.insert(savedModule, gem.copy()) && !ModuleInventory.insert(savedModule, gem.copy())
                && ModuleInventory.insert(savedModule, higherEarth.copy()) && !ModuleInventory.insert(savedModule, higherEarth)
                && higherEarth.getCount() == 1, "each purity accepts exactly one unique gem");
        configureTool(session, setup);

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
        for (var form : List.of(Form.PICK, Form.SWORD, Form.WRENCH)) {
            configureTool(config, setup.tool(base.withForm(form)));
            var sockets = sockets(mythicRows(config));
            var view = new PhasePackets.View(UUID.randomUUID(), false, false, Component.empty(), Component.empty(),
                    Component.empty(), false, Component.empty(), List.of(), sockets, List.of(), -1, 0, 0, "");
            var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registry);
            try {
                PhasePackets.View.CODEC.encode(buf, view);
                var socket = PhasePackets.View.CODEC.decode(buf).rows().getFirst();
                helper.assertTrue(ItemStack.isSameItemSameComponents(socket.iconStack(), gem)
                        && socket.title().getString().contains(gem.getHoverName().getString()), "socket identity " + form);
                if (form == Form.WRENCH) {
                    var hint = socket.hint().toString();
                    helper.assertTrue(socket.state() == 0 && hint.contains("ae2lt.phase.paused")
                            && !hint.contains("fortune") && !hint.contains("sharpness"), "paused socket hides bonus");
                } else {
                    var effect = form == Form.PICK ? "fortune" : "sharpness";
                    helper.assertTrue(socket.hint().toString().contains(effect), "socket bonus " + socket.hint());
                }
            } finally {
                buf.release();
            }
        }
        configureTool(config, setup);
        var press = new PhasePackets.Request(PhasePackets.START, 0, false, "", 0);
        var rows = mythicRows(session);
        helper.assertTrue(rows.size() == 4 && !rows.getFirst().buttons().isEmpty()
                && rows.stream().allMatch(row -> row.page() == PhasePackets.Page.FORGE)
                && rows.stream().noneMatch(row -> row.section().equals("affix") || row.section().equals("sockets")
                        || row.buttons().stream().anyMatch(button -> button.label().equals("socket_gem"))),
                "the workstation lists only what costs items");
        int upgrade = rows.getFirst().buttons().getFirst().action();
        var chosen = mythicRows(config);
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
                "railgun accepts looting but not sharpness");
        var gunTips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        linkedGun.getItem().appendHoverText(linkedGun, net.minecraft.world.item.Item.TooltipContext.of(level), gunTips,
                net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(gunTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.mythic_header")),
                "Railgun tooltip shows mythic gem/affix summary");

        player.setItemInHand(InteractionHand.OFF_HAND, linkedGun);
        var shortcut = new PhaseSession(player, null, true);
        shortcut.context = new PhaseActions(player, player.getUUID(), bank);
        var profile = shortcut.context.profile;
        var toolBefore = profile.get(Gear.TOOL);
        String gunAffix = "affix/apotheosis:melee/attribute/violent";
        profile.wheel.addFirst("s:GUN:" + gunAffix);
        var actionRow = new PhaseRows(shortcut).build().getFirst();
        helper.assertTrue(shortcut.gear == Gear.TOOL && actionRow.click() != null, "offhand affix available on tool shortcut list");
        helper.assertTrue(shortcut.actions.get(actionRow.action()).test(press), "activate the gun affix shortcut");
        helper.assertTrue(profile.get(Gear.GUN).options().containsKey(gunAffix) && profile.get(Gear.TOOL).equals(toolBefore),
                "the offhand gun shortcut never overwrites the selected tool");
        profile.wheel.removeFirst();
        player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);

        checkSockets(helper, config, savedModule, gem, higherEarth);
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
        configureTool(session, new PhaseProfile.Setup(
                ToolSettings.DEFAULT.withForm(Form.SWORD), Map.of(), fullSlots, setup.gun()));
        var groupedRows = mythicRows(config);
        savedModule.set(ModDataComponents.MYTHIC_SOCKET_MODIFIER, 1);
        helper.assertTrue(MythicIntegration.socketCount(savedModule) == 4
                && groupedRows.stream().filter(row -> row.section().equals("sockets")).count() == 4
                && mythicRows(session).stream().flatMap(row -> row.buttons().stream()).noneMatch(button ->
                button.label().equals("socket") || button.label().equals("improve")), "four fixed sockets even on a legacy module");
        var groupRow = groupedRows.stream().filter(r -> r.title().getString().startsWith("▸ ")).findFirst();
        helper.assertTrue(groupRow.isPresent() && MythicIntegration.gemId(groupRow.get().iconStack()).equals(oId),
                "gem group shows the highest purity");
        helper.assertTrue(config.actions.get(groupRow.get().action()).test(press), "expand gem type group");

        var otherRow = gemRow(mythicRows(config), compatibleGems.get(5));
        var slots = otherRow.buttons().stream().filter(button -> button.label().equals("slot")).toList();
        helper.assertTrue(ItemStack.isSameItemSameComponents(otherRow.iconStack(), compatibleGems.get(5)),
                "expanded gem shows its own purity");
        helper.assertTrue(slots.size() == 4 && slots.stream().allMatch(PhasePackets.Button::menu)
                && otherRow.buttons().stream().noneMatch(button -> button.label().equals("socket_gem")),
                "full sockets offer a slot menu");
        var first = new PhasePackets.Request(PhasePackets.START, 0, false, "", slots.getFirst().position());
        helper.assertTrue(!config.actions.get(slots.getLast().action()).test(first) && config.confirm.isEmpty(),
                "the full-socket menu binds each action to its advertised position");
        helper.assertTrue(!config.actions.get(slots.getFirst().action()).test(first)
                && !oId.equals(session.context.profile.get(Gear.TOOL).options().get("gem/0")), "replacing asks first");
        helper.assertTrue(config.actions.get(slots.getFirst().action()).test(first)
                && oId.equals(session.context.profile.get(Gear.TOOL).options().get("gem/0")), "gem/0 replaced");
        config.confirm = "";
        var full = sockets(mythicRows(config));
        helper.assertTrue(config.actions.get(full.get(3).action()).test(press), "select a socket even when full");
        var direct = gemRow(mythicRows(config), compatibleGems.get(0));
        helper.assertTrue(direct.click() != null && direct.buttons().stream().noneMatch(PhasePackets.Button::menu)
                && !config.actions.get(direct.action()).test(press) && config.selectedSocket == 3 && !config.confirm.isEmpty()
                && config.actions.get(direct.action()).test(press) && config.selectedSocket == -1
                && fullSlots.get("gem/0").equals(config.context.current(Gear.TOOL).options().get("gem/3"))
                && oId.equals(config.context.current(Gear.TOOL).options().get("gem/0")),
                "a selected full socket bypasses the menu, not the confirmation");
        config.confirm = "";

        var filterToggle = mythicRows(config).stream()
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
        var untouched = ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack();
        var second = ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack();
        library.originals.add(untouched);
        library.originals.add(second);
        var workbench = new com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu(6, player.getInventory(), station);
        player.containerMenu = workbench;
        workbench.broadcastChanges();
        workbench.navigate("library", 0);
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.mythicAvailable == 0 && workbench.forging == 0, "ambiguous bank needs an explicit target");
        workbench.navigate("enter", 1);
        helper.assertTrue(workbench.mythicAvailable == 1, "opened mythic module offers management");
        workbench.navigate("page", 1);
        workbench.navigate("forge", 0);
        workbench.navigate("gems", 0);
        helper.assertTrue(workbench.gridVisible() && workbench.parent == 1 && workbench.page == 1,
                "switching between management and inventory keeps the selected module and page");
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
        workbench.navigate("back", 0);
        helper.assertTrue(workbench.parent == -1 && workbench.tab == com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu.LIBRARY
                && workbench.gridVisible(), "management returns directly to the library");
        workbench.navigate("assembly", 0);
        var linkedTool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        linkedTool.set(ModDataComponents.PHASE_OWNER, store.station(station));
        station.getDeviceInventory().setItemDirect(0, linkedTool);
        workbench.broadcastChanges();
        workbench.navigate("projected_forge", 1);
        helper.assertTrue(workbench.forging == 1 && workbench.parent == 1, "management targets the second projected original");
        workbench.navigate("back", 0);
        workbench.navigate("projected", 0);
        helper.assertTrue(workbench.gridVisible() && workbench.parent == 0, "projection inventory targets the first original");
        workbench.navigate("back", 0);
        station.getDeviceInventory().setItemDirect(0, ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack());
        workbench.broadcastChanges();
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.forging == 1 && workbench.parent < 0, "standalone module opens its own page");
        var marrow = ModItems.FIRMAMENT_MARROW.get();
        int ascend = workbench.stationView.rows().stream().flatMap(row -> row.buttons().stream())
                .filter(button -> button.label().equals("ascend")).findFirst().orElseThrow().action();
        inventory.setItem(10, new ItemStack(marrow, 32));
        inventory.setItem(11, new ItemStack(marrow, 32));
        int previousLevels = player.experienceLevel;
        PhaseSession.handle(player, new PhasePackets.Request(workbench.stationView.session(), ascend, false, "", 0));
        helper.assertTrue(workbench.confirming() && inventory.countItem(marrow) == 64, "ascension preview is free");
        inventory.removeItem(11, 1);
        PhaseSession.handle(player, new PhasePackets.Request(workbench.stationView.session(), PhasePackets.CONFIRM, false, "", 0));
        helper.assertTrue(inventory.countItem(marrow) == 63 && MythicIntegration.socketCount(station.getInstalledDevice()) == 4,
                "ascension rechecks the material before spending");
        inventory.setItem(11, new ItemStack(marrow, 32));
        workbench.broadcastChanges();
        int retry = workbench.stationView.rows().stream().flatMap(row -> row.buttons().stream())
                .filter(button -> button.label().equals("ascend")).findFirst().orElseThrow().action();
        PhaseSession.handle(player, new PhasePackets.Request(workbench.stationView.session(), retry, false, "", 0));
        var ascendConfirm = new PhasePackets.Request(workbench.stationView.session(), PhasePackets.CONFIRM, false, "", 0);
        PhaseSession.handle(player, ascendConfirm);
        PhaseSession.handle(player, ascendConfirm);
        workbench.broadcastChanges();
        helper.assertTrue(inventory.countItem(marrow) == 0 && player.experienceLevel == previousLevels
                && workbench.stationView.rows().stream().flatMap(row -> row.buttons().stream()).noneMatch(button ->
                button.label().equals("ascend") || button.label().equals("upgrade")), "ascension is permanent and costs no levels");
        checkFirmament(helper, station.getInstalledDevice().copy());
        workbench.navigate("gems", 0);
        helper.assertTrue(workbench.gridVisible(), "return to gem inventory");
        var localTool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        station.getDeviceInventory().setItemDirect(0, localTool);
        helper.assertTrue(station.installOneModule(registry, ModItems.MODULE_MYTHIC_ENHANCEMENT.toStack()), "install local mythic module");
        workbench.broadcastChanges();
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.forging == 1 && ModuleInventory.mythic(workbench.managedModule()),
                "assembly opens the installed module directly");
        workbench.navigate("back", 0);
        helper.assertTrue(workbench.assemblyRoot(), "management returns to installed modules");
        helper.assertTrue(station.installOneModule(registry, ModItems.MODULE_ENCHANTMENT.toStack()), "install enchantment alongside mythic");
        workbench.broadcastChanges();
        int enchantIndex = ModuleInventory.mythic(workbench.getInstalledModuleList().getFirst()) ? 1 : 0;
        workbench.navigate("forge", enchantIndex);
        helper.assertTrue(workbench.assemblyRoot() && workbench.forging == 0, "enchantment row cannot open another module's management");
        workbench.navigate("manage", enchantIndex);
        workbench.navigate("forge", 0);
        helper.assertTrue(workbench.gridVisible() && workbench.mythicAvailable == 0
                && workbench.managedModule().is(ModItems.MODULE_ENCHANTMENT), "enchantment module is inventory only");
        workbench.removed(player);
    }
}
