package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector2i;

import appeng.client.Point;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AppEng;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.Item;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;

public final class PhaseUi {
    // 1.20.1 vanilla neutral-gray text & status palette.
    public static final int TEXT = 0xffffffff;
    public static final int INK = 0xff2b2b2b;
    public static final int MUTED = 0xffdcdcdc;
    public static final int MUTED_LIGHT = 0xff555555;
    public static final int ACTIVE = 0xff5ee8a8;
    public static final int ACTIVE_LIGHT = 0xff146638;
    public static final int ACCENT = 0xff9cd8ff;
    public static final int WARNING = 0xffffd8d0;
    public static final int WARNING_LIGHT = 0xff8f221b;
    public static final int ROW = 20;
    public static final int BUTTON = 16;
    private static final int BUTTON_TEXT_NORMAL = 0xffe0e0e0;
    private static final int BUTTON_TEXT_HOVER = 0xffffffa0;
    private static final int BUTTON_TEXT_DISABLED = 0xffa0a0a0;
    private static final int TAB_TEXT_ACTIVE = 0xffffffa0;
    private static final ResourceLocation CHECKBOX = AppEng.makeId("textures/guis/checkbox.png");

    public record Hit(String id, Rect2i box, Runnable run, Component tip) {}
    private record Region(Rect2i box, Scrollbar bar) {}

    public final Font font;
    public final int dark;
    public final int error;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Region> regions = new ArrayList<>();
    private Scrollbar dragging;
    int mouseX, mouseY;
    float partial;

    public PhaseUi(Font font, ScreenStyle style) {
        this.font = font;
        dark = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        error = style.getColor(PaletteColor.ERROR).toARGB();
    }

