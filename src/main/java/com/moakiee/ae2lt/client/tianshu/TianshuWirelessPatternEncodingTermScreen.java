package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.ScreenStyle;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import com.moakiee.ae2lt.integration.ae2wtlib.client.TianshuMagnetScreen;
import com.moakiee.ae2lt.integration.ae2wtlib.client.TianshuWirelessToolsScreen;
import de.mari_023.ae2wtlib.TextConstants;
import de.mari_023.ae2wtlib.terminal.Icon;
import de.mari_023.ae2wtlib.terminal.IconButton;
import appeng.client.gui.widgets.BackgroundPanel;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import de.mari_023.ae2wtlib.wut.CycleTerminalButton;
import de.mari_023.ae2wtlib.wut.IUniversalTerminalCapable;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Wireless variant of the Tianshu pattern-encoding terminal screen. */
public final class TianshuWirelessPatternEncodingTermScreen
        extends TianshuPatternEncodingTermScreen<TianshuWirelessPatternEncodingTermMenu>
        implements IUniversalTerminalCapable {
    public TianshuWirelessPatternEncodingTermScreen(
            TianshuWirelessPatternEncodingTermMenu menu,
            Inventory inventory,
            Component title,
            ScreenStyle style) {
        super(menu, inventory, title, style);
        if (menu.isWUT()) {
            addToLeftToolbar(new CycleTerminalButton(ignored -> cycleTerminal()));
        }
        var settingsButton = new IconButton(
                button -> switchToScreen(new TianshuWirelessToolsScreen<>(this, WirelessPage.SETTINGS)),
                new Icon(0, 13 * 16, 16, 16, Icon.AE2_TEXTURE));
        settingsButton.setMessage(TextConstants.TERMINAL_SETTINGS);
        addToLeftToolbar(settingsButton);
        var magnetButton = new IconButton(button -> {
            if (menu.hasMagnetCard()) switchToScreen(new TianshuMagnetScreen(this));
        }, Icon.MAGNET);
        magnetButton.setMessage(TextConstants.MAGNET_FILTER);
        addToLeftToolbar(magnetButton);
        widgets.add("singularityBackground",
                new BackgroundPanel(style.getImage("singularityBackground")));
    }
}
