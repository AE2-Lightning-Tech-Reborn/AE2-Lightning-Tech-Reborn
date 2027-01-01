package com.moakiee.ae2lt.debug;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageCells;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import com.mojang.authlib.GameProfile;

import com.moakiee.ae2lt.celestweave.ArmorEnergyBuffer;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorState;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorUndyingHandler;
import com.moakiee.ae2lt.celestweave.CelestweaveArmorUtilityHandler;
import com.moakiee.ae2lt.celestweave.module.DashSubmodule;
import com.moakiee.ae2lt.celestweave.module.OverloadProtectionSubmodule;
import com.moakiee.ae2lt.celestweave.module.PurificationSubmodule;
import com.moakiee.ae2lt.celestweave.module.ResistanceSubmodule;
import com.moakiee.ae2lt.celestweave.module.WaterBreathingSubmodule;
import com.moakiee.ae2lt.celestweave.phase.CelestweaveEquipmentAccess;
import com.moakiee.ae2lt.celestweave.phase.PhaseLockService;
import com.moakiee.ae2lt.celestweave.service.ArmorCapabilityCollector;
import com.moakiee.ae2lt.celestweave.service.ArmorLightningService;
import com.moakiee.ae2lt.celestweave.service.ArmorTickService;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.network.ArmorNetworkBinding;
import com.moakiee.ae2lt.machine.lightningassembly.LightningAssemblyChamberInventory;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipe;
import com.moakiee.ae2lt.machine.lightningassembly.recipe.LightningAssemblyRecipeService;
import com.moakiee.ae2lt.me.key.LightningKey;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Gear;
import com.moakiee.ae2lt.tiangong.PhaseProfile;
import com.moakiee.ae2lt.tiangong.PhaseResolver;

/** Actual registry/NBT, event bus, armor buffers and bound ME storage; debug source set only. */
@GameTestHolder("ae2lt_protection")
@PrefixGameTestTemplate(false)
public final class ArmorProtectionGameTests {
    private static final BlockPos AP = new BlockPos(3, 3, 3);
    private static final IActionSource ACTION = IActionSource.empty();
    private static final long CAP = 20_000_000_000L;

