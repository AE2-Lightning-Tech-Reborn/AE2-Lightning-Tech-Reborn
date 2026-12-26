package com.moakiee.ae2lt.client.tianshu;

import appeng.client.Point;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AETextField;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Sprite-backed modal overlay reusing AE2's palette, buttons, and text fields. */
public abstract class TerminalPanel extends Screen {
    protected final AbstractContainerMenu owner;
    protected int x, y;
    protected final int panelWidth, panelHeight;
    protected final ScreenStyle ae2Style;
    protected final int ink;
    protected static final int LIGHT = 0xffffffff;
    protected static final int MUTED_ON_DARK = 0xffcfd5e6;
    protected static final int GOOD_LIGHT = 0xff5ee8a8;
    protected static final int WARN_LIGHT = 0xffffd873;
    protected static final int BAD_LIGHT = 0xffff8f88;
    protected static final int AQUA_LIGHT = 0xff8ce2ff;

    public static final int TIP_TITLE = 0xFFFFFF;
    public static final int TIP_INFO = 0x76E6DF;
    public static final int TIP_GOOD = 0x87F4BC;
    public static final int TIP_WARN = 0xFFD187;
    public static final int TIP_ERROR = 0xFF9E94;
    public static final int TIP_MUTED = 0xB8B8C8;
    public static final int TIP_HINT = 0x9BB5D6;

    private final List<PanelButton> panelButtons = new ArrayList<>();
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
        return title.copy().withColor(TIP_TITLE);
    }

    public static Component tipInfo(Component line) {
        return line.copy().withColor(TIP_INFO);
    }

    public static Component tipGood(Component line) {
        return line.copy().withColor(TIP_GOOD);
    }

    public static Component tipWarn(Component line) {
        return line.copy().withColor(TIP_WARN);
    }

    public static Component tipError(Component line) {
        return line.copy().withColor(TIP_ERROR);
    }

    public static Component tipMuted(Component line) {
        return line.copy().withColor(TIP_MUTED);
    }

    public static Component tipHint(Component line) {
        return line.copy().withColor(TIP_HINT);
    }

    @Override
    protected void init() {
        panelButtons.clear();
        x = (width - panelWidth) / 2;
        y = (height - panelHeight) / 2;
        button(panelWidth - 27, 8, 19, 16, () -> Component.literal("×"), this::onClose);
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
        int clamped = Math.min(126, w);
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
        GuiSprite.COMMON_PANEL.draw(g, x + left, y + top, w, h);
    }

    protected void well(GuiGraphics g, int left, int top, int w, int h) {
        GuiSprite.COMMON_WELL.draw(g, x + left, y + top, w, h);
    }

    protected void divider(GuiGraphics g, int left, int top, int w) {
        GuiSprite.COMMON_DIVIDER.draw(g, x + left, y + top, w, 1);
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

    @Override
    public void renderBackground(GuiGraphics g, int mx, int my, float t) {
        GuiSprite.COMMON_DIMMER.draw(g, 0, 0, width, height);
        GuiSprite.COMMON_FRAME.draw(g, x, y, panelWidth, panelHeight);
        GuiSprite.COMMON_HEADER.draw(g, x + 6, y + 6, panelWidth - 12, 20);
        int titleX = 11;
        if (!headerIcon.isEmpty()) {
            g.renderItem(headerIcon, x + 9, y + 8);
            titleX = 28;
        }
        line(g, titleX, 12, panelWidth - titleX - 34, title, LIGHT, true);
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
            if (!btn.visible || !btn.isMouseOver(mx, my)) continue;
            var tips = btn.tooltipLines();
            if (!tips.isEmpty()) {
                g.renderComponentTooltip(font, tips, mx, my);
                return;
            }
        }
    }
}
