package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.me.common.MEStorageScreen;
import appeng.client.gui.widgets.IScrollSource;
import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEventDispatcher;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;

/** The terminal repository reads the native LDLib row value directly. */
public final class LdlibTerminalScrollbar extends LdlibIntegerRows implements IScrollSource {
    public LdlibTerminalScrollbar(Scrollbar.Style style) {
        super(style, 16, 0);
    }

    public interface Host {
        LdlibTerminalScrollbar ae2lt$getTerminalScrollbar();
    }

    public static LdlibTerminalScrollbar get(MEStorageScreen<?> screen) {
        return ((Host) screen).ae2lt$getTerminalScrollbar();
    }

    public void mount(UIElement root) {
        root.addChild(this);
        root.addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (canScroll()) onScrollWheel(event);
        });
    }

    @Override
    public void onScrollWheel(UIEvent event) {
        if (canScroll() && event.deltaY != 0) {
            setCurrentScroll((int) (getCurrentScroll() - Math.clamp(event.deltaY, -1, 1) * pageSize));
            event.stopPropagation();
        }
    }

    public UIElement scrollTarget(double x, double y) {
        var ui = getModularUI();
        ui.refreshHoveredElementAtScreen((float) x, (float) y);
        return ui.getLastHoveredElement();
    }

    /** A null target means AE2 has already handled Shift+wheel inventory actions. */
    public boolean mouseScrolled(UIElement target, double x, double y, double deltaX, double deltaY) {
        if (target == null && !canScroll()) return false;
        var event = UIEvent.create(UIEvents.MOUSE_WHEEL);
        event.x = (float) x;
        event.y = (float) y;
        event.deltaX = (float) deltaX;
        event.deltaY = (float) deltaY;
        event.target = target == null ? this : target;
        UIEventDispatcher.dispatchEvent(event);
        return event.hasHandler;
    }
}
