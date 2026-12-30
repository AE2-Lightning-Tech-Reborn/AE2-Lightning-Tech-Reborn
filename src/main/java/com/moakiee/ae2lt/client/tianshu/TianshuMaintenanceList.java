package com.moakiee.ae2lt.client.tianshu;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.BooleanSupplier;
import java.util.function.Function;

import org.lwjgl.glfw.GLFW;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;

import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** A virtual maintenance table hosted inside an AE2 screen. */
final class TianshuMaintenanceList<T> extends UIElement {
    private static final IGuiTexture EVEN_ROW = LdlibScreens.solid(() -> 0x1EFFFFFF);
    private static final IGuiTexture ODD_ROW = LdlibScreens.solid(() -> 0x12000000);
    private static final IGuiTexture HOVER_ROW = LdlibScreens.solid(() -> 0x553B719F);

    private final VirtualScrollerView<T> list;
    private final LdlibIntegerRows scrollbar;
    private final Rect2i bounds;
    private final int rowHeight;
    private final Consumer<T> openRow;
    private final Function<T, List<Component>> rowTooltips;
    private final int visibleRows;
    private List<T> entries;

    TianshuMaintenanceList(Rect2i bounds, int rowHeight, Rect2i scrollbarBounds,
            Function<T, Row> createRow, Consumer<T> openRow, Function<T, List<Component>> tooltips,
            BooleanSupplier handlingRightClick) {
        scrollbar = new LdlibIntegerRows(scrollbarBounds.getHeight(), 1);
        scrollbar.setGeometry(scrollbarBounds.getX() - bounds.getX(),
                scrollbarBounds.getY() - bounds.getY(), scrollbarBounds.getHeight());
        scrollbar.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (handlingRightClick.getAsBoolean()) event.stopPropagation();
        }, true);
        setAllowHitTest(false).setOverflowVisible(true);
        this.bounds = bounds;
        this.rowHeight = rowHeight;
        this.openRow = openRow;
        this.rowTooltips = tooltips;
        visibleRows = bounds.getHeight() / rowHeight;
        list = LdlibScreens.virtualRows(rowHeight, entry -> {
            var row = createRow.apply(entry);
            int index = entries.indexOf(entry);
            row.stripe.style(style -> style.background(LdlibScreens.either(row.stripe::isHover, HOVER_ROW,
                    LdlibScreens.either(() -> ((index - scrollbar.getCurrentScroll()) & 1) == 0,
                            EVEN_ROW, ODD_ROW))));
            return row;
        });
        LdlibScreens.at(this, bounds.getX(), bounds.getY(),
                bounds.getWidth(), bounds.getHeight());
        addChild(LdlibScreens.at(list, 0, 0, bounds.getWidth(), bounds.getHeight()));
        addChild(scrollbar);
        addEventListener(UIEvents.MOUSE_DOWN, event -> {
            double x = bounds.getX() + event.x - getPositionX();
            double y = bounds.getY() + event.y - getPositionY();
            if (!handlingRightClick.getAsBoolean() && mouseClicked(x, y, event.button)) {
                event.stopPropagation();
            }
        }, true);
        addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            scrollbar.scrollRows(event, 1);
        }, true);
        scrollbar.setOnScrollChanged(this::updateScroll);
        list.addEventListener(UIEvents.LAYOUT_CHANGED, event -> {
            if (event.target == list) updateScroll();
        });
    }

    void setEntries(List<T> values) {
        if (values.equals(entries)) {
            return;
        }
        entries = List.copyOf(values);
        list.setItems(entries);
        scrollbar.setRange(0, Math.max(0, entries.size() - visibleRows), Math.max(1, visibleRows - 1));
        updateScroll();
    }

    /** Rebind mutable rule drafts without replacing the scroller or its row value. */
    void refreshRows() {
        list.setItems(entries);
        updateScroll();
    }

    void scrollToStart() {
        scrollbar.setCurrentScroll(0);
    }

    boolean isEmpty() {
        return list.getItemCount() == 0;
    }

    List<Component> tooltipTextsAt(double x, double y) {
        int index = entryIndexAt(x, y);
        return index < 0 ? List.of() : rowTooltips.apply(entries.get(index));
    }

    private boolean mouseClicked(double x, double y, int button) {
        if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT && button != GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
            return false;
        }
        int index = entryIndexAt(x, y);
        if (index < 0) {
            return false;
        }
        openRow.accept(entries.get(index));
        return true;
    }

    private int entryIndexAt(double x, double y) {
        if (entries == null || !isWithinList(x, y)) {
            return -1;
        }
        // A wheel event can advance the first row before LDLib lays out the next virtual window.
        int index = scrollbar.getCurrentScroll() + (int) ((y - bounds.getY()) / rowHeight);
        return index < entries.size() ? index : -1;
    }

    private boolean isWithinList(double x, double y) {
        return x >= bounds.getX() && x < bounds.getX() + bounds.getWidth()
                && y >= bounds.getY() && y < bounds.getY() + bounds.getHeight();
    }

    private void updateScroll() {
        LdlibScreens.scrollVirtualRows(list, scrollbar.getCurrentScroll(), scrollbar.getMaximum());
    }

    static class Row extends UIElement {
        private final UIElement stripe = new UIElement();

        Row(int width, int height) {
            layout(l -> l.width(width).height(height));
            addChild(LdlibScreens.at(stripe, 0, 0, width, height - 1));
        }

        <E extends UIElement> E add(E element, int x, int y, int width, int height) {
            element.setAllowHitTest(false);
            addChild(LdlibScreens.at(element, x, y, width, height));
            return element;
        }

        Label label(int x, int y, int width, Horizontal alignment) {
            var label = LdlibScreens.label(Component.empty(), 0xFFFFFFFF);
            label.textStyle(style -> style.textWrap(TextWrap.NONE).textAlignHorizontal(alignment));
            return add(label, x, y, width, 9);
        }

        static void text(Label label, Component value, int color) {
            label.setText(value);
            label.getTextStyle().textColor(color);
        }

        void item(ItemStack stack, int x, int y) {
            add(LdlibScreens.unadornedItemIcon(stack), x, y, 16, 16);
        }
    }
}
