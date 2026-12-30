package com.moakiee.ae2lt.debug;

import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.GenericStack;
import appeng.menu.locator.MenuLocators;
import com.lowdragmc.lowdraglib2.gui.holder.ModularUIContainerScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.blockentity.OverloadedInterfaceBlockEntity;
import com.moakiee.ae2lt.registry.ModBlocks;
import com.moakiee.ae2lt.ui.machine.OverloadedInterfaceUi;
import java.nio.file.Files;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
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
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Opt-in: opens the native Overloaded Interface UI in a generated world, clicks it and takes screenshots. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class NativeInterfaceClientProbe {
    private static final BlockPos POS = new BlockPos(0, 100, 0);
    private static boolean started, done;
    private static int ticks, step;
    private static volatile Throwable serverFailure;
    private static volatile String serverResult;
    private static volatile String serverDiagnostics;
    private static String clickDiagnostics = "";

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("ae2lt.nativeInterfaceProbe") || done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started) {
                if (!(mc.screen instanceof TitleScreen || mc.screen instanceof AccessibilityOnboardingScreen)
                        || mc.getOverlay() != null) return;
                mc.options.pauseOnLostFocus = false;
                mc.options.renderDistance().set(4);
                mc.options.guiScale().set(2);
                mc.getWindow().setWindowed(1000, 800);
                mc.resizeDisplay();
                started = true;
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel("NativeInterface-" + System.currentTimeMillis(),
                        new LevelSettings("Native interface validation", GameType.CREATIVE, false,
                                Difficulty.PEACEFUL, true, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(0, false, false), access -> access.registryOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
                return;
            }
            if (++ticks > 2400) throw new AssertionError("Client validation timed out");
            if (serverFailure != null) throw new AssertionError("Server fixture", serverFailure);
            if (mc.player == null || mc.getSingleplayerServer() == null || ticks % 20 != 0) return;
            switch (step) {
                case 0 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    player.teleportTo(level, .5, 101, 2.5, Set.of(), 180, 25);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    level.setBlockAndUpdate(POS, ModBlocks.OVERLOADED_INTERFACE.get().defaultBlockState());
                    level.setBlockAndUpdate(POS.east(), ModBlocks.PIGMEE_MOLECULAR_ASSEMBLER.get().defaultBlockState());
                });
                case 1 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var be = (OverloadedInterfaceBlockEntity) level.getBlockEntity(POS);
                    be.openMenu(player, MenuLocators.forBlockEntity(be));
                });
                case 2 -> {
                    require(mc.screen instanceof ModularUIContainerScreen,
                            "The native menu was not opened: " + mc.screen);
                    moveMouse(mc, mc.screen.width / 2.0, mc.screen.height / 2.0);
                    // A carried stack of stone, so a click on the ghost cell sets the filter.
                    server(mc, () -> {
                        var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                        player.containerMenu.setCarried(new ItemStack(Items.STONE, 3));
                        player.containerMenu.broadcastChanges();
                    });
                }
                case 3 -> {
                    shot(mc, "native-interface-empty.png");
                    click(mc, OverloadedInterfaceUi.CONFIG_CELL_ID + 0, 0);
                }
                case 4 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var be = (OverloadedInterfaceBlockEntity) level.getBlockEntity(POS);
                    var key = be.getInterfaceLogic().getConfig().getKey(0);
                    var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
                    serverResult = key == null ? "none" : key.toString();
                    serverDiagnostics = "carried=" + player.containerMenu.getCarried() + " menu="
                            + player.containerMenu.getClass().getSimpleName() + " page=" + be.getLastViewedPage();
                    // A second filter and the unlimited mark, for the screenshot.
                    be.getInterfaceLogic().getConfig().setStack(1,
                            new GenericStack(AEItemKey.of(Items.IRON_INGOT), 64));
                    be.toggleSlotUnlimited(1);
                });
                case 5 -> {
                    require(serverResult != null && serverResult.toLowerCase().contains("stone"),
                            "Clicking the ghost cell did not set the filter: " + serverResult + " " + serverDiagnostics
                                    + " " + clickDiagnostics);
                    shot(mc, "native-interface-config.png");
                    click(mc, OverloadedInterfaceUi.AMOUNT_BUTTON_ID + 0, 0);
                }
                case 6 -> {
                    require(mc.player.containerMenu instanceof appeng.menu.implementations.SetStockAmountMenu,
                            "Amount editor did not open");
                    net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                            appeng.core.network.serverbound.SwitchGuisPacket.returnToParentMenu());
                }
                case 7 -> {
                    require(mc.screen instanceof ModularUIContainerScreen, "Amount editor did not return to LDLib");
                    int x = mc.screen.width / 2;
                    int y = mc.screen.height / 2;
                    moveMouse(mc, x, y);
                    mc.screen.mouseMoved(x, y);
                    ModularUI.of(mc.screen).refreshHoveredElement(x, y);
                    mc.screen.mouseScrolled(x, y, 0, -1);
                }
                case 8 -> {
                    require(ModularUI.of(mc.screen).ui.selectId(OverloadedInterfaceUi.CONFIG_CELL_ID + 18)
                            .findFirst().orElseThrow().isVisible(), "Wheel did not advance to page 2");
                    shot(mc, "native-interface-page2.png");
                    mc.player.closeContainer();
                }
                case 9 -> server(mc, () -> {
                    var level = mc.getSingleplayerServer().overworld();
                    var player = level.getServer().getPlayerList().getPlayer(mc.player.getUUID());
                    var pos = POS.east();
                    level.getBlockState(pos).useWithoutItem(level, player, new net.minecraft.world.phys.BlockHitResult(
                            net.minecraft.world.phys.Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false));
                });
                case 10 -> {
                    require(mc.screen instanceof ModularUIContainerScreen
                            && mc.player.containerMenu.slots.size() == 47, "Pigmee assembler native slots missing");
                    shot(mc, "native-pigmee-assembler.png");
                    mc.player.closeContainer();
                    report(mc, "PASS: interface ghost filter, unlimited mark, amount editor return, wheel paging "
                            + "and native Pigmee assembler slots and screenshot");
                    return;
                }
                default -> throw new AssertionError("Unexpected step");
            }
            step++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            report(mc, "FAIL step=" + step + ": " + failure);
        }
    }

    private static void shot(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), ignored -> {});
    }

    private static void click(Minecraft mc, String id, int button) {
        UIElement element = ModularUI.of(mc.screen).ui.selectId(id).findFirst()
                .orElseThrow(() -> new AssertionError("No element " + id));
        double x = element.getPositionX() + element.getSizeWidth() / 2.0;
        double y = element.getPositionY() + element.getSizeHeight() / 2.0;
        clickDiagnostics = "clicked " + id + " at " + x + "," + y + " size " + element.getSizeWidth() + "x"
                + element.getSizeHeight() + " screen " + mc.screen.width + "x" + mc.screen.height + " scale "
                + mc.getWindow().getGuiScale();
        System.out.println("NATIVE_INTERFACE_CLICK " + clickDiagnostics);
        moveMouse(mc, x, y);
        // LDLib tracks the hovered element from mouse-move events, so deliver one before the click.
        mc.screen.mouseMoved(x, y);
        ModularUI.of(mc.screen).refreshHoveredElement((float) x, (float) y);
        require(mc.screen.mouseClicked(x, y, button), "The click on " + id + " was not handled");
        mc.screen.mouseReleased(x, y, button);
    }

    /** LDLib hit-tests with the real cursor position, so move it onto the element first (GUI to window pixels). */
    private static void moveMouse(Minecraft mc, double guiX, double guiY) {
        try {
            double scale = mc.getWindow().getGuiScale();
            for (var name : new String[] {"xpos", "ypos"}) {
                var field = net.minecraft.client.MouseHandler.class.getDeclaredField(name);
                field.setAccessible(true);
                field.setDouble(mc.mouseHandler, (name.equals("xpos") ? guiX : guiY) * scale);
            }
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Cannot move the mouse", failure);
        }
        double scale = mc.getWindow().getGuiScale();
        org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), guiX * scale, guiY * scale);
    }

    private static void server(Minecraft mc, Runnable action) {
        mc.getSingleplayerServer().execute(() -> {
            try {
                action.run();
            } catch (Throwable failure) {
                serverFailure = failure;
            }
        });
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void report(Minecraft mc, String result) {
        System.out.println("NATIVE_INTERFACE_CLIENT " + result);
        try {
            Files.writeString(mc.gameDirectory.toPath().resolve("probe-result.txt"), result);
        } catch (Exception failure) {
            throw new RuntimeException(failure);
        }
        done = true;
        mc.stop();
    }
}
