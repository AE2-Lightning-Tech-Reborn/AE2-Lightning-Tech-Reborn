package com.moakiee.ae2lt.client.tianshu;

import appeng.client.gui.AEBaseScreen;
import com.lowdragmc.lowdraglib2.gui.texture.ColorRectTexture;
import com.lowdragmc.lowdraglib2.gui.texture.IGuiTexture;
import com.lowdragmc.lowdraglib2.gui.ui.UIElement;
import com.lowdragmc.lowdraglib2.gui.ui.data.TextWrap;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Button;
import com.lowdragmc.lowdraglib2.gui.ui.elements.Label;
import com.lowdragmc.lowdraglib2.gui.ui.elements.TextField;
import com.lowdragmc.lowdraglib2.gui.ui.event.UIEvents;
import com.moakiee.ae2lt.client.ldlib.LdlibScreens;
import appeng.menu.me.common.MEStorageMenu;
import appeng.client.gui.style.PaletteColor;
import com.moakiee.ae2lt.client.widgets.SmallScrollbarTrack;
import com.moakiee.ae2lt.client.ldlib.LdlibIntegerRows;
import com.moakiee.ae2lt.client.ldlib.LdlibStyleSprite;
import com.moakiee.ae2lt.config.AE2LTClientConfig;
import com.moakiee.ae2lt.config.UploadAliasRecords;
import com.moakiee.ae2lt.config.UploadAliasClipboard;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

public final class TianshuUploadAliasManagementScreen<M extends MEStorageMenu> extends TianshuUploadAliasScreen<M> {
    private static final LdlibStyleSprite LIST_ATLAS = new LdlibStyleSprite(ResourceLocation.fromNamespaceAndPath(
            "ae2lt", "textures/gui/wireless_overloaded_selection.png"), 256, 256);
    private static final IGuiTexture ROW_HIGHLIGHT = LIST_ATLAS.slice(1, 233, 204, 22);
    private static final ColorRectTexture SELECTION_BAR = new ColorRectTexture(0xFF1864AB);
    private static final int LIST_LEFT = 10;
    private static final int CELL_PADDING = 6;
    private final TextField search;
    private final LdlibIntegerRows scroll;
    private final Button add, edit, delete, clear, importAliases, exportAliases, autoUpload;
    private final String currentSource, currentAlias;
    private List<UploadAliasRecords.Entry> all = List.of(), filtered = List.of();
    private String selected;
    private Component status = Component.empty();
    private int rows, rowHeight = 24, listTop = 60;
    private long lastClick;
    private RowView[] rowViews = new RowView[0];
    private Label emptyLabel, countLabel, statusLabel;
    private int sourceWidth, aliasWidth;

    private record RowView(UIElement root, UIElement selectionBar, Label source, Label alias) {}

    public TianshuUploadAliasManagementScreen(AEBaseScreen<M> parent, String source, String alias) {
        super(parent, "/screens/tianshu_upload_aliases.json", "title");
        ((com.moakiee.ae2lt.menu.TianshuPatternEncodingTermMenu) menu).cancelPendingClientUpload();
        currentSource = source;
        currentAlias = alias;
        selected = UploadAliasRecords.normalize(source);
        scroll = new LdlibIntegerRows(16);
        add = button("add", text("add"), () -> openEditor(null));
        edit = button("edit", text("edit"), () -> openEditor(selection()));
        delete = button("delete", text("delete"), this::deleteSelected);
        search = field(12, 256, text("search")).setTextResponder(value -> { filter(); revealSelection(); });
        clear = button("clear", () -> Component.literal("×"), () -> search.setText(""), 1);
        importAliases = button("importAliases", text("import"), this::importFromClipboard);
        exportAliases = button("exportAliases", text("export"), this::exportToClipboard);
        autoUpload = button("autoUpload", this::autoUploadLabel, this::cycleAutoUpload);
        LdlibScreens.tooltip(autoUpload, () -> List.of(text("auto_mode_help")));
        LdlibScreens.tooltip(clear, () -> List.of(text("clear_search")));
        LdlibScreens.tooltip(edit, () -> edit.isActive() ? List.of() : List.of(text("select_first")));
        LdlibScreens.tooltip(delete, () -> delete.isActive() ? List.of() : List.of(text("select_first")));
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
        if (!AE2LTClientConfig.setUploadMatchMode(AE2LTClientConfig.uploadMatchMode().next())) {
            setStatus(text("save_failed"));
        }
    }

