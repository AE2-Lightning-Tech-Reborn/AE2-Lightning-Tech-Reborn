package com.moakiee.ae2lt.client.phase;

import java.util.ArrayList;
import java.util.List;

import org.joml.Vector2i;

import appeng.client.Point;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.core.AppEng;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;

final class PhaseUi {
    static final int TEXT = 0xfff9fbff;
    static final int MUTED = 0xffd5d9e6;
    static final int ACTIVE = 0xff70e6b0;
    static final int ACCENT = 0xff91d6ff;
    static final int WARNING = 0xffffa89b;
    static final int PANEL = 0xff747f99;
    static final int STRIPE = 0xff697690;
    static final int HEADER = 0xff505d79;
    static final int SELECTED = 0xff405c82;
    static final int RULE = 0xffa6adbf;
    static final int ROW = 19;
    static final int BUTTON = 16;
    private static final ResourceLocation NORMAL = AppEng.makeId("button");
    private static final ResourceLocation LIT = AppEng.makeId("button_highlighted");
    private static final ResourceLocation CHECKBOX = AppEng.makeId("textures/guis/checkbox.png");

    record Hit(String id, Rect2i box, Runnable run, Component tip) {}
    private record Region(Rect2i box, Scrollbar bar) {}

    final Font font;
    final int dark;
    final int error;
    private final List<Hit> hits = new ArrayList<>();
    private final List<Region> regions = new ArrayList<>();
    private Scrollbar dragging;
    int mouseX, mouseY;
    float partial;

    PhaseUi(Font font, ScreenStyle style) {
        this.font = font;
        dark = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        error = style.getColor(PaletteColor.ERROR).toARGB();
    }

