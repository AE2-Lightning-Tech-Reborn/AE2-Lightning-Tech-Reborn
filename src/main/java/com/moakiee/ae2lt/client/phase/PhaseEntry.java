package com.moakiee.ae2lt.client.phase;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

/** The side tab that leads from the assembly screen and the device hub to the phase screen. */
public final class PhaseEntry {
    private static final int WIDTH = 22, HEIGHT = 22;

    private PhaseEntry() {}

    private static boolean gear(ItemStack stack) {
        return stack.is(ModItems.TIANGONG) || stack.getItem() instanceof BaseCelestweaveArmorItem
                || stack.getItem() instanceof ElectromagneticRailgunItem;
    }

    private static boolean any(Player player, java.util.function.Predicate<ItemStack> test) {
        if (player == null) return false;
        var inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (test.test(inventory.getItem(i))) return true;
        }
        return false;
    }

    /** The player carries something only a phase bank uses. */
    public static boolean carried(Player player) {
        return any(player, stack -> stack.is(ModItems.PHASE_MODULE) || stack.is(ModItems.TIANGONG)
                || stack.has(ModDataComponents.PHASE_OWNER));
    }

    /** Some equipment of the player is attached to a phase bank. */
    public static boolean linked(Player player) {
        return any(player, stack -> gear(stack) && stack.has(ModDataComponents.PHASE_OWNER));
    }

    public static boolean hovered(int x, int y, double mouseX, double mouseY) {
        return mouseX >= x && mouseX < x + WIDTH && mouseY >= y + 4 && mouseY < y + 4 + HEIGHT;
    }

    /** Draws the tab against the right edge of a screen whose top right corner is at x, y. */
    public static void render(GuiGraphics gfx, Font font, int x, int y, int mouseX, int mouseY) {
        boolean hover = hovered(x, y, mouseX, mouseY);
        gfx.fill(x, y + 4, x + WIDTH, y + 4 + HEIGHT, 0xff80d9ef);
        gfx.fill(x, y + 5, x + WIDTH - 1, y + 3 + HEIGHT, hover ? 0xff2c4e68 : 0xff14263a);
        gfx.renderItem(ModItems.PHASE_MODULE.toStack(), x + 2, y + 7);
        if (hover) gfx.renderTooltip(font, Component.translatable("ae2lt.phase.entry"), mouseX, mouseY);
    }
}
