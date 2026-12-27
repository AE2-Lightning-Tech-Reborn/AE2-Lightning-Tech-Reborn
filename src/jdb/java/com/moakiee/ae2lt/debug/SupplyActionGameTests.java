package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.ids.AEComponents;
import appeng.api.networking.security.IActionSource;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.MEStorage;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.menu.locator.MenuLocators;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWctIntegration;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWirelessIngredientSource;
import com.moakiee.ae2lt.item.OverloadedFilterComponentItem;
import com.moakiee.ae2lt.logic.tianshu.terminal.PersonalSupply;
import com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import de.mari_023.ae2wtlib.api.gui.AE2wtlibSlotSemantics;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import java.util.UUID;
import java.util.function.BiConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("ae2lt")
@PrefixGameTestTemplate(false)
public final class SupplyActionGameTests {
    private static final BlockPos BASE = new BlockPos(2, 2, 2);

    private static final class Tester extends FakePlayer {
        Tester(ServerLevel level) {
            super(level, new GameProfile(UUID.randomUUID(), "SupplyActions"));
            setGameMode(GameType.SURVIVAL);
        }

        @Override public boolean isInvulnerableTo(DamageSource source) { return false; }

        void endSpawnGrace() {
            try {
                var field = ServerPlayer.class.getDeclaredField("spawnInvulnerableTime");
                field.setAccessible(true);
                field.setInt(this, 0);
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError(failure);
            }
        }

        void finishFood() { completeUsingItem(); }

        void useHand() { gameMode.useItem(this, serverLevel(), getMainHandItem(), InteractionHand.MAIN_HAND); }
    }

    private static void check(boolean success, String reason) {
        if (!success) throw new AssertionError(reason);
    }

    private static void seed(MEStorage storage, Item item, int amount) {
        check(storage.insert(AEItemKey.of(item), amount, Actionable.MODULATE, IActionSource.empty()) == amount, "seed " + item);
    }

    private static long stock(MEStorage storage, Item item) {
        return storage.extract(AEItemKey.of(item), 1000, Actionable.SIMULATE, IActionSource.empty());
    }

    private static void fixture(GameTestHelper helper, BiConsumer<Tester, PersonalSupply.Access> scenario) {
        var level = helper.getLevel();
        var point = helper.absolutePos(BASE.north());
        helper.setBlock(BASE.below(), AEBlocks.CREATIVE_ENERGY_CELL.block());
        helper.setBlock(BASE.north(), AEBlocks.WIRELESS_ACCESS_POINT.block());
        helper.setBlock(BASE.east(), AEBlocks.DRIVE.block());
        PartHelper.setPart(level, helper.absolutePos(BASE), null, null, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
        var drive = (DriveBlockEntity) level.getBlockEntity(helper.absolutePos(BASE.east()));
        drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_1K.stack());
        var wap = (WirelessAccessPointBlockEntity) level.getBlockEntity(point);
        var player = new Tester(level);
        player.setPos(point.getX() + 0.5, point.getY() + 1, point.getZ() + 0.5);
        var terminal = new ItemStack(ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get());
        terminal.set(AEComponents.STORED_ENERGY, 1_000_000.0);
        terminal.set(AEComponents.WIRELESS_LINK_TARGET, GlobalPos.of(level.dimension(), point));
        player.getInventory().setItem(0, terminal);
        helper.startSequence().thenWaitUntil(() -> helper.assertTrue(wap.getMainNode().isActive() && drive.getMainNode().isActive(), "grid"))
                .thenExecute(() -> {
                    var host = TianshuWirelessIngredientSource.open(player, MenuLocators.forInventorySlot(0));
                    check(host != null, "terminal");
                    var menu = ModList.get().isLoaded("ae2wtlib")
                            ? TianshuWctIntegration.createMenu(18, player.getInventory(), host)
                            : new TianshuWirelessCraftingTermMenu(18, player.getInventory(), host);
                    player.containerMenu = menu;
                    menu.broadcastChanges();
                    var access = menu.supplyAccess();
                    check(access != null && access.wireless(), "wireless");
                    scenario.accept(player, access);
                }).thenSucceed();
    }

