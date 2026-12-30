package com.moakiee.ae2lt.client.ldlib;

import appeng.client.gui.style.ScreenStyle;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Supplier;


import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.rendering.GUIContext;
import com.lowdragmc.lowdraglib2.gui.ui.data.FillDirection;
import com.lowdragmc.lowdraglib2.gui.ui.data.Horizontal;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollDisplay;
import com.lowdragmc.lowdraglib2.gui.ui.data.ScrollerMode;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.ProgressBar;
import com.lowdragmc.lowdraglib2.gui.ui.data.Vertical;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Scroller;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualItemHeightMode;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.HoverTooltips;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.ui.utils.UIElementProvider;
import com.lowdragmc.lowdraglib2.gui.util.DrawerHelper;


import dev.vfyjxf.taffy.style.TaffyPosition;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Small helpers for hosting LDLib2 UI trees inside existing (vanilla or AE2) screens.
 *
 * <p>The screens keep their menus, slots and packets; LDLib renders the chrome and
 * handles the custom widgets. All coordinates are GUI-local pixels.</p>
 */
public final class LdlibScreens {
    private LdlibScreens() {
    }

    /** Hook for {@code Screen#addRenderableWidget}, which is protected. */
    @FunctionalInterface
    public interface WidgetAdder {
        <W extends GuiEventListener & Renderable & NarratableEntry> W add(W widget);
    }

    /** Builds a ModularUI for {@code root}, binds it to {@code screen} and registers its widget. */
    public static ModularUI embed(Screen screen, UIElement root, WidgetAdder adder) {
        var modularUI = screenUI(screen, root);
        modularUI.setScreenAndInit(screen);
        adder.add(modularUI.getWidget());
        return modularUI;
    }

    /** Adds artwork owned by this tree, painted only in the container's pre-slot background pass. */
    public static UIElement background(UIElement root, IGuiTexture texture, int width, int height) {
        var element = new UIElement() {
            @Override public void drawBackgroundTexture(GUIContext context) {
                // renderBackground paints this texture before slots; the normal tree pass draws controls.
            }
        };
        element.setAllowHitTest(false);
        element.style(style -> style.background(texture));
        root.addChild(at(element, 0, 0, width, height));
        return element;
    }

    public static void renderBackground(UIElement element, GuiGraphics graphics, int x, int y,
            int width, int height, int mouseX, int mouseY, float ticks) {
        element.getStyle().backgroundTexture().draw(graphics, mouseX, mouseY, x, y, width, height, ticks);
    }

    /** Draws a screen-aligned tree from AE2's GUI-local foreground pass. */
    public static void renderForeground(ModularUI ui, GuiGraphics graphics, int left, int top, int mouseX, int mouseY) {
        var pose = graphics.pose();
        pose.pushPose();
        try {
            pose.translate(-left, -top, 0);
            ui.getWidget().render(graphics, mouseX, mouseY, 0);
        } finally {
            pose.popPose();
        }
    }

    private static ModularUI screenUI(Screen screen, UIElement root) {
        var ui = UI.of(root);
        if (screen instanceof AbstractContainerScreen<?> container) {
            // The native container owns its integer origin, including odd screen sizes.
            // LDLib's default centering rounds instead of using the native integer division.
            return new ModularUI(ui) {
                private ModularUIWidget alignedWidget;

                @Override
                public ModularUIWidget getWidget() {
                    if (alignedWidget == null) {
                        alignedWidget = new ModularUIWidget() {
                            @Override
                            public net.minecraft.client.gui.navigation.ScreenRectangle getRectangle() {
                                var rectangle = super.getRectangle();
                                return new net.minecraft.client.gui.navigation.ScreenRectangle(
                                        container.getGuiLeft(), container.getGuiTop(),
                                        rectangle.width(), rectangle.height());
                            }
                        };
                    }
                    return alignedWidget;
                }

                @Override
                public float getLeftPos() {
                    return container.getGuiLeft();
                }

                @Override
                public float getTopPos() {
                    return container.getGuiTop();
                }
            };
        }
        return ModularUI.of(ui);
    }

    /** Which styled dimensions replace a control's defaults. */
    public enum StyleSize {
        NON_ZERO, POSITIVE;

        private int resolve(int value, int fallback) {
            return (this == POSITIVE ? value > 0 : value != 0) ? value : fallback;
        }
    }

    public static <E extends UIElement> E at(UIElement root, ScreenStyle style, Rect2i bounds, String id, E element,
            int defaultWidth, int defaultHeight) {
        return at(root, style, bounds, id, element, defaultWidth, defaultHeight, StyleSize.NON_ZERO);
    }

    /** Positions and mounts a named control using its caller's existing dimension rule. */
    public static <E extends UIElement> E at(UIElement root, ScreenStyle style, Rect2i bounds, String id, E element,
            int defaultWidth, int defaultHeight, StyleSize size) {
        var widget = style.getWidget(id);
        var position = widget.resolve(bounds);
        element.setId(id);
        root.addChild(at(element, position.getX(), position.getY(),
                size.resolve(widget.getWidth(), defaultWidth), size.resolve(widget.getHeight(), defaultHeight)));
        return element;
    }

