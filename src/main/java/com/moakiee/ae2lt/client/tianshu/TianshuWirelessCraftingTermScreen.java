package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.integration.ae2wtlib.client.WirelessUpgradesPanel;
import com.moakiee.ae2lt.menu.TianshuWirelessCraftingTermMenu;
import de.mari_023.ae2wtlib.api.terminal.IUniversalTerminalCapable;
import de.mari_023.ae2wtlib.api.terminal.WTMenuHost;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

public class TianshuWirelessCraftingTermScreen<M extends TianshuWirelessCraftingTermMenu>
        extends TianshuCraftingTermScreen<M> implements IUniversalTerminalCapable {
    private final WirelessUpgradesPanel upgradesPanel;

    public TianshuWirelessCraftingTermScreen(M menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
        if (menu.isWUT()) addToLeftToolbar(cycleTerminalButton());
        upgradesPanel = WirelessUpgradesPanel.attach(widgets, menu, getHost());
    }

    @Override
    protected void mountWorkAreaControls(UIElement root, Rect2i bounds) {
        upgradesPanel.mount(root, getStyle(), bounds, Math.max(2, getVisibleRows()));
        addWirelessControls(root, bounds);
    }

    protected void addWirelessControls(UIElement root, Rect2i bounds) {}

    @Override
    protected void updateWorkAreaControls() {
        upgradesPanel.updateBeforeRender();
    }

    @Override
    public java.util.List<Rect2i> getExclusionZones() {
        var zones = super.getExclusionZones();
        upgradesPanel.addExclusionZones(zones, new Rect2i(leftPos, topPos, imageWidth, imageHeight));
        return zones;
    }

    @Override
    protected void unmountWorkAreaControls() {
        upgradesPanel.onRemoved();
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        return super.keyPressed(key, scan, modifiers) || checkForTerminalKeys(key, scan);
    }

    @Override public WTMenuHost getHost() { return getMenu().getWirelessHost(); }
}
