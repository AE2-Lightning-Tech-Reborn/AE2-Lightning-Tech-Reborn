package com.moakiee.ae2lt.client.gui;

import com.mojang.blaze3d.systems.RenderSystem;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import com.moakiee.ae2lt.AE2LightningTech;

/**
 * 1.20.1 sprite registry with built-in nine-slice scaling and color tinting
 * (MC 1.20.1 does not have 1.20.2+'s GuiGraphics#blitSprite atlas loader).
 */
public enum GuiSprite {
    COMMON_ACCENT_AMBER("common/accent_amber"),
    COMMON_ACCENT_BLUE("common/accent_blue"),
    COMMON_ACCENT_EMERALD("common/accent_emerald"),
    COMMON_ACCENT_GRAY("common/accent_gray"),
    COMMON_ACCENT_GREEN("common/accent_green"),
    COMMON_ACCENT_RED("common/accent_red"),
    COMMON_ACCENT_SKY("common/accent_sky"),
    COMMON_ACCENT_WHITE("common/accent_white"),
    COMMON_DIMMER("common/dimmer"),
    COMMON_DIVIDER("common/divider"),
    COMMON_FRAME("common/frame", 64, 64, 4),
    COMMON_HEADER("common/header", 32, 20, 1),
    COMMON_OUTLINE("common/outline", 8, 8, 1),
    COMMON_PANEL("common/panel", 32, 32, 1),
    COMMON_PILL_DARK("common/pill_dark", 16, 12, 2),
    COMMON_ROW_DISABLED("common/row_disabled"),
    COMMON_ROW_DISABLED_HOVER("common/row_disabled_hover"),
    COMMON_ROW_HOVER("common/row_hover", 32, 21, 1),
    COMMON_ROW_NORMAL("common/row_normal", 32, 21, 1),
    COMMON_ROW_SELECTED("common/row_selected", 32, 21, 1),
    COMMON_RULE("common/rule"),
    COMMON_SEPARATOR_V("common/separator_v"),
    COMMON_SLIDER_TRACK("common/slider_track", 32, 5, 1),
    COMMON_SLOT("common/slot", 18, 18, 1),
    COMMON_SLOT_BADGE("common/slot_badge"),
    COMMON_SLOT_FLUID_SUB("common/slot_fluid_sub"),
    COMMON_SLOT_HOVER("common/slot_hover", 18, 18, 1),
    COMMON_SLOT_MATCH("common/slot_match"),
    COMMON_SLOT_SELECTED("common/slot_selected", 20, 20, 2),
    COMMON_SURFACE("common/surface"),
    COMMON_SWATCH_FILL("common/swatch_fill"),
    COMMON_SWATCH_FRAME("common/swatch_frame", 6, 6, 1),
    COMMON_WELL("common/well", 32, 32, 1),
    FREQUENCY_BOUND_LABEL("frequency/bound_label"),
    FREQUENCY_CARD("frequency/card"),
    FREQUENCY_CONTROLLER("frequency/controller"),
    FREQUENCY_DEVICE("frequency/device"),
    FREQUENCY_ERROR("frequency/error"),
    FREQUENCY_MODAL_TITLE("frequency/modal_title"),
    FREQUENCY_PREVIEW("frequency/preview"),
    FREQUENCY_ROW_SELECTED("frequency/row_selected"),
    FREQUENCY_ROW_SELECTED_HOVER("frequency/row_selected_hover"),
    FREQUENCY_SWATCH_HOVER("frequency/swatch_hover"),
    FREQUENCY_SWATCH_NORMAL("frequency/swatch_normal"),
    FREQUENCY_SWATCH_SELECTED("frequency/swatch_selected"),
    FREQUENCY_TOOLTIP_CHECK("frequency/tooltip_check"),
    FREQUENCY_TOOLTIP_CHIP_FE("frequency/tooltip_chip_fe", 34, 12, 2),
    FREQUENCY_TOOLTIP_CHIP_ME("frequency/tooltip_chip_me", 34, 12, 2),
    FREQUENCY_TOOLTIP_CHIP_OFF("frequency/tooltip_chip_off", 34, 12, 2),
    FREQUENCY_TOOLTIP_CROSS("frequency/tooltip_cross"),
    FREQUENCY_TOOLTIP_DASH("frequency/tooltip_dash"),
    FREQUENCY_TOOLTIP_DIVIDER("frequency/tooltip_divider"),
    FREQUENCY_TOOLTIP_SIGNAL("frequency/tooltip_signal"),
    HUD_RAILGUN_AURA("hud/railgun_aura"),
    HUD_RAILGUN_PIP_OFF("hud/railgun_pip_off"),
    HUD_RAILGUN_PIP_ON("hud/railgun_pip_on"),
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
    MULTIBLOCK_CONTROLLER_MARK("multiblock/controller_mark"),
    MULTIBLOCK_EMPTY("multiblock/empty"),
    MULTIBLOCK_FRAME("multiblock/frame", 300, 184, 2),
    MULTIBLOCK_GRID("multiblock/grid"),
    MULTIBLOCK_HEADER("multiblock/header"),
    MULTIBLOCK_HIDDEN("multiblock/hidden"),
    MULTIBLOCK_HOVER("multiblock/hover"),
    MULTIBLOCK_ICON_MINUS("multiblock/icon_minus"),
    MULTIBLOCK_ICON_PAUSE("multiblock/icon_pause"),
    MULTIBLOCK_ICON_PLAN("multiblock/icon_plan"),
    MULTIBLOCK_ICON_PLAY("multiblock/icon_play"),
    MULTIBLOCK_ICON_PLUS("multiblock/icon_plus"),
    MULTIBLOCK_ICON_PROJECTION("multiblock/icon_projection"),
    MULTIBLOCK_ICON_RESET_VIEW("multiblock/icon_reset_view"),
    MULTIBLOCK_ICON_SHELL("multiblock/icon_shell"),
    MULTIBLOCK_ICON_SHELL_HIDDEN("multiblock/icon_shell_hidden"),
    MULTIBLOCK_LAYER("multiblock/layer", 32, 20, 1),
    MULTIBLOCK_PARTS("multiblock/parts", 100, 136, 1),
    MULTIBLOCK_RAIL("multiblock/rail", 16, 136, 1),
    MULTIBLOCK_ROW("multiblock/row"),
    MULTIBLOCK_SELECTED("multiblock/selected"),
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
    NETWORK_ROW_SELECTED("network/row_selected"),
    NETWORK_ROW_SELECTED_HOVER("network/row_selected_hover"),
    PHASE_TOOLTIP_CHIP("phase/tooltip_chip_phase", 34, 12, 2),
    TIANSHU_MAINTENANCE_FOOTER("tianshu/maintenance_footer"),
    TIANSHU_ROW_EVEN("tianshu/row_even"),
    TIANSHU_ROW_HOVER("tianshu/row_hover"),
    TIANSHU_ROW_ODD("tianshu/row_odd");

