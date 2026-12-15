package com.moakiee.ae2lt.client.tianshu;

import appeng.client.Point;
import appeng.client.gui.AEBaseScreen;
import appeng.client.gui.widgets.AE2Button;
import appeng.client.gui.widgets.AETextField;
import appeng.client.gui.widgets.Scrollbar;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.config.UploadAliasRecords;
import com.moakiee.ae2lt.config.UploadAliasClipboard;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public final class TianshuUploadAliasManagementScreen<M extends MEStorageMenu> extends TianshuUploadAliasScreen<M> {
    private static final Identifier LIST_TEXTURE = Identifier.fromNamespaceAndPath(
            "ae2lt", "textures/gui/wireless_overloaded_selection.png");
    private static final int LIST_LEFT = 10;
    private static final int CELL_PADDING = 6;
    private final AETextField search;
    private final Scrollbar scroll;
    private final AE2Button add, edit, delete, clear, importAliases, exportAliases, autoUpload;
    private final String currentSource, currentAlias;
    private List<UploadAliasRecords.Entry> all = List.of(), filtered = List.of();
    private String selected;
    private Component status = Component.empty();
    private int rows, rowHeight = 24, listTop = 60;
    private long lastClick;

    public TianshuUploadAliasManagementScreen(AEBaseScreen<M> parent, String source, String alias) {
        super(parent, "/screens/tianshu_upload_aliases.json", "title");
        ((com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu) menu).cancelPendingClientUpload();
        currentSource = source;
        currentAlias = alias;
        selected = UploadAliasRecords.normalize(source);
        search = widgets.addTextField("search");
        search.setMaxLength(256);
        search.setPlaceholder(text("search"));
        scroll = widgets.addScrollBar("scrollbar", Scrollbar.SMALL);
        add = widgets.addButton("add", text("add"), () -> openEditor(null));
        edit = widgets.addButton("edit", text("edit"), () -> openEditor(selection()));
        delete = widgets.addButton("delete", text("delete"), this::deleteSelected);
        clear = new AE2Button(Component.literal("×"), button -> search.setValue("")) {
            @Override
            protected void renderButtonText(GuiGraphicsExtractor g, net.minecraft.client.gui.Font font,
                                            int padding, int color, int yOffset) {
                g.pose().pushMatrix();
                g.pose().translate(0, 1);
                super.renderButtonText(g, font, padding, color, yOffset);
                g.pose().popMatrix();
            }
        };
        widgets.add("clear", clear);
        importAliases = widgets.addButton("importAliases", text("import"), this::importFromClipboard);
        exportAliases = widgets.addButton("exportAliases", text("export"), this::exportToClipboard);
        autoUpload = widgets.addButton("autoUpload", autoUploadLabel(), this::cycleAutoUpload);
        autoUpload.setTooltip(Tooltip.create(text("auto_mode_help")));
        clear.setTooltip(Tooltip.create(text("clear_search")));
        search.setResponder(value -> { filter(); revealSelection(); });
        refresh();
        if (!source.isBlank() && selection() == null) status = text("unconfigured");
    }

    @Override
    protected int preferredHeight() { return 296; }

    @Override
    protected int preferredWidth() { return 254; }

    private Component autoUploadLabel() {
        return text("auto_mode", text("auto_mode."
                + AE2LTClientConfig.uploadMatchMode().name().toLowerCase(Locale.ROOT)));
    }

    private void cycleAutoUpload() {
        if (AE2LTClientConfig.setUploadMatchMode(AE2LTClientConfig.uploadMatchMode().next())) {
            autoUpload.setMessage(autoUploadLabel());
        } else {
            status = text("save_failed");
        }
    }

    private void exportToClipboard() {
        try {
            minecraft.keyboardHandler.setClipboard(UploadAliasClipboard.exportAliases(all));
            status = text("exported", all.size());
        } catch (RuntimeException invalid) { status = text("export_failed"); }
    }

    private void importFromClipboard() {
        final List<UploadAliasRecords.Entry> incoming;
        try { incoming = UploadAliasClipboard.parse(minecraft.keyboardHandler.getClipboard()); }
        catch (IllegalArgumentException invalid) { status = text("import_invalid"); return; }
        if (incoming.isEmpty()) { status = text("import_empty"); return; }
        long replacements = incoming.stream().filter(entry -> {
            String previous = AE2LTClientConfig.findUploadAlias(entry.source());
            return previous != null && !previous.equals(entry.alias());
        }).count();
        Runnable apply = () -> {
            if (!AE2LTClientConfig.importUploadAliases(incoming)) { status = text("save_failed"); return; }
            refresh();
            status = text("imported", incoming.size());
            revealSelection();
        };
        if (replacements > 0) switchToScreen(new TianshuUploadAliasConfirmScreen<>(this,
                text("import_replace_confirm", incoming.size(), replacements), "import", apply));
        else apply.run();
    }

    @Override
    protected void init() {
        super.init();
        boolean compact = imageHeight < 206;
        listTop = compact ? 54 : 60;
        rowHeight = compact ? 20 : 24;
        rows = Math.max(0, (imageHeight - listTop - 108) / rowHeight);
        int searchY = compact ? 24 : 28;
        place(search, 10, searchY, imageWidth - 38);
        place(clear, imageWidth - 23, searchY, 12);
        clear.setHeight(12);
        int buttonWidth = (imageWidth - 32) / 3;
        place(add, 10, imageHeight - 80, buttonWidth);
        place(edit, 16 + buttonWidth, imageHeight - 80, buttonWidth);
        place(delete, 22 + buttonWidth * 2, imageHeight - 80, imageWidth - 32 - buttonWidth * 2);
        int half = (imageWidth - 26) / 2;
        place(importAliases, 10, imageHeight - 54, half);
        place(exportAliases, 16 + half, imageHeight - 54, imageWidth - 26 - half);
        place(autoUpload, 10, imageHeight - 28, imageWidth - 20);
        autoUpload.setMessage(autoUploadLabel());
        scroll.setPosition(new Point(imageWidth - 18, listTop));
        scroll.setHeight(Math.max(15, rows * rowHeight));
        scroll.setVisible(rows > 0);
        filter();
        revealSelection();
    }

    private UploadAliasRecords.Entry selection() {
        return all.stream().filter(e -> e.source().equals(selected)).findFirst().orElse(null);
    }

    private void refresh() { all = AE2LTClientConfig.uploadAliases(); filter(); }

    private void filter() {
        String query = search.getValue().strip().toLowerCase(Locale.ROOT);
        filtered = all.stream().filter(e -> e.source().contains(query)
                || e.alias().toLowerCase(Locale.ROOT).contains(query)).toList();
        scroll.setRange(0, Math.max(0, filtered.size() - Math.max(1, rows)), 1);
        boolean available = filtered.stream().anyMatch(e -> e.source().equals(selected));
        edit.active = delete.active = available;
        edit.setTooltip(available ? null : Tooltip.create(text("select_first")));
        delete.setTooltip(available ? null : Tooltip.create(text("select_first")));
    }

    private void revealSelection() {
        for (int i = 0; i < filtered.size(); i++) {
            if (!filtered.get(i).source().equals(selected)) continue;
            int top = scroll.getCurrentScroll();
            if (i < top) scroll.setCurrentScroll(i);
            else if (i >= top + rows) scroll.setCurrentScroll(i - rows + 1);
            return;
        }
    }

    private void openEditor(UploadAliasRecords.Entry entry) {
        switchToScreen(new TianshuUploadAliasEditScreen<>(this, entry,
                entry == null ? currentSource : entry.source(), entry == null ? currentAlias : entry.alias(), this::saved));
    }

    void saved(String source) {
        selected = source;
        refresh();
        boolean hidden = filtered.stream().noneMatch(e -> e.source().equals(source));
        if (hidden) search.setValue("");
        status = text(hidden ? "saved_search_cleared" : "saved");
        revealSelection();
    }

    private void deleteSelected() {
        var entry = selection();
        if (entry == null) return;
        switchToScreen(new TianshuUploadAliasConfirmScreen<>(this,
                text("delete_confirm", entry.source(), entry.alias()), "delete", () -> {
                    int index = filtered.indexOf(entry);
                    if (!AE2LTClientConfig.removeUploadAlias(entry.source())) { status = text("save_failed"); return; }
                    selected = "";
                    refresh();
                    if (!filtered.isEmpty()) selected = filtered.get(Math.max(0, Math.min(index, filtered.size() - 1))).source();
                    filter();
                    status = text("deleted");
                }));
    }

    private int hovered(double x, double y) {
        int row = (int) ((y - topPos - listTop) / rowHeight);
        if (x < leftPos + LIST_LEFT || x >= leftPos + listRight() || y < topPos + listTop || row >= rows) return -1;
        int index = scroll.getCurrentScroll() + row;
        return index < filtered.size() ? index : -1;
    }

    @Override
    public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
            double x = event.x(), y = event.y();
            int button = event.button();
        int index = hovered(x, y);
        if (button == com.mojang.blaze3d.platform.InputConstants.MOUSE_BUTTON_LEFT && index >= 0) {
            String source = filtered.get(index).source();
            long now = net.minecraft.util.Util.getMillis();
            boolean twice = source.equals(selected) && now - lastClick < 250;
            selected = source;
            setFocused(null);
            lastClick = now;
            filter();
            if (twice) openEditor(selection());
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
        int key = event.key(), scan = event.scancode(), modifiers = event.modifiers();
        if (!search.isFocused() && !filtered.isEmpty()) {
            if (key == com.mojang.blaze3d.platform.InputConstants.KEY_UP || key == com.mojang.blaze3d.platform.InputConstants.KEY_DOWN) {
                int index = filtered.indexOf(selection());
                int direction = key == com.mojang.blaze3d.platform.InputConstants.KEY_UP ? -1 : 1;
                selected = filtered.get(Math.max(0, Math.min(filtered.size() - 1, index + direction))).source();
                filter();
                revealSelection();
                return true;
            }
            if (key == com.mojang.blaze3d.platform.InputConstants.KEY_RETURN && edit.active) { openEditor(selection()); return true; }
        }
        return super.keyPressed(event);
    }

    @Override
    public void drawFG(GuiGraphicsExtractor g, int x, int y, int mx, int my) {
        super.drawFG(g, x, y, mx, my);
        int split = LIST_LEFT + (listRight() - LIST_LEFT) * 55 / 100;
        g.text(font, clipped(text("source").getString(), split - LIST_LEFT - CELL_PADDING * 2),
                LIST_LEFT + CELL_PADDING, listTop - 14, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        g.text(font, clipped(text("alias").getString(), listRight() - split - CELL_PADDING * 2),
                split + CELL_PADDING, listTop - 14, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        if (filtered.isEmpty() && rows > 0) {
            g.textWithWordWrap(font, text(all.isEmpty() ? "empty" : "no_results"),
                    LIST_LEFT + CELL_PADDING, listTop + 7, listRight() - LIST_LEFT - CELL_PADDING * 2, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB());
        }
        for (int row = 0; row < rows; row++) {
            int index = scroll.getCurrentScroll() + row;
            if (index >= filtered.size()) break;
            int top = listTop + row * rowHeight;
            var entry = filtered.get(index);
            boolean selectedRow = entry.source().equals(selected);
            boolean highlighted = selectedRow || index == hovered(mx, my);
            if (highlighted) {
                g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, LIST_TEXTURE, LIST_LEFT + 1, top, listRight() - LIST_LEFT - 2, rowHeight,
                        1, 233, 204, 22, 256, 256);
            }
            if (selectedRow) g.fill(LIST_LEFT + 1, top + 2, LIST_LEFT + 3, top + rowHeight - 2, 0xff1864ab);
            int textY = top + (rowHeight - font.lineHeight) / 2;
            g.text(font, clipped(entry.source(), split - LIST_LEFT - CELL_PADDING * 2),
                    LIST_LEFT + CELL_PADDING, textY, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
            g.text(font, clipped(entry.alias(), listRight() - split - CELL_PADDING * 2),
                    split + CELL_PADDING, textY, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        }
        g.text(font, clipped(text("count", filtered.size(), all.size()).getString(), imageWidth - 16),
                10, imageHeight - 105, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
        g.text(font, clipped(status.getString(), imageWidth - 20), 10, imageHeight - 93, style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB(), false);
    }

    private int listRight() { return imageWidth - 24; }

    @Override
    public void drawBG(GuiGraphicsExtractor g, int x, int y, int mx, int my, float partialTicks) {
        super.drawBG(g, x, y, mx, my, partialTicks);
        if (rows == 0) return;
        int listHeight = scroll.getBounds().getHeight();
        drawRecess(g, x + LIST_LEFT, y + listTop - 1, listRight() - LIST_LEFT, listHeight + 2);
        SmallScrollbarTrack.draw(g, scroll, x, y);
    }

    /** Use the controller's recessed panel, preserving its one-pixel rim at every size. */
    private void drawRecess(GuiGraphicsExtractor g, int x, int y, int width, int height) {
        int[] sourceX = {8, 9, 187, 188};
        int[] sourceY = {38, 39, 111, 112};
        int[] targetX = {x, x + 1, x + width - 1, x + width};
        int[] targetY = {y, y + 1, y + height - 1, y + height};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                g.blit(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED, PANEL_TEXTURE, targetX[column], targetY[row],
                        targetX[column + 1] - targetX[column], targetY[row + 1] - targetY[row],
                        sourceX[column], sourceY[row], sourceX[column + 1] - sourceX[column],
                        sourceY[row + 1] - sourceY[row], 256, 256);
            }
        }
    }

    @Override
    protected void extractTooltip(GuiGraphicsExtractor g, int mx, int my) {
        super.extractTooltip(g, mx, my);
        int index = hovered(mx, my);
        if (index >= 0) {
            var e = filtered.get(index);
            var lines = new java.util.ArrayList<Component>();
            lines.add(Component.literal(e.source()));
            lines.add(Component.literal(e.alias()));
            if (e.occurrences() > 1) lines.add(text("duplicates", e.occurrences()));
            drawTooltip(g, mx, my, lines);
        }
    }
}
