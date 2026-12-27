package com.moakiee.ae2lt.client.tianshu;

import appeng.client.Point;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AECheckbox;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Forge 1.20.1 panel with vanilla container bevels and 18-pixel slots. */
public abstract class TerminalPanel extends Screen {

    protected final AbstractContainerMenu owner;
    protected int x, y;
    protected final int panelWidth, panelHeight;
    protected final ScreenStyle ae2Style;
    protected final int ink;

    protected static final int INK_MUTED = 0xff303030;
    protected static final int INK_ACCENT = 0xff123c68;
    protected static final int INK_GOOD = 0xff103e1c;
    protected static final int INK_WARN = 0xff573000;
    protected static final int INK_BAD = 0xff640d0d;

    private record WidgetTip(AbstractWidget widget, Supplier<List<Component>> lines) {}

    private final List<PanelButton> panelButtons = new ArrayList<>();
    private final List<WidgetTip> widgetTips = new ArrayList<>();
    private ItemStack headerIcon = ItemStack.EMPTY;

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

    @Override
    protected void init() {
        panelButtons.clear();
        widgetTips.clear();
        x = panelLeft();
        y = (height - panelHeight) / 2;
        button(panelWidth - 26, 7, 18, 16, () -> Component.literal("×"), this::onClose);
    }

    protected AECheckbox checkbox(int left, int top, int w, Component label, boolean selected, Runnable onChange) {
        var box = new AECheckbox(x + left, y + top, w, 14, ae2Style, label);
        box.setSelected(selected);
        box.setChangeListener(onChange);
        return addRenderableWidget(box);
    }

    protected void widgetTip(AbstractWidget widget, Supplier<List<Component>> tooltip) {
        widgetTips.add(new WidgetTip(widget, tooltip));
    }

    protected PanelButton button(int left, int top, int w, Supplier<Component> label, Runnable action) {
        return button(left, top, w, 16, label, action);
    }

    protected PanelButton button(int left, int top, int w, int h, Supplier<Component> label, Runnable action) {
        var btn = new PanelButton(x + left, y + top, w, h, label, action);
        panelButtons.add(btn);
        return addRenderableWidget(btn);
    }

    protected PanelButton tabButton(int left, int top, int w, Supplier<Component> label,
                                    BooleanSupplier selected, Runnable action) {
        return button(left, top, w, 16, label, action).tab(selected);
    }

    protected AETextField field(int left, int top, int w, String value, int max) {
        int clamped = Math.min(126, Math.max(16, w));
        var box = new AETextField(ae2Style, font, 0, 0, clamped, 12);
        box.setBordered(false);
        box.setMaxLength(max);
        box.move(new Point(x + left, y + top));
        box.resize(clamped, 12);
        box.setValue(value);
        box.setCursorPosition(0);
        return addRenderableWidget(box);
    }

    protected void panel(GuiGraphics g, int left, int top, int w, int h) {
        drawAe2Inset(g, x + left, y + top, w, h);
    }

    protected static void drawAe2Inset(GuiGraphics g, int absX, int absY, int w, int h) {
        g.fill(absX, absY, absX + w, absY + h, 0xff373737);
        g.fill(absX + 1, absY + 1, absX + w, absY + h, 0xffffffff);
        g.fill(absX + 1, absY + 1, absX + w - 1, absY + h - 1, 0xff8b8b8b);
    }

    protected void inset(GuiGraphics g, int left, int top, int w, int h) {
        drawAe2Inset(g, x + left, y + top, w, h);
    }

    protected void rule(GuiGraphics g, int left, int top, int w) {
        GuiSprite.COMMON_RULE.draw(g, x + left, y + top, w, 2);
    }

    protected void divider(GuiGraphics g, int left, int top, int w) {
        GuiSprite.COMMON_RULE.draw(g, x + left, y + top, w, 2);
    }

    protected static void drawFilterRow(GuiGraphics g, int left, int top, int width, int height,
                                        boolean hovered, boolean selected) {
        drawAe2Inset(g, left, top, width, height);
        if (selected || hovered) {
            g.fill(left + 1, top + 1, left + width - 1, top + height - 1, hovered ? 0x80ffffff : 0xffa2b8cd);
        }
    }

    protected static void drawAe2Slot(GuiGraphics g, int absX, int absY, boolean hovered, boolean selected) {
        drawAe2Inset(g, absX, absY, 18, 18);
        drawSlotOverlay(g, absX, absY, hovered, selected);
    }

    protected static void drawAe2InventoryGrid(GuiGraphics g, int absX, int absY) {
        for (int i = 0; i < 36; i++)
            drawAe2Inset(g, absX + i % 9 * 18, absY + i / 9 * 18 + (i >= 27 ? 4 : 0), 18, 18);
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
        graphics.drawString(font, text, x + left, y + top, color, shadow);
    }

    protected void centered(GuiGraphics graphics, int left, int top, int w, Component label, int color, boolean shadow) {
        String text = label.getString();
        if (font.width(text) > w) {
            text = font.plainSubstrByWidth(text, Math.max(0, w - font.width("…"))) + "…";
        }
        graphics.drawString(font, text, x + left + (w - font.width(text)) / 2, y + top, color, shadow);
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
    public boolean isPauseScreen() {
        return false;
    }

    protected static void frame(GuiGraphics g, int x, int y, int panelWidth, int panelHeight) {
        g.fill(x + 1, y + 1, x + panelWidth - 1, y + panelHeight - 1, 0xff000000);
        g.fill(x + 2, y + 2, x + panelWidth - 2, y + panelHeight - 2, 0xff555555);
        g.fill(x + 2, y + 2, x + panelWidth - 4, y + panelHeight - 4, 0xffffffff);
        g.fill(x + 4, y + 4, x + panelWidth - 4, y + panelHeight - 4, 0xffc6c6c6);
    }

    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        GuiSprite.COMMON_DIMMER.draw(g, 0, 0, width, height);
        frame(g, x, y, panelWidth, panelHeight);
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
        renderBackground(g, mx, my, t);
        super.render(g, mx, my, t);
        if (!suppressButtonTooltips()) {
            renderButtonTooltips(g, mx, my);
        }
    }

    protected void renderButtonTooltips(GuiGraphics g, int mx, int my) {
        for (var btn : panelButtons) {
            if (!btn.visible || !btn.isMouseOver(mx, my)) continue;
            var tips = btn.tooltipLines();
            if (!tips.isEmpty()) {
                g.renderComponentTooltip(font, tips, mx, my);
                return;
            }
        }
        for (var entry : widgetTips) {
            if (!entry.widget().visible || !entry.widget().isMouseOver(mx, my)) continue;
            var tips = entry.lines().get();
            if (!tips.isEmpty()) {
                g.renderComponentTooltip(font, tips, mx, my);
                return;
            }
        }
    }
}
