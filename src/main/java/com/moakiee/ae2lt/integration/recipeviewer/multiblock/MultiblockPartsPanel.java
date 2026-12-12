package com.moakiee.ae2lt.integration.recipeviewer.multiblock;

import static com.moakiee.ae2lt.integration.recipeviewer.multiblock.InteractiveMultiblockPreview.*;
import static com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockPreviewControls.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.moakiee.ae2lt.integration.recipeviewer.multiblock.MultiblockStructureRecipe.Cell;

import appeng.client.gui.Icon;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Rows retain their recipe slot indices when filtering a layer or hiding the shell. */
final class MultiblockPartsPanel {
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
            rules.clear();
            for (Component rule : cell.rules()) {
                rules.addAll(Minecraft.getInstance().font.split(rule, body.w() - 14));
            }
            step = 11;
            capacity = (body.bottom() - rulesTop()) / step;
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
        step = Mth.clamp(body.h() / Math.max(1, rows.size()), 18, 24);
        capacity = body.h() / step;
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
        int count = Math.min(rows.size(), capacity);
        int height = Math.min(body.h(), count * 24);
        int top = body.y() + (index - scroll) * height / count;
        int bottom = body.y() + (index - scroll + 1) * height / count;
        return new Rect(body.x(), top, body.w() - (maxScroll() > 0 ? 6 : 0), bottom - top);
    }

    private Rect slot(int index) {
        if (selected == null) {
            var row = row(index);
            return new Rect(row.x() + 2, row.y() + (row.h() - 18) / 2, 18, 18);
        }
        return index < 0 ? new Rect(body.x() + 4, body.y() + 4, 18, 18)
                : new Rect(body.x() + 4 + index % 5 * 22, body.y() + 59 + index / 5 * 20, 18, 18);
    }

    private boolean allowsAir() {
        return !selected.state().isAir() && selected.alternatives().contains(Blocks.AIR);
    }

    private int rulesTop() {
        int slotCount = alternatives.size() + (allowsAir() ? 1 : 0);
        return body.y() + 63 + (slotCount + 4) / 5 * 20;
    }

    void draw(GuiGraphics g, Font font, double x, double y, Cell hovered, Block isolate, Mode mode, boolean hidden) {
        area.inset(g, SURFACE);
        if (selected == null) {
            String caption = hidden ? "interior" : switch (mode) {
                case FULL -> "materials";
                case UP_TO -> "cumulative";
                case SINGLE -> "layer_materials";
            };
            Icon.VIEW_MODE_STORED.getBlitter().dest(header.x() + 1, header.y()).blit(g);
            g.drawString(font, tr(caption), header.x() + 21, header.y() + 4, INK, false);
            String count = tr("count", total).getString();
            g.drawString(font, count, header.right() - 4 - font.width(count), header.y() + 4, ACTIVE, false);
            if (rows.isEmpty()) {
                body.label(g, font, tr("empty").getString(), MUTED);
            }
            for (int i = scroll; i < Math.min(rows.size(), scroll + capacity); i++) {
                Row entry = rows.get(i);
                Rect row = row(i);
                boolean active = entry.block() == isolate || hovered != null && hovered.state().is(entry.block());
                int bg = row.contains(x, y) || active ? SELECTED : i % 2 == 0 ? SURFACE : 0xFFD8DAE5;
                row.fill(g, bg);
                if (active) g.fill(row.x(), row.y(), row.x() + 2, row.bottom(), ACTIVE);
                Rect icon = slot(i);
                slots.drawMaterialSlot(g, entry.slot(), icon.x(), icon.y());
                String qty = tr("count", entry.count()).getString();
                int right = row.right() - 4 - font.width(qty);
                int textY = icon.y() + 5;
                drawFit(g, font, name(entry.block()), row.x() + 24, textY, right - row.x() - 26, INK);
                g.drawString(font, qty, right, textY, ACTIVE, false);
            }
        } else {
            drawDetails(g, font);
        }
        if (maxScroll() > 0) {
            Rect track = track();
            track.fill(g, 0xFFB1B5CB);
            int length = Math.max(8, track.h() * capacity / (capacity + maxScroll()));
            int top = track.y() + (track.h() - length) * scroll / maxScroll();
            g.fill(track.x() + 1, top, track.right() - 1, top + length, ACTIVE);
        }
    }

    private void drawDetails(GuiGraphics g, Font font) {
        int x = body.x() + 4;
        int y = body.y();
        Icon.BACK.getBlitter().dest(header.x() + 1, header.y()).blit(g);
        g.drawString(font, tr("materials"), header.x() + 21, header.y() + 4, ACCENT, false);
        String details = tr("details").getString();
        g.drawString(font, details, header.right() - 4 - font.width(details), header.y() + 4, INK, false);
        Block block = selected.state().getBlock();
        if (selected.state().isAir()) {
            slot(-1).label(g, font, "+", ACTIVE);
        } else {
            slots.drawSelectedBlockSlot(g, block, slot(-1).x(), slot(-1).y());
        }
        drawFit(g, font, selected.state().isAir() ? tr("air").getString() : name(block), x + 22, y + 4, body.w() - 29, INK);
        drawFit(g, font, selected.role().getString(), x + 22, y + 15, body.w() - 29, MUTED);
        g.drawString(font, position(selected), x, y + 29, ACTIVE, false);
        g.fill(x, y + 41, body.right() - 4, y + 42, 0xFFAFB6D2);
        boolean fixed = alternatives.isEmpty() && !allowsAir();
        g.drawString(font, tr(fixed ? "fixed" : "replacements"), x, y + 46, INK, false);
        for (int i = 0; i < alternatives.size(); i++) {
            var rect = slot(i);
            slots.drawAlternativeSlot(g, i, alternatives.get(i), rect.x(), rect.y());
        }
        if (allowsAir()) {
            Rect air = slot(alternatives.size());
            air.inset(g, PANEL);
            air.label(g, font, "-", MUTED);
        }
        for (int i = scroll; i < Math.min(rules.size(), scroll + capacity); i++) {
            g.drawString(font, rules.get(i), x, rulesTop() + (i - scroll) * step, MUTED, false);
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
                if (slot(i).contains(x, y)) return Optional.of(new SlotReference(SlotKind.ALTERNATIVE, i));
            }
        }
        return Optional.empty();
    }

    List<Component> tooltip(double x, double y) {
        if (selected != null) {
            if (allowsAir() && slot(alternatives.size()).contains(x, y)) return List.of(tr("air"));
            if (body.contains(x, y) && y < body.y() + 40) return List.of(selected.role(), position(selected));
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
        return Math.max(0, (selected == null ? rows.size() : rules.size()) - capacity);
    }

    private Rect track() {
        int start = selected == null ? body.y() : rulesTop();
        return new Rect(body.right() - 6, start, 6, body.bottom() - start);
    }

    boolean scrollTo(double x, double y) {
        Rect track = track();
        if (maxScroll() == 0 || !track.contains(x, y)) return false;
        scroll = (int) Math.round((y - track.y()) * maxScroll() / track.h());
        return true;
    }

    boolean scroll(double x, double y, double delta) {
        if (!body.contains(x, y)) return false;
        scroll = Mth.clamp(scroll + (delta > 0 ? -1 : 1), 0, maxScroll());
        return true;
    }
}
