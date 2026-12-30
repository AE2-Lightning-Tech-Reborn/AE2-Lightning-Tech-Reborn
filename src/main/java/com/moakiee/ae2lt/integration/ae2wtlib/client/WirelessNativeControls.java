package com.moakiee.ae2lt.integration.ae2wtlib.client;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.math.Size;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import de.mari_023.ae2wtlib.api.gui.Icon;
import net.minecraft.network.chat.Component;

/** WT atlas controls mounted directly in their screen's LDLib tree. */
final class WirelessNativeControls {
    private static final Map<Icon, SpriteTexture> ICONS = new HashMap<>();

    private WirelessNativeControls() {}

    static Button button(Icon icon, Component label, Runnable action) {
        return button(() -> icon, () -> label, action);
    }

    static Button button(Supplier<Icon> icon, Supplier<Component> label, Runnable action) {
        var button = new Button().noText();
        button.setOverflowVisible(true);
        button.buttonStyle(style -> style.baseTexture(IGuiTexture.EMPTY)
                .hoverTexture(IGuiTexture.EMPTY).pressedTexture(IGuiTexture.EMPTY));
        button.setOnClick(event -> {
            event.stopPropagation();
            action.run();
        });
        button.style(style -> style.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            boolean hovered = button.isHover();
            var frame = hovered ? Icon.BUTTON_BACKGROUND_HOVERED
                    : button.isFocused() ? Icon.BUTTON_BACKGROUND_FOCUSED : Icon.BUTTON_BACKGROUND;
            var glyph = icon.get();
            int inset = frame.width() > 16 ? 1 : 0;
            var pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(0, 0, 2);
                ICONS.computeIfAbsent(frame, WirelessNativeControls::sprite).draw(graphics, mouseX, mouseY,
                        x - 1, y + (hovered ? 1 : 0), frame.width(), frame.height(), ticks);
                pose.translate(0, 0, 1);
                ICONS.computeIfAbsent(glyph, WirelessNativeControls::sprite).draw(graphics, mouseX, mouseY,
                        x + inset - 1, y + inset + (hovered ? 1 : 0), glyph.width(), glyph.height(), ticks);
            } finally {
                pose.popPose();
            }
        }));
        LdlibScreens.tooltip(button, () -> List.of(label.get()));
        return button;
    }

    static SpriteTexture sprite(Icon icon) {
        var atlas = icon.texture();
        return new LdlibStyleSprite(atlas.location(), Size.of(atlas.width(), atlas.height()),
                icon.x(), icon.y(), icon.width(), icon.height()).full();
    }

}
