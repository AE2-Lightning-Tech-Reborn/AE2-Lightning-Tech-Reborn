package com.moakiee.ae2lt.client.ldlib;

import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** AE2 form artwork for native LDLib controls. */
public final class LdlibForm {
    private static final LdlibStyleSprite FIELD = new LdlibStyleSprite(
            ResourceLocation.parse("ae2:textures/guis/text_field.png"), 128, 128);
    private static final VanillaSpriteTexture NORMAL = VanillaSpriteTexture.of("ae2:button");
    private static final VanillaSpriteTexture HOVER = VanillaSpriteTexture.of("ae2:button_highlighted");
    private static final VanillaSpriteTexture DISABLED = VanillaSpriteTexture.of("ae2:button_disabled");

    private LdlibForm() {
    }

    public static void styleField(TextField field, int height, BooleanSupplier writable) {
        field.layout(layout -> layout.paddingLeft(2)
                .paddingRight(2 + Minecraft.getInstance().font.width("_"))
                .paddingTop(2).paddingBottom(Math.max(0, height - 11)));
        field.textFieldStyle(s -> s.textColor(0xFFFFFFFF).textShadow(true).focusOverlay(IGuiTexture.EMPTY));
        field.style(s -> s.background((graphics, mouseX, mouseY, x, y, w, h, ticks) -> {
            int row = !writable.getAsBoolean() ? 12 : field.isFocused() ? 24 : 0;
            int left = Math.round(x);
            int top = Math.round(y);
            int width = Math.round(w);
            FIELD.draw(graphics, left, top, 1, 12, 0, row, 1, 12);
            for (int offset = 1; offset < width - 1; offset += 126) {
                int segment = Math.min(126, width - 1 - offset);
                FIELD.draw(graphics, left + offset, top, segment, 12, 1, row, segment, 12);
            }
            FIELD.draw(graphics, left + width - 1, top, 1, 12, 127, row, 1, 12);
        }));
    }

    public static void styleButton(Button button, Supplier<Component> label, Runnable action) {
        styleButton(button, label, action, 0);
    }

    public static void styleButton(Button button, Supplier<Component> label, Runnable action, int labelOffsetY) {
        button.noText();
        IGuiTexture face = (graphics, mouseX, mouseY, x, y, w, h, ticks) -> {
            boolean active = button.isActive();
            boolean hover = button.isHover();
            var sprite = !active ? DISABLED : hover ? HOVER : NORMAL;
            sprite.draw(graphics, mouseX, mouseY, x, y, w, h, ticks);
            var text = label.get();
            var font = Minecraft.getInstance().font;
            int color = !active ? 0xFF413F54 : hover ? 0xFF517497 : 0xFFF2F2F2;
            int left = (int) x;
            int top = (2 * (int) y + (int) h - 9) / 2 + 1 + labelOffsetY;
            int width = font.width(text);
            int inner = (int) w - 4;
            if (width <= inner) {
                LDLibFonts.drawText(graphics, font, text.getVisualOrderText(),
                        left + (int) w / 2 - width / 2, top - (!active ? -1 : hover ? 0 : 1), color, false);
            } else if (inner > 0) {
                int overflow = width - inner;
                double period = Math.max(overflow * 0.5, 3.0);
                double phase = Math.sin(Math.PI / 2 * Math.cos(2 * Math.PI * (Util.getMillis() / 1000.0) / period)) / 2 + 0.5;
                graphics.enableScissor(left + 2, (int) y + labelOffsetY,
                        left + 2 + inner, (int) (y + h) + labelOffsetY);
                try {
                    LDLibFonts.drawText(graphics, font, text.getVisualOrderText(),
                            left + 2 - (int) (phase * overflow), top, color, false);
                } finally {
                    graphics.disableScissor();
                }
            }
        };
        button.buttonStyle(s -> s.baseTexture(face).hoverTexture(face).pressedTexture(face));
        button.setOnClick(event -> action.run());
    }
}
