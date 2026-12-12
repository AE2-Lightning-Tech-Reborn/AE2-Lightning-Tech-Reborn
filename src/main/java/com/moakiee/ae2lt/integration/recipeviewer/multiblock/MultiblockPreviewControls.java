package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import org.joml.Matrix4f;
import org.joml.Vector3f;

import appeng.client.gui.Icon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

final class MultiblockPreviewControls {
    static final int INK = 0xFF303048;
    static final int MUTED = 0xFF53566F;
    static final int LIGHT = 0xFFF2F3FF;
    static final int ACCENT = 0xFF31669E;
    static final int ACTIVE = 0xFF424F83;
    static final int EDGE = 0xFF7E8196;
    static final int PANEL = 0xFFC9CBD7;

    static final int SURFACE = 0xFFE4E5EC;
    static final int SELECTED = 0xFFA1D2FC;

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

        void fill(GuiGraphics g, int color) {
            g.fill(x, y, right(), bottom(), color);
        }

        void label(GuiGraphics g, Font font, String text, int color) {
            g.drawString(font, text, x + (w - font.width(text)) / 2, y + (h - 8) / 2, color, false);
        }

        void inset(GuiGraphics g, int fill) {
            fill(g, LIGHT);
            g.fill(x, y, right() - 1, bottom() - 1, EDGE);
            g.fill(x + 1, y + 1, right() - 1, bottom() - 1, fill);
        }

        void tab(GuiGraphics g, Font font, Component text, boolean active, boolean hover) {
            background(g, active, hover);
            label(g, font, text.getString(), INK);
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
            int color = !enabled ? EDGE : active ? ACTIVE : INK;
            int left = x + w / 2 - 4;
            int top = y + 5;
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
                "...####..",
                "..#....#.",
                ".#......#",
                ".#......#",
                "###.....#",
                ".#......#",
                ".......#.",
                "..#...#..",
                "...###..."),
        PLAY(
                "..#......",
                "..##.....",
                "..###....",
                "..####...",
                "..#####..",
                "..####...",
                "..###....",
                "..##.....",
                "..#......"),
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
                "...###...",
                ".##...##.",
                "#.#....#.",
                "#..#...#.",
                "#...#..#.",
                "#....#.#.",
                ".##...##.",
                "...###...",
                "........."),
        SHELL_HIDDEN(
                "...###..#",
                ".##...###",
                "#.#...##.",
                "#..#.##..",
                "#...##.#.",
                "#..##..#.",
                ".###..##.",
                ".####....",
                "#........"),
        PLAN(
                "#########",
                "#..#.#..#",
                "#..#.#..#",
                "#########",
                "#..#.#..#",
                "#########",
                "#..#.#..#",
                "#..#.#..#",
                "#########"),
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
                "....#....",
                "....#....",
                "....#....",
                "..#####..",
                "....#....",
                "....#....",
                "....#....",
                ".........");

        private final String[] pixels;

        PixelIcon(String... pixels) {
            this.pixels = pixels;
        }
    }

    private MultiblockPreviewControls() {
    }
}
