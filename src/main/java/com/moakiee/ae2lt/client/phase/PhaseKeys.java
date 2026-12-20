package com.moakiee.ae2lt.client.phase;

import org.lwjgl.glfw.GLFW;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.network.NetworkInit;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhaseProfile;
import com.moakiee.ae2lt.tiangong.PhaseStorageMenu;

@Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class PhaseKeys {
    private static final String CATEGORY = "key.categories.ae2lt";
    static final KeyMapping WHEEL = new KeyMapping("key.ae2lt.phase_wheel", GLFW.GLFW_KEY_X, CATEGORY);
    private static final KeyMapping[] SHORTCUTS = new KeyMapping[PhaseProfile.SHORTCUTS];
    private static final int HOLD_TICKS = 5;
    private static int held;
    private static boolean waiting;

    private PhaseKeys() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(WHEEL);
        for (int i = 0; i < SHORTCUTS.length; i++) {
            SHORTCUTS[i] = new KeyMapping("key.ae2lt.phase_slot_" + (i + 1), GLFW.GLFW_KEY_UNKNOWN, CATEGORY);
            event.register(SHORTCUTS[i]);
        }
        PhasePackets.display = PhaseKeys::display;
        PhasePackets.storageWarningDisplay = PhaseKeys::displayStorageWarning;
    }

    static KeyMapping shortcut(int index) {
        return SHORTCUTS[index];
    }

    public static void open() {
        request(PhasePackets.OPEN);
    }

    private static void request(int action) {
        NetworkInit.sendToServer(new PhasePackets.Request(PhasePackets.START, action, false, "", 0));
    }

    @Mod.EventBusSubscriber(modid = AE2LightningTech.MODID, bus = Mod.EventBusSubscriber.Bus.FORGE, value = Dist.CLIENT)
    public static final class Runtime {
        private Runtime() {}

        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent event) {
            if (event.phase != TickEvent.Phase.END) return;
            var mc = Minecraft.getInstance();
            if (mc.player == null || mc.screen != null) {
                held = mc.screen instanceof PhaseWheel ? HOLD_TICKS : 0;
                waiting = false;
                return;
            }
            for (int i = 0; i < SHORTCUTS.length; i++) {
                if (SHORTCUTS[i].consumeClick()) NetworkInit.sendToServer(
                        new PhasePackets.Request(PhasePackets.START, PhasePackets.SHORTCUT,
                                Screen.hasShiftDown(), "", i));
            }
            boolean pressed = false;
            while (WHEEL.consumeClick()) pressed = true;
            if (WHEEL.isDown()) {
                if (held < HOLD_TICKS && ++held == HOLD_TICKS) {
                    if (PhaseEntry.equipped(mc.player)) {
                        waiting = true;
                        request(PhasePackets.WHEEL);
                    }
                }
            } else {
                if ((pressed || held > 0) && held < HOLD_TICKS) request(PhasePackets.RESET);
                held = 0;
                waiting = false;
            }
        }
    }

    private static void display(PhasePackets.View view) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (view.session().equals(PhasePackets.START)) {
            if (mc.screen instanceof PhaseScreen) mc.setScreen(null);
            return;
        }
        if (view.wheel()) {
            if (waiting && WHEEL.isDown() && mc.screen == null) {
                mc.setScreen(new PhaseWheel(view));
            } else {
                NetworkInit.sendToServer(new PhasePackets.Request(view.session(), PhasePackets.CLOSE, false, "", 0));
            }
            waiting = false;
        } else if (mc.screen instanceof PhaseScreen screen && screen.station() == view.station()) {
            screen.update(view);
        } else if (mc.screen == null || mc.screen instanceof PhaseScreen) {
            mc.setScreen(new PhaseScreen(view));
        }
    }

    private static void displayStorageWarning(PhasePackets.StorageWarning packet) {
        var mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.containerMenu instanceof PhaseStorageMenu storage
                && storage.containerId == packet.container()) {
            storage.showWarning(packet.message());
        }
    }
}
