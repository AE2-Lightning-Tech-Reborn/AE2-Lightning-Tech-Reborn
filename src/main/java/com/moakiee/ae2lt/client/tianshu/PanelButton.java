package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.Icon;
import appeng.client.gui.style.Blitter;
import java.util.function.Supplier;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** Retain AE's two-pixel toolbar edges when a translated label needs a wider button. */
class PanelButton extends Button {
    private final Supplier<Component> label;

    PanelButton(int x, int y, int width, int height, Supplier<Component> label, Runnable action) {
        super(x, y, width, height, Component.empty(), ignored -> action.run(), DEFAULT_NARRATION);
        this.label = label;
    }

    @Override public Component getMessage() { return label.get(); }

    @Override public void renderWidget(GuiGraphics g, int mx, int my, float t) {
        var icon = !active ? Icon.TOOLBAR_BUTTON_BACKGROUND
                : isHovered() ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                : isFocused() ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
        var tile = icon.getBlitter().copy();
        if (!active) tile.opacity(.48f);
        stretch(g, tile, getX(), getY(), width, height);
        drawLabel(g, mx, my);
    }

    protected void drawLabel(GuiGraphics g, int mx, int my) {
        var font = Minecraft.getInstance().font;
        var label = getMessage().getString();
        int w = font.width(label);
        if (w > width - 4) label = font.plainSubstrByWidth(label, width - 8) + "…";
        g.drawString(font, label, getX() + (width - font.width(label)) / 2, getY() + (height - 8) / 2,
                active ? 0xffffffff : 0xff555568, true);
    }

    private static void stretch(GuiGraphics g, Blitter tile, int x, int y, int w, int h) {
        int u = tile.getSrcX(), v = tile.getSrcY(), size = tile.getSrcWidth();
        tile.src(u,v,2,size).dest(x,y,2,h).blit(g);
        tile.src(u+2,v,size-4,size).dest(x+2,y,w-4,h).blit(g);
        tile.src(u+size-2,v,2,size).dest(x+w-2,y,2,h).blit(g);
    }
}
