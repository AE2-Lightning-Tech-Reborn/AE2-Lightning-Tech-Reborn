package com.moakiee.ae2lt.client.gui;

import com.moakiee.ae2lt.AE2LightningTech;
import com.mojang.blaze3d.systems.RenderSystem;

import appeng.client.gui.style.Blitter;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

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
    COMMON_FRAME("common/frame"),
    COMMON_HEADER("common/header"),
    COMMON_OUTLINE("common/outline"),
    COMMON_PANEL("common/panel"),
    COMMON_PILL_DARK("common/pill_dark"),
    COMMON_ROW_DISABLED("common/row_disabled"),
    COMMON_ROW_DISABLED_HOVER("common/row_disabled_hover"),
    COMMON_ROW_HOVER("common/row_hover"),
    COMMON_ROW_NORMAL("common/row_normal"),
    COMMON_ROW_SELECTED("common/row_selected"),
    COMMON_RULE("common/rule"),
    COMMON_SEPARATOR_V("common/separator_v"),
    COMMON_SLIDER_TRACK("common/slider_track"),
    COMMON_SLOT("common/slot"),
    COMMON_SLOT_BADGE("common/slot_badge"),
    COMMON_SLOT_FLUID_SUB("common/slot_fluid_sub"),
    COMMON_SLOT_HOVER("common/slot_hover"),
    COMMON_SLOT_MATCH("common/slot_match"),
    COMMON_SLOT_SELECTED("common/slot_selected"),
    COMMON_SURFACE("common/surface"),
    COMMON_SWATCH_FILL("common/swatch_fill"),
    COMMON_SWATCH_FRAME("common/swatch_frame"),
    COMMON_WELL("common/well"),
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
    FREQUENCY_TOOLTIP_CHIP_FE("frequency/tooltip_chip_fe"),
    FREQUENCY_TOOLTIP_CHIP_ME("frequency/tooltip_chip_me"),
    FREQUENCY_TOOLTIP_CHIP_OFF("frequency/tooltip_chip_off"),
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
    MULTIBLOCK_BADGE("multiblock/badge"),
    MULTIBLOCK_BADGE_HOVER("multiblock/badge_hover"),
    MULTIBLOCK_CONTROLLER_MARK("multiblock/controller_mark"),
    MULTIBLOCK_EMPTY("multiblock/empty"),
    MULTIBLOCK_FRAME("multiblock/frame"),
    MULTIBLOCK_GRID("multiblock/grid"),
    MULTIBLOCK_HEADER("multiblock/header"),
    MULTIBLOCK_HIDDEN("multiblock/hidden"),
    MULTIBLOCK_HOVER("multiblock/hover"),
    MULTIBLOCK_ICON_MINUS("multiblock/icon_minus"),
    MULTIBLOCK_ICON_PAUSE("multiblock/icon_pause"),
    MULTIBLOCK_ICON_PLAN("multiblock/icon_plan"),
    MULTIBLOCK_ICON_PLAY("multiblock/icon_play"),
    MULTIBLOCK_ICON_PROJECTION("multiblock/icon_projection"),
    MULTIBLOCK_ICON_RESET_VIEW("multiblock/icon_reset_view"),
    MULTIBLOCK_ICON_SHELL("multiblock/icon_shell"),
    MULTIBLOCK_ICON_SHELL_HIDDEN("multiblock/icon_shell_hidden"),
    MULTIBLOCK_ICON_PLUS("multiblock/icon_plus"),
    MULTIBLOCK_LAYER("multiblock/layer"),
    MULTIBLOCK_PARTS("multiblock/parts"),
    MULTIBLOCK_RAIL("multiblock/rail"),
    MULTIBLOCK_ROW("multiblock/row"),
    MULTIBLOCK_SELECTED("multiblock/selected"),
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
    NETWORK_ROW_SELECTED("network/row_selected"),
    NETWORK_ROW_SELECTED_HOVER("network/row_selected_hover"),
    PHASE_TOOLTIP_CHIP("phase/tooltip_chip_phase"),
    TIANSHU_MAINTENANCE_FOOTER("tianshu/maintenance_footer"),
    TIANSHU_ROW_EVEN("tianshu/row_even"),
    TIANSHU_ROW_HOVER("tianshu/row_hover"),
    TIANSHU_ROW_ODD("tianshu/row_odd"),
    TIANSHU_TAB_ANVIL("tianshu/tab_anvil"),
    TIANSHU_TAB_CELL("tianshu/tab_cell_workbench"),
    TIANSHU_TAB_EXPERIENCE("tianshu/tab_experience");

    private final ResourceLocation id;

    GuiSprite(String path) {
        id = ResourceLocation.fromNamespaceAndPath(AE2LightningTech.MODID, path);
    }

    public void draw(GuiGraphics graphics, int x, int y, int width, int height) {
        graphics.blitSprite(id, x, y, width, height);
    }

    public void drawTinted(GuiGraphics graphics, int x, int y, int width, int height, int argb) {
        float a = ((argb >>> 24) & 0xFF) / 255.0F;
        float r = ((argb >>> 16) & 0xFF) / 255.0F;
        float g = ((argb >>> 8) & 0xFF) / 255.0F;
        float b = (argb & 0xFF) / 255.0F;
        RenderSystem.enableBlend();
        graphics.setColor(r, g, b, a);
        graphics.blitSprite(id, x, y, width, height);
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    public void overlay(GuiGraphics graphics, int x, int y, int width, int height) {
        Blitter.guiSprite(id).blending(true).dest(x, y, width, height).blit(graphics);
    }

    public void overlayTinted(GuiGraphics graphics, int x, int y, int width, int height, int rgb) {
        Blitter.guiSprite(id).blending(true).colorRgb(rgb).dest(x, y, width, height).blit(graphics);
    }

    public void overlayTintedArgb(GuiGraphics graphics, int x, int y, int width, int height, int argb) {
        Blitter.guiSprite(id).blending(true).colorArgb(argb).dest(x, y, width, height).blit(graphics);
    }

    public static void drawColorSwatch(GuiGraphics graphics, int x, int y, int size, int rgb) {
        COMMON_SWATCH_FRAME.draw(graphics, x, y, size, size);
        COMMON_SWATCH_FILL.overlayTinted(graphics, x + 1, y + 1, size - 2, size - 2, rgb);
    }
}
