package com.moakiee.ae2lt.client.machine;

import com.moakiee.ae2lt.client.compat.JecSearchCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.client.gui.Icon;
import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.style.ScreenStyle;
import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.AETextField;
import appeng.core.localization.GuiText;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.client.gui.SideButtonBar;
import com.moakiee.ae2lt.client.widgets.Ae2ScrollbarWidget;
import com.moakiee.ae2lt.client.widgets.IconActionButton;
import com.moakiee.ae2lt.menu.MatrixPortMenu;

/**
 * Searchable, scrollable view of one matrix warehouse at a time.
 *
 * <p>The search behavior mirrors ExtendedAE's assembler matrix: a row remains visible if any
 * pattern in it has an input or output whose display name matches the ordered search tokens.
 * Matching patterns are highlighted while the other patterns in that retained row are dimmed.</p>
 */
public class MatrixPortScreen extends AbstractContainerScreen<MatrixPortMenu> {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/guis/matrix_pattern_manager.png");

    private static final int TEXTURE_SIZE = 256;
    private static final int GUI_WIDTH = 190;
    private static final int GUI_HEIGHT = 223;
    private static final int SLOT_SPACING = 18;
    private static final int OFFSCREEN_SLOT = -10_000;

    private static final int SEARCH_X = 76;
    private static final int SEARCH_Y = 5;
    private static final int SEARCH_WIDTH = 98;
    private static final int SEARCH_HEIGHT = 12;

    private static final int SCROLLBAR_X = 175;
    private static final int SCROLLBAR_Y = 22;
    private static final int SCROLLBAR_HEIGHT = 103;

    private static final int PATTERN_AREA_X = 12;
    private static final int PATTERN_AREA_Y = 20;
    private static final int PATTERN_AREA_WIDTH = 175;
    private static final int PATTERN_AREA_HEIGHT = 108;

    private final ScreenStyle ae2Style = StyleManager.loadStyleDoc("/screens/common/common.json");
    private final List<Integer> filteredRows = new ArrayList<>();
    private final Set<Integer> matchingPatternSlots = new HashSet<>();
    private final Map<String, Boolean> nameMatchCache = new HashMap<>();
    private final List<MatrixPortMenu.MatrixPatternSlot> visiblePatternSlots =
            new ArrayList<>(MatrixPortMenu.COLUMNS * MatrixPortMenu.VISIBLE_ROWS);
    private final List<Slot> allMenuSlots;
    private final List<Slot> playerMenuSlots;
    private final List<Slot> visibleMenuSlots =
            new ArrayList<>(MatrixPortMenu.COLUMNS * MatrixPortMenu.VISIBLE_ROWS + 36);

    private AETextField searchField;
    private Ae2ScrollbarWidget scrollbar;
    private IconActionButton prevWarehouseButton;
    private IconActionButton nextWarehouseButton;
    private int scrollRow;
    private long lastPatternContentRevision;
    private MatrixMigrationWidget migration;
    private SideButtonBar sideButtons;

    public MatrixPortScreen(MatrixPortMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        imageWidth = GUI_WIDTH;
        imageHeight = GUI_HEIGHT;
        titleLabelY = 10_000;
        inventoryLabelY = 10_000;
        allMenuSlots = List.copyOf(menu.slots);
        playerMenuSlots = List.copyOf(
                allMenuSlots.subList(menu.getPatternSlotCount(), allMenuSlots.size()));
        visibleMenuSlots.addAll(playerMenuSlots);
        for (var slot : menu.getPatternSlots()) {
            slot.setActive(false);
        }
    }

