package com.moakiee.ae2lt.celestweave.module;

import java.util.List;
import java.util.Set;
import java.util.function.Consumer;

import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.DeviceSlotType;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.module.OverloadDeviceModuleItem;
import com.moakiee.ae2lt.celestweave.ArmorPart;

/**
 * Implemented by items that can sit in an armor module slot and contribute one or more
 * {@link CelestweaveArmorSubmodule} instances to the armor's runtime.
 *
 * <p>Also implements {@link OverloadDeviceModuleItem} so the unified device layer can bind
 * armor module items into capability-driven services. Capability declaration defaults to empty;
 * Phase 5 submodules (reflect / dash / flight / ...) override {@link #capabilities} to expose
 * their per-stack contribution.
 */
public interface CelestweaveArmorSubmoduleItem extends ArmorFunctions {

    ArmorPart armorPart();

    @Override
    default Set<DeviceKind> acceptableDevices() {
        return Set.of(armorPart().deviceKind());
    }

    @Override
    default DeviceSlotType acceptableSlot() {
        return armorPart().moduleSlot();
    }

    @Override
    default String moduleTypeId(ItemStack stack) {
        var id = new String[]{""};
        collectSubmodules(stack, submodule -> {
            if (submodule != null && !submodule.id().isBlank() && id[0].isEmpty()) {
                id[0] = submodule.id();
            }
        });
        return id[0];
    }

    @Override
    default int installLimit(ItemStack stack, DeviceKind target) {
        int limit = ArmorFunctions.super.installLimit(stack, target);
        if (limit == 0) return 0;
        int[] cap = {limit};
        collectSubmodules(stack, sub -> {
            int max = sub.getMaxInstallAmount();
            if (max > 0) cap[0] = Math.min(cap[0], max);
        });
        return cap[0];
    }

    @Override
    default List<DeviceCapability> capabilities(ItemStack stack) {
        return List.of();
    }

    @Override
    default void collectSubmodules(ArmorPart part, ItemStack stack, Consumer<CelestweaveArmorSubmodule> output) {
        if (part == armorPart()) collectSubmodules(stack, output);
    }

    void collectSubmodules(ItemStack stack, Consumer<CelestweaveArmorSubmodule> output);
}
