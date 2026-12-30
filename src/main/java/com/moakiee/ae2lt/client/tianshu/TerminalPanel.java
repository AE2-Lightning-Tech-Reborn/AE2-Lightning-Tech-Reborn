package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.style.Blitter;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AppEng;
import com.lowdragmc.lowdraglib2.gui.ui.ModularUI;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.lowdragmc.lowdraglib2.gui.util.UISoundUtils;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibForm;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibText;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/** LDLib-rooted modal overlay reusing AE2's palette, textures, buttons, checkboxes, scrollbars, and text fields. */
public abstract class TerminalPanel extends Screen {
    private static final Blitter AE2_STANDALONE_SLOT = Blitter.texture("guis/pattern_modes.png").src(6, 164, 18, 18);
    private static final Blitter AE2_BACKPACK_GRID = Blitter.texture("guis/crafting.png").src(7, 166, 162, 54);
    private static final Blitter AE2_HOTBAR_GRID = Blitter.texture("guis/crafting.png").src(7, 224, 162, 18);
    private static final ResourceLocation CHECKBOX_TEX = AppEng.makeId("textures/guis/checkbox.png");

    protected final AbstractContainerMenu owner;
    protected int x, y;
    protected final int panelWidth, panelHeight;
    protected final ScreenStyle ae2Style;
    protected final int ink;

    /** Calm dark-ink colors matching AE2's light #CBCCD4 / #ADB0C4 surfaces (no drop shadow). */
    protected static final int INK_MUTED = 0xff5a5e78;
    protected static final int INK_ACCENT = 0xff1e5c8a;
    protected static final int INK_GOOD = 0xff1c6b34;
    protected static final int INK_WARN = 0xff945800;
    protected static final int INK_BAD = 0xff9a2a2a;
    /** Compensated tint against COMMON_ACCENT_WHITE (#F2F2F2) to yield exact AE2 #ADB0C4. */
    private static final int TINT_AE2_INSET = 0xffb6b9ce;
    private static final int BORDER_INSET = 0xff696d88;

    private record WidgetTip(UIElement widget, Supplier<List<Component>> lines) {}

    private final List<PanelButton> panelButtons = new ArrayList<>();
    private final List<UIElement> panelControls = new ArrayList<>();
    private final List<WidgetTip> widgetTips = new ArrayList<>();
    private ItemStack headerIcon = ItemStack.EMPTY;
    protected UIElement panelRoot;
    protected ModularUI panelUi;

    protected TerminalPanel(AbstractContainerMenu owner, String title) {
        this(owner, title, 286, 212);
    }

    protected TerminalPanel(AbstractContainerMenu owner, String title, int panelWidth, int panelHeight) {
        super(text(title));
        this.owner = owner;
        this.panelWidth = panelWidth;
        this.panelHeight = panelHeight;
        this.ae2Style = AE2GuiPalette.common();
        this.ink = ae2Style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
    }

    protected void headerIcon(ItemStack icon) {
        this.headerIcon = icon == null ? ItemStack.EMPTY : icon;
    }

    public static Component text(String id, Object... args) {
        return Component.translatable("ae2lt.panel." + id, args);
    }

    public static Component tipTitle(Component title) {
        return title.copy().withStyle(ChatFormatting.WHITE);
    }

    public static Component tipInfo(Component line) {
        return line.copy().withStyle(ChatFormatting.AQUA);
    }

    public static Component tipGood(Component line) {
        return line.copy().withStyle(ChatFormatting.GREEN);
    }

    public static Component tipWarn(Component line) {
        return line.copy().withStyle(ChatFormatting.GOLD);
    }

    public static Component tipError(Component line) {
        return line.copy().withStyle(ChatFormatting.RED);
    }

    public static Component tipMuted(Component line) {
        return line.copy().withStyle(ChatFormatting.GRAY);
    }

    public static Component tipHint(Component line) {
        return line.copy().withStyle(ChatFormatting.GRAY);
    }

    protected int panelLeft() { return (width - panelWidth) / 2; }

    protected int titleMaxWidth(int titleX) { return panelWidth - titleX - 34; }

    List<UIElement> panelControls() {
        return panelControls;
    }

    List<PanelButton> panelButtons() {
        return panelButtons;
    }

    private void releasePanelUi() {
        if (panelUi != null && !panelUi.isRemoved()) {
            removeWidget(panelUi.getWidget());
            panelUi.onRemoved();
        }
        panelUi = null;
        panelRoot = null;
    }

