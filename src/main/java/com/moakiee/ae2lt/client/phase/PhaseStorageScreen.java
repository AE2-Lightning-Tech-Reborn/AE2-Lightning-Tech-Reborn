package com.moakiee.ae2lt.client.phase;

import static com.moakiee.ae2lt.client.phase.PhaseScreen.tr;
import static com.moakiee.ae2lt.tiangong.PhaseStorageMenu.GRID_X;
import static com.moakiee.ae2lt.tiangong.PhaseStorageMenu.GRID_Y;
import static com.moakiee.ae2lt.tiangong.PhaseStorageMenu.INVENTORY_Y;
import static com.moakiee.ae2lt.tiangong.PhaseStorageMenu.PAGE_SIZE;

import java.util.ArrayList;
import java.util.List;

import org.lwjgl.glfw.GLFW;

import appeng.client.gui.style.StyleManager;
import appeng.client.gui.widgets.Scrollbar;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.tiangong.ModuleInventory;
import com.moakiee.ae2lt.tiangong.PhaseStorageMenu;

public final class PhaseStorageScreen extends AbstractContainerScreen<PhaseStorageMenu> {
    private final Scrollbar scroll = new Scrollbar(Scrollbar.SMALL);
    private PhaseUi ui;
    private boolean pressed;

    public PhaseStorageScreen(PhaseStorageMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = GRID_X + 170;
        imageHeight = INVENTORY_Y + 84;
    }

    @Override
    protected void init() {
        super.init();
        ui = new PhaseUi(font, StyleManager.loadStyleDoc("/screens/common/common.json"));
        topPos = Math.max(0, Math.min(topPos, height - imageHeight - 24));
    }

    private boolean nested() { return !menu.module().isEmpty(); }
    private boolean modal() { return !menu.warning().equals(Component.empty()); }

    private void request(int button) {
        if (!menu.getCarried().isEmpty()) return;
        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
        menu.showWarning(Component.empty());
        scroll.setCurrentScroll(0);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partial, int mouseX, int mouseY) {
        ui.begin(modal() ? -1 : mouseX, modal() ? -1 : mouseY, partial);
        ui.frame(graphics, leftPos, topPos, imageWidth, imageHeight);
        int start = leftPos + 8;
        int grid = leftPos + GRID_X - 1;
        int right = grid + 162;
        var heading = nested() ? menu.module().getHoverName() : tr("storage");
        ui.text(graphics, heading, start, topPos + 8, 107, ui.dark);
        var bank = ui.fit(title, 128);
        graphics.drawString(font, bank, right - font.width(bank), topPos + 8, ui.dark, false);
        ui.area("bank", right - font.width(bank), topPos + 5, font.width(bank), 12, null, title);
        ui.rule(graphics, start, topPos + 19, right - start);
        int line = topPos + 23;
        ui.text(graphics, tr(nested() ? "section.contents" : "section.stored"), grid, line + 4, 90, ui.dark);
        ui.button(graphics, "previous", right - 65, line, 16, Component.literal("<"), false,
                menu.page() > 0 ? () -> menu.setPage(menu.page() - 1) : null, null);
        ui.centered(graphics, Component.literal((menu.page() + 1) + "/" + menu.pages()),
                right - 49, line + 4, 33, ui.dark);
        ui.button(graphics, "next", right - 16, line, 16, Component.literal(">"), false,
                menu.page() + 1 < menu.pages() ? () -> menu.setPage(menu.page() + 1) : null, null);
        ui.text(graphics, playerInventoryTitle, grid, topPos + INVENTORY_Y - 12, 158, ui.dark);
        side(graphics, start, line + 2);
        boolean acceptsCarried = menu.accepts(menu.getCarried());
        for (var slot : menu.slots) {
            if (!slot.isActive()) continue;
            int left = leftPos + slot.x - 1;
            int top = topPos + slot.y - 1;
            GuiSprite.COMMON_SLOT.draw(graphics, left, top, 18, 18);
            boolean original = slot.index < menu.size();
            if (original && (menu.unavailable(slot.index) || !menu.manager())) {
                GuiSprite.COMMON_DIMMER.overlay(graphics, left + 1, top + 1, 16, 16);
            } else if (original && !slot.hasItem() && acceptsCarried) {
                GuiSprite.COMMON_SLOT_SELECTED.draw(graphics, left, top, 18, 18);
            }
        }
    }

    private void side(GuiGraphics graphics, int left, int top) {
        ui.panel(graphics, left, top, 70, 158);
        ui.headerBar(graphics, left, top, 70, 46);
        graphics.renderItem(nested() ? menu.module() : Items.CHEST.getDefaultInstance(), left + 27, top + 4);
        int used = menu.used();
        ui.centered(graphics, Component.literal(used + " / " + menu.size()), left, top + 23, 70, PhaseUi.TEXT);
        GuiSprite.COMMON_SLIDER_TRACK.draw(graphics, left + 6, top + 36, 58, 3);
        int filled = Math.min(58, (int) Math.ceil(58.0 * used / menu.size()));
        if (filled > 0) {
            (used >= menu.size() ? GuiSprite.COMMON_ACCENT_RED : GuiSprite.COMMON_ACCENT_EMERALD)
                    .draw(graphics, left + 6, top + 36, filled, 3);
        }
        var hint = !menu.manager() ? tr("storage_member") : !nested() ? tr("slots.modules")
                : tr(ModuleInventory.mythic(menu.module()) ? "slots.gems" : "slots.books");
        int line = top + 53;
        for (var text : font.split(hint, 60)) {
            if (line > top + 108) break;
            graphics.drawString(font, text, left + 5, line, PhaseUi.TEXT, false);
            line += 11;
        }
        ui.area("hint", left, top + 47, 70, 70, null, hint);
        if (menu.manager()) {
            ui.divider(graphics, left + 5, top + 118, 60);
            int baseline = top + 125;
            for (var text : font.split(tr("slots.shift"), 60)) {
                if (baseline > top + 147) break;
                graphics.drawString(font, text, left + 5, baseline, PhaseUi.ACCENT, false);
                baseline += 11;
            }
        }
        ui.button(graphics, "back", left, topPos + imageHeight - 24, 70, tr("b.back"), false,
                menu.getCarried().isEmpty() ? () -> request(PhaseStorageMenu.BACK) : null,
                nested() ? tr("storage") : tr("station"));
    }

