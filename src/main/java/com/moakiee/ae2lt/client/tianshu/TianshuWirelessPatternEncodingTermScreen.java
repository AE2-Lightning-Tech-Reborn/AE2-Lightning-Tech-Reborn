package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.BackgroundPanel;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import de.mari_023.ae2wtlib.wut.CycleTerminalButton;
import de.mari_023.ae2wtlib.wut.IUniversalTerminalCapable;
import de.mari_023.ae2wtlib.TextConstants;
import de.mari_023.ae2wtlib.terminal.Icon;
import de.mari_023.ae2wtlib.terminal.IconButton;
import de.mari_023.ae2wtlib.wct.magnet_card.MagnetMode;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Wireless variant of the Tianshu pattern-encoding terminal screen. */
public final class TianshuWirelessPatternEncodingTermScreen
        extends TianshuPatternEncodingTermScreen<TianshuWirelessPatternEncodingTermMenu>
        implements IUniversalTerminalCapable {
    private final IconButton magnetConfig;
    public TianshuWirelessPatternEncodingTermScreen(
            TianshuWirelessPatternEncodingTermMenu menu,
            Inventory inventory,
            Component title,
            ScreenStyle style) {
        super(menu, inventory, title, style);
        if (menu.isWUT()) {
            addToLeftToolbar(new CycleTerminalButton(ignored -> cycleTerminal()));
        }
        var settings = new IconButton(ignored -> switchToScreen(new TianshuWirelessSettingsScreen(this)), Icon.MAGNET);
        settings.setMessage(TextConstants.TERMINAL_SETTINGS);
        addToLeftToolbar(settings);
        magnetConfig = new IconButton(ignored -> menu.openMagnetConfig(), Icon.MAGNET_FILTER);
        magnetConfig.setMessage(TextConstants.MAGNET_FILTER);
        addToLeftToolbar(magnetConfig);
        widgets.add("singularityBackground",
                new BackgroundPanel(style.getImage("singularityBackground")));
    }

    @Override
    protected void updateBeforeRender() {
        super.updateBeforeRender();
        var mode = menu.getMagnetMode();
        magnetConfig.setVisibility(mode != MagnetMode.INVALID && mode != MagnetMode.NO_CARD);
    }
}