    void begin(int mouseX, int mouseY, float partial) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partial = partial;
        hits.clear();
        regions.clear();
    }

    void area(String id, int left, int top, int width, int height, Runnable run, Component tip) {
        hits.add(new Hit(id, new Rect2i(left, top, width, height), run, tip));
    }

    Hit under(double mouseX, double mouseY) {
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

    boolean over(int left, int top, int width, int height) {
        return mouseX >= left && mouseX < left + width && mouseY >= top && mouseY < top + height;
    }

    void tooltip(GuiGraphics graphics) {
        var hit = under(mouseX, mouseY);
        if (hit == null || hit.tip() == null || hit.tip().getString().isBlank()) return;
        var lines = font.split(hit.tip(), Math.min(238, graphics.guiWidth() - 18));
        if (lines.size() > 3) {
            lines = new ArrayList<>(lines.subList(0, 2));
            lines.add(PhaseScreen.tr("ui.read_more").getVisualOrderText());
        }
        var box = hit.box();
        graphics.renderTooltip(font, lines, (width, height, pointerX, pointerY, tipWidth, tipHeight) -> {
            int left = Math.clamp(pointerX + 9, 5, Math.max(5, width - tipWidth - 5));
            int top = box.getY() + box.getHeight() + 6;
            if (top + tipHeight > height - 5) top = Math.max(5, box.getY() - tipHeight - 6);
            return new Vector2i(left, top);
        }, mouseX, mouseY);
    }

    void panel(GuiGraphics graphics, int left, int top, int width, int height) {
        graphics.fill(left - 1, top - 1, left + width + 1, top + height + 1, 0xfff3f4fa);
        graphics.fill(left - 1, top - 1, left + width, top + height, 0xff59617c);
        graphics.fill(left, top, left + width, top + height, PANEL);
    }

    void row(GuiGraphics graphics, int left, int top, int width, int height, boolean selected, int state) {
        if (selected) graphics.fill(left, top, left + width, top + height, SELECTED);
        else if (over(left, top, width, height)) GuiSprite.HUB_ROW_HOVER.overlay(graphics, left, top, width, height);
        if (state != 0 || selected) graphics.fill(left, top, left + 2, top + height,
                state < 0 ? WARNING : state > 0 ? ACTIVE : ACCENT);
    }

    String fit(Component text, int width) {
        String value = text.getString().replace('\n', ' ');
        if (font.width(value) <= width) return value;
        String ellipsis = "…";
        if (width < font.width(ellipsis)) return "";
        return font.plainSubstrByWidth(value, width - font.width(ellipsis)) + ellipsis;
    }

    void text(GuiGraphics graphics, Component text, int left, int top, int width, int color) {
        graphics.drawString(font, fit(text, width), left, top, color, false);
    }

    void centered(GuiGraphics graphics, Component text, int left, int top, int width, int color) {
        String shown = fit(text, width);
        graphics.drawString(font, shown, left + (width - font.width(shown)) / 2, top, color, false);
    }

    void button(GuiGraphics graphics, String id, int left, int top, int width, Component label, boolean lit,
                Runnable run, Component tip) {
        boolean hover = run != null && over(left, top, width, BUTTON);
        graphics.blitSprite(hover || lit ? LIT : NORMAL, left, top, width, BUTTON);
        if (run == null) GuiSprite.HUB_BUTTON_DISABLED.overlay(graphics, left, top, width, BUTTON);
        if (lit) graphics.fill(left + 2, top + BUTTON - 3, left + width - 2, top + BUTTON - 2, 0xff407caa);
        centered(graphics, label, left + 3, top + 4, width - 6,
                run == null ? 0xff72788b : hover ? 0xff315886 : dark);
        area(id, left, top, width, BUTTON, run, tip == null && font.width(label) > width - 6 ? label : tip);
    }

    void checkbox(GuiGraphics graphics, int left, int top, boolean checked) {
        graphics.blit(CHECKBOX, left, top, 0, checked ? 40 : 28, 22, 12, 64, 64);
    }

    void slot(GuiGraphics graphics, String id, int left, int top, Item icon, boolean selected, boolean marked,
              Runnable run, Component tip) {
        if (selected) graphics.fill(left - 1, top - 1, left + 19, top + 19, 0xff34567e);
        GuiSprite.MULTIBLOCK_SLOT.draw(graphics, left, top, 18, 18);
        if (selected || over(left, top, 18, 18)) {
            graphics.fill(left + 1, top + 1, left + 17, top + 17, selected ? 0xffa5daff : 0xffccdcef);
        }
        graphics.renderItem(icon.getDefaultInstance(), left + 1, top + 1);
        if (marked) {
            graphics.pose().pushPose();
            graphics.pose().translate(0, 0, 200);
            graphics.fill(left + 12, top + 12, left + 18, top + 18, dark);
            graphics.fill(left + 13, top + 13, left + 17, top + 17, ACTIVE);
            graphics.pose().popPose();
        }
        area(id, left, top, 18, 18, run, tip);
    }

    void field(GuiGraphics graphics, AETextField field, int left, int top, int width) {
        field.move(new Point(left, top));
        if (field.getTooltipArea().getWidth() != width) {
            field.resize(width, 12);
            field.moveCursorTo(field.getCursorPosition(), true);
        }
        field.render(graphics, mouseX, mouseY, partial);
    }

    int scroll(GuiGraphics graphics, Scrollbar bar, int left, int top, int width, int height, int excess) {
        bar.setRange(0, Math.max(0, excess), 1);
        if (excess <= 0) return 0;
        bar.setHeight(height - 4);
        bar.setPosition(new Point(left + width - 7, top + 2));
        SmallScrollbarTrack.draw(graphics, bar, 0, 0);
        bar.drawForegroundLayer(graphics, bar.getBounds(), new Point(mouseX, mouseY));
        regions.add(new Region(new Rect2i(left, top, width, height), bar));
        return bar.getCurrentScroll();
    }

    void paragraph(GuiGraphics graphics, Scrollbar bar, Component text, int left, int top, int width, int height) {
        int visible = Math.max(1, (height - 6) / 11);
        var lines = font.split(text, width - 12);
        if (lines.size() > visible) lines = font.split(text, width - 22);
        boolean overflow = lines.size() > visible;
        panel(graphics, left, top, width - (overflow ? 10 : 0), height);
        int first = scroll(graphics, bar, left, top, width, height, lines.size() - visible);
        for (int index = 0; index < visible && first + index < lines.size(); index++) {
            graphics.drawString(font, lines.get(first + index), left + 6, top + 5 + index * 11, TEXT, false);
        }
    }

    boolean startDrag(double mouseX, double mouseY, int button) {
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

    void drag(double mouseX, double mouseY, int button, boolean release) {
        if (dragging == null) return;
        var pointer = new Point((int) mouseX, (int) mouseY);
        if (release) {
            dragging.onMouseUp(pointer, button);
            dragging = null;
        } else dragging.onMouseDrag(pointer, button);
    }

    void wheel(double mouseX, double mouseY, double vertical) {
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
