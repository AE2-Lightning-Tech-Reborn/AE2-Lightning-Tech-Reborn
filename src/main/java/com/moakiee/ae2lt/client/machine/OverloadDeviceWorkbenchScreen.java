package com.moakiee.ae2lt.client.machine;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import appeng.client.gui.style.PaletteColor;
import appeng.client.gui.widgets.AE2Button;

import com.moakiee.ae2lt.AE2LightningTech;
import com.moakiee.ae2lt.client.gui.AE2GuiPalette;
import com.moakiee.ae2lt.client.gui.SideButtonBar;
import com.moakiee.ae2lt.client.phase.PhaseEntry;
import com.moakiee.ae2lt.menu.OverloadDeviceWorkbenchMenu;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhaseStorage;

public class OverloadDeviceWorkbenchScreen extends AbstractContainerScreen<OverloadDeviceWorkbenchMenu> {

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(
            AE2LightningTech.MODID, "textures/gui/overload_workplace_gui.png");

    private static final int TEXTURE_WIDTH = 320;
    private static final int TEXTURE_HEIGHT = 256;
    private static final int GUI_WIDTH = 176;
    private static final int GUI_HEIGHT = 245;

    private static final int TEXT_ON_DARK_BG = 0xFFFFFFFF;

    private static final int STATUS_X = 44;
    private static final int STATUS_Y = 22;
    private static final int STATUS_SECOND_LINE_Y = 14;

    private static final int MODULE_HEADER_X = 42;
    private static final int MODULE_HEADER_Y = 49;
    private static final int MODULE_ROW_X = 42;
    private static final int MODULE_ROW_Y = 60;
    private static final int MODULE_ROW_WIDTH = 118;
    private static final int MODULE_ROW_HEIGHT = 17;
    private static final int MODULE_ICON_X = 44;
    private static final int MODULE_NAME_X = 67;
    private static final int MODULE_ITEM_Y_OFFSET = 1;
    private static final int MODULE_TEXT_Y_OFFSET = 5;
    private static final int VISIBLE_ROWS = 5;
    private static final int MODULE_ROW_SRC_X = 180;
    private static final int MODULE_ROW_SRC_Y = 90;
    private static final int MODULE_ROW_SELECTED_SRC_Y = 111;

    private static final int REMOVE_BUTTON_SIZE = 10;
    private static final int REMOVE_BUTTON_X = 148;
    private static final int REMOVE_BUTTON_Y_OFFSET = 3;
    private static final int REMOVE_BUTTON_SRC_X = 191;
    private static final int REMOVE_BUTTON_SRC_Y = 5;
    private static final int REMOVE_BUTTON_HOVER_SRC_X = 202;
    private static final int REMOVE_BUTTON_HOVER_SRC_Y = 6;
    private static final int REMOVE_BUTTON_WIDTH = 9;
    private static final int REMOVE_BUTTON_HEIGHT = 10;
    private static final int REMOVE_BUTTON_HOVER_HEIGHT = 9;

    private static final int SCROLLBAR_X = 164;
    private static final int SCROLLBAR_Y = 61;
    private static final int SCROLLBAR_WIDTH = 7;
    private static final int SCROLLBAR_HEIGHT = 82;
    private static final int SCROLLBAR_THUMB_SRC_X = 180;
    private static final int SCROLLBAR_THUMB_SRC_Y = 0;
    private static final int SCROLLBAR_THUMB_HOVER_SRC_Y = 17;
    private static final int SCROLLBAR_THUMB_HEIGHT = 15;
    private static final int SCROLLBAR_THUMB_HOVER_HEIGHT = 14;

    private static final int ARROW_X = 17;
    private static final int ARROW_Y = 99;
    private static final int ARROW_WIDTH = 16;
    private static final int ARROW_HEIGHT = 23;
    private static final int ARROW_SHAFT_WIDTH = 6;
    private static final int ARROW_SHAFT_COMPACT_HEIGHT = 4;
    private static final int ARROW_HEAD_SRC_Y = 110;
    private static final int ARROW_HEAD_HEIGHT = 12;
    private static final int ARROW_COMPACT_Y = 94;
    private static final int ARROW_COMPACT_HEAD_Y = 98;
    private static final int ARROW_PROGRESS_SRC_X = 189;
    private static final int ARROW_PROGRESS_SRC_Y = 51;
    private static final int ARROW_PROGRESS_HEAD_SRC_Y = 62;