    private void exportToClipboard() {
        try {
            minecraft.keyboardHandler.setClipboard(UploadAliasClipboard.exportAliases(all));
            setStatus(text("exported", all.size()));
        } catch (RuntimeException invalid) { setStatus(text("export_failed")); }
    }

    private void importFromClipboard() {
        final List<UploadAliasRecords.Entry> incoming;
        try { incoming = UploadAliasClipboard.parse(minecraft.keyboardHandler.getClipboard()); }
        catch (IllegalArgumentException invalid) { setStatus(text("import_invalid")); return; }
        if (incoming.isEmpty()) { setStatus(text("import_empty")); return; }
        long replacements = incoming.stream().filter(entry -> {
            String previous = AE2LTClientConfig.findUploadAlias(entry.source());
            return previous != null && !previous.equals(entry.alias());
        }).count();
        Runnable apply = () -> {
            if (!AE2LTClientConfig.importUploadAliases(incoming)) { setStatus(text("save_failed")); return; }
            refresh();
            setStatus(text("imported", incoming.size()));
            revealSelection();
        };
        if (replacements > 0) switchToScreen(new TianshuUploadAliasConfirmScreen<>(this,
                text("import_replace_confirm", incoming.size(), replacements), "import", apply));
        else apply.run();
    }

    @Override
    protected void buildPage(UIElement root) {
        super.buildPage(root);
        boolean compact = imageHeight < 206;
        listTop = compact ? 54 : 60;
        rowHeight = compact ? 20 : 24;
        rows = Math.max(0, (imageHeight - listTop - 108) / rowHeight);
        int listWidth = listRight() - LIST_LEFT;
        int listHeight = Math.max(15, rows * rowHeight);
        int split = LIST_LEFT + listWidth * 55 / 100;
        sourceWidth = split - LIST_LEFT - CELL_PADDING * 2;
        aliasWidth = listRight() - split - CELL_PADDING * 2;
        int textColor = style.getColor(PaletteColor.DEFAULT_TEXT_COLOR).toARGB();
        int searchY = compact ? 24 : 28;
        root.addChild(LdlibScreens.at(search.setId("search"), 10, searchY, imageWidth - 38, 12));
        root.addChild(LdlibScreens.at(clear, imageWidth - 23, searchY, 12, 12));
        int buttonWidth = (imageWidth - 32) / 3;
        place(root, add, 10, imageHeight - 80, buttonWidth);
        place(root, edit, 16 + buttonWidth, imageHeight - 80, buttonWidth);
        place(root, delete, 22 + buttonWidth * 2, imageHeight - 80, imageWidth - 32 - buttonWidth * 2);
        int half = (imageWidth - 26) / 2;
        place(root, importAliases, 10, imageHeight - 54, half);
        place(root, exportAliases, 16 + half, imageHeight - 54, imageWidth - 26 - half);
        place(root, autoUpload, 10, imageHeight - 28, imageWidth - 20);
        if (rows > 0) {
            var chrome = new UIElement().setAllowHitTest(false).style(s -> s.background(
                    (g, mx, my, x, y, w, h, ticks) -> {
                        int ox = Math.round(x);
                        int oy = Math.round(y);
                        drawRecess(g, ox + LIST_LEFT, oy + listTop - 1, listWidth, listHeight + 2);
                        SmallScrollbarTrack.draw(g, new Rect2i(imageWidth - 18, listTop,
                                scroll.thumbWidth(), listHeight), ox, oy);
                    }));
            root.addChild(LdlibScreens.at(chrome, 0, 0, imageWidth, imageHeight));
        }
        LdlibScreens.addLabel(root, Component.literal(clipped(text("source").getString(), sourceWidth)),
                textColor, LIST_LEFT + CELL_PADDING, listTop - 14, sourceWidth);
        LdlibScreens.addLabel(root, Component.literal(clipped(text("alias").getString(), aliasWidth)),
                textColor, split + CELL_PADDING, listTop - 14, aliasWidth);
        emptyLabel = LdlibScreens.label(Component.empty(), textColor);
        emptyLabel.setAllowHitTest(false);
        emptyLabel.textStyle(s -> s.textWrap(TextWrap.WRAP));
        root.addChild(LdlibScreens.at(emptyLabel, LIST_LEFT + CELL_PADDING, listTop + 7,
                listWidth - CELL_PADDING * 2, Math.max(9, listHeight - 7)));
        countLabel = LdlibScreens.addLabel(root, Component.empty(), textColor, 10, imageHeight - 105, imageWidth - 16);
        statusLabel = LdlibScreens.addLabel(root, Component.empty(), textColor, 10, imageHeight - 93, imageWidth - 20);
        scroll.setVisible(rows > 0);
        scroll.setOnScrollChanged(this::updateListView);
        addScrollBar(root, scroll, imageWidth - 18, listTop, listHeight);
        rowViews = new RowView[rows];
        int textY = (rowHeight - font.lineHeight) / 2;
        for (int row = 0; row < rows; row++) {
            int rowOffset = row;
            var element = new UIElement();
            element.addEventListener(UIEvents.MOUSE_DOWN, event -> {
                if (event.button == 0) selectRow(scroll.getCurrentScroll() + rowOffset);
            });
            LdlibScreens.tooltip(element, () -> rowTooltip(scroll.getCurrentScroll() + rowOffset));
            var highlight = new UIElement().setAllowHitTest(false).style(s -> s.background(
                    IGuiTexture.dynamic(() -> {
                        int index = scroll.getCurrentScroll() + rowOffset;
                        if (index >= filtered.size()) return IGuiTexture.EMPTY;
                        return filtered.get(index).source().equals(selected) || element.isHover()
                                ? ROW_HIGHLIGHT : IGuiTexture.EMPTY;
                    })));
            element.addChild(LdlibScreens.at(highlight, 1, 0, listWidth - 2, rowHeight));
            var selectionBar = new UIElement().setAllowHitTest(false)
                    .style(s -> s.background(SELECTION_BAR));
            element.addChild(LdlibScreens.at(selectionBar, 1, 2, 2, rowHeight - 4));
            var sourceLabel = LdlibScreens.addLabel(element, Component.empty(), textColor,
                    CELL_PADDING, textY, sourceWidth);
            var aliasLabel = LdlibScreens.addLabel(element, Component.empty(), textColor,
                    split - LIST_LEFT + CELL_PADDING, textY, aliasWidth);
            root.addChild(LdlibScreens.at(element, LIST_LEFT, listTop + row * rowHeight, listWidth, rowHeight));
            rowViews[row] = new RowView(element, selectionBar, sourceLabel, aliasLabel);
        }
        filter();
        revealSelection();
        updateListView();
    }

