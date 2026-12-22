package com.moakiee.ae2lt.integration.recipeviewer.multiblock;


import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import appeng.util.Icon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

final class MultiblockPreviewControls {
    static final int INK = 0xFF2D3047;
    static final int MUTED = 0xFF5A5E78;
    static final int LIGHT = 0xFFF4F5FF;
    static final int SHADOW = 0xFFA4A8BA;
    static final int ACCENT = 0xFF2B6CB0;
    static final int ACTIVE = 0xFF3E4C80;
    static final int EDGE = 0xFF7B7F94;
    static final int DIVIDER = 0xFFC5C8D6;
    static final int CONTROLLER_MARK = 0xFFD47412;

    // The same swatches also draw pixel icons and selection bars. Only remap lettering.
    static int textColor(int stockColor) {
        return AE2GuiPalette.accent(AE2GuiPalette.common(), stockColor);
    }

    record Rect(int x, int y, int w, int h) {
        int right() {
            return x + w;
        }

        int bottom() {
            return y + h;
        }

        boolean contains(double mouseX, double mouseY) {
            return mouseX >= x && mouseX < right() && mouseY >= y && mouseY < bottom();
        }

        void draw(GuiGraphicsExtractor g, GuiSprite sprite) {
            sprite.draw(g, x, y, w, h);
        }

        void label(GuiGraphicsExtractor g, Font font, String text, int color) {
            g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, textColor(color), false);
        }

        void badge(GuiGraphicsExtractor g, Font font, String text, int color) {
            draw(g, GuiSprite.MULTIBLOCK_BADGE);
            label(g, font, text, color);
        }

        void tab(GuiGraphicsExtractor g, Font font, Component text, boolean active, boolean hover) {
            int top = background(g, active, hover);
            String label = text.getString();
            g.text(font, label, x + (w - font.width(label)) / 2, top + 5, textColor(active ? ACCENT : INK), false);
        }

        int background(GuiGraphicsExtractor g, boolean active, boolean hover) {
            // Match AE2 IconButton's hover offset without moving the hitbox.
            int top = y + (hover ? 1 : 0);
            Icon bg = hover ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                    : active ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
            // Keep the AE2 bevel at native pixel size even on wider text buttons.
            appeng.client.gui.style.Blitter.icon(bg).src(bg.x, bg.y, 3, 20).dest(x, top).blit(g);
            appeng.client.gui.style.Blitter.icon(bg).src(bg.x + 3, bg.y, 12, 20).dest(x + 3, top, w - 6, 20).blit(g);
            appeng.client.gui.style.Blitter.icon(bg).src(bg.x + 15, bg.y, 3, 20).dest(right() - 3, top).blit(g);
            if (active) {
                GuiSprite.COMMON_ACCENT_BLUE.draw(g, x + 3, top + h - 3, w - 6, 1);
            }
            return top;
        }

        void button(GuiGraphicsExtractor g, PixelIcon icon, boolean active, boolean hover, boolean enabled) {
            int top = background(g, active && enabled, enabled && hover);
            int color = !enabled ? EDGE : active ? ACCENT : INK;
            int left = x + (w - 9) / 2;
            icon.sprite.overlayTinted(g, left, top + 5, 9, 9, color);
        }

        void drawIcon(GuiGraphicsExtractor g, PixelIcon icon, int color) {
            icon.sprite.overlayTinted(g, x, y, 9, 9, color);
        }
    }

    static Rect rightBadge(Font font, String text, int rightX, int topY, int height) {
        int width = font.width(text) + 6;
        return new Rect(rightX - width, topY, width, height);
    }

    /** The extractor applies the current GUI transform to scissor coordinates. */
    static void enableLocalScissor(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
        graphics.enableScissor(left, top, right, bottom);
    }

    enum PixelIcon {
        RESET_VIEW(GuiSprite.MULTIBLOCK_ICON_RESET_VIEW),
        PLAY(GuiSprite.MULTIBLOCK_ICON_PLAY),
        PAUSE(GuiSprite.MULTIBLOCK_ICON_PAUSE),
        SHELL(GuiSprite.MULTIBLOCK_ICON_SHELL),
        SHELL_HIDDEN(GuiSprite.MULTIBLOCK_ICON_SHELL_HIDDEN),
        PLAN(GuiSprite.MULTIBLOCK_ICON_PLAN),
        MINUS(GuiSprite.MULTIBLOCK_ICON_MINUS),
        PLUS(GuiSprite.MULTIBLOCK_ICON_PLUS),
        PROJECTION(GuiSprite.MULTIBLOCK_ICON_PROJECTION);

        private final GuiSprite sprite;

        PixelIcon(GuiSprite sprite) {
            this.sprite = sprite;
        }
    }

    private MultiblockPreviewControls() {
    }
}
