package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import org.joml.Matrix4f;
import org.joml.Vector3f;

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
            g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, color, false);
        }

        void badge(GuiGraphicsExtractor g, Font font, String text, int textColor) {
            draw(g, GuiSprite.MULTIBLOCK_BADGE);
            g.text(font, text, x + (w - font.width(text)) / 2, y + (h - 7) / 2, textColor, false);
        }

        void tab(GuiGraphicsExtractor g, Font font, Component text, boolean active, boolean hover) {
            background(g, active, hover);
            // AE2 toolbar button face spans y+1..y+17 (1px top bevel, 3px bottom lip).
            String label = text.getString();
            g.text(font, label, x + (w - font.width(label)) / 2, y + 5, active ? ACCENT : INK, false);
            if (active) {
                g.fill(x + 3, bottom() - 3, right() - 3, bottom() - 2, ACCENT);
            }
        }

        void background(GuiGraphicsExtractor g, boolean active, boolean hover) {
            Icon bg = hover ? Icon.TOOLBAR_BUTTON_BACKGROUND_HOVER
                    : active ? Icon.TOOLBAR_BUTTON_BACKGROUND_FOCUS : Icon.TOOLBAR_BUTTON_BACKGROUND;
            // Keep the AE2 bevel at native pixel size even on wider text buttons.
            appeng.client.gui.style.Blitter.icon(bg).src(bg.x, bg.y, 3, 20).dest(x, y).blit(g);
            appeng.client.gui.style.Blitter.icon(bg).src(bg.x + 3, bg.y, 12, 20).dest(x + 3, y, w - 6, 20).blit(g);
            appeng.client.gui.style.Blitter.icon(bg).src(bg.x + 15, bg.y, 3, 20).dest(right() - 3, y).blit(g);
        }

        void button(GuiGraphicsExtractor g, PixelIcon icon, boolean active, boolean hover, boolean enabled) {
            background(g, active, enabled && hover);
            int color = !enabled ? EDGE : active ? ACCENT : INK;
            int left = x + (w - 9) / 2;
            int top = y + 5;
            drawIconAt(g, icon, left, top, color);
            if (active && enabled) {
                g.fill(x + 3, bottom() - 3, right() - 3, bottom() - 2, ACCENT);
            }
        }

        void drawIcon(GuiGraphicsExtractor g, PixelIcon icon, int color) {
            drawIconAt(g, icon, x, y, color);
        }

        private static void drawIconAt(GuiGraphicsExtractor g, PixelIcon icon, int left, int top, int color) {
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

    /** The extractor applies the current GUI transform to scissor coordinates. */
    static void enableLocalScissor(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom) {
        graphics.enableScissor(left, top, right, bottom);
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
                "...#.....",
                "...##....",
                "...###...",
                "...####..",
                "...###...",
                "...##....",
                "...#.....",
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
                "##....##",
                "#......#",
                "..####..",
                "..#..#..",
                "..#..#..",
                "..####..",
                "#......#",
                "##....##");

        private final String[] pixels;

        PixelIcon(String... pixels) {
            this.pixels = pixels;
        }
    }

    private MultiblockPreviewControls() {
    }
}
