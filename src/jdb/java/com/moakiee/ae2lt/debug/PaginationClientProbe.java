package com.moakiee.ae2lt.debug;

import java.nio.file.Files;
import java.util.Set;

import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.SlotSemantics;
import appeng.menu.locator.MenuLocators;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.moakiee.ae2lt.ui.machine.OverloadedInterfaceUi;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.blockentity.OverloadedPatternProviderBlockEntity;
import com.moakiee.ae2lt.client.provider.OverloadedPatternProviderScreen;
import com.moakiee.ae2lt.client.provider.OverloadedPatternProviderAdvancedScreen;
import com.moakiee.ae2lt.menu.OverloadedPatternProviderMenu;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;
import com.moakiee.ae2lt.registry.ModBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Items;
import org.lwjgl.glfw.GLFW;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import java.util.List;

/** Opt-in native page button rendering, clicks, scrolling and server synchronization. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PaginationClientProbe {
    private static final BlockPos INTERFACE = new BlockPos(0, 100, 0);
    private static final BlockPos EXTENDED = new BlockPos(2, 100, 0);
    private static final BlockPos REGULAR = new BlockPos(4, 100, 0);
    private static int phase, ticks;
    private static boolean done;
    private static volatile Throwable serverFailure;

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.paginationProbe") || done) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        if (mc.player == null || mc.getSingleplayerServer() == null || ++ticks % 25 != 0) return;
        try {
            if (serverFailure != null) throw new AssertionError("server checks", serverFailure);
            switch (phase) {
                case 0 -> {
                    mc.options.guiScale().set(2);
                    mc.getWindow().setWindowed(1000, 800);
                    mc.resizeDisplay();
                    server(() -> {
                        var p = player();
                        var level = p.serverLevel();
                        for (var pos : BlockPos.betweenClosed(-2, 99, -2, 6, 103, 4)) {
                            level.setBlockAndUpdate(pos, (pos.getY() == 99 ? Blocks.WHITE_CONCRETE : Blocks.AIR).defaultBlockState());
                        }
                        level.setBlockAndUpdate(INTERFACE, ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState());
                        level.setBlockAndUpdate(EXTENDED, ModBlocks.EXTENDED_OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
                        level.setBlockAndUpdate(REGULAR, ModBlocks.OVERLOADED_PATTERN_PROVIDER.get().defaultBlockState());
                        p.setGameMode(GameType.CREATIVE);
                        p.getInventory().clearContent();
                        p.getInventory().setItem(0, PatternDetailsHelper.encodeProcessingPattern(
                                List.of(new GenericStack(AEItemKey.of(Items.IRON_INGOT), 1)),
                                List.of(new GenericStack(AEItemKey.of(Items.GOLD_INGOT), 1))));
                        p.teleportTo(level, 2.5, 101, 3.5, Set.of(), 180, 25);
                    });
                    if (Boolean.getBoolean("ae2lt.providerProbeOnly")) phase = 6;
                }
                case 1 -> open(INTERFACE);
                case 2 -> {
                    require(mc.screen instanceof ModularUIContainerScreen, "interface screen binding");
                    expectPage(0);
                    require(control("interfacePage").isVisible(), "interface page button hidden");
                    capture("interface.png");
                    click(0);
                }
                case 3 -> { expectPage(1); capture("interface-page2.png"); click(1); }
                case 4 -> { expectPage(0); scroll(-1); }
                case 5 -> { expectPage(1); scroll(1); }
                case 6 -> { expectPage(0); click(1); }
                case 7 -> {
                    if (!Boolean.getBoolean("ae2lt.providerProbeOnly")) expectPage(0);
                    open(EXTENDED);
                }
                case 8 -> {
                    require(mc.screen instanceof OverloadedPatternProviderScreen<?>, "provider screen binding");
                    expectPage(0);
                    var screen = (OverloadedPatternProviderScreen<?>) mc.screen;
                    var page = control("providerPage");
                    require(page.isVisible(), "extended provider page button hidden");
                    var nativeButtons = ((VerticalButtonBarAccessor) ((AEBaseScreenAccessor) screen)
                            .ae2lt$getVerticalToolbar()).ae2lt$getButtons();
                    var visibleNative = nativeButtons.stream().filter(button -> button.visible).toList();
                    require(visibleNative.size() >= 2, "native lock and terminal buttons missing");
                    int pageY = visibleNative.getLast().getY() + 3 * 22;
                    require(page.getPositionX() == screen.getGuiLeft() - 15 && page.getPositionY() == pageY,
                            "page button moved from the original toolbar coordinates: " + page.getPositionX() + ", " + page.getPositionY());
                    verifyToolbarPixels(visibleNative);
                    capture("provider.png");
                    click(0);
                }
                case 9 -> {
                    expectPage(1);
                    var screen = (OverloadedPatternProviderScreen<?>) mc.screen;
                    var menu = screen.getMenu();
                    var patterns = menu.getSlots(SlotSemantics.ENCODED_PATTERN);
                    var secondPage = patterns.get(36);
                    require(secondPage.isActive() && !patterns.getFirst().isActive()
                            && secondPage.x == 8 && secondPage.y == 42, "second page slot position or visibility");
                    var hotbar = menu.getSlots(SlotSemantics.PLAYER_HOTBAR).getFirst();
                    clickAt(screen.getGuiLeft() + hotbar.x + 8, screen.getGuiTop() + hotbar.y + 8, 0);
                    clickAt(screen.getGuiLeft() + secondPage.x + 8, screen.getGuiTop() + secondPage.y + 8, 0);
                }
                case 10 -> {
                    server(() -> {
                        var patterns = ((OverloadedPatternProviderMenu) player().containerMenu).getSlots(SlotSemantics.ENCODED_PATTERN);
                        require(!patterns.get(36).getItem().isEmpty() && patterns.getFirst().getItem().isEmpty(),
                                "pattern did not reach its second-page server slot");
                    });
                    capture("provider-page2.png");
                    click(1);
                }
                case 11 -> { expectPage(0); scroll(-1); }
                case 12 -> { expectPage(1); scroll(1); }
                case 13 -> { expectPage(0); open(REGULAR); }
                case 14 -> {
                    expectPage(0);
                    require(((OverloadedPatternProviderMenu) mc.player.containerMenu).getTotalPages() == 1,
                            "regular provider fixture should have only one page");
                    require(!control("providerPage").isVisible(), "single-page button should be hidden");
                    capture("provider-single-page.png");
                    clickControl("providerAdvanced", 0);
                }
                case 15 -> {
                    require(mc.screen instanceof OverloadedPatternProviderAdvancedScreen<?>, "advanced page did not open");
                    require(!control("wirelessStrategy").isActive() && !control("applyParallelism").isActive(),
                            "wired mode did not disable wireless controls");
                    clickControl("wirelessStrategy", 0);
                    capture("provider-advanced-wired.png");
                    clickControl("return", 0);
                }
                case 16 -> clickControl("providerMode", 0);
                case 17 -> {
                    var menu = (OverloadedPatternProviderMenu) mc.player.containerMenu;
                    require(menu.isWirelessMode(), "provider mode action not synced");
                    clickControl("providerAdvanced", 0);
                }
                case 18 -> {
                    var menu = (OverloadedPatternProviderMenu) mc.player.containerMenu;
                    require(control("wirelessStrategy").isActive() && !menu.isEvenDistributionMode(),
                            "wireless toggle state or wired click guard");
                    clickControl("wirelessStrategy", 0);
                    clickControl("wirelessSpeed", 0);
                    clickControl("filteredImport", 0);
                    clickControl("machineAdaptation", 0);
                    clickControl("machineParallelism", 0);
                    var field = (TextField) control("machineParallelism");
                    require(field.isFocused(), "parallelism field did not receive focus");
                    field.setSelection(0, field.getValue().length());
                    require(mc.screen.charTyped('7', 0), "parallelism input not handled");
                    mc.screen.charTyped('x', 0);
                    require(field.getRawText().equals("7"), "parallelism accepted invalid text or dropped valid input");
                    require(mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0), "Enter did not submit parallelism");
                }
                case 19 -> {
                    var menu = (OverloadedPatternProviderMenu) mc.player.containerMenu;
                    require(menu.machineParallelism == 7 && menu.isEvenDistributionMode() && menu.isFastSpeedMode(),
                            "wireless advanced actions not synchronized");
                    capture("provider-advanced-wireless.png");
                    mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
                }
                case 20 -> {
                    require(mc.screen instanceof OverloadedPatternProviderScreen<?>, "escape did not return to the provider");
                    Files.writeString(mc.gameDirectory.toPath().resolve("pagination-result.txt"),
                            "PASS: provider toolbar coordinates; left/right clicks and wheel; second-page slot placement; "
                                    + "single-page hiding; advanced mode gating, typing, server actions and return.");
                    done = true;
                    mc.stop();
                }
                default -> throw new AssertionError("phase " + phase);
            }
            phase++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            try { Files.writeString(mc.gameDirectory.toPath().resolve("pagination-result.txt"), "FAIL phase=" + phase + ": " + failure); }
            catch (Exception ignored) { }
            done = true;
            mc.stop();
        }
    }

    private static void open(BlockPos pos) {
        server(() -> {
            var p = player();
            var be = p.serverLevel().getBlockEntity(pos);
            if (be instanceof OverloadedInterfaceBlockEntity host) host.openMenu(p, MenuLocators.forBlockEntity(host));
            else if (be instanceof OverloadedPatternProviderBlockEntity host) host.openMenu(p, MenuLocators.forBlockEntity(host));
            else throw new AssertionError("missing host " + pos);
        });
    }

    private static void click(int mouseButton) {
        clickControl(Minecraft.getInstance().screen instanceof OverloadedPatternProviderScreen<?>
                ? "providerPage" : "interfacePage", mouseButton);
    }

    private static UIElement control(String id) {
        return ModularUI.of(Minecraft.getInstance().screen).ui.selectId(id).findFirst().orElseThrow();
    }

    private static void clickControl(String id, int mouseButton) {
        var element = control(id);
        clickAt(element.getPositionX() + element.getSizeWidth() / 2,
                element.getPositionY() + element.getSizeHeight() / 2, mouseButton);
    }

    private static void clickAt(double x, double y, int mouseButton) {
        var screen = Minecraft.getInstance().screen;
        if (screen instanceof ModularUIContainerScreen) ModularUI.of(screen).refreshHoveredElement((float) x, (float) y);
        screen.mouseClicked(x, y, mouseButton);
        if (Minecraft.getInstance().screen == screen) screen.mouseReleased(x, y, mouseButton);
    }

    private static void scroll(double delta) {
        var screen = (AbstractContainerScreen<?>) Minecraft.getInstance().screen;
        int x = screen.getGuiLeft() + 80, y = screen.getGuiTop() + 60;
        if (screen instanceof ModularUIContainerScreen) ModularUI.of(screen).refreshHoveredElement(x, y);
        screen.mouseScrolled(x, y, 0, delta);
    }

    private static void expectPage(int expected) {
        if (Minecraft.getInstance().screen instanceof ModularUIContainerScreen) {
            require(control(OverloadedInterfaceUi.CONFIG_CELL_ID + 18).isVisible() == (expected == 1),
                    "interface client page mismatch at phase " + phase);
            server(() -> {
                var host = (OverloadedInterfaceBlockEntity) player().serverLevel().getBlockEntity(INTERFACE);
                require(host.getLastViewedPage() == expected, "interface server page mismatch " + expected);
            });
            return;
        }
        require(page(Minecraft.getInstance().player.containerMenu) == expected, "client page mismatch at phase " + phase);
        server(() -> require(page(player().containerMenu) == expected, "server page mismatch " + expected));
    }

    private static int page(Object menu) {
        if (menu instanceof OverloadedPatternProviderMenu m) return m.getCurrentPage();
        throw new AssertionError("unexpected menu " + menu);
    }

    private static void server(Runnable task) {
        Minecraft.getInstance().getSingleplayerServer().execute(() -> {
            try { task.run(); } catch (Throwable failure) { serverFailure = failure; }
        });
    }

    private static ServerPlayer player() {
        var mc = Minecraft.getInstance();
        return mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
    }

    private static void capture(String name) throws Exception {
        var mc = Minecraft.getInstance();
        try (var pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            pixels.writeToFile(mc.gameDirectory.toPath().resolve(name));
        }
    }

    private static void verifyToolbarPixels(List<net.minecraft.client.gui.components.Button> buttons) {
        var mc = Minecraft.getInstance();
        double scale = mc.getWindow().getGuiScale();
        try (var pixels = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            for (var button : buttons) {
                int x = (int) (button.getX() * scale);
                int y = (int) (button.getY() * scale);
                int first = pixels.getPixelRGBA(x, y);
                boolean painted = false;
                for (int row = y; row < y + 16 * scale && !painted; row++) {
                    for (int column = x; column < x + 16 * scale && !painted; column++) {
                        painted = pixels.getPixelRGBA(column, row) != first;
                    }
                }
                require(painted, "toolbar panel covered " + button.getMessage().getString());
            }
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