    private static final int PANEL_COLOR = 0xFFCBCCD4;
    private static final int ACTION_X = 5;
    private static final int ACTION_Y = 96;
    private static final int FORGE_Y = 118;
    private static final int SEARCH_MARGIN = 25;
    private static final int ACTION_WIDTH = 34;
    private static final int ACTION_HEIGHT = 18;

    private int visibleRows = VISIBLE_ROWS;
    private int scrollOffset;
    private int assemblyOffset;
    private int selectedIndex = -1;
    private ItemStack selected = ItemStack.EMPTY;
    private long lastClick;
    private ItemStack displayedDevice = ItemStack.EMPTY;
    private ItemStack managed = ItemStack.EMPTY;
    private List<ItemStack> rows = List.of();
    private int displayedRevision = -1;
    private SideButtonBar sideButtons;
    private Button phaseButton;
    private Button manageButton;
    private Button backButton;
    private Button forgeButton;

    public OverloadDeviceWorkbenchScreen(OverloadDeviceWorkbenchMenu menu, Inventory playerInventory, Component title) {
        super(menu, playerInventory, title);
        this.imageWidth = GUI_WIDTH;
        this.imageHeight = GUI_HEIGHT;
        this.inventoryLabelX = OverloadDeviceWorkbenchMenu.INVENTORY_X;
        this.inventoryLabelY = OverloadDeviceWorkbenchMenu.INVENTORY_Y - 10;
    }

    @Override
    protected void init() {
        int shrink = Math.clamp(Math.ceilDiv(GUI_HEIGHT + SEARCH_MARGIN + 3 - height, MODULE_ROW_HEIGHT), 0, 2);
        visibleRows = VISIBLE_ROWS - shrink;
        int offset = shrink * MODULE_ROW_HEIGHT;
        imageHeight = GUI_HEIGHT - offset;
        super.init();
        topPos = Math.max(0, Math.min(topPos, height - imageHeight - SEARCH_MARGIN));
        inventoryLabelY = OverloadDeviceWorkbenchMenu.INVENTORY_Y - offset - 10;
        for (var slot : menu.slots) {
            if (slot.container != minecraft.player.getInventory()) continue;
            int index = slot.getContainerSlot();
            slot.y = (index < 9 ? OverloadDeviceWorkbenchMenu.HOTBAR_Y
                    : OverloadDeviceWorkbenchMenu.INVENTORY_Y + (index / 9 - 1) * 18) - offset;
        }
        displayedRevision = -1;
        if (menu.isPhaseWorkbench()) {
            sideButtons = new SideButtonBar(leftPos, topPos);
            phaseButton = addRenderableWidget(sideButtons.add(PhaseEntry.button("ae2lt.phase.entry", menu::openPhase)));
        }
        manageButton = actionButton("manage", ACTION_Y, this::manageSelected);
        backButton = actionButton("back", ACTION_Y, menu::back);
        forgeButton = actionButton("forge", FORGE_Y, menu::openForge);
        if (shrink > 0) forgeButton.setPosition(leftPos + 130, topPos + 22);
        updateRows();
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("ae2lt.phase.workbench." + key, args);
    }

    private Button actionButton(String key, int buttonY, Runnable action) {
        var button = new AE2Button(leftPos + ACTION_X, topPos + buttonY, ACTION_WIDTH, ACTION_HEIGHT,
                text(key), ignored -> action.run());
        button.setTooltip(Tooltip.create(text(key + "_hint")));
        return addRenderableWidget(button);
    }

    private void updateRows() {
        var device = menu.getSlot(0).getItem();
        if (displayedDevice == device && displayedRevision == menu.revision) {
            updateButtons();
            return;
        }
        displayedDevice = device;
        var module = menu.managedModule();
        if (module.isEmpty() != managed.isEmpty()) {
            if (module.isEmpty()) {
                scrollOffset = assemblyOffset;
            } else {
                assemblyOffset = scrollOffset;
                scrollOffset = 0;
            }
            lastClick = 0L;
        }
        managed = module;
        displayedRevision = menu.revision;
        rows = managed.isEmpty() ? menu.getInstalledModuleList() : ModuleInventory.contents(managed);
        scrollOffset = Math.clamp(scrollOffset, 0, Math.max(0, rows.size() - visibleRows));
        if (menu.standalone() || (managed.isEmpty() && (selectedIndex < 0 || selectedIndex >= rows.size()
                || !ItemStack.isSameItem(selected, rows.get(selectedIndex))))) {
            clearSelection();
        }
        updateButtons();
    }

