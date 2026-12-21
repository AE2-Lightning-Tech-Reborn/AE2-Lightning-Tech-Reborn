package com.moakiee.ae2lt.client.gui;

import net.neoforged.neoforge.client.network.ClientPacketDistributor;

import appeng.client.gui.AEBaseScreen;
import appeng.util.Icon;
import appeng.client.gui.widgets.TabButton;
import appeng.menu.AEBaseMenu;
import com.moakiee.ae2lt.logic.management.RemoteDeviceLocator;
import com.moakiee.ae2lt.network.ReturnToDeviceManagementPacket;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class RemoteDeviceMenuNavigation {
    @SubscribeEvent
    public static void addReturnButton(ScreenEvent.Init.Post event) {
        // The equipment workbench uses an AE2 menu with a vanilla container screen.
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)
                || !(screen.getMenu() instanceof AEBaseMenu menu)
                || !(menu.getLocator() instanceof RemoteDeviceLocator)) return;
        if (screen.children().stream().anyMatch(b -> b instanceof ReturnButton)) return;
        var button = new ReturnButton(menu.containerId);
        if (!(screen instanceof AEBaseScreen<?>)) {
            // AEBaseScreen already renders TabButton's ITooltip.
            button.setTooltip(Tooltip.create(button.getMessage()));
        }
        int x = screen.getLeftPos() - 18;
        int y = screen.getTopPos() - button.getHeight() - 2;
        if (y < 0) {
            // Compact layouts reserve the space below the screen for recipe search.
            // Move left of the device toolbar instead of covering its first button.
            x = screen.getLeftPos() - 24 - button.getWidth();
            y = screen.getTopPos() + 2;
        }
        button.setPosition(Math.max(0, x), Math.max(0, y));
        event.addListener(button);
    }

    /** AEBaseScreen already supplies its own exclusions through RemoteDeviceScreenExclusionMixin. */
    public static List<Rect2i> extraAreas(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof AEBaseScreen<?>) return List.of();
        return includeReturnButton(container, List.of());
    }

    public static List<Rect2i> includeReturnButton(AbstractContainerScreen<?> screen, List<Rect2i> zones) {
        for (var child : screen.children()) {
            if (child instanceof ReturnButton button && button.visible) {
                var result = new ArrayList<>(zones);
                result.add(new Rect2i(button.getX(), button.getY(), button.getWidth(), button.getHeight()));
                return result;
            }
        }
        return zones;
    }

    private static final class ReturnButton extends TabButton {
        private ReturnButton(int menuId) {
            super(Icon.BACK, Component.translatable("ae2lt.management.return_devices"),
                    b -> ClientPacketDistributor.sendToServer(new ReturnToDeviceManagementPacket(menuId)));
            setStyle(Style.BOX);
        }
    }
}
