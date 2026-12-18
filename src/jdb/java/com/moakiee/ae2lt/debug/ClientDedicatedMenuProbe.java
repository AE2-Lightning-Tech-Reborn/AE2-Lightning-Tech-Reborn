package com.moakiee.ae2lt.debug;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.CompletableFuture;

import com.moakiee.ae2lt.client.frequency.ClientFrequencyCache;
import com.moakiee.ae2lt.client.gui.FrequencyScreen;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.grid.FrequencySecurityLevel;
import com.moakiee.ae2lt.menu.FrequencyMenu;
import com.moakiee.ae2lt.menu.FrequencyPage;
import com.moakiee.ae2lt.network.EditFrequencyPacket;
import com.moakiee.ae2lt.network.NetworkInit;
import com.moakiee.ae2lt.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;

/** Independent JVM, native held-card use and screen input, real packets, disconnect and reconnect. */
@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class ClientDedicatedMenuProbe {
    private static int ticks;
    private static int phase;
    private static int frequency;
    private static boolean done;
    private static CompletableFuture<Void> reload;

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent event) {
        if (event.phase != TickEvent.Phase.END || done
                || !Boolean.getBoolean("ae2lt.clientDedicatedMenuProbe")) return;
        var mc = Minecraft.getInstance();
        mc.options.pauseOnLostFocus = false;
        try {
            require(++ticks < 1800, "Dedicated client timeout at phase " + phase);
            if (ticks % 10 != 0 || mc.getOverlay() != null) return;
            require(mc.getSingleplayerServer() == null, "Client must connect to an independent server JVM");
            switch (phase) {
                case 0 -> {
                    if (mc.player == null || !mc.player.getMainHandItem().is(ModItems.OVERLOADED_FREQUENCY_CARD.get())) return;
                    mc.options.guiScale().set(2);
                    mc.resizeDisplay();
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                }
                case 1 -> {
                    if (!(mc.screen instanceof FrequencyScreen)) return;
                    ClientDedicatedServerProbe.recordLoadedMods("client");
                    frequency = menu().getCurrentFrequencyId();
                    require(frequency > 0 && menu().isCardMode(), "Initial card binding must synchronize");
                    require(!menu().isAutoConnect() && !menu().isAutoConnectEnergy(), "Initial switches must be independent");
                    click("ae2lt.gui.button.auto_connect_off");
                }
                case 2 -> {
                    if (!menu().isAutoConnect()) return;
                    require(!menu().isAutoConnectEnergy(), "Channel acknowledgement changed FE");
                    click("ae2lt.gui.button.auto_connect_energy_off");
                }
                case 3 -> {
                    if (!menu().isAutoConnectEnergy()) return;
                    require(menu().isAutoConnect(), "FE acknowledgement changed channels");
                    click(FrequencyPage.TAB_SETTING.navigationTranslationKey());
                }
                case 4 -> {
                    ((AETextField) field("nameField")).setValue(ClientDedicatedServerProbe.EDITED_NAME);
                    click("ae2lt.gui.button.apply");
                }
                case 5 -> {
                    if (!ClientDedicatedServerProbe.EDITED_NAME.equals(ClientFrequencyCache.getFrequency(frequency).name())) return;
                    capture("frequency-edit-scale-2.png");
                    NetworkInit.sendToServer(new EditFrequencyPacket(menu().containerId + 4096, frequency,
                            "Stale edit", 0xffffff, FrequencySecurityLevel.PRIVATE, ""));
                }
                case 6 -> {
                    var error = (Component) field("inlineError");
                    if (error == null) return;
                    require(error.getString().equals(Component.translatable("ae2lt.gui.error.rejected").getString()),
                            "Stale menu must receive an explicit rejection");
                    require(ClientDedicatedServerProbe.EDITED_NAME.equals(ClientFrequencyCache.getFrequency(frequency).name()),
                            "Rejected operation mutated the client cache");
                    capture("frequency-rejection-scale-2.png");
                    mc.screen.onClose();
                    mc.level.disconnect();
                    mc.clearLevel();
                    mc.setScreen(new TitleScreen());
                }
                case 7 -> {
                    require(mc.player == null && mc.level == null, "Disconnect must clear client level");
                    require(ClientFrequencyCache.getAllFrequencies().isEmpty(), "Disconnect must clear frequency cache");
                    var address = System.getProperty("ae2lt.clientPairAddress");
                    require(address.startsWith("127.0.0.1:"), "Expected loopback server");
                    ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                            new ServerData("AE2LT disposable QA", address, false), false);
                }
                case 8 -> {
                    if (mc.player == null || mc.screen != null) return;
                    mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                }
                case 9 -> {
                    if (!(mc.screen instanceof FrequencyScreen)) return;
                    require(menu().getCurrentFrequencyId() == frequency && menu().isAutoConnect() && menu().isAutoConnectEnergy(),
                            "Reconnect must restore authoritative menu and card state");
                    require(ClientDedicatedServerProbe.EDITED_NAME.equals(ClientFrequencyCache.getFrequency(frequency).name()),
                            "Reconnect must resynchronize edited frequency");
                    mc.options.guiScale().set(3);
                    mc.resizeDisplay();
                    org.lwjgl.glfw.GLFW.glfwSetCursorPos(mc.getWindow().getWindow(), 10, 10);
                    reload = mc.reloadResourcePacks();
                }
                case 10 -> {
                    if (!reload.isDone()) return;
                    reload.join();
                    require(menu().getCurrentFrequencyId() == frequency && menu().isAutoConnect() && menu().isAutoConnectEnergy(),
                            "Scale and reload must retain synchronized menu state");
                    capture("frequency-reconnected-scale-3.png");
                    finish("PASS: independent dedicated server; native menu open; independent channel/FE acknowledgements; edit round-trip; stale-token rejection; disconnect cache clearing; reconnect; scale 2/3 and reload.");
                }
            }
            phase++;
        } catch (Throwable failure) {
            failure.printStackTrace();
            finish("FAIL: phase=" + phase + " " + failure);
        }
    }

    private static FrequencyMenu menu() {
        return ((FrequencyScreen) Minecraft.getInstance().screen).getMenu();
    }

    private static Object field(String name) throws Exception {
        var field = FrequencyScreen.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(Minecraft.getInstance().screen);
    }

    private static void click(String key) {
        var mc = Minecraft.getInstance();
        var text = Component.translatable(key).getString();
        var widget = mc.screen.children().stream().filter(AbstractWidget.class::isInstance)
                .map(AbstractWidget.class::cast).filter(w -> w.visible && w.active && w.getMessage().getString().equals(text))
                .findFirst().orElseThrow(() -> new AssertionError("Missing enabled button " + key));
        double x = widget.getX() + widget.getWidth() / 2.0;
        double y = widget.getY() + widget.getHeight() / 2.0;
        require(mc.screen.mouseClicked(x, y, 0), "Native click was ignored " + key);
        mc.screen.mouseReleased(x, y, 0);
    }

    private static void capture(String name) throws Exception {
        Files.createDirectories(Path.of("screenshots"));
        var mc = Minecraft.getInstance();
        try (var image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(Path.of("screenshots", name));
        }
    }

    private static void finish(String result) {
        try {
            Files.writeString(Path.of("client-dedicated-result.txt"), result + "\n");
        } catch (java.io.IOException failure) {
            failure.printStackTrace();
        }
        done = true;
        Minecraft.getInstance().stop();
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
