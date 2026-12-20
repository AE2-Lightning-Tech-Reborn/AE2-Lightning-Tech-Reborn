package com.moakiee.ae2lt.client.phase;

import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.client.widgets.ItemIconButton;
import com.moakiee.ae2lt.item.PhaseLockProjectionItem;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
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

    private static boolean held(ItemStack stack) {
        return stack.is(ModItems.TIANGONG.get()) || stack.getItem() instanceof ElectromagneticRailgunItem;
    }

    public static boolean equipped(LivingEntity wearer) {
        if (wearer == null) return false;
        if (held(wearer.getMainHandItem()) || held(wearer.getOffhandItem())) return true;
        for (var armor : wearer.getArmorSlots()) {
            if (armor.getItem() instanceof BaseCelestweaveArmorItem || armor.getItem() instanceof PhaseLockProjectionItem)
                return true;
        }
        return false;
    }
}
