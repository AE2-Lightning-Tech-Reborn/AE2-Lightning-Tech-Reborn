package com.moakiee.ae2lt.client.tianshu;

import appeng.client.Point;
import appeng.client.gui.style.Blitter;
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
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** Authentic AE2-styled modal overlay reusing AE2's palette, textures, buttons, and text fields. */
public abstract class TerminalPanel extends Screen {
    private static final Blitter AE2_STANDALONE_SLOT = Blitter.texture("guis/pattern_modes.png").src(6, 164, 18, 18);
    private static final Blitter AE2_BACKPACK_GRID = Blitter.texture("guis/crafting.png").src(7, 166, 162, 54);
    private static final Blitter AE2_HOTBAR_GRID = Blitter.texture("guis/crafting.png").src(7, 224, 162, 18);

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

    /** Recessed AE2 work-area container (#9A9FB4, matching crafting.png work area). */
    protected void panel(GuiGraphicsExtractor g, int left, int top, int w, int h) {
        GuiSprite.COMMON_PANEL.draw(g, x + left, y + top, w, h);
    }

    /** Light AE2 inset card (exact #ADB0C4 interior with #696D88 border, matching AE2 slots). */
    protected static void drawAe2Inset(GuiGraphicsExtractor g, int absX, int absY, int w, int h) {
        GuiSprite.COMMON_OUTLINE.overlayTintedArgb(g, absX, absY, w, h, BORDER_INSET);
        GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, Math.max(0, w - 2), Math.max(0, h - 2), TINT_AE2_INSET);
    }

    protected void inset(GuiGraphicsExtractor g, int left, int top, int w, int h) {
        drawAe2Inset(g, x + left, y + top, w, h);
    }

    /** AE2 embossed horizontal groove (#8E93A6 / #F2F2F2) for light #CBCCD4 surfaces. */
    protected void rule(GuiGraphicsExtractor g, int left, int top, int w) {
        GuiSprite.COMMON_RULE.draw(g, x + left, y + top, w, 2);
    }

    protected void divider(GuiGraphicsExtractor g, int left, int top, int w) {
        GuiSprite.COMMON_RULE.draw(g, x + left, y + top, w, 2);
    }

    /** Draws AE2's authentic 18x18 standalone slot (#ADB0C4) with optional hover/selected highlight. */
    protected static void drawAe2Slot(GuiGraphicsExtractor g, int absX, int absY, boolean hovered, boolean selected) {
        AE2_STANDALONE_SLOT.dest(absX, absY).blit(g);
        drawSlotOverlay(g, absX, absY, hovered, selected);
    }

    /** Draws AE2's authentic 9x3 backpack + 4px gap + 9x1 hotbar grid directly from AE2's texture. */
    protected static void drawAe2InventoryGrid(GuiGraphicsExtractor g, int absX, int absY) {
        AE2_BACKPACK_GRID.dest(absX, absY).blit(g);
        AE2_HOTBAR_GRID.dest(absX, absY + 58).blit(g);
    }

    /** Subtle translucent vanilla/AE2 slot hover and crisp interior AE2 blue selection tint. */
    protected static void drawSlotOverlay(GuiGraphicsExtractor g, int absX, int absY, boolean hovered, boolean selected) {
        if (selected) {
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, 16, 16, 0x5278C4FF);
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, 16, 1, 0x802E6EB0);
        }
        if (hovered) {
            GuiSprite.COMMON_ACCENT_WHITE.overlayTintedArgb(g, absX + 1, absY + 1, 16, 16, 0x55FFFFFF);
        }
    }

    protected void line(GuiGraphicsExtractor graphics, int left, int top, Component label) {
        line(graphics, left, top, panelWidth - 9 - left, label, ink, false);
    }

    protected void line(GuiGraphicsExtractor graphics, int left, int top, int maxWidth, Component label, int color, boolean shadow) {
        String text = label.getString();
        if (font.width(text) > maxWidth) {
            text = font.plainSubstrByWidth(text, Math.max(0, maxWidth - font.width("…"))) + "…";
        }
        graphics.text(font, text, x + left, y + top, color, shadow);
    }

    protected void centered(GuiGraphicsExtractor graphics, int left, int top, int w, Component label, int color, boolean shadow) {
        String text = label.getString();
        if (font.width(text) > w) {
            text = font.plainSubstrByWidth(text, Math.max(0, w - font.width("…"))) + "…";
        }
        graphics.text(font, text, x + left + (w - font.width(text)) / 2, y + top, color, shadow);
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
        minecraft.gui.popScreenLayer();
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float t) {
        GuiSprite.COMMON_DIMMER.draw(g, 0, 0, width, height);
        GuiSprite.COMMON_FRAME.draw(g, x, y, panelWidth, panelHeight);
        int titleX = 9;
        if (!headerIcon.isEmpty()) {
            g.item(headerIcon, x + 8, y + 7);
            titleX = 27;
        }
        line(g, titleX, 11, titleMaxWidth(titleX), getTitle(), ink, false);
        rule(g, 8, 25, panelWidth - 16);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float t) {
        super.extractRenderState(g, mx, my, t);
        if (!suppressButtonTooltips()) {
            renderButtonTooltips(g, mx, my);
        }
    }

    protected void renderButtonTooltips(GuiGraphicsExtractor g, int mx, int my) {
        for (var btn : panelButtons) {
            if (!btn.visible || !btn.isMouseOver(mx, my)) continue;
            var tips = btn.tooltipLines();
            if (!tips.isEmpty()) {
                g.setComponentTooltipForNextFrame(font, tips, mx, my);
                return;
            }
        }
        for (var entry : widgetTips) {
            if (!entry.widget().visible || !entry.widget().isMouseOver(mx, my)) continue;
            var tips = entry.lines().get();
            if (!tips.isEmpty()) {
                g.setComponentTooltipForNextFrame(font, tips, mx, my);
                return;
            }
        }
    }
}
