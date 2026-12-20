package com.moakiee.ae2lt.blockentity.workbench;

import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import appeng.api.stacks.AEKey;

import com.moakiee.ae2lt.device.DeviceKind;
import com.moakiee.ae2lt.device.energy.DeviceEnergyBuffer;
import com.moakiee.ae2lt.device.module.DeviceModuleStorage;
import com.moakiee.ae2lt.device.network.DeviceNetworkBinding;
import com.moakiee.ae2lt.device.network.RailgunNetworkBinding;
import com.moakiee.ae2lt.tiangong.PhaseEnchantments;
import com.moakiee.ae2lt.tiangong.TiangongModuleStorage;

public final class TiangongWorkbenchAdapter implements DeviceWorkbenchAdapter {
    public static final TiangongWorkbenchAdapter INSTANCE = new TiangongWorkbenchAdapter();

    private static final DeviceEnergyBuffer NO_ENERGY = new DeviceEnergyBuffer() {
        @Override public long stored(ItemStack stack) { return 0; }
        @Override public long capacity(ItemStack stack) { return 0; }
        @Override public boolean tryConsume(ItemStack stack, ServerPlayer player, long amount) { return false; }
        @Override public void refill(ItemStack stack, ServerPlayer player) {}
        @Override public boolean tryConsumeKey(ItemStack stack, ServerPlayer player, AEKey key, long amount) { return false; }
    };

    private TiangongWorkbenchAdapter() {}

    @Override public DeviceKind deviceKind() { return DeviceKind.TIANGONG; }
    @Override public DeviceModuleStorage moduleStorage() { return TiangongModuleStorage.INSTANCE; }
    @Override public DeviceEnergyBuffer energyBuffer() { return NO_ENERGY; }
    @Override public DeviceNetworkBinding networkBinding() { return RailgunNetworkBinding.INSTANCE; }
    @Override public List<StructuralSlotSpec> structuralSlots() { return List.of(); }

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
    @Override public ItemStack getStructuralSlot(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec) {
        return ItemStack.EMPTY;
    }
    @Override public void setStructuralSlot(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec,
                                            ItemStack stack) {}
    @Override public ItemStack removeStructuralSlot(ItemStack device, HolderLookup.Provider registries,
                                                     StructuralSlotSpec spec, int amount) {
        return ItemStack.EMPTY;
    }
    @Override public boolean canPlaceStructural(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec,
                                                ItemStack stack) {
        return false;
    }

    @Override
    public boolean mayPickupStructural(ItemStack device, HolderLookup.Provider registries, StructuralSlotSpec spec,
                                       Player player, ItemStack carried) {
        return false;
    }

    @Override
    public void onDeviceInserted(ItemStack device) {
        PhaseEnchantments.migrate(device);
    }
}
