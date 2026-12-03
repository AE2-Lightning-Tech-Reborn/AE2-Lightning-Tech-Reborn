// Separate JPMS package because these dev-only classes also run in a standalone fixture jar.
package ltinteractionqa.server;

import java.util.UUID;

import appeng.api.config.Actionable;
import appeng.api.features.GridLinkables;
import appeng.api.implementations.items.IAEItemPowerStorage;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.api.storage.StorageCells;
import appeng.api.upgrades.IUpgradeableItem;
import appeng.api.upgrades.Upgrades;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.blockentity.grid.AENetworkBlockEntity;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.menu.locator.MenuLocators;
import com.moakiee.ae2lt.integration.ae2wtlib.Ae2wtlibIntegration;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuWTMenuHost;
import com.moakiee.ae2lt.menu.TianshuMagnetConfigMenu;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import de.mari_023.ae2wtlib.AE2wtlib;
import de.mari_023.ae2wtlib.AE2wtlibEvents;
import de.mari_023.ae2wtlib.terminal.ItemWT;
import de.mari_023.ae2wtlib.wct.CraftingTerminalHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetHandler;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import de.mari_023.ae2wtlib.wut.WUTHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraftforge.common.util.FakePlayerFactory;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;

/** Calls real WTLib handlers and config inventories; no replacement extraction or magnet model. */
@GameTestHolder("ae2lt_terminal_interaction")
@PrefixGameTestTemplate(false)
public final class TianshuWirelessInteractionGameTests {
    private TianshuWirelessInteractionGameTests() { }

    public record Fixture(ServerPlayer player, BlockPos base) { }

    public static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    @GameTest(templateNamespace = "ae2lt_jei_supply", template = "empty", timeoutTicks = 200)
    public static void nativeWirelessInteractions(GameTestHelper helper) {
        var fixture = prepare(helper.getLevel(), helper.absolutePos(new BlockPos(2, 2, 2)));
        helper.runAfterDelay(50, () -> {
            verify(fixture);
            helper.succeed();
        });
    }

