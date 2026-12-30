package com.moakiee.ae2lt.client.frequency;

import appeng.client.gui.AEBaseScreen;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarAnchor;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.mixin.client.AEBaseScreenAccessor;
import com.moakiee.ae2lt.mixin.client.VerticalButtonBarAccessor;
import com.moakiee.ae2lt.network.OpenFrequencyMenuPacket;
import java.util.List;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/** LDLib frequency-card control at the external terminal's native toolbar boundary. */
@EventBusSubscriber(modid = AE2LightningTech.MODID, value = Dist.CLIENT)
public final class FrequencyBindingClient {
    private FrequencyBindingClient() {
    }

    @SubscribeEvent
    public static void mountCardToolbar(ScreenEvent.Init.Post event) {
        var slot = findToolbarSlot(event.getScreen());
        if (slot == null) return;
        slot.mount(new LdlibScreens.WidgetAdder() {
            @Override
            public <W extends GuiEventListener & Renderable & NarratableEntry> W add(W widget) {
                event.addListener(widget);
                return widget;
            }
        });
    }

    @SubscribeEvent
    public static void releaseCardToolbar(ScreenEvent.Closing event) {
        var slot = findToolbarSlot(event.getScreen());
        if (slot != null) slot.release();
    }

    private static @Nullable ToolbarSlot findToolbarSlot(Screen screen) {
        if (screen instanceof AEBaseScreen<?> aeScreen) {
            var toolbar = ((AEBaseScreenAccessor) aeScreen).ae2lt$getVerticalToolbar();
            for (var button : ((VerticalButtonBarAccessor) toolbar).ae2lt$getButtons()) {
                if (button instanceof ToolbarSlot slot) return slot;
            }
        }
        return null;
    }

    /** Position-only AE2 hook: the LDLib element owns rendering, tooltips and input. */
    public static final class ToolbarSlot extends LdlibToolbarAnchor {
        private final AEBaseScreen<?> screen;
        private ModularUI ui;

        public ToolbarSlot(AEBaseScreen<?> screen) {
            super(screen);
            this.screen = screen;
        }

        private void mount(LdlibScreens.WidgetAdder adder) {
            release();
            var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
            root.layout(layout -> layout.width(screen.getXSize()).height(screen.getYSize()));
            var icon = LdlibToolbarButton.glyph("frequency_select");
            var control = LdlibToolbarButton.toolbar(0, 0, () -> icon,
                    () -> PacketDistributor.sendToServer(OpenFrequencyMenuPacket.forCard()),
                    () -> List.of(Component.translatable("ae2lt.gui.button.open_frequency_card")));
            bind(control);
            root.addChild(control);
            ui = LdlibScreens.embed(screen, root, adder);
        }

        private void release() {
            if (ui != null) {
                ui.onRemoved();
                ui = null;
            }
            bind(null);
        }
    }
}
