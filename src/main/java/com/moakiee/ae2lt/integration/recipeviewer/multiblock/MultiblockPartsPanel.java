package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import static com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview.*;
import static com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewControls.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;

import appeng.util.Icon;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Rows retain their recipe slot indices when filtering a layer or hiding the shell. */
final class MultiblockPartsPanel {
    private static final int LIST_PAD_Y = 2;
    private static final int SCROLLBAR_W = 5;
    private static final int SCROLLBAR_GAP = 1;
    private static final int DETAIL_CARD_H = 37;
    private static final int DETAIL_ALT_COLS = 5;
    private static final int DETAIL_ALT_Y = 52;
    private static final int DETAIL_ALT_STRIDE_X = 23;
    private static final int DETAIL_ALT_STRIDE_Y = 20;
    private static final int RULE_LINE_H = 10;

    private record Row(int slot, Block block, int count) {}

    private final MultiblockStructureRecipe recipe;
    private final SlotDelegate slots;
    private final Rect area;
    private final Rect header;
    private final Rect body;
    private final List<Row> rows = new ArrayList<>();
    private final List<FormattedCharSequence> rules = new ArrayList<>();
    private Cell selected;
    private List<Block> alternatives = List.of();
    private int total;
    private int scroll;
    private int step;
    private int capacity;

    MultiblockPartsPanel(MultiblockStructureRecipe recipe, SlotDelegate slots, Rect area) {
        this.recipe = recipe;
        this.slots = slots;
        this.area = area;
        header = new Rect(area.x(), 4, area.w(), 16);
        body = new Rect(area.x() + 1, area.y() + 1, area.w() - 2, area.h() - 2);
    }

    void update(List<Cell> visible, Cell cell) {
        scroll = 0;
        selected = cell;
        if (cell != null) {
            alternatives = cell.alternatives().stream()
                    .filter(block -> block != Blocks.AIR && !cell.state().is(block))
                    .limit(slots.alternativeSlotCount()).toList();
            step = RULE_LINE_H;
            capacity = Math.max(0, (body.bottom() - LIST_PAD_Y - rulesTop()) / step);
            rebuildRules(cell, body.w() - 10);
            if (capacity > 0 && rules.size() > capacity) {
                rebuildRules(cell, body.w() - 10 - SCROLLBAR_W - SCROLLBAR_GAP);
            }
            return;
        }
        total = 0;
        rows.clear();
        for (int i = 0; i < slots.materialSlotCount(); i++) {
            Block block = recipe.materials().get(i).block();
            int count = 0;
            for (Cell c : visible) {
                if (c.state().is(block)) count++;
            }
            if (count > 0) {
                rows.add(new Row(i, block, count));
                total += count;
            }
        }
        int usableH = body.h() - LIST_PAD_Y * 2;
        step = rows.size() * 22 <= usableH ? 22 : 21;
        capacity = Math.max(1, usableH / step);
    }

    private void rebuildRules(Cell cell, int maxWidth) {
        rules.clear();
        Font font = Minecraft.getInstance().font;
        int width = Math.max(24, maxWidth);
        for (int i = 0; i < cell.rules().size(); i++) {
            if (i > 0) {
                rules.add(FormattedCharSequence.EMPTY);
            }
            Component rule = cell.rules().get(i);
            String text = rule.getString();
            if (containsCjk(text)) {
                wrapCjk(font, text, rule.getStyle(), width, rules);
            } else {
                rules.addAll(font.split(rule, width));
            }
        }
    }