    @Override
    protected void init() {
        super.init();
        prevWarehouseButton = new IconActionButton(
                Icon.ARROW_LEFT,
                Component.empty(),
                () -> selectWarehouse(menu.getSelectedWarehouse() - 1)).borderless();
        prevWarehouseButton.setPosition(leftPos + 7, topPos + 2);
        addRenderableWidget(prevWarehouseButton);
        nextWarehouseButton = new IconActionButton(
                Icon.ARROW_RIGHT,
                Component.empty(),
                () -> selectWarehouse(menu.getSelectedWarehouse() + 1)).borderless();
        nextWarehouseButton.setPosition(leftPos + 57, topPos + 2);
        addRenderableWidget(nextWarehouseButton);
        updateWarehouseButtons();
        searchField = new AETextField(
                ae2Style,
                font,
                leftPos + SEARCH_X,
                topPos + SEARCH_Y,
                SEARCH_WIDTH,
                SEARCH_HEIGHT);
        searchField.setBordered(false);
        searchField.setMaxLength(64);
        searchField.setPlaceholder(GuiText.SearchPlaceholder.text());
        searchField.setResponder(ignored -> refreshList(true));
        addRenderableWidget(searchField);
        scrollbar = Ae2ScrollbarWidget.big(
                leftPos + SCROLLBAR_X,
                topPos + SCROLLBAR_Y,
                SCROLLBAR_HEIGHT,
                0,
                MatrixPortMenu.VISIBLE_ROWS,
                scrollRow,
                this::setScrollRow);
        addRenderableWidget(scrollbar);
        setInitialFocus(searchField);
        refreshList(true);
        sideButtons = new SideButtonBar(leftPos, topPos);
        migration = new MatrixMigrationWidget(menu);
        addRenderableWidget(sideButtons.add(migration.button));
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        updateWarehouseButtons();
        if (scrollbar != null) scrollbar.tick();
        if (migration != null) migration.update();
        if (searchField != null && !searchField.getValue().isBlank()) {
            long revision = menu.getPatternContentRevision();
            if (revision != lastPatternContentRevision) {
                refreshList(false);
            }
        }
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        graphics.blit(
                TEXTURE,
                leftPos,
                topPos,
                0,
                0,
                imageWidth,
                imageHeight,
                TEXTURE_SIZE,
                TEXTURE_SIZE);
        sideButtons.renderBackground(graphics);
        renderSearchHighlights(graphics);
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        int textColor = AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR);
        if (migration != null) migration.render(graphics, font, 13, 129, 162, textColor);
        Component warehouse = Component.translatable("ae2lt.gui.matrix_port.warehouse",
                menu.getSelectedWarehouse() + 1, menu.getWarehouseCount());
        int labelX = 20 + (40 - font.width(warehouse)) / 2;
        graphics.drawString(font, warehouse, labelX, 7, textColor, false);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        renderVisibleBatch(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }

    /**
     * Vanilla walks every menu slot twice per frame even when most slots are inactive. Keep the
     * authoritative warehouse slot list outside rendering, but expose only this six-row window
     * while the vanilla renderer and render events are running.
     */
    private void renderVisibleBatch(
            GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        menu.slots.clear();
        menu.slots.addAll(visibleMenuSlots);
        try {
            super.render(graphics, mouseX, mouseY, partialTick);
        } finally {
            menu.slots.clear();
            menu.slots.addAll(allMenuSlots);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1 && searchField != null && searchField.isMouseOver(mouseX, mouseY)) {
            searchField.setValue("");
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double mouseX,
                                double mouseY,
                                int button,
                                double dragX,
                                double dragY) {
        if (scrollbar != null && scrollbar.drag(mouseX, mouseY, button)) {
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (scrollbar != null) {
            scrollbar.mouseReleased(mouseX, mouseY, button);
        }
        return super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX,
                                 double mouseY,
                                 double scrollX,
                                 double scrollY) {
        if (isWithinPatternArea(mouseX, mouseY) && scrollbar != null && scrollbar.handleScroll(scrollY)) {
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void selectWarehouse(int index) {
        if (index < 0 || index >= menu.getWarehouseCount()
                || index == menu.getSelectedWarehouse() || minecraft == null
                || minecraft.gameMode == null) return;
        menu.selectWarehouseClient(index);
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, index);
        if (searchField != null) searchField.setValue("");
        refreshList(true);
        updateWarehouseButtons();
    }

    private void updateWarehouseButtons() {
        int count = menu.getWarehouseCount();
        int selected = menu.getSelectedWarehouse();
        if (prevWarehouseButton != null) {
            prevWarehouseButton.active = count > 1 && selected > 0;
        }
        if (nextWarehouseButton != null) {
            nextWarehouseButton.active = count > 1 && selected + 1 < count;
        }
    }

    private void refreshList(boolean resetScroll) {
        filteredRows.clear();
        matchingPatternSlots.clear();
        nameMatchCache.clear();

        List<String> searchTokens = tokenize(searchField == null ? "" : searchField.getValue());
        int rowCount = (menu.getSelectedWarehouseCapacity() + MatrixPortMenu.COLUMNS - 1)
                / MatrixPortMenu.COLUMNS;
        for (int row = 0; row < rowCount; row++) {
            if (searchTokens.isEmpty() || rowMatches(row, searchTokens)) {
                filteredRows.add(row);
            }
        }

        if (resetScroll) {
            scrollRow = 0;
        } else {
            scrollRow = Mth.clamp(scrollRow, 0, maxScrollRow());
        }
        if (scrollbar != null) {
            scrollbar.setRange(0, maxScrollRow(), 1);
            scrollbar.setCurrentScroll(scrollRow);
        }
        updateVisibleSlots();
        lastPatternContentRevision = menu.getPatternContentRevision();
    }

    private boolean rowMatches(int row, List<String> searchTokens) {
        boolean rowMatches = false;
        int firstSlot = row * MatrixPortMenu.COLUMNS;
        int lastSlot = Math.min(firstSlot + MatrixPortMenu.COLUMNS,
                menu.getSelectedWarehouseCapacity());
        for (int slotIndex = firstSlot; slotIndex < lastSlot; slotIndex++) {
            ItemStack stack = menu.getPatternSlots().get(slotIndex).getItem();
            if (patternMatches(stack, searchTokens)) {
                matchingPatternSlots.add(slotIndex);
                rowMatches = true;
            }
        }
        return rowMatches;
    }

    private boolean patternMatches(ItemStack patternStack, List<String> searchTokens) {
        if (patternStack.isEmpty() || minecraft == null || minecraft.level == null) {
            return false;
        }

        final IPatternDetails details;
        try {
            details = PatternDetailsHelper.decodePattern(patternStack, minecraft.level);
        } catch (RuntimeException ignored) {
            return false;
        }
        if (details == null) {
            return false;
        }

        for (var output : details.getOutputs()) {
            if (output != null && nameMatches(output.what().getDisplayName().getString(), searchTokens)) {
                return true;
            }
        }
        for (var input : details.getInputs()) {
            if (input == null) {
                continue;
            }
            var possibleInputs = input.getPossibleInputs();
            if (possibleInputs.length > 0
                    && possibleInputs[0] != null
                    && nameMatches(possibleInputs[0].what().getDisplayName().getString(), searchTokens)) {
                return true;
            }
        }
        return false;
    }

    private boolean nameMatches(String displayName, List<String> searchTokens) {
        return nameMatchCache.computeIfAbsent(displayName, name -> {
            if (compareTokens(searchTokens, tokenize(name))) {
                return true;
            }
            String compactQuery = String.join("", searchTokens);
            return JecSearchCompat.contains(name.toLowerCase(Locale.ROOT), compactQuery);
        });
    }

    private static List<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return List.of();
        }
        var tokens = new ArrayList<String>();
        for (String token : text.trim().toLowerCase(Locale.ROOT).split("\\s+")) {
            if (!token.isBlank()) {
                tokens.add(token);
            }
        }
        return tokens;
    }

    /** Ordered partial-token comparison used by ExtendedAE's assembler-matrix search. */
    private static boolean compareTokens(List<String> filter, List<String> target) {
        int start = 0;
        while (start <= target.size() - filter.size()) {
            int targetIndex = start;
            int filterIndex = 0;
            while (targetIndex < target.size() && filterIndex < filter.size()) {
                if (target.get(targetIndex).contains(filter.get(filterIndex))) {
                    filterIndex++;
                }
                targetIndex++;
            }
            if (filterIndex >= filter.size()) {
                return true;
            }
            start++;
        }
        return false;
    }

    private void updateVisibleSlots() {
        var slots = menu.getPatternSlots();
        for (var slot : visiblePatternSlots) {
            slot.setActive(false);
            slot.x = OFFSCREEN_SLOT;
            slot.y = OFFSCREEN_SLOT;
        }
        visiblePatternSlots.clear();

        int visibleRows = Math.min(
                MatrixPortMenu.VISIBLE_ROWS, Math.max(0, filteredRows.size() - scrollRow));
        for (int visibleRow = 0; visibleRow < visibleRows; visibleRow++) {
            int patternRow = filteredRows.get(scrollRow + visibleRow);
            int firstSlot = patternRow * MatrixPortMenu.COLUMNS;
            int lastSlot = Math.min(firstSlot + MatrixPortMenu.COLUMNS,
                    menu.getSelectedWarehouseCapacity());
            for (int slotIndex = firstSlot; slotIndex < lastSlot; slotIndex++) {
                int column = slotIndex - firstSlot;
                var slot = slots.get(slotIndex);
                slot.x = MatrixPortMenu.PATTERN_X + column * SLOT_SPACING;
                slot.y = MatrixPortMenu.PATTERN_Y + visibleRow * SLOT_SPACING;
                slot.setActive(true);
                visiblePatternSlots.add(slot);
            }
        }

        visibleMenuSlots.clear();
        visibleMenuSlots.addAll(visiblePatternSlots);
        visibleMenuSlots.addAll(playerMenuSlots);
    }

    private void renderSearchHighlights(GuiGraphics graphics) {
        if (searchField == null || searchField.getValue().isBlank()) {
            return;
        }
        for (var slot : visiblePatternSlots) {
            var highlight = matchingPatternSlots.contains(slot.getPatternIndex())
                    ? GuiSprite.COMMON_SLOT_MATCH
                    : GuiSprite.COMMON_DIMMER;
            highlight.overlay(graphics, leftPos + slot.x, topPos + slot.y, 16, 16);
        }
    }

    private void setScrollRow(int value) {
        int clamped = Mth.clamp(value, 0, maxScrollRow());
        if (clamped != scrollRow) {
            scrollRow = clamped;
            updateVisibleSlots();
        }
    }

    private int maxScrollRow() {
        return Math.max(0, filteredRows.size() - MatrixPortMenu.VISIBLE_ROWS);
    }

    private boolean isWithinPatternArea(double mouseX, double mouseY) {
        return mouseX >= leftPos + PATTERN_AREA_X
                && mouseX < leftPos + PATTERN_AREA_X + PATTERN_AREA_WIDTH
                && mouseY >= topPos + PATTERN_AREA_Y
                && mouseY < topPos + PATTERN_AREA_Y + PATTERN_AREA_HEIGHT;
    }

}