    @Override
    protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {
        if (nested()) return;
        int first = menu.page() * PAGE_SIZE;
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 180);
        for (int index = first; index < Math.min(first + PAGE_SIZE, menu.size()); index++) {
            var slot = menu.getSlot(index);
            if (!ModuleInventory.managed(slot.getItem())) continue;
            GuiSprite.COMMON_ACCENT_SKY.draw(graphics, slot.x, slot.y + 14, 16, 2);
        }
        graphics.pose().popPose();
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        var tooltip = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        if (hoveredSlot != null && menu.unavailable(hoveredSlot.index)) {
            tooltip.add(tr("unavailable").copy().withStyle(ChatFormatting.RED));
        } else if (!nested() && hoveredSlot != null && hoveredSlot.index < menu.size() && ModuleInventory.managed(stack)) {
            tooltip.add(tr("slots.manage", ModuleInventory.contents(stack).size()).copy().withStyle(ChatFormatting.AQUA));
        } else if (!nested() && menu.manager() && hoveredSlot != null && hoveredSlot.index >= menu.size()
                && com.moakiee.ae2lt.tiangong.PhaseStorage.accepts(stack) && !menu.accepts(stack)) {
            tooltip.add(tr("limit").copy().withStyle(ChatFormatting.RED));
        }
        return tooltip;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics);
        super.render(graphics, mouseX, mouseY, partial);
        if (!modal()) {
            renderTooltip(graphics, mouseX, mouseY);
            ui.tooltip(graphics);
            return;
        }
        ui.begin(mouseX, mouseY, partial);
        graphics.pose().pushPose();
        graphics.pose().translate(0, 0, 400);
        GuiSprite.COMMON_DIMMER.overlay(graphics, leftPos + 2, topPos + 2, imageWidth - 4, imageHeight - 4);
        int dialogWidth = imageWidth - 14;
        int dialogHeight = Mth.clamp(font.split(menu.warning(), dialogWidth - 30).size() * 11 + 66, 86, imageHeight - 14);
        int top = topPos + (imageHeight - dialogHeight) / 2;
        ui.frame(graphics, leftPos + 7, top, dialogWidth, dialogHeight);
        ui.text(graphics, tr("ui.confirm_title"), leftPos + 17, top + 8, dialogWidth - 20, ui.dark);
        ui.rule(graphics, leftPos + 15, top + 19, dialogWidth - 16);
        ui.paragraph(graphics, scroll, menu.warning(), leftPos + 16, top + 26, dialogWidth - 18, dialogHeight - 56);
        ui.button(graphics, "confirm", width / 2 - 72, top + dialogHeight - 24, 68, tr("b.confirm"), false,
                () -> request(PhaseStorageMenu.CONFIRM), null);
        ui.button(graphics, "cancel", width / 2 + 4, top + dialogHeight - 24, 68, tr("b.cancel"), false,
                () -> request(PhaseStorageMenu.CANCEL), null);
        graphics.pose().popPose();
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        var hit = ui.under(mouseX, mouseY);
        pressed = hit != null || modal();
        if (pressed) {
            if (button == 0 && hit != null && hit.run() != null) hit.run().run();
            else if (modal()) ui.startDrag(mouseX, mouseY, button);
            return true;
        }
        if (button == 1 && !hasShiftDown() && !nested() && menu.getCarried().isEmpty()) {
            for (Slot slot : menu.slots) {
                if (slot.index >= menu.size() || !slot.isActive() || !ModuleInventory.managed(slot.getItem())) continue;
                if (isHovering(slot.x, slot.y, 16, 16, mouseX, mouseY)) {
                    pressed = true;
                    request(PhaseStorageMenu.MANAGE + slot.index);
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (!pressed && !modal()) return super.mouseReleased(mouseX, mouseY, button);
        pressed = false;
        ui.drag(mouseX, mouseY, button, true);
        return true;
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double deltaX, double deltaY) {
        if (!pressed && !modal()) return super.mouseDragged(mouseX, mouseY, button, deltaX, deltaY);
        ui.drag(mouseX, mouseY, button, false);
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double vertical) {
        if (modal()) ui.wheel(mouseX, mouseY, vertical);
        else if (vertical != 0 && isHovering(GRID_X - 1, GRID_Y - 20, 162, 91, mouseX, mouseY))
            menu.setPage(menu.page() - (int) Math.signum(vertical));
        else return super.mouseScrolled(mouseX, mouseY, vertical);
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (!modal()) return super.keyPressed(key, scan, modifiers);
        if (key == GLFW.GLFW_KEY_ESCAPE) request(PhaseStorageMenu.CANCEL);
        if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) request(PhaseStorageMenu.CONFIRM);
        return true;
    }
}
