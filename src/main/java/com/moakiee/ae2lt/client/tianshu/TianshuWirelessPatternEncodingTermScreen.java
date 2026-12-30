package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import net.minecraft.client.renderer.Rect2i;
import com.moakiee.ae2lt.integration.ae2wtlib.client.WirelessUpgradesPanel;
import de.mari_023.ae2wtlib.api.terminal.IUniversalTerminalCapable;
import de.mari_023.ae2wtlib.api.terminal.WTMenuHost;
import com.moakiee.ae2lt.menu.TianshuWirelessPatternEncodingTermMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Tianshu screen variant with wireless-terminal selector and upgrade panel support. */
public final class TianshuWirelessPatternEncodingTermScreen
        extends TianshuPatternEncodingTermScreen<TianshuWirelessPatternEncodingTermMenu>
        implements IUniversalTerminalCapable {
    private final WirelessUpgradesPanel upgradesPanel;

    public TianshuWirelessPatternEncodingTermScreen(
            TianshuWirelessPatternEncodingTermMenu menu,
            Inventory inventory,
            Component title,
            ScreenStyle style) {
        super(menu, inventory, title, style);
        if (menu.isWUT()) {
            addToLeftToolbar(cycleTerminalButton());
        }
        upgradesPanel = WirelessUpgradesPanel.attach(widgets, menu, getHost());
    }

    @Override
    protected void mountEncodingControls(UIElement root,
            Rect2i bounds) {
        upgradesPanel.mount(root, getStyle(), bounds, Math.max(2, getVisibleRows()));
    }

    @Override
    protected void updateEncodingControls() {
        upgradesPanel.updateBeforeRender();
    }

    @Override
    public java.util.List<Rect2i> getExclusionZones() {
        var zones = super.getExclusionZones();
        upgradesPanel.addExclusionZones(zones, new Rect2i(leftPos, topPos, imageWidth, imageHeight));
        return zones;
    }

    @Override
    protected void unmountEncodingControls() {
        upgradesPanel.onRemoved();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        boolean handled = super.keyPressed(keyCode, scanCode, modifiers);
        return handled || checkForTerminalKeys(keyCode, scanCode);
    }

    @Override
    public WTMenuHost getHost() {
        return (WTMenuHost) getMenu().getHost();
    }

}
