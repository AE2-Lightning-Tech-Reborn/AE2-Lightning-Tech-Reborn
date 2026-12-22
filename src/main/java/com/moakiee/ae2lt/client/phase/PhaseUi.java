package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector2i;

import appeng.client.Point;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AE2Button;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AppEng;
import appeng.util.Icon;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;

public final class PhaseUi {
    public static final int TEXT = 0xffffffff;
    public static final int INK = 0xff102840;
    public static final int MUTED = 0xffe2e6f2;
    public static final int MUTED_LIGHT = 0xff364b66;
    public static final int ACTIVE = 0xff5ee8a8;
    public static final int ACTIVE_LIGHT = 0xff146638;
    public static final int ACCENT = 0xff9cd8ff;
    public static final int WARNING = 0xffffd8d0;
    public static final int WARNING_LIGHT = 0xff8f221b;
    public static final int ROW = 20;
    public static final int BUTTON = 16;
    private static final int BUTTON_TEXT_NORMAL = 0xfff2f2f2;
    private static final int BUTTON_TEXT_HOVER = 0xff517497;
    private static final int BUTTON_TEXT_DISABLED = 0xff413f54;
    private static final int TAB_TEXT_ACTIVE = 0xff1f426e;
    private static final Identifier NORMAL = AppEng.makeId("button");
    private static final Identifier LIT = AppEng.makeId("button_highlighted");
    private static final Identifier DISABLED = AppEng.makeId("button_disabled");
    private static final Identifier CHECKBOX = AppEng.makeId("textures/guis/checkbox.png");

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
        for (var hit : hits.reversed()) {
            if (hit.box().contains((int) mouseX, (int) mouseY)) return hit;
        }
        return null;
    }

    boolean hit(String id) {
        for (var hit : hits.reversed()) {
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

    public void tooltip(GuiGraphicsExtractor graphics) {
        tooltip(graphics, false);
    }

    void tooltip(GuiGraphicsExtractor graphics, boolean canRead) {
        var hit = under(mouseX, mouseY);
        if (hit == null || hit.tip() == null || hit.tip().getString().isBlank()) return;
        var box = hit.box();
        int below = box.getY() + box.getHeight();
        int room = Math.max(box.getY(), graphics.guiHeight() - below);
        int limit = Math.clamp((room - 12) / 10, 2, 7);
        int maxWidth = Math.min(238, graphics.guiWidth() - 18);
        var lines = font.split(hit.tip(), maxWidth);
        if (lines.size() == 2 && font.width(lines.getLast()) < maxWidth / 3 && !hit.tip().getString().contains("\n")) {
            int balancedWidth = (font.width(lines.getFirst()) + font.width(lines.getLast())) / 2 + 10;
            var balanced = font.split(hit.tip(), balancedWidth);
            if (balanced.size() == 2) lines = balanced;
        }
        if (canRead && lines.size() > limit) {
            lines = new ArrayList<>(lines.subList(0, limit - 1));
            lines.add(PhaseScreen.tr("ui.read_more").copy().withColor(ACCENT & 0xffffff).getVisualOrderText());
        }
        graphics.setTooltipForNextFrame(font, lines, (width, height, pointerX, pointerY, tipWidth, tipHeight) -> {
            int left = pointerX + 10;
            if (left + tipWidth > width - 5) left = pointerX - tipWidth - 10;
            left = Math.clamp(left, 5, Math.max(5, width - tipWidth - 5));
            int top = below + 6;
            if (top + tipHeight > height - 5) top = Math.max(5, box.getY() - tipHeight - 6);
            return new Vector2i(left, top);
        }, mouseX, mouseY, false);
    }

    public void frame(GuiGraphicsExtractor graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_FRAME.draw(graphics, left, top, width, height);
    }

    public void rule(GuiGraphicsExtractor graphics, int left, int y, int width) {
        GuiSprite.COMMON_RULE.draw(graphics, left, y, width, 2);
    }

    public void panel(GuiGraphicsExtractor graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_PANEL.draw(graphics, left - 1, top - 1, width + 2, height + 2);
    }

    void well(GuiGraphicsExtractor graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_WELL.draw(graphics, left - 1, top - 1, width + 2, height + 2);
    }

    void headerBar(GuiGraphicsExtractor graphics, int left, int top, int width, int height) {
        GuiSprite.COMMON_HEADER.draw(graphics, left, top, width, height);
    }

    public boolean row(GuiGraphicsExtractor graphics, int left, int top, int width, int height, boolean selected, int state) {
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

    public void divider(GuiGraphicsExtractor graphics, int left, int y, int width) {
        GuiSprite.COMMON_DIVIDER.draw(graphics, left, y, width, 1);
    }

    void vDivider(GuiGraphicsExtractor graphics, int x, int top, int height) {
        GuiSprite.COMMON_DIVIDER.draw(graphics, x, top, 1, height);
    }

    void sliderThumb(GuiGraphicsExtractor graphics, int centerX, int centerY, boolean active) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, active ? LIT : NORMAL, centerX - 4, centerY - 7, 8, 14);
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

    public void text(GuiGraphicsExtractor graphics, Component text, int left, int top, int width, int color) {
        graphics.text(font, fit(text, width), left, top, color, false);
    }

    public void centered(GuiGraphicsExtractor graphics, Component text, int left, int top, int width, int color) {
        String shown = fit(text, width);
        graphics.text(font, shown, left + (width - font.width(shown)) / 2, top, color, false);
    }

    public void button(GuiGraphicsExtractor graphics, String id, int left, int top, int width, Component label, boolean marked,
                       Runnable run, Component tip) {
        boolean hover = run != null && over(left, top, width, BUTTON);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, run == null ? DISABLED : hover ? LIT : NORMAL, left, top, width, BUTTON);
        if (marked) {
            (hover ? GuiSprite.COMMON_ACCENT_BLUE : GuiSprite.COMMON_ACCENT_GREEN)
                    .draw(graphics, left + 3, top + BUTTON - 3, width - 6, 2);
        }
        int textColor = run == null ? BUTTON_TEXT_DISABLED : hover ? BUTTON_TEXT_HOVER : BUTTON_TEXT_NORMAL;
        int yOffset = run == null ? -1 : hover ? 0 : 1;
        AE2Button.renderButtonText(graphics, font, label, left + 2, top, left + width - 2, top + BUTTON,
                yOffset, textColor);
        area(id, left, top, width, BUTTON, run, tip == null && font.width(label) > width - 6 ? label : tip);
    }

    public void tabButton(GuiGraphicsExtractor graphics, String id, int left, int top, int width, Component label, boolean selected,
                          Runnable run, Component tip) {
        boolean hover = run != null && over(left, top, width, BUTTON);
        boolean lit = selected || hover;
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, run == null ? DISABLED : lit ? LIT : NORMAL, left, top, width, BUTTON);
        if (selected) GuiSprite.COMMON_ACCENT_BLUE.draw(graphics, left + 2, top + BUTTON - 3, width - 4, 2);
        int textColor = run == null ? BUTTON_TEXT_DISABLED
                : selected ? TAB_TEXT_ACTIVE : hover ? BUTTON_TEXT_HOVER : BUTTON_TEXT_NORMAL;
        int yOffset = run == null ? -1 : lit ? 0 : 1;
        AE2Button.renderButtonText(graphics, font, label, left + 2, top, left + width - 2, top + BUTTON,
                yOffset, textColor);
        area(id, left, top, width, BUTTON, run, tip == null && font.width(label) > width - 6 ? label : tip);
    }

    public void iconButton(GuiGraphicsExtractor graphics, String id, int left, int top, int width, Icon icon, Runnable run,
                           Component tip) {
        boolean hover = run != null && over(left, top, width, BUTTON);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, run == null ? DISABLED : hover ? LIT : NORMAL, left, top, width, BUTTON);
        appeng.client.gui.style.Blitter.icon(icon)
                .dest(left + (width - icon.width) / 2, top + (BUTTON - icon.height) / 2)
                .blit(graphics);
        area(id, left, top, width, BUTTON, run, tip);
    }

    public void checkbox(GuiGraphicsExtractor graphics, int left, int top, boolean checked) {
        graphics.blit(RenderPipelines.GUI_TEXTURED, CHECKBOX, left, top, 0, checked ? 40 : 28, 22, 12, 64, 64);
    }

    void slot(GuiGraphicsExtractor graphics, String id, int left, int top, Item icon, boolean selected, boolean marked,
              Runnable run, Component tip) {
        if (selected) {
            GuiSprite.COMMON_SLOT_SELECTED.draw(graphics, left - 1, top - 1, 20, 20);
        } else {
            (over(left, top, 18, 18) ? GuiSprite.COMMON_SLOT_HOVER : GuiSprite.COMMON_SLOT)
                    .draw(graphics, left, top, 18, 18);
        }
        graphics.item(icon.getDefaultInstance(), left + 1, top + 1);
        if (marked) {
            GuiSprite.COMMON_SLOT_BADGE.draw(graphics, left + 12, top + 12, 6, 6);
        }
        area(id, left, top, 18, 18, run, tip);
    }

    public void field(GuiGraphicsExtractor graphics, AETextField field, int left, int top, int width) {
        int clamped = Math.min(126, width);
        field.move(new Point(left, top));
        if (field.getTooltipArea().getWidth() != clamped) {
            field.resize(clamped, 12);
            field.moveCursorTo(field.getCursorPosition(), true);
        }
        field.extractRenderState(graphics, mouseX, mouseY, partial);
    }

    public int scroll(GuiGraphicsExtractor graphics, Scrollbar bar, int left, int top, int width, int height, int excess) {
        bar.setRange(0, Math.max(0, excess), 1);
        if (excess <= 0) return 0;
        bar.setHeight(height - 4);
        bar.setPosition(new Point(left + width - 7, top + 2));
        SmallScrollbarTrack.draw(graphics, bar, 0, 0);
        bar.drawForegroundLayer(graphics, bar.getBounds(), new Point(mouseX, mouseY));
        regions.add(new Region(new Rect2i(left, top, width, height), bar));
        return bar.getCurrentScroll();
    }

    public void paragraph(GuiGraphicsExtractor graphics, Scrollbar bar, Component text, int left, int top, int width, int height) {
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
                graphics.text(font, line, left + 6, y, TEXT, false);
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
