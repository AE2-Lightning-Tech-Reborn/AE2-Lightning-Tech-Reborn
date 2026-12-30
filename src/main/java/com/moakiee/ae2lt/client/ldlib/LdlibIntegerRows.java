package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.widgets.Scrollbar;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import org.jetbrains.annotations.Nullable;

/** Integer rows and fixed-pixel artwork; LDLib owns the value, range, drag and release. */
public class LdlibIntegerRows extends Scroller.Vertical {
    private final int thumbWidth;
    private final int thumbHeight;
    private final int wheelRows;
    private int trackHeight;
    protected int pageSize = 1;
    private Runnable changed = () -> {};

    public LdlibIntegerRows(int height) {
        this(height, 0);
    }

    /** A zero wheel step follows the current page size. */
    public LdlibIntegerRows(int height, int wheelRows) {
        this(Scrollbar.SMALL, height, wheelRows);
    }

    public LdlibIntegerRows(Scrollbar.Style thumb, int height, int wheelRows) {
        thumbWidth = thumb.handleWidth();
        thumbHeight = thumb.handleHeight();
        trackHeight = height;
        this.wheelRows = wheelRows;
        headButton(button -> button.setDisplay(false));
        tailButton(button -> button.setDisplay(false));
        layout(layout -> layout.gapRow(0));
        style(style -> style.background(IGuiTexture.EMPTY));
        scrollContainer(container -> container.style(style -> style.background(IGuiTexture.EMPTY)));
        var enabled = VanillaSpriteTexture.of(thumb.enabledSprite());
        var disabled = VanillaSpriteTexture.of(thumb.disabledSprite());
        var face = IGuiTexture.dynamic(() -> canScroll() ? enabled : disabled);
        scrollBar(button -> button.buttonStyle(style -> style.baseTexture(face).hoverTexture(face).pressedTexture(face)));
        setOnValueChanged(value -> changed.run());
        setRange(0, 0, 1);
    }

    @Override
    public LdlibIntegerRows setValue(@Nullable Float value, boolean notifyChange) {
        super.setValue(value == null ? 0f : (float) Math.round(value), notifyChange);
        return this;
    }

    public void setRange(int min, int max, int pageSize) {
        this.pageSize = pageSize;
        super.setRange(min, Math.max(min, max));
        updateScrollBarPosition();
    }

    public int getCurrentScroll() {
        return Math.round(getValue());
    }

    public int getMaximum() {
        return Math.round(maxValue);
    }

    public boolean canScroll() {
        return maxValue > minValue;
    }

    public void setCurrentScroll(int row) {
        setValue((float) row);
    }

    public void setOnScrollChanged(Runnable listener) {
        changed = listener;
    }

    public int thumbWidth() {
        return thumbWidth;
    }

    public void setGeometry(int x, int y, int height) {
        trackHeight = height;
        LdlibScreens.at(this, x, y, thumbWidth, height);
        updateScrollBarPosition();
    }

    @Override
    protected void updateScrollBarPosition() {
        if (scrollBar != null) {
            int range = Math.round(maxValue - minValue);
            int travel = Math.max(0, trackHeight - thumbHeight);
            int offset = range == 0 ? 0 : (getCurrentScroll() - Math.round(minValue)) * travel / range;
            LdlibScreens.positionThumbPixels(this, offset, thumbHeight);
        }
    }

    @Override
    protected void clickScrollContainer(UIEvent event) {
        if (event.button == 0) {
            int direction = getLocalMouse(event.x, event.y).y < scrollBar.getPositionY() ? -1 : 1;
            setCurrentScroll(getCurrentScroll() + direction * pageSize);
            event.stopPropagation();
        }
    }

    @Override
    public void onScrollWheel(UIEvent event) {
        scrollRows(event, wheelRows == 0 ? pageSize : wheelRows);
    }

    public void scrollRows(UIEvent event, int step) {
        if (event.deltaY != 0) {
            setCurrentScroll(getCurrentScroll() + (event.deltaY > 0 ? -step : step));
            event.stopPropagation();
        }
    }
}
