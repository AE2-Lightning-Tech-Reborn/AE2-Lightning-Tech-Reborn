package com.moakiee.ae2lt.item.railgun;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.capability.DeviceCapability;
import com.moakiee.ae2lt.device.module.DeviceModuleStorage;
import com.moakiee.ae2lt.celestweave.ArmorEnergyModuleItem;
import com.moakiee.ae2lt.registry.ModDataComponents;
import com.moakiee.ae2lt.registry.ModItems;
import com.moakiee.ae2lt.tiangong.Form;
import com.moakiee.ae2lt.tiangong.TiangongItem;
import com.moakiee.ae2lt.tiangong.TiangongModuleStorage;

public final class RailgunModuleStorage implements DeviceModuleStorage {
    public static final RailgunModuleStorage INSTANCE = new RailgunModuleStorage();

    private RailgunModuleStorage() {}

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.RAILGUN;
    }

    @Override
    public List<ItemStack> listEntries(ItemStack device) {
        return entryData(device).entries().stream()
                .map(ItemStack::copy)
                .toList();
    }

    @Override
    public int getCount(ItemStack device, String typeId) {
        return entryData(device).getCount(typeId);
    }

    @Override
    public boolean canInstallOne(ItemStack device, ItemStack candidate) {
        if (candidate == null || candidate.isEmpty() || !RailgunStructuralCore.hasCore(device)
                || device.has(ModDataComponents.PHASE_OWNER)) {
            return false;
        }
        if (candidate.getItem() instanceof ArmorEnergyModuleItem energyModule) {
            var entries = entryData(device);
            return energyModule.acceptableDevices().contains(DeviceKind.RAILGUN)
                    && entries.getCount(ArmorEnergyModuleItem.MODULE_TYPE_ID) < 1;
        }
        if (!(candidate.getItem() instanceof RailgunModuleItem module)) {
            return false;
        }

        var entries = entryData(device);
        if ((module.moduleType() == RailgunModuleType.OVERLOAD_EXECUTION
                || module.moduleType() == RailgunModuleType.MULTIDIMENSIONAL_EXECUTION)
                && entries.hasAnyExecution()) {
            return false;
        }
        if (entries.getCount(module.moduleType()) >= module.installLimit(candidate, deviceKind())) {
            return false;
        }

        return true;
    }

    @Override
    public boolean installOne(ItemStack device, ItemStack candidate) {
        if (!canInstallOne(device, candidate)) {
            return false;
        }

        var stacks = new ArrayList<>(listEntries(device));
        String typeId = RailgunModuleEntries.typeId(candidate);
        for (var stack : stacks) {
            if (typeId.equals(RailgunModuleEntries.typeId(stack))) {
                stack.grow(1);
                setEntries(device, new RailgunModuleEntries(stacks));
                return true;
            }
        }
        stacks.add(candidate.copyWithCount(1));
        setEntries(device, new RailgunModuleEntries(stacks));
        return true;
    }

    @Override
    public ItemStack uninstallOne(ItemStack device, String typeId) {
        if (typeId == null || typeId.isBlank()) {
            return ItemStack.EMPTY;
        }

        var stacks = new ArrayList<>(listEntries(device));
        for (int index = 0; index < stacks.size(); index++) {
            var stack = stacks.get(index);
            if (!typeId.equals(RailgunModuleEntries.typeId(stack))) {
                continue;
            }
            var detached = stack.copyWithCount(1);
            if (stack.getCount() <= 1) {
                stacks.remove(index);
            } else {
                stack.shrink(1);
            }
            setEntries(device, new RailgunModuleEntries(stacks));
            return detached;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public ItemStack uninstallAll(ItemStack device, String typeId) {
        if (typeId == null || typeId.isBlank()) {
            return ItemStack.EMPTY;
        }

        var stacks = new ArrayList<>(listEntries(device));
        for (int index = 0; index < stacks.size(); index++) {
            var stack = stacks.get(index);
            if (!typeId.equals(RailgunModuleEntries.typeId(stack))) {
                continue;
            }
            var detached = stack.copy();
            stacks.remove(index);
            setEntries(device, new RailgunModuleEntries(stacks));
            return detached;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean hasAnyInstalled(ItemStack device) {
        return !entryData(device).entries().isEmpty();
    }

    @Override
    public Stream<ItemStack> installedModuleStacks(ItemStack device) {
        return entryData(device).installedModuleStacks();
    }

    public List<DeviceCapability> capabilities(ItemStack device) {
        return entryData(device).capabilities();
    }

    /** Gameplay only. Installation and dismantling always read the physical entries. */
    public static RailgunModuleEntries effective(ItemStack device) {
        if (device.getItem() instanceof TiangongItem) return TiangongModuleStorage.effective(device);
        return device.getOrDefault(ModDataComponents.PHASE_GUN, entryData(device));
    }

    public static boolean canCharge(ItemStack device) {
        if (device.getItem() instanceof TiangongItem) {
            return Form.of(device) == Form.RAILGUN && (device.has(ModDataComponents.PHASE_GUN)
                    || TiangongModuleStorage.INSTANCE.listEntries(device).stream().anyMatch(s -> s.is(ModItems.RAILGUN_FORM_MODULE)));
        }
        return effective(device).hasCharge();
    }

    public static Component missingChargeMessage(ItemStack device) {
        return device.has(ModDataComponents.PHASE_OWNER)
                ? Component.translatable("ae2lt.phase.gun_charge_missing",
                        Component.translatable(ModItems.RAILGUN_MODULE_CHARGE.get().getDescriptionId()))
                : Component.translatable("ae2lt.railgun.charge_required");
    }

    public static RailgunModuleEntries entryData(ItemStack device) {
        return device.getOrDefault(
                ModDataComponents.RAILGUN_MODULE_ENTRIES.get(),
                RailgunModuleEntries.EMPTY);
    }

    public static void setEntries(ItemStack device, RailgunModuleEntries entries) {
        if (entries == null || entries.entries().isEmpty()) {
            device.remove(ModDataComponents.RAILGUN_MODULE_ENTRIES.get());
        } else {
            device.set(ModDataComponents.RAILGUN_MODULE_ENTRIES.get(), entries);
        }
    }
}