    private static ItemStack armor(GameTestHelper h, Item module) {
        var armor = new ItemStack(ModItems.CELESTWEAVE_CORE.get());
        CelestweaveArmorState.setSlot(armor, h.getLevel().registryAccess(), CelestweaveArmorState.SLOT_CORE,
                new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
        require(CelestweaveArmorState.installOneModule(armor, h.getLevel().registryAccess(),
                new ItemStack(ModItems.ENERGY_MODULE_T3.get())), "energy module rejected");
        require(CelestweaveArmorState.installOneModule(armor, h.getLevel().registryAccess(),
                new ItemStack(module)), "shield module rejected");
        ArmorEnergyBuffer.write(armor, h.getLevel().registryAccess(), CAP);
        return armor;
    }

    private static ServerPlayer equip(GameTestHelper h, ItemStack armor) {
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "ShieldTest"));
        player.setItemSlot(EquipmentSlot.CHEST, armor);
        CelestweaveArmorState.syncSubmoduleActiveState(player, armor, h.getLevel().registryAccess(), true,
                Dist.DEDICATED_SERVER);
        return player;
    }

    private static void network(GameTestHelper h, ItemStack armor, long ehv) {
        h.setBlock(AP, AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,
                net.minecraft.core.Direction.UP));
        h.setBlock(AP.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        h.setBlock(AP.below().north(), AEBlocks.DRIVE.block());
        var cell = new ItemStack(ModItems.BULK_LIGHTNING_STORAGE_COMPONENT.get());
        var inventory = StorageCells.getCellInventory(cell, null);
        require(inventory != null, "lightning cell missing");
        require(inventory.insert(LightningKey.EXTREME_HIGH_VOLTAGE, ehv, Actionable.MODULATE, ACTION) == ehv,
                "failed to fill EHV");
        inventory.persist();
        DriveBlockEntity drive = h.getBlockEntity(AP.below().north());
        drive.getInternalInventory().setItemDirect(0, cell);
        ArmorNetworkBinding.INSTANCE.bind(armor, GlobalPos.of(h.getLevel().dimension(), h.absolutePos(AP)));
    }

    private static MEStorage storage(ServerPlayer player, ItemStack armor) {
        var result = ArmorNetworkBinding.INSTANCE.resolve(armor, player);
        require(result.success(), "network binding failed: " + result.failure());
        return result.grid().getStorageService().getInventory();
    }

    private static long ehv(ServerPlayer player, ItemStack armor) {
        return storage(player, armor).extract(LightningKey.EXTREME_HIGH_VOLTAGE, Long.MAX_VALUE,
                Actionable.SIMULATE, ACTION);
    }

    private static LivingIncomingDamageEvent hit(ServerPlayer player, float amount, boolean hard) {
        var sources = player.damageSources();
        return hit(player, amount, hard ? sources.magic() : sources.source(DamageTypes.MOB_ATTACK));
    }

    private static LivingIncomingDamageEvent hit(ServerPlayer player, float amount, DamageSource source) {
        ArmorCapabilityCollector.clearCache(player);
        return NeoForge.EVENT_BUS.post(new LivingIncomingDamageEvent(player, new DamageContainer(source, amount)));
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void projectedProtectionUsesTheHighestTierAndKeepsTheSwitch(GameTestHelper helper) {
        var lookup = helper.getLevel().registryAccess();
        var armor = ModItems.CELESTWEAVE_CORE.toStack();
        CelestweaveArmorState.setSlot(armor, lookup, CelestweaveArmorState.SLOT_CORE, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        armor.set(ModDataComponents.PHASE_OWNER, UUID.randomUUID());
        var low = ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.toStack();
        var high = ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.toStack();
        var energy = ModItems.ENERGY_MODULE_T3.toStack();
        var stock = List.of(low, high, energy);
        var empty = net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY;
        var initial = PhaseResolver.resolve(lookup, Gear.CHEST, armor, PhaseProfile.Setup.DEFAULT, stock, empty);
        PhaseResolver.publish(lookup, Gear.CHEST, armor, initial);
        require(CelestweaveArmorState.hasCore(armor, lookup)
                && CelestweaveArmorState.loadModuleStacks(armor, lookup).isEmpty(), "projection changed the core or installed modules");
        ArmorEnergyBuffer.write(armor, lookup, CAP);
        var player = equip(helper, armor);
        network(helper, armor, 4096);
        helper.runAtTickTime(40, () -> {
            var damage = hit(player, 2048, false);
            require(!damage.isCanceled() && damage.getAmount() == 204.8F && ehv(player, armor) == 2048,
                    "projected phase shield did not intercept and bill incoming damage");
            var shield = CelestweaveArmorState.collectSubmodules(armor, lookup).getFirst();
            CelestweaveArmorState.setSubmoduleEnabled(armor, shield, false);
            var desired = PhaseResolver.capture(lookup, Gear.CHEST, armor, PhaseProfile.Setup.DEFAULT);
            for (var next : List.of(List.of(low, energy), stock)) {
                var resolved = PhaseResolver.resolve(lookup, Gear.CHEST, armor, desired, next, empty);
                PhaseResolver.publish(lookup, Gear.CHEST, armor, resolved);
                CelestweaveArmorState.syncSubmoduleActiveState(player, armor, lookup, true, Dist.DEDICATED_SERVER);
                var unshielded = hit(player, 256, false);
                require(resolved.missing().isEmpty() && !unshielded.isCanceled() && unshielded.getAmount() == 256,
                        "changing projected tier re-enabled a disabled shield");
            }
            helper.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void compensationOnTwoOtherPiecesCoversChestOnce(GameTestHelper h) {
        var chest = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get());
        var player = equip(h, chest);
        var lookup = player.registryAccess();
        for (var slot : List.of(EquipmentSlot.HEAD, EquipmentSlot.FEET)) {
            var piece = (slot == EquipmentSlot.HEAD ? Gear.HEAD : Gear.FEET).item().getDefaultInstance();
            CelestweaveArmorState.setSlot(piece, lookup, CelestweaveArmorState.SLOT_CORE, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
            require(CelestweaveArmorState.installOneModule(piece, lookup, ModItems.MODULE_COMPENSATION.toStack()), "compensation");
            player.setItemSlot(slot, piece);
            CelestweaveArmorState.syncSubmoduleActiveState(player, piece, lookup, true, Dist.DEDICATED_SERVER);
        }
        network(h, chest, 3);
        h.runAtTickTime(40, () -> {
            var me = storage(player, chest);
            var hv = LightningKey.HIGH_VOLTAGE;
            require(me.insert(hv, 31, Actionable.MODULATE, ACTION) == 31, "deposit HV");
            require(!ArmorLightningService.consume(player, chest, LightningKey.EXTREME_HIGH_VOLTAGE, 5)
                    && ehv(player, chest) == 3 && me.extract(hv, 32, Actionable.SIMULATE, ACTION) == 31, "partial debit");
            require(me.insert(hv, 1, Actionable.MODULATE, ACTION) == 1, "top up HV");
            require(ArmorLightningService.consume(player, chest, LightningKey.EXTREME_HIGH_VOLTAGE, 5)
                    && ehv(player, chest) == 0 && me.extract(hv, 32, Actionable.SIMULATE, ACTION) == 0,
                    "two pieces must still use 16 HV per EHV");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void phaseAbsorbs1024PerHitAndReducesTheRemainder(GameTestHelper h) {
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get());
        var player = equip(h, armor);
        network(h, armor, 10_000);
        h.runAtTickTime(40, () -> {
            var first = hit(player, 512, false);
            require(first.isCanceled() && first.getAmount() == 512, "phase must only cancel a covered hit");
            first.setCanceled(false);
            require(first.getAmount() == 512, "uncancel must restore a real phase hit");
            require(ArmorEnergyBuffer.read(armor) == CAP - 10_240_000 && ehv(player, armor) == 8_976,
                    "phase per-damage fee incorrect");
        });
        h.runAtTickTime(45, () -> {
            var ordinary = hit(player, 2048, false);
            require(!ordinary.isCanceled() && ordinary.getAmount() == 204.8F, "phase ordinary overflow incorrect");
            require(ArmorEnergyBuffer.read(armor) == CAP - 20_480_000 && ehv(player, armor) == 7_952,
                    "phase should charge only 512 more points for a 2048 hit");
        });
        h.runAtTickTime(59, () -> {
            var atCap = hit(player, 1024, false);
            require(atCap.isCanceled() && atCap.getAmount() == 1024, "1024 boundary incorrect");
            var over = hit(player, 1025, false);
            require(!over.isCanceled() && over.getAmount() == 0.2F, "ordinary 1025 should leave 0.2");
            var hardOver = hit(player, 1025, true);
            require(!hardOver.isCanceled() && hardOver.getAmount() == 0.5F, "hard 1025 should leave 0.5");
            var hard = hit(player, 2048, true);
            require(!hard.isCanceled() && hard.getAmount() == 512, "phase hard overflow incorrect");
            var huge = hit(player, Float.MAX_VALUE, true);
            require(!huge.isCanceled() && huge.getAmount() == Float.MAX_VALUE * 0.5F, "extreme hard hit incorrect");
            require(ArmorEnergyBuffer.read(armor) == CAP - 20_480_000 && ehv(player, armor) == 7_952,
                    "phase repeated hits exceeded shared window cost");
        });
        h.runAtTickTime(60, () -> {
            hit(player, 1, false);
            require(ArmorEnergyBuffer.read(armor) == CAP - 20_500_000 && ehv(player, armor) == 7_950,
                    "phase window did not expire at exactly 20 ticks");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void phaseCancelsEnvironmentalOverflowAndExtinguishesFire(GameTestHelper h) {
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get());
        var player = equip(h, armor);
        network(h, armor, 2048);
        h.runAtTickTime(40, () -> {
            var fire = hit(player, 2048, player.damageSources().onFire());
            require(hit(player, 2048, player.damageSources().flyIntoWall()).isCanceled(), "wall collision not environmental");
            require(fire.isCanceled(), "phase let environmental overflow through");
            require(ArmorEnergyBuffer.read(armor) == CAP - 20_480_000 && ehv(player, armor) == 0,
                    "phase environmental hit must bill exactly 1024 points");
            player.setRemainingFireTicks(100);
            require(player.isOnFire(), "shield test player did not ignite");
            CelestweaveArmorUtilityHandler.onPlayerTick(new PlayerTickEvent.Post(player));
            require(player.getRemainingFireTicks() == 0, "phase failed to extinguish fire");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void ordinaryDamageHasFixedCapAndDoesNotBuildDeathCombos(GameTestHelper h) {
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get());
        var player = equip(h, armor);
        ArmorEnergyBuffer.write(armor, 2_000_000_000L);
        network(h, armor, 1024);
        h.runAtTickTime(40, () -> {
            var event = hit(player, Float.MAX_VALUE, true);
            require(event.isCanceled() && event.getAmount() == 0, "overload did not zero a huge hit");
            require(ArmorEnergyBuffer.read(armor) == 0 && ehv(player, armor) == 0,
                    "first huge hit did not use the initial tier cap");
            // Reopening/reposting the same attack and reaching Pre must not create another combo.
            event.setAmount(Float.MAX_VALUE);
            event.setCanceled(false);
            NeoForge.EVENT_BUS.post(event);
            event.setAmount(Float.MAX_VALUE);
            NeoForge.EVENT_BUS.post(new net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Pre(
                    player, event.getContainer()));
            require(ArmorEnergyBuffer.read(armor) == 0 && ehv(player, armor) == 0,
                    "same damage callbacks charged more than once");
            for (int hit = 2; hit <= 100; hit++) {
                require(hit(player, Float.MAX_VALUE, false).isCanceled(), "ordinary damage raised its fixed cap");
                require(ArmorEnergyBuffer.read(armor) == 0 && ehv(player, armor) == 0,
                        "repeated ordinary damage charged extra");
            }
            ArmorNetworkBinding.INSTANCE.unbind(armor);
        });
        h.runAtTickTime(41, () -> {
            ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
            require(hit(player, Float.MAX_VALUE, false).isCanceled(), "paid cap failed after depletion");
            require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "death did not reuse capped credit");
            CelestweaveArmorState.setSubmoduleEnabled(armor, OverloadProtectionSubmodule.INSTANCE, false);
            ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
            require(!hit(player, 1, false).isCanceled(), "paid credit ignored disabled toggle");
            CelestweaveArmorState.setSubmoduleEnabled(armor, OverloadProtectionSubmodule.INSTANCE, true);
        });
        h.runAtTickTime(42, () -> {
            ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
            ArmorCapabilityCollector.clearCache(player);
            require(!CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player),
                    "second death should need the tier-two difference");
            require(hit(player, Float.MAX_VALUE, false).isCanceled(),
                    "unpaid higher death tier raised ordinary damage's fee cap");
        });
        h.runAtTickTime(60, () -> {
            ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
            require(!hit(player, 1, false).isCanceled(), "expired window gave free protection");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void directDeathCombosPayDifferencesAndResetAtTwentyTicks(GameTestHelper h) {
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get());
        var player = equip(h, armor);
        network(h, armor, 16_384);
        for (int i = 0; i < 16; i++) {
            int combo = i + 1;
            h.runAtTickTime(40 + i, () -> {
                ArmorCapabilityCollector.clearCache(player);
                require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "death combo failed " + combo);
                require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "same-tick death reentry failed");
                require(hit(player, Float.MAX_VALUE, false).isCanceled(),
                        "ordinary damage after death required another tier payment");
                require(ArmorEnergyBuffer.read(armor) == CAP - Math.min(CAP, 2_000_000_000L * combo)
                                && ehv(player, armor) == 16_384 - 1024L * combo,
                        "wrong death fee/reentry charged twice at combo " + combo);
            });
        }
        h.runAtTickTime(59, () -> {
            ArmorNetworkBinding.INSTANCE.unbind(armor);
            ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
            require(hit(player, Float.MAX_VALUE, false).isCanceled(), "capped shield required extra resources");
            require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "capped death required extra resources");
        });
        h.runAtTickTime(60, () -> {
            ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
            ArmorCapabilityCollector.clearCache(player);
            require(!CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "combo extended the fixed window");
            ArmorNetworkBinding.INSTANCE.bind(armor, GlobalPos.of(h.getLevel().dimension(), h.absolutePos(AP)));
            storage(player, armor).insert(LightningKey.EXTREME_HIGH_VOLTAGE, 1024, Actionable.MODULATE, ACTION);
            ArmorEnergyBuffer.write(armor, 2_000_000_000L);
            CelestweaveArmorState.setModulesPowered(armor, true);
            CelestweaveArmorState.syncSubmoduleActiveState(player, armor, h.getLevel().registryAccess(), true,
                    Dist.DEDICATED_SERVER);
            ArmorCapabilityCollector.clearCache(player);
            require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "new window did not reset combo");
            require(ArmorEnergyBuffer.read(armor) == 0 && ehv(player, armor) == 0, "new window charged the wrong tier");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void mixedShieldDeathComboAndFailedPaymentDoNotDoubleBill(GameTestHelper h) {
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get());
        var player = equip(h, armor);
        network(h, armor, 16_384);
        h.runAtTickTime(40, () -> {
            ArmorEnergyBuffer.write(armor, 1_999_999_999L);
            require(!CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "underfunded death was protected");
            require(ArmorEnergyBuffer.read(armor) == 1_999_999_999L && ehv(player, armor) == 16_384,
                    "failed death took partial resources");
            ArmorEnergyBuffer.write(armor, CAP);
            require(hit(player, 400, false).isCanceled(), "first shield failed");
            require(ArmorEnergyBuffer.read(armor) == CAP - 8_000_000 && ehv(player, armor) == 15_584,
                    "small hit was charged the full tier");
        });
        h.runAtTickTime(59, () -> {
            ArmorCapabilityCollector.clearCache(player);
            require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "death did not share shield combo");
            require(ArmorEnergyBuffer.read(armor) == CAP - 2_000_000_000L && ehv(player, armor) == 15_360,
                    "first death after shielding did not stay at tier 1");
        });
        h.runAtTickTime(60, () -> {
            ArmorCapabilityCollector.clearCache(player);
            require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "new death window failed");
            require(ArmorEnergyBuffer.read(armor) == CAP - 4_000_000_000L && ehv(player, armor) == 14_336,
                    "late combo moved the deadline or failed to reset to tier 1");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void failedPaymentLeavesNoCreditAndNoPartialDebit(GameTestHelper h) {
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get());
        var player = equip(h, armor);
        network(h, armor, 1);
        h.runAtTickTime(40, () -> {
            var over = hit(player, 2048, false);
            require(!over.isCanceled() && over.getAmount() == 2048, "unpaid phase reduced ordinary overflow");
            var fire = hit(player, 2048, player.damageSources().onFire());
            require(!fire.isCanceled() && fire.getAmount() == 2048, "unpaid phase canceled environmental damage");
            require(!hit(player, 10, false).isCanceled(), "insufficient EHV blocked damage");
            require(ArmorEnergyBuffer.read(armor) == CAP && ehv(player, armor) == 1, "failed payment took resources");
            storage(player, armor).insert(LightningKey.EXTREME_HIGH_VOLTAGE, 19, Actionable.MODULATE, ACTION);
            ArmorEnergyBuffer.write(armor, 0);
            require(!hit(player, 10, false).isCanceled(), "insufficient FE blocked damage");
            require(ehv(player, armor) == 20, "failed FE payment consumed EHV");
            ArmorEnergyBuffer.write(armor, 200_000);
            require(hit(player, 10, false).isCanceled(), "funded shield failed");
            require(ArmorEnergyBuffer.read(armor) == 0 && ehv(player, armor) == 0,
                    "unpaid hit granted free window credit");
            h.succeed();
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void multidimensionalIsFreeAndEveryShieldPairConflicts(GameTestHelper h) {
        var tiers = List.of(ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.get(),
                ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get(),
                ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get(),
                ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.get());
        for (Item first : tiers) {
            for (Item second : tiers) {
                var armor = armor(h, first);
                require(!CelestweaveArmorState.installOneModule(armor, h.getLevel().registryAccess(),
                        new ItemStack(second)), "shield pair installed together: " + first + "/" + second);
            }
        }
        var armor = armor(h, ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.get());
        ArmorEnergyBuffer.write(armor, 0);
        var player = equip(h, armor);
        ArmorTickService.tickEquipped(player, armor, true, h.getLevel().registryAccess(), Dist.DEDICATED_SERVER);
        require(hit(player, Float.MAX_VALUE, true).isCanceled(), "free shield needs resources");
        require(CelestweaveArmorUndyingHandler.tryProtectForcedDeath(player), "free death protection needs resources");
        require(ArmorEnergyBuffer.read(armor) == 0, "free protection changed FE");
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void oldStackAndArmorNbtMigrateWithoutLosingSettings(GameTestHelper h) {
        var registries = h.getLevel().registryAccess();
        var oldItem = new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get(), 3);
        oldItem.set(DataComponents.CUSTOM_NAME, Component.literal("legacy module"));
        var oldTag = (CompoundTag) oldItem.save(registries);
        oldTag.putString("id", "ae2lt:module_undying");
        var migratedItem = ItemStack.parse(registries, oldTag).orElseThrow();
        require(migratedItem.is(ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get())
                && migratedItem.getCount() == 3 && migratedItem.getHoverName().getString().equals("legacy module"),
                "old item id/count/components did not migrate");

        var chest = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get());
        var armorId = CelestweaveArmorState.ensureArmorId(chest);
        var raw = (CompoundTag) chest.save(registries);
        var component = raw.getCompound("components").getCompound("ae2lt:celestweave_modules");
        ListTag modules = component.getList("modules", 10);
        var installedOld = oldTag.copy();
        installedOld.putInt("count", 1);
        modules.add(installedOld);
        var toggles = new CompoundTag();
        toggles.putBoolean("undying", false);
        component.put("toggles", toggles);
        var data = new CompoundTag();
        var legacy = new CompoundTag();
        legacy.putInt("ComboCount", 7);
        legacy.putLong("ComboUntil", 12345);
        var options = new CompoundTag();
        options.putBoolean("hit_feedback", false);
        legacy.put("Options", options);
        data.put("undying", legacy);
        component.put("submodule_data", data);

        var migrated = ItemStack.parse(registries, raw).orElseThrow();
        var container = migrated.get(ModDataComponents.CELESTWEAVE_MODULES.get());
        require(container != null && container.armorId().orElseThrow().equals(armorId), "armor identity lost");
        require(container.modules().size() == 2, "phase was not absorbed or energy module was lost");
        require(container.modules().stream().noneMatch(s -> s.is(ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get())),
                "legacy phase survived overload migration");
        require(!container.toggles().get("overload_protection") && !container.toggles().containsKey("undying"),
                "disabled state was not preserved");
        require(container.submoduleData().get("overload_protection").equals(legacy), "legacy data lost");
        require(ArmorEnergyBuffer.read(migrated) == CAP, "energy buffer lost");
        String saved = migrated.save(registries).toString();
        require(!saved.contains("module_undying") && !saved.contains("undying:"), "legacy id was written back");
        var reloaded = ItemStack.parse(registries, migrated.save(registries)).orElseThrow();
        require(migrated.save(registries).equals(reloaded.save(registries)), "migration was not idempotent");
        toggles.putBoolean("overload_protection", true);
        var canonical = new CompoundTag();
        canonical.putInt("ComboCount", 9);
        data.put("overload_protection", canonical);
        var mixed = ItemStack.parse(registries, raw).orElseThrow().get(ModDataComponents.CELESTWEAVE_MODULES.get());
        require(mixed.toggles().get("overload_protection"), "new toggle lost to legacy toggle");
        var mergedData = mixed.submoduleData().get("overload_protection");
        require(mergedData.getInt("ComboCount") == 9 && mergedData.getLong("ComboUntil") == 12345,
                "new values must win while old unknown data survives");
        require(legacy.getInt("ComboCount") == 7, "migration mutated input data");
        var phase = new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get());
        require(ItemStack.parse(registries, phase.save(registries)).orElseThrow().is(phase.getItem()),
                "standalone phase item was consumed");
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void assemblySelectsOneRecipeForEachModule(GameTestHelper h) {
        var level = h.getLevel();
        var manager = level.getRecipeManager();
        boolean mek = ModList.get().isLoaded("mekanism");
        for (String module : List.of("railgun_module_charge", "module_compensation", "railgun_form_module",
                "railgun_module_range", "module_water_breathing", "module_purification", "module_matrix_shield")) {
            boolean conditional = module.equals("module_purification") || module.equals("module_matrix_shield");
            String path = "lightning_assembly/" + module;
            var base = ResourceLocation.fromNamespaceAndPath("ae2lt", path);
            var fallback = base.withSuffix("_without_mekanism");
            var selected = conditional && !mek ? fallback : base;
            require(manager.byKey(selected.equals(base) ? fallback : base).isEmpty(), "duplicate variant for " + module);
            var recipe = (LightningAssemblyRecipe) manager.byKey(selected).orElseThrow().value();
            var inventory = new LightningAssemblyChamberInventory(null);
            int slot = 0;
            for (var input : recipe.inputs()) {
                var choices = input.ingredient().getItems();
                require(choices.length > 0 && !choices[0].isEmpty(), "empty input for " + selected);
                require(inventory.insertItem(slot++, choices[0].copyWithCount(input.count()), false).isEmpty(),
                        "input exceeds assembly slot for " + selected);
            }
            var match = LightningAssemblyRecipeService.findFirstProcessable(level, inventory, 1_000_000, 1_000_000);
            require(match.isPresent() && match.get().recipe().id().equals(selected), "wrong recipe for " + selected);
            var output = recipe.getResultStack();
            require(output.getCount() == 1 && output.is(net.minecraft.core.registries.BuiltInRegistries.ITEM.get(
                    ResourceLocation.fromNamespaceAndPath("ae2lt", module))), "wrong output for " + selected);
        }
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void optionalFeaturesMatchInstalledMods(GameTestHelper h) {
        boolean space = ModList.get().isLoaded("ad_astra");
        boolean mek = ModList.get().isLoaded("mekanism");
        var helmet = ModItems.CELESTWEAVE_OCULUS.toStack();
        var life = WaterBreathingSubmodule.INSTANCE;
        var keys = life.getConfigs(helmet).stream().map(config -> config.key()).toList();
        require(keys.contains("oxygen") == space && keys.contains("temperature") == space, "life support controls");
        require(life.setConfig(helmet, "oxygen", net.minecraft.nbt.ByteTag.valueOf(false)) == space, "oxygen accepted");
        require(life.setConfig(helmet, "temperature", net.minecraft.nbt.ByteTag.valueOf(false)) == space, "thermal accepted");
        var chest = ModItems.CELESTWEAVE_CORE.toStack();
        var shield = ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.get();
        var purification = ModItems.CELESTWEAVE_SUBMODULE_PURIFICATION.get();
        require(shield.armorCapabilities(equip(h, chest), chest, shield.getDefaultInstance(), ResistanceSubmodule.T1).stream()
                .anyMatch(DeviceCapability.DamageTypeImmunity.class::isInstance) == mek, "laser immunity");
        require(purification.capabilities(purification.getDefaultInstance()).stream()
                .anyMatch(DeviceCapability.DamageTypeImmunity.class::isInstance) == mek, "radiation immunity");
        require(PurificationSubmodule.INSTANCE.descriptionKey().endsWith(".mekanism") == mek, "radiation hint");
        var advancement = ResourceLocation.fromNamespaceAndPath("ae2lt", "main/radiation_assimilation");
        require((h.getLevel().getServer().getAdvancements().get(advancement) != null) == mek, "radiation advancement");
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void storedLifeSupportSwitchesSurviveAnOptionalModChange(GameTestHelper h) {
        var registry = h.getLevel().registryAccess();
        var helmet = ModItems.CELESTWEAVE_OCULUS.toStack();
        CelestweaveArmorState.setSlot(helmet, registry, CelestweaveArmorState.SLOT_CORE, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        var module = ModItems.CELESTWEAVE_SUBMODULE_WATER_BREATHING.toStack();
        var defaults = PhaseProfile.Setup.DEFAULT;
        var settings = Map.of("water_breathing/oxygen", "0b", "water_breathing/temperature", "1b",
                "water_breathing/food", "0b");
        var saved = new PhaseProfile.Setup(defaults.tool(), Map.of(PhaseResolver.id(module), 1), settings, defaults.gun());
        var result = PhaseResolver.resolve(registry, Gear.HEAD, helmet, saved, List.of(module),
                net.minecraft.world.item.enchantment.ItemEnchantments.EMPTY);
        require(result.missing().isEmpty() && result.actual().options().equals(settings), "lost or blocked settings");
        PhaseResolver.publish(registry, Gear.HEAD, helmet, result);
        var life = WaterBreathingSubmodule.INSTANCE;
        require(!life.supplies(helmet, "food"), "ordinary option was not applied");
        require(life.getConfigs(helmet).stream().anyMatch(config -> config.key().equals("oxygen")
                && config.value().equals(net.minecraft.nbt.ByteTag.valueOf(false))) == ModList.get().isLoaded("ad_astra"),
                "disabled oxygen should only apply to Ad Astra");
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void lifeSupportProtectsOnlyItsWearer(GameTestHelper h) {
        if (!ModList.get().isLoaded("ad_astra")) {
            h.succeed();
            return;
        }
        var player = FakePlayerFactory.get(h.getLevel(), new GameProfile(UUID.randomUUID(), "LifeTest"));
        var registries = h.getLevel().registryAccess();
        var helmet = new ItemStack(ModItems.CELESTWEAVE_OCULUS.get());
        CelestweaveArmorState.setSlot(helmet, registries, CelestweaveArmorState.SLOT_CORE,
                new ItemStack(ModItems.ULTIMATE_OVERLOAD_CORE.get()));
        require(CelestweaveArmorState.installOneModule(helmet, registries,
                new ItemStack(ModItems.CELESTWEAVE_SUBMODULE_WATER_BREATHING.get())), "life support refused");
        player.setItemSlot(EquipmentSlot.HEAD, helmet);
        CelestweaveArmorState.syncSubmoduleActiveState(player, helmet, registries, true, Dist.DEDICATED_SERVER);
        require(earth.terrarium.adastra.api.events.AdAstraEvents.EntityOxygenEvent.fire(player, false), "no personal oxygen");
        require(!earth.terrarium.adastra.api.events.AdAstraEvents.ColdTemperatureTickEvent.fire(h.getLevel(), player), "cold passed through");
        require(!earth.terrarium.adastra.api.events.AdAstraEvents.HotTemperatureTickEvent.fire(h.getLevel(), player), "heat passed through");
        var support = WaterBreathingSubmodule.INSTANCE;
        support.setConfig(helmet, "oxygen", net.minecraft.nbt.ByteTag.valueOf(false));
        require(!earth.terrarium.adastra.api.events.AdAstraEvents.EntityOxygenEvent.fire(player, false), "oxygen toggle");
        require(!earth.terrarium.adastra.api.events.AdAstraEvents.ColdTemperatureTickEvent.fire(h.getLevel(), player), "independent heat");
        support.setConfig(helmet, "temperature", net.minecraft.nbt.ByteTag.valueOf(false));
        require(earth.terrarium.adastra.api.events.AdAstraEvents.HotTemperatureTickEvent.fire(h.getLevel(), player), "temperature toggle");
        support.setConfig(helmet, "oxygen", net.minecraft.nbt.ByteTag.valueOf(true));
        CelestweaveArmorState.syncSubmoduleActiveState(player, helmet, registries, false, Dist.DEDICATED_SERVER);
        require(!earth.terrarium.adastra.api.events.AdAstraEvents.EntityOxygenEvent.fire(player, false), "oxygen persisted");
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void shieldAndPurificationExposeMekanismCapabilities(GameTestHelper h) {
        if (!ModList.get().isLoaded("mekanism")) {
            h.succeed();
            return;
        }
        for (Item tier : List.of(ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.get(),
                ModItems.CELESTWEAVE_SUBMODULE_PHASE_SHIELD.get(),
                ModItems.CELESTWEAVE_SUBMODULE_OVERLOAD_PROTECTION.get(),
                ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.get())) {
            checkLaser(h, tier);
        }
        var purify = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PURIFICATION.get());
        equip(h, purify);
        var radiation = purify.getCapability(mekanism.common.capabilities.Capabilities.RADIATION_SHIELDING);
        require(radiation != null && radiation.getRadiationShielding() == 1.0, "purification failed to shield radiation");
        h.succeed();
    }

    private static void checkLaser(GameTestHelper h, Item tier) {
        var shield = armor(h, tier);
        var player = equip(h, shield);
        var laser = shield.getCapability(mekanism.common.capabilities.Capabilities.LASER_DISSIPATION);
        require(laser != null && laser.getDissipationPercent() == 1.0, "phase failed to absorb full beam");
        ArmorEnergyBuffer.write(shield, h.getLevel().registryAccess(), 0L);
        com.moakiee.ae2lt.integration.mekanism.MekanismArmorIntegration.absorbLaserEnergy(laser, player, 10000, 1);
        long charge = ArmorEnergyBuffer.read(shield);
        require(charge > 0L, "absorbed laser did not charge armor");
        var boots = ModItems.CELESTWEAVE_STRIDE.toStack();
        var lookup = h.getLevel().registryAccess();
        CelestweaveArmorState.setSlot(boots, lookup, 0, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        CelestweaveArmorState.installOneModule(boots, lookup, ModItems.ENERGY_MODULE_T3.toStack());
        player.setItemSlot(EquipmentSlot.FEET, boots);
        ArmorEnergyBuffer.write(shield, lookup, CAP - 1);
        ArmorEnergyBuffer.write(boots, lookup, 0L);
        com.moakiee.ae2lt.integration.mekanism.MekanismArmorIntegration.absorbLaserEnergy(laser, player, 10000, 1);
        require(ArmorEnergyBuffer.read(shield) == CAP && ArmorEnergyBuffer.read(boots) == charge - 1, "chest first");
        ArmorEnergyBuffer.write(boots, lookup, CAP);
        com.moakiee.ae2lt.integration.mekanism.MekanismArmorIntegration.absorbLaserEnergy(laser, player, 10000, 1);
        require(ArmorEnergyBuffer.read(shield) == CAP && ArmorEnergyBuffer.read(boots) == CAP, "full buffers");
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test", timeoutTicks = 1270)
    public static void purificationConvertsStoredDoseInCleanAir(GameTestHelper h) {
        if (!ModList.get().isLoaded("mekanism")) {
            h.succeed();
            return;
        }
        var chest = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PURIFICATION.get());
        var player = equip(h, chest);
        var manager = mekanism.api.radiation.IRadiationManager.INSTANCE;
        require(manager.getRadiationLevel(player) < manager.minRadiationMagnitude(), "test requires clean air");
        var initialBody = player.getCapability(mekanism.common.capabilities.Capabilities.RADIATION_ENTITY);
        require(initialBody != null, "missing native entity radiation capability");
        double baseline = manager.baselineRadiation();
        double initial = baseline + 60.0;
        initialBody.set(initial);
        player.setHealth(2);
        player.setItemSlot(EquipmentSlot.CHEST, ItemStack.EMPTY);
        long first = h.getLevel().getGameTime();
        h.onEachTick(() -> {
            long now = h.getLevel().getGameTime();
            if (now % 20 != 0) return;
            var body = player.getCapability(mekanism.common.capabilities.Capabilities.RADIATION_ENTITY);
            long pulse = (now - first) / 20;
            if (pulse == 1) player.setItemSlot(EquipmentSlot.CHEST, chest);
            com.moakiee.ae2lt.celestweave.CelestweaveArmorUtilityHandler.tickEntityUtilities(player);
            if (pulse == 0) {
                require(body.getRadiation() == initial && player.getHealth() == 2, "unprotected wearer processed dose");
            } else if (pulse == 1) {
                require(body.getRadiation() < initial && player.getHealth() > 2, "stored dose did not heal in clean air");
                double afterDose = body.getRadiation();
                float afterHealth = player.getHealth();
                com.moakiee.ae2lt.celestweave.CelestweaveArmorUtilityHandler.tickEntityUtilities(player);
                require(body.getRadiation() == afterDose && player.getHealth() == afterHealth, "duplicate pulse");
                player.setHealth(player.getMaxHealth());
            } else if (pulse == 59) {
                require(body.getRadiation() > baseline && body.getRadiation() < baseline + 1.01,
                        "full-health cleansing did not progress gradually: " + body.getRadiation());
            } else if (pulse == 60) {
                require(body.getRadiation() == baseline, "dose remained after 60 pulses");
                player.setHealth(2);
            } else if (pulse == 61) {
                require(body.getRadiation() == baseline && player.getHealth() == 2, "clean wearer received healing");
                h.succeed();
            }
        });
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void reflectionIsIndependentAndPaidOnce(GameTestHelper h) {
        var shield = armor(h, ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.get());
        var player = equip(h, shield);
        var other = armor(h, ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.get());
        var attacker = equip(h, other);
        var source = player.damageSources().playerAttack(attacker);
        require(hit(player, 10, source).isCanceled(), "shield failed");
        require(ArmorEnergyBuffer.read(shield) == CAP - 15_000 && ArmorEnergyBuffer.read(other) == CAP, "recursive or duplicate reflection");
        var control = CelestweaveArmorState.collectSubmodules(shield, player.registryAccess()).getFirst();
        require(control.setConfig(shield, "reflect", net.minecraft.nbt.ByteTag.valueOf(false)), "missing toggle");
        require(hit(player, 10, source).isCanceled() && ArmorEnergyBuffer.read(shield) == CAP - 15_000, "disabled reflection");
        control.setConfig(shield, "reflect", net.minecraft.nbt.ByteTag.valueOf(true));
        ArmorEnergyBuffer.write(shield, 100);
        require(hit(player, 10, source).isCanceled() && ArmorEnergyBuffer.read(shield) == 100, "failed reflection must preserve shield");
        h.succeed();
    }

    @GameTest(templateNamespace = "ae2lt", template = "workstation_test")
    public static void phaseLockedDashDebitsOnlyRealBoots(GameTestHelper h) {
        var lookup = h.getLevel().registryAccess();
        var chest = armor(h, ModItems.CELESTWEAVE_SUBMODULE_PHASE_LOCK.get());
        var player = equip(h, chest);
        var boots = ModItems.CELESTWEAVE_STRIDE.toStack();
        CelestweaveArmorState.setSlot(boots, lookup, 0, ModItems.ULTIMATE_OVERLOAD_CORE.toStack());
        for (var module : List.of(ModItems.ENERGY_MODULE_T3.toStack(), ModItems.RAILGUN_MODULE_RANGE.toStack())) {
            require(CelestweaveArmorState.installOneModule(boots, lookup, module), "boot module");
        }
        ArmorEnergyBuffer.write(boots, CAP);
        player.setItemSlot(EquipmentSlot.FEET, boots);
        PhaseLockService.tick(player);
        var actual = CelestweaveEquipmentAccess.findArmor(player, EquipmentSlot.FEET);
        require(!actual.isEmpty() && actual != player.getItemBySlot(EquipmentSlot.FEET), "real boots must be in vault");
        ArmorTickService.tickEquipped(player, actual, true, lookup, Dist.DEDICATED_SERVER);
        var dash = DashSubmodule.INSTANCE;
        require(dash.setConfig(actual, "dash_distance", net.minecraft.nbt.StringTag.valueOf("FOUR")), "distance");
        long before = ArmorEnergyBuffer.read(actual);
        player.setXRot(0);
        player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        DashSubmodule.applyDash(player, actual);
        require(Math.abs(player.getDeltaMovement().horizontalDistance() - 7.2) < 0.001, "dash distance");
        DashSubmodule.applyDash(player, actual);
        require(ArmorEnergyBuffer.read(actual) == before - 50_000 && DashSubmodule.getCooldown(actual, player) == 40,
                "cooldown or double debit");
        PhaseLockService.release(player);
        require(DashSubmodule.getCooldown(player.getItemBySlot(EquipmentSlot.FEET), player) == 40, "lost cooldown");
        h.succeed();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new net.minecraft.gametest.framework.GameTestAssertException(message);
    }
}
