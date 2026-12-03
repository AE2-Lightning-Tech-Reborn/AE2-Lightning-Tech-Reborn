package com.moakiee.ae2lt.integration.ae2wtlib;

import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessPage;
import com.moakiee.ae2lt.integration.ae2wtlib.TianshuEnhancedWirelessCraftingMenu.WirelessSettings;
import de.mari_023.ae2wtlib.terminal.WTMenuHost;

/** Local UI adapter only; Core consumes the ordinary AE2 menu/host API. */
public interface TianshuWirelessTools {
    WTMenuHost getWirelessHost();
    TianshuMagnetMenu getMagnetMenu();
    boolean hasMagnetCard();
    WirelessPage getWirelessPage();
    void setWirelessPage(WirelessPage page);
    void setWirelessSettings(WirelessSettings settings);
}