    private static void enable(Tester player, PersonalSupply.Access access, int version) {
        PersonalSupply.edit(access, new PersonalSupply.Edit("enable", -1, 0, 0, 0, 0, 0, version), 0);
        player.containerMenu.removed(player);
        player.containerMenu = player.inventoryMenu;
        check(PersonalSupply.watching(player), "live grant");
    }

    private static void enableClicks(Tester player) {
        new ServerGamePacketListenerImpl(player.serverLevel().getServer(), new Connection(PacketFlow.SERVERBOUND), player,
                CommonListenerCookie.createInitial(player.getGameProfile(), false)) {
            @Override public void send(Packet<?> packet) {}
        };
    }

    private static void click(Tester player, int index, ClickType type, boolean fullSync) {
        var menu = player.containerMenu;
        int slot = index == Inventory.SLOT_OFFHAND && menu instanceof TianshuWirelessCraftingTermMenu wireless
                ? wireless.getSlots(AE2wtlibSlotSemantics.OFFHAND).getFirst().index
                : menu.findSlot(player.getInventory(), index).orElseThrow();
        int state = menu.getStateId() + (fullSync ? 1 : 0);
        player.connection.handleContainerClick(new ServerboundContainerClickPacket(menu.containerId, state, slot, 0,
                type, ItemStack.EMPTY, new Int2ObjectOpenHashMap<>()));
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void immediateMouseSupply(GameTestHelper helper) {
        fixture(helper, (player, access) -> {
            enableClicks(player);
            var inventory = player.getInventory();
            var menu = (TianshuWirelessCraftingTermMenu) player.containerMenu;
            seed(access.storage(), Items.IRON_INGOT, 96);
            inventory.setItem(9, new ItemStack(Items.IRON_INGOT, 32));
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", 9, 16, 32, 48, 19, 0, 0, 1L << 9, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("enable", -1, 0, 0, 0, 0, 0, 1), 0);
            player.tickCount = 1;
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            long tick = player.level().getGameTime();
            click(player, 9, ClickType.PICKUP, false);
            check(menu.getCarried().getCount() == 32 && inventory.getItem(9).getCount() == 32
                    && stock(access.storage(), Items.IRON_INGOT) == 64, "refill before click returns with cursor occupied");
            click(player, 9, ClickType.PICKUP, true);
            check(menu.getCarried().isEmpty() && inventory.getItem(9).getCount() == 32
                    && stock(access.storage(), Items.IRON_INGOT) == 96, "deposit on full-state click");
            click(player, 9, ClickType.QUICK_MOVE, false);
            check(menu.getCarried().isEmpty() && inventory.getItem(9).getCount() == 32
                    && stock(access.storage(), Items.IRON_INGOT) == 96, "manual deposit does not pause refill");
            menu.removed(player);
            player.containerMenu = player.inventoryMenu;
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            click(player, 9, ClickType.PICKUP, false);
            check(player.inventoryMenu.getCarried().getCount() == 32 && inventory.getItem(9).getCount() == 32
                    && stock(access.storage(), Items.IRON_INGOT) == 64 && tick == player.level().getGameTime(),
                    "vanilla inventory click in the same tick");
        });
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void immediateOffhandShiftClick(GameTestHelper helper) {
        fixture(helper, (player, access) -> {
            enableClicks(player);
            seed(access.storage(), Items.OAK_PLANKS, 128);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.OAK_PLANKS, 32));
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", Inventory.SLOT_OFFHAND, 16, 32, 48, 19, 0, 0,
                    1L << Inventory.SLOT_OFFHAND, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("enable", -1, 0, 0, 0, 0, 0, 1), 0);
            player.tickCount = 1;
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            if (ModList.get().isLoaded("ae2wtlib")) checkOffhandShift(player, access.storage(), "WTLib");
            player.containerMenu.removed(player);
            player.containerMenu = player.inventoryMenu;
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            checkOffhandShift(player, access.storage(), "vanilla");
        });
    }

    private static void checkOffhandShift(Tester player, MEStorage storage, String label) {
        for (int attempt = 0; attempt < 2; attempt++) {
            int before = player.getInventory().countItem(Items.OAK_PLANKS);
            click(player, Inventory.SLOT_OFFHAND, ClickType.QUICK_MOVE, attempt == 1);
            int count = player.getInventory().countItem(Items.OAK_PLANKS);
            var offhand = player.getOffhandItem();
            long stored = stock(storage, Items.OAK_PLANKS);
            check(offhand.is(Items.OAK_PLANKS) && offhand.getCount() == 32 && count == before + 32
                    && stored + count == 160 && player.containerMenu.getCarried().isEmpty(),
                    label + " quick move " + attempt + ": offhand=" + offhand + " inventory=" + count + " ME=" + stored);
        }
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void tenTotemsOneTick(GameTestHelper helper) {
        fixture(helper, (player, access) -> {
            player.endSpawnGrace();
            seed(access.storage(), Items.TOTEM_OF_UNDYING, 10);
            player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.TOTEM_OF_UNDYING));
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", 40, 1, 1, 1, 17, 0, 0, 1L << 40, ""), 0);
            enable(player, access, 1);
            long tick = player.level().getGameTime();
            for (int hit = 1; hit <= 10; hit++) {
                player.hurt(player.damageSources().generic(), 100.0F * hit);
                check(player.isAlive() && player.getHealth() == 1 && player.getOffhandItem().is(Items.TOTEM_OF_UNDYING), "offhand hit " + hit);
                check(stock(access.storage(), Items.TOTEM_OF_UNDYING) == 10 - hit && tick == player.level().getGameTime(), "accounting hit " + hit);
            }
            player.hurt(player.damageSources().generic(), 1100.0F);
            check(player.getOffhandItem().isEmpty() && player.isAlive(), "no refill without stock");
            System.out.println("TIANSHU_WORKSTATION_PASS 10 synchronous totem refills in tick " + tick + ", empty on 11th use");
        });
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void refillOnActualUse(GameTestHelper helper) {
        fixture(helper, (player, access) -> {
            var inventory = player.getInventory();
            var storage = access.storage();
            seed(storage, Items.SNOWBALL, 95);
            seed(storage, Items.BREAD, 64);
            seed(storage, Items.COBBLESTONE, 64);
            PersonalSupply.edit(access, new PersonalSupply.Edit("regular", -1, 0, 0, 0, 0, 0, 0), 0);
            enable(player, access, 1);
            inventory.selected = 1;
            inventory.setItem(1, new ItemStack(Items.SNOWBALL, 2));
            inventory.setItem(9, new ItemStack(Items.SNOWBALL));
            player.useHand();
            check(player.getMainHandItem().getCount() == 1 && !inventory.getItem(9).isEmpty(), "only on empty");
            player.useHand();
            check(player.getMainHandItem().getCount() == 1 && inventory.getItem(9).isEmpty() && stock(storage, Items.SNOWBALL) == 95, "backpack first");
            player.useHand();
            check(player.getMainHandItem().getCount() == 16 && stock(storage, Items.SNOWBALL) == 79, "snowball ME");
            inventory.setItem(10, inventory.removeItemNoUpdate(1));
            player.inventoryMenu.broadcastChanges();
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            check(player.getMainHandItem().isEmpty() && stock(storage, Items.SNOWBALL) == 79, "manual move");
            var floor = BASE.south().below();
            helper.setBlock(floor, Blocks.STONE);
            var pos = helper.absolutePos(floor);
            var hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
            inventory.setItem(1, new ItemStack(Items.COBBLESTONE));
            player.gameMode.useItemOn(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            check(player.level().getBlockState(pos.above()).is(Blocks.COBBLESTONE) && player.getMainHandItem().getCount() == 64, "placed last block");
            inventory.setItem(1, new ItemStack(Items.BREAD));
            player.getFoodData().setFoodLevel(8);
            player.useHand();
            check(player.isUsingItem() && stock(storage, Items.BREAD) == 64, "eat start");
            player.finishFood();
            check(player.getMainHandItem().is(Items.BREAD) && player.getMainHandItem().getCount() == 64, "eat finish");
            System.out.println("TIANSHU_WORKSTATION_PASS regular refill after use, placement, eating and manual move guard");
        });
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void exactAndFuzzyReturnActualKey(GameTestHelper helper) {
        fixture(helper, (player, access) -> {
            var inventory = player.getInventory();
            var named = new ItemStack(Items.IRON_INGOT, 12);
            named.set(net.minecraft.core.component.DataComponents.CUSTOM_NAME, net.minecraft.network.chat.Component.literal("Supply"));
            var exact = AEItemKey.of(named);
            inventory.setItem(9, named);
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", -3, 0, 4, 8, 18, 0, 0, 512, "i:minecraft:iron_ingot"), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("once", -1, 0, 0, 0, 0, 0, 1), 0);
            check(inventory.getItem(9).getCount() == 12, "exact rule cannot match a named variant");
            PersonalSupply.edit(access, new PersonalSupply.Edit("update", -1, 0, 4, 8, 50, 0, 2, 512, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("once", -1, 0, 0, 0, 0, 0, 3), 0);
            check(inventory.getItem(9).getCount() == 4 && exact.matches(inventory.getItem(9))
                    && access.storage().extract(exact, 16, Actionable.SIMULATE, access.source()) == 8
                    && stock(access.storage(), Items.IRON_INGOT) == 0, "fuzzy deposit preserves the actual components");
        });
    }

    @GameTest(template = "lt_empty", timeoutTicks = 140)
    public static void independentMasksAndFilterPriority(GameTestHelper helper) {
        fixture(helper, (player, access) -> {
            var inventory = player.getInventory();
            var storage = access.storage();
            seed(storage, Items.ARROW, 80);
            inventory.setItem(9, new ItemStack(Items.ARROW, 2));
            inventory.setItem(13, new ItemStack(Items.ARROW, 4));
            inventory.setItem(14, new ItemStack(Items.ARROW, 6));
            var marker = new ItemStack(ModItems.OVERLOADED_FILTER_COMPONENT.get());
            ((OverloadedFilterComponentItem) marker.getItem()).getConfigInventory(marker).setStack(0, new GenericStack(AEItemKey.of(Items.ARROW), 1));
            inventory.setItem(15, marker);
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", 9, 8, 12, 16, 19, 0, 0, 1L << 9, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", 9, 10, 10, 10, 81, 0, 1, 3L << 10, ""), 0);
            PersonalSupply.edit(access, new PersonalSupply.Edit("item", 15, 0, 0, 0, 18, 0, 2, 31L << 9, ""), 0);
            enable(player, access, 3);
            player.tickCount = 1;
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            check(inventory.getItem(9).getCount() == 12 && inventory.getItem(10).getCount() == 10 && inventory.getItem(11).getCount() == 10, "per-slot and aggregate masks");
            check(inventory.getItem(13).isEmpty() && inventory.getItem(14).getCount() == 6 && inventory.getItem(15) == marker, "filter cannot steal reserved stacks");
            check(stock(storage, Items.ARROW) == 54, "network balance");
            player.inventoryMenu.broadcastChanges();
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            inventory.getItem(10).shrink(8);
            player.inventoryMenu.broadcastChanges();
            PersonalSupply.tick(new PlayerTickEvent.Post(player));
            check(inventory.getItem(10).getCount() == 10 && stock(storage, Items.ARROW) == 46, "slot change without audit");
        });
    }
}
