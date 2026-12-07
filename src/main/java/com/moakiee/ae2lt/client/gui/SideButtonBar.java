package com.moakiee.ae2lt.client.gui;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;

/**
 * Left-edge button column using the spacing of AE2 15's {@code VerticalButtonBar}.
 */
public final class SideButtonBar {
    private static final int ANCHOR_X = 3;
    private static final int ANCHOR_Y = 1;
    private static final int VERTICAL_SPACING = 4;
    private static final int MARGIN = 2;

    private final int leftPos;
    private final int topPos;
    private int nextY = ANCHOR_Y + MARGIN;
    private int maxWidth;

    public SideButtonBar(int leftPos, int topPos) {
        this.leftPos = leftPos;
        this.topPos = topPos;
    }

    /** Positions {@code button} below the previous one; the caller still registers it as a widget. */
    public <B extends Button> B add(B button) {
        button.setPosition(leftPos + ANCHOR_X - MARGIN - button.getWidth(), topPos + nextY);
        nextY += button.getHeight() + VERTICAL_SPACING;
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
        int right = leftPos + ANCHOR_X;
        int bottom = topPos + nextY - VERTICAL_SPACING + MARGIN;
        graphics.fill(x, y, right, bottom, 0xFF555555);
        graphics.fill(x + 1, y + 1, right, bottom - 1, 0xFFC6C6C6);
        graphics.fill(x + 1, y + 1, right, y + 2, 0xFFFFFFFF);
    }
}
