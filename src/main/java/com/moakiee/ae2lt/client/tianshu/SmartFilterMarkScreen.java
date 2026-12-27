package com.moakiee.ae2lt.client.tianshu;

import appeng.api.stacks.AEKey;
import com.moakiee.ae2lt.client.gui.GuiSprite;
import com.moakiee.ae2lt.item.SmartFilterItem;
import com.moakiee.ae2lt.menu.TianshuCraftingTermMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

final class SmartFilterMarkScreen extends SmartFilterSamplePanel {
    private static final int GRID_X = 11, GRID_Y = 82;
    private final SmartFilterPanel parent;
    private PanelButton save;
    private int pressed = -1;
    private boolean dragging;

    SmartFilterMarkScreen(SmartFilterPanel parent) {
        super(parent.owner, "markTitle", 184, 188);
        this.parent = parent;
        sample = parent.sample;
    }

    @Override public Rect2i target() { return new Rect2i(x + GRID_X, y + 33, 18, 18); }

    @Override protected void init() {
        super.init();
        button(11, 164, 67, () -> Component.translatable("gui.cancel"), this::onClose);
        save = button(81, 164, 92, () -> text("useSample"), () -> {
            if (minecraft.player.containerMenu != owner) return;
            onClose();
            parent.setSample(sample);
        }).accent(() -> sample == null ? null : GuiSprite.COMMON_ACCENT_EMERALD);
        save.active = sample != null;
    }

    @Override public void tick() {
        super.tick();
        if (minecraft.gui.screen() == this && owner instanceof TianshuCraftingTermMenu term
                && !(term.getCell().getItem() instanceof SmartFilterItem)) onClose();
    }

    @Override protected void setSample(AEKey key) {
        super.setSample(key);
        save.active = sample != null;
    }

    private int slot(double mouseX, double mouseY) {
        double column = mouseX - x - GRID_X;
        double row = mouseY - y - GRID_Y;
        if (column < 0 || column >= 162) return -1;
        if (row >= 0 && row < 54) return 9 + (int) row / 18 * 9 + (int) column / 18;
        return row >= 58 && row < 76 ? (int) column / 18 : -1;
    }

    @Override public boolean mouseClicked(net.minecraft.client.input.MouseButtonEvent event, boolean doubleClick) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (target().contains((int) mouseX, (int) mouseY)) {
            if (button == 1) mark(ItemStack.EMPTY);
            else if (button == 0 && !owner.getCarried().isEmpty()) mark(owner.getCarried());
            return true;
        }
        pressed = button == 0 ? slot(mouseX, mouseY) : -1;
        dragging = false;
        return pressed >= 0 || super.mouseClicked(event, doubleClick);
    }

    @Override public boolean mouseDragged(net.minecraft.client.input.MouseButtonEvent event, double deltaX, double deltaY) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (pressed < 0) return super.mouseDragged(event, deltaX, deltaY);
        dragging = slot(mouseX, mouseY) != pressed;
        return true;
    }

    @Override public boolean mouseReleased(net.minecraft.client.input.MouseButtonEvent event) {
        double mouseX = event.x(), mouseY = event.y();
        int button = event.button();
        if (pressed < 0) return super.mouseReleased(event);
        var stack = minecraft.player.getInventory().getItem(pressed);
        if (!stack.isEmpty() && (slot(mouseX, mouseY) == pressed || target().contains((int) mouseX, (int) mouseY))) mark(stack);
        pressed = -1;
        dragging = false;
        return true;
    }

    @Override public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        var target = target();
        boolean overMark = target.contains(mouseX, mouseY);
        drawAe2Slot(graphics, target.getX(), target.getY(), overMark, sample != null);
        var icon = sample == null ? ItemStack.EMPTY : sample.wrapForDisplayOrFilter();
        if (sample != null) graphics.item(icon, target.getX() + 1, target.getY() + 1);
        line(graphics, 35, 31, 138, sample == null ? text("markSlot") : sample.getDisplayName(), INK_ACCENT, false);
        line(graphics, 35, 43, 138, sample == null ? text("markEmpty") : Component.literal(sample.getId().toString()), INK_MUTED, false);
        line(graphics, 11, 58, 162, text("markHelp"), ink, false);
        line(graphics, 11, 70, 162, text("markHint"), INK_MUTED, false);
        drawAe2InventoryGrid(graphics, x + GRID_X, y + GRID_Y);
        var inventory = minecraft.player.getInventory();
        int hover = slot(mouseX, mouseY);
        for (int slot = 0; slot < 36; slot++) {
            var stack = inventory.getItem(slot);
            int left = x + GRID_X + slot % 9 * 18;
            int top = y + GRID_Y + (slot < 9 ? 58 : (slot / 9 - 1) * 18);
            if (slot == hover) drawSlotOverlay(graphics, left, top, true, false);
            if (stack.isEmpty()) continue;
            graphics.item(stack, left + 1, top + 1);
            graphics.itemDecorations(font, stack, left + 1, top + 1);
        }
        if (dragging) graphics.item(inventory.getItem(pressed), mouseX - 8, mouseY - 8);
        else {
            var hovered = hover >= 0 ? inventory.getItem(hover) : overMark ? icon : ItemStack.EMPTY;
            if (!hovered.isEmpty()) graphics.setTooltipForNextFrame(font, hovered, mouseX, mouseY);
        }
    }
}
