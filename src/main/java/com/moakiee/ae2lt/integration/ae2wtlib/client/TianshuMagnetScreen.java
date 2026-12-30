package com.moakiee.ae2lt.integration.ae2wtlib.client;

import appeng.api.config.IncludeExclude;
import appeng.client.gui.style.StyleManager;
import appeng.menu.SlotSemantics;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibAeScreen;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import de.mari_023.ae2wtlib.api.TextConstants;
import de.mari_023.ae2wtlib.api.gui.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.api.gui.Icon;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;

/** WT magnet filters hosted in the current wireless terminal session. */
public final class TianshuMagnetScreen extends LdlibAeScreen<MagnetMenu> {
    private final TianshuEnhancedWirelessCraftingScreen parent;
    private final TianshuEnhancedWirelessCraftingMenu features;
    private final LdlibStyleSprite background;

    TianshuMagnetScreen(TianshuEnhancedWirelessCraftingScreen parent) {
        super(parent.features().getMagnetMenu().asClientView(), parent.getMenu().getPlayerInventory(),
                parent.getTitle(), StyleManager.loadStyleDoc("/screens/wtlib/magnet.json"));
        this.parent = parent;
        features = parent.features();
        features.setWirelessPage(WirelessPage.MAGNET);
        background = LdlibStyleSprite.from(getStyle().getBackground());
    }

    @Override
    protected void init() {
        releaseMountedUi();
        super.init();
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.style(style -> style.background(background.full()));
        var bounds = new Rect2i(0, 0, imageWidth, imageHeight);
        var back = LdlibToolbarButton.tab(0, 0, appeng.client.gui.Icon.BACK, this::returnToTerminal,
                menu.getHost().getMainMenuIcon().getHoverName());
        LdlibScreens.at(root, getStyle(), bounds, "back", back, 20, 20, LdlibScreens.StyleSize.POSITIVE);
        var host = menu.getMagnetHost();
        if (host != null) {
            LdlibScreens.at(root, getStyle(), bounds, "pickup_mode",
                    WirelessNativeControls.button(() -> modeIcon(host.getPickupMode()),
                            () -> TextConstants.getPickupMode(host.getPickupMode()), menu::togglePickupMode),
                    16, 16, LdlibScreens.StyleSize.POSITIVE);
            LdlibScreens.at(root, getStyle(), bounds, "insert_mode",
                    WirelessNativeControls.button(() -> modeIcon(host.getInsertMode()),
                            () -> TextConstants.getInsertMode(host.getInsertMode()), menu::toggleInsertMode),
                    16, 16, LdlibScreens.StyleSize.POSITIVE);
            LdlibScreens.at(root, getStyle(), bounds, "copy_up",
                    WirelessNativeControls.button(Icon.UP, TextConstants.COPY_PICKUP, menu::copyUp),
                    16, 16, LdlibScreens.StyleSize.POSITIVE);
            LdlibScreens.at(root, getStyle(), bounds, "copy_down",
                    WirelessNativeControls.button(Icon.DOWN, TextConstants.COPY_INSERT, menu::copyDown),
                    16, 16, LdlibScreens.StyleSize.POSITIVE);
            LdlibScreens.at(root, getStyle(), bounds, "switch",
                    WirelessNativeControls.button(Icon.SWITCH, TextConstants.SWITCH, menu::switchInsertPickup),
                    16, 16, LdlibScreens.StyleSize.POSITIVE);
        }
        mountWidgetUi(root).setDrawTooltips(false);
    }

    private static Icon modeIcon(IncludeExclude mode) {
        return mode == IncludeExclude.WHITELIST ? Icon.YES : Icon.NO;
    }

    private void returnToTerminal() {
        features.setWirelessPage(WirelessPage.MAIN);
        releaseMountedUi();
        switchToScreen(parent);
    }

    @Override public void onClose() { returnToTerminal(); }
    @Override protected boolean shouldAddToolbar() { return false; }

    @Override
    public void drawBG(GuiGraphics graphics, int x, int y, int mouseX, int mouseY, float ticks) {
        var ui = mountedUi();
        if (ui != null) ui.getWidget().render(graphics, mouseX, mouseY, ticks);
    }

    @Override
    public boolean mouseClicked(double x, double y, int button) {
        var ui = mountedUi();
        if (ui != null) ui.refreshHoveredElement((float) x, (float) y);
        return super.mouseClicked(x, y, button);
    }

    @Override
    protected void renderTooltip(GuiGraphics graphics, int x, int y) {
        var ui = mountedUi();
        var tooltip = ui == null ? null : ui.getTooltipTexts();
        if (tooltip != null && !tooltip.isEmpty()
                && (hoveredSlot == null || !hoveredSlot.hasItem()) && menu.getCarried().isEmpty()) {
            graphics.renderComponentTooltip(font, tooltip, x, y);
        } else {
            super.renderTooltip(graphics, x, y);
        }
    }

    @Override protected void updateBeforeRender() {
        super.updateBeforeRender();
        if (features.wirelessPage != WirelessPage.MAGNET) {
            releaseMountedUi();
            switchToScreen(parent);
            return;
        }
        for (var slot : menu.slots) {
            var semantic = menu.getSlotSemantic(slot);
            if (semantic != null) setSlotsHidden(semantic,
                    semantic != SlotSemantics.PLAYER_INVENTORY && semantic != SlotSemantics.PLAYER_HOTBAR
                            && semantic != AE2wtlibSlotSemantics.PICKUP_CONFIG && semantic != AE2wtlibSlotSemantics.INSERT_CONFIG);
        }
    }
}
