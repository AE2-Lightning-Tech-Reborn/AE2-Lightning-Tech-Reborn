package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.Icon;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.moakiee.ae2lt.client.gui.FittingText;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Shared panel geometry and container-preserving navigation for upload alias pages. */
abstract class TianshuUploadAliasScreen<M extends MEStorageMenu> extends TianshuUploadPage<M> {
    protected static final LdlibStyleSprite PANEL_ATLAS = new LdlibStyleSprite(ResourceLocation.fromNamespaceAndPath(
            "ae2lt", "textures/gui/wireless_overloaded_home.png"), 256, 256);
    private final Component heading;

    TianshuUploadAliasScreen(AEBaseScreen<M> parent, String style, String title) {
        super(parent, style);
        heading = text(title);

    }

    static Component text(String key, Object... args) {
        return Component.translatable("ae2lt.tianshu.aliases." + key, args);
    }

    @Override
    protected void sizePage() {
        imageWidth = Math.min(preferredWidth(), Math.max(100, width - 16));
        imageHeight = Math.min(preferredHeight(), Math.max(100, height - 20));
    }

    protected int preferredHeight() { return 220; }

    protected int preferredWidth() { return 304; }

    @Override
    protected void buildPage(UIElement root) {
        var toolbar = leftToolbar();
        toolbar.installInto(root);
        toolbar.update();
        var back = LdlibToolbarButton.sideTab(Icon.BACK, this::onClose, Component.translatable("gui.back"));
        root.addChild(LdlibScreens.at(back.setId("back"), imageWidth - 28, -5, 20, 20));
    }

    protected void place(UIElement root, Button button, int x, int y, int width) {
        root.addChild(LdlibScreens.at(button, x, y, width, 20));
    }

    protected String clipped(String value, int width) {
        return FittingText.withEllipsis(font, value, width);
    }

    @Override
    protected void drawPage(GuiGraphics g, int mouseX, int mouseY) {
        int[] sourceX = {0, 10, 185, 195};
        int[] sourceY = {0, 18, 155, 157};
        int[] targetX = {0, 10, imageWidth - 10, imageWidth};
        int[] targetY = {0, 18, imageHeight - 2, imageHeight};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                PANEL_ATLAS.draw(g, targetX[column], targetY[row],
                        targetX[column + 1] - targetX[column], targetY[row + 1] - targetY[row],
                        sourceX[column], sourceY[row], sourceX[column + 1] - sourceX[column],
                        row == 1 ? 1 : sourceY[row + 1] - sourceY[row]);
            }
        }
        com.moakiee.ae2lt.client.ldlib.LdlibText.drawString(g, font, clipped(heading.getString(), imageWidth - 42),
                10, 7, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
    }

}
