package com.moakiee.ae2lt.client.machine;

import appeng.client.gui.me.items.CraftingTermScreen;
import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibTerminalScrollbar;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarHost;
import com.moakiee.ae2lt.menu.PigmeeSynthesisStationMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Pigmee Synthesis Station terminal hosting its LDLib scrollbar in one dedicated screen root. */
public final class PigmeeSynthesisStationScreen extends CraftingTermScreen<PigmeeSynthesisStationMenu>
        implements LdlibToolbarHost {
    private ModularUI ui;

    public PigmeeSynthesisStationScreen(
            PigmeeSynthesisStationMenu menu, Inventory inventory, Component title, ScreenStyle style) {
        super(menu, inventory, title, style);
    }

    @Override
    public void init() {
        releaseUi();
        super.init();
        var root = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        root.layout(layout -> layout.width(imageWidth).height(imageHeight));
        LdlibTerminalScrollbar.get(this).mount(root);
        ui = LdlibScreens.embed(this, root, this::addWidget);
    }

    @Override
    public void drawFG(GuiGraphics graphics, int offsetX, int offsetY, int mouseX, int mouseY) {
        super.drawFG(graphics, offsetX, offsetY, mouseX, mouseY);
        if (ui != null) {
            LdlibScreens.renderForeground(ui, graphics, leftPos, topPos, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return ui != null && ui.getWidget().mouseDragged(x, y, button, dx, dy)
                || super.mouseDragged(x, y, button, dx, dy);
    }

    private void releaseUi() {
        if (ui != null) {
            LdlibTerminalScrollbar.get(this).removeSelf();
            if (!ui.isRemoved()) ui.onRemoved();
            ui = null;
        }
    }

    @Override
    public void removed() {
        releaseUi();
        super.removed();
    }
}
