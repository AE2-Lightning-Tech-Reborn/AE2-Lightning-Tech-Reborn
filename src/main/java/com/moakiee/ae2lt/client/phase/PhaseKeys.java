package com.moakiee.ae2lt.client.phase;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import com.moakiee.ae2lt.client.Ae2ltKeyCategory;
import com.moakiee.ae2lt.tiangong.PhasePackets;
import com.moakiee.ae2lt.tiangong.PhaseProfile;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class PhaseKeys {
    private static final KeyMapping.Category CATEGORY = Ae2ltKeyCategory.INSTANCE;
    static final KeyMapping WHEEL = new KeyMapping("key.ae2lt.phase_wheel", InputConstants.KEY_X, CATEGORY);
    private static final KeyMapping[] SHORTCUTS = new KeyMapping[PhaseProfile.SHORTCUTS];
    private static final int HOLD_TICKS = 5;
    private static int held;
    private static boolean waiting;

    private PhaseKeys() {}

    @SubscribeEvent
    public static void register(RegisterKeyMappingsEvent event) {
        event.register(WHEEL);
        for (int i = 0; i < SHORTCUTS.length; i++) {
            SHORTCUTS[i] = new KeyMapping("key.ae2lt.phase_slot_" + (i + 1), InputConstants.UNKNOWN.getValue(), CATEGORY);
            event.register(SHORTCUTS[i]);
        }
        PhasePackets.display = PhaseKeys::display;
    }

    static KeyMapping shortcut(int index) {
        return SHORTCUTS[index];
    }

    public static void open() {
        request(PhasePackets.OPEN);
    }

    private static void request(int action) {
        ClientPacketDistributor.sendToServer(new PhasePackets.Request(PhasePackets.START, action, false, "", 0));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || mc.gui.screen() != null) {
            held = mc.gui.screen() instanceof PhaseWheel ? HOLD_TICKS : 0;
            waiting = false;
            return;
        }
        for (int i = 0; i < SHORTCUTS.length; i++) {
            if (SHORTCUTS[i].consumeClick()) ClientPacketDistributor.sendToServer(
                    new PhasePackets.Request(PhasePackets.START, PhasePackets.SHORTCUT,
                            mc.hasShiftDown(), "", i));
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

    private static void display(PhasePackets.View view) {
        var mc = Minecraft.getInstance();
        if (mc.player == null || view.station()) return;
        if (view.session().equals(PhasePackets.START)) {
            if (mc.gui.screen() instanceof PhaseScreen) mc.gui.setScreen(null);
            return;
        }
        if (view.wheel()) {
            if (waiting && WHEEL.isDown() && mc.gui.screen() == null) {
                mc.gui.setScreen(new PhaseWheel(view));
            } else {
                ClientPacketDistributor.sendToServer(new PhasePackets.Request(view.session(), PhasePackets.CLOSE, false, "", 0));
            }
            waiting = false;
        } else if (mc.gui.screen() instanceof PhaseScreen screen) {
            screen.update(view);
        } else if (mc.gui.screen() == null) mc.gui.setScreen(new PhaseScreen(view));
    }
}
