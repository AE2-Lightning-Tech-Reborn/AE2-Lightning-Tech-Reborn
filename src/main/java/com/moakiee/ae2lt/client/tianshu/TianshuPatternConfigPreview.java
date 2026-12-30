package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;

import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.GUI_HEIGHT;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.GUI_WIDTH;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.HEADER_HEIGHT;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.ROW_CONTENT_X_OFFSET;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.ROW_HEIGHT;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.ROW_LEFT;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.ROW_TEXTURE_WIDTH;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.ROW_TEXTURE_X;
import static com.moakiee.ae2lt.client.tianshu.TianshuPatternConfigLayout.VISIBLE_ROWS;

import appeng.api.stacks.AEKey;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import com.lowdragmc.lowdraglib2.gui.LDLibFonts;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.VirtualScrollerView;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvent;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEventDispatcher;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.client.ldlib.LdlibToolbarButton;
import java.util.List;
import java.util.function.IntConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;

/** Mountable processing-pattern content; the owning AE2 page supplies its existing root UI. */
final class TianshuPatternConfigPreview extends UIElement {
    private static final int ICON_LEFT = ROW_LEFT + 2 + ROW_CONTENT_X_OFFSET;
    private static final int HEADER_LEFT = ROW_LEFT + 4 + ROW_CONTENT_X_OFFSET;
    private static final int NAME_LEFT = ROW_LEFT + 22 + ROW_CONTENT_X_OFFSET;
    private static final int ICON_TOP = 4;
    private static final int TEXT_TOP = 8;

    private final VirtualScrollerView<Entry> rows;
    private final int maxScroll;
    private final LdlibIntegerRows scrollbar;
    private final IntConsumer rowChanged;

    TianshuPatternConfigPreview(ScreenStyle screenStyle, int nameWidth, List<Entry> entries,
                               int scrollOffset, IntConsumer rowChanged, Runnable save, Runnable back) {
        this.rowChanged = rowChanged;
        int textColor = screenStyle.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        setAllowHitTest(false);
        setOverflowVisible(true);
        layout(l -> l.width(GUI_WIDTH).height(GUI_HEIGHT));
        var atlas = new LdlibStyleSprite(TianshuPatternConfigLayout.TEXTURE, 256, 256);
        style(s -> s.background(atlas.slice(0, 0, GUI_WIDTH, GUI_HEIGHT)));
        for (int row = 0; row < VISIBLE_ROWS; row++) {
            addChild(LdlibScreens.at(new UIElement().setAllowHitTest(false).style(s -> s.background(
                    atlas.slice(ROW_TEXTURE_X, TianshuPatternConfigLayout.ROW_TEXTURE_Y,
                            ROW_TEXTURE_WIDTH, ROW_HEIGHT))),
                    ROW_TEXTURE_X, TianshuPatternConfigLayout.rowY(row), ROW_TEXTURE_WIDTH, ROW_HEIGHT));
        }
        rows = LdlibScreens.virtualRows(ROW_HEIGHT, entry -> previewRow(entry, textColor, nameWidth));
        // The original fixed-row loop does not clip overhanging models or text.
        rows.style(style -> style.overflowVisible(true));
        rows.verticalContainer.style(style -> style.overflowVisible(true));
        rows.viewPort(view -> view.style(style -> style.overflowVisible(true)));
        rows.viewContainer.style(style -> style.overflowVisible(true));
        addChild(LdlibScreens.at(rows, 0, HEADER_HEIGHT, GUI_WIDTH, ROW_HEIGHT * VISIBLE_ROWS));
        if (entries.isEmpty()) {
            var empty = Component.translatable("ae2lt.tianshu.pattern_config.empty");
            var label = new UIElement().setAllowHitTest(false).style(style -> style.background(
                    (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                        var font = Minecraft.getInstance().font;
                        LDLibFonts.drawText(graphics, font, empty.getVisualOrderText(),
                                x + (GUI_WIDTH - font.width(empty)) / 2, y, textColor, false);
                    }));
            addChild(LdlibScreens.at(label, 0, HEADER_HEIGHT + VISIBLE_ROWS * ROW_HEIGHT / 2 - 4, GUI_WIDTH, 9));
        }
        rows.setItems(entries);
        maxScroll = Math.max(0, entries.size() - VISIBLE_ROWS);
        var bounds = new Rect2i(0, 0, GUI_WIDTH, GUI_HEIGHT);
        LdlibScreens.at(this, screenStyle, bounds, "button_back",
                LdlibToolbarButton.tab(0, 0, Icon.BACK, back, Component.translatable("gui.back")), 0, 0);
        TianshuClosedLoopControls.button(this, screenStyle, bounds, "save",
                () -> Component.translatable("ae2lt.tianshu.pattern_config.done"), save);
        scrollbar = new LdlibIntegerRows(TianshuPatternConfigLayout.SCROLLBAR_HEIGHT);
        var scrollPosition = screenStyle.getWidget("scrollbar").resolve(bounds);
        addChild(LdlibScreens.at(scrollbar, scrollPosition.getX(), scrollPosition.getY(),
                scrollbar.thumbWidth(), TianshuPatternConfigLayout.SCROLLBAR_HEIGHT));
        scrollbar.setRange(0, maxScroll, 2);
        scrollbar.setCurrentScroll(scrollOffset);
        scrollbar.setOnScrollChanged(this::updateRows);
        addEventListener(UIEvents.MOUSE_WHEEL, event -> {
            if (maxScroll > 0) scrollbar.scrollRows(event, 1);
        });
    }

