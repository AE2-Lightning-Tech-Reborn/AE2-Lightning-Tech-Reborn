package com.moakiee.ae2lt.client.gui;

import com.moakiee.ae2lt.AE2LightningTech;
import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

public enum GuiSprite {
    FREQUENCY_BOUND_LABEL("frequency/bound_label"),
    FREQUENCY_CARD("frequency/card"),
    FREQUENCY_CONTROLLER("frequency/controller"),
    FREQUENCY_DEVICE("frequency/device"),
    FREQUENCY_DIMMER("frequency/dimmer"),
    FREQUENCY_ERROR("frequency/error"),
    FREQUENCY_MODAL_TITLE("frequency/modal_title"),
    FREQUENCY_PREVIEW("frequency/preview"),
    FREQUENCY_ROW_SELECTED("frequency/row_selected"),
    FREQUENCY_ROW_SELECTED_HOVER("frequency/row_selected_hover"),
    FREQUENCY_SWATCH_HOVER("frequency/swatch_hover"),
    FREQUENCY_SWATCH_NORMAL("frequency/swatch_normal"),
    FREQUENCY_SWATCH_SELECTED("frequency/swatch_selected"),
    HUB_BUTTON_DISABLED("hub/button_disabled"),
    HUB_BUTTON_HOVER("hub/button_hover"),
    HUB_BUTTON_NORMAL("hub/button_normal"),
    HUB_ROW_HOVER("hub/row_hover"),
    HUB_ROW_SELECTED("hub/row_selected"),
    LOOP_CANVAS("loop/canvas"),
    LOOP_CHILD("loop/child"),
    LOOP_GROUP("loop/group"),
    LOOP_HOVER("loop/hover"),
    LOOP_LEGEND("loop/legend"),
    MULTIBLOCK_ALTERNATE("multiblock/alternate"),
    MULTIBLOCK_BADGE("multiblock/badge", 32, 12, 1),
    MULTIBLOCK_BADGE_HOVER("multiblock/badge_hover", 32, 12, 1),
    MULTIBLOCK_EMPTY("multiblock/empty"),
    MULTIBLOCK_FRAME("multiblock/frame", 300, 184, 2),
    MULTIBLOCK_GRID("multiblock/grid"),
    MULTIBLOCK_HEADER("multiblock/header"),
    MULTIBLOCK_HIDDEN("multiblock/hidden"),
    MULTIBLOCK_HOVER("multiblock/hover"),
    MULTIBLOCK_LAYER("multiblock/layer", 32, 20, 1),
    MULTIBLOCK_PARTS("multiblock/parts", 100, 136, 1),
    MULTIBLOCK_RAIL("multiblock/rail", 16, 136, 1),
    MULTIBLOCK_ROW("multiblock/row"),
    MULTIBLOCK_SELECTED("multiblock/selected"),
    MULTIBLOCK_SLOT("multiblock/slot", 18, 18, 1),
    MULTIBLOCK_TAG("multiblock/tag", 32, 12, 3),
    MULTIBLOCK_TAG_HOVER("multiblock/tag_hover", 32, 12, 3),
    MULTIBLOCK_THUMB("multiblock/thumb"),
    MULTIBLOCK_THUMB_HOVER("multiblock/thumb_hover"),
    MULTIBLOCK_TILE("multiblock/tile"),
    MULTIBLOCK_TRACK("multiblock/track"),
    MULTIBLOCK_VIEW("multiblock/view", 150, 136, 1),
    NETWORK_LOCATE_HOVER("network/locate_hover"),
    NETWORK_LOCATE_NORMAL("network/locate_normal"),
    NETWORK_LOCATE_SELECTED("network/locate_selected"),
    NETWORK_LOCATE_SELECTED_HOVER("network/locate_selected_hover"),
    NETWORK_ROW_HOVER("network/row_hover"),
    NETWORK_ROW_NORMAL("network/row_normal"),
    NETWORK_ROW_SELECTED("network/row_selected"),
    NETWORK_ROW_SELECTED_HOVER("network/row_selected_hover"),
    TIANSHU_MAINTENANCE_FOOTER("tianshu/maintenance_footer"),
    TIANSHU_ROW_EVEN("tianshu/row_even"),
    TIANSHU_ROW_HOVER("tianshu/row_hover"),
    TIANSHU_ROW_ODD("tianshu/row_odd");

    private final ResourceLocation id;
    private final int sourceWidth;
    private final int sourceHeight;
    private final int border;

    GuiSprite(String path) {
        this(path, 1, 1, 0);
    }

    GuiSprite(String path, int sourceWidth, int sourceHeight, int border) {
        id = new ResourceLocation(AE2LightningTech.MODID, "textures/gui/sprites/" + path + ".png");
        this.sourceWidth = sourceWidth;
        this.sourceHeight = sourceHeight;
        this.border = border;
    }

    public void draw(GuiGraphics graphics, int x, int y, int width, int height) {
        if (width <= 0 || height <= 0) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        if (border == 0) {
            graphics.blit(id, x, y, width, height, 0.0F, 0.0F, 1, 1, 1, 1);
            return;
        }
        int horizontalBorder = Math.min(border, width / 2);
        int verticalBorder = Math.min(border, height / 2);
        int[] destX = {x, x + horizontalBorder, x + width - horizontalBorder, x + width};
        int[] destY = {y, y + verticalBorder, y + height - verticalBorder, y + height};
        int[] sourceX = {0, border, sourceWidth - border, sourceWidth};
        int[] sourceY = {0, border, sourceHeight - border, sourceHeight};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                int partWidth = destX[column + 1] - destX[column];
                int partHeight = destY[row + 1] - destY[row];
                if (partWidth > 0 && partHeight > 0) {
                    graphics.blit(id, destX[column], destY[row], partWidth, partHeight,
                            sourceX[column], sourceY[row], sourceX[column + 1] - sourceX[column],
                            sourceY[row + 1] - sourceY[row], sourceWidth, sourceHeight);
                }
            }
        }
    }

    public void overlay(GuiGraphics graphics, int x, int y, int width, int height) {
        draw(graphics, x, y, width, height);
    }
}
