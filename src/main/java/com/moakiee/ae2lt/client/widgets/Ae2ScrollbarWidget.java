package com.moakiee.ae2lt.client.widgets;

import java.util.function.IntConsumer;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import appeng.client.Point;
import appeng.client.gui.widgets.Scrollbar;

/** Bridges AE2's composite Scrollbar widget into standard container screens. */
public class Ae2ScrollbarWidget extends AbstractWidget {
    private final Scrollbar delegate;
    private final boolean drawTrack;
    private final IntConsumer onScroll;
    private int lastScroll;

    public Ae2ScrollbarWidget(
            int x,
            int y,
            int width,
            int trackHeight,
            Scrollbar.Style style,
            boolean drawTrack,
            IntConsumer onScroll) {
        super(x, y, width, trackHeight, Component.empty());
        this.delegate = new Scrollbar(style);
        this.drawTrack = drawTrack;
        this.onScroll = onScroll;
        this.delegate.setPosition(new Point(x, y));
        this.delegate.setHeight(trackHeight);
    }

    public static Ae2ScrollbarWidget small(
            int x,
            int y,
            int trackHeight,
            int totalItems,
            int visibleItems,
            int initialScroll,
            boolean drawTrack,
            IntConsumer onScroll) {
        var widget = new Ae2ScrollbarWidget(x, y, 7, trackHeight, Scrollbar.SMALL, drawTrack, onScroll);
        widget.setRange(0, Math.max(0, totalItems - visibleItems), 1);
        widget.setCurrentScroll(initialScroll);
        return widget;
    }

    public static Ae2ScrollbarWidget big(
            int x,
            int y,
            int trackHeight,
            int totalItems,
            int visibleItems,
            int initialScroll,
            IntConsumer onScroll) {
        var widget = new Ae2ScrollbarWidget(x, y, 12, trackHeight, Scrollbar.BIG, false, onScroll);
        widget.setRange(0, Math.max(0, totalItems - visibleItems), 1);
        widget.setCurrentScroll(initialScroll);
        return widget;
    }

    public void setRange(int min, int max, int pageSize) {
        delegate.setRange(min, Math.max(min, max), pageSize);
        lastScroll = delegate.getCurrentScroll();
    }

    public int getCurrentScroll() {
        return delegate.getCurrentScroll();
    }

    public void setCurrentScroll(int value) {
        delegate.setCurrentScroll(value);
        lastScroll = delegate.getCurrentScroll();
    }

    private void sync() {
        int current = delegate.getCurrentScroll();
        if (current != lastScroll) {
            lastScroll = current;
            onScroll.accept(current);
        }
    }

    public void tick() {
        delegate.tick();
        sync();
    }

    public boolean handleScroll(double delta) {
        boolean handled = delegate.onMouseWheel(new Point(getX(), getY()), delta);
        sync();
        return handled;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        if (drawTrack) {
            SmallScrollbarTrack.draw(graphics, delegate, 0, 0);
        }
        delegate.drawForegroundLayer(graphics, delegate.getBounds(), new Point(mouseX, mouseY));
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean handled) {
        double x = event.x(), y = event.y();
        if (!visible || !active || !isMouseOver(x, y)) {
            return false;
        }
        boolean result = delegate.onMouseDown(new Point((int) x, (int) y), event.button());
        sync();
        return result;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return delegate.onMouseUp(new Point((int) event.x(), (int) event.y()), event.button());
    }

    @Override
    protected void onDrag(MouseButtonEvent event, double dx, double dy) {
        drag(event.x(), event.y(), event.button());
    }

    public boolean drag(double x, double y, int button) {
        boolean handled = delegate.onMouseDrag(new Point((int) x, (int) y), button);
        sync();
        return handled;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput narration) {
    }
}
