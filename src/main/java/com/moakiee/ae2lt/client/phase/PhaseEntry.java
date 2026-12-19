package com.moakiee.ae2lt.client.phase;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.client.widgets.ItemIconButton;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;

/** The toolbar button that leads from the assembly screen and the device hub to the phase screen. */
public final class PhaseEntry {
    private PhaseEntry() {}

    /** An AE2 toolbar button; the caller docks it in a {@code SideButtonBar}. */
    public static Button button(String tooltip, Runnable open) {
        return new ItemIconButton(ModItems.PHASE_MODULE.get(), Component.translatable(tooltip), b -> open.run());
    }

    /** What recipe viewers must keep clear so the button stays visible and clickable. */
    public static Rect2i area(Button button) {
        return new Rect2i(button.getX() - 4, button.getY() - 4, button.getWidth() + 6, button.getHeight() + 8);
    }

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
}