    void syncRows() {
        updateRows();
    }

    int scrollOffset() {
        return scrollbar.getCurrentScroll();
    }

    private void updateRows() {
        int scroll = scrollOffset();
        LdlibScreens.scrollVirtualRows(rows, scroll, maxScroll);
        rowChanged.accept(scroll);
    }

    boolean wheel(double deltaY) {
        // AEBaseScreen sends wheel input only to composites; dispatch once to the mounted content.
        var event = UIEvent.create(UIEvents.MOUSE_WHEEL);
        event.target = this;
        event.deltaY = (float) deltaY;
        UIEventDispatcher.dispatchEvent(event);
        return event.propagationStopped;
    }

    private static UIElement previewRow(Entry entry, int textColor, int nameWidth) {
        var row = new UIElement().setAllowHitTest(false).layout(l -> l.widthPercent(100).height(ROW_HEIGHT));
        switch (entry) {
            case Header header -> LdlibScreens.addLabel(row, header.text(), textColor, HEADER_LEFT, TEXT_TOP,
                    ROW_TEXTURE_X + ROW_TEXTURE_WIDTH - HEADER_LEFT)
                    .textStyle(style -> style.textWrap(TextWrap.NONE));
            case Slot slot -> {
                var icon = LdlibScreens.unadornedItemIcon(slot.key().wrapForDisplayOrFilter());
                row.addChild(LdlibScreens.at(icon, ICON_LEFT, ICON_TOP, 16, 16));
                if (nameWidth > 0) {
                    var label = new UIElement().setAllowHitTest(false).style(style -> style.background(
                            (graphics, mouseX, mouseY, x, y, width, height, ticks) -> {
                                var font = Minecraft.getInstance().font;
                                var name = Language.getInstance().getVisualOrder(
                                        font.substrByWidth(slot.key().getDisplayName(), nameWidth));
                                LDLibFonts.drawText(graphics, font, name, x, y, textColor, false);
                            }));
                    row.addChild(LdlibScreens.at(label, NAME_LEFT, TEXT_TOP, nameWidth,
                            Minecraft.getInstance().font.lineHeight));
                }
            }
        }
        return row;
    }

    sealed interface Entry permits Header, Slot {
    }

    record Header(Component text) implements Entry {
    }

    record Slot(AEKey key) implements Entry {
    }
}
