package com.moakiee.ae2lt.logic.energy;

import com.moakiee.ae2lt.client.gui.FrequencyNavigation;
import com.moakiee.ae2lt.menu.FrequencyPage;
import appeng.api.networking.GridHelper;
import appeng.api.parts.PartHelper;
import appeng.api.util.AEColor;
import appeng.blockentity.misc.InterfaceBlockEntity;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.implementations.PriorityScreen;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.NumberEntryWidget;
import appeng.core.definitions.AEBlocks;
import appeng.core.definitions.AEItems;
import appeng.core.definitions.AEParts;
import appeng.core.localization.GuiText;
import appeng.menu.implementations.InterfaceMenu;
import appeng.parts.AEBasePart;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ItemSlot;
import com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.client.gui.NetworkManagementScreen;
import com.moakiee.ae2lt.client.gui.RemoteDeviceMenuNavigation;
import com.moakiee.ae2lt.client.machine.OverloadDeviceWorkbenchScreen;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.logic.management.ManagementSnapshot;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.ui.machine.OverloadedInterfaceUi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Disposable real-client test: the far chunk is not sent to the client and the second interface is in the Nether. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class RemoteDeviceClientProbe {
    private static final BlockPos C = new BlockPos(0, 100, 0), FAR = new BlockPos(160, 100, 0);
    private static final BlockPos WORKBENCH = FAR.south(3);
    private static final String WORKBENCH_ID = "ae2lt:overload_device_workbench";
    private static int ticks, phase;
    private static volatile boolean connected;
    private static boolean started;
    private static boolean done;
    private static volatile Throwable failure;
    private static String panelSearch, treeType;
    private static int treeTotal, treeCount;
    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.remoteDeviceClientProbe") || done) return;
        var mc = Minecraft.getInstance();
        mc.options.keyAttack.setDown(false);
        if (mc.gameMode != null) mc.gameMode.stopDestroyBlock();
        if (!started) {
            if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                    || mc.getOverlay() != null) return;
            mc.options.pauseOnLostFocus = false;
            started = true;
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("RemoteDeviceQA-" + System.currentTimeMillis(),
                    new LevelSettings("Remote device validation", GameType.CREATIVE, false,
                            Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                            .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (++ticks > 3600) { finish(new AssertionError("timeout at " + phase)); return; }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
        if (mc.screen != null) {
            org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 10, 10);
            try {
                var move = net.minecraft.client.MouseHandler.class.getDeclaredMethod("onMove", long.class, double.class, double.class);
                move.setAccessible(true); move.invoke(mc.mouseHandler, mc.getWindow().getWindow(), 10., 10.);
            } catch (ReflectiveOperationException problem) { finish(problem); return; }
        }
        if (ticks % 30 != 0) return;
        try {
            if (failure != null) throw new AssertionError(failure);
            switch (phase) {
                case 0 -> {
                    mc.getWindow().setTitle("Remote device submenu QA - disposable world");
                    mc.getWindow().setWindowed(1100, 800); mc.options.guiScale().set(2); mc.options.renderDistance().set(4); mc.resizeDisplay();
                    panelSearch = BuiltInRegistries.ITEM.getKey(AEParts.INTERFACE.asItem()) + " 162";
                    server(() -> {
                        var level = mc.getSingleplayerServer().overworld();
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        var nether = mc.getSingleplayerServer().getLevel(Level.NETHER);
                        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE); player.getInventory().clearContent();
                        for (int x = -5; x <= 5; x++) for (int z = -5; z <= 5; z++) level.setBlockAndUpdate(C.offset(x, -1, z), Blocks.STONE.defaultBlockState());
                        player.teleportTo(level, .5, 100, -2.5, java.util.Set.of(), 0, 10);
                        level.setBlockAndUpdate(C, ModBlocks.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get().defaultBlockState());
                        level.setBlockAndUpdate(C.east(), AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                        level.setChunkForced(FAR.getX() >> 4, FAR.getZ() >> 4, true);
                        if (!machinesOnly()) {
                            nether.setChunkForced(FAR.getX() >> 4, FAR.getZ() >> 4, true);
                            level.setBlockAndUpdate(FAR, AEBlocks.INTERFACE.block().defaultBlockState());
                            ((InterfaceBlockEntity) level.getBlockEntity(FAR)).setName("远端接口");
                            nether.setBlockAndUpdate(FAR, AEBlocks.INTERFACE.block().defaultBlockState());
                            ((InterfaceBlockEntity) nether.getBlockEntity(FAR)).setName("异维接口");
                        }
                        PartHelper.setPart(level, FAR.east(2), null, player, AEParts.GLASS_CABLE.item(AEColor.TRANSPARENT));
                        PartHelper.setPart(level, FAR.east(2), Direction.SOUTH, player, AEParts.INTERFACE.asItem());
                        level.setBlockAndUpdate(FAR.east(4), ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
                        level.setBlockAndUpdate(FAR.east(6), AEBlocks.IO_PORT.block().defaultBlockState());
                        level.setBlockAndUpdate(FAR.east(8), BuiltInRegistries.BLOCK.get(
                                net.minecraft.resources.ResourceLocation.parse("extendedae:wireless_connect")).defaultBlockState());
                        level.setBlockAndUpdate(FAR.east(10), ModBlocks.OVERLOADED_IO_PORT.get().defaultBlockState());
                        level.setBlockAndUpdate(FAR.east(12), ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState());
                        var overloaded = (com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity)
                                level.getBlockEntity(FAR.east(12));
                        overloaded.getConfig().setStack(0, new appeng.api.stacks.GenericStack(
                                appeng.api.stacks.AEItemKey.of(net.minecraft.world.item.Items.IRON_INGOT), 3));
                        player.getInventory().setItem(0, new net.minecraft.world.item.ItemStack(
                                com.moakiee.ae2lt.registry.ModItems.OVERLOADED_FILTER_COMPONENT.get()));
                        player.getInventory().setItem(1, new net.minecraft.world.item.ItemStack(
                                com.moakiee.ae2lt.registry.ModItems.LIGHTNING_COLLAPSE_MATRIX.get(), 8));
                        var frequency = WirelessFrequencyManager.get().createFrequency(player, "Remote Config QA", 0xffffff, FrequencySecurityLevel.PRIVATE, "");
                        ((AdvancedWirelessOverloadedControllerBlockEntity)level.getBlockEntity(C)).setFrequency(frequency.getId());
                    });
                }
                case 1 -> {
                    if (!connected) {
                        server(() -> {
                            var level = mc.getSingleplayerServer().overworld();
                            var nether = mc.getSingleplayerServer().getLevel(Level.NETHER);
                            var controller = (AdvancedWirelessOverloadedControllerBlockEntity) level.getBlockEntity(C);
                            var root = controller.getActionableNode();
                            var offsets = machinesOnly() ? new int[]{10, 12} : new int[]{0, 4, 6, 8, 10, 12};
                            var nodes = new java.util.ArrayList<appeng.api.networking.IGridNode>();
                            for (int offset : offsets) {
                                var target = (appeng.api.networking.security.IActionHost) level.getBlockEntity(FAR.east(offset));
                                nodes.add(target.getActionableNode());
                            }
                            if (!machinesOnly()) {
                                nodes.add(((InterfaceBlockEntity) nether.getBlockEntity(FAR)).getActionableNode());
                                nodes.add(PartHelper.getPart(level, FAR.east(2), Direction.SOUTH).getGridNode());
                            }
                            if (root == null || nodes.stream().anyMatch(java.util.Objects::isNull)) return;
                            for (var node : nodes) GridHelper.createConnection(root, node);
                            mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID())
                                    .setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
                            connected = true;
                        });
                        return;
                    }
                }
                case 2 -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND,
                        new BlockHitResult(Vec3.atCenterOf(C), Direction.NORTH, C, false));
                case 3 -> { require(mc.screen instanceof FrequencyScreen, "controller menu"); clickFrequencyNavigation(FrequencyPage.TAB_DEVICES); }
                case 4 -> {
                    if (machinesOnly()) {
                        search("ae2lt:overloaded_io_port");
                        phase = 44;
                    } else {
                        require(snapshot().devices() >= 6, "remote devices indexed");
                        search("远端接口");
                    }
                }
                case 5 -> { require(snapshot().devices() == 1, "named remote search"); row(0); }
                case 6 -> { row(1); capture("remote-config-entry.png"); click(tr("configure")); }
                case 7 -> {
                    require(nativeMenu() instanceof InterfaceMenu, "native interface configuration");
                    require(mc.level.getBlockEntity(FAR) == null, "far client chunk must remain unloaded");
                    capture("remote-interface.png"); click(GuiText.Priority.text().getString());
                }
                case 8 -> {
                    require(mc.screen instanceof PriorityScreen, "native nested priority menu");
                    ((NumberEntryWidget)field(PriorityScreen.class, "priority")).setLongValue(321);
                }
                case 9 -> {
                    server(() -> require(((InterfaceBlockEntity)mc.getSingleplayerServer().overworld().getBlockEntity(FAR)).getPriority() == 321,
                            "remote priority edit reached real interface"));
                    capture("remote-priority.png"); net.neoforged.neoforge.network.PacketDistributor.sendToServer(appeng.core.network.serverbound.SwitchGuisPacket.returnToParentMenu());
                }
                case 10 -> { require(nativeMenu() instanceof InterfaceMenu, "native submenu return"); click(tr("return_devices")); }
                case 11 -> {
                    require(searchValue().equals("远端接口") && snapshot().total() == 2, "restored search and expanded tree");
                    capture("remote-config-return.png"); search("异维接口");
                }
                case 12 -> { require(snapshot().devices() == 1 && snapshot().total() == 2, "cross-dimension search retains expanded type"); }
                case 13 -> { row(1); click(tr("configure")); }
                case 14 -> { require(nativeMenu() instanceof InterfaceMenu, "cross-dimension native menu"); capture("remote-nether-interface.png"); click(GuiText.Priority.text().getString()); }
                case 15 -> { require(mc.screen instanceof PriorityScreen, "cross-dimension priority submenu"); ((NumberEntryWidget)field(PriorityScreen.class, "priority")).setLongValue(654); }
                case 16 -> {
                    server(() -> {
                        require(((InterfaceBlockEntity)mc.getSingleplayerServer().getLevel(Level.NETHER).getBlockEntity(FAR)).getPriority() == 654, "Nether target not configured");
                        require(((InterfaceBlockEntity)mc.getSingleplayerServer().overworld().getBlockEntity(FAR)).getPriority() == 321, "wrong-dimension target changed");
                    });
                    click(tr("return_devices"));
                }
                case 17 -> { require(searchValue().equals("异维接口"), "cross-dimension return view"); search(panelSearch); }
                case 18 -> { require(snapshot().devices() == 1, "part face search"); row(0); }
                case 19 -> { row(1); click(tr("configure")); }
                case 20 -> {
                    require(nativeMenu() instanceof InterfaceMenu && nativeMenu().getTarget() instanceof AEBasePart part && part.getSide() == Direction.SOUTH,
                            "remote part snapshot and side"); capture("remote-panel.png"); click(tr("return_devices"));
                }
                case 21 -> { require(searchValue().equals(panelSearch), "part return view"); search("ae2lt:overloaded_pattern_provider"); }
                case 22 -> { require(snapshot().devices() == 1, "LT provider search"); row(0); }
                case 23 -> { row(1); click(tr("configure")); }
                case 24 -> { require(nativeMenu() instanceof OverloadedPatternProviderMenu, "native LT provider menu"); capture("remote-lt-provider.png"); click(tr("return_devices")); }
                case 25 -> { require(searchValue().contains("overloaded_pattern_provider"), "LT provider return view"); search("ae2lt:advanced_wireless_overloaded_controller"); }
                case 26 -> { require(snapshot().devices() == 1, "controller search"); row(0); }
                case 27 -> { row(1); click(tr("configure")); }
                case 28 -> {
                    require(mc.screen instanceof FrequencyScreen frequency && frequency.getMenu().hasParentMenu(), "frequency controller as submenu");
                    var pageField = FrequencyScreen.class.getDeclaredField("currentTab"); pageField.setAccessible(true);
                    if (pageField.get(mc.screen) == com.moakiee.ae2lt.menu.FrequencyPage.TAB_HOME) {
                        capture("remote-controller.png"); click(tr("connections")); return;
                    }
                    require(pageField.get(mc.screen) == com.moakiee.ae2lt.menu.FrequencyPage.TAB_CONNECTION,
                            "remote frequency submenu retains its connection list");
                    assertRemoteNavigation();
                    capture("remote-controller-links.png"); net.neoforged.neoforge.network.PacketDistributor.sendToServer(appeng.core.network.serverbound.SwitchGuisPacket.returnToParentMenu());
                }
                case 29 -> {
                    require(snapshot().devices() == 1 && searchValue().contains("advanced_wireless_overloaded_controller"), "controller returned to device view");
                    search("");
                }
                case 30 -> {
                    require(snapshot().rows().stream().anyMatch(r -> r.group()) && snapshot().rows().stream().anyMatch(r -> !r.group()), "tree contains both headers and children");
                    capture("network-tree-expanded.png");
                    int index = java.util.stream.IntStream.range(0, snapshot().rows().size())
                            .filter(i -> snapshotUnchecked().rows().get(i).group() && snapshotUnchecked().rows().get(i).state().equals("expanded"))
                            .findFirst().orElseThrow();
                    var header = snapshot().rows().get(index); treeType = header.target().type(); treeCount = header.count(); treeTotal = snapshot().total();
                    row(index); require(snapshot() != null, "collapsing cleared the visible page");
                }
                case 31 -> {
                    require(snapshot().total() == treeTotal - treeCount, "collapse removed wrong rows");
                    require(snapshot().rows().stream().filter(r -> r.group()).count() >= 2, "other groups disappeared");
                    capture("network-tree-collapsed.png");
                    int index = java.util.stream.IntStream.range(0, snapshot().rows().size())
                            .filter(i -> snapshotUnchecked().rows().get(i).group() && snapshotUnchecked().rows().get(i).target().type().equals(treeType))
                            .findFirst().orElseThrow();
                    row(index); require(snapshot() != null, "expanding cleared the visible page");
                }
                case 32 -> {
                    require(snapshot().total() == treeTotal, "expand did not restore child rows");
                    capture("network-tree-expanded.png");
                    ((appeng.client.gui.widgets.Scrollbar)field(NetworkManagementScreen.class, "scrollbar")).setCurrentScroll(2);
                }
                case 33 -> {
                    require(snapshot().offset() == 2, "tree scroll did not settle"); capture("network-tree-scrolled.png");
                    click(Component.translatable("ae2lt.gui.tab.selection").getString());
                }
                case 34 -> {
                    require(mc.screen instanceof FrequencyScreen, "network management returns directly to frequency list");
                    capture("frequency-list-final.png"); click(Component.translatable("ae2lt.gui.tab.setting").getString());
                }
                case 35 -> {
                    require(field(FrequencyScreen.class, "currentTab") == com.moakiee.ae2lt.menu.FrequencyPage.TAB_SETTING,
                            "top settings tab opens directly");
                    capture("frequency-settings-top.png"); clickFrequencyNavigation(FrequencyPage.TAB_DEVICES);
                }
                case 36 -> search("ae2:io_port");
                case 37 -> { require(snapshot().devices() == 1, "IO port search"); row(0); }
                case 38 -> { row(1); capture("remote-io-port-entry.png"); click(tr("configure")); }
                case 39 -> {
                    require(nativeMenu() instanceof appeng.menu.implementations.IOPortMenu, "native remote IO port menu");
                    require(mc.level.getBlockEntity(FAR.east(6)) == null, "IO port client chunk stayed unloaded");
                    capture("remote-io-port.png"); click(tr("return_devices"));
                }
                case 40 -> { require(searchValue().equals("ae2:io_port"), "IO port return view"); search("extendedae:wireless_connect"); }
                case 41 -> { require(snapshot().devices() == 1, "ExtendedAE connector search"); row(0); }
                case 42 -> { row(1); capture("remote-wireless-connector-entry.png"); click(tr("configure")); }
                case 43 -> {
                    require(nativeMenu() instanceof com.glodblock.github.extendedae.container.ContainerWirelessConnector,
                            "native remote ExtendedAE connector menu");
                    require(mc.level.getBlockEntity(FAR.east(8)) == null, "connector client chunk stayed unloaded");
                    capture("remote-wireless-connector.png"); click(tr("return_devices"));
                }
                case 44 -> { require(searchValue().equals("extendedae:wireless_connect"), "connector return view"); search("ae2lt:overloaded_io_port"); }
                case 45 -> { require(snapshot().devices() == 1, "overloaded IO port search"); row(0); }
                case 46 -> { row(1); click(tr("configure")); }
                case 47 -> {
                    var menu = remoteLdlibMenu();
                    require(mc.level.getBlockEntity(FAR.east(10)) == null, "overloaded IO port client chunk stayed unloaded");
                    require(menu.slots.size() == 55, "remote I/O slot count");
                    checkPosition(control("returnDevices"), 168, -18, -24);
                    checkMachineSlot(12, 168, 66, 53);
                    checkMachineSlot(13, 168, 92, 53);
                    quickMove(playerSlot(0));
                    quickMove(playerSlot(1));
                }
                case 48 -> {
                    server(() -> {
                        var port = (com.moakiee.ae2lt.blockentity.OverloadedIOPortBlockEntity)
                                mc.getSingleplayerServer().overworld().getBlockEntity(FAR.east(10));
                        require(port.getMatrixCount() == 8 && !port.getFilterInventory().isEmpty(), "remote I/O slot insertion");
                    });
                    require(remoteLdlibMenu().getSlot(13).getItem().getCount() == 8, "remote matrix stack sync");
                    capture("remote-overloaded-io-port.png");
                    clickElement("returnDevices");
                }
                case 49 -> {
                    require(searchValue().equals("ae2lt:overloaded_io_port"), "overloaded IO port return view");
                    server(() -> mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID())
                            .getInventory().setItem(2, AEItems.FUZZY_CARD.stack()));
                    search("ae2lt:overloaded_interface");
                }
                case 50 -> row(0);
                case 51 -> { row(1); click(tr("configure")); }
                case 52 -> {
                    remoteLdlibMenu();
                    require(mc.level.getBlockEntity(FAR.east(12)) == null, "overloaded interface client chunk stayed unloaded");
                    checkPosition(control("returnDevices"), 253, -18, -24);
                    checkPosition(control(OverloadedInterfaceUi.CONFIG_CELL_ID + 0), 253, 8, 53);
                    checkPosition(control(OverloadedInterfaceUi.STORAGE_CELL_ID + 0), 253, 8, 71);
                    checkPosition(control("interfacePriority"), 253, 152, -5);
                    capture("remote-overloaded-interface.png");
                    clickElement("interfacePriority");
                }
                case 53 -> {
                    require(mc.screen instanceof PriorityScreen, "overloaded interface priority submenu");
                    ((NumberEntryWidget) field(PriorityScreen.class, "priority")).setLongValue(321);
                }
                case 54 -> {
                    server(() -> require(overloadedInterface().getPriority() == 321,
                            "remote priority did not reach the overloaded interface"));
                    clickSubMenuBack();
                }
                case 55 -> {
                    remoteLdlibMenu();
                    clickElement(OverloadedInterfaceUi.AMOUNT_BUTTON_ID + 0);
                }
                case 56 -> {
                    require(mc.player.containerMenu instanceof appeng.menu.implementations.SetStockAmountMenu,
                            "overloaded interface amount submenu");
                    clickSubMenuBack();
                }
                case 57 -> {
                    remoteLdlibMenu();
                    quickMove(playerSlot(2));
                }
                case 58 -> {
                    server(() -> require(overloadedInterface().getUpgrades().isInstalled(AEItems.FUZZY_CARD),
                            "remote interface upgrade insertion"));
                    var installed = remoteLdlibMenu().slots.stream()
                            .filter(slot -> slot.container != mc.player.getInventory()
                                    && slot.getItem().is(AEItems.FUZZY_CARD.asItem()))
                            .findFirst().orElseThrow();
                    quickMove(installed);
                }
                case 59 -> {
                    server(() -> require(!overloadedInterface().getUpgrades().isInstalled(AEItems.FUZZY_CARD),
                            "remote interface upgrade removal"));
                    require(mc.player.getInventory().countItem(AEItems.FUZZY_CARD.asItem()) == 1,
                            "remote interface upgrade did not return to inventory");
                    clickElement("returnDevices");
                }
                case 60 -> {
                    require(searchValue().equals("ae2lt:overloaded_interface"), "overloaded interface return view");
                    capture("remote-native-menus-return.png"); finish(null); return;
                }
            }
            phase++;
        } catch (Throwable problem) { finish(problem); }
    }
    private static com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity overloadedInterface() {
        return (com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity) Minecraft.getInstance()
                .getSingleplayerServer().overworld().getBlockEntity(FAR.east(12));
    }

    private static void assertRemoteNavigation() throws Exception {
        var screen = (FrequencyScreen) Minecraft.getInstance().screen;
        var tree = (ModularUI) field(FrequencyScreen.class, "inputUi");
        var buttons = tree.getAllElements().stream().filter(e -> FrequencyPage.NAVIGATION.stream()
                .anyMatch(page -> page.widgetId().equals(e.getId()))).toList();
        require(!screen.getMenu().supportsManagement() && buttons.size() == 4, "remote frequency has four real LDLib tabs");
        require(tree.getAllElements().stream().noneMatch(e -> FrequencyPage.NAVIGATION.stream()
                .anyMatch(page -> page.isManagement() && page.widgetId().equals(e.getId()))),
                "remote submenu exposed recursive management entry");
        require(buttons.stream().filter(e -> e.hasClass("frequency-navigation-selected")).count() == 1,
                "exactly one selected navigation page");
        int index = 0;
        for (var page : FrequencyPage.NAVIGATION) {
            if (page.isManagement()) continue;
            var matches = buttons.stream().filter(e -> page.widgetId().equals(e.getId())).toList();
            require(matches.size() == 1, "remote navigation tab present " + page);
            var button = matches.getFirst();
            require(button.getModularUI() == tree && button.isVisible() && button.isDisplayed(), "remote live navigation tab " + page);
            require(Math.round(button.getPositionX()) == screen.getGuiLeft() + 8 + index++ * 24
                    && Math.round(button.getPositionY()) == screen.getGuiTop() + FrequencyNavigation.TAB_TOP
                    && Math.round(button.getSizeWidth()) == 20 && Math.round(button.getSizeHeight()) == 20,
                    "remote navigation tab moved " + page);
            require(button.hasClass("frequency-navigation-selected") == (page == FrequencyPage.TAB_HOME),
                    "remote connection page retains home navigation highlight");
        }
    }
    private static void clickFrequencyNavigation(FrequencyPage page) throws Exception {
        var screen = Minecraft.getInstance().screen;
        var tree = (ModularUI) field(FrequencyScreen.class, "inputUi");
        var matches = tree.getAllElements().stream().filter(e -> page.widgetId().equals(e.getId())).toList();
        require(matches.size() == 1, "exactly one real LDLib frequency tab " + page);
        var button = matches.getFirst();
        require(button.getModularUI() == tree && button.isVisible() && button.isDisplayed() && button.isActive(), "active frequency tab " + page);
        float x = button.getPositionX() + button.getSizeWidth() / 2;
        float y = button.getPositionY() + button.getSizeHeight() / 2;
        tree.refreshHoveredElementAtScreen(x, y);
        require(tree.getLastHoveredElement() == button, "frequency tab hit target " + page);
        require(screen.mouseClicked(x, y, 0), "frequency tab click " + page);
        screen.mouseReleased(x, y, 0);
    }

    private static Slot playerSlot(int index) {
        var player = Minecraft.getInstance().player;
        return player.containerMenu.slots.stream()
                .filter(slot -> slot.container == player.getInventory() && slot.getContainerSlot() == index)
                .findFirst().orElseThrow();
    }

    private static void quickMove(Slot slot) {
        var mc = Minecraft.getInstance();
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, slot.index, 0,
                ClickType.QUICK_MOVE, mc.player);
    }

    private static boolean machinesOnly() {
        return Boolean.getBoolean("ae2lt.remoteMachineProbeOnly");
    }

    private static com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu remoteLdlibMenu() {
        var menu = Minecraft.getInstance().player.containerMenu;
        require(menu instanceof com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu nativeMenu
                && nativeMenu.uiHolder instanceof com.moakiee.ae2lt.ui.RemoteMachineUi, "remote LDLib menu");
        return (com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu) menu;
    }
    private static UIElement control(String id) {
        return ModularUI.of(Minecraft.getInstance().screen).ui.selectId(id).findFirst().orElseThrow();
    }

    private static void checkMachineSlot(int index, int height, int x, int y) {
        var slot = ModularUI.of(Minecraft.getInstance().screen).getAllElements().stream()
                .filter(ItemSlot.class::isInstance).map(ItemSlot.class::cast)
                .filter(element -> element.getSlot().index == index).findFirst().orElseThrow();
        checkPosition(slot, height, x, y);
    }

    private static void checkPosition(UIElement element, int height, int x, int y) {
        var screen = Minecraft.getInstance().screen;
        require(element.getPositionX() == (screen.width - 176) / 2 + x
                        && element.getPositionY() == (screen.height - height) / 2 + y,
                "remote control moved from GUI-local " + x + "," + y + " to screen "
                        + element.getPositionX() + "," + element.getPositionY());
    }

    private static void clickElement(String id) {
        var screen = Minecraft.getInstance().screen;
        var ui = ModularUI.of(screen);
        var element = control(id);
        float x = element.getPositionX() + element.getSizeWidth() / 2;
        float y = element.getPositionY() + element.getSizeHeight() / 2;
        ui.refreshHoveredElement(x, y);
        screen.mouseClicked(x, y, 0);
        screen.mouseReleased(x, y, 0);
    }
    private static void clickSubMenuBack() {
        var button = Minecraft.getInstance().screen.children().stream()
                .filter(b -> b.getClass() == appeng.client.gui.widgets.TabButton.class)
                .map(Button.class::cast).findFirst().orElseThrow();
        clickButton(button);
    }
    private static appeng.menu.AEBaseMenu nativeMenu() {
        require(Minecraft.getInstance().screen instanceof AEBaseScreen<?>, "native AE2 screen open");
        return ((AEBaseScreen<?>)Minecraft.getInstance().screen).getMenu();
    }
    private static Object field(Class<?> type, String name) throws Exception {
        var field = type.getDeclaredField(name); field.setAccessible(true); return field.get(Minecraft.getInstance().screen);
    }
    private static ManagementSnapshot snapshot() throws Exception {
        require(Minecraft.getInstance().screen instanceof NetworkManagementScreen, "management screen open");
        var snapshot = (ManagementSnapshot) field(NetworkManagementScreen.class, "snapshot"); require(snapshot != null, "snapshot ready"); return snapshot;
    }
    private static ManagementSnapshot snapshotUnchecked() {
        try { return snapshot(); } catch (Exception e) { throw new AssertionError(e); }
    }
    private static void search(String value) throws Exception {
        ((AETextField)field(NetworkManagementScreen.class, "search")).setValue(value);
        var retained = snapshot();
        int serial = (int)field(NetworkManagementScreen.class, "serial");
        var screen = (NetworkManagementScreen)Minecraft.getInstance().screen;
        screen.receive(new com.moakiee.ae2lt.network.NetworkManagementSyncPacket(screen.getMenu().containerId, serial - 1,
                "", new ManagementSnapshot(999, 999, 0, new double[5], false, java.util.List.of())));
        require(snapshot() == retained, "stale response replaced the current visible page");
    }
    private static String searchValue() throws Exception { return ((AETextField)field(NetworkManagementScreen.class, "search")).getValue(); }
    private static void row(int index) throws Exception { clickButton(((Button[])field(NetworkManagementScreen.class, "rowButtons"))[index]); }
    private static String tr(String key) { return Component.translatable("ae2lt.management." + key).getString(); }
    private static void click(String label) {
        var button = Minecraft.getInstance().screen.children().stream()
                .filter(e -> e instanceof Button b && b.active && b.visible && (b.getMessage().getString().equals(label)
                        || b instanceof appeng.client.gui.widgets.ITooltip t && t.getTooltipMessage().stream().anyMatch(c -> c.getString().equals(label))))
                .map(e -> (Button)e).findFirst().orElseThrow(() -> new AssertionError("button missing " + label));
        clickButton(button);
    }
    private static void clickButton(Button button) {
        var screen = Minecraft.getInstance().screen;
        double x = button.getX() + button.getWidth() / 2., y = button.getY() + button.getHeight() / 2.;
        require(screen.mouseClicked(x, y, 0), "native click accepted"); screen.mouseReleased(x, y, 0);
    }
    private static void capture(String name) throws Exception {
        var mc = Minecraft.getInstance(); try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) { image.writeToFile(mc.gameDirectory.toPath().resolve(name)); }
    }
    private static void server(Runnable action) { Minecraft.getInstance().getSingleplayerServer().execute(() -> { try { action.run(); } catch (Throwable t) { failure = t; } }); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static void finish(Throwable problem) {
        done = true;
        String result;
        if (problem != null) {
            result = "REMOTE_DEVICE_CLIENT_FAIL phase=" + phase + ": " + problem;
        } else {
            result = "REMOTE_DEVICE_CLIENT_PASS: overloaded I/O and interface slot coordinates and insertion, "
                    + "upgrade removal, priority setting, amount editor round trip and preserved management view";
            if (!machinesOnly()) result += "; legacy remote and cross-dimension scenarios";
        }
        System.out.println(result); if (problem != null) problem.printStackTrace();
        try { java.nio.file.Files.writeString(Minecraft.getInstance().gameDirectory.toPath().resolve("remote-device-result.txt"), result); } catch (Exception ignored) {}
        Minecraft.getInstance().stop();
    }
}
