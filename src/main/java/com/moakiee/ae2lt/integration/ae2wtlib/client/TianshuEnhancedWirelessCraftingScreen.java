package com.moakiee.ae2lt.integration.ae2wtlib.client;

import java.util.HashMap;
import java.util.Map;

import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.texture.SpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.tianshu.TianshuWirelessCraftingTermScreen;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu;
import de.mari_023.ae2wtlib.api.TextConstants;
import de.mari_023.ae2wtlib.api.gui.AE2wtlibSlotSemantics;
import de.mari_023.ae2wtlib.api.gui.Icon;
import de.mari_023.ae2wtlib.wct.ArmorSlot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;

/** Uses WCT's original crafting layout; optional classes load only with the full WT implementation. */
public final class TianshuEnhancedWirelessCraftingScreen extends TianshuWirelessCraftingTermScreen<TianshuWirelessCraftingTermMenu> {
    private static final int PLAYER_PREVIEW_WIDTH = 46;
    private static final int PLAYER_PREVIEW_HEIGHT = 70;
    private final Map<Icon, SpriteTexture> armorIcons = new HashMap<>();
    private final UIElement settingsButton;
    private final UIElement magnetButton;
    private final UIElement trashButton;
    private final UIElement playerPreview;

    public TianshuEnhancedWirelessCraftingScreen(TianshuWirelessCraftingTermMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        settingsButton = WirelessNativeControls.button(Icon.TERMINAL_SETTINGS, TextConstants.TERMINAL_SETTINGS,
                () -> switchToScreen(new TianshuWirelessToolsScreen(this, WirelessPage.SETTINGS)));
        magnetButton = WirelessNativeControls.button(Icon.MAGNET, TextConstants.MAGNET_FILTER,
                () -> switchToScreen(new TianshuMagnetScreen(this)));
        trashButton = WirelessNativeControls.button(Icon.TRASH, TextConstants.TRASH,
                () -> switchToScreen(new TianshuWirelessToolsScreen(this, WirelessPage.TRASH)));
        playerPreview = playerPreview(menu.getPlayer());
    }

    @Override
    protected void addWirelessControls(UIElement root, Rect2i bounds) {
        LdlibScreens.at(root, getStyle(), bounds, "wirelessTerminalSettingsButton", settingsButton,
                16, 16, LdlibScreens.StyleSize.POSITIVE);
        LdlibScreens.at(root, getStyle(), bounds, "magnetCardMenuButton", magnetButton,
                16, 16, LdlibScreens.StyleSize.POSITIVE);
        LdlibScreens.at(root, getStyle(), bounds, "trashButton", trashButton,
                16, 16, LdlibScreens.StyleSize.POSITIVE);
        LdlibScreens.at(root, getStyle(), bounds, "player", playerPreview,
                PLAYER_PREVIEW_WIDTH, PLAYER_PREVIEW_HEIGHT, LdlibScreens.StyleSize.POSITIVE);
        for (var slot : menu.slots) {
            if (slot instanceof ArmorSlot armor) root.addChild(armorHint(armor, bounds));
        }
    }

    @Override
    protected void unmountWorkAreaControls() {
        super.unmountWorkAreaControls();
        settingsButton.removeSelf();
        magnetButton.removeSelf();
        trashButton.removeSelf();
        playerPreview.removeSelf();
    }

    private static UIElement playerPreview(LivingEntity player) {
        return new UIElement().setAllowHitTest(false).style(style -> style.background(
                (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                        InventoryScreen.renderEntityInInventoryFollowsMouse(graphics, (int) x, (int) y,
                                (int) x + PLAYER_PREVIEW_WIDTH, (int) y + PLAYER_PREVIEW_HEIGHT,
                                30, 0.0625F, mouseX, mouseY, player)));
    }

    public TianshuEnhancedWirelessCraftingMenu features() { return (TianshuEnhancedWirelessCraftingMenu) menu; }

    @Override protected void updateBeforeRender() {
        super.updateBeforeRender();
        magnetButton.setVisible(features().hasMagnetCard());
        for (var semantic : TianshuEnhancedWirelessCraftingMenu.ARMOR_SLOTS) setSlotsHidden(semantic, false);
        setSlotsHidden(AE2wtlibSlotSemantics.PICKUP_CONFIG, true);
        setSlotsHidden(AE2wtlibSlotSemantics.INSERT_CONFIG, true);
        setSlotsHidden(AE2wtlibSlotSemantics.TRASH, true);
    }

    @Override protected Rect2i workAreaBounds() {
        return new Rect2i(89, imageHeight - 170, 99, 72);
    }

    private UIElement armorHint(ArmorSlot armor, Rect2i bounds) {
        var element = new UIElement().setAllowHitTest(false);
        element.style(style -> style.background((graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            if (!armor.hasItem() && armor.isSlotEnabled()) {
                var icon = armor.icon();
                var hint = armorIcons.computeIfAbsent(icon, WirelessNativeControls::sprite);
                int alpha = (int) (armor.getOpacityOfIcon() * 255);
                hint.setColor(alpha << 24 | 0xFFFFFF).draw(graphics, mouseX, mouseY,
                        x + armor.x, y + armor.y, icon.width(), icon.height(), ticks);
                graphics.flush();
            }
        }));
        return LdlibScreens.at(element, 0, 0, bounds.getWidth(), bounds.getHeight());
    }
}
