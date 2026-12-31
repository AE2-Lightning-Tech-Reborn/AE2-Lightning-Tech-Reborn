package com.moakiee.ae2lt.debug;

import java.util.List;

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
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ProviderMode;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity.ReturnMode;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.logic.VacuumArea;
import com.moakiee.ae2lt.logic.VacuumCollector;
import com.moakiee.ae2lt.blockentity.ExtendedOverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.item.ExtendedOverloadedPatternProviderUpgradeItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Exercise the real AE2 grid ticker, import toggle and machine capabilities. */
@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class ProviderReturnFilterGameTests {
    private static final BlockPos POS = new BlockPos(2, 2, 2);

    @GameTest(template = "wireless_io_empty", timeoutTicks = 220)
    public static void adjacentUnfilteredReturnWorksWithoutPatterns(GameTestHelper helper) {
        checkUnfiltered(helper, false);
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 220)
    public static void wirelessUnfilteredReturnWorksWithoutPatterns(GameTestHelper helper) {
        checkUnfiltered(helper, true);
    }

    private static void checkUnfiltered(GameTestHelper helper, boolean wireless) {
        var fixture = fixture(helper, wireless);
        fixture.provider.setReturnMode(ReturnMode.AUTO);
        helper.runAfterDelay(40, () -> {
            helper.assertTrue(fixture.provider.getMainNode().isActive(), "provider must be active");
            fill(fixture.inventory);
        });
        helper.runAfterDelay(180, () -> {
            assertDrained(helper, fixture);
            helper.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 180)
    public static void disablingFilterWakesAnEmptyPatternProvider(GameTestHelper helper) {
        var fixture = fixture(helper, false);
        fixture.provider.setFilteredImport(true);
        fixture.provider.setReturnMode(ReturnMode.AUTO);
        helper.runAfterDelay(40, () -> fill(fixture.inventory));
        helper.runAfterDelay(80, () -> {
            helper.assertTrue(stored(fixture.provider, Items.STONE) == 0
                    && fixture.inventory.getItem(0).getCount() == 32,
                    "enabled filter without patterns must leave inventory untouched");
            fixture.provider.setFilteredImport(false);
        });
        helper.runAfterDelay(140, () -> {
            assertDrained(helper, fixture);
            helper.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 230)
    public static void enabledFilterPreservesByproductsUntilDisabled(GameTestHelper helper) {
        var fixture = fixture(helper, true);
        fixture.provider.setFilteredImport(true);
        fixture.provider.setReturnMode(ReturnMode.AUTO);
        helper.runAfterDelay(40, () -> {
            var pattern = PatternDetailsHelper.encodeProcessingPattern(
                    List.of(new GenericStack(AEItemKey.of(Items.COBBLESTONE), 1)),
                    List.of(new GenericStack(AEItemKey.of(Items.STONE), 1)));
            fixture.provider.getExposedPatternInventory().setItemDirect(0, pattern);
            fill(fixture.inventory);
        });
        helper.runAfterDelay(120, () -> {
            helper.assertTrue(stored(fixture.provider, Items.STONE) == 32,
                    "listed output must return to ME storage");
            helper.assertTrue(stored(fixture.provider, Items.DIRT) == 0
                    && fixture.inventory.getItem(1).getCount() == 17,
                    "filtered return must preserve unlisted byproduct");
            fixture.provider.setFilteredImport(false);
        });
        helper.runAfterDelay(190, () -> {
            assertDrained(helper, fixture);
            helper.succeed();
        });
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 60)
    public static void sharedProviderUpgradeSlots(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get());
        OverloadedPatternProviderBlockEntity provider = h.getBlockEntity(POS);
        var registries = h.getLevel().registryAccess();
        var induction = com.moakiee.ae2lt.logic.energy.AppFluxBridge.getInductionCard();
        if (induction != null) {
            h.assertTrue(provider.getUpgrades().addItems(new ItemStack(induction)).isEmpty(), "install induction");
        }
        var card = new ItemStack(ModItems.VACUUM_CARD.get());
        var upgrades = provider.getUpgrades();
        h.assertTrue(upgrades.size() == OverloadedPatternProviderBlockEntity.UPGRADE_SLOTS, "shared upgrade slots");
        h.assertTrue(upgrades.insertItem(1, card.copy(), false).isEmpty(), "install vacuum card");
        var saved = provider.saveWithFullMetadata(registries);
        upgrades.clear();
        provider.loadWithComponents(saved, registries);
        h.assertTrue(ItemStack.matches(card, upgrades.getStackInSlot(1)), "vacuum card retained");
        h.assertTrue(induction == null || upgrades.isInstalled(induction), "induction card retained");
        h.assertTrue(provider.hasVacuum() && !upgrades.isItemValid(2, card), "no duplicate vacuum cards");
        h.assertTrue(saved.contains("upgrades"), "standard upgrades persisted");
        h.succeed();
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 60)
    public static void vacuumSlotSurvivesProviderUpgrade(GameTestHelper h) {
        h.setBlock(POS, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get());
        var level = h.getLevel();
        OverloadedPatternProviderBlockEntity provider = h.getBlockEntity(POS);
        var card = new ItemStack(ModItems.VACUUM_CARD.get());
        card.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("slot"));
        h.assertTrue(provider.getUpgrades().insertItem(3, card.copy(), false).isEmpty(), "card placement");
        provider.vacuum.action(VacuumCollector.SHOW);
        provider.vacuum.action(VacuumCollector.step(5, -5));
        long expected = provider.vacuum.status(false, false);
        var upgrade = (ExtendedOverloadedPatternProviderUpgradeItem) ModItems.EXTENDED_OVERLOADED_PATTERN_PROVIDER_UPGRADE.get();
        upgrade.upgrade(level, provider.getBlockPos(), new ItemStack(upgrade));
        ExtendedOverloadedPatternProviderBlockEntity extended = h.getBlockEntity(POS);
        h.assertTrue(extended.hasVacuum() && extended.vacuum.status(false, false) == expected,
                "provider upgrade preserves vacuum area, display and slot");
        var drops = new java.util.ArrayList<ItemStack>();
        extended.addAdditionalDrops(level, extended.getBlockPos(), drops);
        h.assertTrue(drops.stream().filter(stack -> ItemStack.matches(stack, card)).count() == 1,
                "one card with components intact");
        extended.clearContent();
        drops.clear();
        extended.addAdditionalDrops(level, extended.getBlockPos(), drops);
        h.assertTrue(!extended.hasVacuum() && drops.stream().noneMatch(stack -> stack.is(ModItems.VACUUM_CARD.get())),
                "cleared slot cannot drop twice");
        h.succeed();
    }

    @GameTest(template = "wireless_io_empty", timeoutTicks = 130)
    public static void vacuumReturnsUnlockOnlyAcceptedProducts(GameTestHelper h) {
        var fixture=fixture(h,false);
        var provider=fixture.provider;
        var level=h.getLevel();
        var pos=provider.getBlockPos();
        provider.setReturnMode(ReturnMode.OFF);
        provider.setFilteredImport(true);
        var item=AEItemKey.of(Items.IRON_INGOT);
        java.util.function.IntConsumer drop=n->{
            var entity=new net.minecraft.world.entity.item.ItemEntity(level,pos.getX()+0.5,pos.getY()+1.25,
                    pos.getZ()+0.5,new ItemStack(Items.IRON_INGOT,n));
            entity.setNoPickUpDelay();
            level.addFreshEntity(entity);
        };
        h.runAfterDelay(30,()->{
            h.assertTrue(!provider.vacuumAllows(item),"empty provider filter");
            var cards=provider.getUpgrades();
            h.assertTrue(!cards.isItemValid(0,new ItemStack(Items.DIRT)),"reject non-card");
            var extra=cards.addItems(new ItemStack(ModItems.VACUUM_CARD.get(),2));
            h.assertTrue(provider.hasVacuum() && extra.getCount()==1,"one vacuum card per provider");
            var pattern=PatternDetailsHelper.encodeProcessingPattern(List.of(new GenericStack(AEItemKey.of(Items.DIRT),1)),
                    List.of(new GenericStack(item,8)));
            provider.getExposedPatternInventory().setItemDirect(0,pattern);
            var logic=provider.getLogic();
            logic.updatePatterns();
            logic.getConfigManager().putSetting(appeng.api.config.Settings.LOCK_CRAFTING_MODE,appeng.api.config.LockCraftingMode.LOCK_UNTIL_RESULT);
            ((com.moakiee.ae2lt.mixin.PatternProviderLogicAccessor)logic).invokeOnPushPatternSuccess(logic.getAvailablePatterns().getFirst());
            h.assertTrue(logic.getUnlockStack().amount()==8 && provider.vacuumAllows(item),"waiting for eight");
            h.assertTrue(!provider.vacuumAllows(AEItemKey.of(Items.DIRT)),"reject other items");
            for (int axis = 0; axis < 3; axis++) {
                provider.vacuum.action(VacuumCollector.step(axis, 5 - VacuumArea.DEFAULT.value(axis)));
            }
            drop.accept(3);
        });
        h.runAfterDelay(64,()->{
            h.assertTrue(provider.getLogic().getUnlockStack().amount()==5 && stored(provider,Items.IRON_INGOT)==3,"three credited");
            provider.setFilteredImport(false);
            drop.accept(6);
        });
        h.runAfterDelay(104,()->{
            h.assertTrue(provider.getLogic().getUnlockStack()==null && stored(provider,Items.IRON_INGOT)==9,"unlocked and excess stored");
            h.succeed();
        });
    }

    private static Fixture fixture(GameTestHelper helper, boolean wireless) {
        helper.setBlock(POS.east(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(POS, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState()
                .setValue(PatternProviderBlock.PUSH_DIRECTION, PushDirection.SOUTH));
        helper.setBlock(POS.west(), AEBlocks.DRIVE.block());
        var drive = (DriveBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(POS.west()));
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var provider = (OverloadedPatternProviderBlockEntity) helper.getLevel()
                .getBlockEntity(helper.absolutePos(POS));
        var machinePos = wireless ? POS.offset(4, 0, 0) : POS.south();
        helper.setBlock(machinePos, Blocks.BARREL);
        if (wireless) {
            provider.setProviderMode(ProviderMode.WIRELESS);
            helper.assertTrue(provider.addOrUpdateConnection(helper.getLevel().dimension(),
                    helper.absolutePos(machinePos), Direction.NORTH), "wireless target must bind");
        }
        return new Fixture(provider, (Container) helper.getLevel().getBlockEntity(helper.absolutePos(machinePos)));
    }

    private static void fill(Container inventory) {
        inventory.setItem(0, new ItemStack(Items.STONE, 32));
        inventory.setItem(1, new ItemStack(Items.DIRT, 17));
        inventory.setChanged();
    }

    private static void assertDrained(GameTestHelper helper, Fixture fixture) {
        helper.assertTrue(fixture.inventory.isEmpty(), "machine inventory must be empty");
        long stone = stored(fixture.provider, Items.STONE);
        long dirt = stored(fixture.provider, Items.DIRT);
        var drive = (DriveBlockEntity) helper.getLevel().getBlockEntity(helper.absolutePos(POS.west()));
        helper.assertTrue(stone == 32 && dirt == 17, "both exact quantities must reach ME storage: stone="
                + stone + ", dirt=" + dirt + ", cell=" + drive.getInternalInventory().getStackInSlot(0));
    }

    private static long stored(OverloadedPatternProviderBlockEntity provider, Item item) {
        return provider.getMainNode().getGrid().getStorageService().getInventory()
                .extract(AEItemKey.of(item), Long.MAX_VALUE, Actionable.SIMULATE, IActionSource.empty());
    }

    private record Fixture(OverloadedPatternProviderBlockEntity provider, Container inventory) {}
}
