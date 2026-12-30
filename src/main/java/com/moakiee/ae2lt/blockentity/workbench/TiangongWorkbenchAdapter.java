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
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;
import com.moakiee.ae2lt.tiangong.TiangongModuleStorage;

public final class TiangongWorkbenchAdapter extends HandheldWorkbenchAdapter {
    public static final TiangongWorkbenchAdapter INSTANCE = new TiangongWorkbenchAdapter();

    private TiangongWorkbenchAdapter() {}

    @Override public DeviceKind deviceKind() { return DeviceKind.TIANGONG; }
    @Override public DeviceModuleStorage moduleStorage() { return TiangongModuleStorage.INSTANCE; }
    @Override public DeviceEnergyBuffer energyBuffer() { return NetworkBoundEnergyBuffer.INSTANCE; }
    @Override public DeviceNetworkBinding networkBinding() { return RailgunNetworkBinding.INSTANCE; }

    @Override
    public Predicate<ItemStack> moduleInputValidator(ItemStack device, HolderLookup.Provider registries) {
        return stack -> TiangongModuleStorage.INSTANCE.canInstallOne(device, stack);
    }

    @Override
    public List<ItemStack> listModuleEntries(ItemStack device, HolderLookup.Provider registries) {
        return TiangongModuleStorage.INSTANCE.listEntries(device);
    }

    @Override
    public boolean canInstallOne(ItemStack device, HolderLookup.Provider registries, ItemStack candidate) {
        return TiangongModuleStorage.INSTANCE.canInstallOne(device, candidate);
    }

    @Override
    public boolean installOne(ItemStack device, HolderLookup.Provider registries, ItemStack candidate) {
        return TiangongModuleStorage.INSTANCE.installOne(device, candidate);
    }

    @Override
    public ItemStack uninstallOne(ItemStack device, HolderLookup.Provider registries, String typeId) {
        return TiangongModuleStorage.INSTANCE.uninstallOne(device, typeId);
    }

    @Override
    public ItemStack uninstallAll(ItemStack device, HolderLookup.Provider registries, String typeId) {
        return TiangongModuleStorage.INSTANCE.uninstallAll(device, typeId);
    }

    @Override public String moduleTypeId(ItemStack stack) { return TiangongModuleStorage.INSTANCE.moduleTypeId(stack); }
    @Override public int maxInstallAmount(ItemStack stack) { return TiangongModuleStorage.INSTANCE.maxInstallAmount(stack); }

    @Override
    public void onDeviceInserted(ItemStack device) {
        PhaseEnchantments.migrate(device);
    }
}