    public static <E extends UIElement> E at(E element, int x, int y, int width, int height) {
        element.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(x).top(y).width(width).height(height));
        return element;
    }

    /** Fixed-height rows for screens with a separate AE2-positioned scrollbar. */
    public static <T> VirtualScrollerView<T> virtualRows(int rowHeight, UIElementProvider<T> rowProvider) {
        var list = new VirtualScrollerView<T>() {
            private double visibleStart;
            private double visibleEnd;

            @Override
            public void refreshVisibleItems(float scrollOffset, float viewportHeight) {
                // Normalized float arithmetic must not shift an integer row by a subpixel.
                int alignedOffset = Math.round(scrollOffset);
                visibleStart = Math.max(0, alignedOffset);
                visibleEnd = visibleStart + Math.max(0, viewportHeight);
                super.refreshVisibleItems(alignedOffset, viewportHeight);
            }

            @Override
            protected UIElement createMountedRow(int index) {
                var row = super.createMountedRow(index);
                long rowTop = (long) index * rowHeight;
                // LDLib includes the row whose start equals the exclusive viewport end.
                // Keep its layout wrapper, but do not draw or hit-test that extra row.
                row.setVisible(rowTop < visibleEnd && rowTop + rowHeight > visibleStart);
                return row;
            }
        };
        // Let the owning screen advance the external scrollbar in whole rows or pages.
        removeBubbleListeners(list, UIEvents.MOUSE_WHEEL);
        list.virtualScrollerViewStyle(s -> s.itemHeightMode(VirtualItemHeightMode.FIXED)
                .estimatedItemHeight(rowHeight).overscanPixels(0));
        list.scrollerStyle(s -> s.mode(ScrollerMode.VERTICAL).verticalScrollDisplay(ScrollDisplay.NEVER));
        list.viewPort(view -> {
            removeBubbleListeners(view, UIEvents.MOUSE_WHEEL);
            view.layout(l -> l.paddingAll(0));
            view.style(s -> s.background(IGuiTexture.EMPTY));
        });
        return list.setItemUIProvider(rowProvider);
    }

    private static void removeBubbleListeners(UIElement element, String event) {
        for (var listener : java.util.List.copyOf(element.getBubbleListeners(event))) {
            element.removeEventListener(event, listener);
        }
    }

    public static void scrollVirtualRows(VirtualScrollerView<?> list, int row, int maxRow) {
        list.verticalScroller.setNormalizedValue(rowFraction(row, maxRow), true);
    }

    /** Aligns a visible LDLib thumb and its native wheel step with the current row window. */
    public static void syncRowThumb(Scroller scroller, int row, int maxRow) {
        scroller.getScrollerStyle().scrollDelta(maxRow <= 0 ? 0 : 1.0F / maxRow);
        scroller.setNormalizedValue(rowFraction(row, maxRow), false);
    }

    /** Keeps a legacy thumb's integer geometry after LDLib updates its percent layout. */
    public static void positionThumbPixels(Scroller scroller, int top, int height) {
        com.lowdragmc.lowdraglib2.gui.ui.Style.importantPipeline(scroller.scrollBar.getLayout(),
                layout -> layout.height(height).top(top));
    }

    private static float rowFraction(int row, int maxRow) {
        return maxRow <= 0 ? 0 : Math.clamp(row, 0, maxRow) / (float) maxRow;
    }

    public static Label pageIndicator(UIElement root, int width, int y, int color) {
        var label = addLabel(root, Component.empty(), color, 0, y, width);
        label.textStyle(style -> style.textAlignHorizontal(Horizontal.CENTER));
        return label;
    }

    public static Label addLabel(UIElement root, Component text, int color, int x, int y, int width) {
        var label = label(text, color);
        label.setAllowHitTest(false);
        root.addChild(at(label, x, y, width, 9));
        return label;
    }

    public static Label label(Component text, int argb) {
        var label = new Label() {
            @Override
            public String name() {
                return "label";
            }

            @Override
            public net.minecraft.client.gui.Font getFont() {
                return Minecraft.getInstance().font;
            }
        };
        label.setText(text);
        label.textStyle(t -> t.font(net.minecraft.network.chat.Style.DEFAULT_FONT).fontSize(9)
                .textColor(argb).textShadow(false).textWrap(TextWrap.HIDE)
                .textAlignVertical(Vertical.TOP));
        return label;
    }

    /** Uses the normal GUI item depth without adding count, durability or cooldown decorations. */
    public static UIElement unadornedItemIcon(ItemStack stack) {
        return unadornedItemIcon(() -> stack);
    }

    public static UIElement unadornedItemIcon(Supplier<ItemStack> stack) {
        return new UIElement().setAllowHitTest(false).style(style -> style.background(
                (graphics, mouseX, mouseY, x, y, width, height, ticks) ->
                        graphics.renderItem(stack.get(), (int) x, (int) y)));
    }

    /** Chooses between two textures every frame. */
    public static IGuiTexture either(BooleanSupplier condition, IGuiTexture whenTrue, IGuiTexture whenFalse) {
        return IGuiTexture.dynamic(() -> condition.getAsBoolean() ? whenTrue : whenFalse);
    }

    public static IGuiTexture solid(IntSupplier argb) {
        return (graphics, mouseX, mouseY, x, y, width, height, partialTicks) -> {
            int color = argb.getAsInt();
            if (color != 0) {
                int left = Math.round(x);
                int top = Math.round(y);
                graphics.fill(left, top, left + Math.round(width), top + Math.round(height), color);
            }
        };
    }

    /** Adds dynamic text tooltip lines; {@code null} or empty means no tooltip. */
    public static <E extends UIElement> E tooltip(E element, Supplier<List<Component>> lines) {
        element.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> {
            List<Component> value = lines.get();
            if (value != null && !value.isEmpty()) {
                event.hoverTooltips = tooltips(event).append(value.toArray(Component[]::new));
            }
        });
        return element;
    }

    /** Shows the full item tooltip of a stack while hovered. */
    public static <E extends UIElement> E itemTooltip(E element, Supplier<ItemStack> stack) {
        element.addEventListener(UIEvents.HOVER_TOOLTIPS, event -> {
            ItemStack value = stack.get();
            if (value != null && !value.isEmpty()) {
                event.hoverTooltips = itemTooltip(value, tooltips(event));
            }
        });
        return element;
    }

    public static HoverTooltips itemTooltip(ItemStack stack, HoverTooltips existing) {
        return existing.append(DrawerHelper.getItemToolTip(stack).toArray(Component[]::new))
                .tooltipComponent(stack.getTooltipImage().orElse(existing.tooltipComponent()))
                .stack(stack);
    }

    private static HoverTooltips tooltips(UIEvent event) {
        return event.hoverTooltips == null ? HoverTooltips.empty() : event.hoverTooltips;
    }

    /** Left-click handler that consumes the event. */
    public static <E extends UIElement> E onLeftClick(E element, Runnable action) {
        element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
            if (event.button == 0) {
                event.stopPropagation();
                action.run();
            }
        });
        return element;
    }

    /**
     * A bare vertical scroller drawn only as a textured thumb, as used by vanilla-style
     * GUIs whose track is part of the background texture.
     */
    public static Scroller.Vertical thumbScroller(IGuiTexture thumb, IGuiTexture thumbHover, int thumbHeight,
            int trackHeight) {
        var scroller = new Scroller.Vertical();
        scroller.headButton(button -> button.setDisplay(false));
        scroller.tailButton(button -> button.setDisplay(false));
        scroller.scrollContainer(container -> container.style(s -> s.background(IGuiTexture.EMPTY)));
        scroller.scrollBar(bar -> bar.buttonStyle(s -> s.baseTexture(thumb).hoverTexture(thumbHover)
                .pressedTexture(thumbHover)));
        scroller.scrollerStyle(s -> s.scrollBarSize(thumbHeight * 100.0F / trackHeight));
        scroller.style(s -> s.background(IGuiTexture.EMPTY));
        scroller.setRange(0.0F, 1.0F);
        return scroller;
    }

    /** Uses LDLib's fill layout and samples a pixel-aligned sprite at each step. */
    public static ProgressBar spriteProgress(FillDirection direction, IGuiTexture[] slices) {
        var progress = pixelProgress(direction, slices.length - 1);
        progress.bar(bar -> bar.style(style -> style.background(
                IGuiTexture.dynamic(() -> {
                    int pixels = progress.getValue().intValue();
                    return pixels == 0 ? IGuiTexture.EMPTY : slices[pixels];
                }))));
        return progress;
    }

    public static ProgressBar pixelProgress(FillDirection direction, int length) {
        var progress = new ProgressBar() {
            @Override
            protected void updateProgressBarStyle(float normalizedValue) {
                super.updateProgressBarStyle(normalizedValue);
                int pixels = getValue().intValue();
                com.lowdragmc.lowdraglib2.gui.ui.Style.importantPipeline(bar.getLayout(), layout -> {
                    switch (getProgressBarStyle().fillDirection()) {
                        case LEFT_TO_RIGHT, RIGHT_TO_LEFT -> layout.width(pixels).heightPercent(100);
                        case UP_TO_DOWN, DOWN_TO_UP -> layout.height(pixels).widthPercent(100);
                    }
                });
            }
        }.setRange(0, length);
        progress.progressBarStyle(style -> style.fillDirection(direction).interpolate(false));
        progress.setAllowHitTest(false);
        progress.label(label -> label.setDisplay(false));
        progress.barContainer(container -> {
            container.layout(layout -> layout.paddingAll(0));
            container.style(style -> style.background(IGuiTexture.EMPTY));
        });
        return progress;
    }
}
