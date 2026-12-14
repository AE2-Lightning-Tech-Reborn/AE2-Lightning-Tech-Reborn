package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import appeng.client.gui.Icon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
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

        void draw(GuiGraphics g, GuiSprite sprite) {
            sprite.draw(g, x, y, w, h);
        }

        void label(GuiGraphics g, Font font, String text, int color) {
            g.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, color, false);
        }

        void badge(GuiGraphics g, Font font, String text, int textColor) {
            draw(g, GuiSprite.MULTIBLOCK_BADGE);
            g.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, textColor, false);
        }

        void tab(GuiGraphics g, Font font, Component text, boolean active, boolean hover) {
            background(g, active, hover);
            // AE2 toolbar button face spans y+1..y+17 (1px top bevel, 3px bottom lip).
            String label = text.getString();
            g.drawString(font, label, x + (w - font.width(label)) / 2, y + 5, active ? ACCENT : INK, false);
            if (active) {
                g.fill(x + 3, bottom() - 3, right() - 3, bottom() - 2, ACCENT);
            }
        }

        void background(GuiGraphics g, boolean active, boolean hover) {
            Icon bg = hover ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                    : active ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
            // Keep the AE2 bevel at native pixel size even on wider text buttons.
            bg.getBlitter().src(bg.x, bg.y, 3, 20).dest(x, y).blit(g);
            bg.getBlitter().src(bg.x + 3, bg.y, 12, 20).dest(x + 3, y, w - 6, 20).blit(g);
            bg.getBlitter().src(bg.x + 15, bg.y, 3, 20).dest(right() - 3, y).blit(g);
        }

        void button(GuiGraphics g, PixelIcon icon, boolean active, boolean hover, boolean enabled) {
            background(g, active, enabled && hover);
            int color = !enabled ? EDGE : active ? ACCENT : INK;
            int left = x + (w - 9) / 2;
            int top = y + 5;
            drawIconAt(g, icon, left, top, color);
            if (active && enabled) {
                g.fill(x + 3, bottom() - 3, right() - 3, bottom() - 2, ACCENT);
            }
        }

        void drawIcon(GuiGraphics g, PixelIcon icon, int color) {
            drawIconAt(g, icon, x, y, color);
        }

        private static void drawIconAt(GuiGraphics g, PixelIcon icon, int left, int top, int color) {
            for (int row = 0; row < icon.pixels.length; row++) {
                String line = icon.pixels[row];
                for (int i = line.indexOf('#'); i >= 0; ) {
                    int end = line.indexOf('.', i);
                    if (end < 0) {
                        end = line.length();
                    }
                    g.fill(left + i, top + row, left + end, top + row + 1, color);
                    i = line.indexOf('#', end);
                }
            }
        }
    }

    static Rect rightBadge(Font font, String text, int rightX, int topY, int height) {
        int width = font.width(text) + 6;
        return new Rect(rightX - width, topY, width, height);
    }

    /** GuiGraphics scissor coordinates are absolute and do not follow PoseStack translations. */
    static void enableLocalScissor(
            GuiGraphics guiGraphics,
            int left,
            int top,
            int right,
            int bottom) {
        Matrix4f pose = guiGraphics.pose().last().pose();
        Vector3f first = pose.transformPosition(new Vector3f(left, top, 0.0F));
        Vector3f second = pose.transformPosition(new Vector3f(right, bottom, 0.0F));
        int screenLeft = (int) Math.floor(Math.min(first.x, second.x));
        int screenTop = (int) Math.floor(Math.min(first.y, second.y));
        int screenRight = (int) Math.ceil(Math.max(first.x, second.x));
        int screenBottom = (int) Math.ceil(Math.max(first.y, second.y));
        guiGraphics.enableScissor(screenLeft, screenTop, screenRight, screenBottom);
    }

    enum PixelIcon {
        RESET_VIEW(
                "...###...",
                "..#...#..",
                ".#.....#.",
                "###.....#",
                ".#......#",
                "........#",
                ".#.....#.",
                "..#...#..",
                "...###..."),
        PLAY(
                ".........",
                "..#......",
                "..##.....",
                "..###....",
                "..####...",
                "..###....",
                "..##.....",
                "..#......",
                "........."),
        PAUSE(
                ".........",
                "..##.##..",
                "..##.##..",
                "..##.##..",
                "..##.##..",
                "..##.##..",
                "..##.##..",
                "..##.##..",
                "........."),
        SHELL(
                "..#####..",
                ".#...#.#.",
                "#####..#.",
                "#...#..#.",
                "#...#..#.",
                "#...#..#.",
                "#...#.#..",
                "#####....",
                "........."),
        SHELL_HIDDEN(
                "..#####.#",
                ".#...##..",
                "#####.#..",
                "#...##.#.",
                "#..##..#.",
                "#.###..#.",
                ".##.#.#..",
                "#####....",
                "#........"),
        PLAN(
                ".........",
                ".#######.",
                ".#.#.#.#.",
                ".#######.",
                ".#.#.#.#.",
                ".#######.",
                ".#.#.#.#.",
                ".#######.",
                "........."),
        MINUS(
                ".........",
                ".........",
                ".........",
                ".........",
                "..#####..",
                ".........",
                ".........",
                ".........",
                "........."),
        PLUS(
                ".........",
                ".........",
                "....#....",
                "....#....",
                "..#####..",
                "....#....",
                "....#....",
                ".........",
                "........."),
        PROJECTION(
                ".##...##.",
                ".#.....#.",
                "...###...",
                "..#.#.#..",
                "..#...#..",
                "..#.#.#..",
                "...###...",
                ".#.....#.",
                ".##...##.");

        private final String[] pixels;

        PixelIcon(String... pixels) {
            this.pixels = pixels;
        }
    }

    private MultiblockPreviewControls() {
    }
}
