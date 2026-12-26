package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.me.crafting.CraftingCPUScreen;
import appeng.menu.me.crafting.CraftingStatusEntry;
import com.moakiee.ae2lt.client.render.NetworkDeviceHighlight;
import com.moakiee.ae2lt.crafting.timewheel.DispatchWaitMenu;
import com.moakiee.ae2lt.logic.management.DeviceLocation;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod.EventBusSubscriber;
import net.minecraftforge.client.event.*;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class WaitDisplay {
    private static String last = "", location = "";
    private static final Map<Long, Integer> counts = new HashMap<>();
    private static CraftingStatusEntry hover;
    private static int hoveredMenu;

    public static List<Component> lines(CraftingStatusEntry entry, List<Component> original, boolean tooltip) {
        var mc = Minecraft.getInstance();
        if (!(mc.screen instanceof CraftingCPUScreen<?> screen) || !(screen.getMenu() instanceof DispatchWaitMenu menu)) return original;
        String state = menu.ae2lt$waits();
        if (!state.equals(last)) {
            counts.clear();
            last = state;
            if (!state.isEmpty()) for (String item : state.split(",")) {
                var parts = item.split("=");
                counts.put(Long.parseLong(parts[0]), Integer.parseInt(parts[1]));
            }
        }
        if (tooltip) { hover = entry; hoveredMenu = screen.getMenu().containerId; }
        var count = counts.get(entry.getSerial());
        if (count == null) return original;
        var result = new ArrayList<>(original);
        if (!tooltip && result.size() >= 3) result.remove(result.size() - 1);
        if (count == 0) {
            result.add(TerminalPanel.tipWarn(TerminalPanel.text("materials")));
        } else if (tooltip) {
            result.add(TerminalPanel.tipInfo(TerminalPanel.text("locate")));
        } else {
            result.add(TerminalPanel.tipInfo(TerminalPanel.text("dispatch")));
        }
        return result;
    }

    @SubscribeEvent
    public static void click(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != 0 || !(event.getScreen() instanceof CraftingCPUScreen<?> screen)
                || !(screen.getMenu() instanceof DispatchWaitMenu menu) || hover == null
                || hoveredMenu != screen.getMenu().containerId) return;
        var stack = screen.getStackUnderMouse(event.getMouseX(), event.getMouseY());
        if (stack == null || !stack.bounds().contains((int) event.getMouseX(), (int) event.getMouseY())
                || !stack.stack().what().equals(hover.getWhat())) return;
        long serial = hover.getSerial();
        int count = counts.getOrDefault(serial, 0);
        if (count == 0) return;
        event.setCanceled(true);
        if (count == 1) menu.ae2lt$locate(serial, 0);
        else Minecraft.getInstance().pushGuiLayer(new TerminalPanel(screen.getMenu(), "locateTitle", 240, 212) {
            int page;
            final int revision = menu.ae2lt$revision();
            final PanelButton[] entries = new PanelButton[8];
            PanelButton prev, next;

            private void syncButtons() {
                for (int i = 0; i < entries.length; i++) {
                    boolean show = page + i < count;
                    entries[i].visible = entries[i].active = show;
                }
                prev.active = page > 0;
                next.active = page + 8 < count;
            }

            @Override
            protected void init() {
                super.init();
                for (int i = 0; i < 8; i++) {
                    int n = i;
                    entries[i] = button(12, 34 + i * 18, panelWidth - 24, 16,
                            () -> page + n < count ? text("providerNo", page + n + 1) : Component.empty(),
                            () -> {
                                if (page + n < count && revision == menu.ae2lt$revision()) menu.ae2lt$locate(serial, page + n);
                                onClose();
                            });
                }
                prev = button(12, 188, 60, 16, () -> Component.literal("<"), () -> { page = Math.max(0, page - 8); syncButtons(); });
                next = button(panelWidth - 72, 188, 60, 16, () -> Component.literal(">"), () -> { if (page + 8 < count) { page += 8; syncButtons(); } });
                syncButtons();
            }

            @Override
            public void renderBackground(GuiGraphics g, int mx, int my, float t) {
                super.renderBackground(g, mx, my, t);
                inset(g, 76, 188, panelWidth - 152, 16);
                int curPage = 1 + page / 8;
                int maxPage = Math.max(1, (count + 7) / 8);
                centered(g, 76, 192, panelWidth - 152, Component.literal(curPage + "/" + maxPage), ink, false);
            }
        });
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        last = "";
        location = "";
        counts.clear();
        hover = null;
    }

    @SubscribeEvent
    public static void tick(net.minecraftforge.event.TickEvent.ClientTickEvent event) {
        if (event.phase != net.minecraftforge.event.TickEvent.Phase.END) return;
        var mc = Minecraft.getInstance();
        if (mc.player == null || !(mc.player.containerMenu instanceof DispatchWaitMenu menu)) { hover = null; return; }
        var received = menu.ae2lt$location();
        if (received.isEmpty() || received.equals(location)) return;
        location = received;
        var parts = received.split("/", 4);
        if (parts.length < 4) return;
        NetworkDeviceHighlight.locate(new DeviceLocation(parts[3], BlockPos.of(Long.parseLong(parts[1])),
                Integer.parseInt(parts[2]), "", ""));
    }
}
