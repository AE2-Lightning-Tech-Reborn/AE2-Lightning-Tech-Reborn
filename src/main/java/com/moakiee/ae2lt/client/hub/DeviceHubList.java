package com.moakiee.ae2lt.client.hub;

import java.util.List;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualItemHeightMode;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.utils.UIElementProvider;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import net.minecraft.client.renderer.Rect2i;

/** Hub row geometry around one native virtual-list scroller, which owns the scroll position. */
public final class DeviceHubList<T> extends VirtualScrollerView<T> {
    private final int rowHeight;
    private final int visibleRows;
    private final int trackHeight;
    private final int thumbHeight;

    public DeviceHubList(int rowHeight, int visibleRows, Rect2i viewport, Rect2i track, int thumbHeight,
                  IGuiTexture thumb, IGuiTexture hover, UIElementProvider<T> provider) {
        this.rowHeight = rowHeight;
        this.visibleRows = visibleRows;
        this.trackHeight = track.getHeight();
        this.thumbHeight = thumbHeight;
        style(style -> style.overflowVisible(true));
        virtualScrollerViewStyle(style -> style.itemHeightMode(VirtualItemHeightMode.FIXED)
                .estimatedItemHeight(rowHeight).overscanPixels(0));
        scrollerStyle(style -> style.mode(ScrollerMode.VERTICAL).verticalScrollDisplay(ScrollDisplay.AUTO)
                .adaptiveWidth(false).adaptiveHeight(false));
        verticalContainer.layout(layout -> layout.widthPercent(100).heightPercent(100));
        verticalContainer.style(style -> style.overflowVisible(true));
        LdlibScreens.at(viewPort, viewport.getX(), viewport.getY(), viewport.getWidth(), viewport.getHeight());
        viewPort.layout(layout -> layout.paddingAll(0));
        viewPort.style(style -> style.background(IGuiTexture.EMPTY).overflowVisible(true));
        viewContainer.style(style -> style.overflowVisible(true));
        LdlibScreens.at(verticalScroller, track.getX(), track.getY(), track.getWidth(), track.getHeight());
        verticalScroller.headButton(button -> button.setDisplay(false));
        verticalScroller.tailButton(button -> button.setDisplay(false));
        verticalScroller.style(style -> style.background(IGuiTexture.EMPTY));
        verticalScroller.scrollContainer(container -> container.style(style -> style.background(IGuiTexture.EMPTY)));
        verticalScroller.scrollBar(bar -> bar.buttonStyle(style -> style.baseTexture(thumb)
                .hoverTexture(hover).pressedTexture(hover)));
        addEventListener(UIEvents.MOUSE_WHEEL, this::onScrollWheel, true);
        setItemUIProvider(provider);
    }

    public int rowAtTop() {
        return Math.round(verticalScroller.getNormalizedValue() * maxRow());
    }

    private int maxRow() {
        return Math.max(0, getItemCount() - visibleRows);
    }

    @Override
    public DeviceHubList<T> setItems(List<T> items) {
        int row = rowAtTop();
        super.setItems(items);
        setRow(row);
        return this;
    }

    @Override
    public void scrollToTop() {
        setRow(0);
    }

    private void setRow(int row) {
        int max = maxRow();
        verticalScroller.setNormalizedValue(max == 0 ? 0 : Math.clamp(row, 0, max) / (float) max, false);
        onVerticalScroll(verticalScroller.getNormalizedValue());
    }

    @Override
    protected void onScrollWheel(UIEvent event) {
        if (event.deltaY != 0 && getItemCount() > 0) {
            setRow(rowAtTop() - (int) Math.signum(event.deltaY));
            event.stopPropagation();
        }
    }

    @Override
    protected void onVerticalScroll(float value) {
        int max = maxRow();
        float aligned = max == 0 ? 0 : Math.round(value * max) / (float) max;
        verticalScroller.setNormalizedValue(aligned, false);
        super.onVerticalScroll(aligned);
        alignThumb();
    }

    private void alignThumb() {
        // Preserve the atlas thumb's fixed size and integer track positions, not a second scroll state.
        LdlibScreens.positionThumbPixels(verticalScroller,
                (trackHeight - thumbHeight) * rowAtTop() / Math.max(1, maxRow()), thumbHeight);
    }

    @Override
    public void refreshVisibleItems(float offset, float viewportHeight) {
        super.refreshVisibleItems(Math.round(offset / rowHeight) * rowHeight, viewportHeight);
    }

    @Override
    protected UIElement createMountedRow(int index) {
        var row = super.createMountedRow(index);
        // LDLib includes the row exactly at the viewport end; keep only the old visible row window.
        row.setVisible(index >= rowAtTop() && index < rowAtTop() + visibleRows);
        return row;
    }
}