    private final ResourceLocation texture;
    private final int texWidth;
    private final int texHeight;
    private final int border;

    GuiSprite(String path) {
        this(path, 0, 0, 0);
    }

    GuiSprite(String path, int texWidth, int texHeight, int border) {
        this.texture = new ResourceLocation(AE2LightningTech.MODID, "textures/gui/sprites/" + path + ".png");
        this.texWidth = texWidth;
        this.texHeight = texHeight;
        this.border = border;
    }

    public void draw(GuiGraphics graphics, int x, int y, int width, int height) {
        render(graphics, x, y, width, height, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    public void drawTinted(GuiGraphics graphics, int x, int y, int width, int height, int argb) {
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        float r = ((argb >>> 16) & 0xFF) / 255.0F;
        float g = ((argb >>> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        render(graphics, x, y, width, height, r, g, b, a);
    }

    public void overlay(GuiGraphics graphics, int x, int y, int width, int height) {
        render(graphics, x, y, width, height, 1.0F, 1.0F, 1.0F, 1.0F);
    }

    public void overlayTinted(GuiGraphics graphics, int x, int y, int width, int height, int rgb) {
        float r = ((rgb >>> 16) & 0xFF) / 255.0F;
        float g = ((rgb >>> 8) & 0xFF) / 255.0F;
        float b = (rgb & 0xFF) / 255.0F;
        render(graphics, x, y, width, height, r, g, b, 1.0F);
    }

    public void overlayTintedArgb(GuiGraphics graphics, int x, int y, int width, int height, int argb) {
        drawTinted(graphics, x, y, width, height, argb);
    }

    public static void drawColorSwatch(GuiGraphics graphics, int x, int y, int size, int rgb) {
        COMMON_SWATCH_FRAME.draw(graphics, x, y, size, size);
        COMMON_SWATCH_FILL.overlayTinted(graphics, x + 1, y + 1, size - 2, size - 2, rgb);
    }

    private void render(GuiGraphics graphics, int x, int y, int width, int height, float r, float g, float b, float a) {
        if (width <= 0 || height <= 0) {
            return;
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        graphics.setColor(r, g, b, a);
        if (border <= 0) {
            graphics.blit(texture, x, y, width, height, 0.0F, 0.0F, 1, 1, 1, 1);
        } else {
            drawNineSlice(graphics, x, y, width, height);
        }
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private void drawNineSlice(GuiGraphics graphics, int x, int y, int width, int height) {
        int b = border;
        int left = Math.min(b, width / 2);
        int right = Math.min(b, width - left);
        int top = Math.min(b, height / 2);
        int bottom = Math.min(b, height - top);
        int centerW = width - left - right;
        int centerH = height - top - bottom;
        int srcCenterW = texWidth - 2 * b;
        int srcCenterH = texHeight - 2 * b;

        // Corners
        if (left > 0 && top > 0) {
            graphics.blit(texture, x, y, left, top, 0, 0, left, top, texWidth, texHeight);
        }
        if (right > 0 && top > 0) {
            graphics.blit(texture, x + width - right, y, right, top, texWidth - right, 0, right, top, texWidth, texHeight);
        }
        if (left > 0 && bottom > 0) {
            graphics.blit(texture, x, y + height - bottom, left, bottom, 0, texHeight - bottom, left, bottom, texWidth, texHeight);
        }
        if (right > 0 && bottom > 0) {
            graphics.blit(texture, x + width - right, y + height - bottom, right, bottom,
                    texWidth - right, texHeight - bottom, right, bottom, texWidth, texHeight);
        }
        // Edges
        if (centerW > 0 && top > 0) {
            graphics.blit(texture, x + left, y, centerW, top, b, 0, srcCenterW, top, texWidth, texHeight);
        }
        if (centerW > 0 && bottom > 0) {
            graphics.blit(texture, x + left, y + height - bottom, centerW, bottom,
                    b, texHeight - bottom, srcCenterW, bottom, texWidth, texHeight);
        }
        if (left > 0 && centerH > 0) {
            graphics.blit(texture, x, y + top, left, centerH, 0, b, left, srcCenterH, texWidth, texHeight);
        }
        if (right > 0 && centerH > 0) {
            graphics.blit(texture, x + width - right, y + top, right, centerH,
                    texWidth - right, b, right, srcCenterH, texWidth, texHeight);
        }
        // Center
        if (centerW > 0 && centerH > 0) {
            graphics.blit(texture, x + left, y + top, centerW, centerH,
                    b, b, srcCenterW, srcCenterH, texWidth, texHeight);
        }
    }
}
