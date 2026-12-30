package com.moakiee.ae2lt.client.gui;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.Icon;
import appeng.menu.AEBaseMenu;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.logic.management.RemoteDeviceLocator;
import com.moakiee.ae2lt.network.ReturnToDeviceManagementPacket;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

@EventBusSubscriber(modid = "ae2lt", value = Dist.CLIENT)
public final class RemoteDeviceMenuNavigation {
    /** A project screen that supplies navigation and exclusion areas through its existing root. */
    public interface RootNavigation {}

    private static final String RETURN_ID = "returnDevices";

    /** Mounts the LDLib return-to-devices control into {@code root}. */
    public static void mount(AbstractContainerScreen<?> screen, UIElement root) {
        if (!(screen.getMenu() instanceof AEBaseMenu menu)
                || !(menu.getLocator() instanceof RemoteDeviceLocator)) return;
        int menuId = menu.containerId;
        var back = LdlibToolbarButton.tab(0, 0, Icon.BACK,
                () -> PacketDistributor.sendToServer(new ReturnToDeviceManagementPacket(menuId)),
                Component.translatable("ae2lt.management.return_devices")).setId(RETURN_ID);
        root.setOverflowVisible(true);
        int x = -18;
        int y = -24;
        if (screen.getGuiTop() + y < 0) {
            x = -46;
            y = 2;
        }
        root.addChild(LdlibScreens.at(back, x, y, 22, 22));
    }

    @Nullable
    private static UIElement rootReturn(AbstractContainerScreen<?> screen) {
        for (var child : screen.children()) {
            if (child instanceof ModularUI.ModularUIWidget widget) {
                var back = widget.getModularUI().getElementById(RETURN_ID);
                if (back != null) return back;
            }
        }
        return null;
    }

    /** AEBaseScreen already supplies its own exclusions through RemoteDeviceScreenExclusionMixin. */
    public static List<Rect2i> extraAreas(Screen screen) {
        if (!(screen instanceof AbstractContainerScreen<?> container) || screen instanceof AEBaseScreen<?>) return List.of();
        return includeRootReturn(container, List.of());
    }

    public static List<Rect2i> includeReturnButton(AbstractContainerScreen<?> screen, List<Rect2i> zones) {
        return includeRootReturn(screen, zones);
    }

    public static List<Rect2i> includeRootReturn(AbstractContainerScreen<?> screen, List<Rect2i> zones) {
        var back = rootReturn(screen);
        if (back == null) return zones;
        var result = new ArrayList<>(zones);
        back.appendExtraAreas(result);
        return result;
    }

    /** External AE2 screens opened remotely also get an LDLib return button above the upper-left corner. */
    @SubscribeEvent
    public static void addReturnButton(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen)
                || !(screen.getMenu() instanceof AEBaseMenu menu)
                || !(menu.getLocator() instanceof RemoteDeviceLocator)
                || screen instanceof RootNavigation) return;
        if (rootReturn(screen) != null) return;
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(layout -> layout.width(screen.getXSize()).height(screen.getYSize()));
        mount(screen, root);
        LdlibScreens.embed(screen, root, new LdlibScreens.WidgetAdder() {
            @Override
            public <W extends GuiEventListener & Renderable & NarratableEntry> W add(W widget) {
                event.addListener(widget);
                return widget;
            }
        });
    }

    @SubscribeEvent
    public static void releaseReturnButton(ScreenEvent.Closing event) {
        if (!(event.getScreen() instanceof AbstractContainerScreen<?> screen) || screen instanceof RootNavigation) return;
        for (var child : screen.children()) {
            if (child instanceof ModularUI.ModularUIWidget widget
                    && widget.getModularUI().getElementById(RETURN_ID) != null
                    && !widget.getModularUI().isRemoved()) {
                widget.getModularUI().onRemoved();
            }
        }
    }
}
