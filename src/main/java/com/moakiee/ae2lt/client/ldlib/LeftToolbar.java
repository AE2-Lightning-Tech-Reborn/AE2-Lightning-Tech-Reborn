package com.moakiee.ae2lt.client.ldlib;

import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.texture.VanillaSpriteTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import dev.vfyjxf.taffy.style.TaffyPosition;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * The stacked button column to the left of an AE2 machine screen, with AE2's own layout rules
 * ({@code appeng.client.gui.widgets.VerticalButtonBar}): the first button's right edge sits 2px left of
 * the anchor, each visible button is 16px high with 6px between buttons, hidden buttons take no space,
 * and a sprite panel is drawn behind the visible stack.
 */
public final class LeftToolbar {
    private static final int MARGIN = 2;
    private static final int SPACING = 6;
    private static final int BUTTON_SIZE = 16;
    /** AE2 reads this anchor from {@code verticalToolbar} in its common screen style. */
    public static final int DEFAULT_ANCHOR_X = 3;
    public static final int DEFAULT_ANCHOR_Y = 1;

    /**
     * A rectangle with the accessor names of {@code Rect2i}. The toolbar is built on the server too, where
     * client-only classes such as {@code Rect2i} must not be loaded.
     */
    public record Bounds(int x, int y, int width, int height) {
        public int getX() {
            return x;
        }

        public int getY() {
            return y;
        }

        public int getWidth() {
            return width;
        }

        public int getHeight() {
            return height;
        }
    }

    private record Entry(UIElement element, BooleanSupplier visible) {
    }

    private final List<Entry> entries = new ArrayList<>();
    private int anchorX = DEFAULT_ANCHOR_X;
    private int anchorY = DEFAULT_ANCHOR_Y;
    private long laidOutMask = -1;
    private Bounds bounds = new Bounds(0, 0, 0, 0);

    public void setAnchor(int x, int y) {
        anchorX = x;
        anchorY = y;
        laidOutMask = -1;
    }

    /** Appends a 16px-wide button; buttons stack in the order they are added. */
    public <E extends UIElement> E add(E button, BooleanSupplier visible) {
        entries.add(new Entry(button, visible));
        laidOutMask = -1;
        return button;
    }

    public void clear() {
        entries.clear();
        laidOutMask = -1;
        bounds = new Bounds(0, 0, 0, 0);
    }

    /** Adds the panel and every button to {@code root}, panel first so it draws behind the buttons. */
    public void installInto(UIElement root) {
        installInto(root, true);
    }

    /**
     * As above; pass {@code false} when AE2 owns a mixed toolbar's panel, or on the server.
     * The untextured panel element stays in the tree in both cases, preserving server/client tree structure
     * without loading client-only texture classes during server construction.
     */
    public void installInto(UIElement root, boolean drawPanel) {
        var panelElement = new UIElement().setAllowHitTest(false);
        if (drawPanel) {
            panelElement.style(s -> s.background(panelTexture()));
        }
        panelElement.layout(l -> l.positionType(TaffyPosition.ABSOLUTE).left(0).top(0).width(1).height(1));
        root.addChild(panelElement);
        for (var entry : entries) {
            root.addChild(entry.element());
        }
        laidOutMask = -1;
    }

    /** The AE2 panel sprite behind the stack. Only called on the client: its lambda mentions GuiGraphics. */
    private IGuiTexture panelTexture() {
        return (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
            if (bounds.getWidth() == 0) {
                return;
            }
            var pose = graphics.pose();
            pose.pushPose();
            try {
                pose.translate(0, 0, 1);
                VanillaSpriteTexture.of("ae2:vertical_buttons_bg").draw(graphics, mouseX, mouseY,
                        x + bounds.getX() - 2, y + bounds.getY() - 1, bounds.getWidth() + 1,
                        bounds.getHeight() + 4, 0);
            } finally {
                pose.popPose();
            }
        };
    }

    /** Where each button sits and the rectangle the stack occupies; hidden buttons get {@code null} positions. */
    public record Layout(int[] x, int[] y, Bounds bounds) {
    }

    /** AE2's stacking rule, as a pure function so it can be checked against AE2's own numbers. */
    public static Layout layout(int anchorX, int anchorY, boolean[] visible) {
        int[] xs = new int[visible.length];
        int[] ys = new int[visible.length];
        int currentY = anchorY + MARGIN;
        int maxWidth = 0;
        for (int i = 0; i < visible.length; i++) {
            if (!visible[i]) {
                continue;
            }
            xs[i] = anchorX - MARGIN - BUTTON_SIZE;
            ys[i] = currentY;
            currentY += BUTTON_SIZE + SPACING;
            maxWidth = Math.max(BUTTON_SIZE, maxWidth);
        }
        var bounds = maxWidth == 0 ? new Bounds(0, 0, 0, 0)
                : new Bounds(anchorX - maxWidth - 2 * MARGIN, anchorY, maxWidth + 2 * MARGIN, currentY - anchorY);
        return new Layout(xs, ys, bounds);
    }

    /** Re-stacks the buttons when their visibility changed; call once per frame before rendering. */
    public void update() {
        long mask = 0;
        boolean[] visible = new boolean[entries.size()];
        for (int i = 0; i < entries.size(); i++) {
            visible[i] = entries.get(i).visible().getAsBoolean();
            if (visible[i]) {
                mask |= 1L << i;
            }
        }
        if (mask == laidOutMask) {
            return;
        }
        laidOutMask = mask;
        var layout = layout(anchorX, anchorY, visible);
        for (int i = 0; i < entries.size(); i++) {
            var element = entries.get(i).element();
            element.setVisible(visible[i]);
            if (visible[i]) {
                int x = layout.x()[i];
                int y = layout.y()[i];
                element.layout(l -> l.left(x).top(y));
            }
        }
        bounds = layout.bounds();
    }

    /** The occupied rectangle in GUI-local coordinates, for JEI/EMI exclusion zones; empty when no button shows. */
    public Bounds bounds() {
        return bounds;
    }
}
