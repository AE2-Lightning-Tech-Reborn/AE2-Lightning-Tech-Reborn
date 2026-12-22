package com.moakiee.ae2lt.client.phase;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.celestweave.BaseCelestweaveArmorItem;
import com.moakiee.ae2lt.item.railgun.ElectromagneticRailgunItem;
import com.moakiee.ae2lt.item.PhaseLockProjectionItem;
import com.moakiee.ae2lt.registry.ModItems;

public final class PhaseEntry {
    private PhaseEntry() {}

    private static boolean held(ItemStack stack) {
        return stack.is(ModItems.TIANGONG) || stack.getItem() instanceof ElectromagneticRailgunItem;
    }

    public static boolean equipped(LivingEntity wearer) {
        if (wearer == null) return false;
        if (held(wearer.getMainHandItem()) || held(wearer.getOffhandItem())) return true;
        for (var slot : EquipmentSlot.values()) {
            if (!slot.isArmor()) continue;
            var armor = wearer.getItemBySlot(slot);
            if (armor.getItem() instanceof BaseCelestweaveArmorItem || armor.getItem() instanceof PhaseLockProjectionItem)
                return true;
        }
        return false;
    }
}
