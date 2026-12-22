package com.moakiee.ae2lt.tiangong;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.channel.embedded.EmbeddedChannel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.storage.MEStorage;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;

import com.moakiee.ae2lt.item.railgun.RailgunChargeTier;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.logic.railgun.DamageContext;
import com.moakiee.ae2lt.logic.railgun.RailgunBinding;
import com.moakiee.ae2lt.logic.railgun.RailgunChainResolver;
import com.moakiee.ae2lt.logic.railgun.RailgunFireService;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

final class MagnetChecks {
    private static final BlockPos BASE = new BlockPos(2, 2, 2);

    private MagnetChecks() {}

    private static ServerPlayer player(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "MagnetQA"));
        player.setGameMode(GameType.SURVIVAL);
        player.setPos(helper.absolutePos(BASE.above()).getCenter());
        return player;
    }

    private static List<ItemEntity> drops(ServerPlayer player, ItemStack tool, int count) {
        var items = new ArrayList<ItemEntity>();
        items.add(new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIAMOND, count)));
        NeoForge.EVENT_BUS.post(new BlockDropsEvent(player.serverLevel(), player.blockPosition(), Blocks.DIAMOND_BLOCK.defaultBlockState(),
                null, items, player, tool));
        return items;
    }

    static void ultimine(GameTestHelper helper) throws ReflectiveOperationException {
        var level = helper.getLevel();
        var cookie = CommonListenerCookie.createInitial(new GameProfile(UUID.randomUUID(), "UltimineQA"), false);
        var player = new ServerPlayer(level.getServer(), level, cookie.gameProfile(), cookie.clientInformation());
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        new ServerGamePacketListenerImpl(level.getServer(), connection, player, cookie) {
            @Override
            public void send(Packet<?> packet, PacketSendListener listener) {}
        };
        var ultimine = Class.forName("dev.ftb.mods.ftbultimine.FTBUltimine");
        var instance = ultimine.getField("instance").get(null);
        var press = ultimine.getMethod("setKeyPressed", ServerPlayer.class, boolean.class);
        try {
            player.setGameMode(GameType.SURVIVAL);
            var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
            TiangongModuleStorage.INSTANCE.installOne(tool, ModItems.MAGNET_MODULE.toStack());
            player.setItemInHand(InteractionHand.MAIN_HAND, tool);
            var start = helper.absolutePos(BASE.above());
            player.setPos(start.getX() + 0.5, start.getY() - 1, start.getZ() - 1.5);
            player.setYRot(0);
            player.setXRot(0);
            for (int offset = 0; offset < 3; offset++) level.setBlockAndUpdate(start.south(offset), Blocks.GOLD_BLOCK.defaultBlockState());
            press.invoke(instance, player, true);
            player.gameMode.destroyBlock(start);
            for (int offset = 0; offset < 3; offset++) helper.assertTrue(level.getBlockState(start.south(offset)).isAir(),
                    "FTB Ultimine broke connected block " + offset);
            helper.assertTrue(player.getInventory().countItem(Items.GOLD_BLOCK) == 3, "one pickup per chained block");
            helper.assertTrue(level.getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(6),
                    item -> item.getItem().is(Items.GOLD_BLOCK)).isEmpty(), "no duplicate FTB collector drops");
        } finally {
            press.invoke(instance, player, false);
            channel.finishAndReleaseAll();
        }
    }

    private static DamageSource attack(ServerPlayer player, ItemStack weapon, Form form, LivingEntity victim) {
        var level = player.serverLevel();
        if (form != Form.RAILGUN) {
            player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            return level.damageSources().playerAttack(player);
        }
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        player.setItemInHand(InteractionHand.OFF_HAND, weapon);
        var damage = DamageContext.buildBeam(player, RailgunModuleStorage.effective(weapon), level, false);
        RailgunFireService.applyAll(level, player, List.of(new RailgunChainResolver.Hit(victim, 1, false, false)),
                damage, weapon, RailgunChargeTier.HV);
        return victim.getLastDamageSource();
    }

    static void mythicLoot(GameTestHelper helper, Gear gear, Form form) {
        var player = player(helper);
        var level = helper.getLevel();
        var weapon = TiangongGameTests.equippedWithCore(gear);
        weapon.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        var mythic = ModItems.MYTHIC_MODULE.toStack();
        mythic.set(ModDataComponents.MYTHIC_LEVEL, 4);
        var stock = List.of(ModItems.MAGNET_MODULE.toStack(), mythic, ModItems.RAILGUN_FORM_MODULE.toStack());
        String scavenger = "apothic_enchanting:scavenger";
        String festive = "affix/apotheosis:melee/festive";
        var enchant = PhaseEnchantments.lookup(level.registryAccess(), scavenger);
        var books = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        books.set(enchant, 41);
        var setup = new PhaseProfile.Setup(ToolSettings.DEFAULT.withForm(form).withEffects(List.of(scavenger)),
                Map.of(), Map.of(festive, "max"), RailgunSettings.DEFAULT);
        var resolved = PhaseResolver.resolve(level.registryAccess(), gear, weapon, setup, stock, books.toImmutable());
        PhaseResolver.publish(level.registryAccess(), gear, weapon, resolved);
        String label = gear + "/" + form;
        helper.assertTrue(resolved.missing().isEmpty() && weapon.getEnchantmentLevel(enchant) == 41,
                label + " Scavenger available, level=" + weapon.getEnchantmentLevel(enchant) + ", missing=" + resolved.missing());
        var victim = helper.spawn(EntityType.COW, BASE.above());
        var source = attack(player, weapon, form, victim);
        helper.assertTrue(source != null && source.getWeaponItem() == weapon, label + " actual weapon");
        var inventory = player.getInventory();
        boolean burst = false;
        for (int attempt = 0; attempt < 512 && !burst; attempt++) {
            for (int slot = 1; slot < inventory.items.size(); slot++) inventory.setItem(slot, ItemStack.EMPTY);
            var loot = new ArrayList<>(List.of(new ItemEntity(level, 0, 0, 0, new ItemStack(Items.EMERALD))));
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(victim, source, loot, true));
            helper.assertTrue(loot.isEmpty() && inventory.countItem(Items.BEEF) > 0, label + " native Scavenger re-roll collected");
            int collected = inventory.countItem(Items.EMERALD);
            helper.assertTrue(collected == 1 || collected == 21, label + " exact native festive yield: " + collected);
            burst = collected == 21;
        }
        helper.assertTrue(burst, label + " native festive bonus collected");
        var teleport = new PhaseProfile.Setup(ToolSettings.DEFAULT.withForm(form), Map.of(),
                Map.of("affix/apotheosis:generic/telepathic", "max"), RailgunSettings.DEFAULT.withMagnetMode(RailgunSettings.MagnetMode.OFF));
        PhaseResolver.publish(level.registryAccess(), gear, weapon, PhaseResolver.resolve(level.registryAccess(), gear,
                weapon, teleport, stock, ItemEnchantments.EMPTY));
        var teleported = new ArrayList<>(List.of(new ItemEntity(level, 0, 0, 0, new ItemStack(Items.EMERALD))));
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(victim, source, teleported, true));
        helper.assertTrue(teleported.size() == 1 && teleported.getFirst().position().equals(player.position()),
                label + " telepathic uses the correct weapon when magnet is off");
        String knowledge = "apothic_enchanting:knowledge_of_the_ages";
        var conversion = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        conversion.set(PhaseEnchantments.lookup(level.registryAccess(), knowledge), 1);
        var wisdom = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(form).withEffects(List.of(knowledge)));
        PhaseResolver.publish(level.registryAccess(), gear, weapon, PhaseResolver.resolve(level.registryAccess(), gear,
                weapon, wisdom, stock, conversion.toImmutable()));
        int before = inventory.countItem(Items.BEEF);
        var converted = new ArrayList<>(List.of(new ItemEntity(level, 0, 0, 0, new ItemStack(Items.BEEF))));
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(victim, source, converted, true));
        var orbs = level.getEntitiesOfClass(ExperienceOrb.class, victim.getBoundingBox().inflate(1));
        helper.assertTrue(converted.isEmpty() && inventory.countItem(Items.BEEF) == before
                && orbs.stream().mapToInt(ExperienceOrb::getValue).sum() == 25, label + " XP conversion precedes magnet");
        orbs.forEach(ExperienceOrb::discard);
        victim.discard();
    }

    static void sources(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(helper);
        var inventory = player.getInventory();
        var module = ModItems.MAGNET_MODULE.toStack();
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        var gun = TiangongGameTests.equippedWithCore(Gear.GUN);
        var tools = TiangongModuleStorage.INSTANCE;
        var guns = RailgunModuleStorage.INSTANCE;
        helper.assertTrue(tools.installOne(tool, module) && !tools.canInstallOne(tool, module)
                && guns.installOne(gun, module) && !guns.canInstallOne(gun, module), "one magnet per handheld");
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var stray = new ItemEntity(level, player.getX(), player.getY(), player.getZ(), new ItemStack(Items.DIAMOND, 3));
        level.addFreshEntity(stray);
        Block.dropResources(Blocks.GOLD_BLOCK.defaultBlockState(), level, player.blockPosition(), null, player, tool.copy());
        helper.assertTrue(inventory.countItem(Items.GOLD_BLOCK) == 1 && inventory.countItem(Items.DIAMOND) == 0
                && !stray.isRemoved() && stray.getItem().getCount() == 3, "only this block's loot, never nearby items");
        stray.discard();
        helper.assertTrue(drops(player, new ItemStack(Items.DIAMOND_PICKAXE), 3).size() == 1
                && drops(player, ItemStack.EMPTY, 3).size() == 1, "unrelated tools cannot borrow held magnet");
        var cow = helper.spawn(EntityType.COW, BASE.above());
        var unrelated = new ArrayList<>(List.of(new ItemEntity(level, 0, 0, 0, new ItemStack(Items.EMERALD))));
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(cow, level.damageSources().thorns(player), unrelated, true));
        helper.assertTrue(unrelated.size() == 1 && inventory.countItem(Items.EMERALD) == 0, "no thorns loot");
        cow.hurt(level.damageSources().playerAttack(player), 100);
        int beef = inventory.countItem(Items.BEEF);
        helper.assertTrue(beef > 0, "Tiangong melee loot");
        var victim = helper.spawn(EntityType.COW, BASE.above());
        var trident = new ThrownTrident(level, player, new ItemStack(Items.TRIDENT));
        var source = level.damageSources().trident(trident, player);
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(victim, source, unrelated, true));
        helper.assertTrue(unrelated.size() == 1, "an ordinary trident never borrows the held magnet");
        MagnetDrops.markTrident(tool, trident);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.STICK));
        NeoForge.EVENT_BUS.post(new LivingDropsEvent(victim, source, unrelated, true));
        helper.assertTrue(unrelated.isEmpty() && inventory.countItem(Items.EMERALD) == 1, "projected trident after swapping hands");
        player.setItemInHand(InteractionHand.OFF_HAND, gun);
        var damage = DamageContext.buildBeam(player, RailgunModuleStorage.entryData(gun), level, false);
        RailgunFireService.applyAll(level, player, List.of(new RailgunChainResolver.Hit(victim, 100, false, false)),
                damage, gun, RailgunChargeTier.HV);
        helper.assertTrue(inventory.countItem(Items.BEEF) > beef, "offhand railgun kill uses firing stack");
        var terrain = gun.copy();
        helper.assertTrue(guns.uninstallOne(gun, "magnet").is(ModItems.MAGNET_MODULE)
                && drops(player, gun, 1).size() == 1 && drops(player, terrain, 1).isEmpty(), "queued terrain uses shot snapshot");
        helper.assertTrue(tools.uninstallOne(tool, TiangongModuleEntries.id(module)).is(ModItems.MAGNET_MODULE)
                && !MagnetDrops.installed(tool), "physical removal disables magnet");
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var bank = PhaseStorage.get(player).own(player);
        helper.assertTrue(bank.deposit(module.copy()) && !bank.deposit(module.copy()), "shared magnet cap");
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        gun.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        PhaseRuntime.refresh(player);
        helper.assertTrue(MagnetDrops.installed(tool) && MagnetDrops.installed(gun)
                && !RailgunModuleStorage.effective(tool).hasCore(), "one shared magnet, no railgun form required");
        var session = new PhaseSession(player, null, false);
        session.context = new PhaseActions(player, player.getUUID(), bank);
        session.gear = Gear.TOOL;
        var press = new PhasePackets.Request(PhasePackets.START, 0, false, "", 0);
        for (var expected : List.of(RailgunSettings.MagnetMode.OFF, RailgunSettings.MagnetMode.INVENTORY,
                RailgunSettings.MagnetMode.OFF)) {
            session.actions.clear();
            var rows = new PhaseRows(session).build().stream().filter(entry -> entry.page() == PhasePackets.Page.MODULES
                    && entry.icon() == ModItems.MAGNET_MODULE.get()).toList();
            var header = rows.getFirst();
            var destination = rows.getLast();
            helper.assertTrue(rows.size() == 2 && header.moduleId().equals("TOOL:@magnet") && header.optionKey().isEmpty()
                    && header.value() == null && header.check() >= 0 && header.moduleId().equals(destination.moduleId())
                    && destination.optionKey().equals("destination") && destination.value() != null && destination.check() < 0,
                    "magnet power and destination use the same module group");
            if (header.check() == 0) {
                helper.assertTrue(session.actions.get(destination.action()).test(press), "preset inventory while off");
                PhaseRuntime.refresh(player);
                helper.assertTrue(!drops(player, tool, 2).isEmpty(), "changing the target does not enable the magnet");
            }
            helper.assertTrue(session.actions.get(header.action()).test(press), "toggle magnet in G");
            PhaseRuntime.refresh(player);
            helper.assertTrue(tool.get(ModDataComponents.RAILGUN_SETTINGS).magnetMode() == expected, "mode " + expected);
        }
        helper.assertTrue(HandheldModules.destination(session.context.current(Gear.TOOL)) == RailgunSettings.MagnetMode.INVENTORY,
                "turning off remembers the configured target");
        helper.assertTrue(!drops(player, tool, 2).isEmpty() && drops(player, gun, 2).isEmpty(), "independent per-device switch");
        for (int slot = 0; slot < inventory.items.size(); slot++) inventory.setItem(slot, new ItemStack(Items.STONE, 64));
        inventory.setItem(1, new ItemStack(Items.DIAMOND, 62));
        var overflow = drops(player, terrain, 5);
        helper.assertTrue(inventory.countItem(Items.DIAMOND) == 64 && overflow.size() == 1
                && overflow.getFirst().getItem().getCount() == 3, "partial insertion leaves exact remainder");
        helper.succeed();
    }

    private static void telepathicNetwork(GameTestHelper helper, MEStorage storage, Gear gear, Form form) {
        var level = helper.getLevel();
        var player = player(helper);
        var weapon = TiangongGameTests.equippedWithCore(gear);
        weapon.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        weapon.set(AEComponents.WIRELESS_LINK_TARGET, GlobalPos.of(level.dimension(), helper.absolutePos(BASE.north())));
        var stock = List.of(ModItems.MAGNET_MODULE.toStack(), ModItems.MYTHIC_MODULE.toStack(), ModItems.RAILGUN_FORM_MODULE.toStack());
        var setup = new PhaseProfile.Setup(ToolSettings.DEFAULT.withForm(form), Map.of(),
                Map.of("affix/apotheosis:generic/telepathic", "max"), RailgunSettings.DEFAULT);
        var result = PhaseResolver.resolve(level.registryAccess(), gear, weapon, setup, stock, ItemEnchantments.EMPTY);
        PhaseResolver.publish(level.registryAccess(), gear, weapon, result);
        String label = gear + "/" + form;
        helper.assertTrue(result.missing().isEmpty() && MagnetDrops.installed(weapon), label + " both modules active");
        var pos = player.blockPosition().east(2);
        var drop = new ItemEntity(level, pos.getX(), pos.getY(), pos.getZ(), new ItemStack(Items.DIAMOND, 5));
        var loot = new ArrayList<>(List.of(drop));
        if (form == Form.PICK) {
            player.setItemInHand(InteractionHand.MAIN_HAND, weapon);
            NeoForge.EVENT_BUS.post(new BlockDropsEvent(level, pos, Blocks.DIAMOND_ORE.defaultBlockState(), null, loot, player, weapon.copy()));
        } else {
            var victim = helper.spawn(EntityType.COW, BASE.above());
            var source = attack(player, weapon, form, victim);
            helper.assertTrue(source != null && source.getWeaponItem() == weapon, label + " actual attack weapon");
            NeoForge.EVENT_BUS.post(new LivingDropsEvent(victim, source, loot, true));
            victim.discard();
        }
        helper.assertTrue(drop.position().equals(player.position()), label + " native Telepathic moved the drop");
        helper.assertTrue(loot.isEmpty() && player.getInventory().countItem(Items.DIAMOND) == 0
                && storage.extract(AEItemKey.of(Items.DIAMOND), 64, Actionable.MODULATE, IActionSource.ofPlayer(player)) == 5,
                label + " ME gets all five Telepathic drops exactly once");
    }

    static void network(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = player(helper);
        helper.setBlock(BASE, AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(BASE.east(), AEBlocks.DRIVE.block());
        helper.setBlock(BASE.north(), AEBlocks.WIRELESS_ACCESS_POINT.block());
        var drive = (DriveBlockEntity) level.getBlockEntity(helper.absolutePos(BASE.east()));
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        TiangongModuleStorage.INSTANCE.installOne(tool, ModItems.MAGNET_MODULE.toStack());
        tool.set(AEComponents.WIRELESS_LINK_TARGET, GlobalPos.of(level.dimension(), helper.absolutePos(BASE.north())));
        helper.runAfterDelay(55, () -> {
            var binding = RailgunBinding.resolve(tool, player);
            helper.assertTrue(binding.success(), "active bound wireless grid: " + binding.failure());
            var storage = binding.grid().getStorageService().getInventory();
            if (ModItems.MYTHIC_MODULE != null) {
                telepathicNetwork(helper, storage, Gear.TOOL, Form.PICK);
                telepathicNetwork(helper, storage, Gear.TOOL, Form.SWORD);
                telepathicNetwork(helper, storage, Gear.TOOL, Form.RAILGUN);
                telepathicNetwork(helper, storage, Gear.GUN, Form.RAILGUN);
            }
            var source = IActionSource.ofPlayer(player);
            var key = AEItemKey.of(Items.DIAMOND);
            helper.assertTrue(drops(player, tool, 6).isEmpty() && player.getInventory().countItem(Items.DIAMOND) == 0
                    && storage.extract(key, 10, Actionable.MODULATE, source) == 6, "network first without duplication");
            tool.set(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT.withMagnetMode(RailgunSettings.MagnetMode.INVENTORY));
            helper.assertTrue(drops(player, tool, 3).isEmpty() && player.getInventory().countItem(Items.DIAMOND) == 3
                    && storage.extract(key, 10, Actionable.SIMULATE, source) == 0, "inventory only bypasses a working ME network");
            tool.set(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT);
            storage.insert(key, 100000, Actionable.MODULATE, source);
            helper.assertTrue(storage.extract(key, 2, Actionable.MODULATE, source) == 2 && drops(player, tool, 7).isEmpty()
                    && player.getInventory().countItem(Items.DIAMOND) == 8, "ME accepts two and backpack gets remaining five");
            helper.succeed();
        });
    }
}