    /** Also consumed by the opt-in real-client probe after actual server ticks have elapsed. */
    public static Fixture prepare(ServerLevel level, BlockPos base) {
        var player = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "TianshuWTQA"));
        player.setGameMode(GameType.SURVIVAL);
        require(!player.isCreative(), "server handler fixture uses survival permissions");
        for (var pos : new BlockPos[]{base, base.east(), base.north()}) {
            require(level.isEmptyBlock(pos), "fixture cannot overwrite blocks at " + pos);
        }
        level.setBlockAndUpdate(base, AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
        level.setBlockAndUpdate(base.east(), AEBlocks.DRIVE.block().defaultBlockState());
        level.setBlockAndUpdate(base.north(), AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
        var cell = AEItems.ITEM_CELL_1K.stack();
        var storage = StorageCells.getCellInventory(cell, null);
        require(storage != null, "real native storage cell");
        require(storage.insert(AEItemKey.of(Items.STONE), 128, Actionable.MODULATE,
                IActionSource.ofPlayer(player)) == 128, "fixture material insertion");
        storage.persist();
        ((DriveBlockEntity) level.getBlockEntity(base.east())).getInternalInventory().setItemDirect(0, cell);
        for (var pos : new BlockPos[]{base, base.east(), base.north()}) {
            // Inventory block entities need not inherit AENetworkBlockEntity.
            if (level.getBlockEntity(pos) instanceof AENetworkBlockEntity network) {
                network.getMainNode().setOwningPlayer(player);
            }
        }
        player.setPos(base.getX() + .5, base.getY() + 1, base.getZ() + .5);
        return new Fixture(player, base);
    }

    public static ItemStack terminal(Fixture fixture, boolean universal, boolean crafting) {
        ItemStack stack = universal ? new ItemStack(AE2wtlib.UNIVERSAL_TERMINAL)
                : crafting ? AEItems.WIRELESS_CRAFTING_TERMINAL.stack()
                : new ItemStack(ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get());
        if (universal) {
            stack.getOrCreateTag().putBoolean(crafting ? "crafting" : Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME, true);
            stack.getOrCreateTag().putString("currentTerminal",
                    crafting ? "crafting" : Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME);
        }
        var handler = GridLinkables.get(stack.getItem());
        require(handler != null && handler.canLink(stack), "registered native link handler");
        handler.link(stack, GlobalPos.of(fixture.player().level().dimension(), fixture.base().north()));
        var power = (IAEItemPowerStorage) stack.getItem();
        power.injectAEPower(stack, power.getAEMaxPower(stack), Actionable.MODULATE);
        return stack;
    }

    private static void installMagnet(ItemStack stack) {
        var upgrades = ((IUpgradeableItem) stack.getItem()).getUpgrades(stack);
        require(upgrades.addItems(new ItemStack(AE2wtlib.MAGNET_CARD)).isEmpty(), "native card installation");
        MagnetHandler.saveMagnetMode(stack, MagnetMode.PICKUP_INVENTORY);
    }

    private static void reset(ServerPlayer player) {
        CraftingTerminalHandler.removePlayer(player);
        player.getInventory().clearContent();
    }

    public static void verify(Fixture fixture) {
        var player = fixture.player();
        require(Upgrades.getMaxInstallable(AE2wtlib.MAGNET_CARD,
                ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get()) == 1, "standalone magnet registration");
        try {
            // Compare real native pick-block extraction in all three supported item forms.
            for (int variant = 0; variant < 3; variant++) {
                reset(player);
                var stack = terminal(fixture, variant == 2, variant == 0);
                player.getInventory().setItem(5, stack);
                ItemWT.setBoolean(stack, true, "pick_block");
                var nativeHandler = CraftingTerminalHandler.getCraftingTerminalHandler(player);
                require(nativeHandler.getCraftingTerminal() == stack, "native handler selected variant " + variant);
                require(nativeHandler.inRange() && nativeHandler.getTargetGrid() != null, "real powered wireless route");
                require(WUTHandler.getItemStackFromLocator(player, nativeHandler.getLocator()) == stack,
                        "locator belongs to selected real item");
                var drive = (DriveBlockEntity) player.serverLevel().getBlockEntity(fixture.base().east());
                var backing = drive.getCellInventory(0);
                require(backing != null, "fixture drive has mounted the actual cell");
                long before = backing.extract(AEItemKey.of(Items.STONE), Long.MAX_VALUE,
                        Actionable.SIMULATE, IActionSource.ofPlayer(player));
                AE2wtlibEvents.pickBlock(player, new ItemStack(Items.STONE));
                int received = player.getInventory().items.stream().filter(s -> s.is(Items.STONE))
                        .mapToInt(ItemStack::getCount).sum();
                long after = backing.extract(AEItemKey.of(Items.STONE), Long.MAX_VALUE,
                        Actionable.SIMULATE, IActionSource.ofPlayer(player));
                System.out.println("LT_NATIVE_PICK variant=" + variant + " before=" + before
                        + " after=" + after + " received=" + received);
                require(received > 0 && before - after == received, "native extraction conservation variant="
                        + variant + " before=" + before + " after=" + after + " received=" + received);
                ItemWT.setBoolean(stack, false, "pick_block");
                AE2wtlibEvents.pickBlock(player, new ItemStack(Items.STONE));
                require(backing.extract(AEItemKey.of(Items.STONE), Long.MAX_VALUE, Actionable.SIMULATE,
                        IActionSource.ofPlayer(player)) == after, "native pick switch off");
            }

            reset(player);
            var nativeWct = terminal(fixture, false, true);
            var tianshu = terminal(fixture, true, false);
            player.getInventory().setItem(1, nativeWct);
            player.getInventory().setItem(5, tianshu);
            var global = CraftingTerminalHandler.getCraftingTerminalHandler(player);
            require(global.getCraftingTerminal() == nativeWct, "native WCT priority is retained");
            nativeWct.getOrCreateTag().remove("accessPoint");
            global.invalidateCache();
            require(global.getCraftingTerminal() == nativeWct && !global.inRange(),
                    "unlinked native choice must not fall back to connected Tianshu");

            reset(player);
            tianshu = terminal(fixture, true, false);
            player.getInventory().setItem(5, tianshu);
            global = CraftingTerminalHandler.getCraftingTerminalHandler(player);
            require(global.getCraftingTerminal() == tianshu, "cache LT fallback");
            var replacedFallback = tianshu.copy();
            player.getInventory().setItem(5, replacedFallback);
            require(global.inRange() && global.getCraftingTerminal() == replacedFallback
                    && player.getInventory().getItem(5) == replacedFallback,
                    "LT cache relocalizes same-NBT replacement before native host validity");
            tianshu = replacedFallback;
            tianshu.getOrCreateTag().remove(Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME);
            require(global.getCraftingTerminal().isEmpty(), "module removal invalidates LT-origin cache");

            reset(player);
            tianshu = terminal(fixture, false, false);
            player.getInventory().setItem(0, tianshu);
            global = CraftingTerminalHandler.getCraftingTerminalHandler(player);
            require(global.getCraftingTerminal() == tianshu, "warm Tianshu fallback before native arrival");
            nativeWct = terminal(fixture, false, true);
            player.getInventory().setItem(1, nativeWct);
            require(global.getCraftingTerminal() == nativeWct, "new native WCT takes over a warm Tianshu fallback");

            verifyCachedTerminalHandoffs(fixture);

            reset(player);
            nativeWct = terminal(fixture, false, true);
            tianshu = terminal(fixture, false, false);
            player.getInventory().setItem(1, nativeWct);
            player.getInventory().setItem(5, tianshu);
            installMagnet(tianshu);
            global = CraftingTerminalHandler.getCraftingTerminalHandler(player);
            require(global.getCraftingTerminal() == nativeWct, "separate background target");
            var nativeBefore = nativeWct.copy();
            var locator = MenuLocators.forInventorySlot(5);
            var host = locator.locate(player, TianshuWTMenuHost.class);
            require(host != null, "real Tianshu host locator");
            var menu = new TianshuMagnetConfigMenu(41, player.getInventory(), host);
            menu.setLocator(locator);
            require(((net.minecraft.world.inventory.AbstractContainerMenu) menu).stillValid(player), "fixed config context valid");
            menu.setFilter(0, new ItemStack(Items.DIRT));
            require(AEItemKey.of(Items.DIRT).equals(menu.getMagnetHost().pickupConfig.getKey(0)),
                    "actual native pickup ghost inventory");
            menu.copyDown();
            require(AEItemKey.of(Items.DIRT).equals(menu.getMagnetHost().insertConfig.getKey(0)), "native copy down");
            ((net.minecraft.world.inventory.AbstractContainerMenu) menu).slots.get(1).set(new ItemStack(Items.COBBLESTONE));
            require(AEItemKey.of(Items.COBBLESTONE).equals(menu.getMagnetHost().pickupConfig.getKey(1)),
                    "actual guarded FakeSlot write path");
            menu.togglePickupMode();
            menu.switchInsertPickup();
            require(ItemStack.matches(nativeBefore, nativeWct), "config does not write another WCT");

            var replacement = tianshu.copy();
            player.getInventory().setItem(5, replacement);
            var beforeReplacement = replacement.copy();
            menu.setFilter(0, new ItemStack(Items.DIAMOND));
            ((net.minecraft.world.inventory.AbstractContainerMenu) menu).slots.get(1).set(new ItemStack(Items.DIAMOND));
            menu.copyUp();
            require(!((net.minecraft.world.inventory.AbstractContainerMenu) menu).stillValid(player), "same-NBT replacement rejected");
            require(player.getInventory().getItem(5) == replacement && ItemStack.matches(beforeReplacement, replacement),
                    "validation cannot put old host stack back or mutate replacement");
            ((net.minecraft.world.inventory.AbstractContainerMenu) menu).removed(player);
            menu.copyDown();
            ((net.minecraft.world.inventory.AbstractContainerMenu) menu).slots.get(1).set(new ItemStack(Items.DIAMOND));
            menu.setFilter(0, new ItemStack(Items.GOLD_INGOT));
            require(ItemStack.matches(beforeReplacement, replacement), "late menu actions rejected");

            // A config menu must not follow a different module while a background handler may.
            var moduleStack = terminal(fixture, true, false);
            installMagnet(moduleStack);
            player.getInventory().setItem(6, moduleStack);
            var moduleLocator = MenuLocators.forInventorySlot(6);
            var moduleMenu = new TianshuMagnetConfigMenu(43, player.getInventory(),
                    moduleLocator.locate(player, TianshuWTMenuHost.class));
            moduleMenu.setLocator(moduleLocator);
            require(((net.minecraft.world.inventory.AbstractContainerMenu) moduleMenu).stillValid(player),
                    "WUT config starts valid");
            moduleStack.getOrCreateTag().remove(Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME);
            var afterRemoval = moduleStack.copy();
            ((net.minecraft.world.inventory.AbstractContainerMenu) moduleMenu).slots.get(0).set(new ItemStack(Items.DIAMOND));
            moduleMenu.toggleInsertMode();
            require(!((net.minecraft.world.inventory.AbstractContainerMenu) moduleMenu).stillValid(player)
                    && ItemStack.matches(afterRemoval, moduleStack), "module removal rejects every later write");
            ((net.minecraft.world.inventory.AbstractContainerMenu) moduleMenu).removed(player);

            var settingsHost = locator.locate(player, TianshuWTMenuHost.class);
            var settings = new TianshuWirelessPatternEncodingTermMenu(42, player.getInventory(), settingsHost);
            settings.setLocator(locator);
            settings.setWirelessSettings(new TianshuWirelessPatternEncodingTermMenu.WirelessSettings(
                    true, false, false, true, false));
            require(ItemWT.getBoolean(replacement, "pick_block"), "server-owned native settings switch");
            require(MagnetHandler.getMagnetMode(replacement) == MagnetMode.PICKUP_INVENTORY, "native magnet mode");
            var settingsReplacement = replacement.copy();
            player.getInventory().setItem(5, settingsReplacement);
            var settingsReplacementBefore = settingsReplacement.copy();
            require(!((net.minecraft.world.inventory.AbstractContainerMenu) settings).stillValid(player)
                    && player.getInventory().getItem(5) == settingsReplacement,
                    "main menu rejects same-item replacement before native host can restore old stack");
            settings.setWirelessSettings(new TianshuWirelessPatternEncodingTermMenu.WirelessSettings(
                    false, true, true, false, true));
            require(ItemStack.matches(settingsReplacementBefore, settingsReplacement), "invalid settings cannot write replacement");
            ((net.minecraft.world.inventory.AbstractContainerMenu) settings).removed(player);

            // Automatic magnet triggering is tested separately by MagnetTickRun, with an
            // actual ticking player and remote drops. Never call the handler here.
        } finally {
            CraftingTerminalHandler.removePlayer(player);
        }
    }

    private static void verifyCachedTerminalHandoffs(Fixture fixture) {
        var player = fixture.player();
        reset(player);
        var tianshu = terminal(fixture, false, false);
        installMagnet(tianshu);
        var nativeWut = terminal(fixture, true, true);
        nativeWut.getOrCreateTag().putBoolean(Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME, true);
        player.getInventory().setItem(0, tianshu);
        player.getInventory().setItem(1, nativeWut);
        var handler = CraftingTerminalHandler.getCraftingTerminalHandler(player);
        require(handler.getCraftingTerminal() == nativeWut, "native WUT is initially selected");
        nativeWut.getOrCreateTag().remove(Ae2wtlibIntegration.NATIVE_CRAFTING_TERMINAL_NAME);
        require(handler.getCraftingTerminal() == tianshu, "removing crafting from the same WUT releases selection");

        var tianshuFilters = handler.getMagnetHost();
        tianshuFilters.pickupConfig.setStack(0, new GenericStack(AEItemKey.of(Items.STONE), 1));
        tianshuFilters.insertConfig.setStack(0, new GenericStack(AEItemKey.of(Items.DIRT), 1));
        var nativeWct = terminal(fixture, false, true);
        installMagnet(nativeWct);
        player.getInventory().setItem(1, nativeWct);
        handler.invalidateCache();
        var nativeFilters = handler.getMagnetHost();
        require(handler.getCraftingTerminal() == nativeWct, "native filters start on WCT");
        nativeFilters.pickupConfig.setStack(0, new GenericStack(AEItemKey.of(Items.DIRT), 1));
        nativeFilters.insertConfig.setStack(0, new GenericStack(AEItemKey.of(Items.STONE), 1));
        player.getInventory().setItem(1, ItemStack.EMPTY);
        var selectedFilters = handler.getMagnetHost();
        require(handler.getCraftingTerminal() == tianshu && selectedFilters != nativeFilters
                && AEItemKey.of(Items.STONE).equals(selectedFilters.pickupConfig.getKey(0))
                && AEItemKey.of(Items.DIRT).equals(selectedFilters.insertConfig.getKey(0)),
                "reading filters after WCT removal uses the newly selected Tianshu");
    }

    /** Disposable copied-world regression, advanced between real server/player ticks. */
    public static final class MagnetTickRun {
        private final ServerPlayer player;
        private final java.nio.file.Path output;
        private final java.util.List<ItemStack> originalInventory = new java.util.ArrayList<>();
        private final net.minecraft.nbt.ListTag originalCurios;
        private final top.theillusivec4.curios.api.type.capability.ICuriosItemHandler curios;
        private final GameType originalMode;
        private final net.minecraft.world.phys.Vec3 originalPosition;
        private final Fixture fixture;
        private final long start;
        private final java.util.List<TrackedDrop> drops = new java.util.ArrayList<>();
        private ItemStack stack;
        private String curioSlot;
        private int location, variant, phase;
        private long readyAt;
        private double powerBefore;
        private boolean restored;
        private static final String[] VARIANTS = {"native_wct", "standalone_tianshu", "tianshu_only_wut",
                "mixed_crafting", "mixed_tianshu", "mixed_removed_crafting"};
        private static final String[] PHASES = {"no_card", "off", "include_stone", "exclude_stone", "debounce", "off_again"};

        public MagnetTickRun(ServerPlayer player, java.nio.file.Path directory) throws Exception {
            this.player = player;
            require(!(player instanceof net.minecraftforge.common.util.FakePlayer), "actual ticking player");
            require(player.server.getWorldPath(net.minecraft.world.level.storage.LevelResource.ROOT).toRealPath()
                    .startsWith(directory.resolve("saves").toRealPath()), "copied save guard");
            output = directory.resolve("lt-magnet-tick-results.jsonl");
            java.nio.file.Files.writeString(output, "", java.nio.file.StandardOpenOption.CREATE_NEW);
            originalMode = player.gameMode.getGameModeForPlayer();
            originalPosition = player.position();
            for (int i = 0; i < player.getInventory().getContainerSize(); i++)
                originalInventory.add(player.getInventory().getItem(i).copy());
            curios = top.theillusivec4.curios.api.CuriosApi.getCuriosInventory(player).resolve().orElseThrow();
            originalCurios = curios.saveInventory(false).copy();
            player.closeContainer();
            player.getInventory().clearContent();
            for (var handler : curios.getCurios().values())
                for (int i = 0; i < handler.getSlots(); i++) {
                    handler.getStacks().setStackInSlot(i, ItemStack.EMPTY);
                    handler.getCosmeticStacks().setStackInSlot(i, ItemStack.EMPTY);
                }
            var base = new BlockPos(96, 100, 96);
            var prepared = prepare(player.serverLevel(), base);
            fixture = new Fixture(player, prepared.base());
            player.setGameMode(GameType.SURVIVAL);
            player.teleportTo(96.5, 101, 96.5);
            player.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            start = player.serverLevel().getGameTime();
            readyAt = start + 60;
            log("START", java.util.Map.of("inventory", originalInventory.toString(), "curios", originalCurios.toString(),
                    "native_range", nativeRange()));
        }

        public boolean advance() throws Exception {
            long now = player.serverLevel().getGameTime();
            require(now - start < 1500, "bounded real-tick regression");
            if (now < readyAt) return false;
            require(player.position().distanceToSqr(new net.minecraft.world.phys.Vec3(96.5, 101, 96.5)) < .2,
                    "player cannot approach drops for collision pickup");
            if (!drops.isEmpty()) {
                checkPhase(now);
                for (var drop : drops) drop.discard();
                drops.clear();
                // Fixture owns only the generated stone/dirt; do not clear the terminal.
                for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                    var item = player.getInventory().getItem(i);
                    if (item.is(Items.STONE) || item.is(Items.DIRT)) player.getInventory().setItem(i, ItemStack.EMPTY);
                }
                if (++phase == PHASES.length) {
                    phase = 0;
                    if (++variant == VARIANTS.length) {
                        variant = 0;
                        if (++location == 2) { restore(); log("PASS_REAL_TICK_REGRESSION", java.util.Map.of("cases", 72)); return true; }
                    }
                }
            }
            setupPhase(now);
            readyAt = now + 10;
            return false;
        }

        private void setupPhase(long now) throws Exception {
            if (phase == 0) {
                if (variant < 4) {
                    player.getInventory().clearContent();
                    for (var handler : curios.getCurios().values())
                        for (int i = 0; i < handler.getSlots(); i++) handler.getStacks().setStackInSlot(i, ItemStack.EMPTY);
                    stack = terminal(fixture, variant >= 2, variant == 0);
                    if (variant == 3) {
                        stack.getOrCreateTag().putBoolean("crafting", true);
                        stack.getOrCreateTag().putString("currentTerminal", "crafting");
                    }
                    if (location == 0) player.getInventory().setItem(5, stack);
                    else {
                        curioSlot = curios.getCurios().entrySet().stream().filter(e -> e.getValue().getSlots() > 0
                                && top.theillusivec4.curios.api.CuriosApi.isStackValid(new top.theillusivec4.curios.api.SlotContext(
                                        e.getKey(), player, 0, false, true), stack)).map(java.util.Map.Entry::getKey)
                                .findFirst().orElseThrow(() -> new AssertionError("valid native curio slot"));
                        curios.setEquippedCurio(curioSlot, 0, stack);
                    }
                } else {
                    // Same equipped WUT object: switch the active module, then remove crafting.
                    stack.getOrCreateTag().putString("currentTerminal", Ae2wtlibIntegration.TIANSHU_TERMINAL_NAME);
                    if (variant == 5) stack.getOrCreateTag().remove("crafting");
                    var upgrades = ((IUpgradeableItem) stack.getItem()).getUpgrades(stack);
                    for (int i = 0; i < upgrades.size(); i++)
                        if (upgrades.getStackInSlot(i).is(AE2wtlib.MAGNET_CARD)) upgrades.setItemDirect(i, ItemStack.EMPTY);
                }
                CraftingTerminalHandler.getCraftingTerminalHandler(player).invalidateCache();
            }
            if (phase == 1) installMagnet(stack);
            MagnetHandler.saveMagnetMode(stack, phase == 1 || phase == 5 ? MagnetMode.OFF : MagnetMode.PICKUP_INVENTORY);
            var handler = CraftingTerminalHandler.getCraftingTerminalHandler(player);
            handler.invalidateCache();
            require(handler.getCraftingTerminal() == stack, "sole selected terminal is actual tick target");
            if (phase >= 2 && phase <= 4) {
                var magnet = handler.getMagnetHost();
                require(magnet != null, "native magnet host");
                magnet.pickupConfig.setStack(0, new appeng.api.stacks.GenericStack(AEItemKey.of(Items.STONE), 1));
                var expected = phase == 3 ? appeng.api.config.IncludeExclude.BLACKLIST : appeng.api.config.IncludeExclude.WHITELIST;
                if (magnet.getPickupMode() != expected) magnet.togglePickupMode();
                handler.invalidateCache();
            }
            int terminals = 0;
            for (var item : player.getInventory().items)
                if (item.getItem() instanceof de.mari_023.ae2wtlib.terminal.IUniversalWirelessTerminalItem) terminals++;
            for (var equipped : curios.findCurios(item -> item.getItem() instanceof de.mari_023.ae2wtlib.terminal.IUniversalWirelessTerminalItem)) terminals++;
            require(terminals == 1, "no competing WCT or wireless terminal");
            if (location == 1) require(curios.findFirstCurio(item -> item == stack).isPresent(), "actual equipped curio identity");
            double range = nativeRange();
            require(range >= 3, "native range must include guarded remote drops");
            powerBefore = ((IAEItemPowerStorage) stack.getItem()).getAECurrentPower(stack);
            drops.add(spawn(Items.STONE, 3, 3, phase == 4));
            drops.add(spawn(Items.DIRT, 5, -3, false));
            log("PHASE_BEGIN", java.util.Map.of("server_tick", now, "stack", stack.save(new net.minecraft.nbt.CompoundTag()).toString(),
                    "locator", handler.getLocator().getClass().getName(), "power", powerBefore));
        }

        private TrackedDrop spawn(net.minecraft.world.item.Item item, int count, double distance, boolean delayed) {
            var drop = new TrackedDrop(player, player.getX() + distance, player.getY(), player.getZ(), new ItemStack(item, count));
            drop.setNoGravity(true);
            drop.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
            drop.setPickUpDelay(delayed ? 1000 : 0);
            require(!drop.getBoundingBox().intersects(player.getBoundingBox().inflate(1)), "outside ordinary collision pickup");
            player.serverLevel().addFreshEntity(drop);
            return drop;
        }

        private static double nativeRange() throws Exception {
            // ConfigData is a runtime dependency of WTLib, outside this project's compile API.
            var config = Class.forName("de.mari_023.ae2wtlib.AE2wtlibConfig");
            return ((Number) config.getMethod("magnetCardRange").invoke(config.getField("INSTANCE").get(null))).doubleValue();
        }

        private void checkPhase(long now) throws Exception {
            int stone = player.getInventory().countItem(Items.STONE), dirt = player.getInventory().countItem(Items.DIRT);
            int worldStone = drops.get(0).isAlive() ? drops.get(0).getItem().getCount() : 0;
            int worldDirt = drops.get(1).isAlive() ? drops.get(1).getItem().getCount() : 0;
            int expectedStone = phase == 2 ? 3 : 0, expectedDirt = phase == 3 ? 5 : 0;
            int maxTouches = drops.get(0).touches.values().stream().mapToInt(Integer::intValue).max().orElse(0);
            var record = new java.util.LinkedHashMap<String, Object>();
            record.put("server_tick", now); record.put("inventory_stone", stone); record.put("inventory_dirt", dirt);
            record.put("world_stone", worldStone); record.put("world_dirt", worldDirt);
            record.put("stone_touches_by_tick", drops.get(0).touches); record.put("dirt_touches_by_tick", drops.get(1).touches);
            record.put("power_before", powerBefore); record.put("power_after", ((IAEItemPowerStorage) stack.getItem()).getAECurrentPower(stack));
            record.put("expected_stone", expectedStone); record.put("expected_dirt", expectedDirt);
            log("PHASE_OBSERVED", record);
            require(stone + worldStone == 3 && dirt + worldDirt == 5, "drop/inventory quantity conservation");
            require(stone == expectedStone && dirt == expectedDirt, "actual tick mode/filter result variant=" + VARIANTS[variant]
                    + " location=" + location + " phase=" + PHASES[phase] + " stone=" + stone + " dirt=" + dirt);
            if (phase == 4) require(maxTouches == 1 && drops.get(0).touches.size() >= 5,
                    "native per-player tick debounce: exactly one delayed-drop touch each observed tick");
        }

        public void restore() {
            if (restored) return;
            restored = true;
            for (var drop : drops) drop.discard();
            player.getInventory().clearContent();
            for (int i = 0; i < originalInventory.size(); i++) player.getInventory().setItem(i, originalInventory.get(i));
            curios.loadInventory(originalCurios);
            player.setGameMode(originalMode);
            player.teleportTo(originalPosition.x, originalPosition.y, originalPosition.z);
            CraftingTerminalHandler.removePlayer(player);
        }

        private void log(String event, Object value) throws Exception {
            java.nio.file.Files.writeString(output, new com.google.gson.Gson().toJson(java.util.Map.of(
                    "event", event, "location", location == 0 ? "inventory" : "curios", "variant", VARIANTS[variant],
                    "phase", PHASES[phase], "value", value)) + "\n", java.nio.file.StandardOpenOption.APPEND);
        }
    }

    /** Observes native pickup attempts; never dispatches a tick or calls MagnetHandler. */
    private static final class TrackedDrop extends ItemEntity {
        final java.util.Map<Long, Integer> touches = new java.util.TreeMap<>();
        TrackedDrop(ServerPlayer owner, double x, double y, double z, ItemStack stack) {
            super(owner.level(), x, y, z, stack);
        }
        @Override public void playerTouch(net.minecraft.world.entity.player.Player player) {
            touches.merge(level().getGameTime(), 1, Integer::sum);
            super.playerTouch(player);
        }
    }
}
