package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.widgets.AE2Button;
import appeng.core.AppEng;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;

/** LDLib 9-slice AE2 button with optional accent indicator, tab selection state, and rich tooltips. */
class PanelButton extends Button {
    private static final VanillaSpriteTexture NORMAL = VanillaSpriteTexture.of(AppEng.makeId("button"));
    private static final VanillaSpriteTexture HIGHLIGHTED = VanillaSpriteTexture.of(AppEng.makeId("button_highlighted"));
    private static final VanillaSpriteTexture DISABLED = VanillaSpriteTexture.of(AppEng.makeId("button_disabled"));
    private static final int TEXT_NORMAL = 0xfff2f2f2;
    private static final int TEXT_HOVER = 0xff517497;
    private static final int TEXT_DISABLED = 0xff413f54;
    private static final int TEXT_TAB_ACTIVE = 0xff1f426e;

    private final int posX, posY, boxWidth, boxHeight;
    private final Supplier<Component> label;
    private Supplier<GuiSprite> accent;
    private BooleanSupplier tabSelected;
    private Supplier<List<Component>> tooltip;

    PanelButton(int x, int y, int width, int height, Supplier<Component> label, Runnable action) {
        this.posX = x;
        this.posY = y;
        this.boxWidth = width;
        this.boxHeight = height;
        this.label = label;
        noText();
        IGuiTexture face = (g, mx, my, bx, by, bw, bh, t) -> {
            int ix = Math.round(bx);
            int iy = Math.round(by);
            int iw = Math.round(bw);
            int ih = Math.round(bh);
            boolean selected = tabSelected != null && tabSelected.getAsBoolean();
            boolean active = isActive();
            boolean hover = active && isHover();
            boolean lit = selected || hover;
            var sprite = !active && !selected ? DISABLED : lit ? HIGHLIGHTED : NORMAL;
            sprite.draw(g, mx, my, ix, iy, iw, ih, t);

            GuiSprite bar = selected ? GuiSprite.COMMON_ACCENT_BLUE : (accent == null ? null : accent.get());
            if (bar != null && iw > 6 && ih >= 12) {
                bar.draw(g, ix + 2, iy + ih - 3, iw - 4, 2);
            }

            int textColor = selected ? TEXT_TAB_ACTIVE
                    : !active ? TEXT_DISABLED
                    : hover ? TEXT_HOVER : TEXT_NORMAL;
            int yOffset = (!active && !selected) ? -1 : lit ? 0 : 1;
            var font = Minecraft.getInstance().font;
            AE2Button.renderButtonText(g, font, getMessage(),
                    ix + 2, iy, ix + iw - 2, iy + ih, yOffset, textColor);
        };
        buttonStyle(s -> s.baseTexture(face).hoverTexture(face).pressedTexture(face));
        setOnClick(event -> {
            if (isActive() && isVisible()) {
                UISoundUtils.playButtonClickSound();
                action.run();
            }
        });
    }

    PanelButton accent(Supplier<GuiSprite> accent) {
        this.accent = accent;
        return this;
    }

    PanelButton tab(BooleanSupplier selected) {
        this.tabSelected = selected;
        return this;
    }

    PanelButton tip(Supplier<List<Component>> tooltip) {
        this.tooltip = tooltip;
        return this;
    }

    List<Component> tooltipLines() {
        return tooltip == null ? List.of() : tooltip.get();
    }

    Component getMessage() {
        return label.get();
    }

    int getX() { return posX; }
    int getY() { return posY; }
    int getWidth() { return boxWidth; }
    int getHeight() { return boxHeight; }
}
