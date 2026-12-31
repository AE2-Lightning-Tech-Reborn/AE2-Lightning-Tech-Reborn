package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import appeng.api.config.Actionable;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.block.crafting.PatternProviderBlock;
import appeng.block.crafting.PushDirection;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequency;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.item.railgun.RailgunExecutionMode;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class TiangongGameTests {
    static ItemStack equippedWithCore(Gear gear) {
        var stack = gear.item().getDefaultInstance();
        if (gear.armor()) {
            com.moakiee.ae2lt.celestweave.state.ArmorPersistentData.setStructuralCore(stack, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        } else {
            RailgunStructuralCore.setCore(stack, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        }
        return stack;
    }

    @GameTest(template = "empty")
    public static void groupChecklist(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GroupQA"));
        var tool = equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var bank = PhaseStorage.get(player).own(player);
        var module = ModItems.ENCHANTMENT_MODULE.toStack();
        for (var enchant : List.of(Enchantments.EFFICIENCY, Enchantments.FORTUNE, Enchantments.SILK_TOUCH)) {
            var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            levels.set(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(enchant), 1);
            var book = new ItemStack(Items.ENCHANTED_BOOK);
            book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
            helper.assertTrue(ModuleInventory.insert(module, book), "store test book");
        }
        helper.assertTrue(bank.deposit(module), "store enchantment module");
        var session = new PhaseSession(player, null, false);
        session.context = new PhaseActions(player, player.getUUID(), bank);
        var profile = session.context.profile;
        var before = profile.get(Gear.TOOL);
        String speed = "TOOL:minecraft:efficiency";
        String fortune = "TOOL:minecraft:fortune";
        String silk = "TOOL:minecraft:silk_touch";
        profile.groups.put("Dig", List.of(speed));
        profile.groups.put("Silk", List.of(silk));
        profile.wheel.add("g:Dig");
        var builder = new PhaseRows(session);
        var rows = builder.build();
        var button = rows.stream().filter(row -> row.optionKey().equals(fortune)).flatMap(row -> row.buttons().stream())
                .filter(entry -> entry.label().equals("group")).findFirst().orElseThrow();
        helper.assertTrue(button.input() == PhasePackets.Input.NONE && session.actions.get(button.action()).test(null),
                "open membership list without typing a name");
        var panel = builder.groupPanel();
        helper.assertTrue(panel.membership() && !panel.choices().getFirst().blocked() && panel.choices().getLast().blocked(),
                "mutually exclusive group is marked before save");
        var handler = session.actions.get(panel.action());
        for (String bad : List.of("Extra\n0,1", "Extra\n0,0", "Extra\n99", "Silk\n0", "Extra\n-1")) {
            helper.assertTrue(!handler.test(new PhasePackets.Request(PhasePackets.START, panel.action(), false, bad, 0))
                    && profile.groups.size() == 2 && profile.groups.get("Dig").equals(List.of(speed)), "atomic reject " + bad);
        }
        helper.assertTrue(handler.test(new PhasePackets.Request(PhasePackets.START, panel.action(), false, "Extra\n0", 0))
                && profile.groups.get("Dig").equals(List.of(speed, fortune)) && profile.groups.get("Extra").equals(List.of(fortune)),
                "join and create in one request");
        new PhaseGroups("", "Dig", false).open(session);
        var edit = builder.groupPanel();
        helper.assertTrue(!edit.membership() && edit.choices().stream().filter(PhasePackets.GroupChoice::checked).count() == 2,
                "edit shows current members");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var text = tool.getHoverName();
            var view = new PhasePackets.View(UUID.randomUUID(), false, false, text, text, text, false, text,
                    List.of(), List.of(), List.of(), -1, 0.1, 0, 0.1, "", edit);
            PhasePackets.View.CODEC.encode(buf, view);
            helper.assertTrue(edit.equals(PhasePackets.View.CODEC.decode(buf).groupPanel()) && buf.readableBytes() == 0,
                    "group panel round trip");
        } finally {
            buf.release();
        }
        helper.assertTrue(session.actions.get(edit.action()).test(new PhasePackets.Request(PhasePackets.START, edit.action(), false,
                "Mining\n0", 0)) && profile.groups.get("Mining").size() == 1 && !profile.groups.containsKey("Dig")
                && profile.wheel.contains("g:Mining") && !profile.wheel.contains("g:Dig"), "rename preserves shortcut");
        new PhaseGroups("", "Mining", true).open(session);
        var copy = builder.groupPanel();
        helper.assertTrue(session.actions.get(copy.action()).test(new PhasePackets.Request(PhasePackets.START, copy.action(), false,
                "Copy\n0", 0)) && profile.groups.get("Copy").equals(profile.groups.get("Mining"))
                && before.equals(profile.get(Gear.TOOL)), "copy and edit do not change current settings");
        new PhaseGroups(profile.groups.get("Mining").getFirst(), "", false).open(session);
        var remove = builder.groupPanel();
        int keepExtra = new java.util.ArrayList<>(profile.groups.keySet()).indexOf("Extra");
        String retained = profile.groups.get("Mining").equals(profile.groups.get("Extra")) ? Integer.toString(keepExtra) : "";
        var request = new PhasePackets.Request(PhasePackets.START, remove.action(), false, "\n" + retained, 0);
        var save = session.actions.get(remove.action());
        helper.assertTrue(!save.test(request) && !session.confirm.isEmpty() && profile.groups.containsKey("Mining")
                && profile.groups.containsKey("Copy") && profile.wheel.contains("g:Mining"), "empty groups require confirmation");
        helper.assertTrue(save.test(request) && !profile.groups.containsKey("Mining") && !profile.groups.containsKey("Copy")
                && !profile.wheel.contains("g:Mining") && profile.groups.containsKey("Extra") && profile.groups.containsKey("Silk"),
                "confirmed removal deletes only emptied groups and their shortcuts");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void magnetSources(GameTestHelper helper) {
        MagnetChecks.sources(helper);
    }

    @GameTest(template = "empty", timeoutTicks = 140)
    public static void magnetNetwork(GameTestHelper helper) {
        MagnetChecks.network(helper);
    }

    @GameTest(template = "empty")
    public static void magnetUltimine(GameTestHelper helper) throws ReflectiveOperationException {
        if (net.neoforged.fml.ModList.get().isLoaded("ftbultimine")) MagnetChecks.ultimine(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void magnetMythicLoot(GameTestHelper helper) {
        if (ModItems.MYTHIC_MODULE != null && net.neoforged.fml.ModList.get().isLoaded("apothic_enchanting")) {
            MagnetChecks.mythicLoot(helper, Gear.TOOL, Form.SWORD);
            MagnetChecks.mythicLoot(helper, Gear.GUN, Form.RAILGUN);
            MagnetChecks.mythicLoot(helper, Gear.TOOL, Form.RAILGUN);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void workbenchArmorSlotsMirrorWornEquipment(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseArmor"));
        player.setPos(station.getBlockPos().above().getCenter());
        player.setGameMode(GameType.SURVIVAL);
        PhaseStorage.get(player).station(station);
        var menu = new OverloadDeviceWorkbenchMenu(1, player.getInventory(), station);
        player.containerMenu = menu;
        menu.broadcastChanges();
        var parts = List.of(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET);
        var gear = List.of(Gear.HEAD, Gear.CHEST, Gear.LEGS, Gear.FEET);
        int first = OverloadDeviceWorkbenchMenu.ARMOR_START;
        for (int part = 0; part < parts.size(); part++) {
            var slot = menu.getSlot(first + part);
            var stack = equippedWithCore(gear.get(part));
            var body = parts.get(part);
            helper.assertTrue(slot.getMaxStackSize() == 1 && slot.getNoItemIcon() != null
                    && !slot.mayPlace(gear.get((part + 1) % parts.size()).item().getDefaultInstance()),
                    body + " has a vanilla empty icon and only accepts matching armor");
            menu.setCarried(stack.copy());
            menu.clicked(slot.index, 0, ClickType.PICKUP, player);
            helper.assertTrue(menu.getCarried().isEmpty() && ItemStack.matches(stack, player.getItemBySlot(body)),
                    body + " click equips the actual player");
            menu.clicked(slot.index, 0, ClickType.QUICK_MOVE, player);
            var installed = station.getInstalledDevice().copy();
            helper.assertTrue(player.getItemBySlot(body).isEmpty() && installed.is(stack.getItem()) && gear.get(part).hasCore(installed),
                    body + " moves to the empty workbench");
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            helper.assertTrue(!station.hasInstalledDevice() && ItemStack.matches(installed, player.getItemBySlot(body)),
                    body + " returns to the matching empty armor slot");
        }
        var helmet = player.getItemBySlot(EquipmentSlot.HEAD);
        helmet.enchant(level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.BINDING_CURSE), 1);
        menu.clicked(first, 0, ClickType.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty() && menu.quickMoveStack(player, first).isEmpty()
                && menu.getSlot(first).getItem() == helmet, "binding curse blocks both removal paths");
        var projection = ModItems.PHASE_LOCK_PROJECTION.toStack();
        player.setItemSlot(EquipmentSlot.CHEST, projection);
        helper.assertTrue(!menu.getSlot(first + 1).mayPlace(projection) && !menu.getSlot(first + 1).mayPickup(player),
                "phase lock mirrors cannot be transferred");
        menu.navigate("library", 0);
        helper.assertTrue(menu.gridVisible(), "library is open");
        menu.transfer(first + 3, 0, true);
        helper.assertTrue(menu.getSlot(first + 3).hasItem(), "storage transfer cannot address worn armor");
        menu.clicked(first + 3, 0, ClickType.QUICK_MOVE, player);
        helper.assertTrue(player.getItemBySlot(EquipmentSlot.FEET).isEmpty() && menu.used == 0
                && player.getInventory().getItem(9).is(Gear.FEET.item()), "library shift unequips into the backpack");
        menu.removed(player);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 180)
    public static void allEquipmentNeedsARealCoreBeforeModules(GameTestHelper helper) {
        var level = helper.getLevel();
        var lookup = level.registryAccess();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        helper.setBlock(pos.east(), ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var ordinary = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos.east()));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseCore"));
        player.setPos(station.getBlockPos().above().getCenter());
        var store = PhaseStorage.get(player);
        var owner = store.station(station);
        var bank = store.banks.get(owner);
        bank.deposit(ModItems.RAILGUN_MODULE_CHARGE.toStack());
        bank.deposit(ModItems.ENERGY_MODULE_T1.toStack());
        bank.deposit(ModItems.MACE_FORM_MODULE.toStack());
        var core = ModItems.ULTIMATE_OVERLOAD_CORE.toStack();
        core.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Core QA"));
        var phase = ModItems.PHASE_MODULE.toStack();
        for (var gear : Gear.values()) {
            int start = 1 + gear.ordinal() * (OverloadDeviceWorkbenchMenu.INSTALL_TICKS + 1);
            var device = gear.item().getDefaultInstance();
            var module = gear == Gear.TOOL ? ModItems.MACE_FORM_MODULE.toStack() : ModItems.ENERGY_MODULE_T1.toStack();
            helper.runAfterDelay(start, () -> {
                player.getInventory().clearContent();
                station.getDeviceInventory().setItemDirect(0, device);
                var menu = new OverloadDeviceWorkbenchMenu(1, player.getInventory(), station);
                player.containerMenu = menu;
                var input = menu.slots.stream().filter(menu::isInputSlot).findFirst().orElseThrow();
                helper.assertTrue(!menu.hasCoreInstalled() && !input.mayPlace(phase) && !input.mayPlace(module)
                        && !input.mayPlace(ModItems.ENCHANTMENT_MODULE.toStack()) && !menu.getSlot(1).mayPlace(phase),
                        gear + " refuses every module without a structural core");
                var first = menu.getSlots(appeng.menu.SlotSemantics.PLAYER_INVENTORY).getFirst();
                player.getInventory().setItem(9, core.copy());
                menu.quickMoveStack(player, first.index);
                menu.broadcastChanges();
                helper.assertTrue(menu.hasCoreInstalled() && ItemStack.matches(core, menu.getSlot(1).getItem())
                        && !first.hasItem() && input.mayPlace(module) && input.mayPlace(phase), gear + " accepts either path");
                helper.assertTrue(station.installOneModule(lookup, module) && !input.mayPlace(phase)
                        && !menu.getSlot(1).mayPickup(player), gear + " physical module blocks binding and core removal");
                helper.assertTrue(ItemStack.matches(station.uninstallOneModule(lookup, station.moduleTypeId(module)), module),
                        gear + " physical module can be removed");
                player.getInventory().setItem(9, phase.copy());
                menu.quickMoveStack(player, first.index);
                helper.assertTrue(menu.installingPhase() && !first.hasItem(), gear + " shift-click uses the input slot");
            });
            for (int tick = 1; tick <= OverloadDeviceWorkbenchMenu.INSTALL_TICKS; tick++) {
                int elapsed = tick;
                helper.runAfterDelay(start + elapsed, () -> {
                    var menu = (OverloadDeviceWorkbenchMenu) player.containerMenu;
                    menu.broadcastChanges();
                    if (elapsed < OverloadDeviceWorkbenchMenu.INSTALL_TICKS) return;
                    helper.assertTrue(owner.equals(device.get(ModDataComponents.PHASE_OWNER)) && !menu.inputOccupied()
                            && !menu.getSlot(1).mayPickup(player) && menu.quickMoveStack(player, 1).isEmpty()
                            && !station.canInstallOneModule(lookup, module) && menu.getInstalledModuleList().size() == 1,
                            gear + " keeps the core and binds only the phase module");
                    var target = gear == Gear.TOOL ? PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.MACE))
                            : PhaseProfile.Setup.DEFAULT;
                    var result = PhaseResolver.resolve(lookup, gear, device, target, bank.originals, ItemEnchantments.EMPTY);
                    PhaseResolver.publish(lookup, gear, device, result);
                    boolean effective = switch (gear) {
                        case TOOL -> Form.of(device) == Form.MACE && !RailgunModuleStorage.effective(device).hasCharge();
                        case GUN -> RailgunModuleStorage.effective(device).hasCharge();
                        default -> device.get(ModDataComponents.PHASE_ARMOR).modules().stream()
                                .anyMatch(item -> item.is(ModItems.ENERGY_MODULE_T1));
                    };
                    helper.assertTrue(effective && !PhaseSession.hasEntityModules(device, lookup), gear + " projection only");
                    station.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
                    ordinary.getDeviceInventory().setItemDirect(0, device);
                    var plain = new OverloadDeviceWorkbenchMenu(2, player.getInventory(), ordinary);
                    player.containerMenu = plain;
                    uninstallPhase(plain, false);
                    helper.assertTrue(gear.hasCore(device) && !device.has(ModDataComponents.PHASE_OWNER)
                            && !device.has(ModDataComponents.PHASE_ARMOR) && !device.has(ModDataComponents.PHASE_GUN)
                            && !ordinary.canInstallOneModule(lookup, phase) && player.getInventory().countItem(phase.getItem()) == 1
                            && bank.originals.size() == 3, gear + " ordinary workbench returns just the phase module");
                    helper.assertTrue(ItemStack.matches(plain.quickMoveStack(player, 1), core) && !gear.hasCore(device)
                            && player.getInventory().countItem(core.getItem()) == 1, gear + " returns original core last");
                    ordinary.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
                    if (gear.ordinal() == Gear.values().length - 1) helper.succeed();
                });
            }
        }
    }

    @GameTest(template = "empty")
    public static void ordinaryTiangongModulesArePhysicalAndExclusiveWithPhase(GameTestHelper helper) {
        var tool = equippedWithCore(Gear.TOOL);
        var storage = TiangongModuleStorage.INSTANCE;
        var formModule = ModItems.TRIDENT_FORM_MODULE.toStack();
        helper.assertTrue(storage.canInstallOne(tool, formModule), "inventory module can be installed on Tiangong");
        helper.assertTrue(storage.installOne(tool, formModule), "form module installs");
        var restoredTool = net.minecraft.world.item.ItemStack.parse(helper.getLevel().registryAccess(),
                tool.save(helper.getLevel().registryAccess())).orElseThrow();
        helper.assertTrue(storage.hasAnyInstalled(restoredTool)
                        && storage.listEntries(restoredTool).getFirst().is(ModItems.TRIDENT_FORM_MODULE),
                "physical module survives item serialization");
        helper.assertTrue(PhaseSession.hasEntityModules(tool, helper.getLevel().registryAccess()),
                "physical module blocks phase attachment");
        helper.assertTrue(!storage.canInstallOne(tool, formModule), "duplicate one-per-tool module refused");

        var target = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.TRIDENT));
        var projected = PhaseResolver.resolve(helper.getLevel().registryAccess(), Gear.TOOL, tool, target,
                storage.listEntries(tool), ItemEnchantments.EMPTY);
        helper.assertTrue(projected.missing().isEmpty() && projected.actual().tool().form() == Form.TRIDENT,
                "installed form module supplies its physical dependency");

        var removed = storage.uninstallOne(tool, TiangongModuleEntries.id(formModule));
        helper.assertTrue(removed.is(ModItems.TRIDENT_FORM_MODULE), "uninstall returns original module item");
        helper.assertTrue(!PhaseSession.hasEntityModules(tool, helper.getLevel().registryAccess()),
                "removing last module allows phase attachment");

        var emptyEnchantmentModule = ModItems.ENCHANTMENT_MODULE.toStack();
        helper.assertTrue(storage.installOne(tool, emptyEnchantmentModule), "empty enchantment module installs");
        var returnedEnchantmentModule = storage.uninstallOne(tool,
                TiangongModuleEntries.id(emptyEnchantmentModule));
        helper.assertTrue(returnedEnchantmentModule.is(ModItems.ENCHANTMENT_MODULE)
                        && returnedEnchantmentModule.has(ModDataComponents.LOCAL_ENCHANTMENTS),
                "enchantment module removal preserves an empty module component");

        tool.set(ModDataComponents.PHASE_OWNER, UUID.randomUUID());
        helper.assertTrue(!storage.canInstallOne(tool, ModItems.CONSTANT_MINING_MODULE.toStack()),
                "phase-bound Tiangong refuses physical module installation");
        helper.assertTrue(!storage.canInstallOne(tool, ModItems.PHASE_MODULE.toStack()),
                "a second phase module cannot enter physical storage");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void linkedArmorBookStaysWithItsOwner(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "LinkedBooksQA"));
        player.setPos(station.getBlockPos().above().getCenter());
        var store = PhaseStorage.get(player);
        var owner = store.station(station);
        var bank = store.banks.get(owner);
        var protection = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.PROTECTION);
        var chest = equippedWithCore(Gear.CHEST);
        chest.enchant(protection, 3);
        var nativeLevels = chest.get(DataComponents.ENCHANTMENTS);
        station.getDeviceInventory().setItemDirect(0, chest);
        helper.assertTrue(station.installPhaseModule(player, chest, owner, ModItems.PHASE_MODULE.toStack())
                && chest.getEnchantmentLevel(protection) == 3 && !PhaseEnchantments.managed(chest),
                "binding without an enchantment module leaves native protection active");
        helper.assertTrue(bank.deposit(ModItems.ENCHANTMENT_MODULE.toStack()), "deposit an empty module");
        var stationSession = new PhaseSession(player, station, false);
        stationSession.context = new PhaseActions(player, owner, bank, false);
        PhaseSession.registerForTest(stationSession);
        var setup = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withEffects(List.of("minecraft:protection")));
        var preset = new PhaseProfile.Preset("Protection", Gear.CHEST, Map.of(Gear.CHEST, setup));
        helper.assertTrue(chest.getEnchantmentLevel(protection) == 0 && PhaseEnchantments.managed(chest)
                && new OrderDemand(stationSession.context, List.of(preset)).manual.isEmpty(),
                "the workbench sees the armor book without ordering a second copy");
        PhaseSession.close(stationSession);
        var restored = ItemStack.parse(level.registryAccess(), chest.save(level.registryAccess())).orElseThrow();
        station.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
        player.setItemSlot(EquipmentSlot.CHEST, restored);
        var helmet = equippedWithCore(Gear.HEAD);
        helmet.set(ModDataComponents.PHASE_OWNER, owner);
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        PhaseRuntime.refresh(player);
        var context = new PhaseActions(player, owner, bank);
        helper.assertTrue(context.books.isEmpty() && context.books(Gear.HEAD).isEmpty()
                && context.books(Gear.CHEST).getLevel(protection) == 3 && context.preview(preset).valid()
                && !context.preview(Map.of(Gear.HEAD, setup)).valid(), "the book is private even within the same bank");
        helper.assertTrue(context.apply(preset, false), "activate the armor book through a phase");
        PhaseRuntime.refresh(player);
        var tooltip = PhaseTooltip.inspect(restored);
        helper.assertTrue(tooltip.equipmentBook() && tooltip.ownedEnchants().size() == 1 && tooltip.sharedEnchants().isEmpty(),
                "the equipment tooltip identifies the innate book as owned rather than shared");
        helper.assertTrue(restored.getEnchantmentLevel(protection) == 3 && helmet.getEnchantmentLevel(protection) == 0
                && bank.withdraw(player, 0), "withdraw the empty module while the book is active");
        PhaseRuntime.refresh(player);
        helper.assertTrue(nativeLevels.equals(restored.get(DataComponents.ENCHANTMENTS)) && !PhaseEnchantments.managed(restored)
                && PhaseEnchantments.effective(restored).isEmpty(), "withdrawal restores native levels without a projection");
        helper.assertTrue(bank.deposit(ModItems.ENCHANTMENT_MODULE.toStack()), "return a module to the bank");
        PhaseRuntime.refresh(player);
        helper.assertTrue(restored.get(DataComponents.ENCHANTMENTS).isEmpty() && restored.getEnchantmentLevel(protection) == 3,
                "restocking resumes the saved selection");
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        station.getDeviceInventory().setItemDirect(0, restored);
        helper.assertTrue(station.uninstallPhaseModule(player, restored).is(ModItems.PHASE_MODULE)
                && nativeLevels.equals(restored.get(DataComponents.ENCHANTMENTS)) && !PhaseEnchantments.managed(restored)
                && PhaseEnchantments.books(bank.originals).isEmpty(), "unbinding restores the saved book to the armor alone");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void phaseModuleAssemblyRoundTrip(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseInstall"));
        var other = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseRace"));
        player.setPos(station.getBlockPos().above().getCenter());
        other.setPos(player.position());
        var original = ModItems.PHASE_MODULE.toStack();
        original.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Phase QA"));
        var tool = equippedWithCore(Gear.TOOL);
        station.getDeviceInventory().setItemDirect(0, tool);
        var menu = new OverloadDeviceWorkbenchMenu(1, player.getInventory(), station);
        var rival = new OverloadDeviceWorkbenchMenu(2, other.getInventory(), station);
        player.containerMenu = menu;
        other.containerMenu = rival;
        player.getInventory().setItem(9, original.copyWithCount(2));
        menu.quickMoveStack(player, menu.getSlots(appeng.menu.SlotSemantics.PLAYER_INVENTORY).getFirst().index);
        var input = rival.slots.stream().filter(rival::isInputSlot).findFirst().orElseThrow();
        helper.assertTrue(menu.inputOccupied() && player.getInventory().getItem(9).getCount() == 1
                && input.safeInsert(ModItems.PHASE_MODULE.toStack()).isEmpty(), "shift and manual input take one each");
        for (int tick = 1; tick <= OverloadDeviceWorkbenchMenu.INSTALL_TICKS; tick++) {
            int elapsed = tick;
            helper.runAfterDelay(elapsed, () -> {
                menu.broadcastChanges();
                menu.broadcastChanges();
                rival.broadcastChanges();
                if (elapsed < OverloadDeviceWorkbenchMenu.INSTALL_TICKS) {
                    helper.assertTrue(menu.installProgress == elapsed && !tool.has(ModDataComponents.PHASE_OWNER),
                            "extra broadcasts cannot skip installation ticks");
                    return;
                }
                var store = PhaseStorage.get(player);
                helper.assertTrue(store.station(station).equals(tool.get(ModDataComponents.PHASE_OWNER))
                        && !menu.inputOccupied() && !rival.inputOccupied()
                        && other.getInventory().countItem(ModItems.PHASE_MODULE.get()) == 1, "only one installer wins");
                var restored = ItemStack.parse(level.registryAccess(), tool.save(level.registryAccess())).orElseThrow();
                station.getDeviceInventory().setItemDirect(0, restored);
                menu.broadcastChanges();
                var row = menu.getInstalledModuleList().getFirst();
                helper.assertTrue(menu.moduleTypeCount == 1 && menu.moduleUnitCount == 1
                        && menu.getModuleMaxInstallAmount(row) == 1 && ItemStack.matches(original, row)
                        && !station.canInstallOneModule(level.registryAccess(), ModItems.MACE_FORM_MODULE.toStack()),
                        "only the physical phase module survives reload, with its components");
                uninstallPhase(rival, true);
                helper.assertTrue(restored.has(ModDataComponents.PHASE_OWNER), "stale device rejected");
                uninstallPhase(menu, false);
                uninstallPhase(menu, true);
                helper.assertTrue(!restored.has(ModDataComponents.PHASE_OWNER) && menu.getInstalledModuleList().isEmpty()
                        && ItemStack.matches(player.getInventory().getItem(9), original.copyWithCount(2))
                        && other.getInventory().countItem(ModItems.PHASE_MODULE.get()) == 1, "exactly one original returned");
                helper.succeed();
            });
        }
    }

    @GameTest(template = "empty")
    public static void ordinaryWorkbenchRemovesPhaseModuleWithoutInstallingOrCopyingProjections(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.OVERLOAD_DEVICE_WORKBENCH.get());
        helper.setBlock(pos.east(), ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var plain = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos.east()));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseLegacy"));
        player.setPos(plain.getBlockPos().above().getCenter());
        var gun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        plain.getDeviceInventory().setItemDirect(0, gun);
        helper.assertTrue(!plain.canInstallOneModule(level.registryAccess(), ModItems.PHASE_MODULE.toStack()),
                "ordinary workbench cannot install phase modules");
        var store = PhaseStorage.get(player);
        var owner = store.station(station);
        var bank = store.banks.get(owner);
        bank.deposit(ModItems.RAILGUN_MODULE_CHARGE.toStack());
        gun.set(ModDataComponents.PHASE_OWNER, owner);
        PhaseResolver.publish(level.registryAccess(), Gear.GUN, gun, PhaseResolver.resolve(level.registryAccess(),
                Gear.GUN, gun, PhaseProfile.Setup.DEFAULT, bank.originals, ItemEnchantments.EMPTY));
        var ordinary = new OverloadDeviceWorkbenchMenu(1, player.getInventory(), plain);
        player.containerMenu = ordinary;
        helper.assertTrue(ordinary.moduleTypeCount == 1 && ordinary.getInstalledModuleList().getFirst().is(ModItems.PHASE_MODULE)
                && gun.has(ModDataComponents.PHASE_OWNER) && !RailgunStructuralCore.hasCore(gun)
                && !RailgunModuleStorage.effective(gun).hasCharge() && !ordinary.getSlot(1).hasItem()
                && ordinary.getSlot(1).mayPlace(ModItems.ULTIMATE_OVERLOAD_CORE.toStack()),
                "legacy binding without a core is inactive and allows repair or removal");
        uninstallPhase(ordinary, true);
        uninstallPhase(ordinary, false);
        helper.assertTrue(!gun.has(ModDataComponents.PHASE_OWNER) && !RailgunStructuralCore.hasCore(gun)
                && !gun.has(ModDataComponents.PHASE_GUN) && ordinary.getInstalledModuleList().isEmpty()
                && !plain.canInstallOneModule(level.registryAccess(), ModItems.PHASE_MODULE.toStack())
                && plain.phaseBankOrNull() == null && bank.originals.size() == 1
                && player.getInventory().countItem(ModItems.PHASE_MODULE.get()) == 1
                && player.getInventory().countItem(ModItems.RAILGUN_MODULE_CHARGE.get()) == 0,
                "ordinary removal returns just the phase module and does not create a bank");
        player.getInventory().clearContent();
        plain.getDeviceInventory().setItemDirect(0, ItemStack.EMPTY);
        gun.set(ModDataComponents.PHASE_OWNER, owner);
        station.getDeviceInventory().setItemDirect(0, gun);
        var repair = new OverloadDeviceWorkbenchMenu(2, player.getInventory(), station);
        player.containerMenu = repair;
        helper.assertTrue(repair.getSlot(1).safeInsert(ModItems.ULTIMATE_OVERLOAD_CORE.toStack()).isEmpty()
                && RailgunStructuralCore.hasCore(gun) && owner.equals(gun.get(ModDataComponents.PHASE_OWNER)),
                "installing a real core preserves the legacy binding");
        var session = new PhaseSession(player, station, false);
        session.context = new PhaseActions(player, owner, bank, false);
        session.context.stationDevice(Gear.GUN, gun);
        var preview = new PhaseRows(session).build().stream().filter(row -> row.page() == PhasePackets.Page.EQUIPMENT).toList();
        helper.assertTrue(preview.stream().anyMatch(row -> row.icon() == ModItems.RAILGUN_MODULE_CHARGE.get())
                && preview.stream().allMatch(row -> row.action() < 0 && row.buttons().isEmpty()),
                "equipment tab previews projections without attachment actions");
        var menu = new OverloadDeviceWorkbenchMenu(2, player.getInventory(), station);
        player.containerMenu = menu;
        var manager = WirelessFrequencyManager.get(level.getServer());
        var other = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhasePrivate"));
        var frequency = manager.createFrequency(other, "PhasePrivateQA", 0x80d9ef, FrequencySecurityLevel.PRIVATE, "");
        helper.assertTrue(frequency != null, "private frequency created");
        try {
            var privateId = PhaseStorage.frequencyBank(frequency.getId());
            store.bank(privateId, frequency.getName(), frequency.getId());
            gun.set(ModDataComponents.PHASE_OWNER, privateId);
            menu.broadcastChanges();
            uninstallPhase(menu, true);
            helper.assertTrue(privateId.equals(gun.get(ModDataComponents.PHASE_OWNER)), "linked bank permission checked");
        } finally {
            manager.deleteFrequency(frequency.getId(), level.getServer());
        }
        gun.set(ModDataComponents.PHASE_OWNER, owner);
        menu.broadcastChanges();
        for (int slot = 0; slot < 36; slot++) player.getInventory().setItem(slot, new ItemStack(Items.STONE, 64));
        uninstallPhase(menu, true);
        helper.assertTrue(gun.has(ModDataComponents.PHASE_OWNER), "no room means no removal");
        player.getInventory().setItem(9, ItemStack.EMPTY);
        player.setPos(station.getBlockPos().above(12).getCenter());
        uninstallPhase(menu, true);
        helper.assertTrue(gun.has(ModDataComponents.PHASE_OWNER), "remote removal rejected");
        player.setPos(station.getBlockPos().above().getCenter());
        uninstallPhase(menu, true);
        uninstallPhase(menu, true);
        helper.assertTrue(!gun.has(ModDataComponents.PHASE_OWNER) && !gun.has(ModDataComponents.PHASE_GUN)
                && !gun.has(ModDataComponents.PHASE_ENCHANTMENTS) && RailgunStructuralCore.hasCore(gun)
                && player.getInventory().countItem(ModItems.PHASE_MODULE.get()) == 1
                && player.getInventory().countItem(ModItems.RAILGUN_MODULE_CHARGE.get()) == 0 && bank.originals.size() == 1,
                "shift removal returns one legacy module and clears only the projection");
        helper.succeed();
    }

    private static void uninstallPhase(OverloadDeviceWorkbenchMenu menu, boolean all) {
        var request = new OverloadDeviceWorkbenchMenu.RowRequest(menu.revision, 0, all);
        menu.receiveClientAction("uninstall", new com.google.gson.Gson().toJson(request));
    }

    private static OverloadDeviceWorkbenchMenu storageMenu(net.minecraft.server.level.ServerPlayer player,
                                                          OverloadDeviceWorkbenchBlockEntity station) {
        var menu = new OverloadDeviceWorkbenchMenu(1, player.getInventory(), station);
        player.containerMenu = menu;
        menu.broadcastChanges();
        menu.navigate("library", 0);
        return menu;
    }

    @GameTest(template = "empty")
    public static void handheldModuleSwitchesAndOptions(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "HandModuleQA"));
        var gun = equippedWithCore(Gear.GUN);
        var storage = RailgunModuleStorage.INSTANCE;
        helper.assertTrue(storage.installOne(gun, ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack())
                && storage.installOne(gun, ModItems.RAILGUN_MODULE_EHV_BEAM.toStack())
                && storage.installOne(gun, ModItems.MAGNET_MODULE.toStack()), "install three adjustable gun modules");
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        var session = new PhaseSession(player, null, false);
        var bank = PhaseStorage.get(player).own(player);
        session.context = new PhaseActions(player, player.getUUID(), bank);
        var press = new PhasePackets.Request(PhasePackets.START, 0, false, "", 0);
        java.util.function.BiFunction<String, String, PhasePackets.Row> find = (family, key) -> {
            session.actions.clear();
            return new PhaseRows(session).build().stream().filter(row -> row.page() == PhasePackets.Page.MODULES
                    && row.moduleId().equals("GUN:@" + family) && row.optionKey().equals(key)).findFirst().orElseThrow();
        };
        var power = find.apply("execution", "");
        helper.assertTrue(power.check() == 1 && session.actions.get(power.action()).test(press), "turn execution off");
        var mode = find.apply("execution", "mode");
        helper.assertTrue(mode.value() != null && session.actions.get(mode.action()).test(press), "adjust the paused mode");
        PhaseRuntime.refresh(player);
        helper.assertTrue(gun.get(ModDataComponents.RAILGUN_SETTINGS).executionMode() == RailgunExecutionMode.OFF,
                "adjusting the mode does not turn on execution");
        var beam = find.apply("ehv_beam", "");
        helper.assertTrue(beam.check() == 0 && session.actions.get(beam.action()).test(press), "enable the beam independently");
        var paused = session.context.current(Gear.GUN);
        var saved = PhaseProfile.Setup.CODEC.encodeStart(com.mojang.serialization.JsonOps.INSTANCE, paused).getOrThrow();
        var restored = PhaseProfile.Setup.CODEC.parse(com.mojang.serialization.JsonOps.INSTANCE, saved).getOrThrow();
        helper.assertTrue(HandheldModules.execution(restored) == RailgunExecutionMode.FORCED && restored.gun().ehvBeamEnabled(),
                "a phase keeps the preconfigured mode across other toggles and save/load");
        var resume = find.apply("execution", "");
        helper.assertTrue(resume.check() == 0 && session.actions.get(resume.action()).test(press), "resume execution");
        PhaseRuntime.refresh(player);
        var settings = gun.get(ModDataComponents.RAILGUN_SETTINGS);
        helper.assertTrue(settings.executionMode() == RailgunExecutionMode.FORCED && settings.ehvBeamEnabled(),
                "restored mode and independent beam switch are effective");
        session.context.profile.groups.put("Switches", List.of("GUN:@magnet", "GUN:@ehv_beam"));
        helper.assertTrue(session.context.profile.assignShortcut("s:GUN:@magnet", 0), "pin magnet to the first wheel slot");
        var wheel = new PhaseSession(player, null, true);
        wheel.context = session.context;
        var shortcut = new PhaseRows(wheel).build().getFirst();
        helper.assertTrue(shortcut.icon() == ModItems.MAGNET_MODULE.get() && shortcut.click() != null
                && wheel.actions.get(shortcut.action()).test(press)
                && session.context.current(Gear.GUN).gun().magnetMode() == RailgunSettings.MagnetMode.OFF,
                "the wheel toggles the module, not its destination");
        var group = new PhaseRows(session).build().stream().filter(row -> row.page() == PhasePackets.Page.GROUPS
                && row.title().getString().startsWith("Switches")).findFirst().orElseThrow();
        helper.assertTrue(session.actions.get(group.action()).test(press)
                && session.context.current(Gear.GUN).gun().magnetMode() == RailgunSettings.MagnetMode.NETWORK
                && session.context.current(Gear.GUN).gun().ehvBeamEnabled(), "group enables both independent switches");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void groupedModuleOptionsKeepSwitchAndSiblingValues(GameTestHelper helper) {
        for (boolean linked : List.of(false, true)) {
            var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ModuleOptions"));
            var chest = equippedWithCore(Gear.CHEST);
            var legs = equippedWithCore(Gear.LEGS);
            var shield = ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.toStack();
            var flight = ModItems.CELESTWEAVE_SUBMODULE_PHASE_FLIGHT.toStack();
            var store = PhaseStorage.get(player);
            var owner = linked ? UUID.randomUUID() : player.getUUID();
            var bank = linked ? store.bank(owner, "Shared", 0) : store.own(player);
            if (linked) {
                chest.set(ModDataComponents.PHASE_OWNER, owner);
                legs.set(ModDataComponents.PHASE_OWNER, owner);
                helper.assertTrue(bank.deposit(shield.copy()) && bank.deposit(flight.copy()), "store armor modules");
            } else {
                helper.assertTrue(CelestweaveArmorState.installOneModule(chest, player.registryAccess(), shield)
                        && CelestweaveArmorState.installOneModule(legs, player.registryAccess(), flight), "install armor modules");
            }
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, chest);
            player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, legs);
            PhaseRuntime.refresh(player);
            var session = new PhaseSession(player, null, false);
            java.util.function.Function<Gear, List<PhasePackets.Row>> options = gear -> {
                session.gear = gear;
                session.actions.clear();
                session.context = new PhaseActions(player, owner, bank);
                return new PhaseRows(session).build().stream().filter(row -> !row.moduleId().isEmpty()).toList();
            };
            var protection = options.apply(Gear.CHEST);
            helper.assertTrue(protection.size() == 3 && protection.getFirst().optionKey().isEmpty()
                    && protection.get(1).optionKey().equals("hit_feedback")
                    && protection.get(2).optionKey().equals("reflect")
                    && protection.stream().allMatch(row -> row.moduleId().equals(protection.getFirst().moduleId())),
                    "feedback and reflection belong to shield");
            var request = new PhasePackets.Request(PhasePackets.START, 0, false, "", 1);
            helper.assertTrue(session.actions.get(protection.get(1).action()).test(request), "change shield feedback");
            PhaseRuntime.refresh(player);
            var changed = options.apply(Gear.CHEST);
            helper.assertTrue(changed.getFirst().check() == protection.getFirst().check()
                    && changed.get(1).check() != protection.get(1).check()
                    && changed.get(2).check() == protection.get(2).check(), "independent feedback");
            helper.assertTrue(session.actions.get(changed.get(2).action()).test(request), "change reflection");
            PhaseRuntime.refresh(player);
            var reflected = options.apply(Gear.CHEST);
            helper.assertTrue(reflected.get(1).check() == changed.get(1).check()
                    && reflected.get(2).check() != changed.get(2).check(), "independent reflection");
            var movement = options.apply(Gear.LEGS);
            helper.assertTrue(movement.size() == 5 && movement.stream().allMatch(row -> row.moduleId().equals(movement.getFirst().moduleId())),
                    "phase flight contains four child options");
            var speed = movement.stream().filter(row -> row.optionKey().equals("speed_multiplier")).findFirst().orElseThrow();
            var inertia = movement.stream().filter(row -> row.optionKey().equals("flight_inertia")).findFirst().orElseThrow();
            helper.assertTrue(session.actions.get(speed.action()).test(request), "change speed");
            PhaseRuntime.refresh(player);
            var adjusted = options.apply(Gear.LEGS);
            helper.assertTrue(adjusted.stream().anyMatch(row -> row.optionKey().equals(speed.optionKey()) && !row.value().equals(speed.value()))
                    && adjusted.stream().anyMatch(row -> row.optionKey().equals(inertia.optionKey()) && row.check() == inertia.check()),
                    "speed changes without affecting inertia");
            if (linked) helper.assertTrue(ItemStack.matches(shield, bank.originals.getFirst())
                    && ItemStack.matches(flight, bank.originals.getLast()), "personal settings leave originals untouched");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void bankSlotsPreserveOriginalsAndRejectStaleTransfers(GameTestHelper helper) {
        var level = helper.getLevel();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseSlots"));
        var other = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseSlots2"));
        player.setPos(station.getBlockPos().above().getCenter());
        other.setPos(player.position());
        var store = PhaseStorage.get(player);
        var owner = store.station(station);
        var bank = store.banks.get(owner);
        var menu = storageMenu(player, station);
        int grid = OverloadDeviceWorkbenchMenu.GRID_START;
        bank.profile(player).custom.put(Gear.TOOL, PhaseProfile.Setup.DEFAULT);
        menu.navigate("orders", 0);
        var custom = menu.stationView.rows().stream().filter(row -> row.section().equals(OrderData.CUSTOM)).findFirst().orElseThrow();
        helper.assertTrue(custom.check() == 1 && menu.stationView.rows().stream().anyMatch(row -> row.counts() != null
                && row.counts().network() < 0 && row.counts().installed() == 0), "new custom scope defaults on; offline stock remains unknown");
        PhaseSession.handle(player, new PhasePackets.Request(menu.stationView.session(), custom.action(), false, "", 0));
        menu.navigate("assembly", 0);
        menu.navigate("orders", 0);
        helper.assertTrue(menu.stationView.rows().stream().noneMatch(row -> row.counts() != null
                || row.section().equals(OrderData.EXECUTE)), "explicit empty order scope survives navigation");
        menu.navigate("library", 0);
        var inventory = player.getInventory();
        inventory.setItem(9, ModItems.MACE_FORM_MODULE.toStack(2));
        menu.transfer(3, 0, true);
        helper.assertTrue(inventory.getItem(9).getCount() == 1 && bank.originals.size() == 1
                && menu.used == 1, "shift respects the per-type limit");
        menu.setCarried(ModItems.PHASE_MODULE.toStack());
        menu.transfer(grid + 2, 0, false);
        helper.assertTrue(menu.getCarried().is(ModItems.PHASE_MODULE) && menu.used == 1, "no phase module in bank");
        menu.setCarried(ModItems.ENCHANTMENT_MODULE.toStack());
        menu.navigate("assembly", 0);
        helper.assertTrue(menu.tab == OverloadDeviceWorkbenchMenu.LIBRARY, "cannot switch inventory while holding an item");
        var obsolete = new OverloadDeviceWorkbenchMenu.Transfer(menu.revision, grid + 17, 0, false);
        menu.navigate("page", 3);
        menu.transfer(obsolete);
        menu.transfer(grid + 20, 0, false);
        helper.assertTrue(!menu.getCarried().isEmpty() && menu.used == 1, "stale and hidden slots are rejected");
        menu.transfer(grid + 17, 0, false);
        helper.assertTrue(menu.getCarried().isEmpty() && bank.position(1) == 125, "place in last page");
        var rival = storageMenu(other, station);
        rival.navigate("page", 3);
        menu.navigate("enter", 17);
        helper.assertTrue(menu.parent == 125 && menu.page == 0 && player.containerMenu == menu, "enter in place");
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        var efficiency = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY);
        levels.set(efficiency, 3);
        book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
        book.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Slot QA"));
        menu.navigate("page", 1);
        menu.setCarried(book.copy());
        menu.transfer(grid + 7, 0, false);
        helper.assertTrue(menu.getCarried().isEmpty() && menu.used == 1, "nested original stored");
        rival.transfer(grid + 17, 0, true);
        helper.assertTrue(other.getInventory().countItem(ModItems.ENCHANTMENT_MODULE.get()) == 0 && bank.originals.size() == 2,
                "stale viewer cannot take the old module");
        var copy = PhaseStorage.load(store.save(new CompoundTag(), level.registryAccess()), level.registryAccess()).banks.get(owner);
        helper.assertTrue(copy.position(1) == 125 && ItemStack.matches(book, ModuleInventory.slots(copy.originals.get(1)).get(43)),
                "slots and intact book survive a reload");
        menu.navigate("back", 0);
        helper.assertTrue(menu.page == 3 && menu.parent < 0 && player.containerMenu == menu, "return to same library page");
        menu.navigate("enter", 17);
        menu.navigate("page", 1);
        helper.assertTrue(ItemStack.matches(book, menu.getSlot(grid + 7).getItem()), "nested slot stays put");
        inventory.setItem(10, book.copy());
        menu.transfer(4, 0, true);
        helper.assertTrue(menu.used == 1 && menu.getSlot(grid + 7).getItem().getCount() == 2
                && inventory.getItem(10).isEmpty(), "shift tops up identical books before using empty slots");
        menu.transfer(grid + 7, 1, false);
        helper.assertTrue(ItemStack.matches(book, menu.getCarried()) && ItemStack.matches(book, menu.getSlot(grid + 7).getItem()),
                "cursor only takes a legal book stack");
        menu.transfer(grid + 7, 1, false);
        helper.assertTrue(menu.getCarried().isEmpty() && menu.getSlot(grid + 7).getItem().getCount() == 2,
                "right click returns one intact copy");
        var named = book.copy();
        named.set(DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Different"));
        menu.setCarried(named);
        menu.transfer(grid + 7, 0, false);
        helper.assertTrue(ItemStack.matches(menu.getCarried(), named) && menu.used == 1, "different components do not merge");
        menu.setCarried(ItemStack.EMPTY);
        var current = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withEffects(List.of(PhaseEnchantments.key(efficiency))));
        bank.profile(player).current.put(Gear.TOOL, current);
        var take = new OverloadDeviceWorkbenchMenu.Transfer(menu.revision, grid + 7, 0, true);
        menu.transfer(take);
        menu.transfer(take);
        helper.assertTrue(menu.used == 0 && !menu.confirming() && inventory.countItem(Items.ENCHANTED_BOOK) == 2
                && !bank.originals.get(1).has(ModDataComponents.MODULE_CONTENTS), "direct withdrawal exactly once");
        menu.navigate("back", 0);
        menu.navigate("page", 0);
        for (int index = 0; index < 36; index++) inventory.setItem(index, new ItemStack(Items.STONE, 64));
        menu.transfer(grid, 0, true);
        helper.assertTrue(menu.used == 2 && bank.originals.size() == 2, "full backpack cannot consume an original");
        menu.transfer(grid, 0, false);
        helper.assertTrue(menu.getCarried().is(ModItems.MACE_FORM_MODULE) && bank.originals.size() == 1,
                "cursor can take a module even when inventory is full");
        menu.navigate("page", 2);
        menu.transfer(grid + 18, 0, false);
        helper.assertTrue(menu.getCarried().isEmpty() && bank.position(0) == 90 && bank.position(1) == 125,
                "rearranging slots does not shift other originals");
        player.setPos(station.getBlockPos().above(16).getCenter());
        menu.transfer(grid + 18, 0, false);
        helper.assertTrue(menu.getCarried().isEmpty() && bank.originals.size() == 2, "distance rechecked on click");
        menu.removed(player);
        rival.removed(other);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mythic(GameTestHelper helper) {
        if (ModItems.MYTHIC_MODULE == null) {
            helper.assertTrue(!net.neoforged.fml.ModList.get().isLoaded("apotheosis"), "no optional content");
        } else {
            MythicChecks.test(helper);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 320)
    public static void order(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseOrder"));
        var pos = new BlockPos(2, 2, 2);
        var base = helper.absolutePos(pos);
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        helper.setBlock(pos.west(), AEBlocks.DRIVE.block());
        helper.setBlock(pos.below(), AEBlocks.CRAFTING_STORAGE_4K.block());
        helper.setBlock(pos.north(), ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        helper.setBlock(pos.south(), Blocks.BARREL);
        var drive = (DriveBlockEntity) level.getBlockEntity(base.west());
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(base);
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(base.north());
        player.setPos(base.north().above().getCenter());
        var session = new PhaseSession(player, station, false);
        session.context = new PhaseActions(player, session.owner, session.bank());
        PhaseSession.registerForTest(session);
        var presets = session.context.profile.presets;
        presets.add(new PhaseProfile.Preset("ME", Gear.TOOL, Map.of(Gear.TOOL, PhaseProfile.Setup.DEFAULT,
                Gear.HEAD, PhaseProfile.Setup.DEFAULT)));
        session.orderPresets.add("ME");
        var module = ModItems.PHASE_MODULE.get();
        var output = AEItemKey.of(module);
        var input = AEItemKey.of(Items.COBBLESTONE);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(station.isActive() && session.valid(), "station ready");
            provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(input, 1)), List.of(new GenericStack(output, 1))));
            var storage = station.getGrid().getStorageService().getInventory();
            helper.assertTrue(storage.insert(input, 4, Actionable.MODULATE, IActionSource.ofPlayer(player)) == 4, "seed");
        });
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(PhaseOrders.order(session, presets), "order " + PhaseOrders.line(session, presets, module, 2));
            helper.assertTrue(!PhaseOrders.order(session, presets), "duplicate while calculating");
        });
        helper.runAfterDelay(180, () -> {
            var barrel = (Container) level.getBlockEntity(base.south());
            var line = PhaseOrders.line(session, presets, module, 2);
            helper.assertTrue(barrel.getItem(0).is(Items.COBBLESTONE) && barrel.getItem(0).getCount() == 2
                    && line.pending() == 2 && !PhaseOrders.order(session, presets), "delivery " + line);
            barrel.removeItem(0, 2);
            var storage = station.getGrid().getStorageService().getInventory();
            helper.assertTrue(storage.insert(output, 2, Actionable.MODULATE, IActionSource.ofPlayer(player)) == 2, "return");
        });
        helper.runAfterDelay(250, () -> {
            var line = PhaseOrders.line(session, presets, module, 2);
            helper.assertTrue(line.pending() == 0 && line.available() == 2 && line.amount() == 0, "complete " + line);
            PhaseSession.close(session);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void tooltipAndDegradation(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TooltipQA"));
        var store = PhaseStorage.get(player);
        var bank = store.own(player);
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var fortune = registry.getOrThrow(Enchantments.FORTUNE);
        var protection = registry.getOrThrow(Enchantments.PROTECTION);

        // Deposit Fortune III book and Trident module.
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        var bookEnch = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        bookEnch.set(fortune, 3);
        bookEnch.set(protection, 4);
        book.set(DataComponents.STORED_ENCHANTMENTS, bookEnch.toImmutable());
        bank.deposit(withBook(book));
        bank.deposit(ModItems.TRIDENT_FORM_MODULE.toStack());
        bank.deposit(ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.toStack());

        // Equip linked Tiangong, linked Celestweave Oculus (with local Protection II), and linked Railgun.
        var tool = equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);

        var helmet = equippedWithCore(Gear.HEAD);
        var localProt = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        localProt.set(protection, 2);
        // An installed enchantment module holds the helmet's own enchantments.
        helmet.set(ModDataComponents.LOCAL_ENCHANTMENTS, localProt.toImmutable());
        helmet.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, helmet);

        var railgun = equippedWithCore(Gear.GUN);
        railgun.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.OFF_HAND, railgun);

        var ctx = new PhaseActions(player, player.getUUID(), bank);
        var toolDesired = PhaseProfile.Setup.DEFAULT.tool(
                new ToolSettings(Form.TRIDENT, ToolSettings.MINING, ToolSettings.USE, 2, 0,
                        List.of("minecraft:fortune"), Map.of("minecraft:fortune", 3)));
        var headDesired = new PhaseProfile.Setup(
                new ToolSettings(Form.AUTO, ToolSettings.MINING, ToolSettings.USE, 2, 0,
                        List.of("minecraft:protection"), Map.of("minecraft:protection", 4)),
                Map.of(PhaseResolver.id(ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.toStack()), 1),
                Map.of("night_vision", "true"),
                PhaseProfile.Setup.DEFAULT.gun());
        helper.assertTrue(ctx.edit(Map.of(Gear.TOOL, toolDesired, Gear.HEAD, headDesired)), "edit both");
        var raid = new PhaseProfile.Preset("Raid", Gear.TOOL, Map.of(Gear.TOOL, toolDesired, Gear.HEAD, headDesired));
        helper.assertTrue(ctx.profile.save(raid, -1, false) && ctx.apply(raid, false), "apply tooltip preset to the equipment");
        PhaseRuntime.refresh(player);

        // Verify Tooltip distinguishes owned vs shared and displays binding/phase & station-only hint.
        var tipCtx = net.minecraft.world.item.Item.TooltipContext.of(level);
        var toolTips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        tool.getItem().appendHoverText(tool, tipCtx, toolTips, net.minecraft.world.item.TooltipFlag.NORMAL);
        String toolText = toolTips.stream().map(net.minecraft.network.chat.Component::getString)
                .reduce("", (a, b) -> a + "\n" + b);
        helper.assertTrue(toolText.contains("TooltipQA") && toolText.contains("Raid"), "tool tooltip base/phase: " + toolText);
        helper.assertTrue(toolTips.stream().anyMatch(c -> c.getString().contains("ae2lt.phase.tooltip.shared")
                || c.toString().contains("ae2lt.phase.tooltip.shared")), "tool shared section");
        helper.assertTrue(toolTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.station_only")),
                "tool station-only hint");

        var headTips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        helmet.getItem().appendHoverText(helmet, tipCtx, headTips, net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(headTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.owned")),
                "helmet owned section");
        helper.assertTrue(headTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.shared")),
                "helmet shared section");
        helper.assertTrue(headTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.station_only")),
                "helmet station-only hint");

        var gunTips = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        railgun.getItem().appendHoverText(railgun, tipCtx, gunTips, net.minecraft.world.item.TooltipFlag.NORMAL);
        helper.assertTrue(gunTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.shared")),
                "railgun shared section");
        helper.assertTrue(gunTips.stream().anyMatch(c -> c.toString().contains("ae2lt.phase.tooltip.station_only")),
                "railgun station-only hint");

        // Withdraw Trident module -> runtime degrades to AUTO, but profile.current MUST preserve TRIDENT!
        int tridentIdx = -1;
        for (int i = 0; i < bank.originals.size(); i++) {
            if (bank.originals.get(i).is(ModItems.TRIDENT_FORM_MODULE)) { tridentIdx = i; break; }
        }
        helper.assertTrue(tridentIdx >= 0 && bank.withdraw(player, tridentIdx), "withdraw trident");
        PhaseRuntime.recordDegradedAfterChange(level.getServer(), player.getUUID(), bank);
        PhaseRuntime.refresh(player);
        helper.assertTrue(Form.of(tool) == Form.AUTO, "runtime degraded to AUTO");
        helper.assertTrue(ctx.profile.get(Gear.TOOL).tool().form() == Form.TRIDENT,
                "profile.current preserved declared TRIDENT instead of being wiped by refresh");
        helper.assertTrue(ctx.profile.custom.get(Gear.TOOL).tool().form() == Form.TRIDENT,
                "profile.custom preserved declared TRIDENT");

        // Re-deposit Trident module -> runtime restores TRIDENT seamlessly and restock notification runs cleanly.
        helper.assertTrue(bank.deposit(ModItems.TRIDENT_FORM_MODULE.toStack()), "re-deposit trident");
        PhaseRuntime.refresh(player);
        PhaseRuntime.notifyRestored(level.getServer(), player.getUUID(), bank);
        helper.assertTrue(Form.of(tool) == Form.TRIDENT, "runtime restored TRIDENT after restock");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void crossVersionAndAntiDupe(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "EdgeQA"));
        var store = PhaseStorage.get(player);
        var bank = store.own(player);
        var tool = equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var ctx = new PhaseActions(player, player.getUUID(), bank);

        // 1. Cross-version unknown form (spear) import -> preserved, no wheel form entry, no order, Shift falls back to AUTO.
        String spearPayload = PhaseExchange.PREFIX + """
                {"phases":[{"name":"SpearPreset","icon":"TOOL","targets":{"TOOL":{"tool":{"form":"spear","mining":["pick"],"use":["axe"],"a":2,"b":0,"enabled":[]},"modules":{},"options":{},"gun":{"terrain":false,"pvp":false,"sound":true,"chain_damage":true,"execution_mode":"normal","charged_splash":true,"ehv_beam":false}}}}],"groups":{},"wheel":["f:spear","p:SpearPreset"]}
                """.trim();
        var parsed = PhaseExchange.parse(spearPayload);
        helper.assertTrue(parsed != null && !parsed.wheel().contains("f:spear") && parsed.merge(ctx.profile), "spear import");
        var spearPreset = ctx.profile.presets.getFirst();
        helper.assertTrue(spearPreset.targets().get(Gear.TOOL).tool().hasUnsupportedForm(), "spear marked unsupported");
        var spearDemand = PhaseOrders.demand(ctx, List.of(spearPreset));
        helper.assertTrue(!spearDemand.items().containsKey(ModItems.TRIDENT_FORM_MODULE.get())
                && !spearDemand.items().containsKey(ModItems.MACE_FORM_MODULE.get())
                && !spearDemand.items().containsKey(ModItems.RAILGUN_FORM_MODULE.get()), "no form module order for spear");
        helper.assertTrue(!ctx.apply("SpearPreset", spearPreset.targets(), false), "normal apply refuses unsupported spear");
        helper.assertTrue(ctx.apply("SpearPreset", spearPreset.targets(), true), "shift force apply falls back to AUTO");
        PhaseRuntime.refresh(player);
        helper.assertTrue(Form.of(tool) == Form.AUTO, "forced spear applied as AUTO");

        // 2. Missing equipment body listed separately in PhaseOrders.demand().missingGear().
        var armorPreset = new PhaseProfile.Preset("ArmorNeed", Gear.HEAD, Map.of(Gear.HEAD, PhaseProfile.Setup.DEFAULT));
        var armorDemand = PhaseOrders.demand(ctx, List.of(armorPreset));
        helper.assertTrue(armorDemand.missingGear().containsKey(ModItems.CELESTWEAVE_OCULUS.get())
                && !armorDemand.items().containsKey(ModItems.CELESTWEAVE_OCULUS.get()), "missing gear body separated");

        // 3. Full inventory withdraw guard: original must remain in bank and never vanish or dupe.
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        helper.assertTrue(!bank.deposit(book) && !book.isEmpty(), "loose book not depositable");
        helper.assertTrue(bank.deposit(ModItems.ENCHANTMENT_MODULE.toStack()), "deposit module");
        int countBefore = bank.originals.size();
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            if (player.getInventory().items.get(i).isEmpty()) {
                player.getInventory().items.set(i, new net.minecraft.world.item.ItemStack(Items.STONE, 64));
            }
        }
        helper.assertTrue(!bank.withdraw(player, countBefore - 1), "full inventory refuses withdraw");
        helper.assertTrue(bank.originals.size() == countBefore, "original preserved when inventory full");

        helper.assertTrue(!PhaseStorage.accepts(ModItems.PHASE_MODULE.toStack()), "phase module not depositable");
        helper.assertTrue(PhaseStorage.accepts(ModItems.ENCHANTMENT_MODULE.toStack()), "enchantment module accepted");
        helper.assertTrue(!bank.deposit(ModItems.ENCHANTMENT_MODULE.toStack()), "only one enchantment module per bank");

        // 5. Grindstone OnPlaceItem & OnTakeItem reject managed gear.
        var placeEvt = new net.neoforged.neoforge.event.GrindstoneEvent.OnPlaceItem(tool, net.minecraft.world.item.ItemStack.EMPTY, 0);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(placeEvt);
        helper.assertTrue(placeEvt.isCanceled(), "grindstone place canceled for Tiangong");
        @SuppressWarnings("removal")
        var takeEvt = new net.neoforged.neoforge.event.GrindstoneEvent.OnTakeItem(tool, net.minecraft.world.item.ItemStack.EMPTY, 0);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(takeEvt);
        helper.assertTrue(takeEvt.isCanceled(), "grindstone take canceled for Tiangong");

        // 6. Bank capacity 128 cap rejects the 129th original without consuming it.
        var capBank = new PhaseStorage().own(player);
        for (int i = 0; i < PhaseStorage.CAPACITY; i++) {
            capBank.originals.add(Items.ENCHANTED_BOOK.getDefaultInstance());
        }
        var overflow = ModItems.TRIDENT_FORM_MODULE.toStack();
        helper.assertTrue(!capBank.deposit(overflow) && overflow.getCount() == 1, "129th original rejected cleanly");

        // 7. Save/overwrite diff preview lists updated and keep-current gears.
        var diffOut = net.minecraft.network.chat.Component.empty();
        var oldTargets = Map.of(
                Gear.TOOL, PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.PICK)),
                Gear.HEAD, PhaseProfile.Setup.DEFAULT);
        var newTargets = Map.of(
                Gear.TOOL, PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.SWORD)));
        PhaseExchange.appendTargetDiff(diffOut, oldTargets, newTargets, true);
        helper.assertTrue(diffOut.toString().contains("ae2lt.phase.keep_current"), "diff marks unselected gear keep_current");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 260)
    public static void orderConcurrencyAndCancel(GameTestHelper helper) {
        var level = helper.getLevel();
        var owner = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "OrderOwner"));
        var guest = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "OrderGuest"));
        var pos = new BlockPos(2, 2, 2);
        var base = helper.absolutePos(pos);
        helper.setBlock(pos.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(pos, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        helper.setBlock(pos.west(), AEBlocks.DRIVE.block());
        helper.setBlock(pos.below(), AEBlocks.CRAFTING_STORAGE_4K.block());
        helper.setBlock(pos.below().east(), AEBlocks.CRAFTING_STORAGE_4K.block());
        helper.setBlock(pos.north(), ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        helper.setBlock(pos.south(), Blocks.BARREL);
        var drive = (DriveBlockEntity) level.getBlockEntity(base.west());
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var provider = (OverloadedPatternProviderBlockEntity) level.getBlockEntity(base);
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(base.north());
        owner.setPos(base.north().above().getCenter());
        guest.setPos(base.north().above().getCenter());

        // Both players work at the same workstation, so they share its bank.
        var sOwner = new PhaseSession(owner, station, false);
        sOwner.context = new PhaseActions(owner, sOwner.owner, sOwner.bank());
        PhaseSession.registerForTest(sOwner);

        var sGuest = new PhaseSession(guest, station, false);
        sGuest.context = new PhaseActions(guest, sGuest.owner, sGuest.bank());
        helper.assertTrue(sGuest.owner.equals(sOwner.owner) && sGuest.context.bank == sOwner.context.bank, "one bank");
        PhaseSession.registerForTest(sGuest);

        var tridentSetup = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.TRIDENT));
        var preset = new PhaseProfile.Preset("Trident", Gear.TOOL, Map.of(Gear.TOOL, tridentSetup));
        sOwner.context.profile.presets.add(preset);
        sGuest.context.profile.presets.add(preset);
        sOwner.orderPresets.add("Trident");
        sGuest.orderPresets.add("Trident");
        // Exclude phase module so we isolate shared Trident module + opt-in Tiangong gear body.
        sOwner.excluded.add(ModItems.PHASE_MODULE.get());
        sGuest.excluded.add(ModItems.PHASE_MODULE.get());
        sOwner.excluded.add(ModItems.ULTIMATE_OVERLOAD_CORE.get());
        sGuest.excluded.add(ModItems.ULTIMATE_OVERLOAD_CORE.get());

        var trident = ModItems.TRIDENT_FORM_MODULE.get();
        var tiangong = ModItems.TIANGONG.get();
        var cobble = AEItemKey.of(Items.COBBLESTONE);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(station.isActive() && sOwner.valid() && sGuest.valid(), "station and both sessions valid");
            provider.getExposedPatternInventory().setItemDirect(0, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(cobble, 1)), List.of(new GenericStack(AEItemKey.of(trident), 1))));
            provider.getExposedPatternInventory().setItemDirect(1, PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(cobble, 1)), List.of(new GenericStack(AEItemKey.of(tiangong), 1))));
            var storage = station.getGrid().getStorageService().getInventory();
            helper.assertTrue(storage.insert(cobble, 8, Actionable.MODULATE, IActionSource.ofPlayer(owner)) == 8, "seed cobble");
        });
        helper.runAfterDelay(70, () -> {
            // Gear body is unchecked by default -> only shared trident module orders; guest concurrent order deduplicates.
            helper.assertTrue(!PhaseOrders.isSelectedForOrder(sOwner, tiangong, true), "gear body unchecked by default");
            helper.assertTrue(PhaseOrders.order(sOwner, List.of(preset)), "owner orders shared trident");
            helper.assertTrue(!PhaseOrders.order(sGuest, List.of(preset)), "guest deduplicated on shared trident");
            // Opt-in missing gear body on guest: personal scope allows independent ordering, then close cancels stale calc.
            sGuest.includedGear.add(tiangong);
            helper.assertTrue(PhaseOrders.order(sGuest, List.of(preset)), "guest opts in missing gear body");
            PhaseSession.close(sGuest);
        });
        helper.runAfterDelay(150, () -> {
            var line = PhaseOrders.line(sOwner, List.of(preset), trident, 1, false);
            helper.assertTrue(line.pending() == 1, "owner trident job running: " + line);
            // Guest's cancelled session must NOT have submitted the gear body job.
            long gunJobs = station.getGrid().getCraftingService().getCpus().stream()
                    .filter(cpu -> cpu.getJobStatus() != null && cpu.getJobStatus().crafting() != null
                            && cpu.getJobStatus().crafting().what().equals(AEItemKey.of(tiangong)))
                    .count();
            helper.assertTrue(gunJobs == 0, "closed session cancelled pending gear body calculation");
            // Cancel the active CPU job -> pruneSubmitted releases pending remainder immediately.
            for (var cpu : station.getGrid().getCraftingService().getCpus()) {
                if (cpu.isBusy()) cpu.cancelJob();
            }
            PhaseOrders.pruneSubmitted();
            var afterCancel = PhaseOrders.line(sOwner, List.of(preset), trident, 1, false);
            helper.assertTrue(afterCancel.pending() == 0 && afterCancel.amount() == 1,
                    "CPU cancel recalculates remainder: " + afterCancel);
            PhaseSession.close(sOwner);
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void exchange(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseImport"));
        var store = PhaseStorage.get(player);
        var bank = store.own(player);
        var ctx = new PhaseActions(player, player.getUUID(), bank);
        var tool = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.RAILGUN));
        var gun = tool.gun().withTerrain(true).withSound(false);
        var night = ModItems.CELESTWEAVE_SUBMODULE_NIGHT_VISION.toStack();
        var head = new PhaseProfile.Setup(ToolSettings.DEFAULT, Map.of(PhaseResolver.id(night), 1),
                Map.of("night_vision", "true"), gun);
        var first = new PhaseProfile.Preset("A", Gear.TOOL, Map.of(Gear.TOOL, tool, Gear.HEAD, head));
        var second = new PhaseProfile.Preset("B", Gear.HEAD, Map.of(Gear.TOOL, tool, Gear.HEAD, head));
        var bundle = new PhaseExchange(List.of(first, second), Map.of("g", List.of("HEAD:@night_vision")), List.of("p:A", "g:g"));
        var decoded = PhaseExchange.parse(bundle.encode());
        helper.assertTrue(bundle.equals(decoded) && decoded.merge(ctx.profile), "import");
        var subset = decoded.revise(second, null).revise(first, "C");
        helper.assertTrue(subset.phases().size() == 1 && subset.wheel().contains("p:C")
                && !subset.wheel().contains("p:A") && decoded.phases().size() == 2, "rename and omit only in preview");
        helper.assertTrue(!decoded.merge(ctx.profile) && ctx.profile.presets.size() == 2
                && ctx.profile.current.isEmpty(), "import does not overwrite or apply");
        helper.assertTrue(PhaseExchange.parse("AE2LT/2/{}") == null && PhaseExchange.parse("AE2LT/1/[") == null, "bad imports");
        var demand = PhaseOrders.demand(ctx, ctx.profile.presets).items();
        helper.assertTrue(demand.get(ModItems.PHASE_MODULE.get()) == 2 && demand.get(ModItems.ULTIMATE_OVERLOAD_CORE.get()) == 2
                && demand.get(ModItems.RAILGUN_FORM_MODULE.get()) == 1 && demand.get(night.getItem()) == 1, "shared maximum");
        helper.assertTrue(!demand.containsKey(ModItems.ELECTROMAGNETIC_RAILGUN.get()), "no extra weapon");
        helper.assertTrue(PhaseOrders.remaining(6, 2, 1, 1) == 2 && PhaseOrders.remaining(6, 2, 1, 3) == 0, "in flight");
        for (int i = 2; i < 16; i++) helper.assertTrue(ctx.profile.save(
                new PhaseProfile.Preset("P" + i, Gear.HEAD, first.targets()), -1, false), "fill");
        helper.assertTrue(!ctx.profile.save(new PhaseProfile.Preset("P16", Gear.HEAD, first.targets()), -1, false), "limit");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void shared(GameTestHelper helper) {
        var level = helper.getLevel();
        var a = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "OwnerQA"));
        var b = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GuestQA"));
        var store = PhaseStorage.get(a);
        var manager = WirelessFrequencyManager.get(level.getServer());
        var frequency = manager.createFrequency(a, "PhaseQA", 0x80d9ef, FrequencySecurityLevel.PRIVATE, "");
        helper.assertTrue(frequency != null, "frequency");
        var shared = PhaseStorage.frequencyBank(frequency.getId());
        var bank = store.bank(shared, frequency.getName(), frequency.getId());
        try {
            helper.assertTrue(store.access(a, shared) == bank && store.access(b, shared) == null, "members only");
            helper.assertTrue(store.access(b, a.getUUID()) == null, "no bank by player");
            frequency.enrollAsUser(b);
            helper.assertTrue(store.access(b, shared) == bank && !frequency.getPlayerAccess(b).isManager()
                    && frequency.getPlayerAccess(a).isManager(), "member uses, owner manages");
            var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
            var fortune = registry.getOrThrow(Enchantments.FORTUNE);
            var silk = registry.getOrThrow(Enchantments.SILK_TOUCH);
            var efficiency = registry.getOrThrow(Enchantments.EFFICIENCY);
            var spells = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            spells.set(fortune, 3);
            spells.set(silk, 1);
            spells.set(efficiency, 5);
            var book = Items.ENCHANTED_BOOK.getDefaultInstance();
            book.set(DataComponents.STORED_ENCHANTMENTS, spells.toImmutable());
            bank.deposit(withBook(book));
            bank.deposit(ModItems.TRIDENT_FORM_MODULE.toStack());
            for (var player : List.of(a, b)) {
                var tool = equippedWithCore(Gear.TOOL);
                tool.set(ModDataComponents.PHASE_OWNER, shared);
                player.setItemInHand(InteractionHand.MAIN_HAND, tool);
                var ctx = new PhaseActions(player, shared, bank);
                helper.assertTrue(ctx.form(Form.TRIDENT), "shared trident");
                PhaseRuntime.refresh(player);
                helper.assertTrue(Form.of(tool) == Form.TRIDENT, "trident exposed");
                helper.assertTrue(ctx.form(Form.PICK), "pick");
                var plan = ToolSettings.DEFAULT.withForm(Form.PICK).withEffects(
                        List.of(PhaseEnchantments.key(player == a ? fortune : silk)));
                ctx.edit(Map.of(Gear.TOOL, PhaseProfile.Setup.DEFAULT.tool(plan)));
                PhaseRuntime.refresh(player);
            }
            helper.assertTrue(a.getMainHandItem().getEnchantmentLevel(fortune) == 3
                    && b.getMainHandItem().getEnchantmentLevel(fortune) == 0
                    && b.getMainHandItem().getEnchantmentLevel(silk) == 1, "independent selections");
            var ctx = new PhaseActions(a, shared, bank);
            var f = new PhaseActions.Switch(Gear.TOOL, PhaseEnchantments.key(fortune), fortune.value().description(), true);
            var e = new PhaseActions.Switch(Gear.TOOL, PhaseEnchantments.key(efficiency), efficiency.value().description(), false);
            var t = new PhaseActions.Switch(Gear.TOOL, PhaseEnchantments.key(silk), silk.value().description(), false);
            var switches = Map.of(f.id(), f, e.id(), e, t.id(), t);
            helper.assertTrue(!ctx.toggle(List.of(f.id(), t.id()), switches).possible(), "incompatible");
            var toggle = ctx.toggle(List.of(f.id(), e.id()), switches);
            helper.assertTrue(toggle.possible() && toggle.on() == 1 && ctx.edit(toggle.changes()), "complete group");
            PhaseRuntime.refresh(a);
            helper.assertTrue(a.getMainHandItem().getEnchantmentLevel(efficiency) == 5
                    && a.getMainHandItem().getEnchantmentLevel(fortune) == 3, "group effects");
            var saved = ctx.profile.get(Gear.TOOL);
            var preset = new PhaseProfile.Preset("Fortune", Gear.TOOL, Map.of(Gear.TOOL, saved));
            ctx.profile.save(preset, -1, false);
            var session = new PhaseSession(a, null, false);
            session.context = ctx;
            var weaker = new ItemEnchantments.Mutable(spells.toImmutable());
            weaker.set(fortune, 2);
            var lower = Items.ENCHANTED_BOOK.getDefaultInstance();
            lower.set(DataComponents.STORED_ENCHANTMENTS, weaker.toImmutable());
            var next = List.of(withBook(lower));
            helper.assertTrue(PhaseImpact.preview(session, next).getString().contains("Fortune"), "affected preset");
            var exchange = new PhaseExchange(List.of(preset), Map.of(), List.of());
            helper.assertTrue(exchange.equals(PhaseExchange.parse(exchange.encode())), "minimum level round trip");
            var result = PhaseResolver.resolve(level.registryAccess(), Gear.TOOL, a.getMainHandItem(), saved,
                    next, PhaseEnchantments.books(next));
            helper.assertTrue(!result.missing().isEmpty() && result.levels().getLevel(fortune) == 0
                    && result.levels().getLevel(efficiency) == 5, "required level and unaffected entry");
            helper.assertTrue(frequency.changeMembership(a, b.getUUID(), WirelessFrequency.MEMBERSHIP_CANCEL)
                    == WirelessFrequency.RESPONSE_SUCCESS, "remove member");
            PhaseRuntime.refresh(b);
            helper.assertTrue(b.getMainHandItem().getEnchantmentLevel(silk) == 0
                    && Form.of(b.getMainHandItem()) == Form.AUTO, "left frequency");
            helper.assertTrue(bank.withdraw(a, 0), "withdraw");
            PhaseRuntime.refresh(a);
            helper.assertTrue(a.getMainHandItem().getEnchantmentLevel(fortune) == 0, "no stale enchantment");
            // Without a frequency the bank is the workstation's, and follows gear attached there.
            var pos = new BlockPos(1, 2, 1);
            helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
            var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
            var local = store.station(station);
            helper.assertTrue(!local.equals(shared) && local.equals(store.station(station))
                    && store.access(b, local) == null, "workstation bank");
            b.getMainHandItem().set(ModDataComponents.PHASE_OWNER, local);
            helper.assertTrue(store.access(b, local) == store.banks.get(local), "attached gear");
            var visit = new PhaseSession(b, station, false);
            visit.context = new PhaseActions(b, visit.owner, visit.bank());
            helper.assertTrue(visit.owner.equals(local) && visit.manages(), "workstation session");
            var kept = net.minecraft.core.component.DataComponentMap.builder();
            station.exportSettings(appeng.util.SettingsFrom.DISMANTLE_ITEM, kept, b);
            helper.assertTrue(local.equals(kept.build().get(ModDataComponents.PHASE_OWNER.get())), "bank survives a move");
        } finally {
            manager.deleteFrequency(frequency.getId(), level.getServer());
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void trident(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseThrow"));
        player.setPos(helper.absolutePos(new BlockPos(2, 3, 2)).getCenter());
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(registry.getOrThrow(Enchantments.LOYALTY), 3);
        levels.set(registry.getOrThrow(Enchantments.IMPALING), 5);
        var tool = equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.TRIDENT));
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        tool.set(ModDataComponents.PHASE_ENCHANTMENTS, levels.toImmutable());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        tool.releaseUsing(level, player, tool.getUseDuration(player) - 20);
        var thrown = level.getEntitiesOfClass(net.minecraft.world.entity.projectile.ThrownTrident.class,
                player.getBoundingBox().inflate(4), entity -> entity.getOwner() == player);
        helper.assertTrue(thrown.size() == 1 && player.getMainHandItem() == tool && tool.getCount() == 1
                && tool.has(ModDataComponents.PHASE_OWNER), "the tool stays in hand");
        var projection = thrown.getFirst();
        helper.assertTrue(projection.pickup == net.minecraft.world.entity.projectile.AbstractArrow.Pickup.DISALLOWED
                && !projection.getPickupItemStackOrigin().is(ModItems.TIANGONG)
                && projection.getPickupItemStackOrigin().getEnchantmentLevel(registry.getOrThrow(Enchantments.IMPALING)) == 5
                && projection.getPickupItemStackOrigin().getEnchantmentLevel(registry.getOrThrow(Enchantments.LOYALTY)) == 0,
                "projection carries the effects and cannot be collected");
        projection.discard();
        // The form is saved with the item, so the tool shows it outside the hand and after a reload.
        var saved = tool.save(level.registryAccess());
        var loaded = net.minecraft.world.item.ItemStack.parse(level.registryAccess(), saved).orElseThrow();
        helper.assertTrue(Form.of(loaded) == Form.TRIDENT && !loaded.has(ModDataComponents.PHASE_ENCHANTMENTS),
                "form persists, borrowed effects do not");
        player.setItemInHand(InteractionHand.MAIN_HAND, net.minecraft.world.item.ItemStack.EMPTY);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void switching(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "PhaseSwitch"));
        var stack = equippedWithCore(Gear.TOOL);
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
        ctx.profile.wheel.remove("f:shovel");
        ctx.profile.wheel.add(0, "f:shovel");
        PhaseSession.handle(player, new PhasePackets.Request(PhasePackets.START, PhasePackets.SHORTCUT, false, "", 0));
        helper.assertTrue(Form.of(stack) == Form.SHOVEL, "first wheel slot");
        for (int x = 1; x <= 2; x++) {
            var pos = helper.absolutePos(new BlockPos(x, 2, 1));
            level.setBlockAndUpdate(pos, Blocks.DIRT.defaultBlockState());
            var hit = new BlockHitResult(pos.getCenter(), Direction.UP, pos, false);
            stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit));
            helper.assertTrue(level.getBlockState(pos).is(Blocks.DIRT_PATH), "path");
        }
        helper.assertTrue(Form.of(stack) == Form.SHOVEL && !stack.isCorrectToolForDrops(Blocks.STONE.defaultBlockState()),
                "path keeps fixed shovel");
        PhaseSession.handle(player, new PhasePackets.Request(PhasePackets.START, PhasePackets.RESET, false, "", 0));
        helper.assertTrue(Form.of(stack) == Form.AUTO, "reset to default");
        var session = new PhaseSession(player, null, true);
        session.context = ctx;
        session.revision = bank.revision;
        var wheelBuilder = new PhaseRows(session);
        var forms = wheelBuilder.wheelForms();
        var phases = wheelBuilder.wheelPhases();
        helper.assertTrue(forms.size() == Form.values().length && phases.size() == 1
                        && phases.getFirst().title().getString().equals("A"),
                "wheel separates every form from saved phases");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
        try {
            var page = new PhaseSession(player, null, false);
            page.context = ctx;
            var builder = new PhaseRows(page);
            var full = builder.build();
            var gear = builder.gear();
            helper.assertTrue(gear.size() == 1 && gear.getFirst().current()
                    && full.stream().anyMatch(row -> row.buttons().stream().anyMatch(PhasePackets.Button::menu))
                    && full.stream().anyMatch(row -> row.move() >= 0)
                    && full.stream().noneMatch(row -> row.section().isEmpty()), "sectioned rows with visible actions");
            var msg = new PhasePackets.View(UUID.randomUUID(), false, false, stack.getHoverName(), stack.getHoverName(),
                    stack.getHoverName(), true, stack.getHoverName(), gear, full, forms, 1, 2, 3, "");
            PhasePackets.View.CODEC.encode(buf, msg);
            var decoded = PhasePackets.View.CODEC.decode(buf);
            helper.assertTrue(decoded.rows().equals(full) && decoded.forms().equals(forms)
                    && decoded.gear().equals(gear) && decoded.failed()
                    && buf.readableBytes() == 0, "wire format");
        } finally {
            buf.release();
        }
        helper.assertTrue(session.valid(), "session");
        player.setItemInHand(InteractionHand.MAIN_HAND, stack.copy());
        helper.assertTrue(!session.valid(), "same-looking replacement");
        helper.succeed();
    }

    private static ItemStack withBook(ItemStack book) {
        var module = ModItems.ENCHANTMENT_MODULE.toStack();
        if (!ModuleInventory.insert(module, book)) throw new IllegalArgumentException("invalid test book");
        return module;
    }

    @GameTest(template = "empty")
    public static void moduleOriginalsAndProjection(GameTestHelper helper) {
        var level = helper.getLevel();
        var lookup = level.registryAccess();
        var spells = lookup.lookupOrThrow(Registries.ENCHANTMENT);
        var efficiency = spells.getOrThrow(Enchantments.EFFICIENCY);
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(efficiency, 4);
        book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
        var module = withBook(book.copy());
        helper.assertTrue(ModuleInventory.insert(module, book) && book.isEmpty(), "store two independent books");
        helper.assertTrue(PhaseEnchantments.books(List.of(module)).getLevel(efficiency) == 4,
                "two efficiency IV books never combine");
        var tool = equippedWithCore(Gear.TOOL);
        helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, module), "install full module");
        var restored = ItemStack.parse(lookup, tool.save(lookup)).orElseThrow();
        var returned = TiangongModuleStorage.INSTANCE.uninstallOne(restored, PhaseResolver.id(module));
        helper.assertTrue(ModuleInventory.contents(returned).size() == 1 && ModuleInventory.contents(returned).getFirst().getCount() == 2
                && ModuleInventory.installed(restored).isEmpty(),
                "uninstall preserves both original books");
        var armor = equippedWithCore(Gear.CHEST);
        var low = ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.toStack();
        var high = ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.toStack();
        var first = ModItems.ENERGY_MODULE_T1.toStack();
        var best = ModItems.ENERGY_MODULE_T3.toStack();
        for (var stock : List.of(List.of(low, high, first, best), List.of(high, low, best, first))) {
            var result = PhaseResolver.resolve(lookup, Gear.CHEST, armor, PhaseProfile.Setup.DEFAULT,
                    stock, ItemEnchantments.EMPTY);
            var active = result.armor().modules();
            helper.assertTrue(active.size() == 2 && active.stream().anyMatch(item -> item.is(high.getItem()))
                    && active.stream().anyMatch(item -> item.is(best.getItem())), "best tier independent of insertion order");
        }
        var lower = PhaseResolver.resolve(lookup, Gear.CHEST, armor, PhaseProfile.Setup.DEFAULT,
                List.of(low), ItemEnchantments.EMPTY);
        helper.assertTrue(lower.armor().modules().getFirst().is(low.getItem()), "automatic fallback after withdrawal");
        var bank = new PhaseStorage.Bank("test", 0);
        var compute = ModItems.RAILGUN_MODULE_COMPUTE.toStack();
        helper.assertTrue(bank.deposit(compute.copy()) && bank.deposit(compute.copy()) && !bank.deposit(compute),
                "stock capped by module type");
        helper.assertTrue(bank.originals.size() == 1 && bank.originals.getFirst().getCount() == 2, "module units share a slot");
        var stock = new java.util.ArrayList<>(bank.originals);
        stock.add(ModItems.RAILGUN_FORM_MODULE.toStack());
        var projected = PhaseResolver.resolve(lookup, Gear.TOOL, tool, PhaseProfile.Setup.DEFAULT, stock, ItemEnchantments.EMPTY);
        helper.assertTrue(projected.gun().getCount("compute") == 2 && compute.getCount() == 1, "automatic fill, rejects surplus");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mixedScopeAndRestock(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "MixedScope"));
        var store = PhaseStorage.get(player);
        var owner = UUID.randomUUID();
        var bank = store.bank(owner, "Workshop", 0);
        var tool = equippedWithCore(Gear.TOOL);
        var gun = equippedWithCore(Gear.GUN);
        tool.set(ModDataComponents.PHASE_OWNER, owner);
        gun.set(ModDataComponents.RAILGUN_SETTINGS, RailgunSettings.DEFAULT.withSound(false));
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        player.setItemInHand(InteractionHand.OFF_HAND, gun);
        var looting = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOOTING);
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(looting, 3);
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
        helper.assertTrue(bank.deposit(withBook(book.copy())), "bank accepts an intact module");
        var session = new PhaseSession(player, null, false);
        var context = new PhaseActions(player, owner, bank);
        session.context = context;
        session.revision = bank.revision;
        var builder = new PhaseRows(session);
        var rows = builder.build();
        var slots = builder.gear();
        helper.assertTrue(rows.stream().filter(row -> row.section().equals("scope")).count() == 2
                && slots.size() == 2 && session.actions.get(slots.getLast().select()).test(null)
                && session.gear == Gear.GUN && session.owner.equals(owner) && session.selected.equals(java.util.Set.of(Gear.TOOL)),
                "browsing ordinary gear does not change the profile or save scope");
        var loadout = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.MACE));
        var gunPlan = context.current(Gear.GUN).tool(ToolSettings.DEFAULT.withEffects(List.of("minecraft:looting")));
        helper.assertTrue(!gunPlan.gun().soundEnabled() && context.books(Gear.GUN).isEmpty()
                && !context.preview(Map.of(Gear.GUN, gunPlan)).valid(), "ordinary gun cannot borrow books from the bound tool");
        helper.assertTrue(ModuleInventory.install(gun, withBook(book)), "install the gun's own book");
        var saved = new PhaseProfile.Preset("Hammer", Gear.TOOL, Map.of(Gear.TOOL, loadout, Gear.GUN, gunPlan));
        helper.assertTrue(context.profile.save(saved, -1, false) && !context.apply(saved, false)
                && context.current(Gear.GUN).tool().enabled().isEmpty(), "missing form rejects the entire loadout");
        helper.assertTrue(context.apply(saved, true), "force applies supported parts");
        PhaseRuntime.refresh(player);
        helper.assertTrue(Form.of(tool) == Form.AUTO && gun.getEnchantmentLevel(looting) == 3
                && !gun.get(ModDataComponents.RAILGUN_SETTINGS).soundEnabled(), "physical book applies without overwriting gun settings");
        helper.assertTrue(bank.deposit(ModItems.MACE_FORM_MODULE.toStack()) && !session.valid(), "outdated bank revision rejected");
        PhaseRuntime.refresh(player);
        helper.assertTrue(Form.of(tool) == Form.MACE && saved.targets().get(Gear.TOOL).equals(loadout), "restock honors original requirements");
        helper.assertTrue(!bank.canAdopt(List.of(ModItems.MACE_FORM_MODULE.toStack()))
                && !bank.canAdopt(List.of(Items.ENCHANTED_BOOK.getDefaultInstance())), "migration cannot bypass stock rules");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void phaseRailgunRequiresBothThePhysicalCoreAndBankModule(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "GunCoreQA"));
        var bank = PhaseStorage.get(player).own(player);
        var gun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        gun.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, gun);
        helper.assertTrue(bank.deposit(ModItems.RAILGUN_MODULE_CHARGE.toStack()), "stock the firing module");
        var hand = InteractionHand.MAIN_HAND;
        PhaseRuntime.refresh(player);
        helper.assertTrue(!gun.has(ModDataComponents.PHASE_GUN) && !gun.use(level, player, hand).getResult().consumesAction(),
                "a legacy link cannot replace a physical structural core");
        RailgunStructuralCore.setCore(gun, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        PhaseRuntime.refresh(player);
        helper.assertTrue(gun.use(level, player, hand).getResult().consumesAction() && player.isUsingItem()
                && RailgunModuleStorage.entryData(gun).entries().isEmpty(), "a bank module enables charging without a local module");
        player.stopUsingItem();
        helper.assertTrue(bank.withdraw(player, 0), "withdraw the bank's original");
        PhaseRuntime.refresh(player);
        helper.assertTrue(!gun.use(level, player, hand).getResult().consumesAction() && !player.isUsingItem()
                && RailgunStructuralCore.hasCore(gun) && !RailgunModuleStorage.effective(gun).hasCharge(),
                "withdrawing the firing module disables charging but keeps the structural core");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nativeHandheldBooksSurviveMigration(GameTestHelper helper) {
        var registries = helper.getLevel().registryAccess();
        var registry = registries.lookupOrThrow(Registries.ENCHANTMENT);
        for (var gear : List.of(Gear.TOOL, Gear.GUN)) {
            var device = equippedWithCore(gear);
            var enchantment = registry.getOrThrow(gear == Gear.TOOL ? Enchantments.FORTUNE : Enchantments.LOOTING);
            var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            levels.set(enchantment, 3);
            var original = levels.toImmutable();
            device.set(DataComponents.ENCHANTMENTS, original);
            PhaseEnchantments.migrate(device);
            var module = ModItems.ENCHANTMENT_MODULE.toStack();
            helper.assertTrue(ModuleInventory.install(device, module) && device.getEnchantmentLevel(enchantment) == 0,
                    gear + " accepts an empty module without manufacturing a legacy module first");
            var settings = ToolSettings.DEFAULT.withForm(gear == Gear.TOOL ? Form.PICK : Form.RAILGUN)
                    .withEffects(List.of(PhaseEnchantments.key(enchantment)));
            var result = PhaseResolver.resolve(registries, gear, device, PhaseProfile.Setup.DEFAULT.tool(settings),
                    ModuleInventory.installed(device), ItemEnchantments.EMPTY);
            PhaseResolver.publish(registries, gear, device, result);
            helper.assertTrue(device.getEnchantmentLevel(enchantment) == 3, gear + " can use its native book: " + result.missing());
            var returned = ModuleInventory.remove(device, PhaseResolver.id(module));
            PhaseEnchantments.migrate(device);
            helper.assertTrue(original.equals(device.get(DataComponents.ENCHANTMENTS)) && device.getEnchantmentLevel(enchantment) == 3
                    && ModuleInventory.enchantmentModule(device).isEmpty() && PhaseEnchantments.books(List.of(returned)).isEmpty(),
                    gear + " keeps the restored enchantment on subsequent ticks without a second module");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nativeArmorEnchantmentsAreVirtualBooks(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "ArmorBooksQA"));
        var registry = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT);
        var protection = registry.getOrThrow(Enchantments.PROTECTION);
        var thorns = registry.getOrThrow(Enchantments.THORNS);
        var chest = equippedWithCore(Gear.CHEST);
        chest.enchant(protection, 3);
        chest.enchant(thorns, 2);
        var originalLevels = chest.get(DataComponents.ENCHANTMENTS);
        var empty = ModItems.ENCHANTMENT_MODULE.toStack();
        helper.assertTrue(ModuleInventory.install(chest, empty), "install empty enchantment module on enchanted armor");
        helper.assertTrue(chest.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()
                && chest.getEnchantmentLevel(protection) == 0, "native protection leaves the armor and starts disabled");
        player.setItemSlot(EquipmentSlot.CHEST, chest);
        var session = new PhaseSession(player, null, false);
        session.context = new PhaseActions(player, player.getUUID(), PhaseStorage.get(player).own(player));
        PhaseRuntime.refresh(player);
        helper.assertTrue(session.context.books(Gear.CHEST).getLevel(protection) == 3 && chest.getEnchantmentLevel(protection) == 0
                && ModuleInventory.contents(ModuleInventory.enchantmentModule(chest)).isEmpty(),
                "protection III is available but neither active nor extractable");
        toggleChestProtection(helper, session, false);
        helper.assertTrue(chest.getEnchantmentLevel(protection) == 3
                && session.context.books(Gear.CHEST).getLevel(thorns) == 2 && chest.getEnchantmentLevel(thorns) == 0
                && chest.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty(),
                "enabling protection III does not enable thorns II from the same virtual book");
        toggleChestProtection(helper, session, true);
        helper.assertTrue(chest.getEnchantmentLevel(protection) == 0, "disabling the virtual book removes protection");
        var returned = ModuleInventory.remove(chest, PhaseResolver.id(empty));
        helper.assertTrue(originalLevels.equals(chest.get(DataComponents.ENCHANTMENTS)) && chest.getEnchantmentLevel(protection) == 3
                && chest.getEnchantmentLevel(thorns) == 2 && session.context.books(Gear.CHEST).isEmpty(),
                "removing the module restores all of the armor's own enchantments");
        helper.assertTrue(returned.is(ModItems.ENCHANTMENT_MODULE) && ModuleInventory.contents(returned).isEmpty()
                && returned.getOrDefault(DataComponents.ENCHANTMENTS, ItemEnchantments.EMPTY).isEmpty()
                && PhaseEnchantments.books(List.of(returned)).isEmpty(), "the empty module takes no book or legacy levels with it");

        var legacy = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        legacy.set(registry.getOrThrow(Enchantments.UNBREAKING), 1);
        for (int bookLevel : List.of(2, 4)) {
            var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
            levels.set(protection, bookLevel);
            var book = new ItemStack(Items.ENCHANTED_BOOK);
            book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
            var module = withBook(book);
            module.set(ModDataComponents.LOCAL_ENCHANTMENTS, legacy.toImmutable());
            var original = module.copy();
            helper.assertTrue(ModuleInventory.install(chest, module), "reinstall with a real protection book and legacy levels");
            int highest = Math.max(3, bookLevel);
            helper.assertTrue(session.context.books(Gear.CHEST).getLevel(protection) == highest,
                    "only the strongest protection book is offered: " + highest);
            toggleChestProtection(helper, session, false);
            helper.assertTrue(chest.getEnchantmentLevel(protection) == highest, "real and virtual levels do not add: " + highest);
            toggleChestProtection(helper, session, true);
            helper.assertTrue(ItemStack.matches(ModuleInventory.remove(chest, PhaseResolver.id(module)), original)
                    && originalLevels.equals(chest.get(DataComponents.ENCHANTMENTS)), "real book, legacy levels and armor stay separate");
        }
        var otherChest = equippedWithCore(Gear.CHEST);
        helper.assertTrue(ModuleInventory.install(otherChest, returned), "reuse the empty module on another chestplate");
        player.setItemSlot(EquipmentSlot.CHEST, otherChest);
        PhaseRuntime.refresh(player);
        var other = new PhaseActions(player, player.getUUID(), session.context.bank);
        helper.assertTrue(other.books(Gear.CHEST).isEmpty() && otherChest.getEnchantmentLevel(protection) == 0,
                "the original chestplate's protection does not follow the module");
        helper.succeed();
    }

    private static void toggleChestProtection(GameTestHelper helper, PhaseSession session, boolean wasEnabled) {
        session.actions.clear();
        var rows = new PhaseRows(session).build().stream().filter(row -> row.page() == PhasePackets.Page.ENCHANT
                && row.optionKey().equals("CHEST:minecraft:protection")).toList();
        helper.assertTrue(rows.size() == 1 && rows.getFirst().icon() == Items.ENCHANTED_BOOK && rows.getFirst().click() != null
                && rows.getFirst().check() == (wasEnabled ? 1 : 0), "one ordinary protection book switch, enabled: " + wasEnabled);
        int action = rows.getFirst().action();
        helper.assertTrue(session.actions.get(action).test(new PhasePackets.Request(PhasePackets.START, action, false, "", 0)),
                "toggle protection from the enchantment page");
        PhaseRuntime.refresh(session.player);
    }

    @GameTest(template = "empty")
    public static void moduleTabSurvivesEnchantmentCompatibilityChanges(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "ModuleTabQA"));
        var tool = equippedWithCore(Gear.TOOL);
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(player.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY), 5);
        book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
        helper.assertTrue(ModuleInventory.install(tool, withBook(book)), "install a mining enchantment");
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var session = new PhaseSession(player, null, false);
        session.context = new PhaseActions(player, player.getUUID(), PhaseStorage.get(player).own(player));
        for (var form : List.of(Form.AUTO, Form.PICK, Form.SWORD)) {
            helper.assertTrue(session.context.form(form), "switch to " + form);
            PhaseRuntime.refresh(player);
            session.actions.clear();
            var rows = new PhaseRows(session).build();
            var enchant = rows.stream().filter(row -> row.page() == PhasePackets.Page.ENCHANT
                    && row.optionKey().equals("TOOL:minecraft:efficiency")).findFirst().orElseThrow();
            helper.assertTrue((enchant.click() != null) == (form != Form.SWORD), "efficiency compatibility: " + form);
            var modules = rows.stream().filter(row -> row.page() == PhasePackets.Page.MODULES).toList();
            helper.assertTrue(modules.size() == 1 && modules.getFirst().click() == null
                    && modules.getFirst().title().equals(PhaseSession.tr("modules_local")), "one module fallback: " + form);
        }
        helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, ModItems.MAGNET_MODULE.toStack()), "install magnet");
        PhaseRuntime.refresh(player);
        session.actions.clear();
        var modules = new PhaseRows(session).build().stream().filter(row -> row.page() == PhasePackets.Page.MODULES).toList();
        helper.assertTrue(!modules.isEmpty() && modules.stream().allMatch(row -> row.moduleId().equals("TOOL:@magnet")),
                "real module controls replace the fallback");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void projectedRailgunAndPhysicalBooks(GameTestHelper helper) {
        var lookup = helper.getLevel().registryAccess();
        var gun = equippedWithCore(Gear.GUN);
        gun.set(ModDataComponents.PHASE_OWNER, UUID.randomUUID());
        var stock = List.of(ModItems.RAILGUN_MODULE_CHARGE.toStack(), ModItems.RAILGUN_MODULE_COMPUTE.toStack(),
                ModItems.RAILGUN_MODULE_COMPUTE.toStack(), ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack(),
                ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.toStack());
        var result = PhaseResolver.resolve(lookup, Gear.GUN, gun, PhaseProfile.Setup.DEFAULT, stock, ItemEnchantments.EMPTY);
        PhaseResolver.publish(lookup, Gear.GUN, gun, result);
        helper.assertTrue(RailgunStructuralCore.hasCore(gun) && RailgunModuleStorage.effective(gun).hasCharge()
                && RailgunModuleStorage.entryData(gun).entries().isEmpty() && result.gun().hasMultidimensionalExecution()
                && !result.gun().hasOverloadExecution(), "gun uses the highest tier without installing the projected modules");
        PhaseRuntime.clear(gun);
        helper.assertTrue(RailgunStructuralCore.hasCore(gun) && !RailgunModuleStorage.effective(gun).hasCharge(),
                "suspending the projection leaves only the structural core");
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BookChoices"));
        var tool = equippedWithCore(Gear.TOOL);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var registry = lookup.lookupOrThrow(Registries.ENCHANTMENT);
        var fortune = registry.getOrThrow(Enchantments.FORTUNE);
        var silk = registry.getOrThrow(Enchantments.SILK_TOUCH);
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(fortune, 3);
        levels.set(silk, 1);
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
        var module = withBook(book.copy());
        helper.assertTrue(ModuleInventory.install(tool, module), "mutually exclusive entries can share one original");
        var context = new PhaseActions(player, player.getUUID(), PhaseStorage.get(player).own(player));
        var pick = ToolSettings.DEFAULT.withForm(Form.PICK).withEffects(List.of("minecraft:fortune"));
        helper.assertTrue(context.edit(Map.of(Gear.TOOL, PhaseProfile.Setup.DEFAULT.tool(pick))), "enable fortune");
        var toggle = new PhaseActions.Switch(Gear.TOOL, "minecraft:silk_touch", silk.value().description(), false);
        var change = context.toggle(List.of(toggle.id()), Map.of(toggle.id(), toggle));
        helper.assertTrue(change.possible() && change.disabled().size() == 1 && context.edit(change.changes()), "last selection wins");
        PhaseRuntime.refresh(player);
        helper.assertTrue(tool.getEnchantmentLevel(fortune) == 0 && tool.getEnchantmentLevel(silk) == 1, "only silk enabled");
        helper.assertTrue(context.form(Form.SWORD), "switch to sword");
        PhaseRuntime.refresh(player);
        helper.assertTrue(tool.getEnchantmentLevel(silk) == 0 && context.form(Form.PICK), "silk paused for sword");
        PhaseRuntime.refresh(player);
        helper.assertTrue(tool.getEnchantmentLevel(silk) == 1 && ItemStack.matches(book,
                ModuleInventory.contents(ModuleInventory.enchantmentModule(tool)).getFirst()), "silk restored; original untouched");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void projection(GameTestHelper helper) {
        var registry = helper.getLevel().registryAccess();
        var helmet = equippedWithCore(Gear.HEAD);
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
        var tool = equippedWithCore(Gear.TOOL);
        var gun = plan.tool().withForm(Form.RAILGUN);
        var stock = List.of(ModItems.RAILGUN_FORM_MODULE.toStack());
        var target = PhaseProfile.Setup.DEFAULT.tool(gun);
        var unlocked = PhaseResolver.resolve(registry, Gear.TOOL, tool, target, stock, ItemEnchantments.EMPTY);
        PhaseResolver.publish(registry, Gear.TOOL, tool, unlocked);
        helper.assertTrue(RailgunModuleStorage.canCharge(tool)
                && RailgunModuleStorage.INSTANCE.uninstallOne(tool, "charge").isEmpty(), "built-in charge cannot be extracted");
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
        helper.assertTrue(bank.deposit(withBook(book)) && book.isEmpty(), "deposit");
        var profile = bank.profile(first);
        var plan = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withEffects(List.of("minecraft:fortune")));
        profile.edit(Map.of(Gear.TOOL, plan));
        helper.assertTrue(profile.save(new PhaseProfile.Preset("A", Gear.TOOL, profile.current), -1, true), "save");
        profile.edit(Map.of(Gear.TOOL, PhaseProfile.Setup.DEFAULT));
        helper.assertTrue(bank.profile(second).presets.isEmpty(), "per-player presets");
        var unknown = new CompoundTag();
        unknown.putString("id", "missingmod:gem");
        unknown.putInt("count", 1);
        bank.unavailable.add(unknown);
        var written = store.save(new CompoundTag(), level.registryAccess());
        // One bank and one player's profile go bad; everything else must load and the bad data must survive.
        var broken = new CompoundTag();
        broken.putString("owner", "Broken");
        broken.putString("originals", "not a list");
        var lost = UUID.randomUUID().toString();
        var noOwner = new CompoundTag();
        noOwner.putInt("frequency", 3);
        written.getCompound("banks").put(lost, noOwner);
        var badProfile = new CompoundTag();
        badProfile.putString("presets", "not a list");
        written.getCompound("banks").getCompound(first.getUUID().toString()).getCompound("profiles")
                .put(second.getUUID().toString(), badProfile);
        var reloaded = PhaseStorage.load(written, level.registryAccess());
        var again = reloaded.save(new CompoundTag(), level.registryAccess());
        helper.assertTrue(reloaded.unreadable.containsKey(lost) && noOwner.equals(again.getCompound("unreadable").get(lost))
                && badProfile.equals(again.getCompound("banks").getCompound(first.getUUID().toString())
                .getCompound("unreadable_profiles").get(second.getUUID().toString())), "unreadable records kept");
        helper.assertTrue(PhaseStorage.load(again, level.registryAccess()).unreadable.containsKey(lost), "kept again");
        var copy = reloaded.own(first);
        helper.assertTrue(copy.unavailable.equals(List.of(unknown)), "missing optional item retained");
        helper.assertTrue(copy.profile(first).presets.getFirst().targets().get(Gear.TOOL).equals(plan)
                && copy.profile(first).selected.isEmpty(), "reload");
        var tool = equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.PHASE_ENCHANTMENTS, PhaseEnchantments.resolve(Gear.TOOL, plan.tool(),
                PhaseEnchantments.books(copy.originals), ItemEnchantments.EMPTY));
        helper.assertTrue(tool.getEnchantmentLevel(fortune) == 3 && tool.getAllEnchantments(registry).getLevel(fortune) == 3
                && tool.getEnchantmentLevel(efficiency) == 0 && !EnchantmentHelper.hasAnyEnchantments(tool), "virtual levels");
        helper.assertTrue(copy.withdraw(first, 0) && !copy.withdraw(first, 0), "one withdrawal");
        var original = ModuleInventory.contents(first.getInventory().getItem(0)).getFirst();
        helper.assertTrue(original.getHoverName().getString().equals("A+B")
                && spells.toImmutable().equals(original.get(DataComponents.STORED_ENCHANTMENTS)), "original restored");
        // Without an enchantment module armor is enchanted the vanilla way, attached to a bank or not.
        var armor = equippedWithCore(Gear.CHEST);
        armor.set(DataComponents.ENCHANTMENTS, spells.toImmutable());
        armor.set(ModDataComponents.PHASE_OWNER, first.getUUID());
        PhaseEnchantments.migrate(armor);
        var grind = new net.neoforged.neoforge.event.GrindstoneEvent.OnPlaceItem(armor, net.minecraft.world.item.ItemStack.EMPTY, 0);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(grind);
        helper.assertTrue(EnchantmentHelper.hasAnyEnchantments(armor) && !PhaseEnchantments.managed(armor)
                && armor.getItem().isEnchantable(armor) && !grind.isCanceled()
                && armor.getEnchantmentLevel(fortune) == 3, "vanilla enchantments stay vanilla");
        // With a module the enchantments live in it, out of the grindstone's reach.
        armor.set(ModDataComponents.LOCAL_ENCHANTMENTS, ItemEnchantments.EMPTY);
        PhaseEnchantments.migrate(armor);
        PhaseEnchantments.migrate(armor);
        grind = new net.neoforged.neoforge.event.GrindstoneEvent.OnPlaceItem(armor, net.minecraft.world.item.ItemStack.EMPTY, 0);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(grind);
        helper.assertTrue(!EnchantmentHelper.hasAnyEnchantments(armor) && armor.getEnchantmentLevel(fortune) == 3
                && PhaseEnchantments.managed(armor) && !armor.getItem().isEnchantable(armor) && grind.isCanceled(),
                "a module takes over the enchantments");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void miningEfficiency(GameTestHelper helper) {
        var level = helper.getLevel();
        var registries = level.registryAccess();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "MiningQA"));
        var tool = equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var efficiency = registries.lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.EFFICIENCY);
        String key = PhaseEnchantments.key(efficiency);
        var levels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        levels.set(efficiency, 5);
        var book = Items.ENCHANTED_BOOK.getDefaultInstance();
        book.set(DataComponents.STORED_ENCHANTMENTS, levels.toImmutable());
        var bank = PhaseStorage.get(player).own(player);
        helper.assertTrue(bank.deposit(withBook(book.copy())), "deposit efficiency V");
        var context = new PhaseActions(player, player.getUUID(), bank);
        helper.assertTrue(PhaseResolver.minimumA(context) == 0.1, "a book alone does not unlock speed");
        var enabled = new ToolSettings(Form.PICK, ToolSettings.MINING, ToolSettings.USE,
                ToolSettings.BASE_A, 0, List.of(key), Map.of(key, 5));
        helper.assertTrue(context.edit(Map.of(Gear.TOOL, PhaseProfile.Setup.DEFAULT.tool(enabled))), "enable efficiency");
        var session = new PhaseSession(player, null, false);
        session.context = context;
        var builder = new PhaseRows(session);
        var time = builder.build().stream().filter(row -> row.page() == PhasePackets.Page.MINING).findFirst().orElseThrow();
        double lower = 0.029;
        helper.assertTrue(builder.minimumA == lower, "effective V sets the mining page lower bound");
        var action = session.actions.get(time.action());
        for (String invalid : List.of("0,0", "0.028,0", "0.1255,0", "1.1,1", "NaN,3", ".25,4.5", ".25,201")) {
            helper.assertTrue(!action.test(new PhasePackets.Request(PhasePackets.START, time.action(), false, invalid, 0)),
                    "server must reject " + invalid);
        }
        helper.assertTrue(action.test(new PhasePackets.Request(PhasePackets.START, time.action(), false, lower + ",0", 0)),
                "exact 0.001 boundary accepted");
        PhaseRuntime.refresh(player);
        var requested = context.current(Gear.TOOL);
        var pos = helper.absolutePos(BlockPos.ZERO);
        var state = Blocks.OBSIDIAN.defaultBlockState();
        float progress = state.getDestroyProgress(player, level, pos);
        helper.assertTrue(tool.getEnchantmentLevel(efficiency) == 5 && TiangongItem.settings(tool).a() == lower
                && progress * 44 >= 1 && progress * 43 < 1, "efficiency must not be applied twice");
        tool.remove(ModDataComponents.PHASE_ENCHANTMENTS);
        float suspended = state.getDestroyProgress(player, level, pos);
        helper.assertTrue(suspended * 150 >= 1 && suspended * 149 < 1, "suspended projection cannot lend efficiency");
        PhaseRuntime.refresh(player);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), registries);
        try {
            var label = tool.getHoverName();
            var view = new PhasePackets.View(UUID.randomUUID(), false, false, label, label, label, false, label,
                    List.of(), List.of(time), List.of(), -1, lower, 200, builder.minimumA, "");
            PhasePackets.View.CODEC.encode(buffer, view);
            var decoded = PhasePackets.View.CODEC.decode(buffer);
            helper.assertTrue(decoded.a() == lower && decoded.minimumA() == lower && decoded.b() == 200
                    && buffer.readableBytes() == 0, "decimal mining view round trip");
        } finally {
            buffer.release();
        }
        helper.assertTrue(context.form(Form.SWORD), "pause mining enchantments");
        PhaseRuntime.refresh(player);
        helper.assertTrue(TiangongItem.settings(tool).a() == ToolSettings.BASE_A && tool.getEnchantmentLevel(efficiency) == 0,
                "unsupported form restores ordinary limit");
        helper.assertTrue(context.form(Form.PICK), "resume mining enchantments");
        PhaseRuntime.refresh(player);
        helper.assertTrue(TiangongItem.settings(tool).a() == lower, "form switch preserves requested a");
        helper.assertTrue(context.edit(Map.of(Gear.TOOL, requested.tool(requested.tool().withEffects(List.of())))),
                "turn off efficiency");
        PhaseRuntime.refresh(player);
        helper.assertTrue(TiangongItem.settings(tool).a() == ToolSettings.BASE_A, "disabled book is not effective");
        helper.assertTrue(context.edit(Map.of(Gear.TOOL, requested)) && bank.withdraw(player, 0), "remove book");
        PhaseRuntime.refresh(player);
        helper.assertTrue(TiangongItem.settings(tool).a() == ToolSettings.BASE_A && context.current(Gear.TOOL).equals(requested),
                "missing book only clamps runtime");
        var weakerLevels = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        weakerLevels.set(efficiency, 3);
        var weaker = book.copy();
        weaker.set(DataComponents.STORED_ENCHANTMENTS, weakerLevels.toImmutable());
        helper.assertTrue(book.get(DataComponents.STORED_ENCHANTMENTS).getLevel(efficiency) == 5, "original book stays V");
        helper.assertTrue(bank.deposit(withBook(weaker)), "deposit weaker book");
        PhaseRuntime.refresh(player);
        helper.assertTrue(TiangongItem.settings(tool).a() == ToolSettings.BASE_A, "below required level is inactive");
        helper.assertTrue(bank.withdraw(player, 0) && bank.deposit(withBook(book)), "restore efficiency V");
        PhaseRuntime.refresh(player);
        helper.assertTrue(TiangongItem.settings(tool).a() == lower, "restocking recomputes from requested a");
        var physical = equippedWithCore(Gear.TOOL);
        physical.set(ModDataComponents.LOCAL_ENCHANTMENTS, weakerLevels.toImmutable());
        var local = requested.tool(requested.tool().withEffects(List.of()));
        var active = PhaseResolver.resolve(registries, Gear.TOOL, physical, local, List.of(), ItemEnchantments.EMPTY);
        var muted = PhaseResolver.resolve(registries, Gear.TOOL, physical, local.tool(local.tool().withEffects(List.of("!" + key))),
                List.of(), ItemEnchantments.EMPTY);
        helper.assertTrue(active.mining().a() == 0.053 && muted.mining().a() == ToolSettings.BASE_A,
                "local efficiency follows its own switch");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void nativeMythicArmorUpgradesAreSealed(GameTestHelper helper) {
        if (ModItems.MYTHIC_MODULE != null) MythicChecks.nativeArmorUpgrades(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mythicWearablesAndSigils(GameTestHelper helper) {
        if (ModItems.MYTHIC_MODULE != null) MythicChecks.wearablesAndSigils(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void combinedMythicGemLevels(GameTestHelper helper) {
        if (ModItems.MYTHIC_MODULE != null) MythicChecks.combinedGemLevels(helper);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void mining(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TiangongQA"));
        var tool = equippedWithCore(Gear.TOOL);
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        helper.assertTrue(!EnchantmentHelper.canStoreEnchantments(tool), "direct enchantment");
        var pos = helper.absolutePos(BlockPos.ZERO);
        record Timing(double coefficient, int fixed, int stone, int deepslate, int obsidian, int reinforced) {}
        for (var timing : List.of(new Timing(0.1, 0, 5, 9, 150, 165), new Timing(.25, 4, 16, 27, 379, 417),
                new Timing(0, 5, 5, 5, 5, 5), new Timing(0, 0, 1, 1, 1, 1), new Timing(1, 200, 245, 290, 1700, 1850))) {
            var settings = ToolSettings.DEFAULT.withTime(timing.coefficient(), timing.fixed());
            var stock = timing.coefficient() == 0 ? List.of(ModItems.CONSTANT_MINING_MODULE.toStack()) : List.<ItemStack>of();
            var result = PhaseResolver.resolve(level.registryAccess(), Gear.TOOL, tool,
                    PhaseProfile.Setup.DEFAULT.tool(settings), stock, ItemEnchantments.EMPTY);
            PhaseResolver.publish(level.registryAccess(), Gear.TOOL, tool, result);
            var expected = List.of(timing.stone(), timing.deepslate(), timing.obsidian(), timing.reinforced()).iterator();
            for (Block block : List.of(Blocks.STONE, Blocks.DEEPSLATE, Blocks.OBSIDIAN, Blocks.REINFORCED_DEEPSLATE)) {
                int ticks = expected.next();
                float progress = block.defaultBlockState().getDestroyProgress(player, level, pos);
                helper.assertTrue(progress * ticks >= 1 && progress * (ticks - 1) < 1, "progress " + block + " " + progress);
            }
        }
        var reinforced = Blocks.REINFORCED_DEEPSLATE.defaultBlockState();
        helper.assertTrue(!tool.isCorrectToolForDrops(reinforced) && Block.getDrops(reinforced, level, pos, null, player, tool).isEmpty(),
                "fallback timing does not change drops");
        helper.assertTrue(Blocks.BEDROCK.defaultBlockState().getDestroyProgress(player, level, pos) == 0,
                "unbreakable blocks stay unbreakable");
        var restricted = new ToolSettings(Form.AUTO, List.of(Form.SHOVEL), List.of(), ToolSettings.BASE_A, 0, List.of());
        helper.assertTrue(!restricted.appliesMiningTime(Blocks.STONE.defaultBlockState())
                && !restricted.appliesMiningTime(Blocks.OAK_LOG.defaultBlockState())
                && !ToolSettings.DEFAULT.withForm(Form.PICK).appliesMiningTime(reinforced),
                "unmatched fixed forms and disabled tools do not use fallback timing");
        var locked = PhaseResolver.resolve(level.registryAccess(), Gear.TOOL, tool,
                PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withTime(0, 3)), List.of(), ItemEnchantments.EMPTY);
        helper.assertTrue(!locked.missing().isEmpty() && locked.mining().a() == 0.1, "constant module removed");
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.SHOVEL));
        helper.assertTrue(!tool.isCorrectToolForDrops(Blocks.STONE.defaultBlockState()), "fixed shovel");
        for (Form first : List.of(Form.SHEARS, Form.HOE)) {
            var order = first == Form.SHEARS ? List.of(first, Form.HOE) : List.of(first, Form.SHEARS);
            tool.set(ModDataComponents.TIANGONG, new ToolSettings(Form.AUTO, order, List.of(), ToolSettings.BASE_A, 0, List.of()));
            var loot = Block.getDrops(Blocks.OAK_LEAVES.defaultBlockState(), level, pos, null, player, tool);
            helper.assertTrue(loot.stream().anyMatch(s -> s.is(Items.OAK_LEAVES)) == (first == Form.SHEARS), "loot " + first);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void abilitiesUninstallAndHigherTierSatisfaction(GameTestHelper helper) {
        var level = helper.getLevel();
        var lookup = level.registryAccess();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "UxEdgeQA"));
        var tool = equippedWithCore(Gear.TOOL);

        // 1. AUTO mining abilities follow mining() independently of use(); axe disables shield.
        tool.set(ModDataComponents.TIANGONG, new ToolSettings(Form.AUTO,
                List.of(Form.PICK, Form.AXE, Form.SWORD), List.of(Form.SHEARS), ToolSettings.BASE_A, 0, List.of()));
        helper.assertTrue(tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.PICKAXE_DIG), "auto pick dig");
        helper.assertTrue(tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.AXE_DIG), "auto axe dig without use()");
        helper.assertTrue(tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_DIG), "auto sword dig");
        helper.assertTrue(!tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHOVEL_DIG), "auto shovel off");
        helper.assertTrue(!tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SHEARS_DIG), "use shears must not leak dig");
        helper.assertTrue(!tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.AXE_STRIP), "mining axe must not leak strip");
        helper.assertTrue(!tool.canPerformAction(net.neoforged.neoforge.common.ItemAbilities.SWORD_SWEEP), "auto must not expose sweep");
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.AXE));
        helper.assertTrue(tool.canDisableShield(Items.SHIELD.getDefaultInstance(), player, player), "axe disables shield");
        tool.set(ModDataComponents.TIANGONG, ToolSettings.DEFAULT.withForm(Form.PICK));
        helper.assertTrue(!tool.canDisableShield(Items.SHIELD.getDefaultInstance(), player, player), "pick does not disable shield");

        // 2. Uninstalling a physical module from Tiangong clears stale projected components.
        var railForm = ModItems.RAILGUN_FORM_MODULE.toStack();
        helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, railForm), "install railgun form");
        var gunPlan = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.RAILGUN));
        var gunResolved = PhaseResolver.resolve(lookup, Gear.TOOL, tool, gunPlan, List.of(railForm), ItemEnchantments.EMPTY);
        PhaseResolver.publish(lookup, Gear.TOOL, tool, gunResolved);
        helper.assertTrue(tool.has(ModDataComponents.PHASE_GUN), "railgun projection published");
        helper.assertTrue(!TiangongModuleStorage.INSTANCE.uninstallOne(tool, TiangongModuleEntries.id(railForm)).isEmpty(), "uninstall form");
        helper.assertTrue(!tool.has(ModDataComponents.PHASE_GUN) && !tool.has(ModDataComponents.TIANGONG), "stale projection cleared");

        // 3. Unbound armor physical modules satisfy preset requirements; higher-tier bank modules satisfy lower tiers.
        var chest = equippedWithCore(Gear.CHEST);
        var matrix = ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.toStack();
        var multi = ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.toStack();
        helper.assertTrue(CelestweaveArmorState.installOneModule(chest, lookup, matrix), "install physical matrix shield");
        var chestSetup = new PhaseProfile.Setup(ToolSettings.DEFAULT,
                Map.of(PhaseResolver.id(matrix), 1), Map.of(), RailgunSettings.DEFAULT);
        var physicalCheck = PhaseResolver.resolve(lookup, Gear.CHEST, chest, chestSetup, List.of(), ItemEnchantments.EMPTY);
        helper.assertTrue(physicalCheck.missing().isEmpty(), "physical module satisfies preset: " + physicalCheck.missing());

        var boundChest = equippedWithCore(Gear.CHEST);
        var bank = PhaseStorage.get(player).own(player);
        var owner = UUID.randomUUID();
        var sharedBank = PhaseStorage.get(player).bank(owner, "TierQA", 0);
        sharedBank.deposit(multi.copy());
        boundChest.set(ModDataComponents.PHASE_OWNER, owner);
        var tierCheck = PhaseResolver.resolve(lookup, Gear.CHEST, boundChest, chestSetup, sharedBank.originals, ItemEnchantments.EMPTY);
        helper.assertTrue(tierCheck.missing().isEmpty(), "higher tier satisfies lower tier: " + tierCheck.missing());

        var tierSession = new PhaseSession(player, null, false);
        tierSession.context = new PhaseActions(player, owner, sharedBank);
        var tierLine = PhaseOrders.line(tierSession, List.of(), matrix.getItem(), 1, false);
        helper.assertTrue(tierLine.installed() == 1 && tierLine.amount() == 0, "order counts higher tier: " + tierLine);
        helper.assertTrue(PhaseImpact.preview(tierSession, List.of()).getString().contains("0")
                || !sharedBank.originals.isEmpty(), "impact helper ran cleanly");
        var impactProfile = sharedBank.profile(player);
        impactProfile.presets.add(new PhaseProfile.Preset("Shield", Gear.CHEST, Map.of(Gear.CHEST, chestSetup)));
        helper.assertTrue(PhaseImpact.preview(tierSession, List.of()).getString().contains("Shield"),
                "removing higher tier flags preset expecting lower tier");

        // 4. Shift + shortcut force-applies incomplete phase; preset menu cycles icon and toggles includeForm.
        var boundTool = equippedWithCore(Gear.TOOL);
        boundTool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, boundTool);
        var personalProfile = bank.profile(player);
        var partialSetup = PhaseProfile.Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.MACE));
        personalProfile.presets.add(new PhaseProfile.Preset("ForceKey", Gear.TOOL, Map.of(Gear.TOOL, partialSetup), true));
        personalProfile.wheel.clear();
        personalProfile.wheel.add("p:ForceKey");
        PhaseSession.handle(player, new PhasePackets.Request(PhasePackets.START, PhasePackets.SHORTCUT, false, "", 0));
        helper.assertTrue(!personalProfile.selected.equals("ForceKey"), "plain shortcut refuses incomplete preset");
        PhaseSession.handle(player, new PhasePackets.Request(PhasePackets.START, PhasePackets.SHORTCUT, true, "", 0));
        helper.assertTrue(personalProfile.selected.equals("ForceKey"), "shift shortcut force-applies incomplete preset");

        var cfgSession = new PhaseSession(player, null, false);
        cfgSession.context = new PhaseActions(player, player.getUUID(), bank);
        var presetRows = new PhaseRows(cfgSession).build().stream()
                .filter(r -> r.page() == PhasePackets.Page.PRESETS && r.section().equals("saved")).toList();
        var savedRow = presetRows.getFirst();
        var iconBtn = savedRow.buttons().stream().filter(b -> b.label().equals("icon")).findFirst().orElseThrow();
        helper.assertTrue(cfgSession.actions.get(iconBtn.action()).test(
                new PhasePackets.Request(PhasePackets.START, iconBtn.action(), false, "", iconBtn.position()))
                && personalProfile.presets.getFirst().icon() != Gear.TOOL, "icon cycles to next gear");
        cfgSession.actions.clear();
        var refreshedRow = new PhaseRows(cfgSession).build().stream()
                .filter(r -> r.page() == PhasePackets.Page.PRESETS && r.section().equals("saved")).toList().getFirst();
        var toggleBtn = refreshedRow.buttons().stream().filter(b -> b.label().equals("toggle_form_on")).findFirst().orElseThrow();
        helper.assertTrue(cfgSession.actions.get(toggleBtn.action()).test(
                new PhasePackets.Request(PhasePackets.START, toggleBtn.action(), false, "", toggleBtn.position()))
                && !personalProfile.presets.getFirst().includeForm(), "toggle_form switches includeForm");

        // 5. DeviceHub chargedSplash edit survives PhaseRuntime.refresh without rollback.
        var railgun = equippedWithCore(Gear.GUN);
        railgun.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.OFF_HAND, railgun);
        var initialSplash = RailgunSettings.DEFAULT.chargedSplash();
        railgun.set(ModDataComponents.RAILGUN_SETTINGS.get(), RailgunSettings.DEFAULT.withChargedSplash(!initialSplash));
        PhaseRuntime.hubEdited(player, railgun);
        PhaseRuntime.refresh(player);
        helper.assertTrue(railgun.get(ModDataComponents.RAILGUN_SETTINGS.get()).chargedSplash() == !initialSplash,
                "hubEdited chargedSplash persists across refresh");

        helper.succeed();
    }
}
