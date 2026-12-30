package com.moakiee.ae2lt.ui;

import appeng.api.orientation.RelativeSide;
import appeng.blockentity.AEBaseBlockEntity;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/**
 * The six-face output configuration of a machine, shown as a second page of the native UI. It replaces the
 * main page in the same window, centred on the same point as AE2's separate output screen was.
 */
public final class NativeOutputPage {
    private static final String[] STYLE_IDS = {"front", "back", "top", "right", "bottom", "left"};
    private static final String[] LABEL_KEYS = {
            "gui.tooltips.ae2.SideFront", "gui.tooltips.ae2.SideBack", "gui.tooltips.ae2.SideTop",
            "gui.tooltips.ae2.SideRight", "gui.tooltips.ae2.SideBottom", "gui.tooltips.ae2.SideLeft"};
    private static final RelativeSide[] SIDES = {
            RelativeSide.FRONT, RelativeSide.BACK, RelativeSide.TOP,
            RelativeSide.RIGHT, RelativeSide.BOTTOM, RelativeSide.LEFT};

    /**
     * What one machine needs to configure its outputs. {@code allowed} and {@code update} run on the server;
     * {@code host} is only read on the client to draw the block on each side.
     */
    public record Config(AEBaseBlockEntity host, Supplier<Set<RelativeSide>> allowed,
            Consumer<EnumSet<RelativeSide>> update, String stylePath, ResourceLocation background, String clearKey,
            String tooltipPrefix, Component returnLabel) {
    }

    private final UIElement container;
    private final int width;
    private final int height;

    private NativeOutputPage(UIElement container, int width, int height) {
        this.container = container;
        this.width = width;
        this.height = height;
    }

    UIElement container() {
        return container;
    }

    void alignToVanilla(UIElement root) {
        NativeUiClient.alignToVanilla(root, width, height, container);
    }

    static NativeOutputPage create(MachineUiBuilder builder, Config config, int pageWidth, int pageHeight) {
        boolean client = builder.isClient();
        var container = new UIElement();
        container.layout(l -> l.positionType(TaffyPosition.ABSOLUTE)
                .left((builder.width() - pageWidth) / 2).top((builder.height() - pageHeight) / 2)
                .width(pageWidth).height(pageHeight));
        container.setOverflowVisible(true);
        container.setVisible(false);
        builder.root().addChild(container);

        Object style = client ? NativeUiClient.loadStyle(config.stylePath()) : null;
        if (client) {
            NativeUiClient.background(container,
                    NativeUiClient.sprite(config.background(), 256, 256, 0, 0, pageWidth, pageHeight));
            NativeUiClient.styleTexts(container, style, pageWidth, pageHeight, Map.of());
        }

        var mask = builder.syncInt(() -> toMask(config.allowed().get()));

        // Return tab and clear button exist on both sides so the element order stays identical.
        var back = builder.widget(container, style, pageWidth, pageHeight, "return",
                new UIElement(), 20, 20);
        var clear = builder.widget(container, style, pageWidth, pageHeight, "clear",
                new UIElement(), 8, 8);
        clear.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0 || event.button == 1) {
                config.update().accept(EnumSet.noneOf(RelativeSide.class));
            }
        });
        if (client) {
            NativeUiClient.decorateTab(back, config.returnLabel());
            back.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 || event.button == 1) {
                    builder.showOutputPage(false);
                }
            });
            NativeUiClient.decorateSmallButton(clear, Component.translatable(config.clearKey()));
        }

        for (int i = 0; i < SIDES.length; i++) {
            final var side = SIDES[i];
            final int bit = 1 << side.ordinal();
            var button = builder.widget(container, style, pageWidth, pageHeight, STYLE_IDS[i],
                    new UIElement(), 16, 16);
            button.addServerEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 || event.button == 1) {
                    var updated = EnumSet.noneOf(RelativeSide.class);
                    updated.addAll(config.allowed().get());
                    if (!updated.add(side)) {
                        updated.remove(side);
                    }
                    config.update().accept(updated);
                }
            });
            if (client) {
                final var label = Component.translatable(LABEL_KEYS[i]);
                final ItemStack[] display = {ItemStack.EMPTY};
                builder.frameUpdate(() -> display[0] = NativeUiClient.sideDisplay(config.host(), side));
                NativeUiClient.decorateOutputSide(button, () -> display[0], () -> (mask.get() & bit) != 0,
                        () -> List.of(label, Component.translatable(config.tooltipPrefix()
                                + ((mask.get() & bit) != 0 ? ".enabled" : ".disabled"))));
            }
        }
        return new NativeOutputPage(container, pageWidth, pageHeight);
    }

    private static int toMask(Set<RelativeSide> sides) {
        int mask = 0;
        for (var side : sides) {
            mask |= 1 << side.ordinal();
        }
        return mask;
    }
}