    private void updateButtons() {
        if (phaseButton != null) phaseButton.active = !menu.installingPhase();
        manageButton.visible = managed.isEmpty() && menu.canManage(selected) && !menu.inputOccupied();
        backButton.visible = !managed.isEmpty() && !menu.standalone();
        forgeButton.visible = ModuleInventory.mythic(managed) && menu.canManage(managed);
        manageButton.active = backButton.active = forgeButton.active = !menu.inputOccupied();
    }

    private void clearSelection() {
        selectedIndex = -1;
        selected = ItemStack.EMPTY;
        lastClick = 0L;
    }

    private void manageSelected() {
        if (displayedRevision == menu.revision && manageButton.visible && manageButton.active) {
            menu.requestManage(selectedIndex);
        }
    }

    /** The phase button, for recipe viewers to keep clear; null while it is hidden. */
    public net.minecraft.client.renderer.Rect2i phaseButtonArea() {
        return phaseButton != null && phaseButton.visible ? PhaseEntry.area(phaseButton) : null;
    }

    @Override
    protected void renderBg(GuiGraphics gfx, float partialTick, int mouseX, int mouseY) {
        int cut = GUI_HEIGHT - imageHeight;
        int split = MODULE_ROW_Y + visibleRows * MODULE_ROW_HEIGHT;
        gfx.blit(TEXTURE, leftPos, topPos, 0, 0, GUI_WIDTH, split, TEXTURE_WIDTH, TEXTURE_HEIGHT);
        gfx.blit(TEXTURE, leftPos, topPos + split, 0, split + cut, GUI_WIDTH, imageHeight - split, TEXTURE_WIDTH, TEXTURE_HEIGHT);
        updateRows();
        if (phaseButton != null) sideButtons.renderBackground(gfx);
        if (menu.standalone() || menu.hasDeviceInserted() && menu.getStructuralSlotSpecs().isEmpty()) {
            gfx.fill(leftPos + 7, topPos + 43, leftPos + 36, topPos + 70, PANEL_COLOR);
        }
        boolean compactArrow = visibleRows <= 3;
        if (!managed.isEmpty() || manageButton.visible || compactArrow) {
            gfx.fill(leftPos + 7, topPos + 95, leftPos + 38, topPos + Math.min(138, split + 2), PANEL_COLOR);
            if (compactArrow && managed.isEmpty() && !manageButton.visible) {
                gfx.blit(TEXTURE, leftPos + ARROW_X, topPos + ARROW_COMPACT_Y,
                        ARROW_X, ARROW_Y, ARROW_SHAFT_WIDTH, ARROW_SHAFT_COMPACT_HEIGHT,
                        TEXTURE_WIDTH, TEXTURE_HEIGHT);
                gfx.blit(TEXTURE, leftPos + ARROW_X, topPos + ARROW_COMPACT_HEAD_Y,
                        ARROW_X, ARROW_HEAD_SRC_Y, ARROW_WIDTH, ARROW_HEAD_HEIGHT,
                        TEXTURE_WIDTH, TEXTURE_HEIGHT);
            }
        }
        renderStatusArea(gfx);
        renderInstallProgress(gfx);
        renderModuleList(gfx, mouseX, mouseY);
    }

    private void renderStatusArea(GuiGraphics gfx) {
        int x = leftPos + STATUS_X;
        int y = topPos + STATUS_Y;

        if (!managed.isEmpty()) {
            int space = forgeButton.visible && visibleRows < VISIBLE_ROWS ? 82 : 120;
            gfx.drawString(font, truncate(font, managed.getHoverName().getString(), space), x, y, TEXT_ON_DARK_BG, false);
            gfx.drawString(font, truncate(font, inputHint().getString(), space),
                    x, y + STATUS_SECOND_LINE_Y, TEXT_ON_DARK_BG, false);
            return;
        }
        if (!menu.hasDeviceInserted()) {
            gfx.drawString(font, truncate(font, text("insert_device").getString(), 120), x, y, TEXT_ON_DARK_BG, false);
            gfx.drawString(font, truncate(font, text("standalone").getString(), 120), x, y + STATUS_SECOND_LINE_Y, TEXT_ON_DARK_BG, false);
            return;
        }

        gfx.drawString(font, menu.getStatusText(), x, y, TEXT_ON_DARK_BG, false);

        boolean grid = menu.gridConnected != 0;
        Component gridText = grid
                ? Component.translatable("ae2lt.overload_device_workbench.screen.network.online")
                : Component.translatable("ae2lt.overload_device_workbench.screen.network.offline");
        gfx.drawString(font, gridText, x, y + STATUS_SECOND_LINE_Y, TEXT_ON_DARK_BG, false);
    }

