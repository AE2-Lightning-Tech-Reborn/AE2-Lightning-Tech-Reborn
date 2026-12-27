package com.moakiee.ae2lt.client.tianshu;

import com.moakiee.ae2lt.client.gui.GuiSprite;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.InventoryMenu;

final class SupplySlots {
    static final long ALL = (1L << 41) - 1;
    static final long BAR = (1L << 9) - 1;
    static final long BAG = ((1L << 36) - 1) & ~BAR;
    private static final int LEFT = 134, TOP = 68;
    private static final Identifier[] EMPTY = {
            InventoryMenu.EMPTY_ARMOR_SLOT_BOOTS, InventoryMenu.EMPTY_ARMOR_SLOT_LEGGINGS,
            InventoryMenu.EMPTY_ARMOR_SLOT_CHESTPLATE, InventoryMenu.EMPTY_ARMOR_SLOT_HELMET,
            InventoryMenu.EMPTY_ARMOR_SLOT_SHIELD
    };
    private static final String[] EQUIPMENT = {"supply.boots", "supply.legs", "supply.chest", "supply.head", "supply.offhand"};

    long mask = BAG;
    int brush = -1;
    private double lastX, lastY;

    static int left(int slot) {
        return LEFT + (slot < 36 ? slot % 9 : slot == 40 ? 4 : 39 - slot) * 18 + (slot == 40 ? 4 : 0);
    }

    static int top(int slot) {
        return TOP + (slot < 9 ? 58 : slot < 36 ? (slot / 9 - 1) * 18 : 79);
    }

    static int at(double mouseX, double mouseY) {
        for (int slot = 0; slot < 41; slot++) {
            double column = mouseX - left(slot), row = mouseY - top(slot);
            if (column >= 0 && column < 18 && row >= 0 && row < 18) return slot;
        }
        return -1;
    }

    static Component label(int slot) {
        if (slot >= 36) return TerminalPanel.text(EQUIPMENT[slot - 36]);
        return TerminalPanel.text(slot < 9 ? "bar" : "supply.bag").copy().append(" " + (slot < 9 ? slot + 1 : slot - 8));
    }

    void start(int button, double mouseX, double mouseY) {
        brush = button;
        lastX = mouseX;
        lastY = mouseY;
        paint(mouseX, mouseY);
    }

    void paint(double mouseX, double mouseY) {
        double dx = mouseX - lastX, dy = mouseY - lastY;
        int steps = Math.max(1, (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)) / 6));
        for (int step = 1; step <= steps; step++) {
            int slot = at(lastX + dx * step / steps, lastY + dy * step / steps);
            if (slot >= 0) mask = brush == 0 ? mask | (1L << slot) : mask & ~(1L << slot);
        }
        lastX = mouseX;
        lastY = mouseY;
    }

    void draw(GuiGraphicsExtractor graphics, int originX, int originY, int hover, int source) {
        var client = Minecraft.getInstance();
        var inventory = client.player.getInventory();
        TerminalPanel.drawAe2InventoryGrid(graphics, originX + LEFT, originY + TOP);
        for (int slot = 0; slot < 41; slot++) {
            int left = originX + left(slot), top = originY + top(slot);
            var stack = inventory.getItem(slot);
            boolean selected = (mask & (1L << slot)) != 0;
            if (slot >= 36) {
                TerminalPanel.drawAe2Slot(graphics, left, top, false, false);
                if (stack.isEmpty()) graphics.blitSprite(net.minecraft.client.renderer.RenderPipelines.GUI_TEXTURED,
                        EMPTY[slot - 36], left + 1, top + 1, 16, 16);
            }
            if (selected) TerminalPanel.drawSlotOverlay(graphics, left, top, false, true);
            if (!stack.isEmpty()) {
                graphics.item(stack, left + 1, top + 1);
                graphics.itemDecorations(client.font, stack, left + 1, top + 1);
            }
            if (slot == hover || slot == source) {
                if (slot == hover) TerminalPanel.drawSlotOverlay(graphics, left, top, true, false);
                if (slot == source) GuiSprite.COMMON_ACCENT_AMBER.draw(graphics, left + 2, top + 1, 14, 2);
            }
        }
    }
}
