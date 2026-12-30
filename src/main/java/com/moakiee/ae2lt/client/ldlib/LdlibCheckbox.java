package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Toggle;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.lwjgl.glfw.GLFW;

/** The AE2 checkbox artwork on a native LDLib toggle. */
public final class LdlibCheckbox {
    private static final int WIDTH = 22;
    private static final int HEIGHT = 12;
    private static final LdlibStyleSprite ATLAS = new LdlibStyleSprite(
            ResourceLocation.parse("ae2:textures/guis/checkbox.png"), 64, 64);

    private LdlibCheckbox() {
    }

    public static Toggle create(ScreenStyle style, Component label) {
        var toggle = new Toggle().noText();
        toggle.layout(l -> l.paddingAll(0));
        toggle.toggleStyle(s -> s.baseTexture(IGuiTexture.EMPTY).hoverTexture(IGuiTexture.EMPTY)
                .markTexture(IGuiTexture.EMPTY).unmarkTexture(IGuiTexture.EMPTY));
        toggle.markIcon(mark -> mark.setDisplay(false));
        toggle.toggleButton(button -> {
            LdlibScreens.at(button, 0, 0, 1, 1).layout(l -> l.widthPercent(100).heightPercent(100));
            button.buttonStyle(s -> s.pressedTexture(IGuiTexture.EMPTY));
            button.setFocusable(true);
            button.addEventListener(UIEvents.KEY_DOWN, event -> {
                if (toggle.isActive() && (event.keyCode == GLFW.GLFW_KEY_SPACE
                        || event.keyCode == GLFW.GLFW_KEY_ENTER || event.keyCode == GLFW.GLFW_KEY_KP_ENTER)) {
                    toggle.setOn(!toggle.isOn(), true);
                    event.stopPropagation();
                }
            });
        });

        var off = ATLAS.slice(0, 28, WIDTH, HEIGHT);
        var offHover = ATLAS.slice(WIDTH, 28, WIDTH, HEIGHT);
        var on = ATLAS.slice(0, 40, WIDTH, HEIGHT);
        var onHover = ATLAS.slice(WIDTH, 40, WIDTH, HEIGHT);
        var offDisabled = off.copy().setColor(0x7FFFFFFF);
        var onDisabled = on.copy().setColor(0x7FFFFFFF);
        int normalText = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        int mutedText = style.getColor(PaletteColor.MUTED_TEXT_COLOR).toARGB();
        toggle.style(s -> s.background((graphics, mouseX, mouseY, x, y, w, h, ticks) -> {
            boolean active = toggle.isActive();
            boolean hover = toggle.isHover();
            var face = toggle.isOn() ? (active ? (hover ? onHover : on) : onDisabled)
                    : (active ? (hover ? offHover : off) : offDisabled);
            face.draw(graphics, mouseX, mouseY, x, y, WIDTH, HEIGHT, ticks);

            var font = Minecraft.getInstance().font;
            var lines = font.split(label, Math.max(1, (int) w - WIDTH));
            float lineY = y + (lines.size() > 1 ? 1 : 4);
            for (var line : lines) {
                LDLibFonts.drawText(graphics, font, line, x + 26, lineY, active ? normalText : mutedText, false);
                lineY += font.lineHeight;
            }
        }));
        return toggle;
    }
}