    @Override
    protected void init() {
        releasePanelUi();
        panelButtons.clear();
        panelControls.clear();
        widgetTips.clear();
        x = panelLeft();
        y = (height - panelHeight) / 2;

        panelRoot = new UIElement().setAllowHitTest(false).setOverflowVisible(true);
        panelRoot.layout(l -> l.width(width).height(height));
        var bg = new UIElement().setAllowHitTest(false).style(s -> s.background(
                (graphics, mx, my, bx, by, bw, bh, partial) -> drawPanelBackground(graphics, (int) mx, (int) my, partial)));
        panelRoot.addChild(LdlibScreens.at(bg, 0, 0, width, height));
        panelUi = LdlibScreens.embed(this, panelRoot, this::addRenderableWidget);

        button(panelWidth - 26, 7, 18, 16, () -> Component.literal("×"), this::onClose);
    }

    protected PanelCheckbox checkbox(int left, int top, int w, Component label, boolean selected, Runnable onChange) {
        var box = new PanelCheckbox(x + left, y + top, w, 14, label, selected, onChange, ink);
        panelRoot.addChild(LdlibScreens.at(box, x + left, y + top, w, 14));
        panelControls.add(box);
        return box;
    }

    protected void widgetTip(UIElement widget, Supplier<List<Component>> tooltip) {
        widgetTips.add(new WidgetTip(widget, tooltip));
    }

    protected PanelButton button(int left, int top, int w, Supplier<Component> label, Runnable action) {
        return button(left, top, w, 16, label, action);
    }

    protected PanelButton button(int left, int top, int w, int h, Supplier<Component> label, Runnable action) {
        var btn = new PanelButton(x + left, y + top, w, h, label, action);
        panelRoot.addChild(LdlibScreens.at(btn, x + left, y + top, w, h));
        panelButtons.add(btn);
        panelControls.add(btn);
        return btn;
    }

    protected PanelButton tabButton(int left, int top, int w, Supplier<Component> label,
                                    BooleanSupplier selected, Runnable action) {
        return button(left, top, w, 16, label, action).tab(selected);
    }

    protected TextField field(int left, int top, int w, String value, int max) {
        int clamped = Math.min(126, Math.max(16, w));
        var box = new TextField().setAnyString();
        box.setTextValidator(s -> s.length() <= max);
        LdlibForm.styleField(box, 12, box::isActive);
        box.textFieldStyle(s -> s.textColor(ae2Style.getColor(PaletteColor.TEXTFIELD_TEXT).toARGB()));
        box.setText(value, false);
        box.setCursor(0);
        panelRoot.addChild(LdlibScreens.at(box, x + left, y + top, clamped, 12));
        panelControls.add(box);
        return box;
    }

    protected void setPlaceholder(TextField field, Component placeholder) {
        field.textFieldStyle(s -> s.placeholder(placeholder.copy().withColor(
                ae2Style.getColor(PaletteColor.TEXTFIELD_PLACEHOLDER).toARGB() & 0xFFFFFF)));
    }

    protected PanelScrollbar scrollbar(int left, int top, int height, int totalItems, int visibleItems,
            int initialScroll, IntConsumer onScroll) {
        var bar = new PanelScrollbar(x + left, y + top, height, onScroll);
        int max = Math.max(0, totalItems - visibleItems);
        bar.setRange(0, max, 1);
        bar.setCurrentScroll(Math.clamp(initialScroll, 0, max));
        bar.setVisible(max > 0);
        panelRoot.addChild(LdlibScreens.at(bar, x + left, y + top, Scrollbar.SMALL.handleWidth(), height));
        panelControls.add(bar);
        return bar;
    }

    protected void focusField(@Nullable TextField field) {
        if (panelUi == null) return;
        for (var control : panelControls) {
            if (control instanceof TextField tf && tf != field && tf.isFocused()) {
                tf.blur();
            }
        }
        if (field != null) {
            setFocused(panelUi.getWidget());
            field.focus();
        } else {
            setFocused(null);
        }
    }

    @Override
    public void clearFocus() {
        focusField(null);
    }

    protected @Nullable TextField focusedField() {
        for (var control : panelControls) {
            if (control instanceof TextField tf && tf.isVisible() && tf.isFocused()) {
                return tf;
            }
        }
        return null;
    }

    /** Recessed AE2 work-area container (#9A9FB4, matching crafting.png work area). */
    protected void panel(GuiGraphics g, int left, int top, int w, int h) {
        GuiSprite.COMMON_PANEL.draw(g, x + left, y + top, w, h);
    }

