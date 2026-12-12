package com.moakiee.ae2lt.client.gui;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.resources.Identifier;

import appeng.core.AppEng;

/**
 * Left-edge button column for screens that are not {@code AEBaseScreen}s. Mirrors the layout of
 * AE2's {@code VerticalButtonBar} and draws the same {@code vertical_buttons_bg} backing panel, so
 * multiblock controller screens get the same docked side bar as native AE2 machines.
 */
public final class SideButtonBar {
    private static final Identifier BACKGROUND = AppEng.makeId("vertical_buttons_bg");
    // Same constants as AE2's VerticalButtonBar with the toolbar at (3, 1) from common.json.
    private static final int ANCHOR_X = 3;
    private static final int ANCHOR_Y = 1;
    private static final int VERTICAL_SPACING = 6;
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
    public void renderBackground(GuiGraphicsExtractor graphics) {
        if (maxWidth == 0) {
            return;
        }
        int x = ANCHOR_X - maxWidth - 2 * MARGIN;
        graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, BACKGROUND,
                leftPos + x - 2,
                topPos + ANCHOR_Y - 1,
                maxWidth + 2 * MARGIN + 1,
                nextY - ANCHOR_Y + 4);
    }
}
