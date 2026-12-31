package com.moakiee.ae2lt.blockentity.workbench;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.item.ItemStack;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.energy.DeviceEnergyBuffer;
import com.moakiee.ae2lt.device.energy.NetworkBoundEnergyBuffer;
import com.moakiee.ae2lt.device.module.DeviceModuleStorage;
import com.moakiee.ae2lt.device.network.DeviceNetworkBinding;
import com.moakiee.ae2lt.device.network.RailgunNetworkBinding;
import com.moakiee.ae2lt.item.railgun.RailgunModuleEntries;
import com.moakiee.ae2lt.item.railgun.RailgunModuleItem;
import com.moakiee.ae2lt.item.railgun.RailgunModuleStorage;
import com.moakiee.ae2lt.celestweave.ArmorEnergyModuleItem;

public final class RailgunWorkbenchAdapter extends HandheldWorkbenchAdapter {
    public static final RailgunWorkbenchAdapter INSTANCE = new RailgunWorkbenchAdapter();

    private RailgunWorkbenchAdapter() {}

    @Override
    public DeviceKind deviceKind() {
        return DeviceKind.RAILGUN;
    }

    @Override
    public DeviceModuleStorage moduleStorage() {
        return RailgunModuleStorage.INSTANCE;
    }

    @Override
    public DeviceEnergyBuffer energyBuffer() {
        return NetworkBoundEnergyBuffer.INSTANCE;
    }

    @Override
    public DeviceNetworkBinding networkBinding() {
        return RailgunNetworkBinding.INSTANCE;
    }

    @Override
    public Predicate<ItemStack> moduleInputValidator(ItemStack device, HolderLookup.Provider registries) {
        return stack -> (stack.getItem() instanceof RailgunModuleItem
                || stack.getItem() instanceof ArmorEnergyModuleItem)
                && RailgunModuleStorage.INSTANCE.canInstallOne(device, stack);
    }

    @Override
    public List<ItemStack> listModuleEntries(ItemStack device, HolderLookup.Provider registries) {
        return RailgunModuleStorage.INSTANCE.listEntries(device);
    }

    @Override
    public boolean canInstallOne(ItemStack device, HolderLookup.Provider registries, ItemStack candidate) {
        return RailgunModuleStorage.INSTANCE.canInstallOne(device, candidate);
    }

    @Override
    public boolean installOne(ItemStack device, HolderLookup.Provider registries, ItemStack candidate) {
        return RailgunModuleStorage.INSTANCE.installOne(device, candidate);
    }

    @Override
    public ItemStack uninstallOne(ItemStack device, HolderLookup.Provider registries, String typeId) {
        return RailgunModuleStorage.INSTANCE.uninstallOne(device, typeId);
    }

    @Override
    public ItemStack uninstallAll(ItemStack device, HolderLookup.Provider registries, String typeId) {
        return RailgunModuleStorage.INSTANCE.uninstallAll(device, typeId);
    }

    @Override
    public String moduleTypeId(ItemStack stack) {
        return RailgunModuleEntries.typeId(stack);
    }

    @Override
    public int maxInstallAmount(ItemStack stack) {
        if (stack.getItem() instanceof ArmorEnergyModuleItem) {
            return 1;
        }
        return stack.getItem() instanceof RailgunModuleItem module
                ? module.installLimit(stack, deviceKind())
                : 0;
    }
}
