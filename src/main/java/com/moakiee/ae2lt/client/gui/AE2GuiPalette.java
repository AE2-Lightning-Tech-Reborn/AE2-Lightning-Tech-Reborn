package com.moakiee.ae2lt.client.gui;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;

/** Shared AE2 resource-pack colors for LT's custom labels and widgets. */
public final class AE2GuiPalette {
    private static final int AE2_DEFAULT_TEXT = 0xFF413F54;

    private AE2GuiPalette() {
    }

    public static ScreenStyle common() {
        // StyleManager caches documents and invalidates them on resource reload.
        return StyleManager.loadStyleDoc("/screens/common/common.json");
    }

    public static int color(PaletteColor color) {
        return common().getColor(color).toARGB();
    }

    /**
     * AE2 has no separate success, warning or accent entries. Keep LT's distinctions on the
     * stock palette and let a pack's chosen foreground take precedence on custom themes.
     */
    public static int accent(ScreenStyle style, int stockColor) {
        int text = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        return text == AE2_DEFAULT_TEXT ? (0xFF000000 | stockColor) : text;
    }
}