    private Component inputHint() {
        if (rows.size() >= PhaseStorage.CAPACITY) return text("full");
        return text(ModuleInventory.mythic(managed) ? "insert_gem" : "insert_book");
    }

    private void renderInstallProgress(GuiGraphics gfx) {
        if (!managed.isEmpty() || menu.installProgress <= 0) {
            return;
        }

        double ratio = (double) menu.installProgress / OverloadDeviceWorkbenchMenu.INSTALL_TICKS;
        int visible = Math.clamp((int) Math.ceil(ARROW_WIDTH * ratio), 1, ARROW_WIDTH);
        if (visibleRows <= 3) {
            gfx.blit(TEXTURE, leftPos + ARROW_X, topPos + ARROW_COMPACT_Y,
                    ARROW_PROGRESS_SRC_X, ARROW_PROGRESS_SRC_Y,
                    Math.min(ARROW_SHAFT_WIDTH, visible), ARROW_SHAFT_COMPACT_HEIGHT,
                    TEXTURE_WIDTH, TEXTURE_HEIGHT);
            gfx.blit(TEXTURE, leftPos + ARROW_X, topPos + ARROW_COMPACT_HEAD_Y,
                    ARROW_PROGRESS_SRC_X, ARROW_PROGRESS_HEAD_SRC_Y,
                    visible, ARROW_HEAD_HEIGHT,
                    TEXTURE_WIDTH, TEXTURE_HEIGHT);
        } else {
            gfx.blit(TEXTURE, leftPos + ARROW_X, topPos + ARROW_Y,
                    ARROW_PROGRESS_SRC_X, ARROW_PROGRESS_SRC_Y,
                    visible, ARROW_HEIGHT,
                    TEXTURE_WIDTH, TEXTURE_HEIGHT);
        }
    }

    private void renderModuleList(GuiGraphics gfx, int mouseX, int mouseY) {
        int listLeft = leftPos + MODULE_ROW_X;
        int listTop = topPos + MODULE_ROW_Y;
        int listRight = listLeft + MODULE_ROW_WIDTH;
        Component header = managed.isEmpty()
                ? Component.translatable("ae2lt.overload_device_workbench.screen.module_types", rows.size())
                : text(ModuleInventory.mythic(managed) ? "gems" : "books", rows.size(), PhaseStorage.CAPACITY);
        gfx.drawString(font, truncate(font, header.getString(), GUI_WIDTH - MODULE_HEADER_X - 5),
                leftPos + MODULE_HEADER_X, topPos + MODULE_HEADER_Y,
                AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR), false);

        for (int row = 0; row < visibleRows; row++) {
            int moduleIndex = scrollOffset + row;
            if (moduleIndex >= rows.size()) {
                continue;
            }

            int rowY = listTop + row * MODULE_ROW_HEIGHT;
            boolean hovered = mouseX >= listLeft
                    && mouseX < listRight
                    && mouseY >= rowY
                    && mouseY < rowY + MODULE_ROW_HEIGHT;
            boolean highlighted = hovered || managed.isEmpty() && moduleIndex == selectedIndex;
            renderModuleRowFrame(gfx, rowY, highlighted);

            ItemStack stack = rows.get(moduleIndex);
            gfx.renderItem(stack, leftPos + MODULE_ICON_X, rowY + MODULE_ITEM_Y_OFFSET);

            int rowTextColor = highlighted ? AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR) : TEXT_ON_DARK_BG;
            int amountX = REMOVE_BUTTON_X;
            if (managed.isEmpty()) {
                String amount;
                if (menu.canManage(stack)) {
                    amount = ModuleInventory.contents(stack).size() + "/" + PhaseStorage.CAPACITY;
                } else {
                    int cap = menu.getModuleMaxInstallAmount(stack);
                    amount = cap > 0 ? "x" + stack.getCount() + "/" + cap : "x" + stack.getCount();
                }
                amountX -= font.width(amount) + 4;
                gfx.drawString(font, amount, leftPos + amountX, rowY + MODULE_TEXT_Y_OFFSET, rowTextColor, false);
            }

            int nameX = leftPos + MODULE_NAME_X;
            int nameMaxWidth = leftPos + amountX - nameX - 3;
            gfx.drawString(font, truncate(font, rowName(stack), nameMaxWidth),
                    nameX, rowY + MODULE_TEXT_Y_OFFSET, rowTextColor, false);