    private static boolean containsCjk(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c >= 0x4E00 && c <= 0x9FFF) {
                return true;
            }
        }
        return false;
    }

    private static void wrapCjk(
            Font font,
            String text,
            net.minecraft.network.chat.Style style,
            int maxWidth,
            List<FormattedCharSequence> out) {
        int start = 0;
        int len = text.length();
        while (start < len) {
            while (start < len && text.charAt(start) == ' ') {
                start++;
            }
            if (start >= len) {
                break;
            }
            String remaining = text.substring(start);
            String slice = font.plainSubstrByWidth(remaining, maxWidth);
            if (slice.isEmpty()) {
                slice = remaining.substring(0, 1);
            }
            int end = start + slice.length();
            // Avoid starting the next line with closing/separating punctuation or splitting an ASCII token mid-word.
            if (end < len && isAsciiWord(text.charAt(end - 1)) && isAsciiWord(text.charAt(end))) {
                int cut = end - 1;
                while (cut > start && isAsciiWord(text.charAt(cut - 1))) {
                    cut--;
                }
                if (cut > start) {
                    end = cut;
                }
            } else if (end < len && isLineStartForbidden(text.charAt(end)) && end - start > 2) {
                end--;
            }
            String line = text.substring(start, end).stripTrailing();
            out.add(FormattedCharSequence.forward(line, style));
            start = end;
        }
    }

    private static boolean isAsciiWord(char c) {
        return (c >= '0' && c <= '9') || (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z');
    }

    private static boolean isLineStartForbidden(char c) {
        return "，。；、：！？）】》.,;:!?)".indexOf(c) >= 0;
    }

    String name(Block block) {
        String full = block.getName().getString();
        String title = recipe.title().getString();
        if (full.startsWith(title) && full.length() > title.length()) {
            return full.substring(title.length()).stripLeading();
        }
        return full;
    }

    private Rect row(int index) {
        int top = body.y() + LIST_PAD_Y + (index - scroll) * step;
        int width = body.w() - (maxScroll() > 0 ? SCROLLBAR_W + SCROLLBAR_GAP + 1 : 0);
        return new Rect(body.x(), top, width, step);
    }

    private Rect slot(int index) {
        if (selected == null) {
            var row = row(index);
            return new Rect(row.x() + 3, row.y() + (row.h() - 1 - 18) / 2, 18, 18);
        }
        return index < 0 ? new Rect(body.x() + 5, body.y() + 4, 18, 18)
                : new Rect(
                        body.x() + 5 + (index % DETAIL_ALT_COLS) * DETAIL_ALT_STRIDE_X,
                        body.y() + DETAIL_ALT_Y + (index / DETAIL_ALT_COLS) * DETAIL_ALT_STRIDE_Y,
                        18,
                        18);
    }

    private boolean allowsAir() {
        return !selected.state().isAir() && selected.alternatives().contains(Blocks.AIR);
    }

    private int rulesTop() {
        int slotCount = alternatives.size() + (allowsAir() ? 1 : 0);
        if (slotCount == 0) {
            return body.y() + 53;
        }
        int rowCount = (slotCount + DETAIL_ALT_COLS - 1) / DETAIL_ALT_COLS;
        return body.y() + DETAIL_ALT_Y + rowCount * DETAIL_ALT_STRIDE_Y + 4;
    }

    void draw(GuiGraphicsExtractor g, Font font, double x, double y, Cell hovered, Block isolate, Mode mode, boolean hidden) {
        area.draw(g, GuiSprite.MULTIBLOCK_PARTS);
        if (selected == null) {
            drawListHeader(g, font, mode, hidden);
        } else {
            drawDetailsHeader(g, font, x, y);
        }
        enableLocalScissor(g, body.x(), body.y(), body.right(), body.bottom());
        try {
            if (selected == null) {
                drawListBody(g, font, x, y, hovered, isolate);
            } else {
                drawDetailsBody(g, font);
            }
            if (maxScroll() > 0 && capacity > 0) {
                Rect track = track();
                track.draw(g, GuiSprite.MULTIBLOCK_TRACK);
                int totalItems = selected == null ? rows.size() : rules.size();
                int length = Math.max(10, track.h() * capacity / totalItems);
                int top = track.y() + (track.h() - length) * scroll / maxScroll();
                var thumb = track.contains(x, y) ? GuiSprite.MULTIBLOCK_THUMB_HOVER : GuiSprite.MULTIBLOCK_THUMB;
                thumb.draw(g, track.x() + 1, top, track.w() - 2, length);
            }
        } finally {
            g.disableScissor();
        }
    }

    private void drawListHeader(GuiGraphicsExtractor g, Font font, Mode mode, boolean hidden) {
        String caption = hidden ? "interior" : switch (mode) {
            case FULL -> "materials";
            case UP_TO -> "cumulative";
            case SINGLE -> "layer_materials";
        };
        appeng.client.gui.style.Blitter.icon(Icon.VIEW_MODE_STORED).dest(header.x(), header.y()).blit(g);
        String count = tr("count", total).getString();
        Rect countBadge = rightBadge(font, count, header.right(), header.y() + 2, 12);
        countBadge.badge(g, font, count, ACTIVE);
        int titleX = header.x() + 18;
        drawFit(g, font, tr(caption).getString(), titleX, header.y() + 4, countBadge.x() - titleX - 4, INK);
    }

    private void drawListBody(GuiGraphicsExtractor g, Font font, double x, double y, Cell hovered, Block isolate) {
        if (rows.isEmpty()) {
            body.label(g, font, tr("empty").getString(), MUTED);
            return;
        }
        int end = Math.min(rows.size(), scroll + capacity);
        for (int i = scroll; i < end; i++) {
            Row entry = rows.get(i);
            Rect row = row(i);
            boolean isolated = entry.block() == isolate;
            boolean active = isolated || hovered != null && hovered.state().is(entry.block());
            row.draw(g, active ? GuiSprite.MULTIBLOCK_SELECTED : row.contains(x, y) ? GuiSprite.MULTIBLOCK_HOVER
                    : i % 2 == 0 ? GuiSprite.MULTIBLOCK_ROW : GuiSprite.MULTIBLOCK_ALTERNATE);
            if (active) {
                GuiSprite.COMMON_ACCENT_BLUE.draw(g, row.x(), row.y(), 2, row.h() - 1);
            }
            if (i < end - 1) {
                GuiSprite.COMMON_DIVIDER.draw(g, row.x() + 2, row.bottom() - 1, row.w() - 4, 1);
            }
            Rect icon = slot(i);
            slots.drawMaterialSlot(g, entry.slot(), icon.x(), icon.y());
            String qty = tr("count", entry.count()).getString();
            int qtyX = row.right() - 4 - font.width(qty);
            int textY = icon.y() + 5;
            drawFit(g, font, name(entry.block()), row.x() + 24, textY, qtyX - (row.x() + 24) - 4,
                    isolated ? ACCENT : INK);
            g.text(font, qty, qtyX, textY, textColor(isolated ? ACCENT : ACTIVE), false);
        }
    }

    private void drawDetailsHeader(GuiGraphicsExtractor g, Font font, double x, double y) {
        String backLabel = tr("materials").getString();
        String details = tr("details").getString();
        int detailsX = header.right() - font.width(details) - 1;
        int backW = Math.min(detailsX - header.x() - 4, 18 + font.width(backLabel) + 5);
        Rect backRect = new Rect(header.x(), header.y(), Math.max(20, backW), header.h());
        boolean hoverBack = header.contains(x, y);
        backRect.draw(g, hoverBack ? GuiSprite.MULTIBLOCK_BADGE_HOVER : GuiSprite.MULTIBLOCK_BADGE);
        appeng.client.gui.style.Blitter.icon(Icon.BACK).dest(backRect.x() + 1, backRect.y()).blit(g);
        drawFit(g, font, backLabel, backRect.x() + 17, backRect.y() + 4, backRect.w() - 20, ACCENT);
        g.text(font, details, detailsX, header.y() + 4, textColor(MUTED), false);
    }

    private void drawDetailsBody(GuiGraphicsExtractor g, Font font) {
        int padX = body.x() + 5;
        int topY = body.y();
        GuiSprite.MULTIBLOCK_HEADER.draw(g, body.x(), topY, body.w(), DETAIL_CARD_H);
        GuiSprite.COMMON_DIVIDER.draw(g, body.x(), topY + DETAIL_CARD_H, body.w(), 1);

        Block block = selected.state().getBlock();
        Rect mainSlot = slot(-1);
        if (selected.state().isAir()) {
            mainSlot.draw(g, GuiSprite.COMMON_SLOT);
            mainSlot.label(g, font, "+", ACCENT);
        } else {
            slots.drawSelectedBlockSlot(g, block, mainSlot.x(), mainSlot.y());
        }
        int textX = mainSlot.right() + 4;
        int textW = body.right() - 5 - textX;
        drawFit(g, font, selected.state().isAir() ? tr("air").getString() : name(block), textX, topY + 4, textW, INK);
        drawFit(g, font, selected.role().getString(), textX, topY + 14, textW, MUTED);
        drawFit(g, font, position(selected).getString(), padX, topY + 26, body.w() - 10, ACCENT);

        boolean fixed = alternatives.isEmpty() && !allowsAir();
        g.text(font, tr(fixed ? "fixed" : "replacements"), padX, topY + 41, textColor(fixed ? MUTED : INK), false);
        for (int i = 0; i < alternatives.size(); i++) {
            var rect = slot(i);
            if (rect.bottom() <= body.bottom()) {
                slots.drawAlternativeSlot(g, i, alternatives.get(i), rect.x(), rect.y());
            }
        }
        if (allowsAir()) {
            Rect air = slot(alternatives.size());
            if (air.bottom() <= body.bottom()) {
                air.draw(g, GuiSprite.COMMON_SLOT);
                air.label(g, font, "+", ACCENT);
            }
        }
        if (capacity <= 0) {
            return;
        }
        int ruleY = rulesTop();
        if (!fixed && !rules.isEmpty()) {
            GuiSprite.COMMON_DIVIDER.draw(g, padX, ruleY - 3, body.right() - 5 - padX, 1);
        }
        for (int i = scroll; i < Math.min(rules.size(), scroll + capacity); i++) {
            g.text(font, rules.get(i), padX, ruleY + (i - scroll) * step, textColor(MUTED), false);
        }
    }

    private int rowAt(double x, double y) {
        if (selected == null && body.contains(x, y)) {
            for (int i = scroll; i < Math.min(rows.size(), scroll + capacity); i++) {
                if (row(i).contains(x, y)) return i;
            }
        }
        return -1;
    }

    Block materialAt(double x, double y) {
        int index = rowAt(x, y);
        return index < 0 ? null : rows.get(index).block();
    }

    boolean backAt(double x, double y) {
        return selected != null && header.contains(x, y);
    }

    Optional<SlotReference> slotAt(double x, double y) {
        if (!body.contains(x, y)) {
            return Optional.empty();
        }
        if (selected == null) {
            int index = rowAt(x, y);
            if (index >= 0 && slot(index).contains(x, y)) {
                return Optional.of(new SlotReference(SlotKind.MATERIAL, rows.get(index).slot()));
            }
        } else {
            if (!selected.state().isAir() && slot(-1).contains(x, y)) {
                return Optional.of(new SlotReference(SlotKind.SELECTED, 0));
            }
            for (int i = 0; i < alternatives.size(); i++) {
                Rect rect = slot(i);
                if (rect.bottom() <= body.bottom() && rect.contains(x, y)) {
                    return Optional.of(new SlotReference(SlotKind.ALTERNATIVE, i));
                }
            }
        }
        return Optional.empty();
    }

    List<Component> tooltip(double x, double y) {
        if (!body.contains(x, y)) {
            return List.of();
        }
        if (selected != null) {
            Rect air = allowsAir() ? slot(alternatives.size()) : null;
            if (air != null && air.bottom() <= body.bottom() && air.contains(x, y)) return List.of(tr("air"));
            if (y < body.y() + DETAIL_CARD_H) {
                Component title = selected.state().isAir() ? tr("air") : selected.state().getBlock().getName();
                return List.of(title, selected.role().copy().withStyle(ChatFormatting.AQUA), position(selected));
            }
        } else {
            int index = rowAt(x, y);
            if (index >= 0 && !slot(index).contains(x, y)) {
                var row = rows.get(index);
                return List.of(row.block().getName(), tr("subtotal", row.count(), recipe.materials().get(row.slot()).count()),
                        tr("tooltip.locate").withStyle(ChatFormatting.GRAY));
            }
        }
        return List.of();
    }

    private int maxScroll() {
        return capacity <= 0 ? 0 : Math.max(0, (selected == null ? rows.size() : rules.size()) - capacity);
    }

    private Rect track() {
        int start = selected == null ? body.y() + LIST_PAD_Y : rulesTop();
        return new Rect(body.right() - SCROLLBAR_W - 1, start, SCROLLBAR_W, Math.max(8, body.bottom() - LIST_PAD_Y - start));
    }

    boolean scrollTo(double x, double y) {
        Rect track = track();
        if (maxScroll() == 0 || !track.contains(x, y)) return false;
        scroll = Mth.clamp((int) Math.round((y - track.y()) * maxScroll() / track.h()), 0, maxScroll());
        return true;
    }

    boolean scroll(double x, double y, double delta) {
        if (!body.contains(x, y)) return false;
        scroll = Mth.clamp(scroll + (delta > 0 ? -1 : 1), 0, maxScroll());
        return true;
    }
}
