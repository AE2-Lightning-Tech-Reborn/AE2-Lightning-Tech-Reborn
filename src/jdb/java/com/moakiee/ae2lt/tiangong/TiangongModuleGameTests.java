package com.moakiee.ae2lt.tiangong;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.mojang.authlib.GameProfile;

import com.moakiee.ae2lt.blockentity.OverloadDeviceWorkbenchBlockEntity;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.module.EquipmentTuningSubmodule;
import com.moakiee.ae2lt.celestweave.module.MovementSpeedOption;
import com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector.ActiveCapability;
import com.moakiee.ae2lt.celestweave.service.ArmorMovementAssistService;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunModuleType;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class TiangongModuleGameTests {
    @GameTest(template = "empty")
    public static void sharedModulesSurviveFormsAndWorkbenchRemoval(GameTestHelper helper) {
        var level = helper.getLevel();
        var lookup = level.registryAccess();
        var pos = new BlockPos(2, 2, 2);
        helper.setBlock(pos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(pos));
        var compute = ModItems.RAILGUN_MODULE_COMPUTE.toStack();
        var acceleration = ModItems.RAILGUN_MODULE_ACCELERATION.toStack();
        var execution = ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack();
        var multi = ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.toStack();
        var magnet = ModItems.MAGNET_MODULE.toStack();
        compute.set(DataComponents.CUSTOM_NAME, Component.literal("Compute QA"));
        station.getDeviceInventory().setItemDirect(0, ModItems.TIANGONG.toStack());
        helper.assertTrue(!station.canInstallOneModule(lookup, compute), "the structural core is still required");
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.TIANGONG_MODULES, new TiangongModuleEntries(List.of(magnet)));
        station.getDeviceInventory().setItemDirect(0, tool);
        helper.assertTrue(!station.canInstallOneModule(lookup, magnet)
                && TiangongModuleStorage.effective(tool).getCount(RailgunModuleType.MAGNET) == 1, "legacy magnet");
        for (var module : List.of(compute, acceleration, ModItems.RAILGUN_MODULE_RANGE.toStack())) {
            helper.assertTrue(station.moduleMaxInstallAmount(module) == 2 && station.installOneModule(lookup, module)
                    && station.installOneModule(lookup, module) && !station.installOneModule(lookup, module), "two per type");
        }
        helper.assertTrue(station.installOneModule(lookup, execution) && !station.installOneModule(lookup, multi)
                && !station.installOneModule(lookup, execution), "one shared execution slot");
        helper.assertTrue(station.getModuleList(lookup).size() == 5 && station.coreLocked(lookup)
                && !station.canInstallOneModule(lookup, ModItems.PHASE_MODULE.toStack()), "one row per physical type");
        for (var module : List.of(ModItems.RAILGUN_MODULE_CHARGE, ModItems.RAILGUN_MODULE_EHV_BEAM)) {
            helper.assertTrue(!station.canInstallOneModule(lookup, module.toStack()), "gun-only modules stay gun-only");
        }
        var restored = ItemStack.parse(lookup, tool.save(lookup)).orElseThrow();
        station.getDeviceInventory().setItemDirect(0, restored);
        var physical = TiangongModuleStorage.effective(restored);
        helper.assertTrue(physical.computeCount() == 2 && physical.accelerationCount() == 2 && physical.hasOverloadExecution()
                && !physical.hasCharge(), "physical inventory works before the first refresh without the gun form");
        helper.assertTrue(station.installOneModule(lookup, ModItems.RAILGUN_FORM_MODULE.toStack()), "unlock gun form");
        helper.assertTrue(station.installOneModule(lookup, ModItems.MODULE_COMPENSATION.toStack()), "tool compensation");
        for (var form : List.of(Form.SWORD, Form.RAILGUN, Form.PICK)) {
            var target = new Setup(ToolSettings.DEFAULT.withForm(form), Map.of(
                    PhaseResolver.id(ModItems.MODULE_COMPENSATION.toStack()), 1,
                    PhaseResolver.id(ModItems.RAILGUN_MODULE_RANGE.toStack()), 2), Map.of(), Setup.DEFAULT.gun());
            var result = PhaseResolver.resolve(lookup, Gear.TOOL, restored, target, ModuleInventory.installed(restored),
                    ItemEnchantments.EMPTY);
            PhaseResolver.publish(lookup, Gear.TOOL, restored, result);
            var active = TiangongModuleStorage.effective(restored);
            helper.assertTrue(Form.of(restored) == form && active.computeCount() == 2 && active.accelerationCount() == 2
                    && active.hasOverloadExecution() && RailgunModuleStorage.entryData(restored).entries().isEmpty(),
                    "one inventory across forms: " + form);
            boolean gun = form == Form.RAILGUN;
            helper.assertTrue(result.missing().isEmpty() && RailgunModuleStorage.canCharge(restored) == gun
                    && !active.hasCharge() && active.getCount(RailgunModuleType.COMPENSATION) == (gun ? 1 : 0)
                    && active.getCount(RailgunModuleType.RANGE) == (gun ? 2 : 0), "only active in gun form " + form);
        }
        helper.assertTrue(ItemStack.matches(station.uninstallOneModule(lookup, station.moduleTypeId(compute)), compute)
                && TiangongModuleStorage.effective(restored).computeCount() == 1
                && station.installOneModule(lookup, compute) && TiangongModuleStorage.effective(restored).computeCount() == 2,
                "single removal and reinstall update effective counts immediately");
        helper.assertTrue(ItemStack.matches(station.uninstallAllOfModule(lookup, station.moduleTypeId(compute)),
                compute.copyWithCount(2)), "bulk removal preserves count and components");
        helper.assertTrue(station.uninstallOneModule(lookup, station.moduleTypeId(execution)).is(execution.getItem())
                && station.installOneModule(lookup, multi) && !station.canInstallOneModule(lookup, execution), "reverse exclusion");
        for (var entry : station.getModuleList(lookup)) {
            helper.assertTrue(ItemStack.matches(entry, station.uninstallAllOfModule(lookup, station.moduleTypeId(entry))),
                    "dismantle only owned modules");
        }
        helper.assertTrue(!station.coreLocked(lookup) && station.canInstallOneModule(lookup, ModItems.PHASE_MODULE.toStack()),
                "no hidden second inventory");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void tuningProjectsPerGearWithoutMovingOriginals(GameTestHelper helper) {
        var level = helper.getLevel();
        var lookup = level.registryAccess();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "SharedTuning"));
        var bank = PhaseStorage.get(player).own(player);
        var context = new PhaseActions(player, player.getUUID(), bank);
        var speed = ModItems.RAILGUN_MODULE_ACCELERATION.toStack();
        var key = PhaseResolver.id(speed);
        var targets = new java.util.EnumMap<Gear, Setup>(Gear.class);
        for (var gear : Gear.values()) {
            int cap = gear == Gear.HEAD ? 0 : gear.armor() ? 1 : 2;
            helper.assertTrue(!PhaseProjection.validRequirements(gear, Map.of(key, cap + 1)), "reject excess " + gear);
            if (cap > 0) targets.put(gear, new Setup(ToolSettings.DEFAULT, Map.of(key, cap), Map.of(), Setup.DEFAULT.gun()));
        }
        var preset = new PhaseProfile.Preset("Speed", Gear.TOOL, targets);
        var demand = PhaseOrders.demand(context, List.of(preset, preset));
        helper.assertTrue(demand.items().get(speed.getItem()) == 2, "max across gear and presets");
        for (int count : List.of(2, 1, 2)) {
            if (count == 1) bank.originals.getFirst().shrink(1);
            else while (bank.allowance(speed) > 0) helper.assertTrue(bank.deposit(speed.copy()), "deposit");
            for (var gear : Gear.values()) {
                var device = TiangongGameTests.equippedWithCore(gear);
                var result = PhaseResolver.resolve(lookup, gear, device, targets.getOrDefault(gear, Setup.DEFAULT),
                        bank.originals, ItemEnchantments.EMPTY);
                int actual = gear.armor() ? result.armor().modules().size() : result.gun().accelerationCount();
                helper.assertTrue(actual == (gear == Gear.HEAD ? 0 : gear.armor() ? 1 : count), "count " + gear);
                helper.assertTrue(result.missing().isEmpty() == (gear.armor() || count == 2), "shortfall " + gear);
                PhaseResolver.publish(lookup, gear, device, result);
                var saved = PhaseResolver.snapshot(lookup, gear, device, Setup.DEFAULT);
                helper.assertTrue(saved.modules().getOrDefault(key, 0) == actual, "saved " + gear);
                PhaseRuntime.clear(device);
            }
            helper.assertTrue(bank.originals.getFirst().getCount() == count, "preserve originals");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void resavingFallbackKeepsDeclaredTiers(GameTestHelper helper) {
        checkTierFallback(helper, Gear.CHEST, EquipmentSlot.CHEST,
                ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.toStack(), ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.toStack());
        checkTierFallback(helper, Gear.CHEST, EquipmentSlot.CHEST,
                ModItems.ENERGY_MODULE_T3.toStack(), ModItems.ENERGY_MODULE_T1.toStack());
        checkTierFallback(helper, Gear.LEGS, EquipmentSlot.LEGS,
                ModItems.CELESTWEAVE_SUBMODULE_PHASE_FLIGHT.toStack(), ModItems.CELESTWEAVE_SUBMODULE_FLIGHT.toStack());
        checkTierFallback(helper, Gear.GUN, EquipmentSlot.MAINHAND,
                ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.toStack(), ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack());
        helper.succeed();
    }

    private static void checkTierFallback(GameTestHelper helper, Gear gear, EquipmentSlot slot, ItemStack high, ItemStack low) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "TierFallback"));
        var bank = PhaseStorage.get(player).own(player);
        var device = TiangongGameTests.equippedWithCore(gear);
        device.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemSlot(slot, device);
        var actions = new PhaseActions(player, player.getUUID(), bank);
        var lookup = player.registryAccess();
        var key = PhaseResolver.id(high);
        helper.assertTrue(!PhaseProjection.validRequirements(gear, Map.of(key, 1, PhaseResolver.id(low), 1)),
                "reject conflicting tiers " + key);
        helper.assertTrue(bank.deposit(high.copy()) && bank.deposit(low.copy()), "stock both tiers " + key);
        PhaseRuntime.refresh(player);
        var target = PhaseResolver.snapshot(lookup, gear, device, Setup.DEFAULT);
        var preset = new PhaseProfile.Preset("Tier", gear, Map.of(gear, target));
        helper.assertTrue(target.modules().equals(Map.of(key, 1)) && actions.profile.save(preset, -1, false)
                && actions.apply(preset, false), "save highest tier " + key);
        helper.assertTrue(bank.withdraw(player, 0), "withdraw " + key);
        PhaseRuntime.refresh(player);
        var fallback = PhaseResolver.snapshot(lookup, gear, device, Setup.DEFAULT);
        helper.assertTrue(fallback.modules().equals(Map.of(PhaseResolver.id(low), 1)) && !actions.preview(preset).valid(),
                "lower tier is active but does not satisfy " + key);
        var saved = PhaseResolver.snapshot(lookup, gear, device, actions.current(gear));
        var overwrite = new PhaseProfile.Preset(preset.name(), gear, Map.of(gear, saved));
        helper.assertTrue(saved.modules().equals(target.modules()) && actions.profile.save(overwrite, 0, true)
                && actions.apply(overwrite, true), "keep original requirement during fallback " + key);
        helper.assertTrue(bank.deposit(high.copy()) && actions.apply(actions.profile.presets.getFirst(), false),
                "apply after restoring " + key);
        PhaseRuntime.refresh(player);
        helper.assertTrue(PhaseResolver.snapshot(lookup, gear, device, fallback).modules().equals(fallback.modules()),
                "a higher tier must not raise the declared minimum " + key);
    }

    @GameTest(template = "empty")
    public static void lifeSupportPresetsValidateDormantSwitches(GameTestHelper helper) {
        var valid = PhaseRows.withOption(Setup.DEFAULT, "water_breathing/oxygen", "0b");
        var bad = PhaseRows.withOption(valid, "water_breathing/temperature", "2b");
        helper.assertTrue(PhaseProjection.validSetup(Gear.HEAD, valid), "valid oxygen setting");
        helper.assertTrue(!PhaseProjection.validSetup(Gear.HEAD, bad), "invalid temperature setting");
        helper.assertTrue(!PhaseProjection.validSetup(Gear.CHEST, valid), "oxygen on the wrong piece");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void lifeSupportPresetSurvivesImportAndResave(GameTestHelper helper) {
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "LifePreset"));
        var bank = PhaseStorage.get(player).own(player);
        var helmet = TiangongGameTests.equippedWithCore(Gear.HEAD);
        helmet.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        var life = ModItems.CELESTWEAVE_SUBMODULE_WATER_BREATHING.toStack();
        var options = Map.of("water_breathing/oxygen", "0b", "water_breathing/temperature", "1b", "water_breathing/food", "0b");
        var target = new Setup(ToolSettings.DEFAULT, Map.of(PhaseResolver.id(life), 1), options, Setup.DEFAULT.gun());
        var preset = new PhaseProfile.Preset("Life", Gear.HEAD, Map.of(Gear.HEAD, target));
        var session = new PhaseSession(player, null, false);
        var actions = new PhaseActions(player, player.getUUID(), bank);
        var text = new PhaseExchange(List.of(preset), Map.of(), List.of()).encode();
        helper.assertTrue(PhaseExchange.preview(session, text) && session.preview.merge(actions.profile), "import helmet preset");
        helper.assertTrue(bank.deposit(life) && actions.apply(actions.profile.presets.getFirst(), false), "apply without forcing");
        PhaseRuntime.refresh(player);
        var saved = PhaseResolver.snapshot(player.registryAccess(), Gear.HEAD, helmet, actions.current(Gear.HEAD));
        helper.assertTrue(saved.options().entrySet().containsAll(options.entrySet()) && PhaseProjection.validSetup(Gear.HEAD, saved),
                "retain life support settings across import, application and resave");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void independentSpeedAndDistanceOptions(GameTestHelper helper) {
        var lookup = helper.getLevel().registryAccess();
        var speed = ModItems.RAILGUN_MODULE_ACCELERATION.toStack();
        var distance = ModItems.RAILGUN_MODULE_RANGE.toStack();
        for (var gear : List.of(Gear.CHEST, Gear.LEGS, Gear.FEET)) {
            var armor = TiangongGameTests.equippedWithCore(gear);
            for (var module : List.of(speed, distance)) {
                helper.assertTrue(CelestweaveArmorState.installOneModule(armor, lookup, module)
                        && !CelestweaveArmorState.installOneModule(armor, lookup, module), "one per piece");
            }
            var functions = CelestweaveArmorState.collectSubmodules(armor, lookup);
            var value = gear == Gear.LEGS ? MovementSpeedOption.HALF : MovementSpeedOption.FOUR;
            var option = functions.getFirst().getConfigs(armor).getFirst().key();
            helper.assertTrue(functions.size() == 2 && functions.getFirst().setConfig(armor, option, value.toTag())
                    && !functions.getFirst().setConfig(armor, option, net.minecraft.nbt.StringTag.valueOf("bad")), "valid tiers only");
            var plan = PhaseResolver.snapshot(lookup, gear, armor, Setup.DEFAULT);
            helper.assertTrue(PhaseProjection.validSetup(gear, plan), "valid setup " + gear);
            helper.assertTrue(!PhaseProjection.validSetup(gear == Gear.LEGS ? Gear.FEET : Gear.LEGS, plan),
                    "rejected settings for a different piece");
            helper.assertTrue(!PhaseProjection.validSetup(gear,
                    PhaseRows.withOption(plan, "acceleration/" + option, "bad")), "rejected invalid tier");
            var restored = TiangongGameTests.equippedWithCore(gear);
            var projection = PhaseResolver.resolve(lookup, gear, restored, plan, List.of(speed, distance), ItemEnchantments.EMPTY);
            PhaseResolver.publish(lookup, gear, restored, projection);
            var copy = ItemStack.parse(lookup, restored.save(lookup)).orElseThrow();
            helper.assertTrue(projection.missing().isEmpty() && functions.getFirst().getConfigs(copy).getFirst().value()
                    .equals(value.toTag()), "round trip " + gear);
            helper.assertTrue(functions.getLast().id().equals(switch (gear) {
                case CHEST -> "reach_extension";
                case FEET -> "dash";
                default -> "range";
            }), "distance function " + gear);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void twoPresetsSurviveStorageReloadAndRelease(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TunePresets"));
        var storage = PhaseStorage.get(player);
        var bank = storage.own(player);
        var speed = ModItems.RAILGUN_MODULE_ACCELERATION.toStack();
        helper.assertTrue(bank.deposit(speed.copy()) && bank.deposit(speed.copy()), "two shared originals");
        var legs = TiangongGameTests.equippedWithCore(Gear.LEGS);
        var feet = TiangongGameTests.equippedWithCore(Gear.FEET);
        legs.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        feet.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemSlot(EquipmentSlot.LEGS, legs);
        player.setItemSlot(EquipmentSlot.FEET, feet);
        var profile = bank.profile(player);
        var plan = new Setup(ToolSettings.DEFAULT, Map.of(PhaseResolver.id(speed), 1), Map.of(), Setup.DEFAULT.gun());
        for (boolean fast : List.of(true, false)) {
            var walk = fast ? MovementSpeedOption.FOUR : MovementSpeedOption.HALF;
            var swim = fast ? MovementSpeedOption.HALF : MovementSpeedOption.TWO;
            var targets = Map.of(
                    Gear.LEGS, PhaseRows.withOption(plan, "acceleration/walk_speed_multiplier", walk.toTag().toString()),
                    Gear.FEET, PhaseRows.withOption(plan, "acceleration/swim_speed", swim.toTag().toString()));
            helper.assertTrue(profile.save(new PhaseProfile.Preset(fast ? "Land" : "Sea", Gear.LEGS, targets), -1, false),
                    "save preset");
        }
        var lookup = player.registryAccess();
        var restored = PhaseStorage.load(storage.save(new CompoundTag(), lookup), lookup).own(player);
        var actions = new PhaseActions(player, player.getUUID(), bank);
        var tuning = EquipmentTuningSubmodule.SPEED;
        for (int i : List.of(0, 1, 0)) {
            var saved = restored.profile(player).presets.get(i);
            helper.assertTrue(actions.apply(saved, false), "apply " + saved.name());
            PhaseRuntime.refresh(player);
            helper.assertTrue(tuning.multiplier(legs, "walk_speed_multiplier") == (i == 0 ? 4 : 0.5)
                    && tuning.multiplier(feet, "swim_speed") == (i == 0 ? 0.5 : 2), "per-piece values");
        }
        legs.remove(ModDataComponents.PHASE_OWNER);
        feet.remove(ModDataComponents.PHASE_OWNER);
        PhaseRuntime.refresh(player);
        helper.assertTrue(CelestweaveArmorState.effectiveModules(legs, lookup).isEmpty()
                && CelestweaveArmorState.effectiveModules(feet, lookup).isEmpty()
                && bank.originals.getFirst().getCount() == 2 && restored.originals.getFirst().getCount() == 2,
                "release projections without materializing originals");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void speedUsesOnePostureAndRemovesModifiers(GameTestHelper helper) {
        var player = new FakePlayer(helper.getLevel(), new GameProfile(UUID.randomUUID(), "MoveProbe")) {
            boolean underwater;
            @Override public boolean isInWater() { return underwater; }
        };
        var chest = TiangongGameTests.equippedWithCore(Gear.CHEST);
        var legs = TiangongGameTests.equippedWithCore(Gear.LEGS);
        var boots = TiangongGameTests.equippedWithCore(Gear.FEET);
        var speed = EquipmentTuningSubmodule.SPEED;
        speed.setConfig(chest, "mining_speed", MovementSpeedOption.TWO.toTag());
        speed.setConfig(legs, "walk_speed_multiplier", MovementSpeedOption.FOUR.toTag());
        speed.setConfig(boots, "underwater_speed", MovementSpeedOption.HALF.toTag());
        speed.setConfig(boots, "swim_speed", MovementSpeedOption.THREE.toTag());
        var active = List.of(chest, legs, boots).stream()
                .map(stack -> new ActiveCapability(stack, speed.id(), new DeviceCapability.MovementAssist())).toList();
        double base = player.getAttributeValue(Attributes.MOVEMENT_SPEED);
        ArmorMovementAssistService.tick(player, active);
        helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == base * 4
                && player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 2, "ground and mining");
        player.underwater = true;
        ArmorMovementAssistService.tick(player, active);
        helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == base
                && player.getAttributeValue(NeoForgeMod.SWIM_SPEED) == 0.5, "underwater only");
        player.setSwimming(true);
        ArmorMovementAssistService.tick(player, active);
        helper.assertTrue(player.getAttributeValue(NeoForgeMod.SWIM_SPEED) == 3, "swimming only");
        player.setSwimming(false);
        player.underwater = false;
        player.getAbilities().flying = true;
        ArmorMovementAssistService.tick(player, active);
        helper.assertTrue(player.getAttributeValue(Attributes.MOVEMENT_SPEED) == base
                && player.getAttributeValue(NeoForgeMod.SWIM_SPEED) == 1, "flight");
        ArmorMovementAssistService.tick(player, List.of());
        helper.assertTrue(player.getAttributeValue(Attributes.BLOCK_BREAK_SPEED) == 1, "remove mining modifier");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void phaseSharesCombatStockWithoutGrantingGunForm(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "SharedStock"));
        var bank = PhaseStorage.get(player).own(player);
        var compute = ModItems.RAILGUN_MODULE_COMPUTE.toStack();
        var acceleration = ModItems.RAILGUN_MODULE_ACCELERATION.toStack();
        var execution = ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack();
        var multi = ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.toStack();
        for (var module : List.of(compute, acceleration)) {
            helper.assertTrue(bank.deposit(module.copy()) && bank.deposit(module.copy()) && !bank.deposit(module.copy()),
                    "two originals per type");
        }
        for (var module : List.of(execution, multi, ModItems.MAGNET_MODULE.toStack(), ModItems.RAILGUN_MODULE_CHARGE.toStack(),
                ModItems.RAILGUN_MODULE_EHV_BEAM.toStack(), ModItems.RAILGUN_MODULE_RANGE.toStack())) {
            helper.assertTrue(bank.deposit(module.copy()), "store original");
        }
        var tool = TiangongGameTests.equippedWithCore(Gear.TOOL);
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        var setup = new Setup(ToolSettings.DEFAULT, Map.of(PhaseResolver.id(compute), 2, PhaseResolver.id(acceleration), 2,
                PhaseResolver.id(execution), 1), Map.of(), Setup.DEFAULT.gun());
        var preset = new PhaseProfile.Preset("Shared", Gear.TOOL, Map.of(Gear.TOOL, setup));
        var context = new PhaseActions(player, player.getUUID(), bank);
        var demand = PhaseOrders.demand(context, List.of(preset));
        helper.assertTrue(context.preview(preset).valid() && demand.items().get(compute.getItem()) == 2
                && !demand.items().containsKey(ModItems.RAILGUN_FORM_MODULE.get()), "no gun form dependency in orders");
        PhaseRuntime.refresh(player);
        var active = TiangongModuleStorage.effective(tool);
        helper.assertTrue(active.computeCount() == 2 && active.accelerationCount() == 2 && active.hasMultidimensionalExecution()
                && !active.hasOverloadExecution() && active.getCount(RailgunModuleType.MAGNET) == 1
                && !active.hasCharge() && !active.hasEhvBeam() && active.getCount(RailgunModuleType.RANGE) == 0,
                "only shared modules project, highest execution tier wins");
        helper.assertTrue(ModuleInventory.installed(tool).isEmpty() && !TiangongModuleStorage.INSTANCE.installOne(tool, compute)
                && TiangongModuleStorage.INSTANCE.uninstallAll(tool, PhaseResolver.id(compute)).isEmpty()
                && bank.originals.getFirst().getCount() == 2, "projection neither consumes nor returns originals");
        var gun = TiangongGameTests.equippedWithCore(Gear.GUN);
        var gunView = PhaseResolver.resolve(level.registryAccess(), Gear.GUN, gun, Setup.DEFAULT, bank.originals,
                ItemEnchantments.EMPTY).gun();
        helper.assertTrue(gunView.hasCharge() && gunView.hasEhvBeam() && gunView.getCount(RailgunModuleType.RANGE) == 1
                && gunView.computeCount() == 2, "the standalone gun keeps its original projection");
        helper.assertTrue(bank.withdraw(player, 3) && bank.withdraw(player, 0), "withdraw higher tier and compute");
        PhaseRuntime.refresh(player);
        var fallback = TiangongModuleStorage.effective(tool);
        var check = new PhaseActions(player, player.getUUID(), bank).preview(preset);
        helper.assertTrue(fallback.hasOverloadExecution() && !fallback.hasMultidimensionalExecution()
                && fallback.computeCount() == 0 && check.missing().contains(compute.getItem().getDescription())
                && !check.missing().contains(execution.getItem().getDescription()), "tier fallback and missing stock hint");
        PhaseRuntime.clear(tool);
        helper.assertTrue(TiangongModuleStorage.effective(tool).entries().isEmpty(), "no borrowed modules after suspension");
        helper.succeed();
    }
}
