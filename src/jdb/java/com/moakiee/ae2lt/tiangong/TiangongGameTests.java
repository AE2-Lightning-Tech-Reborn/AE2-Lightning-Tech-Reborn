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
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;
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
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.item.railgun.RailgunSettings;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

@GameTestHolder("ae2lt_tiangong")
@PrefixGameTestTemplate(false)
public final class TiangongGameTests {
    @GameTest(template = "empty")
    public static void ordinaryTiangongModulesArePhysicalAndExclusiveWithPhase(GameTestHelper helper) {
        var tool = ModItems.TIANGONG.toStack();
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
                "phase module uses the dedicated attachment path");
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
        var tool = ModItems.TIANGONG.toStack();
        tool.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);

        var helmet = ModItems.CELESTWEAVE_OCULUS.toStack();
        var localProt = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
        localProt.set(protection, 2);
        // An installed enchantment module holds the helmet's own enchantments.
        helmet.set(ModDataComponents.LOCAL_ENCHANTMENTS, localProt.toImmutable());
        helmet.set(ModDataComponents.PHASE_OWNER, player.getUUID());
        player.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, helmet);

        var railgun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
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
        ctx.profile.save(new PhaseProfile.Preset("Raid", Gear.TOOL, Map.of(Gear.TOOL, toolDesired, Gear.HEAD, headDesired)), -1, true);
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
        var tool = ModItems.TIANGONG.toStack();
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
        helper.assertTrue(demand.get(ModItems.PHASE_MODULE.get()) == 2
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
                var tool = ModItems.TIANGONG.toStack();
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
        var tool = ModItems.TIANGONG.toStack();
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
        var tool = ModItems.TIANGONG.toStack();
        helper.assertTrue(TiangongModuleStorage.INSTANCE.installOne(tool, module), "install full module");
        var restored = ItemStack.parse(lookup, tool.save(lookup)).orElseThrow();
        var returned = TiangongModuleStorage.INSTANCE.uninstallOne(restored, PhaseResolver.id(module));
        helper.assertTrue(ModuleInventory.contents(returned).size() == 2 && ModuleInventory.installed(restored).isEmpty(),
                "uninstall preserves both original books");
        var armor = ModItems.CELESTWEAVE_CORE.toStack();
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
        var tool = ModItems.TIANGONG.toStack();
        var gun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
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
    public static void projectedRailgunAndPhysicalBooks(GameTestHelper helper) {
        var lookup = helper.getLevel().registryAccess();
        var gun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
        gun.set(ModDataComponents.PHASE_OWNER, UUID.randomUUID());
        var stock = List.of(ModItems.RAILGUN_MODULE_CORE.toStack(), ModItems.RAILGUN_MODULE_COMPUTE.toStack(),
                ModItems.RAILGUN_MODULE_COMPUTE.toStack(), ModItems.RAILGUN_MODULE_OVERLOAD_EXECUTION.toStack(),
                ModItems.RAILGUN_MODULE_MULTIDIMENSIONAL_EXECUTION.toStack());
        var result = PhaseResolver.resolve(lookup, Gear.GUN, gun, PhaseProfile.Setup.DEFAULT, stock, ItemEnchantments.EMPTY);
        PhaseResolver.publish(lookup, Gear.GUN, gun, result);
        helper.assertTrue(RailgunStructuralCore.hasCore(gun) && RailgunStructuralCore.removeCore(gun, 1).isEmpty()
                && RailgunModuleStorage.entryData(gun).entries().isEmpty() && result.gun().hasMultidimensionalExecution()
                && !result.gun().hasOverloadExecution(), "gun uses the highest tier without an extractable core");
        PhaseRuntime.clear(gun);
        helper.assertTrue(!RailgunStructuralCore.hasCore(gun), "suspended gun has no virtual core");
        var player = FakePlayerFactory.get(helper.getLevel(), new GameProfile(UUID.randomUUID(), "BookChoices"));
        var tool = ModItems.TIANGONG.toStack();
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
        var tool = ModItems.TIANGONG.toStack();
        tool.set(ModDataComponents.PHASE_ENCHANTMENTS, PhaseEnchantments.resolve(Gear.TOOL, plan.tool(),
                PhaseEnchantments.books(copy.originals), ItemEnchantments.EMPTY));
        helper.assertTrue(tool.getEnchantmentLevel(fortune) == 3 && tool.getAllEnchantments(registry).getLevel(fortune) == 3
                && tool.getEnchantmentLevel(efficiency) == 0 && !EnchantmentHelper.hasAnyEnchantments(tool), "virtual levels");
        helper.assertTrue(copy.withdraw(first, 0) && !copy.withdraw(first, 0), "one withdrawal");
        var original = ModuleInventory.contents(first.getInventory().getItem(0)).getFirst();
        helper.assertTrue(original.getHoverName().getString().equals("A+B")
                && spells.toImmutable().equals(original.get(DataComponents.STORED_ENCHANTMENTS)), "original restored");
        // Without an enchantment module armor is enchanted the vanilla way, attached to a bank or not.
        var armor = ModItems.CELESTWEAVE_CORE.toStack();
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
    public static void mining(GameTestHelper helper) {
        var level = helper.getLevel();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TiangongQA"));
        var tool = ModItems.TIANGONG.toStack();
        player.setItemInHand(InteractionHand.MAIN_HAND, tool);
        helper.assertTrue(!EnchantmentHelper.canStoreEnchantments(tool), "direct enchantment");
        var pos = helper.absolutePos(BlockPos.ZERO);
        int[][] cases = {{2, 0, 3, 6, 100}, {2, 4, 7, 10, 104}, {0, 5, 5, 5, 5}, {0, 0, 1, 1, 1}, {1, 0, 2, 3, 50}};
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

    @GameTest(template = "empty")
    public static void abilitiesUninstallAndHigherTierSatisfaction(GameTestHelper helper) {
        var level = helper.getLevel();
        var lookup = level.registryAccess();
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "UxEdgeQA"));
        var tool = ModItems.TIANGONG.toStack();

        // 1. AUTO mining abilities follow mining() independently of use(); axe disables shield.
        tool.set(ModDataComponents.TIANGONG, new ToolSettings(Form.AUTO,
                List.of(Form.PICK, Form.AXE, Form.SWORD), List.of(Form.SHEARS), 2, 0, List.of()));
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
        var chest = ModItems.CELESTWEAVE_CORE.toStack();
        var matrix = ModItems.CELESTWEAVE_SUBMODULE_MATRIX_SHIELD.toStack();
        var multi = ModItems.CELESTWEAVE_SUBMODULE_MULTIDIMENSIONAL_PROTECTION.toStack();
        helper.assertTrue(CelestweaveArmorState.installOneModule(chest, lookup, matrix), "install physical matrix shield");
        var chestSetup = new PhaseProfile.Setup(ToolSettings.DEFAULT,
                Map.of(PhaseResolver.id(matrix), 1), Map.of(), RailgunSettings.DEFAULT);
        var physicalCheck = PhaseResolver.resolve(lookup, Gear.CHEST, chest, chestSetup, List.of(), ItemEnchantments.EMPTY);
        helper.assertTrue(physicalCheck.missing().isEmpty(), "physical module satisfies preset: " + physicalCheck.missing());

        var boundChest = ModItems.CELESTWEAVE_CORE.toStack();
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

        // 4. PhaseSession.attach pre-validates missing phase module and full inventory without confirming.
        var stationPos = new BlockPos(1, 2, 1);
        helper.setBlock(stationPos, ModBlocks.PHASE_DEVICE_WORKBENCH.get());
        var station = (OverloadDeviceWorkbenchBlockEntity) level.getBlockEntity(helper.absolutePos(stationPos));
        player.setPos(helper.absolutePos(stationPos).above().getCenter());
        var freshTool = ModItems.TIANGONG.toStack();
        station.getDeviceInventory().setItemDirect(0, freshTool);
        var stationSession = new PhaseSession(player, station, false);
        stationSession.context = new PhaseActions(player, stationSession.owner, stationSession.bank(), false);
        stationSession.context.stationDevice(Gear.TOOL, freshTool);
        player.getInventory().clearContent();
        helper.assertTrue(!stationSession.attach(Gear.TOOL) && stationSession.confirm.isEmpty()
                && stationSession.status.toString().contains("ae2lt.phase.phase_module_missing"),
                "missing phase module fails before confirm: " + stationSession.status);

        freshTool.set(ModDataComponents.PHASE_OWNER, stationSession.owner);
        for (int i = 0; i < player.getInventory().items.size(); i++) {
            player.getInventory().items.set(i, new ItemStack(Items.STONE, 64));
        }
        helper.assertTrue(!stationSession.attach(Gear.TOOL) && stationSession.confirm.isEmpty()
                && stationSession.status.toString().contains("ae2lt.phase.workbench.no_room"),
                "full inventory detach fails before confirm: " + stationSession.status);
        player.getInventory().clearContent();

        // 5. Shift + shortcut force-applies incomplete phase; preset menu cycles icon and toggles includeForm.
        var boundTool = ModItems.TIANGONG.toStack();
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
                .filter(r -> r.page() == PhasePackets.Page.PRESETS && r.section().equals("saved")).findFirst().orElseThrow();
        var toggleBtn = refreshedRow.buttons().stream().filter(b -> b.label().equals("toggle_form_on")).findFirst().orElseThrow();
        helper.assertTrue(cfgSession.actions.get(toggleBtn.action()).test(
                new PhasePackets.Request(PhasePackets.START, toggleBtn.action(), false, "", toggleBtn.position()))
                && !personalProfile.presets.getFirst().includeForm(), "toggle_form switches includeForm");

        // 6. DeviceHub chargedSplash edit survives PhaseRuntime.refresh without rollback.
        var railgun = ModItems.ELECTROMAGNETIC_RAILGUN.toStack();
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
