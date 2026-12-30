package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.Icon;
import appeng.client.gui.me.common.TerminalSettingsScreen;
import appeng.client.gui.widgets.OpenGuideButton;
import appeng.core.localization.ButtonToolTips;
import appeng.items.tools.GuideItem;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.ldlib.LdlibAe2Icons;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.menu.TianshuMaintenanceMenu;
import com.moakiee.ae2lt.registry.ModItems;
import guideme.GuidesCommon;
import java.util.List;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;

/** Mounts project-owned controls at the native terminal settings screen boundary. */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class TianshuTerminalSettingsHook {
    private TianshuTerminalSettingsHook() {
    }

    public static void bindNativeSettingsGuide(ScreenEvent.Init.Post event) {
        if (!(event.getScreen() instanceof TerminalSettingsScreen<?> settings)
                || !(settings.getMenu() instanceof TianshuMaintenanceMenu)) return;
        var toolbar = TianshuTerminalToolbar.find(settings);
        if (toolbar == null) {
            toolbar = new TianshuTerminalToolbar(settings);
            var icon = new ItemStack(ModItems.TIANSHU_PATTERN_ENCODING_TERMINAL.get());
            toolbar.add(() -> LdlibToolbarButton.sideButton(
                    () -> (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                            graphics.renderItem(icon, (int) x, (int) y, 0, 3),
                    () -> false,
                    backwards -> settings.switchToScreen(new TianshuTerminalSettingsScreen<>(settings)),
                    () -> List.of(Component.translatable("ae2lt.tianshu.settings.title")))
                    .setId("tianshu-settings"));
            for (var button : toolbar.buttons) {
                if (!(button instanceof OpenGuideButton)) continue;
                toolbar.replace(button, () -> LdlibToolbarButton.sideButton(
                        () -> LdlibAe2Icons.texture(Icon.HELP), () -> false,
                        backwards -> GuidesCommon.openGuide(settings.getMenu().getPlayer(), GuideItem.GUIDE_ID,
                                TianshuMaintenanceTermScreen.terminalHelpTopic(settings.getMenu(), "settings")),
                        () -> List.of(ButtonToolTips.OpenGuide.text(), ButtonToolTips.OpenGuideDetail.text()))
                        .setId("tianshu-settings-guide"));
                event.removeListener(button);
                break;
            }
        }
        toolbar.mount(new LdlibScreens.WidgetAdder() {
            @Override
            public <W extends GuiEventListener & Renderable & NarratableEntry> W add(W widget) {
                event.addListener(widget);
                return widget;
            }
        });
    }

    @SubscribeEvent
    public static void addTianshuSettingsTab(ScreenEvent.Init.Post event) {
        bindNativeSettingsGuide(event);
    }

    @SubscribeEvent
    public static void releaseOnClose(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof TerminalSettingsScreen<?> settings
                && settings.getMenu() instanceof TianshuMaintenanceMenu) {
            var toolbar = TianshuTerminalToolbar.find(settings);
            if (toolbar != null) toolbar.release();
        }
    }
}