    public void begin(int mouseX, int mouseY, float partial) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partial = partial;
        hits.clear();
        regions.clear();
    }

    public void area(String id, int left, int top, int width, int height, Runnable run, Component tip) {
        hits.add(new Hit(id, new Rect2i(left, top, width, height), run, tip));
    }

    public Hit under(double mouseX, double mouseY) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            var hit = hits.get(i);
            if (hit.box().contains((int) mouseX, (int) mouseY)) return hit;
        }
        return null;
    }

    boolean hit(String id) {
        for (int i = hits.size() - 1; i >= 0; i--) {
            var hit = hits.get(i);
            if (hit.run() != null && hit.id().startsWith(id)) {
                hit.run().run();
                return true;
            }
        }
        return false;
    }

    public boolean over(int left, int top, int width, int height) {
        return mouseX >= left && mouseX < left + width && mouseY >= top && mouseY < top + height;
    }

    public void tooltip(GuiGraphics graphics) {
        tooltip(graphics, false);
    }

    void tooltip(GuiGraphics graphics, boolean canRead) {
        var hit = under(mouseX, mouseY);
        if (hit == null || hit.tip() == null || hit.tip().getString().isBlank()) return;
        var box = hit.box();
        int below = box.getY() + box.getHeight();
        int room = Math.max(box.getY(), graphics.guiHeight() - below);
        int limit = Mth.clamp((room - 12) / 10, 2, 7);
        int maxWidth = Math.min(238, graphics.guiWidth() - 18);
        var lines = font.split(hit.tip(), maxWidth);
        if (lines.size() == 2 && font.width(lines.get(lines.size() - 1)) < maxWidth / 3 && !hit.tip().getString().contains("\n")) {
            int balancedWidth = (font.width(lines.get(0)) + font.width(lines.get(lines.size() - 1))) / 2 + 10;
            var balanced = font.split(hit.tip(), balancedWidth);
            if (balanced.size() == 2) lines = balanced;
        }
        if (canRead && lines.size() > limit) {
            lines = new ArrayList<>(lines.subList(0, limit - 1));
            lines.add(PhaseScreen.tr("ui.read_more").copy()
                    .withStyle(style -> style.withColor(ACCENT & 0xffffff)).getVisualOrderText());
        }
        graphics.renderTooltip(font, lines, (width, height, pointerX, pointerY, tipWidth, tipHeight) -> {
            int left = pointerX + 10;
            if (left + tipWidth > width - 5) left = pointerX - tipWidth - 10;
            left = Mth.clamp(left, 5, Math.max(5, width - tipWidth - 5));
            int top = below + 6;
            if (top + tipHeight > height - 5) top = Math.max(5, box.getY() - tipHeight - 6);
            return new Vector2i(left, top);
        }, mouseX, mouseY);
    }

    public void frame(GuiGraphics graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_FRAME.draw(graphics, left, top, width, height);
    }

    public void rule(GuiGraphics graphics, int left, int y, int width) {
        GuiSprite.COMMON_RULE.draw(graphics, left, y, width, 2);
    }

    public void panel(GuiGraphics graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_PANEL.draw(graphics, left - 1, top - 1, width + 2, height + 2);
    }

    void well(GuiGraphics graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_WELL.draw(graphics, left - 1, top - 1, width + 2, height + 2);
    }

    void headerBar(GuiGraphics graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_HEADER.draw(graphics, left, top, width, height);
    }

    public boolean row(GuiGraphics graphics, int left, int top, int width, int height, boolean selected, int state) {
        boolean hover = over(left, top, width, height);
        boolean light = selected || hover;
        var bg = hover ? GuiSprite.COMMON_ROW_HOVER
                : selected ? GuiSprite.COMMON_ROW_SELECTED : GuiSprite.COMMON_ROW_NORMAL;
        bg.draw(graphics, left, top, width, height);
        if (state != 0 || selected) {
            var bar = state < 0 ? GuiSprite.COMMON_ACCENT_RED
                    : state > 0 ? (light ? GuiSprite.COMMON_ACCENT_EMERALD : GuiSprite.COMMON_ACCENT_GREEN)
                    : GuiSprite.COMMON_ACCENT_BLUE;
            bar.draw(graphics, left, top, 2, height);
        }
        return light;
    }

    public void divider(GuiGraphics graphics, int left, int y, int width) {
        GuiSprite.COMMON_DIVIDER.draw(graphics, left, y, width, 1);
    }

    void vDivider(GuiGraphics graphics, int x, int top, int height) {
        GuiSprite.COMMON_DIVIDER.draw(graphics, x, top, 1, height);
    }

    /** 1.20.1 vanilla Minecraft stone button 9-slice from widgets.png. */
    private static void drawVanillaButton(GuiGraphics graphics, int left, int top, int width, int height,
                                          boolean active, boolean hovered) {
        int v = !active ? 46 : hovered ? 86 : 66;
        graphics.blitNineSliced(AbstractWidget.WIDGETS_LOCATION, left, top, width, height, 20, 4, 200, 20, 0, v);
    }

    void sliderThumb(GuiGraphics graphics, int centerX, int centerY, boolean active) {
        drawVanillaButton(graphics, centerX - 4, centerY - 7, 8, 14, true, active);
    }

    public String fit(Component text, int width) {
        String value = text.getString().replace('\n', ' ');
        if (font.width(value) <= width) return value;
        String ellipsis = "…";
        if (width < font.width(ellipsis)) return "";
        return font.plainSubstrByWidth(value, width - font.width(ellipsis)) + ellipsis;
    }

    Component overflowTip(Component label, int width) {
        return font.width(label) > width || label.getString().contains("\n") ? label : null;
    }

    public void text(GuiGraphics graphics, Component text, int left, int top, int width, int color) {
        graphics.drawString(font, fit(text, width), left, top, color, false);
    }

    public void centered(GuiGraphics graphics, Component text, int left, int top, int width, int color) {
        String shown = fit(text, width);
        graphics.drawString(font, shown, left + (width - font.width(shown)) / 2, top, color, false);
    }

    private void drawButtonLabel(GuiGraphics graphics, Component label, int left, int top, int width, int color) {
        String shown = fit(label, Math.max(0, width - 4));
        int x = left + (width - font.width(shown)) / 2;
        int y = top + (BUTTON - 8) / 2;
        graphics.drawString(font, shown, x, y, color, true);
    }

    public void button(GuiGraphics graphics, String id, int left, int top, int width, Component label, boolean marked,
                       Runnable run, Component tip) {
        boolean active = run != null;
        boolean hover = active && over(left, top, width, BUTTON);
        drawVanillaButton(graphics, left, top, width, BUTTON, active, hover);
        if (marked) {
            (hover ? GuiSprite.COMMON_ACCENT_BLUE : GuiSprite.COMMON_ACCENT_GREEN)
                    .draw(graphics, left + 3, top + BUTTON - 3, width - 6, 2);
        }
        int textColor = !active ? BUTTON_TEXT_DISABLED : hover ? BUTTON_TEXT_HOVER : BUTTON_TEXT_NORMAL;
        drawButtonLabel(graphics, label, left, top, width, textColor);
        area(id, left, top, width, BUTTON, run, tip == null && font.width(label) > width - 6 ? label : tip);
    }

    public void tabButton(GuiGraphics graphics, String id, int left, int top, int width, Component label, boolean selected,
                          Runnable run, Component tip) {
        boolean active = run != null;
        boolean hover = active && over(left, top, width, BUTTON);
        boolean lit = selected || hover;
        drawVanillaButton(graphics, left, top, width, BUTTON, active, lit);
        if (selected) GuiSprite.COMMON_ACCENT_BLUE.draw(graphics, left + 2, top + BUTTON - 3, width - 4, 2);
        int textColor = !active ? BUTTON_TEXT_DISABLED
                : selected ? TAB_TEXT_ACTIVE : hover ? BUTTON_TEXT_HOVER : BUTTON_TEXT_NORMAL;
        drawButtonLabel(graphics, label, left, top, width, textColor);
        area(id, left, top, width, BUTTON, run, tip == null && font.width(label) > width - 6 ? label : tip);
    }

    public void iconButton(GuiGraphics graphics, String id, int left, int top, int width, Icon icon, Runnable run,
                           Component tip) {
        boolean active = run != null;
        boolean hover = active && over(left, top, width, BUTTON);
        drawVanillaButton(graphics, left, top, width, BUTTON, active, hover);
        icon.getBlitter()
                .dest(left + (width - icon.width) / 2, top + (BUTTON - icon.height) / 2)
                .blit(graphics);
        area(id, left, top, width, BUTTON, run, tip);
    }

    public void checkbox(GuiGraphics graphics, int left, int top, boolean checked) {
        // 1.20.1 AE2 checkbox.png: 14x14 at v=0 (unchecked) / v=14 (checked); center within 22x12 box.
        graphics.blit(CHECKBOX, left + 4, top - 1, 0, checked ? 14 : 0, 14, 14, 64, 64);
    }

    void slot(GuiGraphics graphics, String id, int left, int top, Item icon, boolean selected, boolean marked,
              Runnable run, Component tip) {
        if (selected) {
            GuiSprite.COMMON_SLOT_SELECTED.draw(graphics, left - 1, top - 1, 20, 20);
        } else {
            (over(left, top, 18, 18) ? GuiSprite.COMMON_SLOT_HOVER : GuiSprite.COMMON_SLOT)
                    .draw(graphics, left, top, 18, 18);
        }
        graphics.renderItem(icon.getDefaultInstance(), left + 1, top + 1);
        if (marked) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            GuiSprite.COMMON_SLOT_BADGE.draw(graphics, left + 12, top + 12, 6, 6);
            graphics.pose().popPose();
        }
        area(id, left, top, 18, 18, run, tip);
    }

    public void field(GuiGraphics graphics, AETextField field, int left, int top, int width) {
        int clamped = Math.min(126, width);
        field.move(new Point(left, top));
        if (field.getTooltipArea().getWidth() != clamped) {
            field.resize(clamped, 12);
            field.setCursorPosition(field.getCursorPosition());
        }
        field.render(graphics, mouseX, mouseY, partial);
    }

    public int scroll(GuiGraphics graphics, Scrollbar bar, int left, int top, int width, int height, int excess) {
        bar.setRange(0, Math.max(0, excess), 1);
        if (excess <= 0) return 0;
        bar.setHeight(height - 4);
        bar.setPosition(new Point(left + width - 7, top + 2));
        SmallScrollbarTrack.draw(graphics, bar, 0, 0);
        bar.drawForegroundLayer(graphics, bar.getBounds(), new Point(mouseX, mouseY));
        regions.add(new Region(new Rect2i(left, top, width, height), bar));
        return bar.getCurrentScroll();
    }

    public void paragraph(GuiGraphics graphics, Scrollbar bar, Component text, int left, int top, int width, int height) {
        int visible = Math.max(1, (height - 6) / 11);
        var lines = font.split(text, width - 12);
        if (lines.size() > visible) lines = font.split(text, width - 22);
        boolean overflow = lines.size() > visible;
        int boxWidth = width - (overflow ? 10 : 0);
        well(graphics, left, top, boxWidth, height);
        int first = scroll(graphics, bar, left, top, width, height, lines.size() - visible);
        for (int index = 0; index < visible && first + index < lines.size(); index++) {
            var line = lines.get(first + index);
            int y = top + 5 + index * 11;
            if (font.width(line) == 0) {
                divider(graphics, left + 6, y + 4, boxWidth - 12);
            } else {
                graphics.drawString(font, line, left + 6, y, TEXT, false);
            }
        }
    }

    public boolean startDrag(double mouseX, double mouseY, int button) {
        for (var region : regions) {
            var bar = region.bar();
            if (bar.getBounds().contains((int) mouseX, (int) mouseY)
                    && bar.onMouseDown(new Point((int) mouseX, (int) mouseY), button)) {
                dragging = bar;
                return true;
            }
        }
        return false;
    }

    public void drag(double mouseX, double mouseY, int button, boolean release) {
        if (dragging == null) return;
        var pointer = new Point((int) mouseX, (int) mouseY);
        if (release) {
            dragging.onMouseUp(pointer, button);
            dragging = null;
        } else dragging.onMouseDrag(pointer, button);
    }

    public void wheel(double mouseX, double mouseY, double vertical) {
        if (vertical == 0) return;
        for (var region : regions) {
            if (region.box().contains((int) mouseX, (int) mouseY)) {
                var bar = region.bar();
                bar.setCurrentScroll(bar.getCurrentScroll() + (vertical > 0 ? -1 : 1));
                return;
            }
        }
    }
}