    @Override
    protected List<UIElement> focusOrder() {
        return List.of(search, clear, add, edit, delete, importAliases, exportAliases, autoUpload)
                .stream().filter(UIElement::isActive).map(UIElement.class::cast).toList();
    }

    private UploadAliasRecords.Entry selection() {
        return all.stream().filter(e -> e.source().equals(selected)).findFirst().orElse(null);
    }

    private void refresh() { all = AE2LTClientConfig.uploadAliases(); filter(); }

    private void setStatus(Component next) {
        status = next;
        updateListView();
    }

    private void filter() {
        String query = search.getValue().strip().toLowerCase(Locale.ROOT);
        filtered = all.stream().filter(e -> e.source().contains(query)
                || e.alias().toLowerCase(Locale.ROOT).contains(query)).toList();
        scroll.setRange(0, Math.max(0, filtered.size() - Math.max(1, rows)), 1);
        boolean available = filtered.stream().anyMatch(e -> e.source().equals(selected));
        edit.setActive(available).setAllowHitTest(true);
        delete.setActive(available).setAllowHitTest(true);
        updateListView();
    }

    private void revealSelection() {
        for (int i = 0; i < filtered.size(); i++) {
            if (!filtered.get(i).source().equals(selected)) continue;
            int top = scroll.getCurrentScroll();
            if (i < top) scroll.setCurrentScroll(i);
            else if (i >= top + rows) scroll.setCurrentScroll(i - rows + 1);
            updateListView();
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
        if (hidden) search.setText("");
        setStatus(text(hidden ? "saved_search_cleared" : "saved"));
        revealSelection();
    }

    private void deleteSelected() {
        var entry = selection();
        if (entry == null) return;
        switchToScreen(new TianshuUploadAliasConfirmScreen<>(this,
                text("delete_confirm", entry.source(), entry.alias()), "delete", () -> {
                    int index = filtered.indexOf(entry);
                    if (!AE2LTClientConfig.removeUploadAlias(entry.source())) { setStatus(text("save_failed")); return; }
                    selected = "";
                    refresh();
                    if (!filtered.isEmpty()) selected = filtered.get(Math.max(0, Math.min(index, filtered.size() - 1))).source();
                    filter();
                    setStatus(text("deleted"));
                }));
    }

    private void selectRow(int index) {
        if (index >= filtered.size()) return;
        String source = filtered.get(index).source();
        long now = net.minecraft.Util.getMillis();
        boolean twice = source.equals(selected) && now - lastClick < 250;
        selected = source;
        lastClick = now;
        filter();
        if (twice) openEditor(selection());
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!search.isFocused() && !filtered.isEmpty()) {
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP || key == org.lwjgl.glfw.GLFW.GLFW_KEY_DOWN) {
                int index = filtered.indexOf(selection());
                int direction = key == org.lwjgl.glfw.GLFW.GLFW_KEY_UP ? -1 : 1;
                selected = filtered.get(Math.max(0, Math.min(filtered.size() - 1, index + direction))).source();
                filter();
                revealSelection();
                return true;
            }
            if (key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER && edit.isActive()) { openEditor(selection()); return true; }
        }
        return super.keyPressed(key, scan, modifiers);
    }

    private void updateListView() {
        if (countLabel == null) return;
        emptyLabel.setVisible(filtered.isEmpty() && rows > 0);
        if (filtered.isEmpty() && rows > 0) emptyLabel.setText(text(all.isEmpty() ? "empty" : "no_results"));
        int top = scroll.getCurrentScroll();
        for (int row = 0; row < rowViews.length; row++) {
            var view = rowViews[row];
            int index = top + row;
            boolean present = index < filtered.size();
            view.root.setVisible(present);
            if (!present) continue;
            var entry = filtered.get(index);
            view.selectionBar.setVisible(entry.source().equals(selected));
            view.source.setText(Component.literal(clipped(entry.source(), sourceWidth)));
            view.alias.setText(Component.literal(clipped(entry.alias(), aliasWidth)));
        }
        countLabel.setText(Component.literal(clipped(text("count", filtered.size(), all.size()).getString(), imageWidth - 16)));
        statusLabel.setText(Component.literal(clipped(status.getString(), imageWidth - 20)));
    }

    private int listRight() { return imageWidth - 24; }

    /** Use the controller's recessed panel, preserving its one-pixel rim at every size. */
    private void drawRecess(GuiGraphics g, int x, int y, int width, int height) {
        int[] sourceX = {8, 9, 187, 188};
        int[] sourceY = {38, 39, 111, 112};
        int[] targetX = {x, x + 1, x + width - 1, x + width};
        int[] targetY = {y, y + 1, y + height - 1, y + height};
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 3; column++) {
                PANEL_ATLAS.draw(g, targetX[column], targetY[row],
                        targetX[column + 1] - targetX[column], targetY[row + 1] - targetY[row],
                        sourceX[column], sourceY[row], sourceX[column + 1] - sourceX[column],
                        sourceY[row + 1] - sourceY[row]);
            }
        }
    }

    private List<Component> rowTooltip(int index) {
        if (index >= filtered.size()) return List.of();
        var entry = filtered.get(index);
        var lines = new java.util.ArrayList<Component>();
        lines.add(Component.literal(entry.source()));
        lines.add(Component.literal(entry.alias()));
        if (entry.occurrences() > 1) lines.add(text("duplicates", entry.occurrences()));
        return lines;
    }
}
