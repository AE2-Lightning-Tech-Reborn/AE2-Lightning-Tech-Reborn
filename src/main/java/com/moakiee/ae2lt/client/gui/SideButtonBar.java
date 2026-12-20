package com.moakiee.ae2lt.client.gui;

import com.moakiee.ae2lt.client.widgets.TextureToggleButton;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.ResourceLocation;

/**
 * Left-edge button column with optional textured controller controls.
 */
public final class SideButtonBar {
    private static final int ANCHOR_X = 3;
    private static final int ANCHOR_Y = 1;
    private static final int MARGIN = 2;

    private final ResourceLocation texture;
    private final int spacing;
    private final int leftPos;
    private final int topPos;
    private int nextY = ANCHOR_Y + MARGIN;
    private int maxWidth;

    public SideButtonBar(int leftPos, int topPos) {
        this(leftPos, topPos, null);
    }

    public SideButtonBar(int leftPos, int topPos, ResourceLocation texture) {
        this.texture = texture;
        spacing = texture == null ? 4 : 6;
        this.leftPos = leftPos;
        this.topPos = topPos;
    }

    /** Positions {@code button} below the previous one; the caller still registers it as a widget. */
    public <B extends Button> B add(B button) {
        if (texture != null && button instanceof TextureToggleButton toggle) {
            toggle.setToolbarTexture(texture);
        }
        button.setPosition(leftPos + ANCHOR_X - MARGIN - button.getWidth(), topPos + nextY);
        nextY += button.getHeight() + spacing;
        maxWidth = Math.max(maxWidth, button.getWidth());
        return button;
    }

    /** Call from {@code renderBg} after the main GUI texture so the panel tucks under its left frame. */
    public void renderBackground(GuiGraphics graphics) {
        if (maxWidth == 0) {
            return;
        }
        int x = leftPos + ANCHOR_X - maxWidth - 2 * MARGIN;
        int y = topPos + ANCHOR_Y;
        if (texture != null) {
            // The controller strip has a two-pixel top and a four-pixel bottom shadow.
            int panelX = x - 2;
            int panelY = y - 1;
            int height = nextY - ANCHOR_Y + 4;
            graphics.blit(texture, panelX, panelY, 0, 0, 21, 2, 64, 64);
            graphics.blit(texture, panelX, panelY + 2, 21, height - 6, 0, 2, 21, 1, 64, 64);
            graphics.blit(texture, panelX, panelY + height - 4, 0, 3, 21, 4, 64, 64);
            return;
        }
        int right = leftPos + ANCHOR_X;
        int bottom = topPos + nextY - spacing + MARGIN;
        graphics.fill(x, y, right, bottom, 0xFF555555);
        graphics.fill(x + 1, y + 1, right, bottom - 1, 0xFFC6C6C6);
        graphics.fill(x + 1, y + 1, right, y + 2, 0xFFFFFFFF);
    }
}