    /** Light AE2 inset card (exact #ADB0C4 interior with #696D88 border, matching AE2 slots). */
    protected static void drawAe2Inset(GuiGraphics g, int absX, int absY, int w, int h) {
        GuiSprite.COMMON_OUTLINE.overlayTintedArgb(g, absX, absY, w, h, BORDER_INSET);
        GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, Math.max(0, w - 2), Math.max(0, h - 2), TINT_AE2_INSET);
    }

    protected void inset(GuiGraphics g, int left, int top, int w, int h) {
        drawAe2Inset(g, x + left, y + top, w, h);
    }

    /** AE2 embossed horizontal groove (#8E93A6 / #F2F2F2) for light #CBCCD4 surfaces. */
    protected void rule(GuiGraphics g, int left, int top, int w) {
        GuiSprite.COMMON_RULE.draw(g, x + left, y + top, w, 2);
    }

    protected void divider(GuiGraphics g, int left, int top, int w) {
        GuiSprite.COMMON_RULE.draw(g, x + left, y + top, w, 2);
    }

    /** Draws AE2's authentic 18x18 standalone slot (#ADB0C4) with optional hover/selected highlight. */
    protected static void drawAe2Slot(GuiGraphics g, int absX, int absY, boolean hovered, boolean selected) {
        AE2_STANDALONE_SLOT.dest(absX, absY).blit(g);
        drawSlotOverlay(g, absX, absY, hovered, selected);
    }

    /** Draws AE2's authentic 9x3 backpack + 4px gap + 9x1 hotbar grid directly from AE2's texture. */
    protected static void drawAe2InventoryGrid(GuiGraphics g, int absX, int absY) {
        AE2_BACKPACK_GRID.dest(absX, absY).blit(g);
        AE2_HOTBAR_GRID.dest(absX, absY + 58).blit(g);
    }

    /** Subtle translucent vanilla/AE2 slot hover and crisp interior AE2 blue selection tint. */
    protected static void drawSlotOverlay(GuiGraphics g, int absX, int absY, boolean hovered, boolean selected) {
        if (selected) {
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, 16, 16, 0x5278C4FF);
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, 16, 1, 0x802E6EB0);
        }
        if (hovered) {
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, 16, 16, 0x55FFFFFF);
        }
    }

    protected void line(GuiGraphics graphics, int left, int top, Component label) {
        line(graphics, left, top, panelWidth - 9 - left, label, ink, false);
    }

    protected void line(GuiGraphics graphics, int left, int top, int maxWidth, Component label, int color, boolean shadow) {
        String text = label.getString();
        if (font.width(text) > maxWidth) {
            text = font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
        }
        LdlibText.drawString(graphics, font, text, x + left, y + top, color, shadow);
    }

    protected void centered(GuiGraphics graphics, int left, int top, int w, Component label, int color, boolean shadow) {
        String text = label.getString();
        if (font.width(text) > w) {
            text = font.plainSubstrByWidth(text, Math.max(0, w - font.width("…"))) + "…";
        }
        LdlibText.drawString(graphics, font, text, x + left + (w - font.width(text)) / 2, y + top, color, shadow);
    }

    protected boolean suppressButtonTooltips() {
        return false;
    }

    @Override
    public void tick() {
        if (minecraft.player == null || minecraft.player.containerMenu != owner) onClose();
    }

    @Override
    public void onClose() {
        minecraft.popGuiLayer();
    }

    @Override
    public void removed() {
        releasePanelUi();
        super.removed();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (panelUi != null && !panelUi.isRemoved()) {
            panelUi.refreshHoveredElementAtScreen((float) mx, (float) my);
        }
        boolean handled = super.mouseClicked(mx, my, button);
        if (panelUi != null && !panelUi.isRemoved()) {
            boolean hitField = false;
            for (var control : panelControls) {
                if (control instanceof TextField tf && tf.isVisible() && tf.isMouseOverElement((float) mx, (float) my)) {
                    hitField = true;
                    break;
                }
            }
            if (!hitField) {
                clearFocus();
            }
        }
        return handled;
    }

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        // Painted as the first layer inside the LDLib root tree.
    }

    protected void drawPanelBackground(GuiGraphics g, int mx, int my, float t) {
        GuiSprite.COMMON_DIMMER.draw(g, 0, 0, width, height);
        GuiSprite.COMMON_FRAME.draw(g, x, y, panelWidth, panelHeight);
        int titleX = 9;
        if (!headerIcon.isEmpty()) {
            g.renderItem(headerIcon, x + 8, y + 7);
            titleX = 27;
        }
        line(g, titleX, 11, titleMaxWidth(titleX), getTitle(), ink, false);
        rule(g, 8, 25, panelWidth - 16);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float t) {
        super.render(g, mx, my, t);
        if (!suppressButtonTooltips()) {
            renderButtonTooltips(g, mx, my);
        }
    }

    protected void renderButtonTooltips(GuiGraphics g, int mx, int my) {
        for (var btn : panelButtons) {
            if (!btn.isVisible() || !btn.isMouseOverElement(mx, my)) continue;
            var tips = btn.tooltipLines();
            if (!tips.isEmpty()) {
                g.renderComponentTooltip(font, tips, mx, my);
                return;
            }
        }
        for (var entry : widgetTips) {
            if (!entry.widget().isVisible() || !entry.widget().isMouseOverElement(mx, my)) continue;
            var tips = entry.lines().get();
            if (!tips.isEmpty()) {
                g.renderComponentTooltip(font, tips, mx, my);
                return;
            }
        }
    }

    /** LDLib checkbox using AE2's checkbox sprite sheet. */
    protected static final class PanelCheckbox extends UIElement {
        private final int posX, posY, boxWidth, boxHeight;
        private final Component label;
        private boolean selected;

        PanelCheckbox(int x, int y, int width, int height, Component label, boolean selected,
                Runnable onChange, int textColor) {
            this.posX = x;
            this.posY = y;
            this.boxWidth = width;
            this.boxHeight = height;
            this.label = label;
            this.selected = selected;
            style(s -> s.background((g, mx, my, bx, by, bw, bh, t) -> {
                int ix = Math.round(bx);
                int iy = Math.round(by);
                int iw = Math.round(bw);
                int ih = Math.round(bh);
                boolean active = isActive();
                int v = active ? (this.selected ? 12 : 0) : (this.selected ? 36 : 24);
                int u = active && isHover() ? 12 : 0;
                g.blit(CHECKBOX_TEX, ix, iy + (ih - 12) / 2, u, v, 12, 12, 64, 64);
                var font = Minecraft.getInstance().font;
                int avail = Math.max(0, iw - 15);
                String text = label.getString();
                if (font.width(text) > avail) {
                    text = font.plainSubstrByWidth(text, Math.max(0, avail - font.width("…"))) + "…";
                }
                int color = active ? textColor : 0xff7b7f96;
                LdlibText.drawString(g, font, text, ix + 15, iy + (ih - 8) / 2, color, false);
            }));
            addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0 && isActive() && isVisible()) {
                    this.selected = !this.selected;
                    UISoundUtils.playButtonClickSound();
                    if (onChange != null) onChange.run();
                    event.stopPropagation();
                }
            });
        }

        public boolean isSelected() { return selected; }
        public void setSelected(boolean selected) { this.selected = selected; }
        public Component getMessage() { return label; }
        int getX() { return posX; }
        int getY() { return posY; }
        int getWidth() { return boxWidth; }
        int getHeight() { return boxHeight; }
    }

    /** LDLib small scrollbar with AE2's recessed track behind the thumb. */
    protected static final class PanelScrollbar extends LdlibIntegerRows {
        private final int posX, posY, trackHeight;
        private int lastReported = Integer.MIN_VALUE;

        PanelScrollbar(int x, int y, int height, IntConsumer onScroll) {
            super(Scrollbar.SMALL, height, 1);
            this.posX = x;
            this.posY = y;
            this.trackHeight = height;
            style(s -> s.background((g, mx, my, bx, by, bw, bh, t) ->
                    SmallScrollbarTrack.draw(g, new net.minecraft.client.renderer.Rect2i(
                            Math.round(bx), Math.round(by), Scrollbar.SMALL.handleWidth(), Math.round(bh)), 0, 0)));
            setOnScrollChanged(() -> {
                int current = getCurrentScroll();
                if (current != lastReported) {
                    lastReported = current;
                    if (onScroll != null) onScroll.accept(current);
                }
            });
        }

        public void handleScroll(double deltaY) {
            if (!isVisible() || deltaY == 0) return;
            setCurrentScroll(getCurrentScroll() + (deltaY > 0 ? -1 : 1));
        }

        int getX() { return posX; }
        int getY() { return posY; }
        int getWidth() { return Scrollbar.SMALL.handleWidth(); }
        int getHeight() { return trackHeight; }
    }
}
