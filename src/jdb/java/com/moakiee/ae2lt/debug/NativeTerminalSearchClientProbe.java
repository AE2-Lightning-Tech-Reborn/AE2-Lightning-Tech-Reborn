package com.moakiee.ae2lt.debug;

import appeng.api.config.Actionable;
import appeng.api.networking.GridHelper;
import appeng.api.parts.PartHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.util.AEColor;
import appeng.blockentity.networking.WirelessAccessPointBlockEntity;
import appeng.blockentity.storage.DriveBlockEntity;
import appeng.client.Point;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.me.common.Repo;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AEConfig;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.integration.abstraction.ItemListMod;
import appeng.items.tools.powered.WirelessTerminalItem;
import appeng.menu.MenuOpener;
import appeng.menu.locator.MenuLocators;
import appeng.menu.me.common.MEStorageMenu;
import appeng.parts.AEBasePart;
import com.moakiee.ae2lt.client.ldlib.LdlibTerminalScrollbar;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu;
import com.moakiee.ae2lt.registry.ModItems;
import de.mari_023.ae2wtlib.api.gui.ScrollingUpgradesPanel;
import de.mari_023.ae2wtlib.api.terminal.ItemWT;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.lwjgl.glfw.GLFW;

/** Opt-in real client regression. No substitute search adapter or production screen hooks. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class NativeTerminalSearchClientProbe {
    private static final BlockPos BASE = new BlockPos(0, 100, 0);
    private static final BlockPos CABLE = BASE.west();
    private static final List<String> CASES = List.of("storage", "wired-crafting", "wired-pattern",
            "wireless-crafting", "wireless-pattern");
    private static boolean started, done;
    private static int ticks, phase;
    private static int scenario = Integer.getInteger("ae2lt.nativeTerminalSearchStart", 0);
    private static DriveBlockEntity drive;
    private static WirelessAccessPointBlockEntity access;
    private static volatile Throwable serverFailure;
    private static appeng.api.config.IncludeExclude initialPickupMode;
    private static int hoverAttempts;
    private static EditBox external;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.nativeTerminalSearchProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started) {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                started = true;
                Files.deleteIfExists(mc.gameDirectory.toPath().resolve("search-result.txt"));
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(3);
                mc.options.guiScale().set(2);
                mc.getWindow().setWindowed(1200, 800);
                mc.resizeDisplay();
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("Search-" + System.currentTimeMillis(),
                        new LevelSettings("Native search regression", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            require(++ticks < 6000, "client regression timed out");
            if (serverFailure != null) throw new AssertionError("server fixture/check", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 20 != 0) return;
            if (phase < 3) {
                fixture(mc);
                return;
            }
            switch (phase) {
                case 3 -> {
                    configure(false, false);
                    server(NativeTerminalSearchClientProbe::open);
                }
                case 4 -> {
                    require(mc.screen instanceof MEStorageScreen<?>, "terminal did not open: " + mc.screen);
                    var search = search();
                    require(search.getClass() == AETextField.class, "search is not native AETextField: " + search.getClass());
                    require(search.isFocused(), "auto focus missing");
                    require(((MEStorageScreen<?>) mc.screen).getMenu().getLinkStatus().connected(), "terminal disconnected");
                    require(repo().getAllEntries().size() >= 2, "network contents not synchronized");
                    clickSearch(0);
                    type("iron");
                    require(search.getValue().equals("iron") && repo().getSearchString().equals("iron"), "input did not reach Repo");
                    require(repo().size() == 1, "iron should filter the real network to one entry, got " + repo().size());
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_E, 0, 0), "inventory key leaked through focused search");
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_1, 0, 0), "hotbar key leaked through focused search");
                    server(p -> require(p.getInventory().getItem(9).is(Items.DIAMOND), "focused hotbar key moved inventory"));
                    record("PASS: " + name() + " native field, autofocus, text->Repo filtering, focused E/1 consumed");
                }
                case 5 -> {
                    search().selectAll();
                    require(mc.screen.charTyped('x', 0) && search().getValue().equals("x"), "select-all replacement failed");
                    clickSearch(1);
                    require(search().getValue().isEmpty() && repo().getSearchString().isEmpty(), "right-click did not clear Repo");
                    require(search().isFocused(), "right-click clear lost focus");
                    type("iron");
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0) && !search().isFocused(), "Enter did not release focus");
                    hoverAttempts = 0;
                    hoverInventory(mc);
                }
                case 6 -> {
                    var slot = ((AEBaseScreen<?>) mc.screen).getSlotUnderMouse();
                    if (slot == null || slot.container != mc.player.getInventory() || slot.getContainerSlot() != 9) {
                        if (++hoverAttempts <= 2) {
                            hoverInventory(mc);
                            return;
                        }
                        shot("hover-failure-" + name() + ".png");
                        throw new AssertionError("inventory slot not hovered after render: " + slot);
                    }
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_2, 0, 0), "unfocused hotbar shortcut not handled");
                }
                case 7 -> server(p -> {
                    require(p.getInventory().getItem(1).is(Items.DIAMOND), "hotbar shortcut did not reach server");
                    record("PASS: " + name() + " select-all, right-clear/refocus, Enter blur, unfocused 2 swaps real slot on server");
                });
                case 8 -> {
                    configure(false, true);
                    external = externalSearch();
                    external.setFocused(false);
                    clickSearch(0);
                    search().setValue("");
                    type("iron");
                }
                case 9 -> {
                    require(ItemListMod.getSearchText().equals("iron"), "terminal -> viewer synchronization failed");
                    shot("search-" + name() + ".png");
                    mc.screen.setFocused(null);
                    search().setFocused(false);
                    external.setFocused(true);
                    require(ItemListMod.hasSearchFocus(), "real viewer did not acquire search focus");
                    external.setValue("");
                    for (char c : "diamond".toCharArray()) require(external.charTyped(c, 0), "viewer rejected character");
                }
                case 10 -> {
                    require(ItemListMod.getSearchText().equals("diamond") && search().getValue().equals("diamond")
                            && repo().getSearchString().equals("diamond") && repo().size() == 1,
                            "viewer -> terminal/Repo synchronization failed: viewer=" + ItemListMod.getSearchText()
                                    + " field=" + search().getValue() + " repo=" + repo().getSearchString());
                    external.setFocused(false);
                    AEConfig.instance().setUseExternalSearch(true);
                    ItemListMod.setSearchText("iron");
                }
                case 11 -> {
                    require(!search().visible && repo().getSearchString().equals("iron") && repo().size() == 1,
                            "external-only search did not hide field and filter Repo");
                    configure(false, false);
                    record("PASS: " + name() + " " + ItemListMod.getShortName()
                            + " bidirectional focus-aware sync and external-only filtering");
                    mc.player.closeContainer();
                }
                case 12 -> server(NativeTerminalSearchClientProbe::open);
                case 13 -> {
                    require(search().getValue().isEmpty(), "remember=false restored old search");
                    configure(true, false);
                    clickSearch(0);
                    type("iron");
                    mc.player.closeContainer();
                }
                case 14 -> server(NativeTerminalSearchClientProbe::open);
                case 15 -> {
                    require(search().getValue().equals("iron") && repo().getSearchString().equals("iron"), "remember=true lost search");
                    require(mc.screen.charTyped('x', 0) && search().getValue().equals("x"), "restored search not selected");
                    search().setValue("iron");
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                }
                case 16 -> {
                    require(search().getValue().equals("iron") && repo().getSearchString().equals("iron"), "resize lost search");
                    if (scenario >= 3) checkWirelessScrollbar();
                    record("PASS: " + name() + " remember off/on, restored selection, resize retains input");
                    AEConfig.instance().setAutoFocusSearch(false);
                    mc.player.closeContainer();
                }
                case 17 -> server(NativeTerminalSearchClientProbe::open);
                case 18 -> {
                    require(!search().isFocused(), "autofocus=false still focused search");
                    clickSearch(0);
                    require(search().isFocused(), "click did not focus when autofocus disabled");
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0), "Escape not handled");
                }
                case 19 -> {
                    require(!(mc.screen instanceof MEStorageScreen<?>), "Escape did not close terminal");
                    record("PASS: " + name() + " autofocus off, click focus, Escape closes");
                    if (scenario >= 1 && scenario <= 3) {
                        server(NativeTerminalSearchClientProbe::open);
                        break;
                    }
                    advanceScenario(mc);
                    return;
                }
                case 20 -> {
                    if (scenario == 3) {
                        var owner = com.moakiee.ae2lt.client.tianshu.TianshuWirelessCraftingTermScreen.class;
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(owner, mc.screen, "wirelessUi");
                        clickElement(ui, ui.getElementById("magnetCardMenuButton"), 0);
                    } else if (scenario == 1) {
                        var menu = (com.moakiee.ae2lt.menu.TianshuMaintenanceMenu) mc.player.containerMenu;
                        var before = menu.getTerminalViewMode();
                        var owner = com.moakiee.ae2lt.client.tianshu.TianshuMaintenanceTermScreen.class;
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(owner, mc.screen, "maintenanceControls");
                        clickElement(ui, ui.getElementById("maintenance-view-mode"), 0);
                        require(menu.getTerminalViewMode() == before.next(false), "maintenance forward click");
                        clickElement(ui, ui.getElementById("maintenance-view-mode"), 1);
                        require(menu.getTerminalViewMode() == before, "maintenance reverse click");
                        var showSettings = MEStorageScreen.class.getDeclaredMethod("showSettings");
                        showSettings.setAccessible(true);
                        showSettings.invoke(mc.screen);
                    } else {
                        var owner = com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen.class;
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(owner, mc.screen, "encodingUi");
                        clickElement(ui, ui.getElementById("modeTabButton1"), 0);
                    }
                }
                case 21 -> {
                    if (scenario == 3) {
                        require(mc.screen instanceof com.moakiee.ae2lt.integration.ae2wtlib.client.TianshuMagnetScreen,
                                "wireless magnet entry did not open");
                        var menu = (com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu)
                                mc.player.containerMenu;
                        initialPickupMode = menu.getMagnetMenu().getMagnetHost().getPickupMode();
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(mc.screen.getClass(), mc.screen, "ui");
                        shot("wireless-magnet.png");
                        clickElement(ui, ui.getElementById("pickup_mode"), 0);
                    } else if (scenario == 1) {
                        var holder = field(com.moakiee.ae2lt.client.tianshu.TianshuTerminalSettingsHook.class, null, "controls");
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(holder.getClass(), holder, "ui");
                        clickElement(ui, ui.getElementById("tianshu-settings"), 0);
                    } else {
                        var menu = (TianshuPatternEncodingTermMenu) mc.player.containerMenu;
                        require(menu.tianshuMode == com.moakiee.ae2lt.logic.tianshu.terminal.TianshuEncodingMode.PROCESSING,
                                "processing tab did not change mode");
                        server(p -> {
                            var processing = (TianshuPatternEncodingTermMenu) p.containerMenu;
                            processing.getProcessingInputSlots()[0].set(new ItemStack(Items.IRON_INGOT, 2));
                            processing.broadcastChanges();
                        });
                    }
                }
                case 22 -> {
                    if (scenario == 3) {
                        var menu = (com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu)
                                mc.player.containerMenu;
                        var expected = menu.getMagnetMenu().getMagnetHost().getPickupMode();
                        require(expected != initialPickupMode, "magnet pickup mode did not change");
                        server(p -> {
                            var peer = (com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu)
                                    p.containerMenu;
                            require(peer.getMagnetMenu().getMagnetHost().getPickupMode() == expected,
                                    "magnet pickup mode did not reach the server");
                        });
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(mc.screen.getClass(), mc.screen, "ui");
                        clickElement(ui, ui.getElementById("back"), 0);
                    } else if (scenario == 1) {
                        var owner = com.moakiee.ae2lt.client.tianshu.TianshuTerminalSettingsScreen.class;
                        require(owner.isInstance(mc.screen), "Tianshu settings entry did not open");
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(owner, mc.screen, "settingsUi");
                        shot("tianshu-settings.png");
                        clickElement(ui, ui.getElementById("back"), 0);
                    } else {
                        var owner = com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen.class;
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(owner, mc.screen, "encodingUi");
                        clickElement(ui, ui.getElementById("overloadEncodingButton"), 0);
                    }
                }
                case 23 -> {
                    if (scenario == 3) {
                        require(mc.screen instanceof com.moakiee.ae2lt.integration.ae2wtlib.client.TianshuEnhancedWirelessCraftingScreen,
                                "magnet Back did not restore the wireless terminal");
                        record("PASS: wireless magnet open, pickup mode and return");
                    } else if (scenario == 1) {
                        require(mc.screen instanceof appeng.client.gui.me.common.TerminalSettingsScreen<?>,
                                "Tianshu settings Back did not restore native settings");
                        record("PASS: maintenance toolbar forward/reverse and Tianshu settings open/back");
                    } else {
                        require(mc.screen.getClass().getSimpleName().equals("TianshuOverloadPatternConfigScreen"),
                                "overload encoding entry did not open");
                        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(mc.screen.getClass(), mc.screen, "ui");
                        shot("overload-pattern-config.png");
                        clickElement(ui, ui.getElementById("save"), 0);
                    }
                }
                case 24 -> {
                    if (scenario == 2) {
                        require(mc.screen instanceof com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen<?>,
                                "overload config Save did not return to the terminal");
                        record("PASS: processing tab, overload config open, save and return");
                        if (ModList.get().isLoaded("advanced_ae")) {
                            var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI)
                                    field(com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen.class,
                                            mc.screen, "encodingUi");
                            clickElement(ui, ui.getElementById("advancedEncodingButton"), 0);
                            break;
                        }
                    }
                    mc.player.closeContainer();
                    advanceScenario(mc);
                    return;
                }
                case 25 -> {
                    require(mc.screen.getClass().getSimpleName().equals("TianshuAdvancedPatternConfigScreen"),
                            "AdvancedAE encoding entry did not open");
                    var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(mc.screen.getClass(), mc.screen, "ui");
                    var directions = (com.lowdragmc.lowdraglib2.gui.ui.UIElement[][])
                            field(mc.screen.getClass(), mc.screen, "rowButtons");
                    shot("advanced-pattern-config.png");
                    clickElement(ui, directions[0][1], 0);
                    clickElement(ui, ui.getElementById("save"), 0);
                }
                case 26 -> server(p -> {
                    var menu = (TianshuPatternEncodingTermMenu) p.containerMenu;
                    var config = menu.getAdvancedEncodingConfig();
                    require(config != null && config.direction(0) == Direction.NORTH.ordinal() + 1,
                            "AdvancedAE direction did not reach the server");
                });
                case 27 -> {
                    require(mc.screen instanceof com.moakiee.ae2lt.client.tianshu.TianshuPatternEncodingTermScreen<?>,
                            "AdvancedAE config Save did not return to the terminal");
                    record("PASS: AdvancedAE config open, direction, save and return");
                    mc.player.closeContainer();
                    advanceScenario(mc);
                    return;
                }
                default -> throw new AssertionError("unexpected phase " + phase);
            }
            phase++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            record("FAIL: " + name() + " phase=" + phase + " " + failure);
            done = true;
            mc.stop();
        }
    }

    private static void advanceScenario(Minecraft mc) {
        if (++scenario == CASES.size()) {
            record("PASS: native terminal search regression complete");
            done = true;
            mc.stop();
            return;
        }
        mc.options.guiScale().set(2);
        mc.resizeDisplay();
        phase = 3;
    }

    private static void clickElement(com.lowdragmc.lowdraglib2.gui.ui.ModularUI ui,
            com.lowdragmc.lowdraglib2.gui.ui.UIElement element, int button) throws Exception {
        require(element != null && element.isVisible() && element.isActive(), "missing or disabled LDLib element: " + element);
        float x = element.getPositionX() + element.getSizeWidth() / 2;
        float y = element.getPositionY() + element.getSizeHeight() / 2;
        moveMouse(x, y);
        ui.refreshHoveredElementAtScreen(x, y);
        var screen = Minecraft.getInstance().screen;
        require(screen.mouseClicked(x, y, button), "LDLib click was unhandled: " + element.getId());
        screen.mouseReleased(x, y, button);
    }

    private static void hoverInventory(Minecraft mc) throws Exception {
        var screen = (AEBaseScreen<?>) mc.screen;
        var slot = screen.getMenu().slots.stream()
                .filter(s -> s.container == mc.player.getInventory() && s.getContainerSlot() == 9)
                .findFirst().orElseThrow();
        require(slot.isActive(), "first player inventory slot is hidden");
        moveMouse(screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8);
    }

    private static void fixture(Minecraft mc) {
        switch (phase) {
            case 0 -> {
                record("Scenarios: " + CASES.subList(scenario, CASES.size()));
                record("Versions: " + ModList.get().getMods().stream()
                        .filter(m -> Set.of("ae2", "ae2wtlib", "ae2wtlib_api", "jei", "emi", "ae2jeiintegration").contains(m.getModId()))
                        .map(m -> m.getModId() + "=" + m.getVersion()).toList());
                server(p -> {
                    var level = p.serverLevel();
                    p.teleportTo(level, .5, 102, 2.5, Set.of(), 180, 20);
                    p.getAbilities().flying = true;
                    p.onUpdateAbilities();
                    level.setBlockAndUpdate(BASE, AEBlocks.DRIVE.block().defaultBlockState());
                    level.setBlockAndUpdate(BASE.above(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                    level.setBlockAndUpdate(BASE.east(2), AEBlocks.WIRELESS_ACCESS_POINT.block().defaultBlockState());
                    drive = (DriveBlockEntity) level.getBlockEntity(BASE);
                    access = (WirelessAccessPointBlockEntity) level.getBlockEntity(BASE.east(2));
                    drive.getInternalInventory().setItemDirect(0, AEItems.ITEM_CELL_64K.stack());
                    PartHelper.setPart(level, CABLE, null, p, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                    PartHelper.setPart(level, CABLE, Direction.NORTH, p, AEParts.TERMINAL.get());
                    PartHelper.setPart(level, CABLE, Direction.SOUTH, p, ModItems.TIANSHU_CRAFTING_TERMINAL.get());
                    PartHelper.setPart(level, CABLE, Direction.WEST, p, ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL.get());
                    PartHelper.getPartHost(level, CABLE).markForUpdate();
                });
            }
            case 1 -> server(p -> {
                GridHelper.createConnection(drive.getMainNode().getNode(), access.getMainNode().getNode());
                var grid = drive.getMainNode().getGrid();
                require(grid != null, "drive grid missing");
                var inventory = grid.getStorageService().getInventory();
                var source = new appeng.me.helpers.PlayerSource(p, drive);
                require(inventory.insert(AEItemKey.of(Items.IRON_INGOT), 64, Actionable.MODULATE, source) == 64, "cannot seed iron");
                require(inventory.insert(AEItemKey.of(Items.DIAMOND), 32, Actionable.MODULATE, source) == 32, "cannot seed diamond");
            });
            case 2 -> {
                if (PartHelper.getPart(mc.level, CABLE, Direction.NORTH) == null) return;
                if (!ItemListMod.isEnabled()) return; // Real viewers initialize asynchronously after joining the world.
                require(ItemListMod.getShortName().equalsIgnoreCase(System.getProperty("ae2lt.nativeTerminalSearchViewer")),
                        "wrong real viewer adapter: " + ItemListMod.getShortName());
            }
            default -> throw new AssertionError();
        }
        phase++;
    }

    private static void open(ServerPlayer p) {
        p.closeContainer();
        p.getInventory().setItem(9, new ItemStack(Items.DIAMOND, 7));
        p.getInventory().setItem(1, new ItemStack(Items.STONE, 3));
        p.getInventory().setItem(0, new ItemStack(Items.STONE, 3));
        if (scenario < 3) {
            var side = scenario == 0 ? Direction.NORTH : scenario == 1 ? Direction.SOUTH : Direction.WEST;
            var part = (AEBasePart) PartHelper.getPart(p.serverLevel(), CABLE, side);
            require(MenuOpener.open(scenario == 0 ? MEStorageMenu.TYPE : scenario == 1
                    ? TianshuCraftingTermMenu.TYPE : TianshuPatternEncodingTermMenu.TYPE, p, MenuLocators.forPart(part)), "wired menu failed");
        } else {
            var item = scenario == 3 ? ModItems.TIANSHU_WIRELESS_CRAFTING_TERMINAL.get()
                    : ModItems.TIANSHU_WIRELESS_PATTERN_ENCODING_TERMINAL.get();
            var stack = new ItemStack(item);
            if (scenario == 3) {
                require(item.getUpgrades(stack).addItems(new ItemStack(
                        de.mari_023.ae2wtlib.AE2wtlibItems.MAGNET_CARD)).isEmpty(), "cannot install fixture magnet card");
            }
            WirelessTerminalItem.LINKABLE_HANDLER.link(stack, GlobalPos.of(p.level().dimension(), access.getBlockPos()));
            item.injectAEPower(stack, item.getAEMaxPower(stack), Actionable.MODULATE);
            p.getInventory().setItem(0, stack);
            p.getInventory().selected = 0;
            p.inventoryMenu.broadcastChanges();
            require(((ItemWT) item).open(p, MenuLocators.forInventorySlot(0), false), "wireless menu failed");
        }
        p.containerMenu.broadcastChanges();
    }

    private static void configure(boolean remember, boolean sync) {
        var config = AEConfig.instance();
        config.setUseExternalSearch(false);
        config.setRememberLastSearch(remember);
        config.setAutoFocusSearch(true);
        config.setSyncWithExternalSearch(sync);
        config.setClearExternalSearchOnOpen(false);
    }

    private static AETextField search() { return (AETextField) field(MEStorageScreen.class, Minecraft.getInstance().screen, "searchField"); }
    private static Repo repo() { return (Repo) field(MEStorageScreen.class, Minecraft.getInstance().screen, "repo"); }
    private static String name() { return CASES.get(Math.min(scenario, CASES.size() - 1)); }
    private static void type(String value) {
        for (char c : value.toCharArray()) require(Minecraft.getInstance().screen.charTyped(c, 0), "terminal rejected " + c);
    }
    private static void clickSearch(int button) {
        var search = search();
        var screen = Minecraft.getInstance().screen;
        screen.mouseClicked(search.getX() + 1, search.getY() + 1, button);
        screen.mouseReleased(search.getX() + 1, search.getY() + 1, button);
    }
    private static EditBox externalSearch() throws Exception {
        if (ModList.get().isLoaded("emi")) return (EditBox) Class.forName("dev.emi.emi.screen.EmiScreenManager").getField("search").get(null);
        var owner = Class.forName("com.moakiee.ae2lt.client.compat.JeiRecipeTransferMetadata");
        var runtime = field(owner, null, "runtime");
        require(runtime != null, "JEI runtime unavailable");
        var overlay = runtime.getClass().getMethod("getIngredientListOverlay").invoke(runtime);
        return (EditBox) field(overlay.getClass(), overlay, "searchField");
    }
    private static void checkWirelessScrollbar() {
        var screen = Minecraft.getInstance().screen;
        if (scenario == 3) {
            checkCraftingUpgradeScrollbar((com.moakiee.ae2lt.client.tianshu.TianshuWirelessCraftingTermScreen<?>) screen);
            return;
        }
        var owner = com.moakiee.ae2lt.client.tianshu.TianshuWirelessPatternEncodingTermScreen.class;
        var panel = (ScrollingUpgradesPanel) field(owner, screen, "upgradesPanel");
        var scrollbar = (Scrollbar) field(ScrollingUpgradesPanel.class, panel, "scrollbar");
        require(field(Repo.class, repo(), "src") == LdlibTerminalScrollbar.get((MEStorageScreen<?>) screen),
                "terminal repository is not reading its native scrollbar");
        int oldRows = (int) field(ScrollingUpgradesPanel.class, panel, "maxRows");
        int oldScroll = scrollbar.getCurrentScroll();
        try {
            // Use the panel's real upgrade count and public layout API, never a synthetic scrollbar range.
            panel.setMaxRows(1);
            panel.updateBeforeRender();
            scrollbar.setCurrentScroll(0);
            var bounds = panel.getBounds();
            require(panel.onMouseWheel(new Point(bounds.getX() + 3, bounds.getY() + 6), -1),
                    "AE2WTLib panel did not handle wheel");
            panel.updateBeforeRender();
            require(scrollbar.getCurrentScroll() > 0, "AE2WTLib scrollbar wheel is inert");
            record("PASS: " + name() + " native terminal scroll source and independent AE2WTLib panel wheel, real upgrades/one-row viewport");
        } finally {
            panel.setMaxRows(oldRows);
            scrollbar.setCurrentScroll(oldScroll);
            panel.updateBeforeRender();
        }
    }

    private static void checkCraftingUpgradeScrollbar(
            com.moakiee.ae2lt.client.tianshu.TianshuWirelessCraftingTermScreen<?> screen) {
        var owner = com.moakiee.ae2lt.client.tianshu.TianshuWirelessCraftingTermScreen.class;
        var panel = (com.moakiee.ae2lt.integration.ae2wtlib.client.WirelessUpgradesPanel)
                field(owner, screen, "upgradesPanel");
        var ui = (com.lowdragmc.lowdraglib2.gui.ui.ModularUI) field(owner, screen, "wirelessUi");
        var scrollbar = field(panel.getClass(), panel, "scrollbar");
        int oldRows = (int) field(panel.getClass(), panel, "maxRows");
        try {
            panel.setMaxRows(1);
            var bounds = panel.getBounds();
            int x = screen.getGuiLeft() + bounds.getX() + 6;
            int y = screen.getGuiTop() + bounds.getY() + 6;
            var graphics = new net.minecraft.client.gui.GuiGraphics(Minecraft.getInstance(),
                    Minecraft.getInstance().renderBuffers().bufferSource());
            ui.getWidget().render(graphics, x, y, 0);
            int before = (int) field(scrollbar.getClass(), scrollbar, "row");
            require(screen.mouseScrolled(x, y, 0, -1), "crafting upgrade panel did not handle wheel");
            require((int) field(scrollbar.getClass(), scrollbar, "row") == before + 1,
                    "crafting upgrade panel did not advance one row");
            require(screen.getMenu().getSlots(appeng.menu.SlotSemantics.UPGRADE).stream()
                    .filter(net.minecraft.world.inventory.Slot::isActive).count() <= 1,
                    "crafting upgrade panel exposed offscreen slots");
            screen.mouseScrolled(x, y, 0, 1);
            record("PASS: " + name() + " LDLib upgrade panel wheel and active slot window");
        } finally {
            panel.setMaxRows(oldRows);
        }
    }
    private static Object field(Class<?> owner, Object instance, String name) {
        try {
            var field = owner.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(instance);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(owner.getName() + "." + name, failure); }
    }
    private static void moveMouse(double x, double y) throws Exception {
        var mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        for (String name : List.of("xpos", "ypos")) {
            var field = net.minecraft.client.MouseHandler.class.getDeclaredField(name);
            field.setAccessible(true);
            field.setDouble(mc.mouseHandler, (name.equals("xpos") ? x : y) * scale);
        }
        GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), x * scale, y * scale);
        mc.screen.mouseMoved(x, y);
    }
    private static void server(Consumer<ServerPlayer> action) {
        var mc = Minecraft.getInstance();
        var uuid = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            try { action.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(uuid)); }
            catch (Throwable failure) { serverFailure = failure; }
        });
    }
    private static void shot(String name) {
        var mc = Minecraft.getInstance();
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), ignored -> {});
    }
    private static synchronized void record(String message) {
        System.out.println("NATIVE_TERMINAL_SEARCH " + message);
        try {
            Files.writeString(Minecraft.getInstance().gameDirectory.toPath().resolve("search-result.txt"), message + "\n",
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (Exception failure) { throw new RuntimeException(failure); }
    }
    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
