package com.moakiee.ae2lt.client.gui;

import com.moakiee.ae2lt.AE2LightningTech;

import appeng.client.gui.style.Blitter;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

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
    MULTIBLOCK_BADGE("multiblock/badge"),
    MULTIBLOCK_BADGE_HOVER("multiblock/badge_hover"),
    MULTIBLOCK_EMPTY("multiblock/empty"),
    MULTIBLOCK_FRAME("multiblock/frame"),
    MULTIBLOCK_GRID("multiblock/grid"),
    MULTIBLOCK_HEADER("multiblock/header"),
    MULTIBLOCK_HIDDEN("multiblock/hidden"),
    MULTIBLOCK_HOVER("multiblock/hover"),
    MULTIBLOCK_LAYER("multiblock/layer"),
    MULTIBLOCK_PARTS("multiblock/parts"),
    MULTIBLOCK_RAIL("multiblock/rail"),
    MULTIBLOCK_ROW("multiblock/row"),
    MULTIBLOCK_SELECTED("multiblock/selected"),
    MULTIBLOCK_SLOT("multiblock/slot"),
    MULTIBLOCK_TAG("multiblock/tag"),
    MULTIBLOCK_TAG_HOVER("multiblock/tag_hover"),
    MULTIBLOCK_THUMB("multiblock/thumb"),
    MULTIBLOCK_THUMB_HOVER("multiblock/thumb_hover"),
    MULTIBLOCK_TILE("multiblock/tile"),
    MULTIBLOCK_TRACK("multiblock/track"),
    MULTIBLOCK_VIEW("multiblock/view"),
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

    private final Identifier id;

    GuiSprite(String path) {
        id = Identifier.fromNamespaceAndPath(AE2LightningTech.MODID, path);
    }

    public void draw(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, id, x, y, width, height);
    }

    public void overlay(GuiGraphicsExtractor graphics, int x, int y, int width, int height) {
        Blitter.guiSprite(id).blending(true).dest(x, y, width, height).blit(graphics);
    }
}