            renderRemoveButton(gfx, leftPos + REMOVE_BUTTON_X, rowY + REMOVE_BUTTON_Y_OFFSET, mouseX, mouseY);
        }

        if (rows.size() > visibleRows) {
            renderScrollBar(gfx, rows.size(), mouseX, mouseY);
        }
    }

    private String rowName(ItemStack stack) {
        if (!managed.isEmpty()) {
            var levels = stack.getOrDefault(DataComponents.STORED_ENCHANTMENTS, ItemEnchantments.EMPTY);
            if (!levels.isEmpty()) {
                var first = levels.entrySet().iterator().next();
                String name = Enchantment.getFullname(first.getKey(), first.getIntValue()).getString();
                return levels.size() == 1 ? name : name + " +" + (levels.size() - 1);
            }
        }
        return stack.getHoverName().getString();
    }

    private void renderModuleRowFrame(GuiGraphics gfx, int rowY, boolean selected) {
        gfx.blit(TEXTURE, leftPos + MODULE_ROW_X, rowY,
                MODULE_ROW_SRC_X, selected ? MODULE_ROW_SELECTED_SRC_Y : MODULE_ROW_SRC_Y,
                MODULE_ROW_WIDTH, MODULE_ROW_HEIGHT,
                TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    private void renderRemoveButton(GuiGraphics gfx, int x, int y, int mouseX, int mouseY) {
        boolean hovered = mouseX >= x
                && mouseX < x + REMOVE_BUTTON_SIZE
                && mouseY >= y
                && mouseY < y + REMOVE_BUTTON_SIZE;
        gfx.blit(TEXTURE, x, y,
                hovered ? REMOVE_BUTTON_HOVER_SRC_X : REMOVE_BUTTON_SRC_X,
                hovered ? REMOVE_BUTTON_HOVER_SRC_Y : REMOVE_BUTTON_SRC_Y,
                REMOVE_BUTTON_WIDTH,
                hovered ? REMOVE_BUTTON_HOVER_HEIGHT : REMOVE_BUTTON_HEIGHT,
                TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    private void renderScrollBar(GuiGraphics gfx, int moduleCount, int mouseX, int mouseY) {
        int barX = leftPos + SCROLLBAR_X;
        int barTop = topPos + SCROLLBAR_Y;
        int thumbSpace = SCROLLBAR_HEIGHT - (GUI_HEIGHT - imageHeight) - SCROLLBAR_THUMB_HEIGHT;
        int thumbY = barTop + thumbSpace * scrollOffset / Math.max(1, moduleCount - visibleRows);
        boolean hovered = mouseX >= barX
                && mouseX < barX + SCROLLBAR_WIDTH
                && mouseY >= thumbY
                && mouseY < thumbY + SCROLLBAR_THUMB_HEIGHT;
        gfx.blit(TEXTURE, barX, thumbY,
                SCROLLBAR_THUMB_SRC_X,
                hovered ? SCROLLBAR_THUMB_HOVER_SRC_Y : SCROLLBAR_THUMB_SRC_Y,
                SCROLLBAR_WIDTH,
                hovered ? SCROLLBAR_THUMB_HOVER_HEIGHT : SCROLLBAR_THUMB_HEIGHT,
                TEXTURE_WIDTH, TEXTURE_HEIGHT);
    }

    private static String truncate(Font font, String text, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (font.width(text) <= maxWidth) {
            return text;
        }
        int ellipsisWidth = font.width("...");
        return font.plainSubstrByWidth(text, Math.max(0, maxWidth - ellipsisWidth)) + "...";
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var lines = super.getTooltipFromContainerItem(stack);
        if (!menu.isCoreSlot(hoveredSlot) || hoveredSlot.mayPickup(minecraft.player)) return lines;
        var tooltip = new ArrayList<>(lines);
        tooltip.add(Component.translatable("ae2lt.phase.core_locked").withStyle(net.minecraft.ChatFormatting.YELLOW));
        return tooltip;
    }

    @Override
    public void render(GuiGraphics gfx, int mouseX, int mouseY, float partialTick) {
        super.render(gfx, mouseX, mouseY, partialTick);
        renderModuleRowTooltip(gfx, mouseX, mouseY);
        if (!managed.isEmpty() && !menu.inputOccupied() && menu.isInputSlot(hoveredSlot)) {
            gfx.renderTooltip(font, inputHint(), mouseX, mouseY);
        } else if (menu.hasDeviceInserted() && !menu.hasCoreInstalled() && menu.isCoreSlot(hoveredSlot)) {
            gfx.renderTooltip(font, Component.translatable("ae2lt.phase.core_first"), mouseX, mouseY);
        }
        renderTooltip(gfx, mouseX, mouseY);
    }

    @Override
    protected void renderLabels(GuiGraphics gfx, int mouseX, int mouseY) {
        gfx.drawString(font, truncate(font, title.getString(), GUI_WIDTH - MODULE_HEADER_X - 5),
                MODULE_HEADER_X, 6, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR), false);
        gfx.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, AE2GuiPalette.color(PaletteColor.DEFAULT_TEXT_COLOR), false);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && handleModuleListClick(mouseX, mouseY)) {
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private int rowAt(double mouseX, double mouseY) {
        double offset = mouseY - topPos - MODULE_ROW_Y;
        if (mouseX < leftPos + MODULE_ROW_X || mouseX >= leftPos + MODULE_ROW_X + MODULE_ROW_WIDTH
                || offset < 0 || offset >= MODULE_ROW_HEIGHT * visibleRows) return -1;
        int index = scrollOffset + (int) offset / MODULE_ROW_HEIGHT;
        return index < rows.size() ? index : -1;
    }

    private boolean overRemove(int index, double mouseX, double mouseY) {
        int buttonX = leftPos + REMOVE_BUTTON_X;
        int buttonY = topPos + MODULE_ROW_Y + (index - scrollOffset) * MODULE_ROW_HEIGHT + REMOVE_BUTTON_Y_OFFSET;
        return mouseX >= buttonX && mouseX < buttonX + REMOVE_BUTTON_SIZE
                && mouseY >= buttonY && mouseY < buttonY + REMOVE_BUTTON_SIZE;
    }

    private boolean handleModuleListClick(double mouseX, double mouseY) {
        int index = rowAt(mouseX, mouseY);
        if (index < 0) return false;
        if (displayedRevision != menu.revision) return true;
        if (overRemove(index, mouseX, mouseY)) {
            if (managed.isEmpty()) {
                menu.requestUninstall(index, hasShiftDown());
                clearSelection();
            } else {
                menu.requestWithdraw(index);
            }
        } else if (managed.isEmpty()) {
            long now = Util.getMillis();
            boolean twice = index == selectedIndex && now - lastClick < 300;
            selectedIndex = index;
            selected = rows.get(index);
            lastClick = now;
            updateButtons();
            if (twice) manageSelected();
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        int listLeft = leftPos + MODULE_ROW_X;
        int listTop = topPos + MODULE_ROW_Y;
        int listRight = leftPos + SCROLLBAR_X + SCROLLBAR_WIDTH;
        int listBottom = listTop + MODULE_ROW_HEIGHT * visibleRows;
        if (mouseX >= listLeft
                && mouseX < listRight
                && mouseY >= listTop
                && mouseY < listBottom) {
            int max = Math.max(0, rows.size() - visibleRows);
            if (scrollY > 0) {
                scrollOffset = Math.max(0, scrollOffset - 1);
            } else if (scrollY < 0) {
                scrollOffset = Math.min(max, scrollOffset + 1);
            }
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void renderModuleRowTooltip(GuiGraphics gfx, int mouseX, int mouseY) {
        int index = rowAt(mouseX, mouseY);
        if (index < 0) return;
        var stack = rows.get(index);
        if (!overRemove(index, mouseX, mouseY)) {
            if (managed.isEmpty() && menu.canManage(stack)) {
                var lines = new java.util.ArrayList<>(getTooltipFromItem(minecraft, stack));
                lines.add(text("manage_short").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
                gfx.renderComponentTooltip(font, lines, mouseX, mouseY);
            } else {
                gfx.renderTooltip(font, stack, mouseX, mouseY);
            }
            return;
        }
        var returned = managed.isEmpty() && !hasShiftDown() ? stack.copyWithCount(1) : stack;
        if (!menu.hasRoom(returned)) {
            gfx.renderTooltip(font, text("no_room"), mouseX, mouseY);
        } else if (!managed.isEmpty()) {
            gfx.renderTooltip(font, text("withdraw"), mouseX, mouseY);
        } else {
            gfx.renderComponentTooltip(font, List.of(
                    Component.translatable("ae2lt.overload_device_workbench.screen.uninstall_one"),
                    Component.translatable("ae2lt.overload_device_workbench.screen.uninstall_all")), mouseX, mouseY);
        }
    }
}
