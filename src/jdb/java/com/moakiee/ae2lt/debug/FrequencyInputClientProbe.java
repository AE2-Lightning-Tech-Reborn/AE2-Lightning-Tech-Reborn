package com.moakiee.ae2lt.debug;

import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.utils.KeyState;
import com.moakiee.ae2lt.client.frequency.ClientFrequencyCache;
import com.moakiee.ae2lt.client.gui.FrequencyNavigation;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.grid.WirelessFrequency;
import com.moakiee.ae2lt.grid.WirelessFrequencyManager;
import com.moakiee.ae2lt.item.OverloadedFrequencyCardItem;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.FrequencyPage;
import com.moakiee.ae2lt.network.SyncFrequencyDetailPacket;
import com.moakiee.ae2lt.network.SyncFrequencyListPacket;
import com.moakiee.ae2lt.registry.ModItems;
import com.mojang.authlib.GameProfile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

/** Screen-event and real packet acceptance, opt-in and restricted to a disposable save. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class FrequencyInputClientProbe {
    private static int ticks, phase, owned, locked, readonly;
    private static volatile Throwable serverFailure;
    private static boolean done;
    private static boolean worldRequested;
    private static ModularUI previousUi;
    private static final net.minecraft.core.BlockPos BASE = new net.minecraft.core.BlockPos(0, 100, 0);
    private static final net.minecraft.core.BlockPos LOCAL = BASE.east(2);
    private static final net.minecraft.core.BlockPos FAR = BASE.east(200);
    private static final UUID OTHER = UUID.fromString("083138ba-7163-485b-8e8c-dbf9a77e02c9");

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.frequencyInputProbe") || done) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (Boolean.getBoolean("ae2lt.frequencyInputGenerateWorld") && !worldRequested
                && mc.getOverlay() == null && (mc.screen instanceof net.minecraft.client.gui.screens.TitleScreen
                    || mc.screen instanceof net.minecraft.client.gui.screens.AccessibilityOnboardingScreen)) {
            worldRequested = true;
            var rules = new net.minecraft.world.level.GameRules();
            rules.getRule(net.minecraft.world.level.GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel("FrequencyInput-" + System.currentTimeMillis(),
                    new net.minecraft.world.level.LevelSettings("Frequency input validation", GameType.CREATIVE,
                            false, net.minecraft.world.Difficulty.PEACEFUL, true, rules,
                            net.minecraft.world.level.WorldDataConfiguration.DEFAULT),
                    new net.minecraft.world.level.levelgen.WorldOptions(0, false, false),
                    access -> access.registryOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET)
                            .getOrThrow(net.minecraft.world.level.levelgen.presets.WorldPresets.FLAT)
                            .createWorldDimensions(),
                    mc.screen);
            return;
        }
        if (++ticks % 20 != 0) return;
        try {
            require(ticks < 2400, "timeout at phase " + phase);
            if (mc.player == null || mc.getSingleplayerServer() == null) return;
            if (serverFailure != null) throw new AssertionError("server assertion", serverFailure);
            switch (phase++) {
                case 0 -> {
                    mc.setScreen(null);
                    mc.getWindow().setTitle("Frequency input QA - disposable world");
                    mc.getWindow().setWindowed(1100, 800);
                    mc.options.guiScale().set(2);
                    mc.options.renderDistance().set(3);
                    mc.resizeDisplay();
                    server(p -> {
                        p.setGameMode(GameType.CREATIVE);
                        p.getInventory().clearContent();
                        var manager = WirelessFrequencyManager.get();
                        owned = manager.createFrequency(p, "Owned Input QA", 0x1E90FF,
                                FrequencySecurityLevel.ENCRYPTED, "OriginalPass").getId();
                        var other = FakePlayerFactory.get(p.serverLevel(), new GameProfile(OTHER, "InputOther"));
                        locked = manager.createFrequency(other, "Locked Input QA", 0x00FF00,
                                FrequencySecurityLevel.ENCRYPTED, "LockPass").getId();
                        readonly = manager.createFrequency(other, "Readonly Input QA", 0xFFFFFF,
                                FrequencySecurityLevel.PUBLIC, "").getId();
                        openCard(p, owned);
                    });
                }
                case 1 -> {
                    require(screen().getMenu().isCardMode(), "held-card entry");
                    nav(FrequencyPage.TAB_SETTING);
                }
                case 2 -> {
                    assertTree();
                    bounds(field("nameField"), 12, 34, 216, 12);
                    bounds(field("passwordField"), 12, 88, 216, 12);
                    focus("passwordField", 12, 88);
                    key(GLFW.GLFW_KEY_LEFT, 0);
                    key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                    key(GLFW.GLFW_KEY_C, GLFW.GLFW_MOD_CONTROL);
                    require(pristine(), "navigation/select/copy cleared pristine password");
                    require(field("passwordField").getValue().equals("••••••••"), "password sentinel changed");
                    capture("01-pristine-password.png");
                    key(GLFW.GLFW_KEY_BACKSPACE, 0);
                    require(!pristine() && field("passwordField").getValue().isEmpty(), "first backspace did not clear sentinel");
                    type("TypePass");
                    require(field("passwordField").getValue().equals("TypePass"), "first typed password");
                    focus("nameField", 12, 34);
                    replace("Renamed Input QA");
                    require(field("nameField").getValue().equals("Renamed Input QA"), "typed rename including inventory key");
                    clickKey("ae2lt.gui.button.apply");
                    pass("root ownership, fixed field coordinates, password navigation/select/copy, first backspace/typing, rename event");
                }
                case 3 -> {
                    server(p -> {
                        var f = frequency(owned);
                        require(f.getName().equals("Renamed Input QA"), "rename packet did not persist");
                        require(f.getPassword().equals(WirelessFrequency.hashPassword("TypePass", owned)), "typed password packet");
                    });
                    nav(FrequencyPage.TAB_SELECTION);
                }
                case 4 -> {
                    bounds(field("selectionSearchField"), 8, 22, 224, 12);
                    focus("selectionSearchField", 8, 22);
                    type("Locked");
                }
                case 5 -> {
                    require(field("selectionSearchField").getValue().equals("Locked") && field("selectionSearchField").isFocused(),
                            "search text/focus lost during per-character rebuild");
                    require(rows() == 1, "search did not filter list");
                    field("selectionSearchField").setCursor(3);
                    field("selectionSearchField").setSelection(1, 3);
                    previousUi = ui();
                    server(p -> PacketDistributor.sendToPlayer(p, SyncFrequencyListPacket.fromServer()));
                }
                case 6 -> {
                    var search = field("selectionSearchField");
                    require(previousUi.isRemoved() && previousUi != ui(), "old search tree not disposed");
                    require(search.isFocused() && search.getCursorPos() == 3
                            && search.getSelectionStart() == 1 && search.getSelectionEnd() == 3, "search selection lost on cache refresh");
                    capture("02-search-selection.png");
                    clickAt(20, 28, 1);
                }
                case 7 -> {
                    require(field("selectionSearchField").getValue().isEmpty() && rows() == 3, "right-click search clear");
                    type("Locked");
                }
                case 8 -> {
                    clickContaining("Locked Input QA");
                    pass("live search/list filtering, cache rebuild focus/cursor/selection, root disposal, right-click clear");
                }
                case 9 -> {
                    require((int) value("passwordPromptFreqId") == locked, "encrypted row prompt");
                    bounds(field("passwordPromptField"), 24, 80, 192, 12);
                    require(field("passwordPromptField").isFocused(), "prompt autofocus");
                    paste("WrongPass");
                    key(GLFW.GLFW_KEY_ENTER, 0);
                }
                case 10 -> {
                    require((int) value("passwordPromptFreqId") == locked, "bad password dismissed prompt");
                    capture("03-wrong-password.png");
                    key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                    paste("LockPass");
                    key(GLFW.GLFW_KEY_ENTER, 0);
                }
                case 11 -> {
                    require(screen().getMenu().getCurrentFrequencyId() == locked && (int) value("passwordPromptFreqId") == 0,
                            "correct pasted password did not unlock");
                    server(p -> require(frequency(locked).isMember(p), "unlock packet did not enroll player"));
                    nav(FrequencyPage.TAB_SETTING);
                    pass("password prompt autofocus/coordinates, wrong-password retention, paste/Enter encrypted unlock and server membership");
                }
                case 12 -> {
                    focus("nameField", 12, 34);
                    var name = field("nameField");
                    require(!name.isEditable(), "nonmanager name is writable");
                    key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                    require(name.getHighlighted().equals("Locked Input QA"), "readonly select-all");
                    key(GLFW.GLFW_KEY_C, GLFW.GLFW_MOD_CONTROL);
                    require(mc.keyboardHandler.getClipboard().equals("Locked Input QA"), "readonly copy");
                    type("x");
                    key(GLFW.GLFW_KEY_BACKSPACE, 0);
                    paste("blocked");
                    clickAt(20, 40, 1);
                    require(name.getValue().equals("Locked Input QA"), "readonly mutation accepted");
                    var s = screen();
                    int x = s.getGuiLeft() + 14;
                    int y = s.getGuiTop() + 40;
                    ui().refreshHoveredElementAtScreen(x, y);
                    require(s.mouseClicked(x, y, 0), "readonly drag press");
                    s.mouseDragged(x + 101, y, 0, 101, 0);
                    s.mouseReleased(x + 101, y, 0);
                    require(!name.getHighlighted().isEmpty(), "readonly native drag selection");
                    capture("04-readonly-selection.png");
                    clickKey("ae2lt.gui.button.back");
                    pass("readonly Ctrl+A/C, clipboard, native drag selection, blocked typing/delete/paste/right-click");
                }
                case 13 -> {
                    focus("selectionSearchField", 8, 22);
                    key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                    key(GLFW.GLFW_KEY_BACKSPACE, 0);
                }
                case 14 -> clickContaining("Renamed Input QA");
                case 15 -> nav(FrequencyPage.TAB_SETTING);
                case 16 -> {
                    require(pristine(), "reopened owner settings should be pristine");
                    focus("passwordField", 12, 88);
                    paste("123456789012345678901234");
                    require(field("passwordField").getValue().equals("1234567890123456") && !pristine(), "first paste/length clipping");
                    key(GLFW.GLFW_KEY_Z, GLFW.GLFW_MOD_CONTROL);
                    require(!field("passwordField").getValue().contains("•"), "undo restored password sentinel");
                    replace("PastePass");
                    focus("nameField", 12, 34);
                    key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                    paste("N".repeat(100));
                    require(field("nameField").getRawText().length() == WirelessFrequency.MAX_NAME_LENGTH
                            && !field("nameField").isError(), "name paste clipping");
                    replace("Renamed Input QA");
                    clickKey("ae2lt.gui.button.apply");
                }
                case 17 -> {
                    server(p -> require(frequency(owned).getPassword().equals(WirelessFrequency.hashPassword("PastePass", owned)),
                            "first pasted password packet"));
                    capture("05-renamed-password.png");
                    previousUi = ui();
                    mc.getWindow().setWindowed(1102, 802);
                    mc.resizeDisplay();
                }
                case 18 -> {
                    assertTree();
                    require(previousUi.isRemoved() && ui() != previousUi, "resize leaked old root");
                    bounds(field("nameField"), 12, 34, 216, 12);
                    require(field("nameField").getValue().equals("Renamed Input QA"), "resize lost form draft");
                    focus("nameField", 12, 34);
                    previousUi = ui();
                    key(GLFW.GLFW_KEY_ESCAPE, 0);
                    require(mc.screen == null && previousUi.isRemoved(), "Escape from input did not close/dispose");
                    pass("first password paste/undo, name/password clipping, server password hash, resize/draft/coordinates, focused Escape");
                }
                case 19 -> server(p -> openCard(p, -1));
                case 20 -> nav(FrequencyPage.TAB_SELECTION);
                case 21 -> clickContaining("Locked Input QA");
                case 22 -> {
                    // Membership was granted earlier; this row should select without another prompt.
                    require((int) value("passwordPromptFreqId") == 0 && screen().getMenu().getCurrentFrequencyId() == locked,
                            "unlocked member was prompted again");
                    nav(FrequencyPage.TAB_SELECTION);
                    server(p -> openCard(p, readonly));
                }
                case 23 -> nav(FrequencyPage.TAB_SETTING);
                case 24 -> {
                    require(!field("passwordField").isVisible(), "public password input visible");
                    focus("nameField", 12, 34);
                    key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
                    key(GLFW.GLFW_KEY_C, GLFW.GLFW_MOD_CONTROL);
                    require(mc.keyboardHandler.getClipboard().equals("Readonly Input QA"), "public readonly copy");
                    capture("06-public-readonly.png");
                    nav(FrequencyPage.TAB_SELECTION);
                }
                case 25 -> clickKey("ae2lt.gui.tab.create");
                case 26 -> {
                    focus("nameField", 12, 34);
                    type("Created Input QA");
                    while (value("editSecurity") != FrequencySecurityLevel.ENCRYPTED) {
                        var security = (FrequencySecurityLevel) value("editSecurity");
                        clickKey("ae2lt.gui.security." + security.name().toLowerCase(java.util.Locale.ROOT));
                    }
                    focus("passwordField", 12, 88);
                    paste("CreatePass");
                    capture("07-create-encrypted.png");
                    clickKey("ae2lt.gui.button.create");
                }
                case 27 -> {
                    require(ClientFrequencyCache.getAllFrequenciesSorted().stream().anyMatch(f -> f.name().equals("Created Input QA")),
                            "create packet/list response");
                    server(p -> require(WirelessFrequencyManager.get().getAllFrequencies().stream().anyMatch(f ->
                            f.getName().equals("Created Input QA") && f.getSecurity() == FrequencySecurityLevel.ENCRYPTED
                            && f.getPassword().equals(WirelessFrequency.hashPassword("CreatePass", f.getId()))), "encrypted create server state"));
                    pass("member selection skips unlock, public readonly copy/hidden password, encrypted creation packet");
                    // Reset the foreign membership to exercise both prompt Escape routes.
                    server(p -> {
                        var other = FakePlayerFactory.get(p.serverLevel(), new GameProfile(OTHER, "InputOther"));
                        require(frequency(locked).changeMembership(other, p.getUUID(), WirelessFrequency.MEMBERSHIP_CANCEL)
                                == WirelessFrequency.RESPONSE_SUCCESS, "fixture membership removal");
                        SyncFrequencyDetailPacket.sendInitialMembersIfNeeded(p, locked);
                        openCard(p, -1);
                    });
                }
                case 28 -> nav(FrequencyPage.TAB_SELECTION);
                case 29 -> clickContaining("Locked Input QA");
                case 30 -> {
                    require((int) value("passwordPromptFreqId") == locked, "optional unlock prompt missing");
                    key(GLFW.GLFW_KEY_ESCAPE, 0);
                }
                case 31 -> {
                    require(mc.screen instanceof FrequencyScreen && (int) value("passwordPromptFreqId") == 0,
                            "optional prompt Escape did not return to list");
                    server(p -> openCard(p, locked));
                }
                case 32 -> {
                    require((boolean) value("passwordPromptLocksScreen"), "bound encrypted card missing mandatory prompt");
                    previousUi = ui();
                    key(GLFW.GLFW_KEY_ESCAPE, 0);
                }
                case 33 -> {
                    require(mc.screen == null && previousUi.isRemoved(), "mandatory prompt Escape did not close screen");
                    pass("optional prompt Escape returns to list; mandatory prompt Escape closes and disposes");
                    server(p -> {
                        p.closeContainer();
                        var level = p.serverLevel();
                        p.teleportTo(level, 0.5, 101, 2.5, java.util.Set.of(), 180, 0);
                        p.getAbilities().flying = true;
                        p.onUpdateAbilities();
                        level.setBlockAndUpdate(BASE, com.moakiee.ae2lt.registry.ModBlocks.ADVANCED_WIRELESS_OVERLOADED_CONTROLLER.get().defaultBlockState());
                        level.setBlockAndUpdate(BASE.below(), appeng.core.definitions.AEBlocks.CREATIVE_ENERGY_CELL.block().defaultBlockState());
                        level.setBlockAndUpdate(LOCAL, com.moakiee.ae2lt.registry.ModBlocks.ATMOSPHERIC_IONIZER.get().defaultBlockState());
                        level.setChunkForced(FAR.getX() >> 4, FAR.getZ() >> 4, true);
                        level.setBlockAndUpdate(FAR, com.moakiee.ae2lt.registry.ModBlocks.WIRELESS_RECEIVER.get().defaultBlockState());
                        controller(p).setFrequency(owned);
                        ((com.moakiee.ae2lt.api.frequency.FrequencyBindingHost) level.getBlockEntity(LOCAL)).setFrequency(owned);
                        ((com.moakiee.ae2lt.api.frequency.FrequencyBindingHost) level.getBlockEntity(FAR)).setFrequency(owned);
                    });
                }
                case 34 -> server(p -> {
                    var receiver = (com.moakiee.ae2lt.blockentity.WirelessReceiverBlockEntity) p.serverLevel().getBlockEntity(FAR);
                    var root = controller(p).getMainNode().getNode();
                    var node = receiver.getMainNode().getNode();
                    require(root != null && node != null, "remote nodes not ready");
                    if (root.getGrid() != node.getGrid()) appeng.api.networking.GridHelper.createConnection(root, node);
                    require(com.moakiee.ae2lt.ui.NativeUi.open(p, p.serverLevel().getBlockEntity(LOCAL)), "local machine entry");
                });
                case 35 -> {
                    require(mc.screen instanceof com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen, "local native machine screen");
                    capture("08-local-machine-entry.png");
                    clickNativeFrequency();
                }
                case 36 -> {
                    require(!screen().getMenu().isCardMode() && screen().getMenu().hasParentMenu(), "machine frequency parent");
                    nav(FrequencyPage.TAB_SETTING);
                }
                case 37 -> {
                    assertTree();
                    focus("nameField", 12, 34);
                    replace("Return Input QA");
                    clickKey("ae2lt.gui.button.apply");
                }
                case 38 -> {
                    server(p -> require(frequency(owned).getName().equals("Return Input QA"), "local machine rename packet"));
                    capture("09-local-frequency.png");
                    parentBack();
                }
                case 39 -> {
                    require(mc.screen instanceof com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen, "frequency parent return to native machine");
                    pass("original left machine frequency entry, device rename packet, parent return button and native menu");
                    server(p -> com.moakiee.ae2lt.menu.NetworkManagementMenu.open(p, controller(p), false));
                }
                case 40 -> server(p -> {
                    require(p.containerMenu instanceof com.moakiee.ae2lt.menu.NetworkManagementMenu, "management menu entry");
                    var receiver = (com.moakiee.ae2lt.blockentity.WirelessReceiverBlockEntity) p.serverLevel().getBlockEntity(FAR);
                    var session = new com.moakiee.ae2lt.logic.management.RemoteDeviceSession(
                            (com.moakiee.ae2lt.menu.NetworkManagementMenu) p.containerMenu,
                            receiver.getMainNode().getNode(), UUID.randomUUID(),
                            com.moakiee.ae2lt.logic.management.ManagementQuery.initial(com.moakiee.ae2lt.logic.management.ManagementMode.DEVICES));
                    require(session.open(p), "remote receiver configuration entry");
                });
                case 41 -> {
                    require(screen().getMenu().getBlockPos().equals(FAR) && screen().getMenu().hasParentMenu(), "remote FrequencyMenu target/parent");
                    require(mc.level.getBlockEntity(FAR) == null, "remote target chunk should be absent on client");
                    nav(FrequencyPage.TAB_SETTING);
                }
                case 42 -> {
                    assertTree();
                    focus("nameField", 12, 34);
                    replace("Remote Input QA");
                    clickKey("ae2lt.gui.button.apply");
                }
                case 43 -> {
                    server(p -> require(frequency(owned).getName().equals("Remote Input QA"), "remote rename packet"));
                    capture("10-remote-frequency.png");
                    parentBack();
                }
                case 44 -> {
                    require(mc.player.containerMenu instanceof com.moakiee.ae2lt.menu.NetworkManagementMenu, "remote frequency return to management");
                    capture("11-remote-parent-return.png");
                    pass("remote receiver entry with unloaded client chunk, root input rename packet, return to management parent");
                    finish(null);
                }
                default -> throw new AssertionError("unknown phase");
            }
        } catch (Throwable failure) {
            finish(failure);
        }
    }

    private static FrequencyScreen screen() {
        require(Minecraft.getInstance().screen instanceof FrequencyScreen, "FrequencyScreen required at " + (phase - 1));
        return (FrequencyScreen) Minecraft.getInstance().screen;
    }
    private static Object value(String name) {
        try {
            var f = FrequencyScreen.class.getDeclaredField(name);
            f.setAccessible(true);
            return f.get(screen());
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static TextField field(String name) { return (TextField) value(name); }
    private static ModularUI ui() { return (ModularUI) value("inputUi"); }
    private static boolean pristine() { return (boolean) value("settingsPasswordPristine"); }
    private static int rows() { return ((java.util.List<?>) value("currentRowButtons")).size(); }
    private static void assertTree() {
        assertNavigation();
        require(screen().children().stream().filter(c -> c instanceof ModularUI.ModularUIWidget).count() == 1, "expected one input root");
        require(ui().getElementsByType(TextField.class).stream().allMatch(f -> f.getModularUI() == ui()), "input outside root");
        require(ui().getAllElements().stream().filter(e -> e instanceof TextField).count() == 2, "form fields missing from root");
    }
    private static void bounds(TextField f, int x, int y, int width, int height) {
        require(Math.round(f.getPositionX()) == screen().getGuiLeft() + x
                && Math.round(f.getPositionY()) == screen().getGuiTop() + y
                && Math.round(f.getSizeWidth()) == width && Math.round(f.getSizeHeight()) == height, "field bounds " + f.getId());
        require(ui().hitTestAtScreen(screen().getGuiLeft() + x + 4, screen().getGuiTop() + y + 6) == f, "field hit target " + f.getId());
    }
    private static void focus(String name, int x, int y) {
        clickAt(x + 5, y + 6, 0);
        require(field(name).isFocused() && screen().getFocused() == ui().getWidget(), "field focus " + name);
    }
    private static void clickAt(int x, int y, int button) {
        var s = screen();
        ui().refreshHoveredElementAtScreen(s.getGuiLeft() + x, s.getGuiTop() + y);
        require(s.mouseClicked(s.getGuiLeft() + x, s.getGuiTop() + y, button), "click " + x + "," + y);
        s.mouseReleased(s.getGuiLeft() + x, s.getGuiTop() + y, button);
    }
    private static void click(Button button) {
        var s = screen();
        require(button.active && s.mouseClicked(button.getX() + button.getWidth() / 2., button.getY() + button.getHeight() / 2., 0), "button " + button.getMessage());
        s.mouseReleased(button.getX() + button.getWidth() / 2., button.getY() + button.getHeight() / 2., 0);
    }
    private static void clickKey(String key) {
        String label = Component.translatable(key).getString();
        click(screen().children().stream().filter(c -> c instanceof Button b && b.visible && b.getMessage().getString().equals(label))
                .map(c -> (Button) c).findFirst().orElseThrow(() -> new AssertionError("missing " + key)));
    }
    private static void clickContaining(String label) {
        click(screen().children().stream().filter(c -> c instanceof Button b && b.visible && b.getMessage().getString().contains(label))
                .map(c -> (Button) c).findFirst().orElseThrow(() -> new AssertionError("missing row " + label + "; buttons=" + screen().children().stream().filter(c -> c instanceof Button).map(c -> ((Button)c).getMessage().getString()).toList())));
    }
    private static UIElement navigationTab(FrequencyPage page) {
        var matches = ui().getAllElements().stream().filter(e -> page.widgetId().equals(e.getId())).toList();
        require(matches.size() == 1, "exactly one real LDLib tab for " + page);
        return matches.getFirst();
    }
    private static void assertNavigation() {
        boolean management = screen().getMenu().supportsManagement();
        var buttons = ui().getAllElements().stream().filter(e -> FrequencyPage.NAVIGATION.stream()
                .anyMatch(page -> page.widgetId().equals(e.getId()))).toList();
        require(buttons.size() == FrequencyPage.NAVIGATION.stream()
                .filter(page -> management || !page.isManagement()).count(), "complete LDLib navigation tree");
        require(buttons.stream().filter(e -> e.hasClass("frequency-navigation-selected")).count() == 1,
                "exactly one selected navigation page");
        var selected = (FrequencyPage) value("currentTab");
        if (selected.isManagement() && !management) selected = FrequencyPage.TAB_HOME;
        int index = 0;
        for (var page : FrequencyPage.NAVIGATION) {
            if (page.isManagement() && !management) {
                require(buttons.stream().noneMatch(e -> page.widgetId().equals(e.getId())),
                        "remote submenu exposed recursive management entry");
                continue;
            }
            var button = navigationTab(page);
            require(button.getModularUI() == ui() && button.isVisible() && button.isDisplayed(), "live navigation tab " + page);
            require(Math.round(button.getPositionX()) == screen().getGuiLeft() + 8 + index++ * 24
                    && Math.round(button.getPositionY()) == screen().getGuiTop() + FrequencyNavigation.TAB_TOP
                    && Math.round(button.getSizeWidth()) == 20 && Math.round(button.getSizeHeight()) == 20,
                    "navigation tab moved " + page);
            require(button.hasClass("frequency-navigation-selected") == (page == selected.navigationPage()),
                    "rendered selection matches current page " + page);
        }
    }
    private static void click(UIElement button) {
        require(button.getModularUI() == ui() && button.isVisible() && button.isDisplayed() && button.isActive(),
                "live active LDLib navigation control " + button.getId());
        float x = button.getPositionX() + button.getSizeWidth() / 2;
        float y = button.getPositionY() + button.getSizeHeight() / 2;
        ui().refreshHoveredElementAtScreen(x, y);
        require(ui().getLastHoveredElement() == button, "LDLib navigation hit target " + button.getId());
        require(screen().mouseClicked(x, y, 0), "LDLib navigation click " + button.getId());
        screen().mouseReleased(x, y, 0);
    }
    private static void nav(FrequencyPage page) {
        assertNavigation();
        click(navigationTab(page.navigationPage()));
    }
    private static void type(String text) {
        for (char c : text.toCharArray()) {
            if (c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c == ' ') key(Character.toUpperCase(c), 0);
            require(screen().charTyped(c, 0), "character " + c);
        }
    }
    private static void replace(String text) {
        key(GLFW.GLFW_KEY_A, GLFW.GLFW_MOD_CONTROL);
        type(text);
    }
    private static void paste(String text) {
        Minecraft.getInstance().keyboardHandler.setClipboard(text);
        key(GLFW.GLFW_KEY_V, GLFW.GLFW_MOD_CONTROL);
    }
    private static void key(int key, int modifiers) {
        KeyState.Source source = code -> switch (code) {
            case GLFW.GLFW_KEY_LEFT_CONTROL, GLFW.GLFW_KEY_RIGHT_CONTROL -> (modifiers & GLFW.GLFW_MOD_CONTROL) != 0;
            case GLFW.GLFW_KEY_LEFT_SHIFT, GLFW.GLFW_KEY_RIGHT_SHIFT -> (modifiers & GLFW.GLFW_MOD_SHIFT) != 0;
            case GLFW.GLFW_KEY_LEFT_ALT, GLFW.GLFW_KEY_RIGHT_ALT -> (modifiers & GLFW.GLFW_MOD_ALT) != 0;
            default -> false;
        };
        try (var ignored = KeyState.scoped(source)) {
            require(screen().keyPressed(key, 0, modifiers), "key " + key);
        }
    }
    private static com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity controller(ServerPlayer p) {
        return (com.moakiee.ae2lt.blockentity.AdvancedWirelessOverloadedControllerBlockEntity) p.serverLevel().getBlockEntity(BASE);
    }
    private static void clickNativeFrequency() {
        var mc = Minecraft.getInstance();
        var menu = (com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerMenu) mc.player.containerMenu;
        var tree = menu.modularUI;
        var button = tree.getAllElements().stream().filter(e -> e.isVisible() && e.isDisplayed()
                && Math.round(e.getSizeWidth()) == 16 && Math.round(e.getSizeHeight()) == 16
                && e.getPositionX() < tree.getLeftPos())
                .max(java.util.Comparator.comparingDouble(e -> e.getPositionY())).orElseThrow();
        float x = button.getPositionX() + 8, y = button.getPositionY() + 8;
        tree.refreshHoveredElementAtScreen(x, y);
        require(mc.screen.mouseClicked(x, y, 0), "left native frequency click");
        mc.screen.mouseReleased(x, y, 0);
    }
    private static void parentBack() {
        var button = ui().ui.selectId("return_to_parent").findFirst().orElseThrow();
        require(Math.round(button.getPositionX()) == screen().getGuiLeft() - 18
                && Math.round(button.getPositionY()) == screen().getGuiTop() + FrequencyNavigation.TAB_TOP,
                "parent button moved");
        require(Math.round(button.getSizeWidth()) == 20 && Math.round(button.getSizeHeight()) == 20,
                "parent button keeps its native LDLib box");
        click(button);
    }
    private static WirelessFrequency frequency(int id) { return WirelessFrequencyManager.get().getFrequency(id); }
    private static void openCard(ServerPlayer p, int id) {
        p.closeContainer();
        var card = new ItemStack(ModItems.OVERLOADED_FREQUENCY_CARD.get());
        if (id > 0) OverloadedFrequencyCardItem.bindFrequency(card, id, p.level().dimension(), p.blockPosition(), p.getUUID());
        p.setItemInHand(InteractionHand.MAIN_HAND, card);
        require(FrequencyMenu.openHeldCard(p, InteractionHand.MAIN_HAND), "open held card");
    }
    private static void server(Consumer<ServerPlayer> action) {
        var mc = Minecraft.getInstance();
        var id = mc.player.getUUID();
        mc.getSingleplayerServer().execute(() -> {
            try { action.accept(mc.getSingleplayerServer().getPlayerList().getPlayer(id)); }
            catch (Throwable failure) { serverFailure = failure; }
        });
    }
    private static Path directory() { return Path.of(System.getProperty("ae2lt.frequencyInputReport")).getParent(); }
    private static void capture(String name) {
        var mc = Minecraft.getInstance();
        mc.execute(() -> Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), message -> record("SCREENSHOT " + name)));
    }
    private static void pass(String text) { record("PASS: " + text); }
    private static void record(String text) {
        try {
            Files.createDirectories(directory());
            Files.writeString(directory().resolve("result.txt"), text + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (java.io.IOException e) { throw new RuntimeException(e); }
    }
    private static void finish(Throwable failure) {
        if (failure != null) {
            failure.printStackTrace();
            record("FAIL: phase=" + (phase - 1) + " " + failure);
        } else record("PASS: frequency input regression complete");
        done = true;
        Minecraft.getInstance().stop();
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
