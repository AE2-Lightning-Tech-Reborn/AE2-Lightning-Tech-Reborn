package com.moakiee.ae2lt.blockentity.workbench;

import java.util.List;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.item.railgun.RailgunStructuralCore;
import com.moakiee.ae2lt.menu.Ae2ltSlotSemantics;

abstract class HandheldWorkbenchAdapter implements DeviceWorkbenchAdapter {
    private static final List<StructuralSlotSpec> STRUCTURAL_SLOTS = List.of(
            new StructuralSlotSpec(0, DeviceSlotType.CORE, Ae2ltSlotSemantics.OVERLOAD_DEVICE_WORKBENCH_CORE));

    @Override
    public List<StructuralSlotSpec> structuralSlots() {
        return STRUCTURAL_SLOTS;
    }

    @Override
    public ItemStack getStructuralSlot(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec) {
        return spec.slotType() == DeviceSlotType.CORE ? RailgunStructuralCore.getCore(device) : ItemStack.EMPTY;
    }

    @Override
    public void setStructuralSlot(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec,
                                  ItemStack stack) {
        if (spec.slotType() == DeviceSlotType.CORE) RailgunStructuralCore.setCore(device, stack);
    }

    @Override
    public ItemStack removeStructuralSlot(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec,
                                          int amount) {
        return spec.slotType() == DeviceSlotType.CORE ? RailgunStructuralCore.removeCore(device, amount) : ItemStack.EMPTY;
    }

    @Override
    public boolean canPlaceStructural(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec,
                                      ItemStack stack) {
        return spec.slotType() == DeviceSlotType.CORE && !device.isEmpty() && !stack.isEmpty()
                && RailgunStructuralCore.canInstallCore(device, stack);
    }
}
